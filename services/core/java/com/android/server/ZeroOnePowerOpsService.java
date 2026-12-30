/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.TaskStackListener;
import android.app.usage.NetworkStats.Bucket;
import android.app.usage.NetworkStatsManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.hardware.power.Mode;
import android.media.AudioManager;
import android.net.NetworkStats;
import android.net.TetheringManager;
import android.net.Uri;
import android.net.wifi.WifiClient;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Binder;
import android.os.Environment;
import android.os.FileUtils;
import android.os.Handler;
import android.os.PowerManager;
import android.os.PowerManagerInternal;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.util.AtomicFile;
import android.util.Slog;

import com.android.internal.os.BackgroundThread;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Unified, conflict-free system service coordinating ZeroOne OS's power, radio, tethering,
 * background-freeze, and non-game performance profile automations:
 *
 * <ul>
 *   <li><b>Sleep Mode:</b> scheduled or manual overnight power saver with screen-off grace period,
 *       active-call guard, and crash/reboot-safe pre-sleep radio snapshot restore.</li>
 *   <li><b>Smart 5G:</b> auto-downshifts to 4G/LTE using {@code ALLOWED_NETWORK_TYPES_REASON_POWER}
 *       (never clobbering user network preference) on screen-off or low battery.</li>
 *   <li><b>Hotspot Guard:</b> monitors active SoftAP client count and tethered mobile data,
 *       enforcing idle auto-off and per-session data limit (zero work while hotspot is off).</li>
 *   <li><b>ZeroFreeze:</b> safely hibernates user-selected apps on screen-off delay or manual
 *       1-tap trigger while strictly protecting foreground/audio/IME/launcher/system processes.</li>
 *   <li><b>Quick Performance Profiles:</b> applies Balanced / Eco / Turbo via official Power HAL
 *       modes with per-app overrides, ZeroEngine game-mode yield, and thermal/battery safety
 *       step-down.</li>
 * </ul>
 */
public final class ZeroOnePowerOpsService extends SystemService {

    private static final String TAG = "ZeroOnePowerOps";
    private static final String ACTION_SLEEP_TICK = "org.zeroone.action.SLEEP_SCHEDULE_TICK";
    private static final String SLEEP_SNAPSHOT_FILE = "zeroone_sleep_snapshot.json";
    private static final String HOTSPOT_STATE_FILE = "zeroone_hotspot_state.json";
    private static final String FREEZE_STATE_FILE = "zeroone_freeze_state.json";

    /** What ZeroOne Hub shows until another delay is chosen; 0 is manual only. */
    private static final int DEFAULT_FREEZE_DELAY_MIN = 5;

    private static final int PERF_BALANCED = 0;
    private static final int PERF_ECO = 1;
    private static final int PERF_TURBO = 2;
    private static final float TURBO_THERMAL_CUTOFF_C = 43.0f;
    private static final int TURBO_BATTERY_CUTOFF_PCT = 15;

    private final Context mContext;
    private Handler mHandler;
    private PowerManagerInternal mPowerManagerInternal;

    // Shared runtime state (guarded by mHandler thread)
    private boolean mScreenOn = true;
    private boolean mPlugged;
    private int mBatteryLevel = 100;
    private float mBatteryTempC = 30f;
    private String mForegroundPkg = "";

    // --- Sleep Mode state ---
    private boolean mSleepEnabled;
    private String mSleepSchedule = "";
    private boolean mSleepWifi = true;
    private boolean mSleepData = true;
    private boolean mSleepBt = true;
    private boolean mSleepAod = true;
    private boolean mSleepSync = true;
    private boolean mSleepSaver = true;
    private boolean mSleepPauseCharging = false;
    private int mSleepDelayMin = 5;
    private boolean mSleepActive;
    private final Runnable mEnterSleepRunnable = this::tryEnterSleepMode;

    // --- Smart 5G state ---
    private boolean mSmart5gEnabled;
    private int mSmart5gScreenOffMin = 2;
    private int mSmart5gLowBatteryPct = 25;
    private boolean mSmart5gKeepOnCharging = true;
    private boolean mSmart5gDownshifted;
    private final Runnable mSmart5gDownshiftRunnable = () -> evaluateSmart5g(/* screenOffElapsed= */ true);

    // --- Hotspot Guard state ---
    private int mHotspotDataLimitMb;
    private int mHotspotIdleOffMin;
    private boolean mHotspotActive;
    private long mHotspotStartWallMs;
    /** The tethered mobile data when it was last read, -1 if it could not be read. */
    private long mHotspotLastBytes = -1L;
    private long mHotspotSessionBytes;
    private long mHotspotZeroClientsSinceMs;
    private int mHotspotClientCount;
    private final Set<String> mHotspotClients = new HashSet<>();
    private final Runnable mHotspotPollRunnable = this::pollHotspotGuard;

    // --- ZeroFreeze state ---
    private final Set<String> mFreezePackages = new HashSet<>();
    private int mFreezeDelayMin;
    private long mLastFreezeTrigger;
    private final Runnable mAutoFreezeRunnable = () -> runZeroFreeze(/* manual= */ false);

    // --- Quick Performance Profile state ---
    private int mGlobalPerfProfile = PERF_BALANCED;
    private final Map<String, Integer> mAppPerfProfiles = new HashMap<>();
    /** ZeroEngine's game list. Games run with their ZeroEngine profile, not with these. */
    private final Set<String> mGamePackages = new HashSet<>();
    private int mAppliedPerfProfile = PERF_BALANCED;
    private boolean mThermalTurboThrottled;

    public ZeroOnePowerOpsService(Context context) {
        super(context);
        mContext = context;
    }

    @Override
    public void onStart() {
        // Lightweight; all receivers/observers activate at PHASE_BOOT_COMPLETED.
    }

    @Override
    public void onBootPhase(int phase) {
        if (phase != PHASE_BOOT_COMPLETED) return;
        mHandler = BackgroundThread.getHandler();
        mPowerManagerInternal = LocalServices.getService(PowerManagerInternal.class);
        mHandler.post(this::initOnBootCompleted);
    }

    private void initOnBootCompleted() {
        try {
            PowerManager pm = mContext.getSystemService(PowerManager.class);
            mScreenOn = pm == null || pm.isInteractive();

            readInitialBatteryState();
            reloadAllSettings();
            registerObservers();
            registerReceivers();
            registerSoftApCallback();
            registerTaskStackListener();

            // Reboot recovery: if a sleep snapshot exists from before reboot, restore radios cleanly
            // unless we are currently inside an active sleep schedule and screen is off.
            if (getSystemFile(SLEEP_SNAPSHOT_FILE).exists()) {
                mSleepActive = true;
                if (!shouldSleepBeAllowedNow() || mScreenOn) {
                    exitSleepMode();
                }
            }

            // Always reset power-reason 5G mask on fresh boot so user is never stuck on 4G.
            applySmart5gMask(false);
            scheduleNextSleepAlarm();
            evaluatePerformanceProfile();
        } catch (Throwable t) {
            Slog.e(TAG, "Failed to initialize ZeroOnePowerOpsService", t);
        }
    }

    private void readInitialBatteryState() {
        Intent batt = mContext.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (batt != null) {
            int plug = batt.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            mPlugged = plug != 0;
            int raw = batt.getIntExtra(BatteryManager.EXTRA_LEVEL, 100);
            int scale = batt.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            mBatteryLevel = scale > 0 ? Math.max(0, Math.min(100, raw * 100 / scale)) : 100;
            int tenths = batt.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300);
            mBatteryTempC = tenths / 10f;
        }
    }

    private void registerObservers() {
        ContentResolver cr = mContext.getContentResolver();
        ContentObserver obs = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                onSettingsChanged(uri);
            }
        };
        String[] keys = new String[] {
                Settings.System.ZEROONE_SLEEP_MODE_ENABLED,
                Settings.System.ZEROONE_SLEEP_MODE_SCHEDULE,
                Settings.System.ZEROONE_SLEEP_MODE_CONFIG,
                Settings.System.ZEROONE_SMART_5G_ENABLED,
                Settings.System.ZEROONE_SMART_5G_CONFIG,
                Settings.System.ZEROONE_HOTSPOT_GUARD_CONFIG,
                Settings.System.ZEROONE_ZEROFREEZE_PACKAGES,
                Settings.System.ZEROONE_ZEROFREEZE_DELAY_MIN,
                Settings.System.ZEROONE_ZEROFREEZE_TRIGGER,
                Settings.System.ZEROONE_PERF_PROFILE,
                Settings.System.ZEROONE_PERF_APP_PROFILES,
                Settings.System.GAMESPACE_GAME_LIST,
        };
        for (String key : keys) {
            cr.registerContentObserver(
                    Settings.System.getUriFor(key), false, obs, UserHandle.USER_ALL);
        }
    }

    private void registerReceivers() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(ACTION_SLEEP_TICK);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                String action = intent.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    onScreenOff();
                } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    onScreenOn();
                } else if (Intent.ACTION_BATTERY_CHANGED.equals(action)) {
                    onBatteryIntent(intent);
                } else if (ACTION_SLEEP_TICK.equals(action)
                        || Intent.ACTION_TIME_CHANGED.equals(action)
                        || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
                    scheduleNextSleepAlarm();
                    evaluateSleepMode();
                }
            }
        }, filter, null, mHandler);
    }

    private void registerSoftApCallback() {
        try {
            WifiManager wm = mContext.getSystemService(WifiManager.class);
            if (wm == null) return;
            wm.registerSoftApCallback(cmd -> mHandler.post(cmd), new WifiManager.SoftApCallback() {
                @Override
                public void onStateChanged(int state, int failureReason) {
                    if (state == WifiManager.WIFI_AP_STATE_ENABLED) {
                        onHotspotStarted();
                    } else if (state == WifiManager.WIFI_AP_STATE_DISABLED
                            || state == WifiManager.WIFI_AP_STATE_FAILED) {
                        onHotspotStopped();
                    }
                }

                @Override
                public void onConnectedClientsChanged(List<WifiClient> clients) {
                    mHotspotClients.clear();
                    if (clients != null) {
                        for (WifiClient c : clients) {
                            if (c != null && c.getMacAddress() != null) {
                                mHotspotClients.add(c.getMacAddress().toString());
                            }
                        }
                    }
                    mHotspotClientCount = mHotspotClients.size();
                    if (mHotspotClientCount > 0) {
                        mHotspotZeroClientsSinceMs = 0L;
                    } else if (mHotspotActive && mHotspotZeroClientsSinceMs == 0L) {
                        mHotspotZeroClientsSinceMs = SystemClock.elapsedRealtime();
                    }
                    persistHotspotState();
                }
            });
        } catch (Throwable t) {
            Slog.w(TAG, "Unable to register SoftApCallback", t);
        }
    }

    private void registerTaskStackListener() {
        try {
            ActivityTaskManager.getService().registerTaskStackListener(new TaskStackListener() {
                @Override
                public void onTaskMovedToFront(ActivityManager.RunningTaskInfo taskInfo) {
                    ComponentName top = taskInfo != null ? taskInfo.topActivity : null;
                    if (top == null) return;
                    final String pkg = top.getPackageName();
                    mHandler.post(() -> {
                        if (!TextUtils.equals(mForegroundPkg, pkg)) {
                            mForegroundPkg = pkg != null ? pkg : "";
                            evaluatePerformanceProfile();
                        }
                    });
                }
            });
        } catch (Throwable t) {
            Slog.w(TAG, "Unable to register TaskStackListener", t);
        }
    }

    private void reloadAllSettings() {
        ContentResolver cr = mContext.getContentResolver();
        mSleepEnabled = Settings.System.getIntForUser(
                cr, Settings.System.ZEROONE_SLEEP_MODE_ENABLED, 0, UserHandle.USER_CURRENT) == 1;
        mSleepSchedule = nonNull(Settings.System.getStringForUser(
                cr, Settings.System.ZEROONE_SLEEP_MODE_SCHEDULE, UserHandle.USER_CURRENT));
        parseSleepConfig(Settings.System.getStringForUser(
                cr, Settings.System.ZEROONE_SLEEP_MODE_CONFIG, UserHandle.USER_CURRENT));

        mSmart5gEnabled = Settings.System.getIntForUser(
                cr, Settings.System.ZEROONE_SMART_5G_ENABLED, 0, UserHandle.USER_CURRENT) == 1;
        parseSmart5gConfig(Settings.System.getStringForUser(
                cr, Settings.System.ZEROONE_SMART_5G_CONFIG, UserHandle.USER_CURRENT));

        parseHotspotConfig(Settings.System.getStringForUser(
                cr, Settings.System.ZEROONE_HOTSPOT_GUARD_CONFIG, UserHandle.USER_CURRENT));

        mFreezePackages.clear();
        String freezeRaw = Settings.System.getStringForUser(
                cr, Settings.System.ZEROONE_ZEROFREEZE_PACKAGES, UserHandle.USER_CURRENT);
        if (!TextUtils.isEmpty(freezeRaw)) {
            for (String p : freezeRaw.split(",")) {
                String trimmed = p.trim();
                if (!trimmed.isEmpty()) mFreezePackages.add(trimmed);
            }
        }
        mFreezeDelayMin = Math.max(0, Math.min(60, Settings.System.getIntForUser(
                cr, Settings.System.ZEROONE_ZEROFREEZE_DELAY_MIN,
                DEFAULT_FREEZE_DELAY_MIN, UserHandle.USER_CURRENT)));
        mLastFreezeTrigger = Settings.System.getLongForUser(
                cr, Settings.System.ZEROONE_ZEROFREEZE_TRIGGER, 0L, UserHandle.USER_CURRENT);

        mGlobalPerfProfile = clampPerf(Settings.System.getIntForUser(
                cr, Settings.System.ZEROONE_PERF_PROFILE, PERF_BALANCED, UserHandle.USER_CURRENT));
        parseAppPerfProfiles(Settings.System.getStringForUser(
                cr, Settings.System.ZEROONE_PERF_APP_PROFILES, UserHandle.USER_CURRENT));
        parseGameList(Settings.System.getStringForUser(
                cr, Settings.System.GAMESPACE_GAME_LIST, UserHandle.USER_CURRENT));
    }

    private void onSettingsChanged(Uri uri) {
        long prevTrigger = mLastFreezeTrigger;
        reloadAllSettings();
        String key = uri != null ? uri.getLastPathSegment() : null;

        if (Settings.System.ZEROONE_ZEROFREEZE_TRIGGER.equals(key)
                && mLastFreezeTrigger != prevTrigger && mLastFreezeTrigger > 0L) {
            runZeroFreeze(/* manual= */ true);
            return;
        }
        if (Settings.System.ZEROONE_SLEEP_MODE_ENABLED.equals(key)
                || Settings.System.ZEROONE_SLEEP_MODE_SCHEDULE.equals(key)
                || Settings.System.ZEROONE_SLEEP_MODE_CONFIG.equals(key)) {
            scheduleNextSleepAlarm();
            evaluateSleepMode();
        }
        if (Settings.System.ZEROONE_SMART_5G_ENABLED.equals(key)
                || Settings.System.ZEROONE_SMART_5G_CONFIG.equals(key)) {
            evaluateSmart5g(/* screenOffElapsed= */ !mScreenOn);
        }
        if (Settings.System.ZEROONE_PERF_PROFILE.equals(key)
                || Settings.System.ZEROONE_PERF_APP_PROFILES.equals(key)
                || Settings.System.GAMESPACE_GAME_LIST.equals(key)) {
            evaluatePerformanceProfile();
        }
    }

    private void onScreenOff() {
        mScreenOn = false;
        // 1. Sleep Mode (after grace period)
        if (shouldSleepBeAllowedNow() && !mSleepActive) {
            mHandler.removeCallbacks(mEnterSleepRunnable);
            mHandler.postDelayed(mEnterSleepRunnable, Math.max(0, mSleepDelayMin) * 60_000L);
        }
        // 2. Smart 5G screen-off downshift
        if (mSmart5gEnabled) {
            mHandler.removeCallbacks(mSmart5gDownshiftRunnable);
            mHandler.postDelayed(
                    mSmart5gDownshiftRunnable, Math.max(0, mSmart5gScreenOffMin) * 60_000L);
        }
        // 3. ZeroFreeze scheduled screen-off sweep
        if (mFreezeDelayMin > 0 && !mFreezePackages.isEmpty()) {
            mHandler.removeCallbacks(mAutoFreezeRunnable);
            mHandler.postDelayed(mAutoFreezeRunnable, mFreezeDelayMin * 60_000L);
        }
    }

    private void onScreenOn() {
        mScreenOn = true;
        mHandler.removeCallbacks(mEnterSleepRunnable);
        mHandler.removeCallbacks(mSmart5gDownshiftRunnable);
        mHandler.removeCallbacks(mAutoFreezeRunnable);

        // If Sleep Mode was active ONLY because of schedule (not manual forced), keep it until
        // schedule ends OR wake? Better UX: if user turns screen on after schedule ended -> exit;
        // if manual Sleep Mode is active, user toggles it off manually or via QS tile.
        if (mSleepActive && !shouldSleepBeAllowedNow()) {
            exitSleepMode();
        }
        // Smart 5G: restore 5G immediately on screen-on (unless low battery still forces 4G)
        evaluateSmart5g(/* screenOffElapsed= */ false);
    }

    private void onBatteryIntent(Intent intent) {
        int plug = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        boolean plugged = plug != 0;
        int raw = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, mBatteryLevel);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int level = scale > 0 ? Math.max(0, Math.min(100, raw * 100 / scale)) : mBatteryLevel;
        float tempC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) / 10f;

        boolean changed = (plugged != mPlugged) || (level != mBatteryLevel)
                || (Math.abs(tempC - mBatteryTempC) >= 0.5f);
        mPlugged = plugged;
        mBatteryLevel = level;
        mBatteryTempC = tempC;
        if (!changed) return;

        if (mSleepActive && mSleepPauseCharging && mPlugged) {
            exitSleepMode();
        }
        evaluateSmart5g(/* screenOffElapsed= */ !mScreenOn);
        evaluatePerformanceProfile();
    }

    // ==================== MODULE A: SLEEP MODE ====================

    private void parseSleepConfig(String raw) {
        mSleepWifi = true;
        mSleepData = true;
        mSleepBt = true;
        mSleepAod = true;
        mSleepSync = true;
        mSleepSaver = true;
        mSleepPauseCharging = false;
        mSleepDelayMin = 5;
        if (TextUtils.isEmpty(raw)) return;
        try {
            JSONObject j = new JSONObject(raw);
            mSleepWifi = j.optBoolean("wifi", true);
            mSleepData = j.optBoolean("data", true);
            mSleepBt = j.optBoolean("bt", true);
            mSleepAod = j.optBoolean("aod", true);
            mSleepSync = j.optBoolean("sync", true);
            mSleepSaver = j.optBoolean("saver", true);
            mSleepPauseCharging = j.optBoolean("pauseCharging", false);
            mSleepDelayMin = Math.max(0, Math.min(30, j.optInt("delayMin", 5)));
        } catch (Exception ignored) {
        }
    }

    private boolean isInSleepScheduleWindow() {
        if (TextUtils.isEmpty(mSleepSchedule) || !mSleepSchedule.contains("-")) return false;
        try {
            String[] parts = mSleepSchedule.split("-");
            int startMin = parseHhMm(parts[0]);
            int endMin = parseHhMm(parts[1]);
            if (startMin < 0 || endMin < 0 || startMin == endMin) return false;
            Calendar now = Calendar.getInstance();
            int curMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
            if (startMin < endMin) {
                return curMin >= startMin && curMin < endMin;
            } else {
                // Overnight wrap (e.g., 23:30 - 06:00)
                return curMin >= startMin || curMin < endMin;
            }
        } catch (Exception e) {
            return false;
        }
    }

    private boolean shouldSleepBeAllowedNow() {
        if (mSleepPauseCharging && mPlugged) return false;
        if (mSleepEnabled) return true;
        return isInSleepScheduleWindow();
    }

    private void evaluateSleepMode() {
        if (shouldSleepBeAllowedNow()) {
            if (!mSleepActive) {
                if (mSleepEnabled && TextUtils.isEmpty(mSleepSchedule)) {
                    // Explicit manual activation (e.g. QS Tile / Hub toggle): apply immediately
                    // unless user is actively in a phone call.
                    tryEnterSleepMode();
                } else if (!mScreenOn) {
                    mHandler.removeCallbacks(mEnterSleepRunnable);
                    mHandler.postDelayed(
                            mEnterSleepRunnable, Math.max(0, mSleepDelayMin) * 60_000L);
                }
            }
        } else {
            mHandler.removeCallbacks(mEnterSleepRunnable);
            if (mSleepActive) {
                exitSleepMode();
            }
        }
    }

    private void tryEnterSleepMode() {
        if (mSleepActive || !shouldSleepBeAllowedNow()) return;
        // Never disrupt an active voice/VoIP call
        if (isCallActive()) {
            mHandler.postDelayed(mEnterSleepRunnable, 120_000L);
            return;
        }
        // Scheduled sleep waits if the user is still actively using the screen
        if (!mSleepEnabled && mScreenOn) return;

        final long ident = Binder.clearCallingIdentity();
        try {
            JSONObject snap = new JSONObject();
            WifiManager wm = mContext.getSystemService(WifiManager.class);
            if (mSleepWifi && wm != null) {
                boolean wasWifi = wm.isWifiEnabled();
                snap.put("wifi", wasWifi);
                if (wasWifi) wm.setWifiEnabled(false);
            }
            TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
            if (mSleepData && tm != null) {
                boolean wasData = tm.isDataEnabled();
                snap.put("data", wasData);
                if (wasData) tm.setDataEnabled(false);
            }
            BluetoothManager bm = mContext.getSystemService(BluetoothManager.class);
            BluetoothAdapter bt = bm != null ? bm.getAdapter() : null;
            if (mSleepBt && bt != null) {
                boolean wasBt = bt.isEnabled();
                snap.put("bt", wasBt);
                if (wasBt) bt.disable();
            }
            ContentResolver cr = mContext.getContentResolver();
            if (mSleepAod) {
                int wasAod = Settings.Secure.getIntForUser(
                        cr, Settings.Secure.DOZE_ALWAYS_ON, 0, UserHandle.USER_CURRENT);
                snap.put("aod", wasAod);
                if (wasAod == 1) {
                    Settings.Secure.putIntForUser(
                            cr, Settings.Secure.DOZE_ALWAYS_ON, 0, UserHandle.USER_CURRENT);
                }
            }
            if (mSleepSync) {
                boolean wasSync = ContentResolver.getMasterSyncAutomatically();
                snap.put("sync", wasSync);
                if (wasSync) ContentResolver.setMasterSyncAutomatically(false);
            }
            PowerManager pm = mContext.getSystemService(PowerManager.class);
            if (mSleepSaver && pm != null) {
                boolean wasSaver = pm.isPowerSaveMode();
                snap.put("saver", wasSaver);
                if (!wasSaver) pm.setPowerSaveModeEnabled(true);
            }

            writeAtomicJson(getSystemFile(SLEEP_SNAPSHOT_FILE), snap);
            mSleepActive = true;
            Settings.System.putIntForUser(
                    cr, Settings.System.ZEROONE_SLEEP_MODE_ACTIVE, 1, UserHandle.USER_CURRENT);
        } catch (Throwable t) {
            Slog.w(TAG, "Failed entering Sleep Mode", t);
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    private void exitSleepMode() {
        final long ident = Binder.clearCallingIdentity();
        try {
            File file = getSystemFile(SLEEP_SNAPSHOT_FILE);
            if (file.exists()) {
                JSONObject snap = readAtomicJson(file);
                if (snap != null) {
                    WifiManager wm = mContext.getSystemService(WifiManager.class);
                    if (snap.has("wifi") && snap.optBoolean("wifi") && wm != null) {
                        wm.setWifiEnabled(true);
                    }
                    TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
                    if (snap.has("data") && snap.optBoolean("data") && tm != null) {
                        tm.setDataEnabled(true);
                    }
                    BluetoothManager bm = mContext.getSystemService(BluetoothManager.class);
                    BluetoothAdapter bt = bm != null ? bm.getAdapter() : null;
                    if (snap.has("bt") && snap.optBoolean("bt") && bt != null) {
                        bt.enable();
                    }
                    ContentResolver cr = mContext.getContentResolver();
                    if (snap.has("aod") && snap.optInt("aod", 0) == 1) {
                        Settings.Secure.putIntForUser(
                                cr, Settings.Secure.DOZE_ALWAYS_ON, 1, UserHandle.USER_CURRENT);
                    }
                    if (snap.has("sync") && snap.optBoolean("sync")) {
                        ContentResolver.setMasterSyncAutomatically(true);
                    }
                    PowerManager pm = mContext.getSystemService(PowerManager.class);
                    if (snap.has("saver") && !snap.optBoolean("saver") && pm != null) {
                        pm.setPowerSaveModeEnabled(false);
                    }
                }
                file.delete();
            }
            mSleepActive = false;
            Settings.System.putIntForUser(
                    mContext.getContentResolver(),
                    Settings.System.ZEROONE_SLEEP_MODE_ACTIVE, 0, UserHandle.USER_CURRENT);
        } catch (Throwable t) {
            Slog.w(TAG, "Failed exiting Sleep Mode", t);
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    private void scheduleNextSleepAlarm() {
        AlarmManager am = mContext.getSystemService(AlarmManager.class);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(
                mContext, 1001, new Intent(ACTION_SLEEP_TICK).setPackage("android"),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        if (TextUtils.isEmpty(mSleepSchedule) || !mSleepSchedule.contains("-")) return;
        try {
            String[] parts = mSleepSchedule.split("-");
            int startMin = parseHhMm(parts[0]);
            int endMin = parseHhMm(parts[1]);
            if (startMin < 0 || endMin < 0 || startMin == endMin) return;
            long nextStart = nextWallMillisForMinuteOfDay(startMin);
            long nextEnd = nextWallMillisForMinuteOfDay(endMin);
            long nextTrigger = Math.min(nextStart, nextEnd);
            am.setWindow(AlarmManager.RTC_WAKEUP, nextTrigger, 60_000L, pi);
        } catch (Exception ignored) {
        }
    }

    // ==================== MODULE B: SMART 5G ====================

    private void parseSmart5gConfig(String raw) {
        mSmart5gScreenOffMin = 2;
        mSmart5gLowBatteryPct = 25;
        mSmart5gKeepOnCharging = true;
        if (TextUtils.isEmpty(raw)) return;
        try {
            JSONObject j = new JSONObject(raw);
            mSmart5gScreenOffMin = Math.max(0, Math.min(30, j.optInt("screenOffMin", 2)));
            mSmart5gLowBatteryPct = Math.max(0, Math.min(50, j.optInt("lowBatteryPct", 25)));
            mSmart5gKeepOnCharging = j.optBoolean("keepOnCharging", true);
        } catch (Exception ignored) {
        }
    }

    private void evaluateSmart5g(boolean screenOffElapsed) {
        if (!mSmart5gEnabled) {
            applySmart5gMask(false);
            return;
        }
        // Don't fight Sleep Mode or active calls or charging when keepOnCharging is on
        if (mSleepActive || isCallActive() || (mSmart5gKeepOnCharging && mPlugged)) {
            applySmart5gMask(false);
            return;
        }
        boolean lowBattTrigger = mSmart5gLowBatteryPct > 0 && mBatteryLevel <= mSmart5gLowBatteryPct;
        boolean screenOffTrigger = !mScreenOn && screenOffElapsed;
        applySmart5gMask(lowBattTrigger || screenOffTrigger);
    }

    private void applySmart5gMask(boolean downshiftTo4g) {
        if (downshiftTo4g == mSmart5gDownshifted) return;
        final long ident = Binder.clearCallingIdentity();
        try {
            TelephonyManager tm = mContext.getSystemService(TelephonyManager.class);
            if (tm == null) return;
            int subId = SubscriptionManager.getDefaultDataSubscriptionId();
            TelephonyManager dataTm = SubscriptionManager.isValidSubscriptionId(subId)
                    ? tm.createForSubscriptionId(subId) : tm;
            // Official power-reason bitmask: never touches ALLOWED_NETWORK_TYPES_REASON_USER!
            long mask = downshiftTo4g ? (~TelephonyManager.NETWORK_TYPE_BITMASK_NR) : (~0L);
            dataTm.setAllowedNetworkTypesForReason(
                    TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_POWER, mask);
            mSmart5gDownshifted = downshiftTo4g;
            Settings.System.putIntForUser(
                    mContext.getContentResolver(),
                    Settings.System.ZEROONE_SMART_5G_DOWNSHIFTED,
                    downshiftTo4g ? 1 : 0,
                    UserHandle.USER_CURRENT);
        } catch (Throwable t) {
            Slog.w(TAG, "Smart 5G mask update skipped", t);
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    // ==================== MODULE C: HOTSPOT GUARD ====================

    private void parseHotspotConfig(String raw) {
        mHotspotDataLimitMb = 0;
        mHotspotIdleOffMin = 0;
        if (TextUtils.isEmpty(raw)) return;
        try {
            JSONObject j = new JSONObject(raw);
            mHotspotDataLimitMb = Math.max(0, Math.min(1024 * 1024, j.optInt("dataLimitMb", 0)));
            mHotspotIdleOffMin = Math.max(0, Math.min(24 * 60, j.optInt("idleOffMin", 0)));
        } catch (Exception ignored) {
        }
    }

    private void onHotspotStarted() {
        mHotspotActive = true;
        mHotspotStartWallMs = System.currentTimeMillis();
        mHotspotLastBytes = readTetheredMobileBytes();
        mHotspotSessionBytes = 0L;
        mHotspotZeroClientsSinceMs = mHotspotClientCount == 0 ? SystemClock.elapsedRealtime() : 0L;
        persistHotspotState();
        mHandler.removeCallbacks(mHotspotPollRunnable);
        mHandler.postDelayed(mHotspotPollRunnable, 10_000L);
    }

    private void onHotspotStopped() {
        if (mHotspotActive) updateHotspotSessionBytes();
        mHotspotActive = false;
        mHotspotClientCount = 0;
        mHotspotClients.clear();
        mHotspotZeroClientsSinceMs = 0L;
        mHandler.removeCallbacks(mHotspotPollRunnable);
        persistHotspotState();
    }

    private void pollHotspotGuard() {
        if (!mHotspotActive) return;
        updateHotspotSessionBytes();
        persistHotspotState();

        // 1. Session data limit guard
        if (mHotspotDataLimitMb > 0) {
            long limitBytes = mHotspotDataLimitMb * 1024L * 1024L;
            if (mHotspotSessionBytes >= limitBytes) {
                Slog.i(TAG, "Hotspot Guard: data limit " + mHotspotDataLimitMb + " MB reached");
                stopHotspotSafely();
                return;
            }
        }
        // 2. Idle auto-off guard
        if (mHotspotIdleOffMin > 0 && mHotspotClientCount == 0) {
            long now = SystemClock.elapsedRealtime();
            if (mHotspotZeroClientsSinceMs == 0L) {
                mHotspotZeroClientsSinceMs = now;
            } else if (now - mHotspotZeroClientsSinceMs >= mHotspotIdleOffMin * 60_000L) {
                Slog.i(TAG, "Hotspot Guard: 0 clients for " + mHotspotIdleOffMin + " min, stopping");
                stopHotspotSafely();
                return;
            }
        }
        mHandler.postDelayed(mHotspotPollRunnable, 10_000L);
    }

    private void stopHotspotSafely() {
        final long ident = Binder.clearCallingIdentity();
        try {
            TetheringManager tm = mContext.getSystemService(TetheringManager.class);
            if (tm != null) {
                tm.stopTethering(TetheringManager.TETHERING_WIFI);
            }
        } catch (Throwable t) {
            Slog.w(TAG, "Failed to stop hotspot", t);
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    private void persistHotspotState() {
        try {
            JSONObject j = new JSONObject();
            j.put("active", mHotspotActive);
            j.put("startedAt", mHotspotStartWallMs);
            j.put("sessionBytes", mHotspotSessionBytes);
            j.put("clientCount", mHotspotClientCount);
            JSONArray arr = new JSONArray();
            for (String mac : mHotspotClients) arr.put(mac);
            j.put("clients", arr);
            writeAtomicJson(getSystemFile(HOTSPOT_STATE_FILE), j);
        } catch (Exception ignored) {
        }
    }

    private void updateHotspotSessionBytes() {
        long bytes = readTetheredMobileBytes();
        if (bytes < 0) return;
        // The counters can start again, for example when the phone changes to another network
        if (mHotspotLastBytes >= 0 && bytes > mHotspotLastBytes) {
            mHotspotSessionBytes += bytes - mHotspotLastBytes;
        }
        mHotspotLastBytes = bytes;
    }

    /**
     * Mobile data that went to tethered devices since the phone started, without that of the phone
     * itself. Data that the Wi-Fi chip forwards on its own is included. Returns -1 on failure.
     */
    private long readTetheredMobileBytes() {
        final long ident = Binder.clearCallingIdentity();
        try {
            NetworkStatsManager nsm = mContext.getSystemService(NetworkStatsManager.class);
            if (nsm == null) return -1L;
            // Offloaded data is only added to the counters on an update
            nsm.forceUpdate();
            long bytes = 0L;
            for (NetworkStats.Entry entry : nsm.getMobileUidStats()) {
                if (entry.getUid() == Bucket.UID_TETHERING) {
                    bytes += entry.getRxBytes() + entry.getTxBytes();
                }
            }
            return bytes;
        } catch (RuntimeException e) {
            Slog.w(TAG, "Unable to read the tethered data", e);
            return -1L;
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    // ==================== MODULE D: ZEROFREEZE ====================

    private void runZeroFreeze(boolean manual) {
        if (mFreezePackages.isEmpty()) return;
        if (!manual && mScreenOn) return;

        final long ident = Binder.clearCallingIdentity();
        try {
            ActivityManager am = mContext.getSystemService(ActivityManager.class);
            PackageManager pm = mContext.getPackageManager();
            if (am == null || pm == null) return;

            String currentIme = readActiveImePackage();
            Set<String> protectedPkgs = new HashSet<>();
            protectedPkgs.add("android");
            protectedPkgs.add("com.android.systemui");
            protectedPkgs.add("com.android.settings");
            protectedPkgs.add("com.android.launcher3");
            if (!TextUtils.isEmpty(currentIme)) protectedPkgs.add(currentIme);
            if (!TextUtils.isEmpty(mForegroundPkg)) protectedPkgs.add(mForegroundPkg);

            // Protect any app running an active foreground process/service (music, maps, download)
            // during automatic sweeps so we never interrupt active user tasks.
            List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
            if (procs != null && !manual) {
                for (ActivityManager.RunningAppProcessInfo p : procs) {
                    if (p.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
                            && p.pkgList != null) {
                        for (String pkg : p.pkgList) protectedPkgs.add(pkg);
                    }
                }
            }

            int frozen = 0;
            for (String pkg : mFreezePackages) {
                if (protectedPkgs.contains(pkg)) continue;
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                            && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) {
                        continue;
                    }
                    am.forceStopPackage(pkg);
                    frozen++;
                } catch (Throwable ignored) {
                }
            }

            JSONObject state = new JSONObject();
            state.put("lastFreezeAt", System.currentTimeMillis());
            state.put("lastFrozenCount", frozen);
            state.put("manual", manual);
            writeAtomicJson(getSystemFile(FREEZE_STATE_FILE), state);
        } catch (Throwable t) {
            Slog.w(TAG, "ZeroFreeze sweep failed", t);
        } finally {
            Binder.restoreCallingIdentity(ident);
        }
    }

    private String readActiveImePackage() {
        String ime = Settings.Secure.getStringForUser(
                mContext.getContentResolver(),
                Settings.Secure.DEFAULT_INPUT_METHOD,
                UserHandle.USER_CURRENT);
        if (TextUtils.isEmpty(ime)) return "";
        int slash = ime.indexOf('/');
        return slash > 0 ? ime.substring(0, slash) : ime;
    }

    // ==================== MODULE E: QUICK PERFORMANCE PROFILES ====================

    private void parseAppPerfProfiles(String raw) {
        mAppPerfProfiles.clear();
        if (TextUtils.isEmpty(raw)) return;
        for (String token : raw.split(",")) {
            String[] kv = token.trim().split(":");
            if (kv.length == 2 && !kv[0].isEmpty()) {
                try {
                    mAppPerfProfiles.put(kv[0], clampPerf(Integer.parseInt(kv[1])));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    /** "pkg=profile;pkg=profile", as ZeroEngine writes it. */
    private void parseGameList(String raw) {
        mGamePackages.clear();
        if (TextUtils.isEmpty(raw)) return;
        for (String token : raw.split(";")) {
            int eq = token.indexOf('=');
            String pkg = (eq >= 0 ? token.substring(0, eq) : token).trim();
            if (!pkg.isEmpty()) mGamePackages.add(pkg);
        }
    }

    private void evaluatePerformanceProfile() {
        if (mPowerManagerInternal == null) return;
        // Yield cleanly while Sleep Mode is enforcing Battery Saver
        if (mSleepActive) return;

        int target = mGlobalPerfProfile;
        if (mGamePackages.contains(mForegroundPkg)) {
            // ZeroEngine sets the speed of games: hold neither Eco nor Turbo over it
            target = PERF_BALANCED;
        } else if (!TextUtils.isEmpty(mForegroundPkg)
                && mAppPerfProfiles.containsKey(mForegroundPkg)) {
            target = mAppPerfProfiles.get(mForegroundPkg);
        }

        // Thermal & low-battery safety step-down for Turbo
        if (target == PERF_TURBO
                && (mBatteryTempC >= TURBO_THERMAL_CUTOFF_C
                    || (!mPlugged && mBatteryLevel <= TURBO_BATTERY_CUTOFF_PCT))) {
            target = PERF_BALANCED;
            mThermalTurboThrottled = true;
        } else if (mThermalTurboThrottled && mBatteryTempC < 40.5f && mBatteryLevel > 20) {
            mThermalTurboThrottled = false;
        }

        if (target == mAppliedPerfProfile) return;
        try {
            // Clear previous mode cleanly before applying the next
            if (mAppliedPerfProfile == PERF_ECO) {
                // Battery Saver holds the same mode: it stays while the user has that on
                PowerManager pm = mContext.getSystemService(PowerManager.class);
                if (pm == null || !pm.isPowerSaveMode()) {
                    mPowerManagerInternal.setPowerMode(Mode.LOW_POWER, false);
                }
            } else if (mAppliedPerfProfile == PERF_TURBO) {
                mPowerManagerInternal.setPowerMode(Mode.FIXED_PERFORMANCE, false);
            }

            if (target == PERF_ECO) {
                mPowerManagerInternal.setPowerMode(Mode.LOW_POWER, true);
            } else if (target == PERF_TURBO) {
                mPowerManagerInternal.setPowerMode(Mode.FIXED_PERFORMANCE, true);
            }
            mAppliedPerfProfile = target;
        } catch (Throwable t) {
            Slog.w(TAG, "Failed switching performance profile to " + target, t);
        }
    }

    // ==================== HELPERS ====================

    private boolean isCallActive() {
        try {
            AudioManager am = mContext.getSystemService(AudioManager.class);
            if (am == null) return false;
            int mode = am.getMode();
            return mode == AudioManager.MODE_IN_CALL
                    || mode == AudioManager.MODE_IN_COMMUNICATION
                    || mode == AudioManager.MODE_RINGTONE;
        } catch (Throwable t) {
            return false;
        }
    }

    private static int parseHhMm(String s) {
        String[] hm = s.trim().split(":");
        if (hm.length != 2) return -1;
        int h = Integer.parseInt(hm[0]);
        int m = Integer.parseInt(hm[1]);
        if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
        return h * 60 + m;
    }

    private static long nextWallMillisForMinuteOfDay(int minuteOfDay) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60);
        c.set(Calendar.MINUTE, minuteOfDay % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis() + 1000L) {
            c.add(Calendar.DAY_OF_YEAR, 1);
        }
        return c.getTimeInMillis();
    }

    private static int clampPerf(int v) {
        return (v == PERF_ECO || v == PERF_TURBO) ? v : PERF_BALANCED;
    }

    private static String nonNull(String s) {
        return s != null ? s : "";
    }

    private static File getSystemFile(String name) {
        return new File(Environment.getDataSystemDirectory(), name);
    }

    private static void writeAtomicJson(File file, JSONObject obj) {
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream fos = null;
        try {
            fos = atomic.startWrite();
            fos.write(obj.toString().getBytes(StandardCharsets.UTF_8));
            fos.flush();
            atomic.finishWrite(fos);
            FileUtils.setPermissions(file, 0660, Process.SYSTEM_UID, Process.SYSTEM_UID);
        } catch (Throwable t) {
            if (fos != null) atomic.failWrite(fos);
        }
    }

    private static JSONObject readAtomicJson(File file) {
        try {
            byte[] bytes = new AtomicFile(file).readFully();
            return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        } catch (Throwable t) {
            return null;
        }
    }
}
