/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.display.color;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.ActivityTaskManager.RootTaskInfo;
import android.app.TaskStackListener;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.Slog;

import com.android.server.LocalServices;

/**
 * Unified, low-overhead display & foreground-app behavior controller for ZeroOne OS:
 * <ul>
 *   <li>User RGB white balance &amp; saturation calibration (matrix level 135)</li>
 *   <li>Per-app Reading Mode: E-Ink Grayscale / Warm Paper Sepia (matrix level 210)</li>
 *   <li>ZeroEngine In-Game Visual Filters: Shadow Boost / Esports Vivid / Night Grind (level 220)</li>
 *   <li>Per-app Auto-Rotate override (restores exact user rotation lock on exit)</li>
 *   <li>Per-app Keep Screen On / Auto-Caffeine (releases immediately on exit or screen off)</li>
 * </ul>
 *
 * <p>All state lives on the ColorDisplayService handler thread. Matrix slots never overlap
 * Night Light (100), Display White Balance (125), A11y Grayscale (200), Extra Dim (250),
 * or Color Inversion (300).
 */
final class ZeroOneDisplayBehaviorController {
    private static final String TAG = "ZeroOneDisplayBehavior";

    private static final int READING_OFF = 0;
    private static final int READING_GRAYSCALE = 1;
    private static final int READING_SEPIA = 2;

    private static final int GAME_FILTER_OFF = 0;
    private static final int GAME_FILTER_SHADOW_BOOST = 1;
    private static final int GAME_FILTER_ESPORTS_VIVID = 2;
    private static final int GAME_FILTER_NIGHT_GRIND = 3;

    // Rec.709 luminance coefficients (column-major 4x4 for SurfaceFlinger)
    private static final float[] MATRIX_GRAYSCALE = new float[] {
        0.2126f, 0.2126f, 0.2126f, 0f,
        0.7152f, 0.7152f, 0.7152f, 0f,
        0.0722f, 0.0722f, 0.0722f, 0f,
        0f,      0f,      0f,      1f,
    };

    private static final float[] MATRIX_WARM_SEPIA = buildReadingSepiaMatrix();
    private static final float[] MATRIX_SHADOW_BOOST = buildShadowBoostMatrix();
    private static final float[] MATRIX_ESPORTS_VIVID = buildEsportsVividMatrix();
    private static final float[] MATRIX_NIGHT_GRIND = buildNightGrindMatrix();

    private final Context mContext;
    private final Handler mHandler;
    private final Runnable mUpdateForeground = this::updateForegroundState;

    private final ArrayMap<String, Integer> mReadingModes = new ArrayMap<>();
    private final ArraySet<String> mAutoRotatePkgs = new ArraySet<>();
    private final ArraySet<String> mKeepScreenOnPkgs = new ArraySet<>();

    private boolean mStarted;
    private boolean mScreenInteractive = true;

    // Color calibration state
    private int mRedPct = 100;
    private int mGreenPct = 100;
    private int mBluePct = 100;
    private int mSatPct = 100;

    // Active game filter ("pkg=mode")
    private String mGameFilterPkg = "";
    private int mGameFilterMode = GAME_FILTER_OFF;

    // Applied matrix trackers so we skip redundant SurfaceFlinger transactions
    private int mAppliedReadingMode = READING_OFF;
    private int mAppliedGameFilter = GAME_FILTER_OFF;

    // Per-app auto-rotate state
    private boolean mRotationOverridden = false;
    private int mSavedUserRotation = 0;
    private boolean mUpdatingRotationSetting = false;

    // Per-app Keep Screen On wakelock
    private PowerManager.WakeLock mKeepOnWakeLock;

    ZeroOneDisplayBehaviorController(Context context, Handler handler) {
        mContext = context;
        mHandler = handler;
    }

    void start() {
        mHandler.post(this::startOnHandler);
    }

    private void startOnHandler() {
        if (mStarted) return;
        mStarted = true;

        final PowerManager pm = mContext.getSystemService(PowerManager.class);
        if (pm != null) {
            mScreenInteractive = pm.isInteractive();
            mKeepOnWakeLock = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ON_AFTER_RELEASE,
                    "ZeroOne:AutoCaffeine");
            mKeepOnWakeLock.setReferenceCounted(false);
        }

        final ContentResolver cr = mContext.getContentResolver();
        final ContentObserver settingsObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                reloadAllSettings();
            }
        };
        final String[] watchedKeys = new String[] {
            Settings.System.ZEROONE_COLOR_RGB,
            Settings.System.ZEROONE_COLOR_SATURATION,
            Settings.System.ZEROONE_APP_READING_MODES,
            Settings.System.ZEROONE_GAME_VISUAL_FILTER,
            Settings.System.ZEROONE_APP_AUTO_ROTATE,
            Settings.System.ZEROONE_APP_KEEP_SCREEN_ON,
        };
        for (String key : watchedKeys) {
            cr.registerContentObserver(
                    Settings.System.getUriFor(key), false, settingsObserver, UserHandle.USER_ALL);
        }

        // Watch manual Auto-Rotate changes so a user toggling QS Auto-Rotate always wins
        final ContentObserver rotationObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                if (mUpdatingRotationSetting) return;
                if (mRotationOverridden) {
                    final int userId = ActivityManager.getCurrentUser();
                    final int accel = Settings.System.getIntForUser(
                            cr, Settings.System.ACCELEROMETER_ROTATION, 0, userId);
                    if (accel == 0) {
                        // User explicitly locked rotation back off while inside app
                        mRotationOverridden = false;
                    }
                }
            }
        };
        cr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION),
                false, rotationObserver, UserHandle.USER_ALL);

        try {
            ActivityTaskManager.getService().registerTaskStackListener(new TaskStackListener() {
                @Override
                public void onTaskStackChanged() {
                    mHandler.removeCallbacks(mUpdateForeground);
                    mHandler.post(mUpdateForeground);
                }

                @Override
                public void onTaskFocusChanged(int taskId, boolean focused) {
                    onTaskStackChanged();
                }
            });
        } catch (RemoteException e) {
            Slog.w(TAG, "Cannot watch task stack", e);
        }

        final IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_USER_SWITCHED);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        mContext.registerReceiverForAllUsers(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                final String action = intent.getAction();
                if (Intent.ACTION_USER_SWITCHED.equals(action)) {
                    restoreRotationIfOverridden();
                    releaseKeepOnWakeLock();
                    reloadAllSettings();
                } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    mScreenInteractive = false;
                    releaseKeepOnWakeLock();
                } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    mScreenInteractive = true;
                    updateForegroundState();
                }
            }
        }, filter, null, mHandler);

        reloadAllSettings();
    }

    private void reloadAllSettings() {
        final ContentResolver cr = mContext.getContentResolver();
        final int userId = ActivityManager.getCurrentUser();

        // 1. RGB White Balance & Saturation
        parseRgb(Settings.System.getStringForUser(cr, Settings.System.ZEROONE_COLOR_RGB, userId));
        mSatPct = clampInt(Settings.System.getIntForUser(
                cr, Settings.System.ZEROONE_COLOR_SATURATION, 100, userId), 0, 150);
        applyGlobalColorMatrix();

        // 2. Per-app Reading Modes ("pkg=1,pkg2=2")
        mReadingModes.clear();
        final String readingRaw = Settings.System.getStringForUser(
                cr, Settings.System.ZEROONE_APP_READING_MODES, userId);
        if (readingRaw != null && !readingRaw.isEmpty()) {
            for (String entry : readingRaw.split(",")) {
                final int eq = entry.indexOf('=');
                if (eq <= 0) continue;
                final String pkg = entry.substring(0, eq).trim();
                try {
                    final int mode = Integer.parseInt(entry.substring(eq + 1).trim());
                    if (!pkg.isEmpty() && (mode == READING_GRAYSCALE || mode == READING_SEPIA)) {
                        mReadingModes.put(pkg, mode);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }

        // 3. Active ZeroEngine In-Game Visual Filter ("pkg=mode")
        mGameFilterPkg = "";
        mGameFilterMode = GAME_FILTER_OFF;
        final String gameRaw = Settings.System.getStringForUser(
                cr, Settings.System.ZEROONE_GAME_VISUAL_FILTER, userId);
        if (gameRaw != null && !gameRaw.isEmpty()) {
            final int eq = gameRaw.indexOf('=');
            if (eq > 0) {
                final String pkg = gameRaw.substring(0, eq).trim();
                try {
                    final int mode = Integer.parseInt(gameRaw.substring(eq + 1).trim());
                    if (!pkg.isEmpty() && mode >= GAME_FILTER_SHADOW_BOOST
                            && mode <= GAME_FILTER_NIGHT_GRIND) {
                        mGameFilterPkg = pkg;
                        mGameFilterMode = mode;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }

        // 4. Per-app Auto-Rotate
        mAutoRotatePkgs.clear();
        parsePackageSet(Settings.System.getStringForUser(
                cr, Settings.System.ZEROONE_APP_AUTO_ROTATE, userId), mAutoRotatePkgs);

        // 5. Per-app Keep Screen On
        mKeepScreenOnPkgs.clear();
        parsePackageSet(Settings.System.getStringForUser(
                cr, Settings.System.ZEROONE_APP_KEEP_SCREEN_ON, userId), mKeepScreenOnPkgs);

        updateForegroundState();
    }

    private void updateForegroundState() {
        final String pkg = focusedPackage();

        // Reading Mode matrix (level 210)
        final int wantedReading = mReadingModes.isEmpty()
                ? READING_OFF : mReadingModes.getOrDefault(pkg, READING_OFF);
        if (wantedReading != mAppliedReadingMode) {
            mAppliedReadingMode = wantedReading;
            final DisplayTransformManager dtm = LocalServices.getService(DisplayTransformManager.class);
            if (dtm != null) {
                final float[] mat = switch (wantedReading) {
                    case READING_GRAYSCALE -> MATRIX_GRAYSCALE;
                    case READING_SEPIA -> MATRIX_WARM_SEPIA;
                    default -> null;
                };
                dtm.setColorMatrix(DisplayTransformManager.LEVEL_COLOR_MATRIX_ZEROONE_READING, mat);
            }
        }

        // ZeroEngine In-Game Visual Filter matrix (level 220)
        final int wantedGameFilter = (mGameFilterMode != GAME_FILTER_OFF && pkg.equals(mGameFilterPkg))
                ? mGameFilterMode : GAME_FILTER_OFF;
        if (wantedGameFilter != mAppliedGameFilter) {
            mAppliedGameFilter = wantedGameFilter;
            final DisplayTransformManager dtm = LocalServices.getService(DisplayTransformManager.class);
            if (dtm != null) {
                final float[] mat = switch (wantedGameFilter) {
                    case GAME_FILTER_SHADOW_BOOST -> MATRIX_SHADOW_BOOST;
                    case GAME_FILTER_ESPORTS_VIVID -> MATRIX_ESPORTS_VIVID;
                    case GAME_FILTER_NIGHT_GRIND -> MATRIX_NIGHT_GRIND;
                    default -> null;
                };
                dtm.setColorMatrix(DisplayTransformManager.LEVEL_COLOR_MATRIX_ZEROONE_GAME_FILTER, mat);
            }
        }

        // Per-App Auto-Rotate
        final boolean wantsRotate = !mAutoRotatePkgs.isEmpty() && mAutoRotatePkgs.contains(pkg);
        if (wantsRotate) {
            if (!mRotationOverridden) {
                final ContentResolver cr = mContext.getContentResolver();
                final int userId = ActivityManager.getCurrentUser();
                final int currentAccel = Settings.System.getIntForUser(
                        cr, Settings.System.ACCELEROMETER_ROTATION, 0, userId);
                if (currentAccel == 0) {
                    mSavedUserRotation = Settings.System.getIntForUser(
                            cr, Settings.System.USER_ROTATION, 0, userId);
                    mRotationOverridden = true;
                    setAccelerometerRotationInternal(cr, userId, 1);
                }
            }
        } else {
            restoreRotationIfOverridden();
        }

        // Per-App Keep Screen On (Auto-Caffeine)
        final boolean wantsKeepOn = mScreenInteractive
                && !mKeepScreenOnPkgs.isEmpty()
                && mKeepScreenOnPkgs.contains(pkg);
        if (wantsKeepOn) {
            acquireKeepOnWakeLock();
        } else {
            releaseKeepOnWakeLock();
        }
    }

    private void applyGlobalColorMatrix() {
        final DisplayTransformManager dtm = LocalServices.getService(DisplayTransformManager.class);
        if (dtm == null) return;
        if (mRedPct == 100 && mGreenPct == 100 && mBluePct == 100 && mSatPct == 100) {
            dtm.setColorMatrix(DisplayTransformManager.LEVEL_COLOR_MATRIX_ZEROONE_COLOR, null);
            return;
        }
        final float[] satMat = buildSaturationMatrix(mSatPct / 100f);
        final float[] rgbMat = new float[] {
            mRedPct / 100f, 0f, 0f, 0f,
            0f, mGreenPct / 100f, 0f, 0f,
            0f, 0f, mBluePct / 100f, 0f,
            0f, 0f, 0f, 1f,
        };
        final float[] combined = new float[16];
        Matrix.multiplyMM(combined, 0, rgbMat, 0, satMat, 0);
        dtm.setColorMatrix(DisplayTransformManager.LEVEL_COLOR_MATRIX_ZEROONE_COLOR, combined);
    }

    private void restoreRotationIfOverridden() {
        if (!mRotationOverridden) return;
        mRotationOverridden = false;
        final ContentResolver cr = mContext.getContentResolver();
        final int userId = ActivityManager.getCurrentUser();
        mUpdatingRotationSetting = true;
        try {
            Settings.System.putIntForUser(cr, Settings.System.USER_ROTATION,
                    mSavedUserRotation, userId);
            Settings.System.putIntForUser(cr, Settings.System.ACCELEROMETER_ROTATION,
                    0, userId);
        } finally {
            mUpdatingRotationSetting = false;
        }
    }

    private void setAccelerometerRotationInternal(ContentResolver cr, int userId, int enabled) {
        mUpdatingRotationSetting = true;
        try {
            Settings.System.putIntForUser(cr, Settings.System.ACCELEROMETER_ROTATION,
                    enabled, userId);
        } finally {
            mUpdatingRotationSetting = false;
        }
    }

    private void acquireKeepOnWakeLock() {
        if (mKeepOnWakeLock != null && !mKeepOnWakeLock.isHeld()) {
            // Safety cap of 4 hours so an abandoned screen can never stay on forever
            mKeepOnWakeLock.acquire(4L * 60L * 60L * 1000L);
        }
    }

    private void releaseKeepOnWakeLock() {
        if (mKeepOnWakeLock != null && mKeepOnWakeLock.isHeld()) {
            mKeepOnWakeLock.release();
        }
    }

    private String focusedPackage() {
        try {
            final RootTaskInfo info = ActivityTaskManager.getService().getFocusedRootTaskInfo();
            if (info != null && info.topActivity != null) {
                return info.topActivity.getPackageName();
            }
        } catch (RemoteException e) {
            Slog.w(TAG, "Cannot read focused task", e);
        }
        return "";
    }

    private void parseRgb(String raw) {
        mRedPct = 100;
        mGreenPct = 100;
        mBluePct = 100;
        if (raw == null || raw.isEmpty()) return;
        final String[] parts = raw.split(",");
        if (parts.length != 3) return;
        try {
            mRedPct = clampInt(Integer.parseInt(parts[0].trim()), 50, 100);
            mGreenPct = clampInt(Integer.parseInt(parts[1].trim()), 50, 100);
            mBluePct = clampInt(Integer.parseInt(parts[2].trim()), 50, 100);
        } catch (NumberFormatException ignored) {
        }
    }

    private static void parsePackageSet(String raw, ArraySet<String> out) {
        if (raw == null || raw.isEmpty()) return;
        for (String item : raw.split(",")) {
            final String pkg = item.trim();
            if (!pkg.isEmpty()) out.add(pkg);
        }
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float[] buildSaturationMatrix(float sat) {
        final float inv = 1f - sat;
        final float r = 0.2126f * inv;
        final float g = 0.7152f * inv;
        final float b = 0.0722f * inv;
        // Column-major 4x4 matrix
        return new float[] {
            r + sat, r,       r,       0f,
            g,       g + sat, g,       0f,
            b,       b,       b + sat, 0f,
            0f,      0f,      0f,      1f,
        };
    }

    private static float[] buildReadingSepiaMatrix() {
        final float[] sat = buildSaturationMatrix(0.32f);
        final float[] warm = new float[] {
            1.00f, 0f,    0f,    0f,
            0f,    0.94f, 0f,    0f,
            0f,    0f,    0.80f, 0f,
            0f,    0f,    0f,    1f,
        };
        final float[] out = new float[16];
        Matrix.multiplyMM(out, 0, warm, 0, sat, 0);
        return out;
    }

    private static float[] buildShadowBoostMatrix() {
        // Lift dark floor (+0.075) while keeping highlights crisp + slight saturation clarity
        final float[] sat = buildSaturationMatrix(1.12f);
        final float[] lift = new float[] {
            0.93f,  0f,     0f,     0f,
            0f,     0.93f,  0f,     0f,
            0f,     0f,     0.93f,  0f,
            0.075f, 0.075f, 0.075f, 1f,
        };
        final float[] out = new float[16];
        Matrix.multiplyMM(out, 0, lift, 0, sat, 0);
        return out;
    }

    private static float[] buildEsportsVividMatrix() {
        final float[] sat = buildSaturationMatrix(1.28f);
        final float[] contrast = new float[] {
            1.06f,  0f,     0f,     0f,
            0f,     1.06f,  0f,     0f,
            0f,     0f,     1.06f,  0f,
            -0.025f, -0.025f, -0.025f, 1f,
        };
        final float[] out = new float[16];
        Matrix.multiplyMM(out, 0, contrast, 0, sat, 0);
        return out;
    }

    private static float[] buildNightGrindMatrix() {
        final float[] sat = buildSaturationMatrix(0.92f);
        final float[] warm = new float[] {
            1.00f, 0f,    0f,    0f,
            0f,    0.90f, 0f,    0f,
            0f,    0f,    0.76f, 0f,
            0f,    0f,    0f,    1f,
        };
        final float[] out = new float[16];
        Matrix.multiplyMM(out, 0, warm, 0, sat, 0);
        return out;
    }
}
