/* SPDX-License-Identifier: Apache-2.0 */
package com.android.server.zeroone.rkp;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Environment;
import android.os.FileUtils;
import android.os.Handler;
import android.os.Looper;
import android.os.ServiceManager;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.AtomicFile;
import android.util.Base64;
import android.util.Slog;
import android.util.Xml;

import com.android.internal.util.VerifiedBootState;

import org.json.JSONException;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Manages on-device Duck RKP keybox provisioning and automatic renewal inside system_server.
 * Generated keyboxes are saved atomically in /data/system/duck_rkp.xml (mode 0600) and published
 * into Settings.Secure.KEYBOX_DATA so KeyboxImitationHooks (GMS), keystore2/AttestationService,
 * and ZeroOneHub all observe the same active keybox.
 */
public final class DuckRkpManager {
    private static final String TAG = "DuckRkp";
    private static final long TIMEOUT_MS = 240_000L;
    private static final long COOLDOWN_MS = 60_000L;
    private static final long RETRY_MS = TimeUnit.MINUTES.toMillis(30);
    private static final long MAX_RETRY_MS = TimeUnit.HOURS.toMillis(6);
    private static final long NETWORK_CHECK_MS = TimeUnit.HOURS.toMillis(1);
    private static final long ALARM_WINDOW_MS = TimeUnit.MINUTES.toMillis(10);

    private final ContentResolver mResolver;
    private final Handler mHandler;
    private final AlarmManager mAlarms;
    private final ConnectivityManager mConnectivity;
    private final Runnable mReschedule = this::scheduleAutomatic;
    private final AlarmManager.OnAlarmListener mAutomatic = this::scheduleAutomatic;
    private final AtomicFile mFile = new AtomicFile(
            new File(Environment.getDataSystemDirectory(), "duck_rkp.xml"));
    private final ExecutorService mWorker = Executors.newSingleThreadExecutor(
            runnable -> new Thread(runnable, "DuckRkp"));

    private String mGenerated;
    private long mExpiresAt;
    private long mRenewAt;
    private long mNextAttempt;
    private long mNextAutomaticAt;
    private int mFailures;
    private boolean mAutomaticPaused;
    private boolean mWaitingForNetwork;
    private long mGeneration;
    private long mRevision;
    private long mStartedAt;
    private long mLastAttempt = -COOLDOWN_MS;
    private boolean mBusy;
    private boolean mLoaded;
    private String mStage = "idle";
    private String mFailure = "";
    private int mDetail;

    public DuckRkpManager(Context context) {
        mResolver = context.getContentResolver();
        mHandler = new Handler(Looper.getMainLooper());
        mAlarms = context.getSystemService(AlarmManager.class);
        mConnectivity = context.getSystemService(ConnectivityManager.class);
        if (mConnectivity != null) {
            mConnectivity.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                @Override
                public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                    requestSchedule();
                }

                @Override
                public void onLost(Network network) {
                    requestSchedule();
                }
            }, mHandler);
        }
        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                requestSchedule();
            }
        }, new IntentFilter(Intent.ACTION_TIME_CHANGED), null, mHandler,
                Context.RECEIVER_NOT_EXPORTED);
        mWorker.execute(this::load);
    }

    private synchronized void load() {
        try {
            String state = Settings.Secure.getStringForUser(mResolver,
                    Settings.Secure.DUCK_RKP_AUTO_STATE, UserHandle.USER_SYSTEM);
            if (state != null && !state.isEmpty()) {
                JSONObject saved = new JSONObject(state);
                mNextAttempt = Math.min(saved.optLong("next_attempt", 0),
                        System.currentTimeMillis() + MAX_RETRY_MS);
                mFailures = Math.max(0, Math.min(5, saved.optInt("failures", 0)));
                mAutomaticPaused = saved.optBoolean("paused", false);
                mFailure = saved.optString("error", "");
                mDetail = saved.optInt("detail", 0);
                if (mAutomaticPaused && (mFailure.equals("submission_unknown")
                        || mFailure.equals("timeout")
                        || ((mFailure.equals("hal_unsupported")
                                || mFailure.equals("hal_rejected"))
                                && DuckRkpNative.available()))) {
                    mAutomaticPaused = false;
                    mFailure = "";
                    mFailures = 0;
                    mNextAttempt = 0;
                }
            }
        } catch (Exception e) {
            mAutomaticPaused = true;
            mFailure = "settings_unavailable";
            Slog.w(TAG, "Cannot read automatic provisioning state");
        }
        try {
            if (mFile.exists()) {
                String xml;
                try (InputStream input = mFile.openRead()) {
                    byte[] data = input.readNBytes(DuckRkpCbor.LIMIT + 1);
                    if (data.length > DuckRkpCbor.LIMIT) throw new IllegalArgumentException();
                    xml = new String(data, StandardCharsets.UTF_8);
                }
                Validity validity = validateGenerated(xml);
                mExpiresAt = validity.expiresAt();
                mRenewAt = validity.renewAt();
                mGenerated = xml;
                if (isEnabled() && mExpiresAt > System.currentTimeMillis()) {
                    String active = Settings.Secure.getStringForUser(mResolver,
                            Settings.Secure.KEYBOX_DATA, UserHandle.USER_SYSTEM);
                    if (active == null || active.isEmpty()) {
                        publishKeybox(xml);
                    }
                }
            }
        } catch (Exception e) {
            mFailure = "stored_key_invalid";
            Slog.w(TAG, "Stored RKP keybox is unusable", e);
        } finally {
            mLoaded = true;
            requestSchedule();
        }
    }

    public synchronized String getStateJson() {
        boolean enabled = isEnabled();
        String activeKeybox = Settings.Secure.getStringForUser(mResolver,
                Settings.Secure.KEYBOX_DATA, UserHandle.USER_SYSTEM);
        boolean active = enabled && mGenerated != null
                && mExpiresAt > System.currentTimeMillis()
                && mGenerated.equals(activeKeybox);
        JSONObject out = new JSONObject();
        try {
            out.put("available", mLoaded && isQualcomm()
                    && (ServiceManager.isDeclared(DuckRkpV1.SERVICE) || DuckRkpNative.available()));
            out.put("native_available", DuckRkpNative.available());
            out.put("enabled", enabled);
            out.put("busy", mBusy);
            out.put("has_generated", mGenerated != null);
            out.put("active", active);
            out.put("expires_at", mExpiresAt);
            out.put("renew_at", mRenewAt);
            out.put("next_automatic_at", mNextAutomaticAt);
            out.put("automatic_paused", mAutomaticPaused);
            out.put("waiting_for_network", mWaitingForNetwork);
            out.put("revision", mRevision);
            out.put("retry_after_ms", Math.max(0,
                    COOLDOWN_MS - (SystemClock.elapsedRealtime() - mLastAttempt)));
            out.put("stage", mStage);
            out.put("error", mBusy && SystemClock.elapsedRealtime() - mStartedAt >= TIMEOUT_MS
                    ? "timeout" : mFailure);
            out.put("detail", mDetail);
        } catch (JSONException ignored) {
        }
        return out.toString();
    }

    public synchronized void setEnabled(boolean enabled) {
        if (enabled && (!mLoaded || !isQualcomm())) {
            throw new IllegalStateException("Device RKP is unavailable on this device");
        }
        putEnabled(enabled);
        cancelProvisioning();
        if (enabled) {
            mAutomaticPaused = false;
            mFailures = 0;
            mNextAttempt = 0;
            mFailure = "";
            mDetail = 0;
            if (mGenerated != null && mExpiresAt > System.currentTimeMillis()) {
                publishKeybox(mGenerated);
            }
        }
        saveAutomaticState();
        requestSchedule();
    }

    public synchronized void provision() {
        if (!isEnabled()) {
            putEnabled(true);
        }
        startProvisioning(true);
    }

    private void startProvisioning(boolean manual) {
        if (!mLoaded || !isEnabled() || !isQualcomm()) {
            throw new IllegalStateException("Device RKP is unavailable or disabled");
        }
        long now = SystemClock.elapsedRealtime();
        if (mBusy || (!manual && now - mLastAttempt < COOLDOWN_MS)) {
            throw new IllegalStateException("An RKP request is active or was attempted recently");
        }
        if (manual && now - mLastAttempt < 5_000L) {
            throw new IllegalStateException("Please wait a moment before retrying RKP");
        }
        if (manual) mFailures = 0;
        writeAutomaticState("submission_unknown", 0, true, 0);
        mAutomaticPaused = false;
        mNextAutomaticAt = 0;
        mWaitingForNetwork = false;
        long generation = ++mGeneration;
        mStartedAt = now;
        mLastAttempt = now;
        mBusy = true;
        mFailure = "";
        mDetail = 0;
        mStage = "hardware";
        Runnable timeout = () -> {
            synchronized (this) {
                if (mBusy && generation == mGeneration) {
                    mGeneration++;
                    mBusy = false;
                    mFailure = "timeout";
                    mFailures = Math.min(5, mFailures + 1);
                    mAutomaticPaused = false;
                    mNextAttempt = System.currentTimeMillis() + retryDelay(mFailures);
                    mStage = "idle";
                    saveAutomaticState();
                    requestSchedule();
                }
            }
        };
        mHandler.postDelayed(timeout, TIMEOUT_MS);
        mWorker.execute(() -> runProvisioning(generation, timeout));
    }

    private void runProvisioning(long generation, Runnable timeout) {
        try {
            DuckRkpCertificates.Result result = DuckRkpV1.provision(
                    stage -> progress(generation, stage));
            synchronized (this) {
                progress(generation, "saving");
                Validity validity = validateGenerated(result.xml);
                saveGenerated(result.xml);
                publishKeybox(result.xml);
                mGenerated = result.xml;
                mExpiresAt = validity.expiresAt();
                mRenewAt = validity.renewAt();
                mRevision++;
                mStage = "ready";
            }
        } catch (Exception e) {
            synchronized (this) {
                if (generation == mGeneration) {
                    if (e instanceof DuckRkpV1.Failure) {
                        mFailure = ((DuckRkpV1.Failure) e).code;
                        mDetail = ((DuckRkpV1.Failure) e).detail;
                    } else {
                        mFailure = "provision_failed";
                    }
                    mStage = "idle";
                    Slog.w(TAG, "Provisioning ended: " + mFailure + " (" + mDetail + ")", e);
                }
            }
        } finally {
            mHandler.removeCallbacks(timeout);
            synchronized (this) {
                mBusy = false;
                if (generation == mGeneration) {
                    if (mFailure.isEmpty()) {
                        mFailures = 0;
                        mAutomaticPaused = false;
                        mNextAttempt = System.currentTimeMillis() + COOLDOWN_MS;
                    } else if (isRetryable(mFailure, mDetail)) {
                        mFailures = Math.min(5, mFailures + 1);
                        mAutomaticPaused = false;
                        mNextAttempt = System.currentTimeMillis() + retryDelay(mFailures);
                    } else {
                        mAutomaticPaused = true;
                        mNextAttempt = 0;
                    }
                    saveAutomaticState();
                }
                requestSchedule();
            }
        }
    }

    private void publishKeybox(String xml) {
        Settings.Secure.putStringForUser(mResolver, Settings.Secure.KEYBOX_DATA, xml,
                UserHandle.USER_SYSTEM);
        Settings.Secure.putLongForUser(mResolver, Settings.Secure.KEYBOX_DATA_TIMESTAMP,
                System.currentTimeMillis(), UserHandle.USER_SYSTEM);
        VerifiedBootState.invalidateDerivedCache();
    }

    private void saveGenerated(String xml) throws DuckRkpV1.Failure {
        byte[] encoded = xml.getBytes(StandardCharsets.UTF_8);
        FileOutputStream output = null;
        try {
            output = mFile.startWrite();
            if (FileUtils.setPermissions(output.getFD(), 0600, -1, -1) != 0) {
                throw new IllegalStateException("Cannot protect keybox file");
            }
            output.write(encoded);
            output.getFD().sync();
            mFile.finishWrite(output);
            try (InputStream input = mFile.openRead()) {
                if (!Arrays.equals(encoded, input.readNBytes(encoded.length + 1))) {
                    throw new IllegalStateException("Saved keybox differs from generated keybox");
                }
            }
        } catch (Exception e) {
            mFile.failWrite(output);
            throw new DuckRkpV1.Failure("save_failed");
        }
    }

    private synchronized void progress(long generation, String stage) throws DuckRkpV1.Failure {
        if (generation != mGeneration || !isEnabled()) {
            throw new DuckRkpV1.Failure("canceled");
        }
        if (SystemClock.elapsedRealtime() - mStartedAt >= TIMEOUT_MS) {
            throw new DuckRkpV1.Failure("timeout");
        }
        mStage = stage;
    }

    private void cancelProvisioning() {
        mGeneration++;
        mStage = "idle";
        if (mBusy) {
            mFailure = "canceled";
            mAutomaticPaused = true;
            mNextAttempt = 0;
            saveAutomaticState();
        }
    }

    private void requestSchedule() {
        mHandler.removeCallbacks(mReschedule);
        mHandler.post(mReschedule);
    }

    private synchronized void scheduleAutomatic() {
        if (mAlarms != null) {
            mAlarms.cancel(mAutomatic);
        }
        mNextAutomaticAt = 0;
        mWaitingForNetwork = false;
        try {
            if (!mLoaded || mBusy || mAutomaticPaused || !isEnabled() || !isQualcomm()
                    || !(ServiceManager.isDeclared(DuckRkpV1.SERVICE)
                            || DuckRkpNative.available())) {
                return;
            }
            long now = System.currentTimeMillis();
            long cooldown = Math.max(0,
                    COOLDOWN_MS - (SystemClock.elapsedRealtime() - mLastAttempt));
            long due = Math.max(Math.max(mGenerated == null ? now : mRenewAt, mNextAttempt),
                    now + cooldown);
            if (due <= now) {
                NetworkCapabilities capabilities = mConnectivity == null ? null
                        : mConnectivity.getNetworkCapabilities(mConnectivity.getActiveNetwork());
                if (capabilities != null
                        && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    startProvisioning(false);
                    return;
                }
                mWaitingForNetwork = true;
                due = now + NETWORK_CHECK_MS;
            }
            mNextAutomaticAt = due;
            if (mAlarms != null) {
                mAlarms.setWindow(AlarmManager.RTC, due, ALARM_WINDOW_MS,
                        TAG, mAutomatic, mHandler);
            }
        } catch (RuntimeException e) {
            mAutomaticPaused = true;
            mFailure = "settings_unavailable";
            Slog.w(TAG, "Cannot schedule automatic provisioning");
        }
    }

    private void writeAutomaticState(String error, int detail, boolean paused, long nextAttempt) {
        try {
            String state = new JSONObject().put("error", error).put("detail", detail)
                    .put("paused", paused).put("next_attempt", nextAttempt)
                    .put("failures", mFailures).toString();
            if (!Settings.Secure.putStringForUser(mResolver, Settings.Secure.DUCK_RKP_AUTO_STATE,
                    state, UserHandle.USER_SYSTEM)) {
                throw new IllegalStateException("Cannot save automatic provisioning state");
            }
        } catch (JSONException e) {
            throw new IllegalStateException("Cannot encode automatic provisioning state", e);
        }
    }

    private void saveAutomaticState() {
        try {
            writeAutomaticState(mFailure, mDetail, mAutomaticPaused, mNextAttempt);
        } catch (RuntimeException e) {
            mAutomaticPaused = true;
            mFailure = "settings_unavailable";
            Slog.w(TAG, "Cannot save automatic provisioning state");
        }
    }

    private static long renewalTime(long notBefore, long expiresAt) {
        long lifetime = Math.max(0, expiresAt - notBefore);
        return expiresAt - Math.min(TimeUnit.HOURS.toMillis(24), lifetime / 5);
    }

    private static long retryDelay(int failures) {
        return Math.min(MAX_RETRY_MS, RETRY_MS * (1L << Math.min(4, Math.max(0, failures - 1))));
    }

    private static boolean isRetryable(String error, int detail) {
        return "network_error".equals(error) || "hal_unavailable".equals(error)
                || "timeout".equals(error) || "submission_unknown".equals(error)
                || ("http_error".equals(error)
                        && (detail == 408 || detail == 429 || (detail >= 500 && detail <= 599)));
    }

    private boolean isEnabled() {
        return Settings.Secure.getIntForUser(mResolver, Settings.Secure.DUCK_RKP_ENABLED,
                0, UserHandle.USER_SYSTEM) != 0;
    }

    private void putEnabled(boolean enabled) {
        if (!Settings.Secure.putIntForUser(mResolver, Settings.Secure.DUCK_RKP_ENABLED,
                enabled ? 1 : 0, UserHandle.USER_SYSTEM)) {
            throw new IllegalStateException("Cannot update device RKP setting");
        }
    }

    private static boolean isQualcomm() {
        return "Qualcomm".equalsIgnoreCase(Build.SOC_MANUFACTURER)
                || "QTI".equalsIgnoreCase(Build.SOC_MANUFACTURER)
                || "qcom".equalsIgnoreCase(Build.SOC_MANUFACTURER);
    }

    private record Validity(long expiresAt, long renewAt) {}

    private static Validity validateGenerated(String xml) throws Exception {
        if (xml == null || xml.length() > DuckRkpCbor.LIMIT) {
            throw new IllegalArgumentException("Invalid keybox size");
        }
        String upper = xml.toUpperCase(java.util.Locale.ROOT);
        if (upper.contains("<!DOCTYPE") || upper.contains("<!ENTITY")) {
            throw new IllegalArgumentException("Unsafe keybox XML");
        }
        XmlPullParser p = Xml.newPullParser();
        p.setInput(new StringReader(xml));
        String currentAlg = null;
        String ecPrivPem = null;
        List<String> ecCertPems = new ArrayList<>();
        for (int ev = p.next(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
            if (ev != XmlPullParser.START_TAG) continue;
            switch (p.getName()) {
                case "Key":
                    String alg = p.getAttributeValue(null, "algorithm");
                    currentAlg = "ecdsa".equalsIgnoreCase(alg) ? "EC" : null;
                    break;
                case "PrivateKey":
                    p.next();
                    if ("EC".equals(currentAlg)) {
                        ecPrivPem = p.getText();
                    }
                    break;
                case "Certificate":
                    p.next();
                    if ("EC".equals(currentAlg) && p.getText() != null) {
                        ecCertPems.add(p.getText());
                    }
                    break;
                default:
                    break;
            }
        }
        if (ecPrivPem == null || ecCertPems.size() < 2) {
            throw new IllegalArgumentException("Missing EC key or certificate chain");
        }
        PrivateKey privateKey = KeyFactory.getInstance("EC")
                .generatePrivate(new PKCS8EncodedKeySpec(decodePem(ecPrivPem)));
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        List<X509Certificate> certificates = new ArrayList<>(ecCertPems.size());
        for (String pem : ecCertPems) {
            certificates.add((X509Certificate) cf.generateCertificate(
                    new ByteArrayInputStream(decodePem(pem))));
        }
        Signature proof = Signature.getInstance("SHA256withECDSA");
        byte[] challenge = "ZeroOne DuckRkp key match".getBytes(StandardCharsets.UTF_8);
        proof.initSign(privateKey);
        proof.update(challenge);
        byte[] signature = proof.sign();
        proof.initVerify(certificates.get(0).getPublicKey());
        proof.update(challenge);
        if (!proof.verify(signature)) {
            throw new IllegalArgumentException("Private key does not match leaf certificate");
        }
        for (int i = 0; i + 1 < certificates.size(); i++) {
            X509Certificate child = certificates.get(i);
            X509Certificate issuer = certificates.get(i + 1);
            if (!child.getIssuerX500Principal().equals(issuer.getSubjectX500Principal())) {
                throw new IllegalArgumentException("Certificate issuer mismatch");
            }
            child.verify(issuer.getPublicKey());
        }
        long expiresAt = DuckRkpCertificates.validate(certificates);
        long notBefore = 0;
        for (X509Certificate cert : certificates) {
            notBefore = Math.max(notBefore, cert.getNotBefore().getTime());
        }
        return new Validity(expiresAt, renewalTime(notBefore, expiresAt));
    }

    private static byte[] decodePem(String pem) {
        StringBuilder sb = new StringBuilder();
        for (String line : pem.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("-----")) continue;
            sb.append(trimmed);
        }
        return Base64.decode(sb.toString(), Base64.DEFAULT);
    }
}
