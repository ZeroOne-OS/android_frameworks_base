/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.notification;

import android.app.Notification;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Environment;
import android.os.FileUtils;
import android.os.Process;
import android.os.UserHandle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.AtomicFile;
import android.util.Slog;

import com.android.internal.os.BackgroundThread;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Local privacy-respecting Notification Vault that archives posted notifications and detects
 * retracted/deleted messages (both in-place "This message was deleted" replacements and rapid
 * {@code REASON_APP_CANCEL} removals), persisting atomically to
 * {@code /data/system/zeroone_notif_vault.json} (0660 system:system).
 */
final class ZeroOneNotificationVault {

    private static final String TAG = "ZeroOneNotifVault";
    private static final String FILE_NAME = "zeroone_notif_vault.json";
    private static final int MAX_ENTRIES = 400;
    private static final long RETRACT_WINDOW_MS = 15L * 60_000L; // 15 minutes
    private static final long PERSIST_DEBOUNCE_MS = 2500L;

    private static final String[] DELETED_MARKERS = new String[] {
            "this message was deleted",
            "you deleted this message",
            "pesan ini telah dihapus",
            "anda menghapus pesan ini",
            "message deleted",
            "pesan dihapus",
    };

    private final Context mContext;
    private final File mFile;
    private final Object mLock = new Object();

    private final List<VaultEntry> mEntries = new ArrayList<>();
    private final Set<String> mExcludedPackages = new HashSet<>();
    private boolean mEnabled = true;
    private int mRetentionDays = 14;
    private boolean mLoaded;
    private long mLastWrittenModifiedMs;
    private long mClearedAtMs;
    private boolean mPersistScheduled;

    ZeroOneNotificationVault(Context context) {
        mContext = context;
        mFile = new File(Environment.getDataSystemDirectory(), FILE_NAME);
    }

    void onBootCompleted() {
        BackgroundThread.getHandler().post(() -> {
            synchronized (mLock) {
                reloadSettingsLocked();
                loadFromDiskLocked();
            }
            ContentResolver cr = mContext.getContentResolver();
            ContentObserver obs = new ContentObserver(BackgroundThread.getHandler()) {
                @Override
                public void onChange(boolean selfChange) {
                    synchronized (mLock) {
                        reloadSettingsLocked();
                    }
                }
            };
            cr.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.ZEROONE_NOTIF_VAULT_ENABLED),
                    false, obs, UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.ZEROONE_NOTIF_VAULT_RETENTION_DAYS),
                    false, obs, UserHandle.USER_ALL);
            cr.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.ZEROONE_NOTIF_VAULT_EXCLUDED),
                    false, obs, UserHandle.USER_ALL);
        });
    }

    void onNotificationPosted(NotificationRecord r) {
        if (r == null) return;
        StatusBarNotification sbn = r.getSbn();
        if (sbn == null) return;
        Notification n = sbn.getNotification();
        if (n == null) return;

        // Skip ongoing/foreground services, group summaries, and media players
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0
                || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0
                || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
            return;
        }
        String pkg = sbn.getPackageName();
        if (TextUtils.isEmpty(pkg) || "android".equals(pkg) || "com.android.systemui".equals(pkg)) {
            return;
        }

        Bundle extras = n.extras;
        if (extras == null) return;
        String title = safeStr(extras.getCharSequence(Notification.EXTRA_TITLE));
        String convTitle = safeStr(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE));
        String text = safeStr(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        if (text.isEmpty()) {
            text = safeStr(extras.getCharSequence(Notification.EXTRA_TEXT));
        }
        if (title.isEmpty() && text.isEmpty()) return;

        // Truncate overly huge payloads
        if (title.length() > 160) title = title.substring(0, 160);
        if (text.length() > 600) text = text.substring(0, 600);
        if (convTitle.length() > 120) convTitle = convTitle.substring(0, 120);

        final String fPkg = pkg;
        final String fKey = sbn.getKey();
        final String fTitle = title;
        final String fText = text;
        final String fConv = convTitle;
        final long now = System.currentTimeMillis();

        BackgroundThread.getHandler().post(() -> handlePostedAsync(fPkg, fKey, fTitle, fText, fConv, now));
    }

    void onNotificationRemoved(NotificationRecord r, int reason) {
        if (r == null) return;
        if (reason != NotificationListenerService.REASON_APP_CANCEL
                && reason != NotificationListenerService.REASON_APP_CANCEL_ALL) {
            return;
        }
        StatusBarNotification sbn = r.getSbn();
        if (sbn == null) return;
        final String key = sbn.getKey();
        final long now = System.currentTimeMillis();
        BackgroundThread.getHandler().post(() -> handleAppCancelAsync(key, now));
    }

    private void handlePostedAsync(
            String pkg, String key, String title, String text, String convTitle, long now) {
        synchronized (mLock) {
            if (!mEnabled || mExcludedPackages.contains(pkg)) return;
            if (!mLoaded) loadFromDiskLocked();
            syncExternalEditsLocked();

            // Check if this is an in-place "This message was deleted" replacement for an earlier entry
            if (isDeletedMarker(text)) {
                for (int i = 0; i < Math.min(40, mEntries.size()); i++) {
                    VaultEntry prev = mEntries.get(i);
                    if (prev.pkg.equals(pkg)
                            && (prev.key.equals(key) || prev.title.equals(title))
                            && !prev.retracted
                            && (now - prev.timestamp) <= RETRACT_WINDOW_MS) {
                        prev.retracted = true;
                        prev.retractedAt = now;
                        schedulePersistLocked();
                        return;
                    }
                }
                return;
            }

            // Deduplicate identical consecutive notification updates from same package
            for (int i = 0; i < Math.min(12, mEntries.size()); i++) {
                VaultEntry prev = mEntries.get(i);
                if (prev.pkg.equals(pkg) && prev.title.equals(title) && prev.text.equals(text)
                        && (now - prev.timestamp) < 60_000L) {
                    return;
                }
            }

            VaultEntry entry = new VaultEntry();
            entry.id = now ^ (key != null ? key.hashCode() : 0);
            entry.pkg = pkg;
            entry.key = key != null ? key : "";
            entry.title = title;
            entry.text = text;
            entry.conversation = convTitle;
            entry.timestamp = now;
            entry.retracted = false;
            entry.pinned = false;
            mEntries.add(0, entry);
            pruneLocked(now);
            schedulePersistLocked();
        }
    }

    private void handleAppCancelAsync(String key, long now) {
        if (TextUtils.isEmpty(key)) return;
        synchronized (mLock) {
            if (!mEnabled || !mLoaded) return;
            for (int i = 0; i < Math.min(30, mEntries.size()); i++) {
                VaultEntry e = mEntries.get(i);
                if (key.equals(e.key) && !e.retracted && (now - e.timestamp) <= RETRACT_WINDOW_MS) {
                    e.retracted = true;
                    e.retractedAt = now;
                    schedulePersistLocked();
                    return;
                }
            }
        }
    }

    private void reloadSettingsLocked() {
        ContentResolver cr = mContext.getContentResolver();
        mEnabled = Settings.System.getIntForUser(
                cr, Settings.System.ZEROONE_NOTIF_VAULT_ENABLED, 1, UserHandle.USER_CURRENT) == 1;
        mRetentionDays = Math.max(1, Math.min(90, Settings.System.getIntForUser(
                cr, Settings.System.ZEROONE_NOTIF_VAULT_RETENTION_DAYS, 14, UserHandle.USER_CURRENT)));
        mExcludedPackages.clear();
        String raw = Settings.System.getStringForUser(
                cr, Settings.System.ZEROONE_NOTIF_VAULT_EXCLUDED, UserHandle.USER_CURRENT);
        if (!TextUtils.isEmpty(raw)) {
            for (String p : raw.split(",")) {
                String t = p.trim();
                if (!t.isEmpty()) mExcludedPackages.add(t);
            }
        }
    }

    private void pruneLocked(long now) {
        long cutoff = now - mRetentionDays * 86_400_000L;
        mEntries.removeIf(e -> !e.pinned && e.timestamp < cutoff);
        int unpinned = 0;
        for (int i = 0; i < mEntries.size(); ) {
            if (!mEntries.get(i).pinned) {
                unpinned++;
                if (unpinned > MAX_ENTRIES) {
                    mEntries.remove(i);
                    continue;
                }
            }
            i++;
        }
    }

    private void schedulePersistLocked() {
        if (mPersistScheduled) return;
        mPersistScheduled = true;
        BackgroundThread.getHandler().postDelayed(this::persistToDisk, PERSIST_DEBOUNCE_MS);
    }

    private void persistToDisk() {
        final String payload;
        synchronized (mLock) {
            mPersistScheduled = false;
            syncExternalEditsLocked();
            try {
                JSONObject root = new JSONObject();
                root.put("version", 1);
                if (mClearedAtMs > 0L) root.put("clearedAt", mClearedAtMs);
                JSONArray arr = new JSONArray();
                for (VaultEntry e : mEntries) arr.put(e.toJson());
                root.put("entries", arr);
                payload = root.toString();
            } catch (JSONException e) {
                Slog.w(TAG, "Failed to serialize notification vault", e);
                return;
            }
        }
        AtomicFile atomic = new AtomicFile(mFile);
        FileOutputStream fos = null;
        try {
            fos = atomic.startWrite();
            fos.write(payload.getBytes(StandardCharsets.UTF_8));
            fos.flush();
            atomic.finishWrite(fos);
            FileUtils.setPermissions(mFile, 0660, Process.SYSTEM_UID, Process.SYSTEM_UID);
            synchronized (mLock) {
                mLastWrittenModifiedMs = mFile.lastModified();
            }
        } catch (IOException e) {
            if (fos != null) atomic.failWrite(fos);
        }
    }

    private void loadFromDiskLocked() {
        mLoaded = true;
        if (!mFile.exists()) return;
        try {
            byte[] bytes = new AtomicFile(mFile).readFully();
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            mLastWrittenModifiedMs = mFile.lastModified();
            mClearedAtMs = root.optLong("clearedAt", 0L);
            mEntries.clear();
            JSONArray arr = root.optJSONArray("entries");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    VaultEntry e = VaultEntry.fromJson(o);
                    if (e != null) mEntries.add(e);
                }
            }
        } catch (Exception e) {
            Slog.w(TAG, "Failed to load notification vault", e);
        }
    }

    private void syncExternalEditsLocked() {
        if (!mFile.exists() || mFile.lastModified() <= mLastWrittenModifiedMs + 50L) return;
        try {
            byte[] bytes = new AtomicFile(mFile).readFully();
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            long diskCleared = root.optLong("clearedAt", 0L);
            if (diskCleared > mClearedAtMs) {
                mClearedAtMs = diskCleared;
                mEntries.removeIf(e -> !e.pinned && e.timestamp <= diskCleared);
            }
            // Also mirror pin/delete edits from ZeroOneHub cleanly
            JSONArray arr = root.optJSONArray("entries");
            if (arr != null) {
                Set<Long> diskPinned = new HashSet<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null && o.optBoolean("pinned", false)) {
                        diskPinned.add(o.optLong("id", 0L));
                    }
                }
                for (VaultEntry e : mEntries) {
                    e.pinned = diskPinned.contains(e.id);
                }
            }
            mLastWrittenModifiedMs = mFile.lastModified();
        } catch (Exception ignored) {
        }
    }

    private static boolean isDeletedMarker(String text) {
        String lower = text.toLowerCase(Locale.ROOT).trim();
        for (String marker : DELETED_MARKERS) {
            if (lower.contains(marker)) return true;
        }
        return false;
    }

    private static String safeStr(CharSequence cs) {
        return cs == null ? "" : cs.toString().trim();
    }

    private static final class VaultEntry {
        long id;
        String pkg;
        String key;
        String title;
        String text;
        String conversation;
        long timestamp;
        boolean retracted;
        long retractedAt;
        boolean pinned;

        JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("pkg", pkg);
            o.put("key", key);
            o.put("title", title);
            o.put("text", text);
            o.put("conversation", conversation);
            o.put("timestamp", timestamp);
            o.put("retracted", retracted);
            o.put("retractedAt", retractedAt);
            o.put("pinned", pinned);
            return o;
        }

        static VaultEntry fromJson(JSONObject o) {
            String pkg = o.optString("pkg", "");
            if (pkg.isEmpty()) return null;
            VaultEntry e = new VaultEntry();
            e.id = o.optLong("id", o.optLong("timestamp", 0L));
            e.pkg = pkg;
            e.key = o.optString("key", "");
            e.title = o.optString("title", "");
            e.text = o.optString("text", "");
            e.conversation = o.optString("conversation", "");
            e.timestamp = o.optLong("timestamp", 0L);
            e.retracted = o.optBoolean("retracted", false);
            e.retractedAt = o.optLong("retractedAt", 0L);
            e.pinned = o.optBoolean("pinned", false);
            return e;
        }
    }
}
