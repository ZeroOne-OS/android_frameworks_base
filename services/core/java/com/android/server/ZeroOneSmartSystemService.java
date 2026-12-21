/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothProfile;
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
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Binder;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.util.Slog;

import com.android.internal.os.BackgroundThread;

import org.json.JSONObject;

import java.util.Calendar;

/**
 * Unified, low-overhead system service coordinating ZeroOne OS's smart automations & gestures:
 *
 * <ul>
 *   <li>Per-network Private DNS (Wi-Fi vs Cellular + automatic captive portal bypass)</li>
 *   <li>Smart AOD Schedule &amp; Charge-Only AOD (yields cleanly to Sleep Mode)</li>
 *   <li>Scheduled Extra Dim night comfort window</li>
 *   <li>Smart Call Haptics (connect / disconnect) &amp; Flip-to-Silence incoming calls</li>
 *   <li>Headset / TWS safe volume guard &amp; optional music app auto-launch</li>
 *   <li>Back Tap (2x / 3x Quick Tap while screen is ON — zero idle drain)</li>
 *   <li>Flip-to-Shhh (Auto DND when placed face-down) &amp; Chop-Chop Flashlight</li>
 *   <li>Battery Target Chime &amp; Low-Battery Alert (once per cycle)</li>
 *   <li>Weekly Scheduled Auto-Reboot Maintenance (strict idle/battery/call guards)</li>
 * </ul>
 */
public final class ZeroOneSmartSystemService extends SystemService {

    private static final String TAG = "ZeroOneSmartSys";
    private static final String ACTION_SCHEDULE_TICK = "org.zeroone.action.SMART_SCHEDULE_TICK";
    private static final String ACTION_MAINT_REBOOT = "org.zeroone.action.MAINT_REBOOT_TICK";

    private final Context mContext;
    private Handler mHandler;
    private SensorManager mSensorManager;
    private Vibrator mVibrator;
    private CameraManager mCameraManager;
    private String mTorchCameraId;
    private boolean mTorchOn;

    // Live device state
    private boolean mScreenOn = true;
    private boolean mPlugged;
    private int mBatteryLevel = 100;
    private int mLastCallState = TelephonyManager.CALL_STATE_IDLE;
    private boolean mCallConnectedOnce;

    // #5 Per-Network Private DNS
    private String mDnsWifiHost = "";
    private String mDnsMobileHost = "";
    private boolean mDnsAutoBypassCaptive = true;

    // #6 Smart AOD Schedule
    private int mAodMode = 0; // 0=system, 1=scheduled, 2=charge-only
    private String mAodWindow = "07:00-23:00";

    // #7 Scheduled Extra Dim
    private String mExtraDimSchedule = "";
    private boolean mExtraDimAppliedByUs;

    // #13 Smart Call Haptics & Flip-to-Silence
    private boolean mCallVibConnect;
    private boolean mCallVibDisconnect;
    private boolean mCallFlipSilence;

    // #14 Headset / TWS Auto-Action
    private int mHeadsetSafeVolPct = 0; // 0 = off
    private String mHeadsetLaunchPkg = "";

    // #16 Back Tap & #17 Flip-to-Shhh / Chop-Chop Torch
    private boolean mBackTapEnabled;
    private String mBackTapDoubleAction = "screenshot";
    private String mBackTapTripleAction = "torch";
    private int mBackTapSensitivity = 2; // 1=low, 2=med, 3=high
    private boolean mFlipDndEnabled;
    private boolean mChopTorchEnabled;
    private boolean mFlipDndAppliedByUs;

    // Sensor tracking
    private boolean mAccelRegistered;
    private float mGravityZ = 9.8f;
    private long mLastTapMs;
    private int mTapCount;
    private long mLastChopPeakMs;
    private int mChopCount;
    private long mFaceDownSinceMs;
    private final Runnable mDispatchTapRunnable = this::dispatchBackTap;

    // #20 Battery Target Chime
    private int mAlertHighPct = 0;
    private int mAlertLowPct = 0;
    private boolean mAlertVibrateOnly;
    private boolean mHighAlertFiredThisCharge;
    private boolean mLowAlertFiredThisDischarge;

    // #21 Weekly Auto-Reboot
    private boolean mAutoRebootEnabled;
    private int mAutoRebootDay = Calendar.SUNDAY;
    private int mAutoRebootHour = 3;
    private int mAutoRebootMinBattery = 30;

    private final SensorEventListener mAccelListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length < 3) return;
            final float x = event.values[0];
            final float y = event.values[1];
            final float z = event.values[2];
            final long now = SystemClock.elapsedRealtime();

            // Low-pass gravity estimate on Z for face-down detection
            mGravityZ = mGravityZ * 0.85f + z * 0.15f;
            float linZ = Math.abs(z - mGravityZ);
            float mag = (float) Math.sqrt(x * x + y * y + z * z);

            // 1. Flip-to-Silence ringing call
            if (mCallFlipSilence && mLastCallState == TelephonyManager.CALL_STATE_RINGING) {
                if (mGravityZ < -7.8f && Math.abs(x) < 3.5f && Math.abs(y) < 3.5f) {
                    silenceRingingCall();
                }
            }

            // 2. Flip-to-Shhh (Auto DND when steadily face-down > 1.8s)
            if (mFlipDndEnabled && mLastCallState == TelephonyManager.CALL_STATE_IDLE) {
                boolean faceDown = mGravityZ < -8.0f && Math.abs(x) < 3.0f && Math.abs(y) < 3.0f;
                if (faceDown) {
                    if (mFaceDownSinceMs == 0L) {
                        mFaceDownSinceMs = now;
                    } else if (!mFlipDndAppliedByUs && now - mFaceDownSinceMs >= 1800L) {
                        setFlipDnd(true);
                    }
                } else {
                    mFaceDownSinceMs = 0L;
                    if (mFlipDndAppliedByUs && mGravityZ > -4.0f) {
                        setFlipDnd(false);
                    }
                }
            }

            // 3. Back Tap (Quick Tap 2x / 3x while screen is ON)
            if (mBackTapEnabled && mScreenOn) {
                float threshold = mBackTapSensitivity == 3 ? 3.2f
                        : (mBackTapSensitivity == 1 ? 6.0f : 4.5f);
                if (linZ > threshold && Math.abs(x) < 4.5f && Math.abs(y) < 4.5f) {
                    if (now - mLastTapMs > 90L && now - mLastTapMs < 420L) {
                        mTapCount++;
                    } else if (now - mLastTapMs >= 420L) {
                        mTapCount = 1;
                    } else {
                        return;
                    }
                    mLastTapMs = now;
                    mHandler.removeCallbacks(mDispatchTapRunnable);
                    if (mTapCount >= 3 && !TextUtils.isEmpty(mBackTapTripleAction)
                            && !"none".equals(mBackTapTripleAction)) {
                        dispatchBackTap();
                    } else {
                        mHandler.postDelayed(mDispatchTapRunnable, 360L);
                    }
                }
            }

            // 4. Chop-Chop Flashlight (2 sharp lateral swings within 700ms)
            if (mChopTorchEnabled && mag > 26.0f && Math.abs(x) > 16.0f) {
                if (now - mLastChopPeakMs > 140L && now - mLastChopPeakMs < 700L) {
                    mChopCount++;
                    mLastChopPeakMs = now;
                    if (mChopCount >= 2) {
                        mChopCount = 0;
                        toggleTorch();
                    }
                } else if (now - mLastChopPeakMs >= 700L) {
                    mChopCount = 1;
                    mLastChopPeakMs = now;
                }
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    public ZeroOneSmartSystemService(Context context) {
        super(context);
        mContext = context;
    }

    @Override
    public void onStart() {
        // Defer initialization to PHASE_BOOT_COMPLETED for zero boot overhead.
    }

    @Override
    public void onBootPhase(int phase) {
        if (phase != PHASE_BOOT_COMPLETED) return;
        mHandler = BackgroundThread.getHandler();
        mHandler.post(this::initOnBootCompleted);
    }

    private void initOnBootCompleted() {
        try {
            mSensorManager = mContext.getSystemService(SensorManager.class);
            mVibrator = mContext.getSystemService(Vibrator.class);
            mCameraManager = mContext.getSystemService(CameraManager.class);
            initTorchCameraId();

            PowerManager pm = mContext.getSystemService(PowerManager.class);
            mScreenOn = pm == null || pm.isInteractive();

            reloadSettings();
            registerObservers();
            registerReceivers();
            registerNetworkCallback();
            evaluateSchedules();
            scheduleAlarms();
            updateSensorRegistration();
        } catch (Throwable t) {
            Slog.e(TAG, "Failed initializing ZeroOneSmartSystemService", t);
        }
    }

    private void initTorchCameraId() {
        if (mCameraManager == null) return;
        try {
            for (String id : mCameraManager.getCameraIdList()) {
                CameraCharacteristics cc = mCameraManager.getCameraCharacteristics(id);
                Boolean flash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash)
                        && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    mTorchCameraId = id;
                    break;
                }
            }
            mCameraManager.registerTorchCallback(new CameraManager.TorchCallback() {
                @Override
                public void onTorchModeChanged(String cameraId, boolean enabled) {
                    if (TextUtils.equals(cameraId, mTorchCameraId)) {
                        mTorchOn = enabled;
                    }
                }
            }, mHandler);
        } catch (Throwable ignored) {
        }
    }

    private void registerObservers() {
        ContentResolver cr = mContext.getContentResolver();
        ContentObserver obs = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                reloadSettings();
                evaluateSchedules();
                scheduleAlarms();
                updateSensorRegistration();
            }
        };
        String[] keys = new String[] {
                Settings.System.ZEROONE_DNS_CONFIG,
                Settings.System.ZEROONE_AOD_SCHEDULE_MODE,
                Settings.System.ZEROONE_AOD_SCHEDULE_WINDOW,
                Settings.System.ZEROONE_EXTRA_DIM_SCHEDULE,
                Settings.System.ZEROONE_CALL_VIBRATE_CONFIG,
                Settings.System.ZEROONE_HEADSET_AUTO_CONFIG,
                Settings.System.ZEROONE_BACK_TAP_CONFIG,
                Settings.System.ZEROONE_MOTION_GESTURES_CONFIG,
                Settings.System.ZEROONE_BATTERY_ALERT_CONFIG,
                Settings.System.ZEROONE_AUTO_REBOOT_CONFIG,
        };
        for (String key : keys) {
            cr.registerContentObserver(
                    Settings.System.getUriFor(key), false, obs, UserHandle.USER_ALL);
        }
    }

    private void registerReceivers() {
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED);
        f.addAction(Intent.ACTION_HEADSET_PLUG);
        f.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        f.addAction(ACTION_SCHEDULE_TICK);
        f.addAction(ACTION_MAINT_REBOOT);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);

        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                String act = intent.getAction();
                if (Intent.ACTION_SCREEN_ON.equals(act)) {
                    mScreenOn = true;
                    updateSensorRegistration();
                } else if (Intent.ACTION_SCREEN_OFF.equals(act)) {
                    mScreenOn = false;
                    updateSensorRegistration();
                } else if (Intent.ACTION_BATTERY_CHANGED.equals(act)) {
                    onBatteryChanged(intent);
                } else if (TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(act)) {
                    onPhoneStateChanged(intent);
                } else if (Intent.ACTION_HEADSET_PLUG.equals(act)) {
                    if (intent.getIntExtra("state", 0) == 1) onAudioAccessoryConnected();
                } else if (BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED.equals(act)) {
                    if (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, 0)
                            == BluetoothProfile.STATE_CONNECTED) {
                        onAudioAccessoryConnected();
                    }
                } else if (ACTION_SCHEDULE_TICK.equals(act)
                        || Intent.ACTION_TIME_CHANGED.equals(act)
                        || Intent.ACTION_TIMEZONE_CHANGED.equals(act)) {
                    evaluateSchedules();
                    scheduleAlarms();
                } else if (ACTION_MAINT_REBOOT.equals(act)) {
                    tryMaintenanceReboot();
                }
            }
        }, f, null, mHandler);
    }

    private void registerNetworkCallback() {
        try {
            ConnectivityManager cm = mContext.getSystemService(ConnectivityManager.class);
            if (cm == null) return;
            cm.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                @Override
                public void onCapabilitiesChanged(Network network, NetworkCapabilities nc) {
                    if (nc == null) return;
                    mHandler.post(() -> applyPerNetworkDns(nc));
                }
            });
        } catch (Throwable t) {
            Slog.w(TAG, "Unable to register default network callback", t);
        }
    }

    private void reloadSettings() {
        ContentResolver cr = mContext.getContentResolver();

        // #5 DNS
        JSONObject dns = parseJson(getStr(cr, Settings.System.ZEROONE_DNS_CONFIG));
        mDnsWifiHost = dns.optString("wifiHost", "").trim();
        mDnsMobileHost = dns.optString("mobileHost", "").trim();
        mDnsAutoBypassCaptive = dns.optBoolean("autoBypassCaptive", true);

        // #6 AOD Schedule
        mAodMode = Settings.System.getIntForUser(
                cr, Settings.System.ZEROONE_AOD_SCHEDULE_MODE, 0, UserHandle.USER_CURRENT);
        mAodWindow = getStr(cr, Settings.System.ZEROONE_AOD_SCHEDULE_WINDOW);
        if (mAodWindow.isEmpty()) mAodWindow = "07:00-23:00";

        // #7 Extra Dim Schedule
        mExtraDimSchedule = getStr(cr, Settings.System.ZEROONE_EXTRA_DIM_SCHEDULE);

        // #13 Call haptics
        JSONObject call = parseJson(getStr(cr, Settings.System.ZEROONE_CALL_VIBRATE_CONFIG));
        mCallVibConnect = call.optBoolean("connect", false);
        mCallVibDisconnect = call.optBoolean("disconnect", false);
        mCallFlipSilence = call.optBoolean("flipSilence", false);

        // #14 Headset auto
        JSONObject hs = parseJson(getStr(cr, Settings.System.ZEROONE_HEADSET_AUTO_CONFIG));
        mHeadsetSafeVolPct = Math.max(0, Math.min(100, hs.optInt("safeVolumePct", 0)));
        mHeadsetLaunchPkg = hs.optString("autoLaunchPkg", "").trim();

        // #16 Back Tap
        JSONObject bt = parseJson(getStr(cr, Settings.System.ZEROONE_BACK_TAP_CONFIG));
        mBackTapEnabled = bt.optBoolean("enabled", false);
        mBackTapDoubleAction = bt.optString("doubleAction", "screenshot");
        mBackTapTripleAction = bt.optString("tripleAction", "torch");
        mBackTapSensitivity = Math.max(1, Math.min(3, bt.optInt("sensitivity", 2)));

        // #17 Motion gestures
        JSONObject mg = parseJson(getStr(cr, Settings.System.ZEROONE_MOTION_GESTURES_CONFIG));
        mFlipDndEnabled = mg.optBoolean("flipDnd", false);
        mChopTorchEnabled = mg.optBoolean("chopTorch", false);

        // #20 Battery alerts
        JSONObject ba = parseJson(getStr(cr, Settings.System.ZEROONE_BATTERY_ALERT_CONFIG));
        mAlertHighPct = Math.max(0, Math.min(100, ba.optInt("highPct", 0)));
        mAlertLowPct = Math.max(0, Math.min(50, ba.optInt("lowPct", 0)));
        mAlertVibrateOnly = ba.optBoolean("vibrateOnly", false);

        // #21 Auto Reboot
        JSONObject ar = parseJson(getStr(cr, Settings.System.ZEROONE_AUTO_REBOOT_CONFIG));
        mAutoRebootEnabled = ar.optBoolean("enabled", false);
        mAutoRebootDay = Math.max(1, Math.min(7, ar.optInt("dayOfWeek", Calendar.SUNDAY)));
        mAutoRebootHour = Math.max(0, Math.min(23, ar.optInt("hour", 3)));
        mAutoRebootMinBattery = Math.max(15, Math.min(80, ar.optInt("minBattery", 30)));
    }

    // ==================== #5 PER-NETWORK PRIVATE DNS ====================

    private void applyPerNetworkDns(NetworkCapabilities nc) {
        if (mDnsWifiHost.isEmpty() && mDnsMobileHost.isEmpty() && !mDnsAutoBypassCaptive) return;
        final long ident = Binder.clearCallingIdentity();
        try {
            ContentResolver cr = mContext.getContentResolver();
            if (mDnsAutoBypassCaptive
                    && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
                Settings.Global.putString(cr, Settings.Global.PRIVATE_DNS_MODE, "off");
                return;
            }
            String desired = null;
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !mDnsWifiHost.isEmpty()) {
                desired = mDnsWifiHost;
            } else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                    && !mDnsMobileHost.isEmpty()) {
                desired = mDnsMobileHost;
            }
            if (desired == null) return;
            if ("off".equalsIgnoreCase(desired)) {
                Settings.Global.putString(cr, Settings.Global.PRIVATE_DNS_MODE, "off");
            } else if ("auto".equalsIgnoreCase(desired)) {
                Settings.Global.putString(cr, Settings.Global.PRIVATE_DNS_MODE, "opportunistic");
            } else {
                Settings.Global.putString(cr, Settings.Global.PRIVATE_DNS_SPECIFIER, desired);
                Settings.Global.putString(cr, Settings.Global.PRIVATE_DNS_MODE, "hostname");
            }
        } catch (Throwable ignored) {
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    // ==================== #6 SMART AOD & #7 EXTRA DIM SCHEDULES ====================

    private void evaluateSchedules() {
        final long ident = Binder.clearCallingIdentity();
        try {
            ContentResolver cr = mContext.getContentResolver();
            boolean sleepActive = Settings.System.getIntForUser(
                    cr, Settings.System.ZEROONE_SLEEP_MODE_ACTIVE, 0, UserHandle.USER_CURRENT) == 1;

            // #6 Smart AOD (yield to Sleep Mode when Sleep Mode is enforcing)
            if (mAodMode != 0 && !sleepActive) {
                boolean wantAod = (mAodMode == 1) ? isInWindow(mAodWindow) : mPlugged;
                int curAod = Settings.Secure.getIntForUser(
                        cr, Settings.Secure.DOZE_ALWAYS_ON, 0, UserHandle.USER_CURRENT);
                int target = wantAod ? 1 : 0;
                if (curAod != target) {
                    Settings.Secure.putIntForUser(
                            cr, Settings.Secure.DOZE_ALWAYS_ON, target, UserHandle.USER_CURRENT);
                }
            }

            // #7 Scheduled Extra Dim
            if (!TextUtils.isEmpty(mExtraDimSchedule) && mExtraDimSchedule.contains("-")) {
                boolean inWin = isInWindow(mExtraDimSchedule);
                if (inWin && !mExtraDimAppliedByUs) {
                    Settings.Secure.putIntForUser(
                            cr, Settings.Secure.REDUCE_BRIGHT_COLORS_ACTIVATED, 1,
                            UserHandle.USER_CURRENT);
                    mExtraDimAppliedByUs = true;
                } else if (!inWin && mExtraDimAppliedByUs) {
                    Settings.Secure.putIntForUser(
                            cr, Settings.Secure.REDUCE_BRIGHT_COLORS_ACTIVATED, 0,
                            UserHandle.USER_CURRENT);
                    mExtraDimAppliedByUs = false;
                }
            } else if (mExtraDimAppliedByUs) {
                Settings.Secure.putIntForUser(
                        cr, Settings.Secure.REDUCE_BRIGHT_COLORS_ACTIVATED, 0,
                        UserHandle.USER_CURRENT);
                mExtraDimAppliedByUs = false;
            }
        } catch (Throwable ignored) {
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    private void scheduleAlarms() {
        AlarmManager am = mContext.getSystemService(AlarmManager.class);
        if (am == null) return;

        // Schedule tick for AOD / Extra Dim
        PendingIntent pi = PendingIntent.getBroadcast(
                mContext, 2001, new Intent(ACTION_SCHEDULE_TICK).setPackage("android"),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        long nextTick = Long.MAX_VALUE;
        if (mAodMode == 1) nextTick = Math.min(nextTick, nextBoundaryForWindow(mAodWindow));
        if (!TextUtils.isEmpty(mExtraDimSchedule)) {
            nextTick = Math.min(nextTick, nextBoundaryForWindow(mExtraDimSchedule));
        }
        if (nextTick < Long.MAX_VALUE) {
            am.setWindow(AlarmManager.RTC_WAKEUP, nextTick, 60_000L, pi);
        }

        // #21 Weekly Auto-Reboot Maintenance
        PendingIntent rebootPi = PendingIntent.getBroadcast(
                mContext, 2002, new Intent(ACTION_MAINT_REBOOT).setPackage("android"),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(rebootPi);
        if (mAutoRebootEnabled) {
            Calendar next = Calendar.getInstance();
            next.set(Calendar.DAY_OF_WEEK, mAutoRebootDay);
            next.set(Calendar.HOUR_OF_DAY, mAutoRebootHour);
            next.set(Calendar.MINUTE, 0);
            next.set(Calendar.SECOND, 0);
            if (next.getTimeInMillis() <= System.currentTimeMillis() + 60_000L) {
                next.add(Calendar.WEEK_OF_YEAR, 1);
            }
            am.setWindow(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), 300_000L, rebootPi);
        }
    }

    // ==================== #13 SMART CALL HAPTICS & FLIP-TO-SILENCE ====================

    private void onPhoneStateChanged(Intent intent) {
        String stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        int state = TelephonyManager.CALL_STATE_IDLE;
        if (TelephonyManager.EXTRA_STATE_RINGING.equals(stateStr)) {
            state = TelephonyManager.CALL_STATE_RINGING;
        } else if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(stateStr)) {
            state = TelephonyManager.CALL_STATE_OFFHOOK;
        }
        if (state == mLastCallState) return;
        int prev = mLastCallState;
        mLastCallState = state;

        if (state == TelephonyManager.CALL_STATE_OFFHOOK && prev != TelephonyManager.CALL_STATE_OFFHOOK) {
            mCallConnectedOnce = true;
            if (mCallVibConnect) vibrateEffect(VibrationEffect.EFFECT_HEAVY_CLICK);
        } else if (state == TelephonyManager.CALL_STATE_IDLE && mCallConnectedOnce) {
            mCallConnectedOnce = false;
            if (mCallVibDisconnect) vibrateEffect(VibrationEffect.EFFECT_DOUBLE_CLICK);
        }
        updateSensorRegistration();
    }

    private void silenceRingingCall() {
        final long ident = Binder.clearCallingIdentity();
        try {
            TelecomManager tm = mContext.getSystemService(TelecomManager.class);
            if (tm != null && tm.isRinging()) {
                tm.silenceRinger();
                vibrateEffect(VibrationEffect.EFFECT_TICK);
            }
        } catch (Throwable ignored) {
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    // ==================== #14 HEADSET / TWS AUTO-ACTION ====================

    private void onAudioAccessoryConnected() {
        final long ident = Binder.clearCallingIdentity();
        try {
            if (mHeadsetSafeVolPct > 0) {
                AudioManager am = mContext.getSystemService(AudioManager.class);
                if (am != null) {
                    int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    int target = Math.max(1, Math.round(max * (mHeadsetSafeVolPct / 100f)));
                    if (am.getStreamVolume(AudioManager.STREAM_MUSIC) > target) {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
                    }
                }
            }
            if (!mHeadsetLaunchPkg.isEmpty() && mScreenOn) {
                Intent launch = mContext.getPackageManager()
                        .getLaunchIntentForPackage(mHeadsetLaunchPkg);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    mContext.startActivityAsUser(launch, UserHandle.CURRENT);
                }
            }
        } catch (Throwable ignored) {
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    // ==================== #16 BACK TAP & #17 FLIP-TO-SHHH / CHOP TORCH ====================

    private void updateSensorRegistration() {
        if (mSensorManager == null) return;
        boolean needSensor = (mBackTapEnabled && mScreenOn)
                || mChopTorchEnabled
                || (mFlipDndEnabled && mScreenOn)
                || (mCallFlipSilence && mLastCallState == TelephonyManager.CALL_STATE_RINGING);
        if (needSensor && !mAccelRegistered) {
            Sensor accel = mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (accel != null) {
                mSensorManager.registerListener(
                        mAccelListener, accel, SensorManager.SENSOR_DELAY_UI, mHandler);
                mAccelRegistered = true;
            }
        } else if (!needSensor && mAccelRegistered) {
            mSensorManager.unregisterListener(mAccelListener);
            mAccelRegistered = false;
            mFaceDownSinceMs = 0L;
        }
    }

    private void dispatchBackTap() {
        int count = mTapCount;
        mTapCount = 0;
        String action = count >= 3 ? mBackTapTripleAction : (count == 2 ? mBackTapDoubleAction : "none");
        if (TextUtils.isEmpty(action) || "none".equals(action)) return;
        vibrateEffect(VibrationEffect.EFFECT_CLICK);
        if ("torch".equals(action)) {
            toggleTorch();
        } else if ("screenshot".equals(action)) {
            mContext.sendBroadcastAsUser(
                    new Intent("org.zeroone.action.TAKE_SCREENSHOT"), UserHandle.CURRENT);
        } else if ("camera".equals(action)) {
            Intent cam = new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            runCatchingStart(cam);
        } else if ("play_pause".equals(action)) {
            AudioManager am = mContext.getSystemService(AudioManager.class);
            if (am != null) {
                long t = SystemClock.uptimeMillis();
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t,
                        android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t,
                        android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
            }
        } else if ("notif".equals(action)) {
            mContext.sendBroadcastAsUser(
                    new Intent("org.zeroone.action.EXPAND_NOTIFICATIONS"), UserHandle.CURRENT);
        }
    }

    private void setFlipDnd(boolean enable) {
        final long ident = Binder.clearCallingIdentity();
        try {
            NotificationManager nm = mContext.getSystemService(NotificationManager.class);
            if (nm == null) return;
            if (enable) {
                if (nm.getCurrentInterruptionFilter() == NotificationManager.INTERRUPTION_FILTER_ALL) {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
                    mFlipDndAppliedByUs = true;
                    vibrateEffect(VibrationEffect.EFFECT_DOUBLE_CLICK);
                }
            } else if (mFlipDndAppliedByUs) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
                mFlipDndAppliedByUs = false;
            }
        } catch (Throwable ignored) {
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    private void toggleTorch() {
        if (mCameraManager == null || TextUtils.isEmpty(mTorchCameraId)) return;
        try {
            mCameraManager.setTorchMode(mTorchCameraId, !mTorchOn);
            vibrateEffect(VibrationEffect.EFFECT_HEAVY_CLICK);
        } catch (Throwable ignored) {
        }
    }

    // ==================== #20 BATTERY TARGET CHIME & #21 AUTO-REBOOT ====================

    private void onBatteryChanged(Intent intent) {
        boolean plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        int raw = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, mBatteryLevel);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int level = scale > 0 ? Math.max(0, Math.min(100, raw * 100 / scale)) : mBatteryLevel;

        boolean plugChanged = plugged != mPlugged;
        mPlugged = plugged;
        mBatteryLevel = level;
        if (plugChanged) {
            if (plugged) {
                mHighAlertFiredThisCharge = false;
            } else {
                mLowAlertFiredThisDischarge = false;
            }
            if (mAodMode == 2) evaluateSchedules();
        }

        if (plugged && mAlertHighPct > 0 && level >= mAlertHighPct && !mHighAlertFiredThisCharge) {
            mHighAlertFiredThisCharge = true;
            fireBatteryChime();
        } else if (!plugged && mAlertLowPct > 0 && level <= mAlertLowPct
                && !mLowAlertFiredThisDischarge) {
            mLowAlertFiredThisDischarge = true;
            fireBatteryChime();
        }
    }

    private void fireBatteryChime() {
        vibrateEffect(VibrationEffect.EFFECT_DOUBLE_CLICK);
        if (mAlertVibrateOnly) return;
        try {
            Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            Ringtone r = RingtoneManager.getRingtone(mContext, uri);
            if (r != null) r.play();
        } catch (Throwable ignored) {
        }
    }

    private void tryMaintenanceReboot() {
        scheduleAlarms(); // Always schedule next week
        if (!mAutoRebootEnabled) return;
        if (mScreenOn || mLastCallState != TelephonyManager.CALL_STATE_IDLE
                || mBatteryLevel < mAutoRebootMinBattery) {
            Slog.i(TAG, "Skipping weekly auto-reboot (screenOn=" + mScreenOn
                    + ", batt=" + mBatteryLevel + "%)");
            return;
        }
        final long ident = Binder.clearCallingIdentity();
        try {
            PowerManager pm = mContext.getSystemService(PowerManager.class);
            if (pm != null) {
                Slog.i(TAG, "Executing ZeroOne weekly maintenance reboot");
                pm.reboot("zeroone_maintenance");
            }
        } catch (Throwable ignored) {
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    // ==================== HELPERS ====================

    private void vibrateEffect(int predefined) {
        if (mVibrator == null || !mVibrator.hasVibrator()) return;
        try {
            mVibrator.vibrate(VibrationEffect.createPredefined(predefined));
        } catch (Throwable ignored) {
        }
    }

    private void runCatchingStart(Intent intent) {
        final long ident = Binder.clearCallingIdentity();
        try {
            mContext.startActivityAsUser(intent, UserHandle.CURRENT);
        } catch (Throwable ignored) {
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    private static String getStr(ContentResolver cr, String key) {
        String s = Settings.System.getStringForUser(cr, key, UserHandle.USER_CURRENT);
        return s != null ? s : "";
    }

    private static JSONObject parseJson(String raw) {
        if (TextUtils.isEmpty(raw)) return new JSONObject();
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static boolean isInWindow(String win) {
        if (TextUtils.isEmpty(win) || !win.contains("-")) return false;
        try {
            String[] p = win.split("-");
            int s = parseHhMm(p[0]);
            int e = parseHhMm(p[1]);
            if (s < 0 || e < 0 || s == e) return false;
            Calendar now = Calendar.getInstance();
            int cur = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
            return s < e ? (cur >= s && cur < e) : (cur >= s || cur < e);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static long nextBoundaryForWindow(String win) {
        if (TextUtils.isEmpty(win) || !win.contains("-")) return Long.MAX_VALUE;
        try {
            String[] p = win.split("-");
            int s = parseHhMm(p[0]);
            int e = parseHhMm(p[1]);
            if (s < 0 || e < 0 || s == e) return Long.MAX_VALUE;
            return Math.min(nextWallForMin(s), nextWallForMin(e));
        } catch (Exception ignored) {
            return Long.MAX_VALUE;
        }
    }

    private static int parseHhMm(String s) {
        String[] hm = s.trim().split(":");
        if (hm.length != 2) return -1;
        int h = Integer.parseInt(hm[0]);
        int m = Integer.parseInt(hm[1]);
        return (h >= 0 && h <= 23 && m >= 0 && m <= 59) ? (h * 60 + m) : -1;
    }

    private static long nextWallForMin(int min) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, min / 60);
        c.set(Calendar.MINUTE, min % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis() + 1000L) {
            c.add(Calendar.DAY_OF_YEAR, 1);
        }
        return c.getTimeInMillis();
    }
}
