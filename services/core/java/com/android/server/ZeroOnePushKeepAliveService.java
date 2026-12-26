/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Environment;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructTimeval;
import android.text.TextUtils;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.AtomicFile;
import android.util.Slog;

import com.android.internal.os.BackgroundThread;
import com.android.internal.util.HexDump;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Keeps notifications on time on Wi-Fi networks that forget quiet connections too early.
 *
 * <p>Push messages wait on one long-lived connection of Google Play services. Some access points
 * and routers drop a connection from their tables after about 90 seconds without traffic, while
 * Play services cannot go below a heartbeat of 110 seconds. Messages then vanish until Play
 * services notices, about four minutes later, and everything arrives at once.
 *
 * <p>This service does nothing on networks that work. It learns about trouble from the heartbeat
 * alarm of Play services, which only goes off twice within a minute and a half when a heartbeat was
 * not answered. If a new connection then works at once on the same network, the network had
 * forgotten the old one. After {@link #STRIKES_TO_MARK} of those the network is marked, and Play
 * services is asked for a heartbeat often enough to be remembered. The mark is kept across reboots.
 *
 * <p>The mark is given up when the heartbeats do not help, and checked again once a week in case
 * the network was repaired. Nothing is sent on mobile data, with battery saver on, or without
 * internet.
 *
 * <p>Everything runs on the background thread; only {@link #onListenerAlarmDelivered} is called
 * from elsewhere.
 */
public final class ZeroOnePushKeepAliveService extends SystemService {

    private static final String TAG = "ZeroOnePushKeepAlive";

    private static final String PACKAGE_GMS = "com.google.android.gms";
    /** Asks Play services for a heartbeat on the push connection right away. */
    public static final String ACTION_MCS_HEARTBEAT =
            "com.google.android.intent.action.MCS_HEARTBEAT";
    /** Tag of the alarm Play services sends a heartbeat on, and gives up waiting for its answer. */
    private static final String GMS_HEARTBEAT_ALARM_TAG = "GCM_HB_ALARM";
    /** Ports of the push servers. The fallback on 443 looks like any other connection. */
    private static final int PUSH_PORT_FIRST = 5228;
    private static final int PUSH_PORT_LAST = 5230;

    private static final long SECOND = 1000L;
    private static final long MINUTE = 60 * SECOND;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;

    /** For networks that forget after 90 seconds, the ones Play services cannot keep up with. */
    private static final long INTERVAL_NORMAL = 75 * SECOND;
    /** For networks that forget after a minute already. */
    private static final long INTERVAL_SHORT = 45 * SECOND;

    /** Play services waits 60 seconds for the answer to a heartbeat. */
    private static final long ANSWER_LIMIT = 100 * SECOND;
    /** Play services has a new connection within a second when the network works. */
    private static final long RECONNECT_LIMIT = 5 * SECOND;

    private static final int STRIKES_TO_MARK = 3;
    private static final int STRIKES_TO_MARK_AGAIN = 1;
    private static final int STRIKES_TO_CHANGE_INTERVAL = 2;
    private static final long STRIKE_WINDOW = HOUR;

    private static final long MARK_VALID_FOR = 7 * DAY;
    private static final long PROBATION = DAY;
    private static final long PAUSE_AFTER_FAILURE = DAY;

    /** Long enough for Play services to take over with its own wakelock. */
    private static final long HEARTBEAT_WAKELOCK = SECOND / 2;

    private static final int MAX_NETWORKS = 64;
    private static final String STATE_FILE = "zeroone_push_keepalive.json";

    /** What is known about one Wi-Fi network. Times are wall clock unless noted. */
    private static final class WifiEntry {
        /** How often a heartbeat is needed, 0 when the network is not marked. */
        long interval;
        /** When a marked network is checked again. */
        long checkAt;
        /** End of the check, during which no heartbeats are sent. 0 when there is none. */
        long probationUntil;
        /** The heartbeats did not help; do not try before this. */
        long pausedUntil;

        /** Not saved. */
        int strikes;
        /** Elapsed realtime, not saved. */
        long firstStrikeAt;

        boolean isWorthSaving(long now) {
            return interval > 0 || pausedUntil > now;
        }
    }

    private final Context mContext;
    /** Set when everything is ready. */
    private volatile Handler mHandler;
    private AlarmManager mAlarmManager;
    private PowerManager mPowerManager;
    private WifiManager mWifiManager;
    private PowerManager.WakeLock mHeartbeatWakeLock;
    private PowerManager.WakeLock mReconnectWakeLock;

    private int mGmsUid = -1;
    private boolean mEnabled;
    private boolean mPowerSave;

    // The network Play services uses.
    @Nullable private Network mNetwork;
    @Nullable private List<Network> mUnderlyingNetworks;
    private boolean mIsValidatedWifi;
    private boolean mIsVpn;
    @Nullable private String mWifiKey;
    private final ArraySet<InetAddress> mLocalAddresses = new ArraySet<>();

    private final ArrayMap<String, WifiEntry> mWifis = new ArrayMap<>();

    // The last heartbeat, ours or the one of Play services, and the connection it went out on.
    private long mHeartbeatAt;
    private long mHeartbeatSocket;
    /** The connection that did not get its answer, while waiting for the next one. */
    private long mForgottenSocket;

    private boolean mRunning;
    private long mRunningInterval;
    /** A connection that may have been forgotten before the heartbeats started. */
    private long mSocketBeforeStart;

    private final AlarmManager.OnAlarmListener mHeartbeatAlarm = this::onOurAlarm;
    private final Runnable mReconnectCheck = this::checkReconnected;

    public ZeroOnePushKeepAliveService(Context context) {
        super(context);
        mContext = context;
    }

    @Override
    public void onStart() {
        LocalServices.addService(ZeroOnePushKeepAliveService.class, this);
    }

    @Override
    public void onBootPhase(int phase) {
        if (phase != PHASE_BOOT_COMPLETED) return;
        final Handler handler = BackgroundThread.getHandler();
        handler.post(() -> {
            try {
                init(handler);
            } catch (RuntimeException e) {
                Slog.e(TAG, "Not started", e);
            }
        });
    }

    private void init(Handler handler) {
        try {
            mGmsUid = mContext.getPackageManager()
                    .getPackageUidAsUser(PACKAGE_GMS, UserHandle.USER_SYSTEM);
        } catch (PackageManager.NameNotFoundException e) {
            // A build without Google apps has no push connection to care for.
            return;
        }
        mAlarmManager = mContext.getSystemService(AlarmManager.class);
        mPowerManager = mContext.getSystemService(PowerManager.class);
        mWifiManager = mContext.getSystemService(WifiManager.class);
        final ConnectivityManager cm = mContext.getSystemService(ConnectivityManager.class);
        if (mAlarmManager == null || mPowerManager == null || mWifiManager == null || cm == null) {
            return;
        }
        mHeartbeatWakeLock = mPowerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK, "ZeroOne:pushHeartbeat");
        mHeartbeatWakeLock.setReferenceCounted(false);
        mReconnectWakeLock = mPowerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK, "ZeroOne:pushReconnect");
        mReconnectWakeLock.setReferenceCounted(false);

        load();
        mPowerSave = mPowerManager.isPowerSaveMode();
        mEnabled = readEnabled();
        // From here on alarms are looked at, see onListenerAlarmDelivered().
        mHandler = handler;

        mContext.getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.ZEROONE_PUSH_KEEPALIVE), false,
                new ContentObserver(handler) {
                    @Override
                    public void onChange(boolean selfChange) {
                        mEnabled = readEnabled();
                        update();
                    }
                }, UserHandle.USER_ALL);

        final IntentFilter filter = new IntentFilter();
        filter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        filter.addAction(Intent.ACTION_USER_SWITCHED);
        mContext.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                mPowerSave = mPowerManager.isPowerSaveMode();
                mEnabled = readEnabled();
                update();
            }
        }, filter, null, handler);

        // Play services can have another network than the rest of the system, e.g. when a VPN
        // leaves it out.
        cm.registerDefaultNetworkCallbackForUid(mGmsUid, new ConnectivityManager.NetworkCallback() {
            @Override
            public void onCapabilitiesChanged(@NonNull Network network,
                    @NonNull NetworkCapabilities nc) {
                onNetworkChanged(network, nc);
            }

            @Override
            public void onLinkPropertiesChanged(@NonNull Network network,
                    @NonNull LinkProperties lp) {
                mLocalAddresses.clear();
                for (LinkAddress address : lp.getAllLinkAddresses()) {
                    mLocalAddresses.add(address.getAddress());
                }
            }

            @Override
            public void onLost(@NonNull Network network) {
                onNetworkLost();
            }
        }, handler);
    }

    private boolean readEnabled() {
        return Settings.System.getIntForUser(mContext.getContentResolver(),
                Settings.System.ZEROONE_PUSH_KEEPALIVE, 1, UserHandle.USER_CURRENT) == 1;
    }

    // ==================== Network ====================

    /** Also called for every change of the signal strength, so it has to be cheap. */
    private void onNetworkChanged(Network network, NetworkCapabilities nc) {
        final boolean isVpn = nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        final boolean isValidatedWifi = nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                && !nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        // The network below a VPN can change while the VPN stays.
        final List<Network> underlying = isVpn ? nc.getUnderlyingNetworks() : null;
        if (network.equals(mNetwork) && isVpn == mIsVpn && isValidatedWifi == mIsValidatedWifi
                && Objects.equals(underlying, mUnderlyingNetworks)) {
            return;
        }
        final boolean sameNetwork = network.equals(mNetwork) && isVpn == mIsVpn
                && Objects.equals(underlying, mUnderlyingNetworks);
        mNetwork = network;
        mUnderlyingNetworks = underlying;
        mIsVpn = isVpn;
        mIsValidatedWifi = isValidatedWifi;
        if (!sameNetwork) {
            forgetHeartbeat();
            stop();
            mWifiKey = null;
            // Reported right after this for the new network.
            mLocalAddresses.clear();
        }
        if (isValidatedWifi && mWifiKey == null) {
            mWifiKey = readWifiKey(isVpn);
        }
        update();
    }

    private void onNetworkLost() {
        mNetwork = null;
        mUnderlyingNetworks = null;
        mIsValidatedWifi = false;
        mIsVpn = false;
        mWifiKey = null;
        mLocalAddresses.clear();
        forgetHeartbeat();
        update();
    }

    /**
     * Stands for the Wi-Fi network without telling its name. A VPN has its own connections with the
     * outside, so it counts as another network.
     */
    @Nullable
    private String readWifiKey(boolean isVpn) {
        final WifiInfo info = mWifiManager.getConnectionInfo();
        final String ssid = info != null ? info.getSSID() : null;
        if (TextUtils.isEmpty(ssid) || WifiManager.UNKNOWN_SSID.equals(ssid)) return null;
        final String name = ssid + "|" + info.getCurrentSecurityType() + (isVpn ? "|vpn" : "");
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(name.getBytes(StandardCharsets.UTF_8));
            return HexDump.toHexString(digest, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            return null;
        }
    }

    // ==================== Finding out ====================

    /**
     * Called by the alarm manager, with its lock held, for every alarm that is delivered to a
     * listener.
     */
    public static void onListenerAlarmDelivered(String packageName, String listenerTag) {
        if (!GMS_HEARTBEAT_ALARM_TAG.equals(listenerTag) || !PACKAGE_GMS.equals(packageName)) {
            return;
        }
        final ZeroOnePushKeepAliveService service =
                LocalServices.getService(ZeroOnePushKeepAliveService.class);
        final Handler handler = service != null ? service.mHandler : null;
        if (handler != null) {
            handler.post(service::onGmsHeartbeatAlarm);
        }
    }

    private boolean isWatching() {
        return mEnabled && !mPowerSave && mIsValidatedWifi && mWifiKey != null;
    }

    private void onGmsHeartbeatAlarm() {
        update();
        if (!isWatching()) {
            forgetHeartbeat();
            return;
        }
        final long now = SystemClock.elapsedRealtime();
        if (mHeartbeatSocket != 0 && now - mHeartbeatAt <= ANSWER_LIMIT) {
            // The heartbeat before this alarm was not answered. Play services connects again now.
            mForgottenSocket = mHeartbeatSocket;
            mHeartbeatSocket = 0;
            mReconnectWakeLock.acquire(RECONNECT_LIMIT + SECOND);
            mHandler.removeCallbacks(mReconnectCheck);
            mHandler.postDelayed(mReconnectCheck, RECONNECT_LIMIT);
            return;
        }
        // Play services sends a heartbeat now.
        mHeartbeatAt = now;
        mHeartbeatSocket = findPushSocket();
    }

    private void forgetHeartbeat() {
        mHeartbeatSocket = 0;
        mForgottenSocket = 0;
        mHandler.removeCallbacks(mReconnectCheck);
    }

    private void checkReconnected() {
        final long forgotten = mForgottenSocket;
        mForgottenSocket = 0;
        if (forgotten != 0 && isWatching()) {
            final long current = findPushSocket();
            // Without a new connection the network itself was in trouble, and with the old one the
            // answer was only late.
            if (current != 0 && current != forgotten) {
                onConnectionForgotten(forgotten);
            }
        }
        mReconnectWakeLock.release();
    }

    private void onConnectionForgotten(long socket) {
        if (mRunning && socket == mSocketBeforeStart) return;

        final long wall = System.currentTimeMillis();
        final long now = SystemClock.elapsedRealtime();
        final WifiEntry entry = getOrCreateEntry(mWifiKey, wall);
        if (!mRunning && wall < entry.pausedUntil) return;

        if (entry.strikes == 0 || now - entry.firstStrikeAt > STRIKE_WINDOW) {
            entry.strikes = 0;
            entry.firstStrikeAt = now;
        }
        entry.strikes++;

        if (mRunning) {
            if (entry.strikes < STRIKES_TO_CHANGE_INTERVAL) return;
            entry.strikes = 0;
            if (entry.interval > INTERVAL_SHORT) {
                entry.interval = INTERVAL_SHORT;
                Slog.i(TAG, "Push connection still gets lost, heartbeat every "
                        + entry.interval / SECOND + " s");
            } else {
                entry.interval = 0;
                entry.checkAt = 0;
                entry.pausedUntil = wall + PAUSE_AFTER_FAILURE;
                Slog.i(TAG, "Heartbeats do not help on this Wi-Fi, stopping for a day");
            }
        } else {
            final int needed =
                    entry.probationUntil != 0 ? STRIKES_TO_MARK_AGAIN : STRIKES_TO_MARK;
            Slog.i(TAG, "This Wi-Fi forgot the push connection, " + entry.strikes + " of "
                    + needed);
            if (entry.strikes < needed) return;
            entry.strikes = 0;
            if (entry.interval == 0) entry.interval = INTERVAL_NORMAL;
            entry.checkAt = wall + MARK_VALID_FOR;
            entry.probationUntil = 0;
            entry.pausedUntil = 0;
        }
        save(wall);
        update();
    }

    private WifiEntry getOrCreateEntry(String key, long wall) {
        WifiEntry entry = mWifis.get(key);
        if (entry == null) {
            if (mWifis.size() >= MAX_NETWORKS) {
                mWifis.entrySet().removeIf(e -> !e.getValue().isWorthSaving(wall));
            }
            if (mWifis.size() >= MAX_NETWORKS) {
                mWifis.removeAt(0);
            }
            entry = new WifiEntry();
            mWifis.put(key, entry);
        }
        return entry;
    }

    // ==================== Helping ====================

    /** Starts, stops or changes the heartbeats to what the state asks for. */
    private void update() {
        final WifiEntry entry = isWatching() ? mWifis.get(mWifiKey) : null;
        final long interval = entry != null && needsHeartbeats(entry) ? entry.interval : 0;
        if (interval == 0) {
            stop();
        } else if (!mRunning || interval != mRunningInterval) {
            start(interval);
        }
    }

    private boolean needsHeartbeats(WifiEntry entry) {
        if (entry.interval == 0) return false;
        final long wall = System.currentTimeMillis();
        // The clock can have been wrong when these were set.
        entry.checkAt = Math.min(entry.checkAt, wall + MARK_VALID_FOR);
        entry.probationUntil = Math.min(entry.probationUntil, wall + PROBATION);
        if (entry.probationUntil == 0) {
            if (wall < entry.checkAt) return true;
            entry.probationUntil = wall + PROBATION;
            entry.strikes = 0;
            Slog.i(TAG, "Checking whether this Wi-Fi still needs heartbeats");
            save(wall);
        } else if (wall >= entry.probationUntil) {
            entry.interval = 0;
            entry.probationUntil = 0;
            Slog.i(TAG, "This Wi-Fi does not need heartbeats any more");
            save(wall);
        }
        return false;
    }

    private void start(long interval) {
        mRunning = true;
        mRunningInterval = interval;
        Slog.i(TAG, "Heartbeat every " + interval / SECOND + " s on this Wi-Fi");
        // The connection may have been quiet for a while, e.g. with battery saver on. If it is
        // already lost this finds out within a minute instead of four.
        sendHeartbeat();
        mSocketBeforeStart = mHeartbeatSocket;
        scheduleHeartbeat();
    }

    private void stop() {
        if (!mRunning) return;
        mRunning = false;
        mRunningInterval = 0;
        mSocketBeforeStart = 0;
        mAlarmManager.cancel(mHeartbeatAlarm);
        Slog.i(TAG, "Heartbeats stopped");
    }

    private void onOurAlarm() {
        if (!mRunning) return;
        final long interval = mRunningInterval;
        update();
        // A changed interval has already sent one and set the alarm.
        if (!mRunning || mRunningInterval != interval) return;
        sendHeartbeat();
        scheduleHeartbeat();
    }

    /** Exact alarms of the system also go off in Doze. */
    private void scheduleHeartbeat() {
        mAlarmManager.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + mRunningInterval, TAG, mHeartbeatAlarm, mHandler);
    }

    private void sendHeartbeat() {
        mHeartbeatWakeLock.acquire(HEARTBEAT_WAKELOCK);
        mHeartbeatAt = SystemClock.elapsedRealtime();
        mHeartbeatSocket = findPushSocket();
        mContext.sendBroadcastAsUser(new Intent(ACTION_MCS_HEARTBEAT)
                .setPackage(PACKAGE_GMS)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND), UserHandle.SYSTEM);
    }

    // ==================== Saved state ====================

    private static AtomicFile stateFile() {
        return new AtomicFile(new File(Environment.getDataSystemDirectory(), STATE_FILE));
    }

    private void load() {
        final AtomicFile file = stateFile();
        if (!file.exists()) return;
        try {
            final JSONObject root =
                    new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
            for (Iterator<String> keys = root.keys(); keys.hasNext(); ) {
                final String key = keys.next();
                final JSONObject json = root.getJSONObject(key);
                final WifiEntry entry = new WifiEntry();
                final long interval = json.optLong("interval");
                if (interval > 0) {
                    entry.interval =
                            interval <= INTERVAL_SHORT ? INTERVAL_SHORT : INTERVAL_NORMAL;
                }
                entry.checkAt = json.optLong("checkAt");
                entry.probationUntil = Math.max(0, json.optLong("probationUntil"));
                entry.pausedUntil = Math.min(json.optLong("pausedUntil"),
                        System.currentTimeMillis() + PAUSE_AFTER_FAILURE);
                mWifis.put(key, entry);
            }
        } catch (IOException | JSONException e) {
            // Learned again within minutes.
            Slog.w(TAG, "Starting without saved networks", e);
            mWifis.clear();
        }
    }

    private void save(long wall) {
        final AtomicFile file = stateFile();
        FileOutputStream out = null;
        try {
            final JSONObject root = new JSONObject();
            for (Map.Entry<String, WifiEntry> e : mWifis.entrySet()) {
                final WifiEntry entry = e.getValue();
                if (!entry.isWorthSaving(wall)) continue;
                root.put(e.getKey(), new JSONObject()
                        .put("interval", entry.interval)
                        .put("checkAt", entry.checkAt)
                        .put("probationUntil", entry.probationUntil)
                        .put("pausedUntil", entry.pausedUntil));
            }
            out = file.startWrite();
            out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException | JSONException e) {
            Slog.w(TAG, "Cannot save networks", e);
            file.failWrite(out);
        }
    }

    // ==================== The push connection ====================

    private static final int AF_NETLINK = 16;
    private static final int NETLINK_SOCK_DIAG = 4;
    private static final short SOCK_DIAG_BY_FAMILY = 20;
    private static final short NLM_F_REQUEST_DUMP = 0x301;
    private static final short NLMSG_ERROR = 2;
    private static final short NLMSG_DONE = 3;
    private static final int NLMSG_HEADER = 16;
    private static final int TCP_ESTABLISHED = 1;
    /** struct inet_diag_req_v2 */
    private static final int REQUEST_SIZE = 56;
    /** struct inet_diag_msg */
    private static final int REPLY_SIZE = 72;

    /**
     * Returns the kernel's cookie of the push connection on the current network, which no other
     * connection ever has, or 0 when there is none.
     */
    private long findPushSocket() {
        final long socket = findPushSocket(OsConstants.AF_INET6);
        return socket != 0 ? socket : findPushSocket(OsConstants.AF_INET);
    }

    private long findPushSocket(int family) {
        FileDescriptor fd = null;
        try {
            fd = Os.socket(AF_NETLINK, OsConstants.SOCK_RAW, NETLINK_SOCK_DIAG);
            Os.setsockoptTimeval(fd, OsConstants.SOL_SOCKET, OsConstants.SO_RCVTIMEO,
                    StructTimeval.fromMillis(500));

            final ByteBuffer request = ByteBuffer.allocate(NLMSG_HEADER + REQUEST_SIZE)
                    .order(ByteOrder.nativeOrder());
            request.putInt(request.capacity());
            request.putShort(SOCK_DIAG_BY_FAMILY);
            request.putShort(NLM_F_REQUEST_DUMP);
            request.putInt(1);
            request.putInt(0);
            request.put((byte) family);
            request.put((byte) OsConstants.IPPROTO_TCP);
            request.putShort((short) 0);
            request.putInt(1 << TCP_ESTABLISHED);
            // The rest names a single connection, and stays empty for all of them.
            request.position(0);
            Os.write(fd, request);

            final ByteBuffer reply = ByteBuffer.allocate(32 * 1024);
            while (true) {
                reply.clear();
                final int read = Os.read(fd, reply);
                if (read <= 0) return 0;
                int message = 0;
                while (message + NLMSG_HEADER <= read) {
                    reply.order(ByteOrder.nativeOrder());
                    final int length = reply.getInt(message);
                    final short type = reply.getShort(message + 4);
                    if (type == NLMSG_DONE || type == NLMSG_ERROR || length < NLMSG_HEADER) {
                        return 0;
                    }
                    final int body = message + NLMSG_HEADER;
                    if (length >= NLMSG_HEADER + REPLY_SIZE && body + REPLY_SIZE <= read
                            && isPushSocket(reply, body)) {
                        return reply.order(ByteOrder.nativeOrder()).getLong(body + 44);
                    }
                    message += (length + 3) & ~3;
                }
            }
        } catch (ErrnoException | IOException e) {
            Slog.w(TAG, "Cannot look for the push connection", e);
            return 0;
        } finally {
            if (fd != null) {
                try {
                    Os.close(fd);
                } catch (ErrnoException e) {
                    // Nothing left to do.
                }
            }
        }
    }

    private boolean isPushSocket(ByteBuffer reply, int body) throws UnknownHostException {
        if (reply.getInt(body + 64) != mGmsUid) return false;
        final int port = reply.order(ByteOrder.BIG_ENDIAN).getShort(body + 6) & 0xffff;
        if (port < PUSH_PORT_FIRST || port > PUSH_PORT_LAST) return false;
        // An IPv4 address in an IPv6 socket becomes an Inet4Address here.
        final byte[] local = new byte[reply.get(body) == OsConstants.AF_INET ? 4 : 16];
        for (int i = 0; i < local.length; i++) {
            local[i] = reply.get(body + 8 + i);
        }
        return mLocalAddresses.contains(InetAddress.getByAddress(local));
    }
}
