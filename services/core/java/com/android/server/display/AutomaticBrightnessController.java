/*
 * Copyright (C) 2014 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.server.display;

import static android.hardware.display.DisplayManagerInternal.DisplayPowerRequest.POLICY_DOZE;

import static com.android.server.display.BrightnessMappingStrategy.INVALID_LUX;
import static com.android.server.display.config.DisplayBrightnessMappingConfig.autoBrightnessModeToString;

import android.annotation.IntDef;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.ActivityTaskManager;
import android.app.ActivityTaskManager.RootTaskInfo;
import android.app.IActivityTaskManager;
import android.app.TaskStackListener;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.graphics.Rect;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraManager;
import android.hardware.display.BrightnessConfiguration;
import android.hardware.display.DisplayManager;
import android.hardware.display.DisplayManagerInternal;
import android.hardware.display.DisplayManagerInternal.DisplayPowerRequest;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Message;
import android.os.PowerManager;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.Trace;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.ArraySet;
import android.util.EventLog;
import android.util.IndentingPrintWriter;
import android.util.MathUtils;
import android.util.Slog;
import android.util.SparseArray;
import android.util.Spline;
import android.util.TimeUtils;
import android.view.Display;
import android.view.DisplayInfo;
import android.view.InputEvent;
import android.view.InputEventReceiver;
import android.view.InputMonitor;
import android.view.MotionEvent;
import android.view.Surface;

import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.display.BrightnessSynchronizer;
import com.android.internal.os.BackgroundThread;
import com.android.server.EventLogTags;
import com.android.server.LocalServices;
import com.android.server.display.brightness.BrightnessEvent;
import com.android.server.display.brightness.clamper.BrightnessClamperController;
import com.android.server.display.config.AutoBrightnessConfigData;
import com.android.server.display.config.HysteresisLevels;

import java.io.PrintWriter;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Manages the associated display brightness when in auto-brightness mode. This is also
 * responsible for managing the brightness lux-nits mapping strategies. Internally also listens to
 * the LightSensor and adjusts the system brightness in case of changes in the surrounding lux.
 */
public class AutomaticBrightnessController {
    private static final String TAG = "AutomaticBrightnessController";

    private static final boolean DEBUG_PRETEND_LIGHT_SENSOR_ABSENT = false;

    public static final int AUTO_BRIGHTNESS_ENABLED = 1;
    public static final int AUTO_BRIGHTNESS_DISABLED = 2;
    public static final int AUTO_BRIGHTNESS_OFF_DUE_TO_DISPLAY_STATE = 3;

    @IntDef(prefix = { "AUTO_BRIGHTNESS_MODE_" }, value = {
            AUTO_BRIGHTNESS_MODE_DEFAULT,
            AUTO_BRIGHTNESS_MODE_IDLE,
            AUTO_BRIGHTNESS_MODE_DOZE,
            AUTO_BRIGHTNESS_MODE_BEDTIME_WEAR,
            AUTO_BRIGHTNESS_MODE_CHARGING
    })
    @Retention(RetentionPolicy.SOURCE)
    public @interface AutomaticBrightnessMode{}

    public static final int AUTO_BRIGHTNESS_MODE_DEFAULT = 0;
    public static final int AUTO_BRIGHTNESS_MODE_IDLE = 1;
    public static final int AUTO_BRIGHTNESS_MODE_DOZE = 2;
    public static final int AUTO_BRIGHTNESS_MODE_BEDTIME_WEAR = 3;
    public static final int AUTO_BRIGHTNESS_MODE_CHARGING = 4;
    public static final int AUTO_BRIGHTNESS_MODE_MAX = AUTO_BRIGHTNESS_MODE_CHARGING;

    // Number of consecutive invalid (negative) lux samples that triggers a forced
    // restart of the light sensor listener. See handleLightSensorEvent().
    private static final int INVALID_LUX_SAMPLE_RESTART_THRESHOLD = 5;

    // Maximum time to wait for any light sensor event (valid or invalid) before
    // assuming the sensor HAL has stopped delivering events entirely and forcing
    // a listener restart. See scheduleLightSensorWatchdog(). A sensor that stays silent after a
    // restart is given twice as long each time, up to the idle timeout.
    private static final long LIGHT_SENSOR_WATCHDOG_TIMEOUT_MILLIS = 3000;

    // The same for an on-change sensor that has reported its first value: it says nothing for as
    // long as the light stays the same, so silence is normal and only checked on now and then.
    private static final long LIGHT_SENSOR_WATCHDOG_IDLE_TIMEOUT_MILLIS = 60_000;

    // How long the current sensor reading is assumed to be valid beyond the current time.
    // This provides a bit of prediction, as well as ensures that the weight for the last sample is
    // non-zero, which in turn ensures that the total weight is non-zero.
    private static final long AMBIENT_LIGHT_PREDICTION_TIME_MILLIS = 100;

    // Debounce for sampling user-initiated changes in display brightness to ensure
    // the user is satisfied with the result before storing the sample.
    private static final int BRIGHTNESS_ADJUSTMENT_SAMPLE_DEBOUNCE_MILLIS = 10000;

    private static final long SHORT_TERM_MODEL_TIMEOUT_TIME_NOT_SET = -1;

    private static final int MSG_UPDATE_AMBIENT_LUX = 1;

    // Dual ALS policy (opt-in per device via IS_DEVICE_SUPPORT_DUAL_ALS -> ro.zeroone.dual_als.*);
    // persist.sys.display.dual_sensor_policy=false acts as a runtime debug kill-switch.
    private static final String PROP_DUAL_ALS_SUPPORTED = "ro.zeroone.dual_als.supported";
    private static final String PROP_DUAL_ALS_SENSOR_TYPE = "ro.zeroone.dual_als.sensor_type";
    private static final String PROP_DUAL_ALS_HBM_MIN_LUX = "ro.zeroone.dual_als.hbm_min_lux";
    private static final String PROP_DUAL_ALS_TOUCH_COVER_RECT =
            "ro.zeroone.dual_als.touch_cover_rect";
    private static final String PROP_MIUI_AMBIENT_POLICY = "persist.sys.display.dual_sensor_policy";
    // Default rear ALS sensor type (Xiaomi xiaomi.sensor.back_lux)
    private static final int MIUI_ASSIST_LIGHT_SENSOR_TYPE = 33171055;
    private static final int MSG_UPDATE_ASSIST_LUX = 100;
    private static final int MIUI_LUX_INVALID = 0;
    private static final int MIUI_USE_MAIN_SENSOR = 1;
    private static final int MIUI_USE_ASSIST_SENSOR = 2;
    // framework-ext-res (android.miui) defaults, onyx does not overlay them:
    // config_ambientBrighteningLux/Thresholds, config_ambientDarkeningLux/Thresholds
    private static final float[] MIUI_BRIGHTENING_LUX = {0f, 3f, 4f, 6f, 7f, 8f, 9f, 15f, 30f,
            600f, 1677.4f, 2000f, 2500f, 3000f, 8500f};
    private static final float[] MIUI_BRIGHTENING_THRESHOLDS = {2f, 6f, 8.51f, 13.66f, 14.84f,
            15.46f, 17.22f, 28.44f, 160f, 992.58f, 3000f, 4038.77f, 5738.77f, 7538.77f, 13038.8f};
    private static final float[] MIUI_DARKENING_LUX = {0f, 1f, 7f, 8f, 9f, 10f, 11f, 12f, 13f,
            14f, 15f, 30f, 199f, 200f, 360f, 600f, 1010.47f, 3000f, 20000f};
    private static final float[] MIUI_DARKENING_THRESHOLDS = {0f, 0.32f, 3.53f, 3.8f, 4.1f,
            4.45f, 4.82f, 5.2f, 5.58f, 6.05f, 6.9f, 15.83f, 34.31f, 41.39f, 45.34f, 216.99f, 600f,
            2052.56f, 10012f};
    // config_ratioForBrightenSmallThreshold, config_autoBrightnessSmallBrighteningLightDebounce
    private static final float MIUI_RATIO_FOR_BRIGHTEN_SMALL_THRESHOLD = 0.6f;
    private static final long MIUI_SMALL_BRIGHTENING_DEBOUNCE_MS = 5000;
    // highBrightnessMode minimumLux of the onyx displayconfig: above it every lux step counts
    private static final float MIUI_HBM_MINIMUM_LUX = 4475f;
    // HyperOS keeps 5 s of light samples, so a debounce may be longer than the horizon
    private static final long MIUI_RING_BUFFER_HORIZON_MS = 5000;
    // config_allow_fast_rate_time (MiuiFrameworkResOverlay), config_allow_fast_rate_ratio,
    // config_skip_transition_lux_value
    private static final long MIUI_ALLOW_FAST_RATE_TIME_MS = 3000;
    private static final float MIUI_ALLOW_FAST_RATE_RATIO = 0.6f;
    private static final float MIUI_SKIP_TRANSITION_LUX = 20f;
    // config_touch_cover_protection_rect (portrait, physical pixels) and
    // config_auto_brightness_touch_event_debounce of MiuiFrameworkResOverlay
    private static final int[] MIUI_TOUCH_COVER_RECT = {0, 0, 1440, 750};
    private static final long MIUI_TOUCH_EVENT_DEBOUNCE_MS = 1000;
    private static final long MIUI_TORCH_OFF_ASSIST_DELAY_MS = 1800;
    // How far the rear sensor may lift the lux above the front one, see effectiveAssistLux().
    // HyperOS takes the brighter sensor as it is, so a lamp behind the phone lights up the
    // screen in a dark room
    private static final float ASSIST_DIM_LUX = 30f;
    private static final float ASSIST_BRIGHT_LUX = 1000f;
    private static final float ASSIST_DARK_FRONT_MIN_LUX = 300f;
    private static final float ASSIST_DARK_FRONT_FULL_LUX = 3000f;
    private static final float ASSIST_LIT_FRONT_LUX = 10f;
    // In a game, darker front samples are dropped for 60 s after it starts and for 180 s after
    // the last touch over the ALS. HyperOS takes the games from a cloud list; here
    // ZeroEngine sets this while a game of its game list is in front
    private static final String MIUI_GAMING_MODE_ACTIVE = "ax_gaming_mode_active";
    private static final long MIUI_GAME_ENTER_DROP_MS = 60000;
    private static final long MIUI_GAME_TOUCH_DROP_MS = 180000;
    private static final int MSG_BRIGHTNESS_ADJUSTMENT_SAMPLE = 2;
    private static final int MSG_INVALIDATE_CURRENT_SHORT_TERM_MODEL = 3;
    private static final int MSG_UPDATE_FOREGROUND_APP = 4;
    private static final int MSG_UPDATE_FOREGROUND_APP_SYNC = 5;
    private static final int MSG_RUN_UPDATE = 6;
    private static final int MSG_INVALIDATE_PAUSED_SHORT_TERM_MODEL = 7;
    private static final int MSG_LIGHT_SENSOR_WATCHDOG = 8;

    // Callbacks for requesting updates to the display's power state
    private final Callbacks mCallbacks;

    // The sensor manager.
    private final SensorManager mSensorManager;

    // The light sensor, or null if not available or needed.
    private final Sensor mLightSensor;

    // The mapper to translate ambient lux to screen brightness in the range [0, 1.0].
    @NonNull
    private BrightnessMappingStrategy mCurrentBrightnessMapper;

    // A map of Brightness Mapping Strategies indexed by AutomaticBrightnessMode
    private final SparseArray<BrightnessMappingStrategy> mBrightnessMappingStrategyMap;

    // The minimum and maximum screen brightnesses.
    private final float mScreenBrightnessRangeMinimum;
    private final float mScreenBrightnessRangeMaximum;

    // How much to scale doze brightness by (should be (0, 1.0]).
    private final float mDozeScaleFactor;

    // Initial light sensor event rate in milliseconds.
    private final int mInitialLightSensorRate;

    // Steady-state light sensor event rate in milliseconds.
    private final int mNormalLightSensorRate;

    // The current light sensor event rate in milliseconds.
    private int mCurrentLightSensorRate;

    // Stability requirements in milliseconds for accepting a new brightness level.  This is used
    // for debouncing the light sensor.  Different constants are used to debounce the light sensor
    // when adapting to brighter or darker environments.  This parameter controls how quickly
    // brightness changes occur in response to an observed change in light level that exceeds the
    // hysteresis threshold.
    private final AutoBrightnessConfigData mAutoBrightnessConfigData;

    // If true immediately after the screen is turned on the controller will try to adjust the
    // brightness based on the current sensor reads. If false, the controller will collect more data
    // and only then decide whether to change brightness.
    private final boolean mResetAmbientLuxAfterWarmUpConfig;

    // Period of time in which to consider light samples for a short/long-term estimate of ambient
    // light in milliseconds.
    private final int mAmbientLightHorizonLong;
    private final int mAmbientLightHorizonShort;

    // The intercept used for the weighting calculation. This is used in order to keep all possible
    // weighting values positive.
    private final int mWeightingIntercept;

    // Configuration object for determining thresholds to change brightness dynamically
    private final HysteresisLevels mAmbientBrightnessThresholds;
    private final HysteresisLevels mScreenBrightnessThresholds;
    private final HysteresisLevels mAmbientBrightnessThresholdsIdle;
    private final HysteresisLevels mScreenBrightnessThresholdsIdle;

    private boolean mLoggingEnabled;

    // Amount of time to delay auto-brightness after screen on while waiting for
    // the light sensor to warm-up in milliseconds.
    // May be 0 if no warm-up is required.
    private int mLightSensorWarmUpTimeConfig;

    // Set to true if the light sensor is enabled.
    private boolean mLightSensorEnabled;

    // The time when the light sensor was enabled.
    private long mLightSensorEnableTime;

    // The currently accepted nominal ambient light level.
    private float mAmbientLux = INVALID_LUX;

    // The last calculated ambient light level (long time window).
    private float mSlowAmbientLux;

    // The last calculated ambient light level (short time window).
    private float mFastAmbientLux;

    // The last ambient lux value prior to passing the darkening or brightening threshold.
    private float mPreThresholdLux = INVALID_LUX;

    // True if mAmbientLux holds a valid value.
    private boolean mAmbientLuxValid;

    // The ambient light level threshold at which to brighten or darken the screen.
    private float mAmbientBrighteningThreshold;
    private float mAmbientDarkeningThreshold;

    // The last brightness value prior to passing the darkening or brightening threshold.
    private float mPreThresholdBrightness;

    // The screen brightness threshold at which to brighten or darken the screen.
    private float mScreenBrighteningThreshold;
    private float mScreenDarkeningThreshold;
    // The most recent light sample.
    private float mLastObservedLux;

    // The time of the most light recent sample.
    private long mLastObservedLuxTime;

    // The number of light samples collected since the light sensor was enabled.
    private int mRecentLightSamples;

    // The number of consecutive invalid (negative) lux samples received from the
    // light sensor. Used to detect a stuck/misbehaving sensor HAL and force a
    // listener restart in handleLightSensorEvent(). Reset to 0 on any valid sample.
    private int mConsecutiveInvalidLuxSamples;

    // A ring buffer containing all of the recent ambient light sensor readings.
    private AmbientLightRingBuffer mAmbientLightRingBuffer;

    // The handler
    private AutomaticBrightnessHandler mHandler;

    // The screen brightness level that has been chosen by the auto-brightness
    // algorithm.  The actual brightness should ramp towards this value.
    // We preserve this value even when we stop using the light sensor so
    // that we can quickly revert to the previous auto-brightness level
    // while the light sensor warms up.
    // Use PowerManager.BRIGHTNESS_INVALID_FLOAT if there is no current auto-brightness value
    // available.
    private float mScreenAutoBrightness = PowerManager.BRIGHTNESS_INVALID_FLOAT;

    // The screen brightness level before clamping and throttling. This value needs to be stored
    // for concurrent displays mode and passed to the additional displays which will do their own
    // clamping and throttling.
    private float mRawScreenAutoBrightness = PowerManager.BRIGHTNESS_INVALID_FLOAT;

    // The current display policy. This is useful, for example,  for knowing when we're dozing,
    // where the light sensor may not be available.
    private int mDisplayPolicy = DisplayPowerRequest.POLICY_OFF;

    private int mDisplayState = Display.STATE_UNKNOWN;

    // True if the normal brightness should be forced while device is dozing.
    private boolean mUseNormalBrightnessForDoze;

    // True if we are collecting a brightness adjustment sample, along with some data
    // for the initial state of the sample.
    private boolean mBrightnessAdjustmentSamplePending;
    private float mBrightnessAdjustmentSampleOldLux;
    private float mBrightnessAdjustmentSampleOldBrightness;

    // The short term models, current and previous. Eg, we might use the "paused" one to save out
    // the interactive short term model when switching to idle screen brightness mode, and
    // vice-versa.
    private final ShortTermModel mShortTermModel;
    private final ShortTermModel mPausedShortTermModel;
    private long mShortTermModelTimeoutTimeMillis = SHORT_TERM_MODEL_TIMEOUT_TIME_NOT_SET;
    private long mPausedShortTermModelTimeoutTimeMillis = SHORT_TERM_MODEL_TIMEOUT_TIME_NOT_SET;

    // Controls Brightness range.
    private final HighBrightnessModeController mHbmController;

    // Throttles (caps) maximum allowed brightness
    private final BrightnessClamperController mBrightnessClamperController;
    private boolean mIsBrightnessThrottled;

    // Context-sensitive brightness configurations require keeping track of the foreground app's
    // package name and category, which is done by registering a TaskStackListener to call back to
    // us onTaskStackChanged, and then using the ActivityTaskManager to get the foreground app's
    // package name and PackageManager to get its category (so might as well cache them).
    private String mForegroundAppPackageName;
    private String mPendingForegroundAppPackageName;
    private @ApplicationInfo.Category int mForegroundAppCategory;
    private @ApplicationInfo.Category int mPendingForegroundAppCategory;
    private TaskStackListenerImpl mTaskStackListener;
    private IActivityTaskManager mActivityTaskManager;
    private PackageManager mPackageManager;
    private Context mContext;
    private int mState = AUTO_BRIGHTNESS_DISABLED;

    private Clock mClock;
    private final Injector mInjector;

    private boolean mAutoBrightnessOneShot;

    private final MiuiAmbientPolicy mMiuiPolicy;
    private float mAmbientBrighteningSmallThreshold;

    AutomaticBrightnessController(Callbacks callbacks, Looper looper,
            SensorManager sensorManager, Sensor lightSensor,
            SparseArray<BrightnessMappingStrategy> brightnessMappingStrategyMap,
            int lightSensorWarmUpTime, float brightnessMin, float brightnessMax,
            float dozeScaleFactor, int lightSensorRate, int initialLightSensorRate,
            AutoBrightnessConfigData autoBrightnessConfigData,
            boolean resetAmbientLuxAfterWarmUpConfig, HysteresisLevels ambientBrightnessThresholds,
            HysteresisLevels screenBrightnessThresholds,
            HysteresisLevels ambientBrightnessThresholdsIdle,
            HysteresisLevels screenBrightnessThresholdsIdle, Context context,
            HighBrightnessModeController hbmController,
            BrightnessClamperController clamperController, int ambientLightHorizonShort,
            int ambientLightHorizonLong, float userLux, float userNits) {
        this(new Injector(), callbacks, looper, sensorManager, lightSensor,
                brightnessMappingStrategyMap, lightSensorWarmUpTime, brightnessMin, brightnessMax,
                dozeScaleFactor, lightSensorRate, initialLightSensorRate,
                autoBrightnessConfigData,
                resetAmbientLuxAfterWarmUpConfig, ambientBrightnessThresholds,
                screenBrightnessThresholds, ambientBrightnessThresholdsIdle,
                screenBrightnessThresholdsIdle, context, hbmController, clamperController,
                ambientLightHorizonShort, ambientLightHorizonLong, userLux, userNits
        );
    }

    @VisibleForTesting
    AutomaticBrightnessController(Injector injector, Callbacks callbacks, Looper looper,
            SensorManager sensorManager, Sensor lightSensor,
            SparseArray<BrightnessMappingStrategy> brightnessMappingStrategyMap,
            int lightSensorWarmUpTime, float brightnessMin, float brightnessMax,
            float dozeScaleFactor, int lightSensorRate, int initialLightSensorRate,
            AutoBrightnessConfigData autoBrightnessConfigData,
            boolean resetAmbientLuxAfterWarmUpConfig, HysteresisLevels ambientBrightnessThresholds,
            HysteresisLevels screenBrightnessThresholds,
            HysteresisLevels ambientBrightnessThresholdsIdle,
            HysteresisLevels screenBrightnessThresholdsIdle, Context context,
            HighBrightnessModeController hbmController,
            BrightnessClamperController clamperController, int ambientLightHorizonShort,
            int ambientLightHorizonLong, float userLux, float userNits) {
        mInjector = injector;
        mClock = injector.createClock();
        mContext = context;
        mCallbacks = callbacks;
        mSensorManager = sensorManager;
        mCurrentBrightnessMapper = brightnessMappingStrategyMap.get(AUTO_BRIGHTNESS_MODE_DEFAULT);
        mScreenBrightnessRangeMinimum = brightnessMin;
        mScreenBrightnessRangeMaximum = brightnessMax;
        mLightSensorWarmUpTimeConfig = lightSensorWarmUpTime;
        mDozeScaleFactor = dozeScaleFactor;
        mNormalLightSensorRate = lightSensorRate;
        mInitialLightSensorRate = initialLightSensorRate;
        mCurrentLightSensorRate = -1;
        mAutoBrightnessConfigData = autoBrightnessConfigData;
        mResetAmbientLuxAfterWarmUpConfig = resetAmbientLuxAfterWarmUpConfig;
        mAmbientLightHorizonLong = ambientLightHorizonLong;
        mAmbientLightHorizonShort = ambientLightHorizonShort;
        mWeightingIntercept = ambientLightHorizonLong;
        mAmbientBrightnessThresholds = ambientBrightnessThresholds;
        mAmbientBrightnessThresholdsIdle = ambientBrightnessThresholdsIdle;
        mScreenBrightnessThresholds = screenBrightnessThresholds;
        mScreenBrightnessThresholdsIdle = screenBrightnessThresholdsIdle;
        mShortTermModel = new ShortTermModel();
        mPausedShortTermModel = new ShortTermModel();
        mHandler = new AutomaticBrightnessHandler(looper);
        mAmbientLightRingBuffer =
            new AmbientLightRingBuffer(mNormalLightSensorRate, mAmbientLightHorizonLong, mClock);

        if (!DEBUG_PRETEND_LIGHT_SENSOR_ABSENT) {
            mLightSensor = lightSensor;
        }

        MiuiAmbientPolicy miuiPolicy = null;
        if (SystemProperties.getBoolean(PROP_DUAL_ALS_SUPPORTED, false)
                && SystemProperties.getBoolean(PROP_MIUI_AMBIENT_POLICY, true)) {
            Sensor assistSensor = resolveDualAlsAssistSensor(sensorManager);
            if (assistSensor != null) {
                miuiPolicy = new MiuiAmbientPolicy(assistSensor, looper);
            } else {
                Slog.w(TAG, "Dual ALS enabled but assist sensor not found (sensor_type="
                        + SystemProperties.get(PROP_DUAL_ALS_SENSOR_TYPE,
                                String.valueOf(MIUI_ASSIST_LIGHT_SENSOR_TYPE)) + ")");
            }
        }
        mMiuiPolicy = miuiPolicy;

        mActivityTaskManager = ActivityTaskManager.getService();
        mPackageManager = mContext.getPackageManager();
        mTaskStackListener = new TaskStackListenerImpl();
        mForegroundAppPackageName = null;
        mPendingForegroundAppPackageName = null;
        mForegroundAppCategory = ApplicationInfo.CATEGORY_UNDEFINED;
        mPendingForegroundAppCategory = ApplicationInfo.CATEGORY_UNDEFINED;
        mHbmController = hbmController;
        mBrightnessClamperController = clamperController;
        mBrightnessMappingStrategyMap = brightnessMappingStrategyMap;

        // Use the given short-term model
        if (userNits != BrightnessMappingStrategy.INVALID_NITS) {
            setScreenBrightnessByUser(userLux, getBrightnessFromNits(userNits));
        }
    }

    /**
     * Enable/disable logging.
     *
     * @param loggingEnabled
     *      Whether logging should be on/off.
     *
     * @return Whether the method succeeded or not.
     */
    public boolean setLoggingEnabled(boolean loggingEnabled) {
        if (mLoggingEnabled == loggingEnabled) {
            return false;
        }
        for (int i = 0; i < mBrightnessMappingStrategyMap.size(); i++) {
            mBrightnessMappingStrategyMap.valueAt(i).setLoggingEnabled(loggingEnabled);
        }
        mLoggingEnabled = loggingEnabled;
        return true;
    }

    public float getAutomaticScreenBrightness() {
        return getAutomaticScreenBrightness(null);
    }

    /**
     * @param brightnessEvent Holds details about how the brightness is calculated.
     *
     * @return The current automatic brightness recommended value. Populates brightnessEvent
     *         parameters with details about how the brightness was calculated.
     */
    public float getAutomaticScreenBrightness(BrightnessEvent brightnessEvent) {
        if (brightnessEvent != null) {
            brightnessEvent.setLux(
                    mAmbientLuxValid ? mAmbientLux : PowerManager.BRIGHTNESS_INVALID_FLOAT);
            if (mAmbientLightRingBuffer.size() > 0) {
                brightnessEvent.setLastReadLux(
                        mAmbientLightRingBuffer.getLux(mAmbientLightRingBuffer.size() - 1));
            }
            brightnessEvent.setPreThresholdLux(mPreThresholdLux);
            brightnessEvent.setPreThresholdBrightness(mPreThresholdBrightness);
            brightnessEvent.setRecommendedBrightness(mScreenAutoBrightness);
            brightnessEvent.setFlags(brightnessEvent.getFlags()
                    | (!mAmbientLuxValid ? BrightnessEvent.FLAG_INVALID_LUX : 0)
                    | (shouldApplyDozeScaleFactor() ? BrightnessEvent.FLAG_DOZE_SCALE : 0));
            brightnessEvent.setAutoBrightnessMode(getMode());
        }

        if (!mAmbientLuxValid) {
            return PowerManager.BRIGHTNESS_INVALID_FLOAT;
        }
        if (shouldApplyDozeScaleFactor()) {
            return mScreenAutoBrightness * mDozeScaleFactor;
        }
        return mScreenAutoBrightness;
    }

    public float getRawAutomaticScreenBrightness() {
        return mRawScreenAutoBrightness;
    }

    public boolean hasValidAmbientLux() {
        return mAmbientLuxValid;
    }

    public float getAutomaticScreenBrightnessAdjustment() {
        return mCurrentBrightnessMapper.getAutoBrightnessAdjustment();
    }

    public void configure(int state, @Nullable BrightnessConfiguration configuration,
            float brightness, boolean userChangedBrightness, float adjustment,
            boolean userChangedAutoBrightnessAdjustment, int displayPolicy, int displayState,
            boolean useNormalBrightnessForDoze, boolean shouldResetShortTermModel,
            boolean autoBrightnessOneShot) {
        mState = state;
        boolean changed = setBrightnessConfiguration(configuration, shouldResetShortTermModel);
        changed |= setDisplayPolicy(displayPolicy);
        mDisplayState = displayState;
        mUseNormalBrightnessForDoze = useNormalBrightnessForDoze;
        if (userChangedAutoBrightnessAdjustment) {
            changed |= setAutoBrightnessAdjustment(adjustment);
        }
        final boolean enable = mState == AUTO_BRIGHTNESS_ENABLED;
        if (userChangedBrightness && enable) {
            // Update the brightness curve with the new user control point. It's critical this
            // happens after we update the autobrightness adjustment since it may reset it.
            changed |= setScreenBrightnessByUser(brightness);
        }
        final boolean userInitiatedChange =
                userChangedBrightness || userChangedAutoBrightnessAdjustment;
        if (userInitiatedChange && enable) {
            prepareBrightnessAdjustmentSample();
        }
        changed |= setLightSensorEnabled(enable);

        boolean isBrightnessThrottled = mBrightnessClamperController.isThrottled();
        if (mIsBrightnessThrottled != isBrightnessThrottled) {
            // Maximum brightness has changed, so recalculate display brightness.
            mIsBrightnessThrottled = isBrightnessThrottled;
            changed = true;
        }

        if (changed) {
            updateAutoBrightness(false /*sendUpdate*/, userInitiatedChange);
        } else {
            handleSettingsChange(autoBrightnessOneShot);
        }
    }

    public void stop() {
        setLightSensorEnabled(false);
    }

    public boolean hasUserDataPoints() {
        return mCurrentBrightnessMapper.hasUserDataPoints();
    }

    // Used internally to establish whether we have deviated from the default config.
    public boolean isDefaultConfig() {
        return mCurrentBrightnessMapper.getMode() == AUTO_BRIGHTNESS_MODE_DEFAULT
                && mCurrentBrightnessMapper.isDefaultConfig();
    }

    // Called from APIs to get the configuration.
    public BrightnessConfiguration getDefaultConfig() {
        return mBrightnessMappingStrategyMap.get(AUTO_BRIGHTNESS_MODE_DEFAULT).getDefaultConfig();
    }

    /**
     * Force recalculate of the state of automatic brightness.
     */
    public void update() {
        mHandler.sendEmptyMessage(MSG_RUN_UPDATE);
    }

    float getAmbientLux() {
        return mAmbientLux;
    }

    /**
     * @return The absolute difference between the current and previous ambient lux values, or
     * {@link BrightnessMappingStrategy#INVALID_LUX} if one of them is invalid.
     */
    float getLuxDelta() {
        if (mPreThresholdLux == INVALID_LUX || mAmbientLux == INVALID_LUX) {
            return INVALID_LUX;
        }
        return Math.abs(mAmbientLux - mPreThresholdLux);
    }

    float getSlowAmbientLux() {
        return mSlowAmbientLux;
    }

    float getFastAmbientLux() {
        return mFastAmbientLux;
    }

    private void handleSettingsChange(boolean autoBrightnessOneShot) {
        if (mAutoBrightnessOneShot && !autoBrightnessOneShot) {
            mSensorManager.registerListener(mLightSensorListener, mLightSensor,
                    mCurrentLightSensorRate * 1000, mHandler);
        } else if (!mAutoBrightnessOneShot && autoBrightnessOneShot) {
            mSensorManager.unregisterListener(mLightSensorListener);
        }
        mAutoBrightnessOneShot = autoBrightnessOneShot;
    }

    private boolean setDisplayPolicy(int policy) {
        if (mDisplayPolicy == policy) {
            return false;
        }
        final int oldPolicy = mDisplayPolicy;
        mDisplayPolicy = policy;
        if (mLoggingEnabled) {
            Slog.d(TAG, "Display policy transitioning from " + oldPolicy + " to " + policy);
        }
        if (!isInteractivePolicy(policy) && isInteractivePolicy(oldPolicy) && !isInIdleMode()) {
            mShortTermModelTimeoutTimeMillis = mClock.elapsedRealtime()
                    + mCurrentBrightnessMapper.getShortTermModelTimeout();
            mHandler.sendEmptyMessageDelayed(MSG_INVALIDATE_CURRENT_SHORT_TERM_MODEL,
                    mCurrentBrightnessMapper.getShortTermModelTimeout());
        } else if (isInteractivePolicy(policy) && !isInteractivePolicy(oldPolicy)) {
            mHandler.removeMessages(MSG_INVALIDATE_CURRENT_SHORT_TERM_MODEL);
            if (mShortTermModelTimeoutTimeMillis >= 0
                    && mClock.elapsedRealtime() >= mShortTermModelTimeoutTimeMillis) {
                mShortTermModel.invalidate();
            }
            mShortTermModelTimeoutTimeMillis = SHORT_TERM_MODEL_TIMEOUT_TIME_NOT_SET;
        }
        return true;
    }

    private static boolean isInteractivePolicy(int policy) {
        return policy == DisplayPowerRequest.POLICY_BRIGHT
                || policy == DisplayPowerRequest.POLICY_DIM;
    }

    private boolean setScreenBrightnessByUser(float brightness) {
        if (!mAmbientLuxValid) {
            // If we don't have a valid ambient lux then we don't have a valid brightness anyway,
            // and we can't use this data to add a new control point to the short-term model.
            return false;
        }
        return setScreenBrightnessByUser(mAmbientLux, brightness);
    }

    private boolean setScreenBrightnessByUser(float lux, float brightness) {
        if (lux == INVALID_LUX || Float.isNaN(brightness)) {
            return false;
        }
        mCurrentBrightnessMapper.addUserDataPoint(lux, brightness);
        mShortTermModel.setUserBrightness(lux, brightness);
        return true;
    }

    public void resetShortTermModel() {
        mCurrentBrightnessMapper.clearUserDataPoints();
        mShortTermModel.reset();
        Slog.i(TAG, "Resetting short term model");
    }

    /**
     * Set the brightness configuration which defines the auto-brightness curve.
     * @param configuration The new configuration
     * @param shouldResetShortTermModel Whether the short-term model should be reset
     * @return True if the config has been updated
     */
    public boolean setBrightnessConfiguration(@Nullable BrightnessConfiguration configuration,
            boolean shouldResetShortTermModel) {
        boolean changed = mBrightnessMappingStrategyMap.get(AUTO_BRIGHTNESS_MODE_DEFAULT)
                                  .setBrightnessConfiguration(configuration);
        if (!isInIdleMode() && shouldResetShortTermModel) {
            resetShortTermModel();
            changed = true;
        }
        return changed;
    }

    /**
     * @return The auto-brightness mode of the current mapping strategy. Different modes use
     * different brightness curves.
     */
    @AutomaticBrightnessController.AutomaticBrightnessMode
    public int getMode() {
        return mCurrentBrightnessMapper.getMode();
    }

    /**
     * @return The preset for this mapping strategy. Presets are used on devices that allow users
     * to choose from a set of predefined options in display auto-brightness settings.
     */
    public int getPreset() {
        return mCurrentBrightnessMapper.getPreset();
    }

    /**
     * True for a moment after the light sensor was turned on, when a much brighter target is
     * reached fast: the screen was just turned on and must be readable.
     */
    boolean isLightSensorJustEnabled() {
        return mLightSensorEnabled
                && mClock.uptimeMillis() <= mLightSensorEnableTime + MIUI_ALLOW_FAST_RATE_TIME_MS;
    }

    public boolean isInIdleMode() {
        return mCurrentBrightnessMapper.getMode() == AUTO_BRIGHTNESS_MODE_IDLE;
    }

    public void dump(PrintWriter pw) {
        IndentingPrintWriter ipw = new IndentingPrintWriter(pw);
        ipw.increaseIndent();
        pw.println();
        pw.println("Automatic Brightness Controller Configuration:");
        pw.println("----------------------------------------------");
        ipw.println("mState=" + configStateToString(mState));
        ipw.println("mScreenBrightnessRangeMinimum=" + mScreenBrightnessRangeMinimum);
        ipw.println("mScreenBrightnessRangeMaximum=" + mScreenBrightnessRangeMaximum);
        ipw.println("mDozeScaleFactor=" + mDozeScaleFactor);
        ipw.println("mInitialLightSensorRate=" + mInitialLightSensorRate);
        ipw.println("mNormalLightSensorRate=" + mNormalLightSensorRate);
        ipw.println("mLightSensorWarmUpTimeConfig=" + mLightSensorWarmUpTimeConfig);
        ipw.println("mAutoBrightnessConfigData=" + mAutoBrightnessConfigData);
        ipw.println("mResetAmbientLuxAfterWarmUpConfig=" + mResetAmbientLuxAfterWarmUpConfig);
        ipw.println("mAmbientLightHorizonLong=" + mAmbientLightHorizonLong);
        ipw.println("mAmbientLightHorizonShort=" + mAmbientLightHorizonShort);
        ipw.println("mWeightingIntercept=" + mWeightingIntercept);

        pw.println();
        pw.println("Automatic Brightness Controller State:");
        pw.println("--------------------------------------");
        ipw.println("mLightSensor=" + mLightSensor);
        ipw.println("mLightSensorEnabled=" + mLightSensorEnabled);
        ipw.println("mLightSensorEnableTime=" + TimeUtils.formatUptime(mLightSensorEnableTime));
        ipw.println("mCurrentLightSensorRate=" + mCurrentLightSensorRate);
        ipw.println("mAmbientLux=" + mAmbientLux);
        ipw.println("mAmbientLuxValid=" + mAmbientLuxValid);
        ipw.println("mPreThresholdLux=" + mPreThresholdLux);
        ipw.println("mPreThresholdBrightness=" + mPreThresholdBrightness);
        ipw.println("mAmbientBrighteningThreshold=" + mAmbientBrighteningThreshold);
        ipw.println("mAmbientDarkeningThreshold=" + mAmbientDarkeningThreshold);
        ipw.println("mScreenBrighteningThreshold=" + mScreenBrighteningThreshold);
        ipw.println("mScreenDarkeningThreshold=" + mScreenDarkeningThreshold);
        ipw.println("mLastObservedLux=" + mLastObservedLux);
        ipw.println("mLastObservedLuxTime=" + TimeUtils.formatUptime(mLastObservedLuxTime));
        ipw.println("mRecentLightSamples=" + mRecentLightSamples);
        ipw.println("mAmbientLightRingBuffer=" + mAmbientLightRingBuffer);
        ipw.println("mScreenAutoBrightness=" + mScreenAutoBrightness);
        if (mMiuiPolicy != null) {
            mMiuiPolicy.dump(ipw);
        }
        ipw.println("mDisplayPolicy=" + DisplayPowerRequest.policyToString(mDisplayPolicy));
        ipw.println("mShortTermModel=");

        mShortTermModel.dump(ipw);
        ipw.println("mPausedShortTermModel=");
        mPausedShortTermModel.dump(ipw);

        ipw.println();
        ipw.println("mBrightnessAdjustmentSamplePending=" + mBrightnessAdjustmentSamplePending);
        ipw.println("mBrightnessAdjustmentSampleOldLux=" + mBrightnessAdjustmentSampleOldLux);
        ipw.println("mBrightnessAdjustmentSampleOldBrightness="
                + mBrightnessAdjustmentSampleOldBrightness);
        ipw.println("mForegroundAppPackageName=" + mForegroundAppPackageName);
        ipw.println("mPendingForegroundAppPackageName=" + mPendingForegroundAppPackageName);
        ipw.println("mForegroundAppCategory=" + mForegroundAppCategory);
        ipw.println("mPendingForegroundAppCategory=" + mPendingForegroundAppCategory);
        ipw.println("Current mode="
                + autoBrightnessModeToString(mCurrentBrightnessMapper.getMode()));

        for (int i = 0; i < mBrightnessMappingStrategyMap.size(); i++) {
            ipw.println();
            ipw.println("Mapper for mode "
                    + autoBrightnessModeToString(mBrightnessMappingStrategyMap.keyAt(i)) + ":");
            mBrightnessMappingStrategyMap.valueAt(i).dump(ipw,
                    mHbmController.getNormalBrightnessMax());
        }

        ipw.println();
        ipw.println("mAmbientBrightnessThresholds=" + mAmbientBrightnessThresholds);
        ipw.println("mAmbientBrightnessThresholdsIdle=" + mAmbientBrightnessThresholdsIdle);
        ipw.println("mScreenBrightnessThresholds=" + mScreenBrightnessThresholds);
        ipw.println("mScreenBrightnessThresholdsIdle=" + mScreenBrightnessThresholdsIdle);
    }

    public float[] getLastSensorValues() {
        return mAmbientLightRingBuffer.getAllLuxValues();
    }

    public long[] getLastSensorTimestamps() {
        return mAmbientLightRingBuffer.getAllTimestamps();
    }

    private String configStateToString(int state) {
        switch (state) {
        case AUTO_BRIGHTNESS_ENABLED:
            return "AUTO_BRIGHTNESS_ENABLED";
        case AUTO_BRIGHTNESS_DISABLED:
            return "AUTO_BRIGHTNESS_DISABLED";
        case AUTO_BRIGHTNESS_OFF_DUE_TO_DISPLAY_STATE:
            return "AUTO_BRIGHTNESS_OFF_DUE_TO_DISPLAY_STATE";
        default:
            return String.valueOf(state);
        }
    }

    // How long the light sensor may be silent now, see scheduleLightSensorWatchdog()
    private long mLightSensorWatchdogTimeout = LIGHT_SENSOR_WATCHDOG_TIMEOUT_MILLIS;

    private boolean setLightSensorEnabled(boolean enable) {
        if (enable) {
            if (!mLightSensorEnabled) {
                mLightSensorEnabled = true;
                mLightSensorEnableTime = mClock.uptimeMillis();
                mCurrentLightSensorRate = mInitialLightSensorRate;
                registerForegroundAppUpdater();
                mSensorManager.registerListener(mLightSensorListener, mLightSensor,
                        mCurrentLightSensorRate * 1000, mHandler);
                if (mMiuiPolicy != null) {
                    mMiuiPolicy.setEnabled(true);
                }
                mLightSensorWatchdogTimeout = LIGHT_SENSOR_WATCHDOG_TIMEOUT_MILLIS;
                scheduleLightSensorWatchdog();
                return true;
            }
        } else if (mLightSensorEnabled) {
            mLightSensorEnabled = false;
            mAmbientLuxValid = !mResetAmbientLuxAfterWarmUpConfig;
            if (!mAmbientLuxValid) {
                mPreThresholdLux = INVALID_LUX;
            }
            mScreenAutoBrightness = PowerManager.BRIGHTNESS_INVALID_FLOAT;
            mRawScreenAutoBrightness = PowerManager.BRIGHTNESS_INVALID_FLOAT;
            mPreThresholdBrightness = PowerManager.BRIGHTNESS_INVALID_FLOAT;
            mRecentLightSamples = 0;
            mAmbientLightRingBuffer.clear();
            mCurrentLightSensorRate = -1;
            mHandler.removeMessages(MSG_UPDATE_AMBIENT_LUX);
            mHandler.removeMessages(MSG_LIGHT_SENSOR_WATCHDOG);
            unregisterForegroundAppUpdater();
            mSensorManager.unregisterListener(mLightSensorListener);
            if (mMiuiPolicy != null) {
                mMiuiPolicy.setEnabled(false);
            }
        }
        return false;
    }

    private void scheduleLightSensorWatchdog() {
        mHandler.removeMessages(MSG_LIGHT_SENSOR_WATCHDOG);
        mHandler.sendEmptyMessageDelayed(MSG_LIGHT_SENSOR_WATCHDOG, mLightSensorWatchdogTimeout);
    }

    /** The sensor reported something, so it is alive: watches for the next silence that is odd. */
    private void onLightSensorAlive() {
        mLightSensorWatchdogTimeout =
                mLightSensor.getReportingMode() == Sensor.REPORTING_MODE_ON_CHANGE
                        ? LIGHT_SENSOR_WATCHDOG_IDLE_TIMEOUT_MILLIS
                        : LIGHT_SENSOR_WATCHDOG_TIMEOUT_MILLIS;
        scheduleLightSensorWatchdog();
    }

    private void restartLightSensorListener() {
        // WORKAROUND: on some devices the light sensor HAL stops delivering any
        // events at all (valid or invalid) after certain transitions, such as
        // waking from doze/screen-off, leaving auto-brightness permanently stuck.
        // Force a full unregister/register cycle to make the HAL re-initialize the
        // sensor, then keep watching in case it happens again.
        Slog.w(TAG, "No light sensor events received within "
                + mLightSensorWatchdogTimeout + " ms, restarting light sensor listener");
        mSensorManager.unregisterListener(mLightSensorListener);
        mSensorManager.registerListener(mLightSensorListener, mLightSensor,
                mCurrentLightSensorRate * 1000, mHandler);
        mLightSensorWatchdogTimeout = Math.min(mLightSensorWatchdogTimeout * 2,
                LIGHT_SENSOR_WATCHDOG_IDLE_TIMEOUT_MILLIS);
        scheduleLightSensorWatchdog();
    }

    private void handleLightSensorEvent(long time, float lux) {
        Trace.traceCounter(Trace.TRACE_TAG_POWER, "ALS", (int) lux);
        if (mMiuiPolicy != null && mAmbientLuxValid
                && (mMiuiPolicy.isTouchCoverProtectionActive()
                        || (lux <= mAmbientLightRingBuffer.getMaxLux(time,
                                mAmbientLightHorizonShort)
                                && mMiuiPolicy.dropDecreaseLuxInGame()))) {
            return;
        }
        mHandler.removeMessages(MSG_UPDATE_AMBIENT_LUX);

        if (lux < 0) {
            // Sensor HAL occasionally reports transient negative/invalid lux values,
            // most commonly right after waking from doze/screen-off. Discard these
            // entirely instead of feeding them into the ring buffer: pushing a
            // clamped-to-zero sample here would still contaminate the ambient lux
            // average over mAmbientLightHorizonLong, dragging the calculated
            // brightness down until a new valid sample arrives.
            Slog.w(TAG, "Ambient lux was negative (" + lux + "), discarding sample");
            mConsecutiveInvalidLuxSamples++;

            // WORKAROUND: on some devices the light sensor HAL stops delivering any
            // further events at all after a burst of invalid readings (observed after
            // unlocking the screen), leaving auto-brightness permanently stuck since no
            // new valid sample ever arrives to correct it. If we see too many invalid
            // samples in a row, force a full unregister/register cycle of the sensor
            // listener to make the HAL re-initialize the sensor, instead of relying on
            // the user manually toggling auto-brightness off and on in Settings.
            if (mConsecutiveInvalidLuxSamples >= INVALID_LUX_SAMPLE_RESTART_THRESHOLD) {
                Slog.w(TAG, "Too many consecutive invalid lux samples ("
                        + mConsecutiveInvalidLuxSamples + "), restarting light sensor listener");
                mConsecutiveInvalidLuxSamples = 0;
                mSensorManager.unregisterListener(mLightSensorListener);
                mSensorManager.registerListener(mLightSensorListener, mLightSensor,
                        mCurrentLightSensorRate * 1000, mHandler);
            }
            return;
        }

        mConsecutiveInvalidLuxSamples = 0;

        if (mAmbientLightRingBuffer.size() == 0) {
            // switch to using the steady-state sample rate after grabbing the initial light sample
            adjustLightSensorRate(mNormalLightSensorRate);
        }
        applyLightSensorMeasurement(time, lux);
        updateAmbientLux(time);
    }

    private void applyLightSensorMeasurement(long time, float lux) {
        mRecentLightSamples++;
        mAmbientLightRingBuffer.prune(time - getRingBufferHorizon());
        mAmbientLightRingBuffer.push(time, lux);
        // Remember this sample value.
        mLastObservedLux = lux;
        mLastObservedLuxTime = time;
    }

    private void adjustLightSensorRate(int lightSensorRate) {
        // if the light sensor rate changed, update the sensor listener
        if (lightSensorRate != mCurrentLightSensorRate) {
            if (mLoggingEnabled) {
                Slog.d(TAG, "adjustLightSensorRate: " +
                        "previousRate=" + mCurrentLightSensorRate + ", " +
                        "currentRate=" + lightSensorRate);
            }
            mCurrentLightSensorRate = lightSensorRate;
            mSensorManager.unregisterListener(mLightSensorListener);
            mSensorManager.registerListener(mLightSensorListener, mLightSensor,
                    lightSensorRate * 1000, mHandler);
        }
    }

    private boolean setAutoBrightnessAdjustment(float adjustment) {
        return mCurrentBrightnessMapper.setAutoBrightnessAdjustment(adjustment);
    }

    private void setAmbientLux(float lux) {
        if (mLoggingEnabled) {
            Slog.d(TAG, "setAmbientLux(" + lux + ")");
        }
        if (lux < 0) {
            Slog.w(TAG, "Ambient lux was negative, ignoring and setting to 0");
            lux = 0;
        }
        mAmbientLux = lux;
        if (isInIdleMode()) {
            mAmbientBrighteningThreshold =
                    mAmbientBrightnessThresholdsIdle.getBrighteningThreshold(lux);
            mAmbientDarkeningThreshold =
                    mAmbientBrightnessThresholdsIdle.getDarkeningThreshold(lux);
        } else if (mMiuiPolicy != null) {
            mAmbientBrighteningThreshold = mMiuiPolicy.brighteningThreshold(lux);
            mAmbientDarkeningThreshold = mMiuiPolicy.darkeningThreshold(lux);
            mAmbientBrighteningSmallThreshold = mMiuiPolicy.brighteningSmallThreshold(lux);
        } else {
            mAmbientBrighteningThreshold =
                    mAmbientBrightnessThresholds.getBrighteningThreshold(lux);
            mAmbientDarkeningThreshold =
                    mAmbientBrightnessThresholds.getDarkeningThreshold(lux);
        }
        mHbmController.onAmbientLuxChange(mAmbientLux);

        // If the short term model was invalidated and the change is drastic enough, reset it.
        mShortTermModel.maybeReset(mAmbientLux);
    }

    private float calculateAmbientLux(long now, long horizon) {
        if (mLoggingEnabled) {
            Slog.d(TAG, "calculateAmbientLux(" + now + ", " + horizon + ")");
        }
        final int N = mAmbientLightRingBuffer.size();
        if (N == 0) {
            Slog.e(TAG, "calculateAmbientLux: No ambient light readings available");
            return -1;
        }

        // Find the first measurement that is just outside of the horizon.
        int endIndex = 0;
        final long horizonStartTime = now - horizon;
        for (int i = 0; i < N-1; i++) {
            if (mAmbientLightRingBuffer.getTime(i + 1) <= horizonStartTime) {
                endIndex++;
            } else {
                break;
            }
        }
        if (mLoggingEnabled) {
            Slog.d(TAG, "calculateAmbientLux: selected endIndex=" + endIndex + ", point=(" +
                    mAmbientLightRingBuffer.getTime(endIndex) + ", " +
                    mAmbientLightRingBuffer.getLux(endIndex) + ")");
        }
        float sum = 0;
        float totalWeight = 0;
        long endTime = AMBIENT_LIGHT_PREDICTION_TIME_MILLIS;
        for (int i = N - 1; i >= endIndex; i--) {
            long eventTime = mAmbientLightRingBuffer.getTime(i);
            if (i == endIndex && eventTime < horizonStartTime) {
                // If we're at the final value, make sure we only consider the part of the sample
                // within our desired horizon.
                eventTime = horizonStartTime;
            }
            final long startTime = eventTime - now;
            float weight = calculateWeight(startTime, endTime);
            float lux = mAmbientLightRingBuffer.getLux(i);
            if (mLoggingEnabled) {
                Slog.d(TAG, "calculateAmbientLux: [" + startTime + ", " + endTime + "]: " +
                        "lux=" + lux + ", " +
                        "weight=" + weight);
            }
            totalWeight += weight;
            sum += lux * weight;
            endTime = startTime;
        }
        if (mLoggingEnabled) {
            Slog.d(TAG, "calculateAmbientLux: " +
                    "totalWeight=" + totalWeight + ", " +
                    "newAmbientLux=" + (sum / totalWeight));
        }
        return sum / totalWeight;
    }

    private float calculateWeight(long startDelta, long endDelta) {
        return weightIntegral(endDelta) - weightIntegral(startDelta);
    }

    // Evaluates the integral of y = x + mWeightingIntercept. This is always positive for the
    // horizon we're looking at and provides a non-linear weighting for light samples.
    private float weightIntegral(long x) {
        return x * (x * 0.5f + mWeightingIntercept);
    }

    private long nextAmbientLightBrighteningTransition(long time) {
        final int N = mAmbientLightRingBuffer.size();
        long earliestValidTime = time;
        for (int i = N - 1; i >= 0; i--) {
            if (mAmbientLightRingBuffer.getLux(i) <= mAmbientBrighteningThreshold) {
                break;
            }
            earliestValidTime = mAmbientLightRingBuffer.getTime(i);
        }
        return earliestValidTime + (isInIdleMode()
                ? mAutoBrightnessConfigData.debounceConfig().brighteningIdle()
                : mAutoBrightnessConfigData.debounceConfig().brightening());
    }

    // A rise below the full threshold but above the small one waits the longer debounce
    private long nextAmbientLightBrighteningTransition(long time, float lux) {
        final boolean small = lux < mAmbientBrighteningThreshold;
        final float threshold = small
                ? mAmbientBrighteningSmallThreshold : mAmbientBrighteningThreshold;
        long earliestValidTime = time;
        for (int i = mAmbientLightRingBuffer.size() - 1; i >= 0; i--) {
            if (mAmbientLightRingBuffer.getLux(i) <= threshold) {
                break;
            }
            earliestValidTime = mAmbientLightRingBuffer.getTime(i);
        }
        final long debounce = mMiuiPolicy != null
                ? mMiuiPolicy.brighteningDebounce(mClock.uptimeMillis(), small)
                : (small ? MIUI_SMALL_BRIGHTENING_DEBOUNCE_MS : mAutoBrightnessConfigData.debounceConfig().brightening());
        return earliestValidTime + debounce;
    }

    private long nextAmbientLightDarkeningTransition(long time) {
        final int N = mAmbientLightRingBuffer.size();
        long earliestValidTime = time;
        for (int i = N - 1; i >= 0; i--) {
            if (mAmbientLightRingBuffer.getLux(i) >= mAmbientDarkeningThreshold) {
                break;
            }
            earliestValidTime = mAmbientLightRingBuffer.getTime(i);
        }
        return earliestValidTime + (isInIdleMode()
                ? mAutoBrightnessConfigData.debounceConfig().darkeningIdle()
                : mAutoBrightnessConfigData.debounceConfig().darkening());
    }

    private void updateAmbientLux() {
        long time = mClock.getSensorEventScaleTime();
        mAmbientLightRingBuffer.prune(time - getRingBufferHorizon());
        updateAmbientLux(time);
    }

    private long getRingBufferHorizon() {
        return mMiuiPolicy != null ? MIUI_RING_BUFFER_HORIZON_MS : mAmbientLightHorizonLong;
    }

    private void updateAmbientLux(long time) {
        // If the light sensor was just turned on then immediately update our initial
        // estimate of the current ambient light level.
        if (!mAmbientLuxValid) {
            final long timeWhenSensorWarmedUp =
                mLightSensorWarmUpTimeConfig + mLightSensorEnableTime;
            if (time < timeWhenSensorWarmedUp) {
                if (mLoggingEnabled) {
                    Slog.d(TAG, "updateAmbientLux: Sensor not ready yet: "
                            + "time=" + time + ", "
                            + "timeWhenSensorWarmedUp=" + timeWhenSensorWarmedUp);
                }
                mHandler.sendEmptyMessageAtTime(MSG_UPDATE_AMBIENT_LUX,
                        timeWhenSensorWarmedUp);
                return;
            }
            if (mMiuiPolicy != null) {
                mMiuiPolicy.initMainAmbientLux(
                        calculateAmbientLux(time, mAmbientLightHorizonShort));
            } else {
                setAmbientLux(calculateAmbientLux(time, mAmbientLightHorizonShort));
            }
            mAmbientLuxValid = true;
            if (mLoggingEnabled) {
                Slog.d(TAG, "updateAmbientLux: Initializing: " +
                        "mAmbientLightRingBuffer=" + mAmbientLightRingBuffer + ", " +
                        "mAmbientLux=" + mAmbientLux);
            }
            if (mMiuiPolicy == null || mMiuiPolicy.isUsingMainSensor()) {
                updateAutoBrightness(true /* sendUpdate */, false /* isManuallySet */);
            }
        }

        if (mMiuiPolicy != null) {
            if (!mMiuiPolicy.skipBrighteningTransition()) {
                mMiuiPolicy.updateMainAmbientLux(time);
            }
            return;
        }

        long nextBrightenTransition = nextAmbientLightBrighteningTransition(time);
        long nextDarkenTransition = nextAmbientLightDarkeningTransition(time);
        // Essentially, we calculate both a slow ambient lux, to ensure there's a true long-term
        // change in lighting conditions, and a fast ambient lux to determine what the new
        // brightness situation is since the slow lux can be quite slow to converge.
        //
        // Note that both values need to be checked for sufficient change before updating the
        // proposed ambient light value since the slow value might be sufficiently far enough away
        // from the fast value to cause a recalculation while its actually just converging on
        // the fast value still.
        mSlowAmbientLux = calculateAmbientLux(time, mAmbientLightHorizonLong);
        mFastAmbientLux = calculateAmbientLux(time, mAmbientLightHorizonShort);

        if ((mSlowAmbientLux >= mAmbientBrighteningThreshold
                && mFastAmbientLux >= mAmbientBrighteningThreshold
                && nextBrightenTransition <= time)
                || (mSlowAmbientLux <= mAmbientDarkeningThreshold
                        && mFastAmbientLux <= mAmbientDarkeningThreshold
                        && nextDarkenTransition <= time)) {
            mPreThresholdLux = mAmbientLux;
            setAmbientLux(mFastAmbientLux);
            if (mLoggingEnabled) {
                Slog.d(TAG, "updateAmbientLux: "
                        + ((mFastAmbientLux > mPreThresholdLux) ? "Brightened" : "Darkened") + ": "
                        + "mAmbientBrighteningThreshold=" + mAmbientBrighteningThreshold + ", "
                        + "mAmbientDarkeningThreshold=" + mAmbientDarkeningThreshold + ", "
                        + "mAmbientLightRingBuffer=" + mAmbientLightRingBuffer + ", "
                        + "mAmbientLux=" + mAmbientLux);
            }
            updateAutoBrightness(true /* sendUpdate */, false /* isManuallySet */);
            nextBrightenTransition = nextAmbientLightBrighteningTransition(time);
            nextDarkenTransition = nextAmbientLightDarkeningTransition(time);
        }
        long nextTransitionTime = Math.min(nextDarkenTransition, nextBrightenTransition);
        // If one of the transitions is ready to occur, but the total weighted ambient lux doesn't
        // exceed the necessary threshold, then it's possible we'll get a transition time prior to
        // now. Rather than continually checking to see whether the weighted lux exceeds the
        // threshold, schedule an update for when we'd normally expect another light sample, which
        // should be enough time to decide whether we should actually transition to the new
        // weighted ambient lux or not.
        nextTransitionTime =
                nextTransitionTime > time ? nextTransitionTime : time + mNormalLightSensorRate;
        if (mLoggingEnabled) {
            Slog.d(TAG, "updateAmbientLux: Scheduling ambient lux update for " +
                    nextTransitionTime + TimeUtils.formatUptime(nextTransitionTime));
        }

        // The nextTransitionTime is computed as elapsedTime(Which also accounts for the time when
        // android was sleeping) as the main reference. However, handlers work on the uptime(Not
        // accounting for the time when android was sleeping)
        mHandler.sendEmptyMessageAtTime(MSG_UPDATE_AMBIENT_LUX,
                convertToUptime(nextTransitionTime));
    }

    private long convertToUptime(long time) {
        return time - mClock.getSensorEventScaleTime() + mClock.uptimeMillis();
    }

    private void updateAutoBrightness(boolean sendUpdate, boolean isManuallySet) {
        if (!mAmbientLuxValid) {
            return;
        }

        float value = mCurrentBrightnessMapper.getBrightness(mAmbientLux, mForegroundAppPackageName,
                mForegroundAppCategory);
        mRawScreenAutoBrightness = value;
        float newScreenAutoBrightness = clampScreenBrightness(value);

        // The min/max range can change for brightness due to HBM. See if the current brightness
        // value still falls within the current range (which could have changed).
        final boolean currentBrightnessWithinAllowedRange = BrightnessSynchronizer.floatEquals(
                mScreenAutoBrightness, clampScreenBrightness(mScreenAutoBrightness));
        // If screenAutoBrightness is set, we should have screen{Brightening,Darkening}Threshold,
        // in which case we ignore the new screen brightness if it doesn't differ enough from the
        // previous one.
        boolean withinThreshold = !Float.isNaN(mScreenAutoBrightness)
                && newScreenAutoBrightness > mScreenDarkeningThreshold
                && newScreenAutoBrightness < mScreenBrighteningThreshold;

        if (withinThreshold && !isManuallySet && currentBrightnessWithinAllowedRange) {
            if (mLoggingEnabled) {
                Slog.d(TAG, "ignoring newScreenAutoBrightness: "
                        + mScreenDarkeningThreshold + " < " + newScreenAutoBrightness
                        + " < " + mScreenBrighteningThreshold);
            }
            return;
        }

        if (mLoggingEnabled) {
            Slog.d(TAG, "updateAutoBrightness: "
                    + "mScreenAutoBrightness=" + mScreenAutoBrightness + ", "
                    + "newScreenAutoBrightness=" + newScreenAutoBrightness);
        }

        if (!withinThreshold) {
            mPreThresholdBrightness = mScreenAutoBrightness;
        }
        mScreenAutoBrightness = newScreenAutoBrightness;
        if (isInIdleMode()) {
            mScreenBrighteningThreshold = clampScreenBrightness(
                    mScreenBrightnessThresholdsIdle.getBrighteningThreshold(
                            newScreenAutoBrightness));
            mScreenDarkeningThreshold = clampScreenBrightness(
                    mScreenBrightnessThresholdsIdle.getDarkeningThreshold(
                            newScreenAutoBrightness));
        } else {
            mScreenBrighteningThreshold = clampScreenBrightness(
                    mScreenBrightnessThresholds.getBrighteningThreshold(
                            newScreenAutoBrightness));
            mScreenDarkeningThreshold = clampScreenBrightness(
                    mScreenBrightnessThresholds.getDarkeningThreshold(newScreenAutoBrightness));
        }

        if (sendUpdate) {
            mCallbacks.updateBrightness();
        }
        if (mAutoBrightnessOneShot) {
            mSensorManager.unregisterListener(mLightSensorListener);
        }
    }

    // Clamps values with float range [0.0-1.0]
    private float clampScreenBrightness(float value) {
        return MathUtils.constrain(value, getMinBrightness(), getMaxBrightness());
    }

    private float getMinBrightness() {
        return Math.max(mHbmController.getCurrentBrightnessMin(),
                mBrightnessClamperController.getMinBrightness());
    }

    private float getMaxBrightness() {
        return Math.min(mHbmController.getCurrentBrightnessMax(),
                mBrightnessClamperController.getMaxBrightness());
    }

    private void prepareBrightnessAdjustmentSample() {
        if (!mBrightnessAdjustmentSamplePending) {
            mBrightnessAdjustmentSamplePending = true;
            mBrightnessAdjustmentSampleOldLux = mAmbientLuxValid ? mAmbientLux : -1;
            mBrightnessAdjustmentSampleOldBrightness = mScreenAutoBrightness;
        } else {
            mHandler.removeMessages(MSG_BRIGHTNESS_ADJUSTMENT_SAMPLE);
        }

        mHandler.sendEmptyMessageDelayed(MSG_BRIGHTNESS_ADJUSTMENT_SAMPLE,
                BRIGHTNESS_ADJUSTMENT_SAMPLE_DEBOUNCE_MILLIS);
    }

    private void cancelBrightnessAdjustmentSample() {
        if (mBrightnessAdjustmentSamplePending) {
            mBrightnessAdjustmentSamplePending = false;
            mHandler.removeMessages(MSG_BRIGHTNESS_ADJUSTMENT_SAMPLE);
        }
    }

    private void collectBrightnessAdjustmentSample() {
        if (mBrightnessAdjustmentSamplePending) {
            mBrightnessAdjustmentSamplePending = false;
            if (mAmbientLuxValid && (mScreenAutoBrightness >= PowerManager.BRIGHTNESS_MIN
                    || mScreenAutoBrightness == PowerManager.BRIGHTNESS_OFF_FLOAT)) {
                if (mLoggingEnabled) {
                    Slog.d(TAG, "Auto-brightness adjustment changed by user: "
                            + "lux=" + mAmbientLux + ", "
                            + "brightness=" + mScreenAutoBrightness + ", "
                            + "ring=" + mAmbientLightRingBuffer);
                }

                EventLog.writeEvent(EventLogTags.AUTO_BRIGHTNESS_ADJ,
                        mBrightnessAdjustmentSampleOldLux,
                        mBrightnessAdjustmentSampleOldBrightness,
                        mAmbientLux,
                        mScreenAutoBrightness);
            }
        }
    }

    // Register a TaskStackListener to call back to us onTaskStackChanged, so we can update the
    // foreground app's package name and category and correct the brightness accordingly.
    private void registerForegroundAppUpdater() {
        try {
            mActivityTaskManager.registerTaskStackListener(mTaskStackListener);
            // This will not get called until the foreground app changes for the first time, so
            // call it explicitly to get the current foreground app's info.
            updateForegroundApp();
        } catch (RemoteException e) {
            if (mLoggingEnabled) {
                Slog.e(TAG, "Failed to register foreground app updater: " + e);
            }
            // Nothing to do.
        }
    }

    private void unregisterForegroundAppUpdater() {
        try {
            mActivityTaskManager.unregisterTaskStackListener(mTaskStackListener);
        } catch (RemoteException e) {
            // Nothing to do.
        }
        mForegroundAppPackageName = null;
        mForegroundAppCategory = ApplicationInfo.CATEGORY_UNDEFINED;
    }

    // Set the foreground app's package name and category, so brightness can be corrected per app.
    private void updateForegroundApp() {
        if (mLoggingEnabled) {
            Slog.d(TAG, "Attempting to update foreground app");
        }
        // The ActivityTaskManager's lock tends to get contended, so this is done in a background
        // thread and applied via this thread's handler synchronously.
        mInjector.getBackgroundThreadHandler().post(new Runnable() {
            public void run() {
                try {
                    // The foreground app is the top activity of the focused tasks stack.
                    final RootTaskInfo info = mActivityTaskManager.getFocusedRootTaskInfo();
                    if (info == null || info.topActivity == null) {
                        return;
                    }
                    final String packageName = info.topActivity.getPackageName();
                    // If the app didn't change, there's nothing to do. Otherwise, we have to
                    // update the category and re-apply the brightness correction.
                    String currentForegroundAppPackageName = mForegroundAppPackageName;
                    if (currentForegroundAppPackageName != null
                            && currentForegroundAppPackageName.equals(packageName)) {
                        return;
                    }
                    mPendingForegroundAppPackageName = packageName;
                    mPendingForegroundAppCategory = ApplicationInfo.CATEGORY_UNDEFINED;
                    try {
                        ApplicationInfo app = mPackageManager.getApplicationInfo(packageName,
                                PackageManager.MATCH_ANY_USER);
                        mPendingForegroundAppCategory = app.category;
                    } catch (PackageManager.NameNotFoundException e) {
                        // Nothing to do
                    }
                    mHandler.sendEmptyMessage(MSG_UPDATE_FOREGROUND_APP_SYNC);
                } catch (RemoteException e) {
                    // Nothing to do
                }
            }
        });
    }

    private void updateForegroundAppSync() {
        if (mLoggingEnabled) {
            Slog.d(TAG, "Updating foreground app: packageName=" + mPendingForegroundAppPackageName
                    + ", category=" + mPendingForegroundAppCategory);
        }
        mForegroundAppPackageName = mPendingForegroundAppPackageName;
        mPendingForegroundAppPackageName = null;
        mForegroundAppCategory = mPendingForegroundAppCategory;
        mPendingForegroundAppCategory = ApplicationInfo.CATEGORY_UNDEFINED;
        updateAutoBrightness(true /* sendUpdate */, false /* isManuallySet */);
    }

    private void switchModeAndShortTermModels(@AutomaticBrightnessMode int mode) {
        // Stash short term model
        ShortTermModel tempShortTermModel = new ShortTermModel();
        tempShortTermModel.set(mCurrentBrightnessMapper.getUserLux(),
                mCurrentBrightnessMapper.getUserBrightness(), /* valid= */ true);
        final long timeout = mCurrentBrightnessMapper.getShortTermModelTimeout();
        mHandler.removeMessages(MSG_INVALIDATE_PAUSED_SHORT_TERM_MODEL);
        if (mPausedShortTermModelTimeoutTimeMillis >= 0
                && mClock.elapsedRealtime() >= mPausedShortTermModelTimeoutTimeMillis) {
            mPausedShortTermModel.invalidate();
        }
        mPausedShortTermModelTimeoutTimeMillis = mClock.elapsedRealtime() + timeout;
        // Send delayed timeout
        mHandler.sendEmptyMessageAtTime(MSG_INVALIDATE_PAUSED_SHORT_TERM_MODEL,
                mClock.uptimeMillis() + timeout);

        Slog.i(TAG, "mPreviousShortTermModel: " + mPausedShortTermModel);
        // new brightness mapper
        mCurrentBrightnessMapper = mBrightnessMappingStrategyMap.get(mode);

        // if previous stm has been invalidated, and lux has drastically changed, just use
        // the new, reset stm.
        // if previous stm is still valid then revalidate it
        if (mPausedShortTermModel != null) {
            if (!mPausedShortTermModel.maybeReset(mAmbientLux)) {
                setScreenBrightnessByUser(mPausedShortTermModel.mAnchor,
                        mPausedShortTermModel.mBrightness);
            }
            mPausedShortTermModel.copyFrom(tempShortTermModel);
        }
    }

    /**
     * Responsible for switching the AutomaticBrightnessMode of the associated display. Also takes
     * care of resetting the short term model wherever required
     */
    public void switchMode(@AutomaticBrightnessMode int mode, boolean sendUpdate) {
        if (!mBrightnessMappingStrategyMap.contains(mode)) {
            return;
        }
        if (mCurrentBrightnessMapper.getMode() == mode) {
            return;
        }
        Slog.i(TAG, "Switching to mode " + autoBrightnessModeToString(mode));
        if (mode == AUTO_BRIGHTNESS_MODE_IDLE
                || mCurrentBrightnessMapper.getMode() == AUTO_BRIGHTNESS_MODE_IDLE) {
            switchModeAndShortTermModels(mode);
        } else {
            resetShortTermModel();
            mCurrentBrightnessMapper = mBrightnessMappingStrategyMap.get(mode);
        }
        if (sendUpdate) {
            update();
        } else {
            updateAutoBrightness(/* sendUpdate= */ false, /* isManuallySet= */ false);
        }
    }

    float getUserLux() {
        return mCurrentBrightnessMapper.getUserLux();
    }

    float getUserNits() {
        return convertToNits(mCurrentBrightnessMapper.getUserBrightness());
    }

    /**
     * Convert a brightness float scale value to a nit value. Adjustments, such as RBC, are not
     * applied. This is used when storing the brightness in nits for the default display and when
     * passing the brightness value to follower displays.
     *
     * @param brightness The float scale value
     * @return The nit value or {@link BrightnessMappingStrategy.INVALID_NITS} if no conversion is
     * possible.
     */
    public float convertToNits(float brightness) {
        return mCurrentBrightnessMapper.convertToNits(brightness);
    }

    /**
     * Convert a brightness float scale value to a nit value. Adjustments, such as RBC are applied.
     * This is used when sending the brightness value to
     * {@link com.android.server.display.BrightnessTracker}.
     *
     * @param brightness The float scale value
     * @return The nit value or {@link BrightnessMappingStrategy.INVALID_NITS} if no conversion is
     * possible.
     */
    public float convertToAdjustedNits(float brightness) {
        return mCurrentBrightnessMapper.convertToAdjustedNits(brightness);
    }

    /**
     * Convert a brightness nit value to a float scale value. It is assumed that the nit value
     * provided does not have adjustments, such as RBC, applied.
     *
     * @param nits The nit value
     * @return The float scale value or {@link PowerManager.BRIGHTNESS_INVALID_FLOAT} if no
     * conversion is possible.
     */
    public float getBrightnessFromNits(float nits) {
        return mCurrentBrightnessMapper.getBrightnessFromNits(nits);
    }

    /**
     * Convert a brightness nit value to a float scale value. It is assumed that the nit value
     * provided might have adjustments, such as RBC, applied.
     *
     * @param nits The nit value
     * @return The float scale value or {@link PowerManager.BRIGHTNESS_INVALID_FLOAT} if no
     * conversion is possible.
     */
    public float getBrightnessFromAdjustedNits(float nits) {
        return mCurrentBrightnessMapper.getBrightnessFromAdjustedNits(nits);
    }

    public void recalculateSplines(boolean applyAdjustment, float[] adjustment) {
        mCurrentBrightnessMapper.recalculateSplines(applyAdjustment, adjustment);

        // If rbc is turned on, off or there is a change in strength, we want to reset the short
        // term model. Since the nits range at which brightness now operates has changed due to
        // RBC/strength change, any short term model based on the previous range should be
        // invalidated.
        resetShortTermModel();

        // When rbc is turned on, we want to accommodate this change in the short term model.
        if (applyAdjustment) {
            setScreenBrightnessByUser(getAutomaticScreenBrightness());
        }
    }

    private boolean shouldApplyDozeScaleFactor() {
        // We don't apply the doze scale factor if we have a designated brightness curve for doze.
        return (mContext.getResources().getBoolean(
                com.android.internal.R.bool.config_allowNormalBrightnessForDozePolicy)
                ? (!mUseNormalBrightnessForDoze && mDisplayPolicy == POLICY_DOZE)
                        || Display.isDozeState(mDisplayState) : Display.isDozeState(mDisplayState))
                && getMode() != AUTO_BRIGHTNESS_MODE_DOZE
                && getMode() != AUTO_BRIGHTNESS_MODE_CHARGING;
    }

    private class ShortTermModel {
        // When the short term model is invalidated, we don't necessarily reset it (i.e. clear the
        // user's adjustment) immediately, but wait for a drastic enough change in the ambient
        // light.
        // The anchor determines what were the light levels when the user has set their preference,
        // and we use a relative threshold to determine when to revert to the OEM curve.
        private float mAnchor = INVALID_LUX;
        private float mBrightness = PowerManager.BRIGHTNESS_INVALID_FLOAT;
        private boolean mIsValid = false;

        private void reset() {
            mAnchor = INVALID_LUX;
            mBrightness = PowerManager.BRIGHTNESS_INVALID_FLOAT;
            mIsValid = false;
        }

        private void invalidate() {
            mIsValid = false;
            if (mLoggingEnabled) {
                Slog.d(TAG, "ShortTermModel: invalidate user data");
            }
        }

        private void setUserBrightness(float lux, float brightness) {
            mAnchor = lux;
            mBrightness = brightness;
            mIsValid = true;
            if (mLoggingEnabled) {
                Slog.d(TAG, "ShortTermModel: anchor=" + mAnchor);
            }
        }

        private boolean maybeReset(float currentLux) {
            // If the short term model was invalidated and the change is drastic enough, reset it.
            // Otherwise, we revalidate it.
            if (!mIsValid && mAnchor != INVALID_LUX) {
                if (mCurrentBrightnessMapper.shouldResetShortTermModel(currentLux, mAnchor)) {
                    resetShortTermModel();
                } else {
                    mIsValid = true;
                }
                return mIsValid;
            }
            return false;
        }

        private void set(float anchor, float brightness, boolean valid) {
            mAnchor = anchor;
            mBrightness = brightness;
            mIsValid = valid;
        }
        private void copyFrom(ShortTermModel from) {
            mAnchor = from.mAnchor;
            mBrightness = from.mBrightness;
            mIsValid = from.mIsValid;
        }

        public String toString() {
            return "mAnchor: " + mAnchor
                    + "\n mBrightness: " + mBrightness
                    + "\n mIsValid: " + mIsValid;
        }

        void dump(IndentingPrintWriter ipw) {
            ipw.increaseIndent();
            ipw.println(this);
            ipw.decreaseIndent();
        }

    }

    private final class AutomaticBrightnessHandler extends Handler {
        public AutomaticBrightnessHandler(Looper looper) {
            super(looper, null, true /*async*/);
        }

        @Override
        public void handleMessage(Message msg) {
            switch (msg.what) {
                case MSG_RUN_UPDATE:
                    updateAutoBrightness(true /*sendUpdate*/, false /*isManuallySet*/);
                    break;

                case MSG_UPDATE_AMBIENT_LUX:
                    updateAmbientLux();
                    break;

                case MSG_BRIGHTNESS_ADJUSTMENT_SAMPLE:
                    collectBrightnessAdjustmentSample();
                    break;

                case MSG_INVALIDATE_CURRENT_SHORT_TERM_MODEL:
                    mShortTermModel.invalidate();
                    mShortTermModelTimeoutTimeMillis = SHORT_TERM_MODEL_TIMEOUT_TIME_NOT_SET;
                    break;

                case MSG_UPDATE_FOREGROUND_APP:
                    updateForegroundApp();
                    break;

                case MSG_UPDATE_FOREGROUND_APP_SYNC:
                    updateForegroundAppSync();
                    break;

                case MSG_INVALIDATE_PAUSED_SHORT_TERM_MODEL:
                    mPausedShortTermModel.invalidate();
                    mPausedShortTermModelTimeoutTimeMillis = SHORT_TERM_MODEL_TIMEOUT_TIME_NOT_SET;
                    break;

                case MSG_LIGHT_SENSOR_WATCHDOG:
                    restartLightSensorListener();
                    break;
            }
        }
    }

    private final SensorEventListener mLightSensorListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (mLightSensorEnabled) {
                // Any event at all -- valid or invalid -- proves the sensor HAL is
                // still alive, so reset the watchdog before processing the value.
                onLightSensorAlive();
                // The time received from the sensor is in nano seconds, hence changing it to ms
                final long time = TimeUnit.NANOSECONDS.toMillis(event.timestamp);
                final long currentTime = mClock.getSensorEventScaleTime();
                // Warn, if sensor timestamp is too far in the future.
                if (time > currentTime + 100) {
                    Slog.e(TAG, "Future timestamp detected: " + time
                            + ", currentTime: " + currentTime
                            + ", max time difference: " + 100);
                }
                final float lux = event.values[0];
                if (Float.isNaN(lux)) {
                    Slog.e(TAG, "Light sensor reported NaN lux value, ignoring.");
                    return;
                }
                handleLightSensorEvent(time, lux);
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
            // Not used.
        }
    };

    // Call back whenever the tasks stack changes, which includes tasks being created, removed, and
    // moving to top.
    class TaskStackListenerImpl extends TaskStackListener {
        @Override
        public void onTaskStackChanged() {
            mHandler.sendEmptyMessage(MSG_UPDATE_FOREGROUND_APP);
        }
    }

    /** Callbacks to request updates to the display's power state. */
    interface Callbacks {
        void updateBrightness();
    }

    /** Functional interface for providing time. */
    @VisibleForTesting
    interface Clock {
        /**
         * Returns current time in milliseconds since boot, not counting time spent in deep sleep.
         */
        long uptimeMillis();

        /**
         * Returns current time in milliseconds since boot, including time spent in deep sleep.
         */
        long elapsedRealtime();

        /**
         * Gets the time on either the elapsedTime or the uptime scale, depending on how we
         * processing the events from the sensor
         */
        long getSensorEventScaleTime();
    }

    /**
     * A ring buffer of ambient light measurements sorted by time.
     *
     * Each entry consists of a timestamp and a lux measurement, and the overall buffer is sorted
     * from oldest to newest.
     */
    private static final class AmbientLightRingBuffer {
        // Proportional extra capacity of the buffer beyond the expected number of light samples
        // in the horizon
        private static final float BUFFER_SLACK = 1.5f;
        private float[] mRingLux;
        private long[] mRingTime;
        private int mCapacity;

        // The first valid element and the next open slot.
        // Note that if mCount is zero then there are no valid elements.
        private int mStart;
        private int mEnd;
        private int mCount;
        Clock mClock;

        public AmbientLightRingBuffer(long lightSensorRate, int ambientLightHorizon, Clock clock) {
            if (lightSensorRate <= 0) {
                throw new IllegalArgumentException("lightSensorRate must be above 0");
            }
            mCapacity = (int) Math.ceil(ambientLightHorizon * BUFFER_SLACK / lightSensorRate);
            mRingLux = new float[mCapacity];
            mRingTime = new long[mCapacity];
            mClock = clock;
        }

        public float getLux(int index) {
            return mRingLux[offsetOf(index)];
        }

        public float[] getAllLuxValues() {
            float[] values = new float[mCount];
            if (mCount == 0) {
                return values;
            }

            if (mStart < mEnd) {
                System.arraycopy(mRingLux, mStart, values, 0, mCount);
            } else {
                System.arraycopy(mRingLux, mStart, values, 0, mCapacity - mStart);
                System.arraycopy(mRingLux, 0, values, mCapacity - mStart, mEnd);
            }

            return values;
        }

        public long getTime(int index) {
            return mRingTime[offsetOf(index)];
        }

        public long[] getAllTimestamps() {
            long[] values = new long[mCount];
            if (mCount == 0) {
                return values;
            }

            if (mStart < mEnd) {
                System.arraycopy(mRingTime, mStart, values, 0, mCount);
            } else {
                System.arraycopy(mRingTime, mStart, values, 0, mCapacity - mStart);
                System.arraycopy(mRingTime, 0, values, mCapacity - mStart, mEnd);
            }

            return values;
        }

        public void push(long time, float lux) {
            int next = mEnd;
            if (mCount == mCapacity) {
                int newSize = mCapacity * 2;

                float[] newRingLux = new float[newSize];
                long[] newRingTime = new long[newSize];
                int length = mCapacity - mStart;
                System.arraycopy(mRingLux, mStart, newRingLux, 0, length);
                System.arraycopy(mRingTime, mStart, newRingTime, 0, length);
                if (mStart != 0) {
                    System.arraycopy(mRingLux, 0, newRingLux, length, mStart);
                    System.arraycopy(mRingTime, 0, newRingTime, length, mStart);
                }
                mRingLux = newRingLux;
                mRingTime = newRingTime;

                next = mCapacity;
                mCapacity = newSize;
                mStart = 0;
            }
            mRingTime[next] = time;
            mRingLux[next] = lux;
            mEnd = next + 1;
            if (mEnd == mCapacity) {
                mEnd = 0;
            }
            mCount++;
        }

        public void prune(long horizon) {
            if (mCount == 0) {
                return;
            }

            while (mCount > 1) {
                int next = mStart + 1;
                if (next >= mCapacity) {
                    next -= mCapacity;
                }
                if (mRingTime[next] > horizon) {
                    // Some light sensors only produce data upon a change in the ambient light
                    // levels, so we need to consider the previous measurement as the ambient light
                    // level for all points in time up until we receive a new measurement. Thus, we
                    // always want to keep the youngest element that would be removed from the
                    // buffer and just set its measurement time to the horizon time since at that
                    // point it is the ambient light level, and to remove it would be to drop a
                    // valid data point within our horizon.
                    break;
                }
                mStart = next;
                mCount -= 1;
            }

            if (mRingTime[mStart] < horizon) {
                mRingTime[mStart] = horizon;
            }
        }

        public int size() {
            return mCount;
        }

        public float getMaxLux(long now, long horizon) {
            if (mCount == 0) {
                return -1f;
            }
            // Like getWeights(), the sample in effect at the horizon start counts too
            final long horizonStartTime = now - horizon;
            int start = 0;
            while (start < mCount - 1 && getTime(start + 1) <= horizonStartTime) {
                start++;
            }
            float maxLux = getLux(start);
            for (int i = start + 1; i < mCount; i++) {
                maxLux = Math.max(maxLux, getLux(i));
            }
            return maxLux;
        }

        public void clear() {
            mStart = 0;
            mEnd = 0;
            mCount = 0;
        }

        @Override
        public String toString() {
            StringBuilder buf = new StringBuilder();
            buf.append('[');
            for (int i = 0; i < mCount; i++) {
                final long next = i + 1 < mCount ? getTime(i + 1)
                        : mClock.getSensorEventScaleTime();
                if (i != 0) {
                    buf.append(", ");
                }
                buf.append(getLux(i));
                buf.append(" / ");
                buf.append(next - getTime(i));
                buf.append("ms");
            }
            buf.append(']');
            return buf.toString();
        }

        private int offsetOf(int index) {
            if (index >= mCount || index < 0) {
                throw new ArrayIndexOutOfBoundsException(index);
            }
            index += mStart;
            if (index >= mCapacity) {
                index -= mCapacity;
            }
            return index;
        }
    }

    private static class RealClock implements Clock {
        @Override
        public long uptimeMillis() {
            return SystemClock.uptimeMillis();
        }

        @Override
        public long elapsedRealtime() {
            return SystemClock.elapsedRealtime();
        }

        @Override
        public long getSensorEventScaleTime() {
            return SystemClock.elapsedRealtime();
        }
    }

    /**
     * Port of the HyperOS auto brightness policy of onyx (OS2.0.303, miui-services.jar:
     * HysteresisLevelsImpl, DualSensorPolicy, TouchCoverProtectionHelper and the
     * AutomaticBrightnessController changes in services.jar). Brightness follows the front
     * (under-display) ALS; the rear ALS only takes over when it is brighter than the front
     * brightening threshold, or when the front falls below it. Thresholds are absolute lux
     * splines, with a smaller brightening step behind a longer debounce.
     * Not from HyperOS: dim light on the rear ALS alone does not count, see
     * effectiveAssistLux().
     */
    private static Handler sTouchCoverHandler;

    // One thread for every controller, which is set up again when the display config changes
    private static synchronized Handler getTouchCoverHandler() {
        if (sTouchCoverHandler == null) {
            final HandlerThread thread = new HandlerThread("abc-touch-cover",
                    Process.THREAD_PRIORITY_DISPLAY);
            thread.start();
            sTouchCoverHandler = new Handler(thread.getLooper());
        }
        return sTouchCoverHandler;
    }

    @Nullable
    private static Sensor resolveDualAlsAssistSensor(SensorManager sensorManager) {
        final String raw = SystemProperties.get(PROP_DUAL_ALS_SENSOR_TYPE, "").trim();
        if (raw.isEmpty()) {
            return sensorManager.getDefaultSensor(MIUI_ASSIST_LIGHT_SENSOR_TYPE);
        }
        try {
            final int sensorType = Integer.parseInt(raw);
            if (sensorType > 0) {
                return sensorManager.getDefaultSensor(sensorType);
            }
        } catch (NumberFormatException ignored) {
            // Non-numeric value: match against Sensor#getStringType() below.
        }
        final List<Sensor> sensors = sensorManager.getSensorList(Sensor.TYPE_ALL);
        for (int i = 0; i < sensors.size(); i++) {
            final Sensor s = sensors.get(i);
            if (raw.equals(s.getStringType())) {
                return s;
            }
        }
        return null;
    }

    private static float resolveDualAlsHbmMinLux() {
        final String raw = SystemProperties.get(PROP_DUAL_ALS_HBM_MIN_LUX, "").trim();
        if (raw.isEmpty()) {
            return MIUI_HBM_MINIMUM_LUX;
        }
        try {
            final float value = Float.parseFloat(raw);
            if (Float.isNaN(value) || Float.isInfinite(value)) {
                return MIUI_HBM_MINIMUM_LUX;
            }
            return value <= 0f ? Float.POSITIVE_INFINITY : value;
        } catch (NumberFormatException e) {
            Slog.w(TAG, "Invalid " + PROP_DUAL_ALS_HBM_MIN_LUX + "='" + raw
                    + "', falling back to default " + MIUI_HBM_MINIMUM_LUX);
            return MIUI_HBM_MINIMUM_LUX;
        }
    }

    private static int[] resolveDualAlsTouchCoverRect() {
        final String raw = SystemProperties.get(PROP_DUAL_ALS_TOUCH_COVER_RECT, "").trim();
        if (raw.isEmpty()) {
            return MIUI_TOUCH_COVER_RECT;
        }
        final String[] parts = raw.split(",");
        if (parts.length == 4) {
            try {
                return new int[] {
                        Integer.parseInt(parts[0].trim()),
                        Integer.parseInt(parts[1].trim()),
                        Integer.parseInt(parts[2].trim()),
                        Integer.parseInt(parts[3].trim())
                };
            } catch (NumberFormatException ignored) {
                // Fall through to warning + default
            }
        }
        Slog.w(TAG, "Invalid " + PROP_DUAL_ALS_TOUCH_COVER_RECT + "='" + raw
                + "', falling back to default");
        return MIUI_TOUCH_COVER_RECT;
    }

    private final class MiuiAmbientPolicy implements SensorEventListener {
        private final Sensor mAssistSensor;
        private final float mHbmMinLux;
        private final int[] mTouchCoverRectConfig;
        private final Handler mPolicyHandler;
        private final AmbientLightRingBuffer mAssistRingBuffer;
        private final Spline mBrighteningSpline;
        private final Spline mBrighteningSmallSpline;
        private final Spline mDarkeningSpline;
        private final Rect mTouchCoverRect = new Rect();

        private boolean mEnabled;
        private boolean mAssistLuxValid;
        private long mAssistEnableTime;
        private int mUseSensor = MIUI_LUX_INVALID;
        private float mMainFastLux = -1f;
        private float mMainSlowLux = -1f;
        // The front lux after its debounce, which the rear one is weighed against
        private float mFrontLux = -1f;
        // What the rear sensor measures, and what counts of it
        private float mAssistRawFastLux = -1f;
        private float mAssistRawSlowLux = -1f;
        private float mAssistFastLux = -1f;
        private float mAssistSlowLux = -1f;
        private float mAssistBrighteningThreshold = -1f;
        private float mAssistBrighteningSmallThreshold = -1f;
        private float mAssistDarkeningThreshold = -1f;

        private CameraManager mCameraManager;
        private final ArraySet<String> mActiveTorchIds = new ArraySet<>();
        private long mTorchOffTime;
        private final CameraManager.TorchCallback mTorchCallback =
                new CameraManager.TorchCallback() {
                    @Override
                    public void onTorchModeChanged(@NonNull String cameraId, boolean enabled) {
                        final boolean wasOn = !mActiveTorchIds.isEmpty();
                        if (enabled) {
                            mActiveTorchIds.add(cameraId);
                        } else {
                            mActiveTorchIds.remove(cameraId);
                        }
                        final boolean isOn = !mActiveTorchIds.isEmpty();
                        if (!wasOn && isOn) {
                            Slog.i(TAG, "MiuiAmbientPolicy: torch on (camera " + cameraId
                                    + "), suppressing rear ALS");
                            resetAssistForTorch(true /* revertToMain */);
                        } else if (wasOn && !isOn) {
                            mTorchOffTime = mClock.uptimeMillis();
                            Slog.i(TAG, "MiuiAmbientPolicy: torch off (camera " + cameraId
                                    + "), holding rear ALS for " + MIUI_TORCH_OFF_ASSIST_DELAY_MS
                                    + "ms");
                            resetAssistForTorch(false /* revertToMain */);
                        }
                    }

                    @Override
                    public void onTorchModeUnavailable(@NonNull String cameraId) {
                        if (mActiveTorchIds.remove(cameraId) && mActiveTorchIds.isEmpty()) {
                            mTorchOffTime = mClock.uptimeMillis();
                            resetAssistForTorch(false /* revertToMain */);
                        }
                    }
                };

        // Touches are tracked on their own thread, like the miui-gesture thread of HyperOS
        private final Handler mTouchHandler;
        private InputMonitor mInputMonitor;
        private InputEventReceiver mInputReceiver;
        private int mPointersInArea;
        private volatile boolean mTouchingInArea;
        private volatile long mLastTouchInAreaTime = -MIUI_GAME_TOUCH_DROP_MS;
        private final ContentObserver mGameObserver;
        private boolean mGameActive;
        private long mEnterGameTime;
        // Transient dim-lux spike guard (e.g. passing vehicle LED headlights at night)
        private static final float TRANSIENT_DIM_MAX_LUX = 30f;
        private static final float TRANSIENT_SPIKE_MIN_DELTA_LUX = 15f;
        private static final float TRANSIENT_SPIKE_MIN_RATIO = 2.5f;
        private static final long TRANSIENT_RETURN_WINDOW_MS = 8_000L;
        private static final long TRANSIENT_GUARD_HOLD_MS = 45_000L;
        private static final long TRANSIENT_DEBOUNCE_LEVEL1_MS = 3_500L;
        private static final long TRANSIENT_DEBOUNCE_LEVEL2_MS = 5_000L;
        private long mLastBrightenFromDimTime;
        private float mBrightenFromDimBaseLux = -1f;
        private long mLastTransientSpikeTime;
        private int mTransientSpikeCount;
        private final DisplayManager.DisplayListener mDisplayListener =
                new DisplayManager.DisplayListener() {
                    @Override
                    public void onDisplayAdded(int displayId) {
                    }

                    @Override
                    public void onDisplayRemoved(int displayId) {
                    }

                    @Override
                    public void onDisplayChanged(int displayId) {
                        if (displayId == Display.DEFAULT_DISPLAY) {
                            updateTouchCoverRect();
                        }
                    }
                };

        MiuiAmbientPolicy(Sensor assistSensor, Looper looper) {
            mAssistSensor = assistSensor;
            mHbmMinLux = resolveDualAlsHbmMinLux();
            mTouchCoverRectConfig = resolveDualAlsTouchCoverRect();
            mPolicyHandler = new Handler(looper) {
                @Override
                public void handleMessage(Message msg) {
                    if (msg.what == MSG_UPDATE_ASSIST_LUX) {
                        long time = mClock.uptimeMillis();
                        if (isAssistSuppressedByTorch(time)) {
                            return;
                        }
                        mAssistRingBuffer.prune(time - MIUI_RING_BUFFER_HORIZON_MS);
                        updateAssistAmbientLux(time);
                    }
                }
            };
            mTouchHandler = getTouchCoverHandler();
            mGameObserver = new ContentObserver(mPolicyHandler) {
                @Override
                public void onChange(boolean selfChange) {
                    updateGameActive();
                }
            };
            mAssistRingBuffer = new AmbientLightRingBuffer(mNormalLightSensorRate,
                    mAmbientLightHorizonLong, mClock);
            float[] smallThresholds = new float[MIUI_BRIGHTENING_LUX.length];
            for (int i = 0; i < MIUI_BRIGHTENING_LUX.length; i++) {
                if (MIUI_BRIGHTENING_LUX[i] <= 10f) {
                    smallThresholds[i] = MIUI_BRIGHTENING_THRESHOLDS[i];
                } else {
                    smallThresholds[i] = Math.max(MIUI_BRIGHTENING_THRESHOLDS[i]
                            * MIUI_RATIO_FOR_BRIGHTEN_SMALL_THRESHOLD + MIUI_BRIGHTENING_LUX[i]
                            * (1f - MIUI_RATIO_FOR_BRIGHTEN_SMALL_THRESHOLD),
                            MIUI_BRIGHTENING_THRESHOLDS[i - 1]);
                }
            }
            mBrighteningSpline = Spline.createLinearSpline(MIUI_BRIGHTENING_LUX,
                    MIUI_BRIGHTENING_THRESHOLDS);
            mBrighteningSmallSpline = Spline.createLinearSpline(MIUI_BRIGHTENING_LUX,
                    smallThresholds);
            mDarkeningSpline = Spline.createLinearSpline(MIUI_DARKENING_LUX,
                    MIUI_DARKENING_THRESHOLDS);
            Slog.i(TAG, "MiuiAmbientPolicy: assist light sensor " + mAssistSensor.getName());
        }

        float brighteningThreshold(float lux) {
            return lux > mHbmMinLux ? lux + 1f : mBrighteningSpline.interpolate(lux);
        }

        float brighteningSmallThreshold(float lux) {
            return lux > mHbmMinLux ? lux + 1f
                    : mBrighteningSmallSpline.interpolate(lux);
        }

        float darkeningThreshold(float lux) {
            return mDarkeningSpline.interpolate(lux);
        }

        boolean isUsingMainSensor() {
            return mUseSensor == MIUI_USE_MAIN_SENSOR;
        }

        void setEnabled(boolean enable) {
            if (enable && !mEnabled) {
                mEnabled = true;
                mAssistEnableTime = mClock.uptimeMillis();
                mSensorManager.registerListener(this, mAssistSensor,
                        mNormalLightSensorRate * 1000, mPolicyHandler);
                try {
                    mCameraManager = mContext.getSystemService(CameraManager.class);
                    mCameraManager.registerTorchCallback(mTorchCallback, mPolicyHandler);
                } catch (Exception e) {
                    Slog.w(TAG, "MiuiAmbientPolicy: torch callback unavailable", e);
                    mCameraManager = null;
                }
                setTouchTrackingEnabled(true);
                mContext.getContentResolver().registerContentObserver(
                        Settings.Secure.getUriFor(MIUI_GAMING_MODE_ACTIVE), false,
                        mGameObserver, UserHandle.USER_ALL);
                updateGameActive();
            } else if (!enable && mEnabled) {
                mEnabled = false;
                mAssistLuxValid = false;
                mAssistRingBuffer.clear();
                mUseSensor = MIUI_LUX_INVALID;
                mMainFastLux = -1f;
                mMainSlowLux = -1f;
                mFrontLux = -1f;
                clearAssistLux();
                mLastBrightenFromDimTime = 0L;
                mBrightenFromDimBaseLux = -1f;
                mLastTransientSpikeTime = 0L;
                mTransientSpikeCount = 0;
                mPolicyHandler.removeMessages(MSG_UPDATE_ASSIST_LUX);
                mSensorManager.unregisterListener(this);
                if (mCameraManager != null) {
                    mCameraManager.unregisterTorchCallback(mTorchCallback);
                    mCameraManager = null;
                }
                mActiveTorchIds.clear();
                setTouchTrackingEnabled(false);
                mContext.getContentResolver().unregisterContentObserver(mGameObserver);
            }
        }

        private boolean isAssistSuppressedByTorch(long now) {
            return !mActiveTorchIds.isEmpty()
                    || (mTorchOffTime > 0L
                            && now - mTorchOffTime <= MIUI_TORCH_OFF_ASSIST_DELAY_MS);
        }

        private void resetAssistForTorch(boolean revertToMain) {
            mPolicyHandler.removeMessages(MSG_UPDATE_ASSIST_LUX);
            mAssistRingBuffer.clear();
            mAssistLuxValid = false;
            clearAssistLux();
            if (revertToMain && mUseSensor == MIUI_USE_ASSIST_SENSOR && mMainFastLux >= 0f) {
                mUseSensor = MIUI_USE_MAIN_SENSOR;
                settleFrontLux();
                applyAmbientLux(true, mMainFastLux, true, true);
            }
        }

        private void clearAssistLux() {
            mAssistRawFastLux = -1f;
            mAssistRawSlowLux = -1f;
            mAssistFastLux = -1f;
            mAssistSlowLux = -1f;
        }

        /** Position of lux between from and to on a logarithmic scale, as the eye sees it. */
        private float luxRamp(float lux, float from, float to) {
            return MathUtils.constrain(
                    (float) (Math.log(lux / from) / Math.log(to / from)), 0f, 1f);
        }

        /**
         * The part of the rear lux that counts. Up to ASSIST_DIM_LUX the front sensor decides
         * alone, from ASSIST_BRIGHT_LUX on the rear lux counts in full (light from behind the
         * phone outdoors), in between it is mixed in. While the front sensor sees no light, the
         * rear one only counts from ASSIST_DARK_FRONT_MIN_LUX on and in full from
         * ASSIST_DARK_FRONT_FULL_LUX: less is a lamp in a dark room, more is a covered front
         * sensor. Never below the front lux when the rear
         * sensor is brighter, and rising with both.
         */
        private float effectiveAssistLux(float rearLux) {
            final float frontLux = Math.max(mFrontLux, 0f);
            if (rearLux <= frontLux) {
                return rearLux;
            }
            final float trust = Math.max(
                    luxRamp(frontLux + 1f, 1f, ASSIST_LIT_FRONT_LUX + 1f),
                    luxRamp(rearLux, ASSIST_DARK_FRONT_MIN_LUX, ASSIST_DARK_FRONT_FULL_LUX));
            final float weight = trust * luxRamp(rearLux, ASSIST_DIM_LUX, ASSIST_BRIGHT_LUX);
            if (weight <= 0f) {
                return frontLux;
            }
            if (weight >= 1f) {
                return rearLux;
            }
            return (float) Math.expm1((1f - weight) * Math.log1p(frontLux)
                    + weight * Math.log1p(rearLux));
        }

        /** Call when the front lux is taken over, before it is compared with the rear one. */
        private void settleFrontLux() {
            mFrontLux = mMainFastLux;
            if (mAssistRawFastLux >= 0f) {
                mAssistFastLux = effectiveAssistLux(mAssistRawFastLux);
                mAssistSlowLux = effectiveAssistLux(mAssistRawSlowLux);
            }
        }

        private void measureAssistLux(long time) {
            mAssistRawSlowLux = calculateAssistAmbientLux(time, mAmbientLightHorizonLong);
            mAssistRawFastLux = calculateAssistAmbientLux(time, mAmbientLightHorizonShort);
            mAssistSlowLux = effectiveAssistLux(mAssistRawSlowLux);
            mAssistFastLux = effectiveAssistLux(mAssistRawFastLux);
        }

        @Override
        public void onSensorChanged(SensorEvent event) {
            if (!mEnabled) {
                return;
            }
            final long time = mClock.uptimeMillis();
            mPolicyHandler.removeMessages(MSG_UPDATE_ASSIST_LUX);
            // The torch lights the rear sensor
            if (isAssistSuppressedByTorch(time)) {
                return;
            }
            mAssistRingBuffer.prune(time - MIUI_RING_BUFFER_HORIZON_MS);
            mAssistRingBuffer.push(time, event.values[0]);
            updateAssistAmbientLux(time);
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
        }

        private float calculateAssistAmbientLux(long now, long horizon) {
            final int n = mAssistRingBuffer.size();
            if (n == 0) {
                return -1f;
            }
            int endIndex = 0;
            final long horizonStartTime = now - horizon;
            for (int i = 0; i < n - 1 && mAssistRingBuffer.getTime(i + 1) <= horizonStartTime;
                    i++) {
                endIndex++;
            }
            float sum = 0;
            float totalWeight = 0;
            long endTime = AMBIENT_LIGHT_PREDICTION_TIME_MILLIS;
            for (int i = n - 1; i >= endIndex; i--) {
                long eventTime = mAssistRingBuffer.getTime(i);
                if (i == endIndex && eventTime < horizonStartTime) {
                    eventTime = horizonStartTime;
                }
                final long startTime = eventTime - now;
                final float weight = calculateWeight(startTime, endTime);
                totalWeight += weight;
                sum += mAssistRingBuffer.getLux(i) * weight;
                endTime = startTime;
            }
            return sum / totalWeight;
        }

        private long nextAssistBrighteningTransition(long time, float threshold, long debounce) {
            long earliestValidTime = time;
            for (int i = mAssistRingBuffer.size() - 1;
                    i >= 0 && effectiveAssistLux(mAssistRingBuffer.getLux(i)) > threshold;
                    i--) {
                earliestValidTime = mAssistRingBuffer.getTime(i);
            }
            return earliestValidTime + debounce;
        }

        private long nextAssistDarkeningTransition(long time) {
            long earliestValidTime = time;
            for (int i = mAssistRingBuffer.size() - 1;
                    i >= 0 && effectiveAssistLux(mAssistRingBuffer.getLux(i))
                            < mAssistDarkeningThreshold; i--) {
                earliestValidTime = mAssistRingBuffer.getTime(i);
            }
            return earliestValidTime
                    + mAutoBrightnessConfigData.debounceConfig().darkening();
        }

        private void updateAssistThresholds() {
            mAssistBrighteningThreshold = brighteningThreshold(mAssistFastLux);
            mAssistDarkeningThreshold = darkeningThreshold(mAssistFastLux);
            mAssistBrighteningSmallThreshold = brighteningSmallThreshold(mAssistFastLux);
        }

        // AutomaticBrightnessController#setAmbientLux(event, lux, needUpdateLux, needUpdateBrightness)
        private void applyAmbientLux(boolean mainEvent, float lux, boolean updateLux,
                boolean updateBrightness) {
            if (updateLux) {
                mPreThresholdLux = mAmbientLux;
                mAmbientLux = Math.max(lux, 0f);
                if (updateBrightness) {
                    recordTransientSpikeState(mPreThresholdLux, mAmbientLux, mClock.uptimeMillis());
                }
            }
            // The thresholds follow the front sensor even while the rear one sets the lux
            if (mainEvent || mUseSensor == MIUI_USE_MAIN_SENSOR) {
                mAmbientBrighteningThreshold = brighteningThreshold(mMainFastLux);
                mAmbientDarkeningThreshold = darkeningThreshold(mMainFastLux);
                mAmbientBrighteningSmallThreshold = brighteningSmallThreshold(mMainFastLux);
            }
            if (updateLux) {
                Slog.i(TAG, "MiuiAmbientPolicy: " + (mainEvent ? "main" : "assist")
                        + " event, sensor=" + (isUsingMainSensor() ? "main" : "assist")
                        + ", mAmbientLux=" + mAmbientLux + ", mPreThresholdLux="
                        + mPreThresholdLux + ", mMainFastLux=" + mMainFastLux
                        + ", mAssistFastLux=" + mAssistFastLux
                        + ", mAssistRawFastLux=" + mAssistRawFastLux);
                mHbmController.onAmbientLuxChange(mAmbientLux);
                mShortTermModel.maybeReset(mAmbientLux);
                if (updateBrightness) {
                    updateAutoBrightness(true /* sendUpdate */, false /* isManuallySet */);
                }
            }
        }

        private void recordTransientSpikeState(float prevLux, float newLux, long now) {
            if (now - mLastTransientSpikeTime > TRANSIENT_GUARD_HOLD_MS) {
                mTransientSpikeCount = 0;
            }
            if (prevLux >= 0f && prevLux <= TRANSIENT_DIM_MAX_LUX
                    && newLux >= prevLux + TRANSIENT_SPIKE_MIN_DELTA_LUX
                    && newLux >= Math.max(prevLux, 1f) * TRANSIENT_SPIKE_MIN_RATIO) {
                mLastBrightenFromDimTime = now;
                mBrightenFromDimBaseLux = prevLux;
            } else if (mLastBrightenFromDimTime > 0L
                    && now - mLastBrightenFromDimTime <= TRANSIENT_RETURN_WINDOW_MS
                    && newLux <= Math.max(TRANSIENT_DIM_MAX_LUX, mBrightenFromDimBaseLux * 1.5f)
                    && newLux < prevLux * 0.6f) {
                mTransientSpikeCount = Math.min(mTransientSpikeCount + 1, 2);
                mLastTransientSpikeTime = now;
                mLastBrightenFromDimTime = 0L;
                Slog.i(TAG, "MiuiAmbientPolicy: transient dim-lux spike detected (count="
                        + mTransientSpikeCount + "), extending brightening debounce");
            } else if (newLux > TRANSIENT_DIM_MAX_LUX * 2f
                    && now - mLastBrightenFromDimTime > TRANSIENT_RETURN_WINDOW_MS) {
                mLastBrightenFromDimTime = 0L;
                mTransientSpikeCount = 0;
            }
        }

        long brighteningDebounce(long now, boolean small) {
            final long base = small
                    ? MIUI_SMALL_BRIGHTENING_DEBOUNCE_MS : mAutoBrightnessConfigData.debounceConfig().brightening();
            if (mTransientSpikeCount > 0 && mAmbientLux <= TRANSIENT_DIM_MAX_LUX) {
                if (now - mLastTransientSpikeTime <= TRANSIENT_GUARD_HOLD_MS) {
                    final long guard = mTransientSpikeCount >= 2
                            ? TRANSIENT_DEBOUNCE_LEVEL2_MS : TRANSIENT_DEBOUNCE_LEVEL1_MS;
                    return Math.max(base, guard);
                }
                mTransientSpikeCount = 0;
            }
            return base;
        }

        // DualSensorPolicy#setAmbientLuxWhenInvalid(HANDLE_MAIN_LUX_EVENT)
        void initMainAmbientLux(float lux) {
            mMainSlowLux = lux;
            mMainFastLux = lux;
            settleFrontLux();
            if (mUseSensor != MIUI_USE_ASSIST_SENSOR || lux >= mAssistFastLux) {
                mUseSensor = MIUI_USE_MAIN_SENSOR;
                applyAmbientLux(true, lux, true, false);
            } else {
                applyAmbientLux(true, lux, false, false);
            }
        }

        // AutomaticBrightnessControllerImpl#shouldSkipBrighteningTransition: right after the
        // sensor turns on, a much brighter sample is taken at once
        boolean skipBrighteningTransition() {
            final int n = mAmbientLightRingBuffer.size();
            if (n == 0) {
                return false;
            }
            final float lux = mAmbientLightRingBuffer.getLux(n - 1);
            if (mClock.uptimeMillis() > mLightSensorEnableTime + MIUI_ALLOW_FAST_RATE_TIME_MS
                    || lux < mAmbientBrighteningThreshold
                    || lux < MIUI_SKIP_TRANSITION_LUX + mAmbientLux
                    || lux < MIUI_ALLOW_FAST_RATE_RATIO * mAmbientLux + mAmbientLux) {
                return false;
            }
            if (!isUsingMainSensor() && lux < mAssistFastLux) {
                return false;
            }
            mUseSensor = MIUI_USE_MAIN_SENSOR;
            mMainSlowLux = lux;
            mMainFastLux = lux;
            settleFrontLux();
            Slog.i(TAG, "MiuiAmbientPolicy: skip brightening transition, lux=" + lux
                    + ", mAmbientLux=" + mAmbientLux);
            applyAmbientLux(true, lux, true, true);
            return true;
        }

        // DualSensorPolicy#updateDualSensorPolicy(HANDLE_MAIN_LUX_EVENT)
        void updateMainAmbientLux(long time) {
            mMainSlowLux = calculateAmbientLux(time, mAmbientLightHorizonLong);
            mMainFastLux = calculateAmbientLux(time, mAmbientLightHorizonShort);
            final float brighteningThreshold = mMainFastLux < mAmbientBrighteningThreshold
                    ? mAmbientBrighteningSmallThreshold : mAmbientBrighteningThreshold;
            final float darkeningThreshold = mAmbientDarkeningThreshold;
            long nextBrightenTransition = nextAmbientLightBrighteningTransition(time, mMainFastLux);
            long nextDarkenTransition = nextAmbientLightDarkeningTransition(time);
            if (mMainSlowLux >= brighteningThreshold && mMainFastLux >= brighteningThreshold
                    && nextBrightenTransition <= time) {
                settleFrontLux();
                if (isUsingMainSensor() || (mUseSensor == MIUI_USE_ASSIST_SENSOR
                        && mMainFastLux >= mAssistFastLux)) {
                    mUseSensor = MIUI_USE_MAIN_SENSOR;
                    applyAmbientLux(true, mMainFastLux, true, true);
                } else {
                    applyAmbientLux(true, mMainFastLux, false, false);
                }
                nextBrightenTransition = nextAmbientLightBrighteningTransition(time);
                nextDarkenTransition = nextAmbientLightDarkeningTransition(time);
            } else if (mMainFastLux <= darkeningThreshold && nextDarkenTransition <= time) {
                settleFrontLux();
                if (mUseSensor != MIUI_LUX_INVALID
                        && (isAssistSuppressedByTorch(time) || mAssistFastLux < 0f
                                || mMainFastLux >= mAssistFastLux)) {
                    mUseSensor = MIUI_USE_MAIN_SENSOR;
                    applyAmbientLux(true, mMainFastLux, true, true);
                } else if (isUsingMainSensor()) {
                    // The front fell below the rear: follow the rear
                    mUseSensor = MIUI_USE_ASSIST_SENSOR;
                    updateAssistThresholds();
                    applyAmbientLux(true, mAssistFastLux, true, true);
                } else {
                    applyAmbientLux(true, mMainFastLux, false, false);
                }
                nextBrightenTransition = nextAmbientLightBrighteningTransition(time);
                nextDarkenTransition = nextAmbientLightDarkeningTransition(time);
            }
            final long nextTransitionTime = Math.min(nextDarkenTransition, nextBrightenTransition);
            mHandler.sendEmptyMessageAtTime(MSG_UPDATE_AMBIENT_LUX, convertToUptime(
                    nextTransitionTime > time ? nextTransitionTime
                            : time + mNormalLightSensorRate));
        }

        private void updateAssistAmbientLux(long time) {
            if (isAssistSuppressedByTorch(time) || mAssistRingBuffer.size() == 0) {
                return;
            }
            if (!mAssistLuxValid) {
                final long warmedUpTime = mLightSensorWarmUpTimeConfig + mAssistEnableTime;
                if (time < warmedUpTime) {
                    mPolicyHandler.sendEmptyMessageAtTime(MSG_UPDATE_ASSIST_LUX, warmedUpTime);
                    return;
                }
                // DualSensorPolicy#setAmbientLuxWhenInvalid(HANDLE_ASSIST_LUX_EVENT)
                measureAssistLux(time);
                mAssistRawSlowLux = mAssistRawFastLux;
                mAssistSlowLux = mAssistFastLux;
                if ((isUsingMainSensor() && mAssistFastLux > mAmbientBrighteningThreshold)
                        || (mUseSensor == MIUI_USE_ASSIST_SENSOR
                                && mAssistFastLux >= mAssistBrighteningThreshold
                                && mAssistFastLux > mMainFastLux)) {
                    mUseSensor = MIUI_USE_ASSIST_SENSOR;
                    applyAmbientLux(false, mAssistFastLux, true, true);
                }
                updateAssistThresholds();
                mAssistLuxValid = true;
            }

            // DualSensorPolicy#updateDualSensorPolicy(HANDLE_ASSIST_LUX_EVENT)
            measureAssistLux(time);
            final boolean small = mAssistFastLux < mAssistBrighteningThreshold;
            final float assistBrighteningThreshold = small
                    ? mAssistBrighteningSmallThreshold : mAssistBrighteningThreshold;
            long nextBrightenTransition = nextAssistBrighteningTransition(time,
                    assistBrighteningThreshold, brighteningDebounce(time, small));
            long nextDarkenTransition = nextAssistDarkeningTransition(time);
            if ((mAssistSlowLux >= assistBrighteningThreshold
                    && mAssistFastLux >= assistBrighteningThreshold
                    && nextBrightenTransition <= time)
                    || (mAssistFastLux <= mAssistDarkeningThreshold
                            && nextDarkenTransition <= time)) {
                if ((isUsingMainSensor() && mAssistSlowLux > mAmbientBrighteningThreshold
                        && mAssistFastLux > mAmbientBrighteningThreshold)
                        || (mUseSensor == MIUI_USE_ASSIST_SENSOR
                                && mAssistFastLux > mMainFastLux)) {
                    mUseSensor = MIUI_USE_ASSIST_SENSOR;
                    applyAmbientLux(false, mAssistFastLux, true, true);
                } else if (mUseSensor == MIUI_USE_ASSIST_SENSOR) {
                    mUseSensor = MIUI_USE_MAIN_SENSOR;
                    settleFrontLux();
                    applyAmbientLux(false, mMainFastLux, true, true);
                }
                updateAssistThresholds();
                nextBrightenTransition = nextAssistBrighteningTransition(time,
                        mAssistBrighteningThreshold, brighteningDebounce(time, false));
                nextDarkenTransition = nextAssistDarkeningTransition(time);
            }
            final long nextTransitionTime = Math.min(nextDarkenTransition, nextBrightenTransition);
            mPolicyHandler.sendEmptyMessageAtTime(MSG_UPDATE_ASSIST_LUX,
                    nextTransitionTime > time ? nextTransitionTime
                            : time + mNormalLightSensorRate);
        }

        // TouchCoverProtectionHelper: in landscape a finger over the front ALS area drops its
        // samples while it touches there and for a moment after
        boolean isTouchCoverProtectionActive() {
            return mTouchingInArea || mClock.uptimeMillis() - mLastTouchInAreaTime
                    < MIUI_TOUCH_EVENT_DEBOUNCE_MS;
        }

        // AutomaticBrightnessControllerImpl.dropDecreaseLuxIfNeeded
        boolean dropDecreaseLuxInGame() {
            if (!mGameActive) {
                return false;
            }
            final long now = mClock.uptimeMillis();
            return now - mEnterGameTime <= MIUI_GAME_ENTER_DROP_MS
                    || now - mLastTouchInAreaTime <= MIUI_GAME_TOUCH_DROP_MS;
        }

        private void updateGameActive() {
            final boolean active = Settings.Secure.getIntForUser(mContext.getContentResolver(),
                    MIUI_GAMING_MODE_ACTIVE, 0, UserHandle.USER_CURRENT) != 0;
            if (active && !mGameActive) {
                mEnterGameTime = mClock.uptimeMillis();
            }
            if (active != mGameActive) {
                Slog.i(TAG, "MiuiAmbientPolicy: game scene " + (active ? "on" : "off"));
            }
            mGameActive = active;
        }

        private void setTouchTrackingEnabled(boolean enable) {
            mTouchHandler.post(() -> updateTouchTracking(enable));
        }

        private void updateTouchTracking(boolean enable) {
            if (enable && mInputMonitor == null) {
                try {
                    mInputMonitor = mContext.getSystemService(InputManager.class)
                            .monitorGestureInput("abc-touch-cover", Display.DEFAULT_DISPLAY);
                    mInputReceiver = new InputEventReceiver(mInputMonitor.getInputChannel(),
                            mTouchHandler.getLooper()) {
                        @Override
                        public void onInputEvent(InputEvent event) {
                            if (event instanceof MotionEvent) {
                                onTouchEvent((MotionEvent) event);
                            }
                            finishInputEvent(event, false /* handled */);
                        }
                    };
                } catch (Exception e) {
                    Slog.w(TAG, "MiuiAmbientPolicy: touch monitor unavailable", e);
                    mInputMonitor = null;
                    return;
                }
                mContext.getSystemService(DisplayManager.class)
                        .registerDisplayListener(mDisplayListener, mTouchHandler);
                updateTouchCoverRect();
            } else if (!enable && mInputMonitor != null) {
                mContext.getSystemService(DisplayManager.class)
                        .unregisterDisplayListener(mDisplayListener);
                mInputReceiver.dispose();
                mInputReceiver = null;
                mInputMonitor.dispose();
                mInputMonitor = null;
                mPointersInArea = 0;
                mTouchingInArea = false;
            }
        }

        private void onTouchEvent(MotionEvent event) {
            if (!event.isTouchEvent()) {
                return;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_POINTER_DOWN:
                    for (int i = 0; i < event.getPointerCount(); i++) {
                        final int bit = 1 << event.getPointerId(i);
                        if (mTouchCoverRect.contains(Math.round(event.getX(i)),
                                Math.round(event.getY(i)))) {
                            mPointersInArea |= bit;
                        } else {
                            mPointersInArea &= ~bit;
                        }
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    mPointersInArea = 0;
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                    mPointersInArea &= ~(1 << event.getPointerId(event.getActionIndex()));
                    break;
            }
            mTouchingInArea = mPointersInArea != 0;
            if (mTouchingInArea) {
                mLastTouchInAreaTime = mClock.uptimeMillis();
            }
        }

        private void updateTouchCoverRect() {
            final DisplayInfo info = LocalServices.getService(DisplayManagerInternal.class)
                    .getDisplayInfo(Display.DEFAULT_DISPLAY);
            if (info == null) {
                return;
            }
            final float physicalWidth = info.getMode().getPhysicalWidth();
            final float physicalHeight = info.getMode().getPhysicalHeight();
            if (mTouchCoverRectConfig[2] <= mTouchCoverRectConfig[0]
                    || mTouchCoverRectConfig[3] <= mTouchCoverRectConfig[1]) {
                mTouchCoverRect.setEmpty();
                return;
            }
            // Only in landscape, where the hand holding the phone covers the sensor
            if (info.rotation == Surface.ROTATION_90) {
                mTouchCoverRect.set(mTouchCoverRectConfig[1], (int) (physicalWidth
                        - mTouchCoverRectConfig[2]), mTouchCoverRectConfig[3],
                        (int) (physicalWidth - mTouchCoverRectConfig[0]));
                mTouchCoverRect.scale(info.logicalHeight / physicalWidth);
            } else if (info.rotation == Surface.ROTATION_270) {
                mTouchCoverRect.set((int) (physicalHeight - mTouchCoverRectConfig[3]),
                        mTouchCoverRectConfig[0], (int) (physicalHeight
                                - mTouchCoverRectConfig[1]), mTouchCoverRectConfig[2]);
                mTouchCoverRect.scale(info.logicalHeight / physicalWidth);
            } else {
                mTouchCoverRect.setEmpty();
            }
        }

        void dump(PrintWriter pw) {
            pw.println("  MiuiAmbientPolicy:");
            pw.println("    mAssistSensor=" + mAssistSensor.getName()
                    + " (type=" + mAssistSensor.getType()
                    + ", stringType=" + mAssistSensor.getStringType() + ")");
            pw.println("    mHbmMinLux=" + mHbmMinLux
                    + ", mTouchCoverRectConfig=" + Arrays.toString(mTouchCoverRectConfig));
            pw.println("    mUseSensor=" + (isUsingMainSensor() ? "main"
                    : mUseSensor == MIUI_USE_ASSIST_SENSOR ? "assist" : "invalid"));
            pw.println("    mMainFastLux=" + mMainFastLux + ", mMainSlowLux=" + mMainSlowLux);
            pw.println("    mAssistFastLux=" + mAssistFastLux + ", mAssistSlowLux="
                    + mAssistSlowLux + ", mAssistRawFastLux=" + mAssistRawFastLux
                    + ", mAssistRawSlowLux=" + mAssistRawSlowLux + ", mFrontLux=" + mFrontLux);
            pw.println("    mAmbientBrighteningSmallThreshold="
                    + mAmbientBrighteningSmallThreshold);
            pw.println("    mAssistBrighteningThreshold=" + mAssistBrighteningThreshold
                    + ", mAssistBrighteningSmallThreshold=" + mAssistBrighteningSmallThreshold
                    + ", mAssistDarkeningThreshold=" + mAssistDarkeningThreshold);
            pw.println("    mAssistRingBuffer=" + mAssistRingBuffer);
            pw.println("    mTorchOn=" + !mActiveTorchIds.isEmpty()
                    + ", mActiveTorchIds=" + mActiveTorchIds
                    + ", mTouchCoverRect=" + mTouchCoverRect
                    + ", isTouchCoverProtectionActive=" + isTouchCoverProtectionActive());
            pw.println("    mGameActive=" + mGameActive + ", dropDecreaseLuxInGame="
                    + dropDecreaseLuxInGame());
        }
    }

    public static class Injector {
        public Handler getBackgroundThreadHandler() {
            return BackgroundThread.getHandler();
        }

        Clock createClock() {
            return new RealClock();
        }
    }
}
