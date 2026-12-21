/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.clipboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.Context;
import android.os.Binder;
import android.os.Environment;
import android.os.FileUtils;
import android.os.Handler;
import android.os.PersistableBundle;
import android.os.Process;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Local Smart Clipboard History recorder driven by {@link ClipboardService}.
 *
 * <p>Strictly skips items marked {@link ClipDescription#EXTRA_IS_SENSITIVE} (password managers,
 * OTPs, incognito browsers) and trims entries beyond 40 unpinned clips while preserving pinned
 * templates indefinitely. Persisted atomically to
 * {@code /data/system/zeroone_clipboard_history.json} (0660 system:system).
 */
final class ZeroOneClipboardHistory {

    private static final String FILE_NAME = "zeroone_clipboard_history.json";
    private static final int MAX_UNPINNED = 40;
    private static final int MAX_TEXT_LENGTH = 2000;

    private static final Object sLock = new Object();

    private ZeroOneClipboardHistory() {}

    static void recordAsync(
            Context context,
            Handler workerHandler,
            int userId,
            ClipData clip,
            String sourcePackage) {
        if (context == null || workerHandler == null || clip == null || clip.getItemCount() <= 0) {
            return;
        }
        ClipDescription desc = clip.getDescription();
        if (desc != null) {
            PersistableBundle extras = desc.getExtras();
            if (extras != null && extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)) {
                return;
            }
        }
        CharSequence rawText = clip.getItemAt(0).getText();
        if (TextUtils.isEmpty(rawText)) return;
        String text = rawText.toString();
        if (text.trim().isEmpty()) return;
        if (text.length() > MAX_TEXT_LENGTH) {
            text = text.substring(0, MAX_TEXT_LENGTH);
        }

        final String finalText = text;
        final String pkg = sourcePackage != null ? sourcePackage : "";
        final long now = System.currentTimeMillis();
        workerHandler.post(() -> saveClip(context, userId, finalText, pkg, now));
    }

    private static void saveClip(
            Context context, int userId, String text, String pkg, long now) {
        final long ident = Binder.clearCallingIdentity();
        try {
            int enabled = Settings.System.getIntForUser(
                    context.getContentResolver(),
                    Settings.System.ZEROONE_CLIPBOARD_HISTORY_ENABLED,
                    1,
                    userId);
            if (enabled != 1) return;
        } catch (Throwable t) {
            return;
        } finally {
            Binder.restoreCallingIdentity(ident);
        }

        synchronized (sLock) {
            File file = new File(Environment.getDataSystemDirectory(), FILE_NAME);
            List<JSONObject> items = new ArrayList<>();
            if (file.exists()) {
                try {
                    byte[] bytes = new AtomicFile(file).readFully();
                    JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                    JSONArray arr = root.optJSONArray("items");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.optJSONObject(i);
                            if (o != null && !TextUtils.isEmpty(o.optString("text"))) {
                                items.add(o);
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }

            // Deduplicate identical text while preserving pin status
            boolean wasPinned = false;
            for (int i = items.size() - 1; i >= 0; i--) {
                if (text.equals(items.get(i).optString("text"))) {
                    wasPinned = wasPinned || items.get(i).optBoolean("pinned", false);
                    items.remove(i);
                }
            }

            try {
                JSONObject entry = new JSONObject();
                entry.put("id", now ^ text.hashCode());
                entry.put("text", text);
                entry.put("pkg", pkg);
                entry.put("timestamp", now);
                entry.put("pinned", wasPinned);
                items.add(0, entry);

                int unpinned = 0;
                for (int i = 0; i < items.size(); ) {
                    if (!items.get(i).optBoolean("pinned", false)) {
                        unpinned++;
                        if (unpinned > MAX_UNPINNED) {
                            items.remove(i);
                            continue;
                        }
                    }
                    i++;
                }

                JSONObject root = new JSONObject();
                root.put("version", 1);
                JSONArray out = new JSONArray();
                for (JSONObject o : items) out.put(o);
                root.put("items", out);

                AtomicFile atomic = new AtomicFile(file);
                FileOutputStream fos = atomic.startWrite();
                try {
                    fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                    atomic.finishWrite(fos);
                    FileUtils.setPermissions(file, 0660, Process.SYSTEM_UID, Process.SYSTEM_UID);
                } catch (Throwable t) {
                    atomic.failWrite(fos);
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
