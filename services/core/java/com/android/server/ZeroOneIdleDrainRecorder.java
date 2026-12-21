/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.health.HealthInfo;
import android.os.Environment;
import android.os.FileUtils;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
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
import java.util.List;

/**
 * Event-driven screen-off idle drain & deep-sleep recorder driven by {@link BatteryService}
 * callbacks and screen on/off broadcasts. Zero polling timers, zero wake locks.
 *
 * <p>Persists up to 60 unplugged screen-off sessions atomically to
 * {@code /data/system/zeroone_idle_drain.json} (0660 system:system).
 */
final class ZeroOneIdleDrainRecorder {

    private static final String TAG = "ZeroOneIdleDrain";
    private static final String FILE_NAME = "zeroone_idle_drain.json";
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_SESSIONS = 60;
    private static final long MIN_IDLE_DURATION_SEC = 600L; // 10 min minimum
    private static final long MIN_DROP_DURATION_SEC = 300L; // or 5 min if >= 1% dropped

    private final Context mContext;
    private final File mFile;
    private final Object mLock = new Object();

    private final List<IdleSession> mSessions = new ArrayList<>();
    private ActiveIdle mActive;

    private boolean mBootCompleted;
    private boolean mLoaded;
    private boolean mScreenOn = true;
    private boolean mPlugged;
    private int mLastLevel = -1;
    private int mLastChargeCounterUah;
    private float mLastTempC;
    private long mLastWrittenModifiedMs;
    private long mClearedAtMs;

    private final BroadcastReceiver mScreenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            final String action = intent.getAction();
            boolean shouldPersist = false;
            synchronized (mLock) {
                if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    mScreenOn = false;
                    if (!mPlugged && mLastLevel >= 0 && mActive == null) {
                        startIdleLocked();
                    }
                } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    mScreenOn = true;
                    if (mActive != null) {
                        shouldPersist = finishIdleLocked(/* plugInterrupted= */ false);
                    }
                }
            }
            if (shouldPersist && mBootCompleted) {
                schedulePersist();
            }
        }
    };

    ZeroOneIdleDrainRecorder(Context context) {
        mContext = context;
        mFile = new File(Environment.getDataSystemDirectory(), FILE_NAME);
    }

    void onBootCompleted() {
        BackgroundThread.getHandler().post(() -> {
            PowerManager pm = mContext.getSystemService(PowerManager.class);
            boolean interactive = pm == null || pm.isInteractive();
            synchronized (mLock) {
                mBootCompleted = true;
                mScreenOn = interactive;
                loadFromDiskLocked();
                if (!mScreenOn && !mPlugged && mLastLevel >= 0 && mActive == null) {
                    startIdleLocked();
                }
            }
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            mContext.registerReceiver(mScreenReceiver, filter, null, BackgroundThread.getHandler());
        });
    }

    void onBatteryUpdate(HealthInfo info, int plugType) {
        if (info == null) return;
        final boolean plugged = plugType != 0;
        final int level = Math.max(0, Math.min(100, info.batteryLevel));
        final float tempC = (info.batteryTemperatureTenthsCelsius > -200
                && info.batteryTemperatureTenthsCelsius < 1200)
                ? info.batteryTemperatureTenthsCelsius / 10f : 0f;

        boolean shouldPersist = false;
        synchronized (mLock) {
            mPlugged = plugged;
            mLastLevel = level;
            if (info.batteryChargeCounterUah > 0) {
                mLastChargeCounterUah = info.batteryChargeCounterUah;
            }
            if (tempC > 0f) {
                mLastTempC = tempC;
            }

            if (plugged) {
                if (mActive != null) {
                    shouldPersist = finishIdleLocked(/* plugInterrupted= */ true);
                }
            } else {
                if (!mScreenOn && mActive == null) {
                    startIdleLocked();
                } else if (mActive != null) {
                    mActive.endLevel = level;
                    if (info.batteryChargeCounterUah > 0) {
                        mActive.endChargeCounterUah = info.batteryChargeCounterUah;
                    }
                    if (tempC > 0f) {
                        if (tempC > mActive.maxTempC) mActive.maxTempC = tempC;
                        mActive.tempSum += tempC;
                        mActive.tempCount++;
                    }
                }
            }
        }
        if (shouldPersist && mBootCompleted) {
            schedulePersist();
        }
    }

    private void startIdleLocked() {
        ActiveIdle a = new ActiveIdle();
        a.startWallMs = System.currentTimeMillis();
        a.startElapsedMs = SystemClock.elapsedRealtime();
        a.startUptimeMs = SystemClock.uptimeMillis();
        a.startLevel = mLastLevel;
        a.endLevel = mLastLevel;
        a.startChargeCounterUah = mLastChargeCounterUah;
        a.endChargeCounterUah = mLastChargeCounterUah;
        if (mLastTempC > 0f) {
            a.maxTempC = mLastTempC;
            a.tempSum = mLastTempC;
            a.tempCount = 1;
        }
        mActive = a;
    }

    private boolean finishIdleLocked(boolean plugInterrupted) {
        ActiveIdle a = mActive;
        mActive = null;
        if (a == null) return false;

        long nowWall = System.currentTimeMillis();
        long elapsedMs = Math.max(0L, SystemClock.elapsedRealtime() - a.startElapsedMs);
        long uptimeMs = Math.max(0L, SystemClock.uptimeMillis() - a.startUptimeMs);
        long durationSec = elapsedMs / 1000L;
        int endLevel = mLastLevel >= 0 ? mLastLevel : a.endLevel;
        int levelDrop = Math.max(0, a.startLevel - endLevel);

        if (durationSec < MIN_DROP_DURATION_SEC
                || (durationSec < MIN_IDLE_DURATION_SEC && levelDrop < 1)) {
            return false;
        }

        long awakeSec = Math.min(durationSec, uptimeMs / 1000L);
        long deepSleepSec = Math.max(0L, durationSec - awakeSec);
        float deepSleepPct = durationSec > 0 ? round1((deepSleepSec * 100f) / durationSec) : 0f;
        float drainPerHourPct = durationSec > 0
                ? round2((levelDrop * 3600f) / (float) durationSec) : 0f;
        int drainMah = 0;
        if (a.startChargeCounterUah > 0 && a.endChargeCounterUah > 0
                && a.startChargeCounterUah > a.endChargeCounterUah) {
            drainMah = (a.startChargeCounterUah - a.endChargeCounterUah) / 1000;
        }

        IdleSession rec = new IdleSession();
        rec.id = a.startWallMs;
        rec.startTime = a.startWallMs;
        rec.endTime = nowWall;
        rec.durationSec = (int) durationSec;
        rec.awakeSec = (int) awakeSec;
        rec.deepSleepSec = (int) deepSleepSec;
        rec.deepSleepPct = deepSleepPct;
        rec.startLevel = a.startLevel;
        rec.endLevel = endLevel;
        rec.levelDrop = levelDrop;
        rec.drainPerHourPct = drainPerHourPct;
        rec.drainMah = drainMah;
        rec.avgTempC = a.tempCount > 0 ? round1((float) (a.tempSum / a.tempCount)) : 0f;
        rec.maxTempC = round1(a.maxTempC);
        rec.plugInterrupted = plugInterrupted;

        mSessions.add(0, rec);
        while (mSessions.size() > MAX_SESSIONS) {
            mSessions.remove(mSessions.size() - 1);
        }
        return true;
    }

    private void schedulePersist() {
        BackgroundThread.getHandler().post(this::persistToDisk);
    }

    private void persistToDisk() {
        final String payload;
        synchronized (mLock) {
            if (!mLoaded) {
                loadFromDiskLocked();
            } else if (mFile.exists() && mFile.lastModified() > mLastWrittenModifiedMs + 50L) {
                syncExternalClearLocked();
            }
            try {
                JSONObject root = new JSONObject();
                root.put("version", SCHEMA_VERSION);
                if (mClearedAtMs > 0L) root.put("clearedAt", mClearedAtMs);
                JSONArray arr = new JSONArray();
                for (int i = 0; i < mSessions.size() && i < MAX_SESSIONS; i++) {
                    arr.put(mSessions.get(i).toJson());
                }
                root.put("sessions", arr);
                payload = root.toString();
            } catch (JSONException e) {
                Slog.w(TAG, "Failed to serialize idle drain history", e);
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
            Slog.w(TAG, "Failed to write idle drain history", e);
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
            JSONArray arr = root.optJSONArray("sessions");
            mSessions.clear();
            if (arr != null) {
                for (int i = 0; i < arr.length() && mSessions.size() < MAX_SESSIONS; i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    IdleSession s = IdleSession.fromJson(o);
                    if (s != null) mSessions.add(s);
                }
            }
        } catch (Exception e) {
            Slog.w(TAG, "Failed to load idle drain history", e);
        }
    }

    private void syncExternalClearLocked() {
        try {
            byte[] bytes = new AtomicFile(mFile).readFully();
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            long diskCleared = root.optLong("clearedAt", 0L);
            if (diskCleared > mClearedAtMs) {
                mClearedAtMs = diskCleared;
                mSessions.removeIf(s -> s.startTime <= diskCleared);
            }
            mLastWrittenModifiedMs = mFile.lastModified();
        } catch (Exception ignored) {
        }
    }

    private static float round1(float v) {
        return Math.round(v * 10f) / 10f;
    }

    private static float round2(float v) {
        return Math.round(v * 100f) / 100f;
    }

    private static final class ActiveIdle {
        long startWallMs;
        long startElapsedMs;
        long startUptimeMs;
        int startLevel;
        int endLevel;
        int startChargeCounterUah;
        int endChargeCounterUah;
        float maxTempC;
        double tempSum;
        int tempCount;
    }

    private static final class IdleSession {
        long id;
        long startTime;
        long endTime;
        int durationSec;
        int awakeSec;
        int deepSleepSec;
        float deepSleepPct;
        int startLevel;
        int endLevel;
        int levelDrop;
        float drainPerHourPct;
        int drainMah;
        float avgTempC;
        float maxTempC;
        boolean plugInterrupted;

        JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("startTime", startTime);
            o.put("endTime", endTime);
            o.put("durationSec", durationSec);
            o.put("awakeSec", awakeSec);
            o.put("deepSleepSec", deepSleepSec);
            o.put("deepSleepPct", deepSleepPct);
            o.put("startLevel", startLevel);
            o.put("endLevel", endLevel);
            o.put("levelDrop", levelDrop);
            o.put("drainPerHourPct", drainPerHourPct);
            o.put("drainMah", drainMah);
            o.put("avgTempC", avgTempC);
            o.put("maxTempC", maxTempC);
            o.put("plugInterrupted", plugInterrupted);
            return o;
        }

        static IdleSession fromJson(JSONObject o) {
            long start = o.optLong("startTime", 0L);
            if (start <= 0L) return null;
            IdleSession s = new IdleSession();
            s.id = o.optLong("id", start);
            s.startTime = start;
            s.endTime = o.optLong("endTime", start);
            s.durationSec = o.optInt("durationSec", 0);
            s.awakeSec = o.optInt("awakeSec", 0);
            s.deepSleepSec = o.optInt("deepSleepSec", 0);
            s.deepSleepPct = (float) o.optDouble("deepSleepPct", 0.0);
            s.startLevel = o.optInt("startLevel", 0);
            s.endLevel = o.optInt("endLevel", 0);
            s.levelDrop = o.optInt("levelDrop", 0);
            s.drainPerHourPct = (float) o.optDouble("drainPerHourPct", 0.0);
            s.drainMah = o.optInt("drainMah", 0);
            s.avgTempC = (float) o.optDouble("avgTempC", 0.0);
            s.maxTempC = (float) o.optDouble("maxTempC", 0.0);
            s.plugInterrupted = o.optBoolean("plugInterrupted", false);
            return s;
        }
    }
}
