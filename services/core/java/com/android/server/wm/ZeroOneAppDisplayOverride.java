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
    private static volatile Set<String> sCutoutPackages = Collections.emptySet();
    private static volatile Map<String, Integer> sOrientationOverrides = Collections.emptyMap();
    private static volatile Set<String> sRecentsHidePackages = Collections.emptySet();

    private ZeroOneAppDisplayOverride() {}

    static boolean shouldHideRecentsPreview(Context context, String packageName) {
        if (context == null || TextUtils.isEmpty(packageName)
                || PROTECTED_PACKAGES.contains(packageName)) {
            return false;
        }
        ensureInitialized(context);
        return sRecentsHidePackages.contains(packageName);
    }

    static boolean shouldForceCutout(Context context, String packageName) {
        if (context == null || TextUtils.isEmpty(packageName)
                || PROTECTED_PACKAGES.contains(packageName)) {
            return false;
        }
        ensureInitialized(context);
        return sCutoutPackages.contains(packageName);
    }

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
        Integer forcedOrient = sOrientationOverrides.get(packageName);
        if (forcedOrient != null && (forcedOrient == Configuration.ORIENTATION_PORTRAIT
                || forcedOrient == Configuration.ORIENTATION_LANDSCAPE)) {
            resolvedConfig.orientation = forcedOrient;
        }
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
                ContentObserver obs = new ContentObserver(BackgroundThread.getHandler()) {
                    @Override
                    public void onChange(boolean selfChange) {
                        reload(appCtx);
                    }
                };
                cr.registerContentObserver(
                        Settings.System.getUriFor(Settings.System.ZEROONE_APP_DPI_CONFIG),
                        false, obs, UserHandle.USER_ALL);
                cr.registerContentObserver(
                        Settings.System.getUriFor(Settings.System.ZEROONE_APP_CUTOUT_PACKAGES),
                        false, obs, UserHandle.USER_ALL);
                cr.registerContentObserver(
                        Settings.System.getUriFor(Settings.System.ZEROONE_APP_ORIENTATION_CONFIG),
                        false, obs, UserHandle.USER_ALL);
                cr.registerContentObserver(
                        Settings.System.getUriFor(Settings.System.ZEROONE_RECENTS_HIDE_PACKAGES),
                        false, obs, UserHandle.USER_ALL);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void reload(Context context) {
        try {
            ContentResolver cr = context.getContentResolver();
            String raw = Settings.System.getStringForUser(
                    cr, Settings.System.ZEROONE_APP_DPI_CONFIG, UserHandle.USER_CURRENT);
            if (TextUtils.isEmpty(raw)) {
                sOverrides = Collections.emptyMap();
            } else {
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
            }

            String cutoutRaw = Settings.System.getStringForUser(
                    cr, Settings.System.ZEROONE_APP_CUTOUT_PACKAGES, UserHandle.USER_CURRENT);
            if (TextUtils.isEmpty(cutoutRaw)) {
                sCutoutPackages = Collections.emptySet();
            } else {
                java.util.HashSet<String> set = new java.util.HashSet<>();
                for (String token : cutoutRaw.split(",")) {
                    String pkg = token.trim();
                    if (!pkg.isEmpty() && !PROTECTED_PACKAGES.contains(pkg)) set.add(pkg);
                }
                sCutoutPackages = set.isEmpty() ? Collections.emptySet() : set;
            }

            String orientRaw = Settings.System.getStringForUser(
                    cr, Settings.System.ZEROONE_APP_ORIENTATION_CONFIG, UserHandle.USER_CURRENT);
            if (TextUtils.isEmpty(orientRaw)) {
                sOrientationOverrides = Collections.emptyMap();
            } else {
                Map<String, Integer> map = new HashMap<>();
                for (String token : orientRaw.split(",")) {
                    String[] parts = token.trim().split(":");
                    if (parts.length == 2 && !parts[0].isEmpty()) {
                        String pkg = parts[0].trim();
                        if (PROTECTED_PACKAGES.contains(pkg)) continue;
                        try {
                            int ori = Integer.parseInt(parts[1].trim());
                            if (ori == Configuration.ORIENTATION_PORTRAIT
                                    || ori == Configuration.ORIENTATION_LANDSCAPE) {
                                map.put(pkg, ori);
                            }
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
                sOrientationOverrides = map.isEmpty() ? Collections.emptyMap() : map;
            }

            String hideRaw = Settings.System.getStringForUser(
                    cr, Settings.System.ZEROONE_RECENTS_HIDE_PACKAGES, UserHandle.USER_CURRENT);
            if (TextUtils.isEmpty(hideRaw)) {
                sRecentsHidePackages = Collections.emptySet();
            } else {
                java.util.HashSet<String> set = new java.util.HashSet<>();
                for (String token : hideRaw.split(",")) {
                    String pkg = token.trim();
                    if (!pkg.isEmpty() && !PROTECTED_PACKAGES.contains(pkg)) set.add(pkg);
                }
                sRecentsHidePackages = set.isEmpty() ? Collections.emptySet() : set;
            }
        } catch (Throwable ignored) {
        }
    }
}
