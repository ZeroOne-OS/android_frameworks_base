/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.wm;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;

import com.android.internal.os.BackgroundThread;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Per-app DPI & font-scale override cache applied during
 * {@link ActivityRecord#resolveOverrideConfiguration}.
 *
 * <p>Setting format ({@link Settings.System#ZEROONE_APP_DPI_CONFIG}):
 * {@code "pkg1:dpiPct:fontPct,pkg2:dpiPct:fontPct"} where percentages are clamped to
 * {@code [75, 135]} (100 = system default). Core system UI packages are permanently protected
 * so users can never soft-brick Settings, Launcher, or SystemUI.
 */
final class ZeroOneAppDisplayOverride {

    private static final Set<String> PROTECTED_PACKAGES = Set.of(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.launcher3",
            "com.android.phone"
    );

    private static final class OverrideEntry {
        final int dpiPct;
        final int fontPct;

        OverrideEntry(int dpiPct, int fontPct) {
            this.dpiPct = dpiPct;
            this.fontPct = fontPct;
        }
    }

    private static volatile boolean sInitialized;
    private static volatile Map<String, OverrideEntry> sOverrides = Collections.emptyMap();

    private ZeroOneAppDisplayOverride() {}

    static void applyIfNeeded(
            Context context,
            String packageName,
            Configuration parentConfig,
            Configuration resolvedConfig) {
        if (context == null || TextUtils.isEmpty(packageName) || parentConfig == null
                || resolvedConfig == null || PROTECTED_PACKAGES.contains(packageName)) {
            return;
        }
        ensureInitialized(context);
        OverrideEntry entry = sOverrides.get(packageName);
        if (entry == null) return;

        if (entry.dpiPct != 100 && parentConfig.densityDpi > 0) {
            int baseDpi = parentConfig.densityDpi;
            int targetDpi = Math.max(160, Math.min(720, Math.round(baseDpi * (entry.dpiPct / 100f))));
            if (targetDpi != baseDpi) {
                resolvedConfig.densityDpi = targetDpi;
                float ratio = (float) baseDpi / (float) targetDpi;
                if (parentConfig.screenWidthDp > 0) {
                    resolvedConfig.screenWidthDp = Math.max(240,
                            Math.round(parentConfig.screenWidthDp * ratio));
                }
                if (parentConfig.screenHeightDp > 0) {
                    resolvedConfig.screenHeightDp = Math.max(240,
                            Math.round(parentConfig.screenHeightDp * ratio));
                }
                if (parentConfig.smallestScreenWidthDp > 0) {
                    resolvedConfig.smallestScreenWidthDp = Math.max(240,
                            Math.round(parentConfig.smallestScreenWidthDp * ratio));
                }
            }
        }

        if (entry.fontPct != 100) {
            float baseFont = parentConfig.fontScale > 0f ? parentConfig.fontScale : 1.0f;
            float targetFont = Math.max(0.70f, Math.min(1.50f, baseFont * (entry.fontPct / 100f)));
            resolvedConfig.fontScale = targetFont;
        }
    }

    private static void ensureInitialized(Context context) {
        if (sInitialized) return;
        synchronized (ZeroOneAppDisplayOverride.class) {
            if (sInitialized) return;
            sInitialized = true;
            final Context appCtx = context.getApplicationContext() != null
                    ? context.getApplicationContext() : context;
            reload(appCtx);
            try {
                ContentResolver cr = appCtx.getContentResolver();
                cr.registerContentObserver(
                        Settings.System.getUriFor(Settings.System.ZEROONE_APP_DPI_CONFIG),
                        false,
                        new ContentObserver(BackgroundThread.getHandler()) {
                            @Override
                            public void onChange(boolean selfChange) {
                                reload(appCtx);
                            }
                        },
                        UserHandle.USER_ALL);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void reload(Context context) {
        try {
            String raw = Settings.System.getStringForUser(
                    context.getContentResolver(),
                    Settings.System.ZEROONE_APP_DPI_CONFIG,
                    UserHandle.USER_CURRENT);
            if (TextUtils.isEmpty(raw)) {
                sOverrides = Collections.emptyMap();
                return;
            }
            Map<String, OverrideEntry> next = new HashMap<>();
            for (String token : raw.split(",")) {
                String[] parts = token.trim().split(":");
                if (parts.length < 3 || parts[0].isEmpty()) continue;
                String pkg = parts[0].trim();
                if (PROTECTED_PACKAGES.contains(pkg)) continue;
                try {
                    int dpi = Math.max(75, Math.min(135, Integer.parseInt(parts[1].trim())));
                    int font = Math.max(75, Math.min(135, Integer.parseInt(parts[2].trim())));
                    if (dpi != 100 || font != 100) {
                        next.put(pkg, new OverrideEntry(dpi, font));
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            sOverrides = next.isEmpty() ? Collections.emptyMap() : next;
        } catch (Throwable ignored) {
        }
    }
}
