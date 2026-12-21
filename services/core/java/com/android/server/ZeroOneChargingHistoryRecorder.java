/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server;

import android.content.Context;
import android.hardware.health.HealthInfo;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.FileUtils;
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
 * Event-driven charging telemetry recorder driven directly by {@link BatteryService} updates.
 *
 * <p>Uses zero polling timers and zero wake locks: every sample comes from kernel health
 * callbacks already processed by {@link BatteryService#processValuesLocked}. Sessions are
 * persisted atomically to {@code /data/system/zeroone_charging_history.json} (uid/gid system,
 * mode 0660) so ZeroOne Hub (running inside {@code com.android.settings}) can display live and
 * historical power, temperature, and thermal-cap analytics across all devices.
 */
final class ZeroOneChargingHistoryRecorder {

    private static final String TAG = "ZeroOneChargingHistory";
    private static final String FILE_NAME = "zeroone_charging_history.json";
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_SESSIONS = 60;
    private static final int MAX_SAMPLES_PER_SESSION = 36;
    private static final int MIN_SESSION_DURATION_SEC = 60;
    private static final long MIN_SAMPLE_INTERVAL_MS = 20_000L;
    private static final long LIVE_PERSIST_INTERVAL_MS = 20_000L;
    private static final long THERMAL_POLL_INTERVAL_MS = 15_000L;
    private static final float DEFAULT_THERMAL_CAP_C = 42.0f;

    private static final Uri BYPASS_PROVIDER_URI =
            Uri.parse("content://dev.fakhrads.bypasscharging.control");
    private static final int BYPASS_FAST_MODE_ADAPTIVE = 1;

    private final Context mContext;
    private final File mHistoryFile;
    private final Object mLock = new Object();

    private final List<SessionRecord> mSessions = new ArrayList<>();
    private ActiveSession mActive;

    private boolean mBootCompleted;
    private boolean mLoaded;
    private long mLastWrittenModifiedMs;
    private long mClearedAtMs;
    private long mLastLivePersistElapsedMs;
    private long mLastThermalQueryElapsedMs;
    private Boolean mBypassProviderAvailable;

    // Cached thermal state from BypassCharging (when present on device)
    private float mThermalCapC = DEFAULT_THERMAL_CAP_C;
    private boolean mThermalCapEnabled;
    private boolean mThermalPausedNow;

    ZeroOneChargingHistoryRecorder(Context context) {
        mContext = context;
        mHistoryFile = new File(Environment.getDataSystemDirectory(), FILE_NAME);
    }

    void onBootCompleted() {
        BackgroundThread.getHandler().post(() -> {
            synchronized (mLock) {
                mBootCompleted = true;
                loadFromDiskLocked(/* promoteStaleActive= */ true);
            }
            queryThermalCapAsync(/* force= */ true);
        });
    }

    /**
     * Called from {@link BatteryService#processValuesLocked} on every health update.
     * Performs only fast in-memory accounting; all disk I/O and IPC happen asynchronously
     * on {@link BackgroundThread}.
     */
    void onBatteryUpdate(HealthInfo info, int plugType) {
        if (info == null) return;
        final long nowWall = System.currentTimeMillis();
        final long nowElapsed = SystemClock.elapsedRealtime();
        final boolean plugged = plugType != 0;

        boolean shouldPersistNow = false;
        boolean shouldQueryThermal = false;

        synchronized (mLock) {
            if (plugged) {
                if (mActive == null) {
                    mActive = startSessionLocked(info, plugType, nowWall, nowElapsed);
                    shouldQueryThermal = true;
                    shouldPersistNow = true;
                } else {
                    if (plugType != mActive.plugType) {
                        mActive.plugType = plugType;
                    }
                    boolean significant = updateActiveSessionLocked(
                            mActive, info, nowWall, nowElapsed);
                    if (info.batteryTemperatureTenthsCelsius >= 410
                            && (nowElapsed - mLastThermalQueryElapsedMs >= THERMAL_POLL_INTERVAL_MS)) {
                        shouldQueryThermal = true;
                    }
                    if (significant
                            || (nowElapsed - mLastLivePersistElapsedMs >= LIVE_PERSIST_INTERVAL_MS)) {
                        shouldPersistNow = true;
                    }
                }
            } else if (mActive != null) {
                finishActiveSessionLocked(nowWall, nowElapsed);
                shouldPersistNow = true;
            }
        }

        if (shouldQueryThermal && mBootCompleted) {
            queryThermalCapAsync(/* force= */ false);
        }
        if (shouldPersistNow && mBootCompleted) {
            mLastLivePersistElapsedMs = nowElapsed;
            schedulePersist();
        }
    }

    private ActiveSession startSessionLocked(
            HealthInfo info, int plugType, long nowWall, long nowElapsed) {
        ActiveSession s = new ActiveSession();
        s.id = nowWall;
        s.startTimeWall = nowWall;
        s.lastUpdateWall = nowWall;
        s.startElapsedMs = nowElapsed;
        s.lastSampleElapsedMs = nowElapsed;
        s.lastActiveChargeWall = nowWall;
        s.lastActiveChargeElapsedMs = nowElapsed;
        s.startLevel = clampLevel(info.batteryLevel);
        s.endLevel = s.startLevel;
        s.plugType = plugType;
        s.startChargeCounterUah = info.batteryChargeCounterUah;
        s.lastChargeCounterUah = info.batteryChargeCounterUah;
        s.fullChargeUah = info.batteryFullChargeUah > 0
                ? info.batteryFullChargeUah : info.batteryFullChargeDesignCapacityUah;
        s.thermalCapC = mThermalCapC;
        s.thermalCapActive = mThermalCapEnabled;

        float tempC = readTempC(info);
        float watts = readChargingWatts(info);
        int currentMa = readChargingCurrentMa(info);
        int voltageMv = info.batteryVoltageMillivolts;

        if (tempC > 0f) {
            s.minTempC = tempC;
            s.maxTempC = tempC;
            s.tempWeightedSum = tempC;
            s.tempWeightTotal = 1.0;
        }
        if (voltageMv > s.maxVoltageMv) {
            s.maxVoltageMv = voltageMv;
        }
        if (currentMa > s.peakCurrentMa) {
            s.peakCurrentMa = currentMa;
        }
        if (watts >= 0.5f) {
            s.maxWatts = watts;
            s.powerWeightedSum = watts;
            s.powerWeightTotal = 1.0;
            s.lastWatts = watts;
        }
        s.samples.add(new SamplePoint(0, round1(watts), round1(tempC), s.startLevel));
        return s;
    }

    private boolean updateActiveSessionLocked(
            ActiveSession s, HealthInfo info, long nowWall, long nowElapsed) {
        final long dtMs = Math.max(0L, nowElapsed - s.lastSampleElapsedMs);
        final double dtSec = dtMs / 1000.0;
        final int level = clampLevel(info.batteryLevel);
        final float tempC = readTempC(info);
        final float watts = readChargingWatts(info);
        final int currentMa = readChargingCurrentMa(info);
        final int voltageMv = info.batteryVoltageMillivolts;
        final boolean activelyCharging =
                info.batteryStatus == BatteryManager.BATTERY_STATUS_CHARGING && watts >= 0.5f;

        boolean levelChanged = level != s.endLevel;
        s.endLevel = level;
        s.lastUpdateWall = nowWall;
        if (info.batteryChargeCounterUah > 0) {
            s.lastChargeCounterUah = info.batteryChargeCounterUah;
        }
        if (info.batteryFullChargeUah > 0) {
            s.fullChargeUah = info.batteryFullChargeUah;
        }
        if (voltageMv > s.maxVoltageMv) {
            s.maxVoltageMv = voltageMv;
        }
        if (currentMa > s.peakCurrentMa) {
            s.peakCurrentMa = currentMa;
        }

        // Track active charging end time so overnight trickle at 100% doesn't distort duration.
        if (activelyCharging || (levelChanged && level > s.startLevel)) {
            s.lastActiveChargeWall = nowWall;
            s.lastActiveChargeElapsedMs = nowElapsed;
        }

        double weight = dtSec >= 1.0 ? Math.min(dtSec, 120.0) : 1.0;
        if (tempC > 0f) {
            if (s.minTempC <= 0f || tempC < s.minTempC) s.minTempC = tempC;
            if (tempC > s.maxTempC) s.maxTempC = tempC;
            s.tempWeightedSum += tempC * weight;
            s.tempWeightTotal += weight;
        }

        if (activelyCharging) {
            if (watts > s.maxWatts) s.maxWatts = watts;
            s.powerWeightedSum += watts * weight;
            s.powerWeightTotal += weight;
            if (dtSec > 0.0 && dtSec <= 300.0) {
                s.addedWh += (watts * dtSec) / 3600.0;
            }
            // Detect generic thermal throttling on devices without BypassCharging too:
            // sudden >= 35% drop from peak power at >= 41.0 C while still below 80% SoC.
            if (!mThermalCapEnabled && s.maxWatts >= 18f && tempC >= 41.0f && level < 80
                    && watts <= s.maxWatts * 0.65f) {
                if (!s.inGenericThrottle) {
                    s.inGenericThrottle = true;
                    s.thermalThrottleEvents++;
                    s.thermalCapActive = true;
                }
            } else if (tempC < 39.5f) {
                s.inGenericThrottle = false;
            }
        }

        s.thermalCapC = mThermalCapC;
        if (mThermalCapEnabled || mThermalPausedNow) {
            s.thermalCapActive = true;
        }
        if (mThermalPausedNow && !s.wasThermalPaused) {
            s.thermalThrottleEvents++;
        }
        s.wasThermalPaused = mThermalPausedNow;

        boolean significantPowerJump = Math.abs(watts - s.lastWatts) >= 4.0f;
        boolean significantTempJump = Math.abs(tempC - s.lastSampledTempC) >= 0.6f;
        if (levelChanged
                || significantPowerJump
                || significantTempJump
                || (nowElapsed - s.lastSampleRecordedElapsedMs >= MIN_SAMPLE_INTERVAL_MS)) {
            int offsetSec = (int) Math.max(0L, (nowElapsed - s.startElapsedMs) / 1000L);
            appendSampleLocked(s, new SamplePoint(offsetSec, round1(watts), round1(tempC), level));
            s.lastSampleRecordedElapsedMs = nowElapsed;
            s.lastSampledTempC = tempC;
        }

        s.lastWatts = watts;
        s.lastSampleElapsedMs = nowElapsed;
        return levelChanged || significantPowerJump;
    }

    private void appendSampleLocked(ActiveSession s, SamplePoint point) {
        if (!s.samples.isEmpty()) {
            SamplePoint last = s.samples.get(s.samples.size() - 1);
            if (point.offsetSec - last.offsetSec < 5
                    && Math.abs(point.watts - last.watts) < 2.0f
                    && Math.abs(point.tempC - last.tempC) < 0.3f) {
                s.samples.set(s.samples.size() - 1, point);
                return;
            }
        }
        s.samples.add(point);
        if (s.samples.size() > MAX_SAMPLES_PER_SESSION * 2) {
            compactSamples(s.samples, MAX_SAMPLES_PER_SESSION);
        }
    }

    private void finishActiveSessionLocked(long nowWall, long nowElapsed) {
        ActiveSession s = mActive;
        mActive = null;
        if (s == null) return;

        long totalDurationSec = Math.max(0L, (nowElapsed - s.startElapsedMs) / 1000L);
        long activeDurationSec = Math.max(0L, (s.lastActiveChargeElapsedMs - s.startElapsedMs) / 1000L);
        // Use active duration if battery hit full and sat idle > 10 minutes after finishing.
        long effectiveDurationSec = (s.endLevel >= 99 && totalDurationSec - activeDurationSec > 600L
                && activeDurationSec >= MIN_SESSION_DURATION_SEC)
                ? activeDurationSec
                : totalDurationSec;
        long effectiveEndWall = (effectiveDurationSec == activeDurationSec)
                ? s.lastActiveChargeWall
                : nowWall;

        int levelGain = s.endLevel - s.startLevel;
        if (effectiveDurationSec < MIN_SESSION_DURATION_SEC && levelGain < 2) {
            // Ignore accidental cable bump / sub-minute transient plug-ins.
            return;
        }

        SessionRecord record = s.toRecord(effectiveEndWall, (int) effectiveDurationSec);
        compactSamples(record.samples, MAX_SAMPLES_PER_SESSION);
        mSessions.add(0, record);
        while (mSessions.size() > MAX_SESSIONS) {
            mSessions.remove(mSessions.size() - 1);
        }
    }

    private void queryThermalCapAsync(boolean force) {
        final long nowElapsed = SystemClock.elapsedRealtime();
        if (!force && nowElapsed - mLastThermalQueryElapsedMs < THERMAL_POLL_INTERVAL_MS) {
            return;
        }
        mLastThermalQueryElapsedMs = nowElapsed;

        BackgroundThread.getHandler().post(() -> {
            if (Boolean.FALSE.equals(mBypassProviderAvailable)) {
                return;
            }
            try {
                if (mBypassProviderAvailable == null) {
                    boolean exists = mContext.getPackageManager().resolveContentProvider(
                            BYPASS_PROVIDER_URI.getAuthority(), 0) != null;
                    mBypassProviderAvailable = exists;
                    if (!exists) return;
                }
                Bundle res = mContext.getContentResolver().call(
                        BYPASS_PROVIDER_URI, "state", null, null);
                if (res == null) return;

                int fastMode = res.getInt("fast_mode", 0);
                boolean adaptiveOn = fastMode == BYPASS_FAST_MODE_ADAPTIVE;
                boolean tempPauseEnabled = res.getBoolean("temp_pause_enabled", false);
                boolean adaptivePaused = res.getBoolean("adaptive_paused", false);
                boolean tempPaused = res.getBoolean("temp_paused", false);

                synchronized (mLock) {
                    if (adaptiveOn) {
                        mThermalCapC = 42.0f;
                        mThermalCapEnabled = true;
                    } else if (tempPauseEnabled) {
                        mThermalCapC = 43.0f;
                        mThermalCapEnabled = true;
                    } else {
                        mThermalCapC = DEFAULT_THERMAL_CAP_C;
                        mThermalCapEnabled = false;
                    }
                    boolean pausedNow = adaptivePaused || tempPaused;
                    mThermalPausedNow = pausedNow;
                    if (mActive != null) {
                        mActive.thermalCapC = mThermalCapC;
                        if (mThermalCapEnabled || pausedNow) {
                            mActive.thermalCapActive = true;
                        }
                        if (pausedNow && !mActive.wasThermalPaused) {
                            mActive.thermalThrottleEvents++;
                        }
                        mActive.wasThermalPaused = pausedNow;
                    }
                }
            } catch (Throwable t) {
                // Gracefully ignore on devices without BypassCharging or before provider is ready
            }
        });
    }

    private void schedulePersist() {
        BackgroundThread.getHandler().post(this::persistToDisk);
    }

    private void persistToDisk() {
        final String payload;
        synchronized (mLock) {
            if (!mLoaded) {
                loadFromDiskLocked(/* promoteStaleActive= */ false);
            } else if (mHistoryFile.exists()
                    && mHistoryFile.lastModified() > mLastWrittenModifiedMs + 50L) {
                // Respect external "Clear history" written by ZeroOneHub (system UID)
                reloadSessionsFromDiskLocked();
            }
            try {
                payload = serializeLocked().toString();
            } catch (JSONException e) {
                Slog.w(TAG, "Failed to serialize charging history", e);
                return;
            }
        }

        AtomicFile atomic = new AtomicFile(mHistoryFile);
        FileOutputStream fos = null;
        try {
            fos = atomic.startWrite();
            fos.write(payload.getBytes(StandardCharsets.UTF_8));
            fos.flush();
            atomic.finishWrite(fos);
            FileUtils.setPermissions(mHistoryFile, 0660, Process.SYSTEM_UID, Process.SYSTEM_UID);
            synchronized (mLock) {
                mLastWrittenModifiedMs = mHistoryFile.lastModified();
            }
        } catch (IOException e) {
            Slog.w(TAG, "Failed to write charging history", e);
            if (fos != null) {
                atomic.failWrite(fos);
            }
        }
    }

    private void loadFromDiskLocked(boolean promoteStaleActive) {
        mLoaded = true;
        if (!mHistoryFile.exists()) return;
        try {
            AtomicFile atomic = new AtomicFile(mHistoryFile);
            byte[] bytes = atomic.readFully();
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            mLastWrittenModifiedMs = mHistoryFile.lastModified();
            mClearedAtMs = root.optLong("clearedAt", 0L);

            List<SessionRecord> loaded = parseSessions(root.optJSONArray("sessions"));
            if (promoteStaleActive) {
                JSONObject prevActive = root.optJSONObject("active");
                if (prevActive != null) {
                    SessionRecord recovered = parseSession(prevActive);
                    if (recovered != null
                            && (recovered.durationSec >= MIN_SESSION_DURATION_SEC
                                || (recovered.endLevel - recovered.startLevel) >= 2)) {
                        loaded.add(0, recovered);
                    }
                }
            }
            mSessions.clear();
            for (int i = 0; i < loaded.size() && i < MAX_SESSIONS; i++) {
                mSessions.add(loaded.get(i));
            }
        } catch (Exception e) {
            Slog.w(TAG, "Failed to load charging history; starting clean", e);
        }
    }

    private void reloadSessionsFromDiskLocked() {
        try {
            AtomicFile atomic = new AtomicFile(mHistoryFile);
            byte[] bytes = atomic.readFully();
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            long diskClearedAt = root.optLong("clearedAt", 0L);
            if (diskClearedAt > mClearedAtMs) {
                mClearedAtMs = diskClearedAt;
                // Drop only sessions created at or before the clear timestamp; keep any newer
                // session that finished after the user cleared history.
                mSessions.removeIf(s -> s.startTime <= diskClearedAt);
            }
            mLastWrittenModifiedMs = mHistoryFile.lastModified();
        } catch (Exception e) {
            Slog.w(TAG, "Failed to reload charging history after external update", e);
        }
    }

    private JSONObject serializeLocked() throws JSONException {
        JSONObject root = new JSONObject();
        root.put("version", SCHEMA_VERSION);
        if (mClearedAtMs > 0L) {
            root.put("clearedAt", mClearedAtMs);
        }
        if (mActive != null) {
            int dur = (int) Math.max(0L,
                    (SystemClock.elapsedRealtime() - mActive.startElapsedMs) / 1000L);
            SessionRecord liveRecord = mActive.toRecord(System.currentTimeMillis(), dur);
            compactSamples(liveRecord.samples, MAX_SAMPLES_PER_SESSION);
            root.put("active", liveRecord.toJson());
        }
        JSONArray arr = new JSONArray();
        for (int i = 0; i < mSessions.size() && i < MAX_SESSIONS; i++) {
            arr.put(mSessions.get(i).toJson());
        }
        root.put("sessions", arr);
        return root;
    }

    private static List<SessionRecord> parseSessions(JSONArray arr) {
        List<SessionRecord> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;
            SessionRecord rec = parseSession(obj);
            if (rec != null) list.add(rec);
        }
        return list;
    }

    private static SessionRecord parseSession(JSONObject obj) {
        long startTime = obj.optLong("startTime", 0L);
        if (startTime <= 0L) return null;
        SessionRecord r = new SessionRecord();
        r.id = obj.optLong("id", startTime);
        r.startTime = startTime;
        r.endTime = obj.optLong("endTime", startTime);
        r.durationSec = obj.optInt("durationSec", 0);
        r.startLevel = obj.optInt("startLevel", 0);
        r.endLevel = obj.optInt("endLevel", 0);
        r.plugType = obj.optInt("plugType", BatteryManager.BATTERY_PLUGGED_AC);
        r.avgWatts = (float) obj.optDouble("avgWatts", 0.0);
        r.maxWatts = (float) obj.optDouble("maxWatts", 0.0);
        r.avgTempC = (float) obj.optDouble("avgTempC", 0.0);
        r.maxTempC = (float) obj.optDouble("maxTempC", 0.0);
        r.minTempC = (float) obj.optDouble("minTempC", 0.0);
        r.maxVoltageMv = obj.optInt("maxVoltageMv", 0);
        r.peakCurrentMa = obj.optInt("peakCurrentMa", 0);
        r.addedMah = obj.optInt("addedMah", 0);
        r.addedWh = (float) obj.optDouble("addedWh", 0.0);
        r.thermalCapC = (float) obj.optDouble("thermalCapC", DEFAULT_THERMAL_CAP_C);
        r.thermalCapActive = obj.optBoolean("thermalCapActive", false);
        r.thermalThrottleEvents = obj.optInt("thermalThrottleEvents", 0);
        JSONArray samples = obj.optJSONArray("samples");
        if (samples != null) {
            for (int i = 0; i < samples.length(); i++) {
                JSONObject sp = samples.optJSONObject(i);
                if (sp == null) continue;
                r.samples.add(new SamplePoint(
                        sp.optInt("t", 0),
                        (float) sp.optDouble("w", 0.0),
                        (float) sp.optDouble("c", 0.0),
                        sp.optInt("l", 0)));
            }
        }
        return r;
    }

    private static void compactSamples(List<SamplePoint> list, int maxCount) {
        if (list.size() <= maxCount) return;
        List<SamplePoint> compacted = new ArrayList<>(maxCount);
        int lastIdx = list.size() - 1;
        for (int i = 0; i < maxCount; i++) {
            int idx = (int) Math.round((i * (double) lastIdx) / (maxCount - 1));
            compacted.add(list.get(Math.min(idx, lastIdx)));
        }
        list.clear();
        list.addAll(compacted);
    }

    private static int clampLevel(int level) {
        return Math.max(0, Math.min(100, level));
    }

    private static float readTempC(HealthInfo info) {
        int tenths = info.batteryTemperatureTenthsCelsius;
        return (tenths > -200 && tenths < 1200) ? tenths / 10f : 0f;
    }

    private static int readChargingCurrentMa(HealthInfo info) {
        if (info.batteryStatus != BatteryManager.BATTERY_STATUS_CHARGING) return 0;
        int raw = info.batteryCurrentMicroamps != 0
                ? info.batteryCurrentMicroamps
                : info.batteryCurrentAverageMicroamps;
        int absRaw = Math.abs(raw);
        if (absRaw == 0) return 0;
        // Gauges report either microamps (most common: > 25,000) or milliamps (some OEM drivers).
        int ma = absRaw > 25_000 ? (absRaw / 1000) : absRaw;
        return (ma > 0 && ma <= 35_000) ? ma : 0;
    }

    private static float readChargingWatts(HealthInfo info) {
        if (info.batteryStatus != BatteryManager.BATTERY_STATUS_CHARGING) return 0f;
        int ma = readChargingCurrentMa(info);
        if (ma <= 0) return 0f;
        int mv = info.batteryVoltageMillivolts;
        if (mv <= 0) return 0f;
        float volts = mv > 1000 ? (mv / 1000f) : (float) mv;
        float watts = volts * (ma / 1000f);
        return (watts >= 0.5f && watts <= 240f) ? watts : 0f;
    }

    private static float round1(float v) {
        return Math.round(v * 10f) / 10f;
    }

    private static final class SamplePoint {
        final int offsetSec;
        final float watts;
        final float tempC;
        final int level;

        SamplePoint(int offsetSec, float watts, float tempC, int level) {
            this.offsetSec = offsetSec;
            this.watts = watts;
            this.tempC = tempC;
            this.level = level;
        }

        JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("t", offsetSec);
            o.put("w", round1(watts));
            o.put("c", round1(tempC));
            o.put("l", level);
            return o;
        }
    }

    private static final class ActiveSession {
        long id;
        long startTimeWall;
        long lastUpdateWall;
        long startElapsedMs;
        long lastSampleElapsedMs;
        long lastSampleRecordedElapsedMs;
        long lastActiveChargeWall;
        long lastActiveChargeElapsedMs;

        int startLevel;
        int endLevel;
        int plugType;
        int startChargeCounterUah;
        int lastChargeCounterUah;
        int fullChargeUah;

        float maxWatts;
        float lastWatts;
        double powerWeightedSum;
        double powerWeightTotal;

        float minTempC;
        float maxTempC;
        float lastSampledTempC;
        double tempWeightedSum;
        double tempWeightTotal;

        int maxVoltageMv;
        int peakCurrentMa;
        double addedWh;

        float thermalCapC = DEFAULT_THERMAL_CAP_C;
        boolean thermalCapActive;
        boolean wasThermalPaused;
        boolean inGenericThrottle;
        int thermalThrottleEvents;

        final List<SamplePoint> samples = new ArrayList<>();

        SessionRecord toRecord(long endWall, int durationSec) {
            SessionRecord r = new SessionRecord();
            r.id = id;
            r.startTime = startTimeWall;
            r.endTime = endWall;
            r.durationSec = Math.max(0, durationSec);
            r.startLevel = startLevel;
            r.endLevel = endLevel;
            r.plugType = plugType;
            r.avgWatts = powerWeightTotal > 0.0
                    ? round1((float) (powerWeightedSum / powerWeightTotal)) : 0f;
            r.maxWatts = round1(Math.max(maxWatts, r.avgWatts));
            r.avgTempC = tempWeightTotal > 0.0
                    ? round1((float) (tempWeightedSum / tempWeightTotal)) : 0f;
            r.maxTempC = round1(Math.max(maxTempC, r.avgTempC));
            r.minTempC = round1(minTempC > 0f ? minTempC : r.avgTempC);
            r.maxVoltageMv = maxVoltageMv;
            r.peakCurrentMa = peakCurrentMa;
            int deltaUah = lastChargeCounterUah - startChargeCounterUah;
            if (deltaUah > 10_000) {
                r.addedMah = deltaUah / 1000;
            } else if (fullChargeUah > 0 && endLevel > startLevel) {
                r.addedMah = (int) (((endLevel - startLevel) / 100.0) * (fullChargeUah / 1000.0));
            } else {
                r.addedMah = 0;
            }
            r.addedWh = round1((float) addedWh);
            r.thermalCapC = round1(thermalCapC);
            r.thermalCapActive = thermalCapActive;
            r.thermalThrottleEvents = thermalThrottleEvents;
            r.samples.addAll(samples);
            return r;
        }
    }

    private static final class SessionRecord {
        long id;
        long startTime;
        long endTime;
        int durationSec;
        int startLevel;
        int endLevel;
        int plugType;
        float avgWatts;
        float maxWatts;
        float avgTempC;
        float maxTempC;
        float minTempC;
        int maxVoltageMv;
        int peakCurrentMa;
        int addedMah;
        float addedWh;
        float thermalCapC;
        boolean thermalCapActive;
        int thermalThrottleEvents;
        final List<SamplePoint> samples = new ArrayList<>();

        JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("startTime", startTime);
            o.put("endTime", endTime);
            o.put("durationSec", durationSec);
            o.put("startLevel", startLevel);
            o.put("endLevel", endLevel);
            o.put("plugType", plugType);
            o.put("avgWatts", round1(avgWatts));
            o.put("maxWatts", round1(maxWatts));
            o.put("avgTempC", round1(avgTempC));
            o.put("maxTempC", round1(maxTempC));
            o.put("minTempC", round1(minTempC));
            o.put("maxVoltageMv", maxVoltageMv);
            o.put("peakCurrentMa", peakCurrentMa);
            o.put("addedMah", addedMah);
            o.put("addedWh", round1(addedWh));
            o.put("thermalCapC", round1(thermalCapC));
            o.put("thermalCapActive", thermalCapActive);
            o.put("thermalThrottleEvents", thermalThrottleEvents);
            JSONArray sArr = new JSONArray();
            for (SamplePoint sp : samples) {
                sArr.put(sp.toJson());
            }
            o.put("samples", sArr);
            return o;
        }
    }
}
