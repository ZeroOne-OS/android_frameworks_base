/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.power;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Environment;
import android.os.FileUtils;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.AtomicFile;

import com.android.internal.os.BackgroundThread;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lightweight partial wakelock tracker & user-controlled blocker hooked into
 * {@link PowerManagerService#acquireWakeLockInternal}.
 *
 * <p>Critical system/telephony/audio/alarm wakelocks are permanently protected so blocking can
 * never cause missed calls, broken audio, or boot issues.
 */
final class ZeroOneWakelockBlocker {

    private static final String FILE_NAME = "zeroone_wakelocks.json";
    private static final long PERSIST_INTERVAL_MS = 60_000L;
    private static final int MAX_TRACKED_TAGS = 120;

    private static final Set<String> PROTECTED_PACKAGES = Set.of(
            "android",
            "com.android.systemui",
            "com.android.phone",
            "com.android.telecom",
            "com.android.bluetooth"
    );

    private static volatile boolean sInitialized;
    private static volatile boolean sEnabled;
    private static volatile Set<String> sBlockedTags = Collections.emptySet();
    private static final ConcurrentHashMap<String, TagStats> sSeenTags = new ConcurrentHashMap<>();
    private static volatile long sLastPersistElapsedMs;

    private static final class TagStats {
        final String tag;
        final String pkg;
        final AtomicInteger count = new AtomicInteger(0);
        final AtomicInteger blockedCount = new AtomicInteger(0);
        volatile long lastSeenMs;

        TagStats(String tag, String pkg) {
            this.tag = tag;
            this.pkg = pkg;
        }
    }

    private ZeroOneWakelockBlocker() {}

    static boolean shouldBlock(Context context, int flags, String tag, String packageName, int uid) {
        // Only ever filter PARTIAL_WAKE_LOCKs from non-critical callers
        if ((flags & PowerManager.WAKE_LOCK_LEVEL_MASK) != PowerManager.PARTIAL_WAKE_LOCK) {
            return false;
        }
        if (TextUtils.isEmpty(tag) || uid < Process.FIRST_APPLICATION_UID) {
            return false;
        }
        if (packageName != null && PROTECTED_PACKAGES.contains(packageName)) {
            return false;
        }
        String lower = tag.toLowerCase();
        if (lower.contains("audiomix") || lower.contains("telecom") || lower.contains("rilj")
                || lower.contains("alarm") || lower.contains("keyguard") || lower.contains("call")) {
            return false;
        }

        ensureInitialized(context);

        if (sSeenTags.size() < MAX_TRACKED_TAGS || sSeenTags.containsKey(tag)) {
            TagStats st = sSeenTags.computeIfAbsent(tag,
                    k -> new TagStats(k, packageName != null ? packageName : ""));
            st.count.incrementAndGet();
            st.lastSeenMs = System.currentTimeMillis();
            boolean blocked = sEnabled && sBlockedTags.contains(tag);
            if (blocked) {
                st.blockedCount.incrementAndGet();
            }
            maybePersistAsync();
            return blocked;
        }
        return sEnabled && sBlockedTags.contains(tag);
    }

    private static void ensureInitialized(Context context) {
        if (sInitialized || context == null) return;
        synchronized (ZeroOneWakelockBlocker.class) {
            if (sInitialized) return;
            sInitialized = true;
            final Context appCtx = context.getApplicationContext() != null
                    ? context.getApplicationContext() : context;
            reload(appCtx);
            try {
                ContentResolver cr = appCtx.getContentResolver();
                ContentObserver obs = new ContentObserver(BackgroundThread.getHandler()) {
                    @Override
                    public void onChange(boolean selfChange) {
                        reload(appCtx);
                    }
                };
                cr.registerContentObserver(
                        Settings.System.getUriFor(Settings.System.ZEROONE_WAKELOCK_BLOCK_ENABLED),
                        false, obs, UserHandle.USER_ALL);
                cr.registerContentObserver(
                        Settings.System.getUriFor(Settings.System.ZEROONE_WAKELOCK_BLOCK_TAGS),
                        false, obs, UserHandle.USER_ALL);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void reload(Context context) {
        try {
            ContentResolver cr = context.getContentResolver();
            sEnabled = Settings.System.getIntForUser(
                    cr, Settings.System.ZEROONE_WAKELOCK_BLOCK_ENABLED, 0, UserHandle.USER_CURRENT) == 1;
            String raw = Settings.System.getStringForUser(
                    cr, Settings.System.ZEROONE_WAKELOCK_BLOCK_TAGS, UserHandle.USER_CURRENT);
            if (TextUtils.isEmpty(raw)) {
                sBlockedTags = Collections.emptySet();
            } else {
                Set<String> set = new HashSet<>();
                for (String token : raw.split("\\|")) {
                    String t = token.trim();
                    if (!t.isEmpty()) set.add(t);
                }
                sBlockedTags = set;
            }
        } catch (Throwable ignored) {
        }
    }

    private static void maybePersistAsync() {
        long now = SystemClock.elapsedRealtime();
        if (now - sLastPersistElapsedMs < PERSIST_INTERVAL_MS) return;
        sLastPersistElapsedMs = now;
        BackgroundThread.getHandler().post(ZeroOneWakelockBlocker::persistToDisk);
    }

    private static void persistToDisk() {
        try {
            List<TagStats> list = new ArrayList<>(sSeenTags.values());
            list.sort((a, b) -> Integer.compare(b.count.get(), a.count.get()));
            JSONArray arr = new JSONArray();
            int limit = Math.min(60, list.size());
            for (int i = 0; i < limit; i++) {
                TagStats st = list.get(i);
                JSONObject o = new JSONObject();
                o.put("tag", st.tag);
                o.put("pkg", st.pkg);
                o.put("count", st.count.get());
                o.put("blocked", st.blockedCount.get());
                o.put("lastSeen", st.lastSeenMs);
                arr.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("tags", arr);
            File f = new File(Environment.getDataSystemDirectory(), FILE_NAME);
            AtomicFile atomic = new AtomicFile(f);
            FileOutputStream fos = atomic.startWrite();
            try {
                fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
                fos.flush();
                atomic.finishWrite(fos);
                FileUtils.setPermissions(f, 0660, Process.SYSTEM_UID, Process.SYSTEM_UID);
            } catch (Throwable t) {
                atomic.failWrite(fos);
            }
        } catch (Throwable ignored) {
        }
    }
}
