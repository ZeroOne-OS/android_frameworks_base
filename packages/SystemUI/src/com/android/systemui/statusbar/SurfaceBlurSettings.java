/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar;

import android.content.ContentResolver;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.Settings;

import com.android.internal.graphics.ColorUtils;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-memory cache and observer for per-surface blur intensity and opacity settings (shade,
 * heads-up notifications, and volume panel). Keeps hot draw/bind paths free of binder calls.
 */
public final class SurfaceBlurSettings {

    public static final int DEFAULT_INTENSITY = 100;
    public static final int DEFAULT_OPACITY = -1;
    public static final int DEFAULT_CORNER_RADIUS_DP = -1;

    private static volatile int sShadeOpacity = DEFAULT_OPACITY;
    private static volatile int sHeadsUpBlurIntensity = DEFAULT_INTENSITY;
    private static volatile int sHeadsUpOpacity = DEFAULT_OPACITY;
    private static volatile int sHeadsUpCornerRadiusDp = DEFAULT_CORNER_RADIUS_DP;
    private static volatile int sVolumeBlurIntensity = DEFAULT_INTENSITY;
    private static volatile int sVolumeOpacity = DEFAULT_OPACITY;

    private static final CopyOnWriteArrayList<Runnable> sShadeListeners =
            new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Runnable> sHeadsUpListeners =
            new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Runnable> sVolumeListeners =
            new CopyOnWriteArrayList<>();

    private SurfaceBlurSettings() {}

    public static int getShadeOpacity() {
        return sShadeOpacity;
    }

    public static int getHeadsUpBlurIntensity() {
        return sHeadsUpBlurIntensity;
    }

    public static int getHeadsUpOpacity() {
        return sHeadsUpOpacity;
    }

    public static int getHeadsUpCornerRadiusDp() {
        return sHeadsUpCornerRadiusDp;
    }

    public static int getVolumeBlurIntensity() {
        return sVolumeBlurIntensity;
    }

    public static int getVolumeOpacity() {
        return sVolumeOpacity;
    }

    public static int scaleRadius(int baseRadiusPx, int intensityPct) {
        if (baseRadiusPx <= 0 || intensityPct <= 0) {
            return 0;
        }
        if (intensityPct == DEFAULT_INTENSITY) {
            return baseRadiusPx;
        }
        return Math.max(1, Math.round(baseRadiusPx * (intensityPct / 100f)));
    }

    public static int applyOpacity(int baseColor, int opacityPct) {
        if (opacityPct < 0) {
            return baseColor;
        }
        int clamped = Math.max(0, Math.min(100, opacityPct));
        int alpha = Math.round(clamped * 255f / 100f);
        return ColorUtils.setAlphaComponent(baseColor, alpha);
    }

    public static void addShadeOpacityListener(Runnable listener) {
        sShadeListeners.addIfAbsent(listener);
    }

    public static void removeShadeOpacityListener(Runnable listener) {
        sShadeListeners.remove(listener);
    }

    public static void addHeadsUpBlurListener(Runnable listener) {
        sHeadsUpListeners.addIfAbsent(listener);
    }

    public static void removeHeadsUpBlurListener(Runnable listener) {
        sHeadsUpListeners.remove(listener);
    }

    public static void addVolumeBlurListener(Runnable listener) {
        sVolumeListeners.addIfAbsent(listener);
    }

    public static void removeVolumeBlurListener(Runnable listener) {
        sVolumeListeners.remove(listener);
    }

    /** Starts observing all per-surface blur/opacity keys; called once from CentralSurfacesImpl. */
    public static void observe(ContentResolver resolver) {
        Uri shadeOpacityUri = Settings.System.getUriFor(Settings.System.SHADE_BLUR_OPACITY);
        Uri headsUpBlurUri = Settings.System.getUriFor(Settings.System.HEADS_UP_BLUR_INTENSITY);
        Uri headsUpOpacityUri = Settings.System.getUriFor(Settings.System.HEADS_UP_BLUR_OPACITY);
        Uri headsUpCornerUri = Settings.System.getUriFor(Settings.System.HEADS_UP_CORNER_RADIUS);
        Uri volumeBlurUri = Settings.System.getUriFor(Settings.System.VOLUME_BLUR_INTENSITY);
        Uri volumeOpacityUri = Settings.System.getUriFor(Settings.System.VOLUME_BLUR_OPACITY);

        ContentObserver observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                boolean notifyShade = false;
                boolean notifyHeadsUp = false;
                boolean notifyVolume = false;

                if (uri == null || uri.equals(shadeOpacityUri)) {
                    int val = clampOpacity(Settings.System.getIntForUser(
                            resolver, Settings.System.SHADE_BLUR_OPACITY,
                            DEFAULT_OPACITY, UserHandle.USER_CURRENT));
                    if (val != sShadeOpacity) {
                        sShadeOpacity = val;
                        notifyShade = true;
                    }
                }
                if (uri == null || uri.equals(headsUpBlurUri)) {
                    int val = clampIntensity(Settings.System.getIntForUser(
                            resolver, Settings.System.HEADS_UP_BLUR_INTENSITY,
                            DEFAULT_INTENSITY, UserHandle.USER_CURRENT));
                    if (val != sHeadsUpBlurIntensity) {
                        sHeadsUpBlurIntensity = val;
                        notifyHeadsUp = true;
                    }
                }
                if (uri == null || uri.equals(headsUpOpacityUri)) {
                    int val = clampOpacity(Settings.System.getIntForUser(
                            resolver, Settings.System.HEADS_UP_BLUR_OPACITY,
                            DEFAULT_OPACITY, UserHandle.USER_CURRENT));
                    if (val != sHeadsUpOpacity) {
                        sHeadsUpOpacity = val;
                        notifyHeadsUp = true;
                    }
                }
                if (uri == null || uri.equals(headsUpCornerUri)) {
                    int val = clampCornerRadiusDp(Settings.System.getIntForUser(
                            resolver, Settings.System.HEADS_UP_CORNER_RADIUS,
                            DEFAULT_CORNER_RADIUS_DP, UserHandle.USER_CURRENT));
                    if (val != sHeadsUpCornerRadiusDp) {
                        sHeadsUpCornerRadiusDp = val;
                        notifyHeadsUp = true;
                    }
                }
                if (uri == null || uri.equals(volumeBlurUri)) {
                    int val = clampIntensity(Settings.System.getIntForUser(
                            resolver, Settings.System.VOLUME_BLUR_INTENSITY,
                            DEFAULT_INTENSITY, UserHandle.USER_CURRENT));
                    if (val != sVolumeBlurIntensity) {
                        sVolumeBlurIntensity = val;
                        notifyVolume = true;
                    }
                }
                if (uri == null || uri.equals(volumeOpacityUri)) {
                    int val = clampOpacity(Settings.System.getIntForUser(
                            resolver, Settings.System.VOLUME_BLUR_OPACITY,
                            DEFAULT_OPACITY, UserHandle.USER_CURRENT));
                    if (val != sVolumeOpacity) {
                        sVolumeOpacity = val;
                        notifyVolume = true;
                    }
                }

                if (notifyShade && !selfChange) {
                    for (Runnable r : sShadeListeners) {
                        r.run();
                    }
                }
                if (notifyHeadsUp && !selfChange) {
                    for (Runnable r : sHeadsUpListeners) {
                        r.run();
                    }
                }
                if (notifyVolume && !selfChange) {
                    for (Runnable r : sVolumeListeners) {
                        r.run();
                    }
                }
            }
        };

        resolver.registerContentObserver(shadeOpacityUri, false, observer, UserHandle.USER_ALL);
        resolver.registerContentObserver(headsUpBlurUri, false, observer, UserHandle.USER_ALL);
        resolver.registerContentObserver(headsUpOpacityUri, false, observer, UserHandle.USER_ALL);
        resolver.registerContentObserver(headsUpCornerUri, false, observer, UserHandle.USER_ALL);
        resolver.registerContentObserver(volumeBlurUri, false, observer, UserHandle.USER_ALL);
        resolver.registerContentObserver(volumeOpacityUri, false, observer, UserHandle.USER_ALL);
        observer.onChange(true, null);
    }

    private static int clampIntensity(int value) {
        return Math.max(0, Math.min(200, value));
    }

    private static int clampOpacity(int value) {
        if (value < 0) return DEFAULT_OPACITY;
        return Math.min(100, value);
    }

    private static int clampCornerRadiusDp(int value) {
        if (value < 0) return DEFAULT_CORNER_RADIUS_DP;
        return Math.min(32, value);
    }
}
