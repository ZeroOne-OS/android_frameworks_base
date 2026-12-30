/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.display.color;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.MathUtils;
import android.util.Slog;

import com.android.internal.R;
import com.android.server.LocalServices;
import com.android.server.twilight.TwilightManager;
import com.android.server.twilight.TwilightState;

import java.io.PrintWriter;
import java.time.LocalTime;

/**
 * Adaptive tone: makes the screen warmer the darker it is around the phone, and in the evening.
 *
 * <p>It does not measure the color of the light. The light sensor tells how bright it is, the time
 * of day whether that is daylight or a lamp, and the tone is an assumption made from both. In the
 * dark it is the color temperature the user chose, in bright light the normal white of the screen.
 *
 * <p>Color temperatures are handled in mired (1000000 / K), in which equal steps look equal. The
 * tone moves in steps too small to be seen, a few times per second, and nothing runs when it has
 * arrived. The light sensor is only used while the screen is on. Night Light sets a tone of its
 * own, so this one makes way for it.
 *
 * <p>All state lives on the ColorDisplayService handler thread.
 */
final class AdaptiveToneController implements SensorEventListener {
    private static final String TAG = "AdaptiveTone";

    // Set by ZeroEngine while a game of its game list is in front
    private static final String GAMING_MODE_ACTIVE = "ax_gaming_mode_active";

    private static final int NEUTRAL_CCT = 6500;
    // Up to here the colors are the ones of Night Light at the same temperature
    private static final int NIGHT_LIGHT_CCT = 4000;
    private static final int MIN_DARK_CCT = 2600;
    private static final int MAX_DARK_CCT = 5000;
    private static final int DEFAULT_DARK_CCT = 4100;
    private static final float NEUTRAL_MIRED = toMired(NEUTRAL_CCT);

    // How much of the tone for the dark is used at which light, by day and by night. A lamp is
    // warmer than daylight of the same brightness
    private static final float[] LUX = {0f, 1f, 5f, 20f, 80f, 300f, 1000f};
    private static final float[] DAY_SHARE = {1f, 0.95f, 0.7f, 0.4f, 0.22f, 0.14f, 0f};
    private static final float[] NIGHT_SHARE = {1f, 0.95f, 0.85f, 0.7f, 0.55f, 0.45f, 0.25f};
    // Without a light sensor only the time of day counts
    private static final float LUX_WITHOUT_SENSOR = 80f;

    private static final float SUNRISE_HOUR = 6f;
    private static final float SUNSET_HOUR = 18f;
    private static final long TWILIGHT_RAMP_MILLIS = 60 * 60 * 1000L;

    // A hand over the sensor for a moment must not show
    private static final float DARKENING_SECONDS = 8f;
    private static final float BRIGHTENING_SECONDS = 2f;
    private static final float LIGHT_SETTLED = 0.02f;

    // While the light changes, and once it is steady
    private static final float GOAL_HYSTERESIS_MIRED = 6f;
    private static final float STEADY_HYSTERESIS_MIRED = 1.5f;
    private static final float WARMING_MIRED_PER_SECOND = 10f;
    private static final float COOLING_MIRED_PER_SECOND = 20f;
    private static final float ARRIVED_MIRED = 0.3f;
    // For a switch the user made and for the first light after the screen was turned on. Night
    // Light takes as long to fade in or out
    private static final float QUICK_FADE_SECONDS = 3f;
    private static final long QUICK_STEP_MILLIS = 50;
    private static final long MOVE_STEP_MILLIS = 200;
    private static final long LIGHT_STEP_MILLIS = 500;
    private static final long COLOR_MODE_DELAY_MILLIS = 500;
    private static final long TIME_OF_DAY_CHECK_MILLIS = 5 * 60 * 1000L;
    // How long the tone for the dark is shown after the user moved its slider
    private static final long PREVIEW_MILLIS = 2500;
    private static final int SENSOR_PERIOD_MICROS = 500_000;

    private final Context mContext;
    private final Handler mHandler;
    private final Runnable mStep = this::step;
    private final Runnable mReloadColorMode = this::reloadColorMode;
    private final float[] mCoefficients = new float[9];
    private final float[] mMatrix = new float[16];

    private SensorManager mSensorManager;
    private Sensor mLightSensor;

    private boolean mStarted;
    private boolean mScreenOn;
    private boolean mEnabled;
    private boolean mNightLightOn;
    private boolean mGaming;
    private float mDarkMired = toMired(DEFAULT_DARK_CCT);

    // Whether the tone follows the light right now
    private boolean mFollowing;
    // The light as log(lux + 1), as measured and smoothed. Not valid until the first event
    private boolean mLightValid;
    private float mLight;
    private float mSmoothLight;

    private float mCurrentMired = NEUTRAL_MIRED;
    private float mGoalMired = NEUTRAL_MIRED;
    // Speed of a quick fade, 0 for the usual slow change
    private float mQuickMiredPerSecond;
    private long mPreviewUntil;
    private long mLastStepTime;
    // Nothing changes at the moment, the next step only looks at the time of day
    private boolean mIdle = true;

    AdaptiveToneController(Context context, Handler handler) {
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
        mScreenOn = pm == null || pm.isInteractive();
        mSensorManager = mContext.getSystemService(SensorManager.class);
        mLightSensor = mSensorManager == null
                ? null : mSensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);

        final ContentResolver cr = mContext.getContentResolver();
        final ContentObserver observer = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                onSettingChanged(uri);
            }
        };
        final Uri[] watched = new Uri[] {
            Settings.System.getUriFor(Settings.System.ZEROONE_ADAPTIVE_TONE),
            Settings.System.getUriFor(Settings.System.ZEROONE_ADAPTIVE_TONE_CCT),
            Settings.System.getUriFor(Settings.System.DISPLAY_COLOR_MODE),
            Settings.Secure.getUriFor(Settings.Secure.NIGHT_DISPLAY_ACTIVATED),
            Settings.Secure.getUriFor(GAMING_MODE_ACTIVE),
        };
        for (Uri uri : watched) {
            cr.registerContentObserver(uri, false, observer, UserHandle.USER_ALL);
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
                    readSettings();
                    updateFollowing();
                } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    onScreenOff();
                } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    mScreenOn = true;
                    updateFollowing();
                }
            }
        }, filter, null, mHandler);

        loadCoefficients();
        readSettings();
        updateFollowing();
    }

    private void readSettings() {
        final ContentResolver cr = mContext.getContentResolver();
        final int userId = ActivityManager.getCurrentUser();
        mEnabled = Settings.System.getIntForUser(
                cr, Settings.System.ZEROONE_ADAPTIVE_TONE, 0, userId) != 0;
        mDarkMired = toMired(MathUtils.constrain(Settings.System.getIntForUser(
                cr, Settings.System.ZEROONE_ADAPTIVE_TONE_CCT, DEFAULT_DARK_CCT, userId),
                MIN_DARK_CCT, MAX_DARK_CCT));
        mNightLightOn = Settings.Secure.getIntForUser(
                cr, Settings.Secure.NIGHT_DISPLAY_ACTIVATED, 0, userId) == 1;
        mGaming = Settings.Secure.getIntForUser(cr, GAMING_MODE_ACTIVE, 0, userId) != 0;
    }

    private void onSettingChanged(Uri uri) {
        if (Settings.System.getUriFor(Settings.System.DISPLAY_COLOR_MODE).equals(uri)) {
            // ColorDisplayService has to change the mode first
            mHandler.removeCallbacks(mReloadColorMode);
            mHandler.postDelayed(mReloadColorMode, COLOR_MODE_DELAY_MILLIS);
            return;
        }
        final float oldDarkMired = mDarkMired;
        readSettings();
        updateFollowing();
        if (mFollowing && oldDarkMired != mDarkMired) {
            preview();
        } else if (mFollowing && mLightValid && mIdle) {
            // The light can have changed during the game that just ended
            startSteps();
        }
    }

    private void onScreenOff() {
        mScreenOn = false;
        updateFollowing();
        mHandler.removeCallbacks(mStep);
        mIdle = true;
        mPreviewUntil = 0L;
        mQuickMiredPerSecond = 0f;
        // Nobody sees it, so finish at once what was on its way
        if (mCurrentMired != mGoalMired) {
            mCurrentMired = mGoalMired;
            apply();
        }
    }

    /** Starts or stops to follow the light, and fades to the normal white if it should not. */
    private void updateFollowing() {
        final boolean follow = mEnabled && !mNightLightOn && mScreenOn;
        if (follow != mFollowing) {
            mFollowing = follow;
            mLightValid = false;
            if (follow) {
                if (mLightSensor == null) {
                    onFirstLight((float) Math.log1p(LUX_WITHOUT_SENSOR));
                } else {
                    mSensorManager.registerListener(
                            this, mLightSensor, SENSOR_PERIOD_MICROS, mHandler);
                }
            } else if (mLightSensor != null) {
                mSensorManager.unregisterListener(this);
            }
        }
        if ((!mEnabled || mNightLightOn)
                && (mGoalMired != NEUTRAL_MIRED || mCurrentMired != NEUTRAL_MIRED)) {
            mPreviewUntil = 0L;
            mGoalMired = NEUTRAL_MIRED;
            startQuickFade();
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!mFollowing) {
            return;
        }
        final float light = (float) Math.log1p(Math.max(event.values[0], 0f));
        if (!mLightValid) {
            onFirstLight(light);
            return;
        }
        mLight = light;
        if (mIdle && Math.abs(mLight - mSmoothLight) > LIGHT_SETTLED) {
            startSteps();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private void onFirstLight(float light) {
        mLightValid = true;
        mLight = light;
        mSmoothLight = light;
        mGoalMired = getToneForLight();
        startQuickFade();
    }

    /** Shows the tone for the dark while the user chooses it. */
    private void preview() {
        mPreviewUntil = SystemClock.uptimeMillis() + PREVIEW_MILLIS;
        mCurrentMired = mDarkMired;
        apply();
        startSteps();
    }

    private void startQuickFade() {
        if (!mScreenOn) {
            mCurrentMired = mGoalMired;
            apply();
            return;
        }
        mQuickMiredPerSecond = Math.max(
                Math.abs(mGoalMired - mCurrentMired) / QUICK_FADE_SECONDS, 1f);
        startSteps();
    }

    private void startSteps() {
        mIdle = false;
        mLastStepTime = SystemClock.uptimeMillis();
        mHandler.removeCallbacks(mStep);
        mHandler.post(mStep);
    }

    private void step() {
        final long now = SystemClock.uptimeMillis();
        if (mPreviewUntil > now) {
            mHandler.postDelayed(mStep, mPreviewUntil - now);
            return;
        }
        final float seconds = MathUtils.constrain((now - mLastStepTime) / 1000f, 0f, 1f);
        mLastStepTime = now;

        if (mFollowing && mLightValid) {
            smoothLight(seconds);
            final float tone = getToneForLight();
            if (mPreviewUntil != 0L) {
                mPreviewUntil = 0L;
                mGoalMired = tone;
                mQuickMiredPerSecond = Math.max(
                        Math.abs(mGoalMired - mCurrentMired) / QUICK_FADE_SECONDS, 1f);
            } else if (!mGaming) {
                // In a game the hands often cover the light sensor, so the tone stays as it is
                final boolean steady = mSmoothLight == mLight;
                if (Math.abs(tone - mGoalMired)
                        >= (steady ? STEADY_HYSTERESIS_MIRED : GOAL_HYSTERESIS_MIRED)
                        || (steady && tone == NEUTRAL_MIRED)) {
                    mGoalMired = tone;
                }
            }
        }
        moveToGoal(seconds);
        scheduleNextStep();
    }

    private void smoothLight(float seconds) {
        if (Math.abs(mLight - mSmoothLight) <= LIGHT_SETTLED) {
            mSmoothLight = mLight;
            return;
        }
        final float time = mLight > mSmoothLight ? BRIGHTENING_SECONDS : DARKENING_SECONDS;
        mSmoothLight += (mLight - mSmoothLight) * (1f - (float) Math.exp(-seconds / time));
    }

    private void moveToGoal(float seconds) {
        final float distance = mGoalMired - mCurrentMired;
        if (distance == 0f) {
            mQuickMiredPerSecond = 0f;
            return;
        }
        final float speed = mQuickMiredPerSecond > 0f ? mQuickMiredPerSecond
                : distance > 0f ? WARMING_MIRED_PER_SECOND : COOLING_MIRED_PER_SECOND;
        // The first step after a pause must not be larger than the others
        final float step = speed * Math.min(seconds, MOVE_STEP_MILLIS / 1000f);
        if (Math.abs(distance) <= Math.max(step, ARRIVED_MIRED)) {
            mCurrentMired = mGoalMired;
            mQuickMiredPerSecond = 0f;
        } else {
            mCurrentMired += Math.signum(distance) * step;
        }
        apply();
    }

    private void scheduleNextStep() {
        final long delay;
        if (mCurrentMired != mGoalMired) {
            delay = mQuickMiredPerSecond > 0f ? QUICK_STEP_MILLIS : MOVE_STEP_MILLIS;
        } else if (mFollowing && mLightValid && mLight != mSmoothLight) {
            delay = LIGHT_STEP_MILLIS;
        } else {
            mIdle = true;
            if (!mFollowing) {
                return;
            }
            mHandler.postDelayed(mStep, TIME_OF_DAY_CHECK_MILLIS);
            return;
        }
        mIdle = false;
        mHandler.postDelayed(mStep, delay);
    }

    private float getToneForLight() {
        final float day = getDaylight();
        final float share = day * interpolate(DAY_SHARE) + (1f - day) * interpolate(NIGHT_SHARE);
        return MathUtils.lerp(NEUTRAL_MIRED, mDarkMired, share);
    }

    private float interpolate(float[] shares) {
        for (int i = 1; i < LUX.length; i++) {
            final float to = (float) Math.log1p(LUX[i]);
            if (mSmoothLight < to) {
                final float from = (float) Math.log1p(LUX[i - 1]);
                return MathUtils.lerp(shares[i - 1], shares[i],
                        (mSmoothLight - from) / (to - from));
            }
        }
        return shares[shares.length - 1];
    }

    /** 1 by day and 0 by night, with an hour in between after sunrise and before sunset. */
    private static float getDaylight() {
        final long sinceSunrise;
        final long untilSunset;
        // Only known while something else needs it, this does not ask for the location
        final TwilightManager twilight = LocalServices.getService(TwilightManager.class);
        final TwilightState state = twilight == null ? null : twilight.getLastTwilightState();
        if (state != null) {
            final long now = System.currentTimeMillis();
            sinceSunrise = now - state.sunriseTimeMillis();
            untilSunset = state.sunsetTimeMillis() - now;
        } else {
            final long timeOfDay = LocalTime.now().toNanoOfDay() / 1_000_000L;
            sinceSunrise = timeOfDay - (long) (SUNRISE_HOUR * 60 * 60 * 1000);
            untilSunset = (long) (SUNSET_HOUR * 60 * 60 * 1000) - timeOfDay;
        }
        return MathUtils.constrain(
                Math.min(sinceSunrise, untilSunset) / (float) TWILIGHT_RAMP_MILLIS, 0f, 1f);
    }

    private void reloadColorMode() {
        loadCoefficients();
        apply();
    }

    private void loadCoefficients() {
        final DisplayTransformManager dtm = LocalServices.getService(DisplayTransformManager.class);
        final String[] coefficients = mContext.getResources().getStringArray(
                dtm != null && dtm.needsLinearColorMatrix()
                        ? R.array.config_nightDisplayColorTemperatureCoefficients
                        : R.array.config_nightDisplayColorTemperatureCoefficientsNative);
        for (int i = 0; i < mCoefficients.length && i < coefficients.length; i++) {
            mCoefficients[i] = Float.parseFloat(coefficients[i]);
        }
    }

    private void apply() {
        final DisplayTransformManager dtm = LocalServices.getService(DisplayTransformManager.class);
        if (dtm == null) {
            Slog.w(TAG, "No DisplayTransformManager");
            return;
        }
        if (mCurrentMired == NEUTRAL_MIRED) {
            dtm.setColorMatrix(DisplayTransformManager.LEVEL_COLOR_MATRIX_ADAPTIVE_TONE, null);
            return;
        }
        final float cct = toMired(mCurrentMired);
        Matrix.setIdentityM(mMatrix, 0);
        mMatrix[0] = getChannel(0, cct);
        mMatrix[5] = getChannel(3, cct);
        mMatrix[10] = getChannel(6, cct);
        dtm.setColorMatrix(DisplayTransformManager.LEVEL_COLOR_MATRIX_ADAPTIVE_TONE, mMatrix);
    }

    /**
     * The polynomials of Night Light are made for low temperatures and are not quite white at
     * 6500 K, so the difference is added on the way there.
     */
    private float getChannel(int offset, float cct) {
        final float share = MathUtils.constrain(
                (cct - NIGHT_LIGHT_CCT) / (NEUTRAL_CCT - NIGHT_LIGHT_CCT), 0f, 1f);
        return MathUtils.constrain(getNightLightChannel(offset, cct)
                + share * (1f - getNightLightChannel(offset, NEUTRAL_CCT)), 0f, 1f);
    }

    private float getNightLightChannel(int offset, float cct) {
        return cct * cct * mCoefficients[offset] + cct * mCoefficients[offset + 1]
                + mCoefficients[offset + 2];
    }

    /** From K to mired, and back. */
    private static float toMired(float cct) {
        return 1_000_000f / cct;
    }

    void dump(PrintWriter pw) {
        pw.println("Adaptive tone:");
        pw.println("    Enabled: " + mEnabled + ", following the light: " + mFollowing);
        pw.println("    Color temp: " + Math.round(toMired(mCurrentMired)) + ", on the way to "
                + Math.round(toMired(mGoalMired)) + ", in the dark "
                + Math.round(toMired(mDarkMired)));
        pw.println("    Lux: " + (mLightValid ? Math.expm1(mLight) + ", smoothed "
                + Math.expm1(mSmoothLight) : "unknown") + ", daylight: " + getDaylight());
        pw.println("    Night Light: " + mNightLightOn + ", game: " + mGaming
                + ", screen on: " + mScreenOn + ", idle: " + mIdle);
    }
}
