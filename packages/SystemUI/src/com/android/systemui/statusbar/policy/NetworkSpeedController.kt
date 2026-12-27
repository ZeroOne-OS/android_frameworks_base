/*
 * SPDX-FileCopyrightText: AxionOS Project
 * SPDX-FileCopyrightText: crDroid Android Project
 * SPDX-FileCopyrightText: TheParasiteProject
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.statusbar.policy

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import com.android.keyguard.KeyguardUpdateMonitor
import com.android.keyguard.KeyguardUpdateMonitorCallback
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.statusbar.phone.StatusBarIconControllerImplEx
import com.android.systemui.statusbar.policy.networkspeed.NetworkSpeedIconState
import com.android.systemui.util.settings.SecureSettings
import com.android.systemui.util.settings.SettingsProxyExt.observerFlow
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet
import javax.inject.Inject
import kotlin.math.max
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.zeroone.support.speed.SpeedLook
import org.zeroone.support.speed.SpeedSample
import org.zeroone.support.speed.SpeedTraffic

@SysUISingleton
class NetworkSpeedController @Inject constructor(
    private val context: Context,
    private val connectivityManager: ConnectivityManager,
    private val secureSettings: SecureSettings,
    private val keyguardUpdateMonitor: KeyguardUpdateMonitor,
    private val iconControllerEx: StatusBarIconControllerImplEx,
    @Background private val bgDispatcher: CoroutineDispatcher,
    @Main private val mainDispatcher: CoroutineDispatcher,
) : CoreStartable {

    @Volatile private var isSwitchOn = false
    @Volatile private var isConnected = false
    @Volatile private var thresholdBytes = DEFAULT_THRESHOLD_KB * KB
    @Volatile private var look = SpeedLook()

    /** Nobody can see the indicator while the phone is asleep, so nothing is counted then. */
    @Volatile private var isAwake = true

    /** The counters are too old to compare with: the next ones only start a new measurement. */
    @Volatile private var startOver = true

    // Only with [counting] held
    private val counting = Mutex()
    private var lastTime = 0L
    private var last = Counters(0L, 0L)
    private val history = ArrayDeque<SpeedSample>()

    private val internetNetworks = CopyOnWriteArraySet<Network>()

    private val scope = CoroutineScope(bgDispatcher + SupervisorJob())
    private var speedUpdateJob: Job? = null

    private val _iconState = MutableStateFlow<NetworkSpeedIconState?>(null)
    val iconState: StateFlow<NetworkSpeedIconState?> = _iconState.asStateFlow()

    private val networkRequest = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .build()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updateNetwork(network, connectivityManager.getNetworkCapabilities(network))
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            updateNetwork(network, caps)
        }

        override fun onLost(network: Network) {
            internetNetworks.remove(network)
            updateConnectionState(internetNetworks.isNotEmpty())
        }
    }

    override fun start() {
        isAwake = context.getSystemService(PowerManager::class.java)?.isInteractive != false
        connectivityManager.registerNetworkCallback(networkRequest, networkCallback)
        connectivityManager.activeNetwork?.let { network ->
            updateNetwork(network, connectivityManager.getNetworkCapabilities(network))
        }

        scope.launch {
            migrateHideList()
            detachFromTunerHideList()
            secureSettings
                .observerFlow(
                    Settings.Secure.STATUS_BAR_SHOW_NETWORK_SPEED,
                    Settings.Secure.STATUS_BAR_NETWORK_SPEED_THRESHOLD,
                    *SpeedLook.KEYS,
                )
                .onStart { emit(Unit) }
                .map { readConfig() }
                .distinctUntilChanged()
                .flowOn(bgDispatcher)
                .collect { applyConfig(it) }
        }

        keyguardUpdateMonitor.registerCallback(
            object : KeyguardUpdateMonitorCallback() {
                override fun onUserSwitchComplete(newUserId: Int) {
                    applyConfig(readConfig())
                }

                override fun onStartedWakingUp() {
                    isAwake = true
                    startOver = true
                    restartSpeedUpdates()
                }

                override fun onFinishedGoingToSleep(why: Int) {
                    isAwake = false
                    speedUpdateJob?.cancel()
                }
            }
        )
    }

    /**
     * Older builds hid this slot by default. Opening any other status-bar tuner switch then
     * persisted that hide list, so later removing it from config would not unhide existing
     * devices. Strip that accidental hide once before [detachFromTunerHideList] treats a
     * remaining entry as an explicit off.
     */
    private fun migrateHideList() {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(MIGRATION_PREF, false)) return
        val hideListStr = secureSettings.getString(ICON_HIDE_LIST)
        if (hideListStr != null) {
            val hideList = hideListStr.split(",").filter { it.isNotEmpty() }.toMutableList()
            if (hideList.remove(SLOT_NETWORK_SPEED)) {
                secureSettings.putString(ICON_HIDE_LIST, hideList.joinToString(","))
            }
        }
        prefs.edit().putBoolean(MIGRATION_PREF, true).apply()
    }

    /**
     * The tuner switch stored visibility in [ICON_HIDE_LIST]. ZeroOne Hub now owns that
     * switch, so a leftover hide is copied into [Settings.Secure.STATUS_BAR_SHOW_NETWORK_SPEED]
     * once and the slot is dropped from the list. Later list changes do not override a setting
     * that has already been written.
     */
    private fun detachFromTunerHideList() {
        val hideListStr = secureSettings.getString(ICON_HIDE_LIST) ?: return
        val hideList = hideListStr.split(",").filter { it.isNotEmpty() }.toMutableList()
        if (!hideList.remove(SLOT_NETWORK_SPEED)) return
        secureSettings.putString(ICON_HIDE_LIST, hideList.joinToString(","))
        if (secureSettings.getString(Settings.Secure.STATUS_BAR_SHOW_NETWORK_SPEED) == null) {
            secureSettings.putInt(Settings.Secure.STATUS_BAR_SHOW_NETWORK_SPEED, 0)
        }
    }

    private fun readConfig(): IndicatorConfig {
        val enabled = secureSettings.getInt(
            Settings.Secure.STATUS_BAR_SHOW_NETWORK_SPEED, 1) != 0
        val thresholdKb = secureSettings.getInt(
            Settings.Secure.STATUS_BAR_NETWORK_SPEED_THRESHOLD, DEFAULT_THRESHOLD_KB)
            .coerceAtLeast(0)
        return IndicatorConfig(
            enabled,
            thresholdKb,
            SpeedLook.read { name, default -> secureSettings.getInt(name, default) },
        )
    }

    private fun applyConfig(config: IndicatorConfig) {
        if (isSwitchOn != config.enabled) startOver = true
        isSwitchOn = config.enabled
        thresholdBytes = config.thresholdKb * KB
        look = config.look
        restartSpeedUpdates()
    }

    private fun hasInternet(caps: NetworkCapabilities?): Boolean {
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun updateNetwork(network: Network, caps: NetworkCapabilities?) {
        if (hasInternet(caps)) {
            internetNetworks.add(network)
        } else {
            internetNetworks.remove(network)
        }
        updateConnectionState(internetNetworks.isNotEmpty())
    }

    private fun updateConnectionState(connected: Boolean) {
        // Networks report every change of their signal here
        if (connected == isConnected) return
        isConnected = connected
        restartSpeedUpdates()
    }

    private fun restartSpeedUpdates() {
        speedUpdateJob?.cancel()
        if (!isAwake) return
        if (isConnected && isSwitchOn) {
            speedUpdateJob = scope.launch {
                while (isActive) {
                    val first = startOver
                    updateNetworkSpeed()
                    // The first number comes soon, however long the next ones take
                    delay(if (first) REFRESH_INTERVAL_MS else look.interval * REFRESH_INTERVAL_MS)
                }
            }
        } else {
            scope.launch {
                updateNetworkSpeed()
            }
        }
    }

    private suspend fun updateNetworkSpeed() = counting.withLock {
        val now = SystemClock.elapsedRealtime()
        val counters = readCounters()
        if (startOver) {
            startOver = false
            lastTime = 0L
            history.clear()
        }
        if (lastTime == 0L) {
            lastTime = now
            last = counters
        }
        // Sooner than that when only the look has changed; then the last number stays
        val elapsed = now - lastTime
        if (elapsed >= SHORTEST_MEASUREMENT_MS) {
            history.addLast(
                SpeedSample(rate(last.rx, counters.rx, elapsed), rate(last.tx, counters.tx, elapsed))
            )
            while (history.size > SpeedTraffic.HISTORY) history.removeFirst()
            lastTime = now
            last = counters
        }
        // Nothing to compare with yet; what is shown can stay until there is
        if (isConnected && isSwitchOn && history.isEmpty()) return@withLock
        val traffic = SpeedTraffic(history.toList())
        val look = look
        val iconState =
            NetworkSpeedIconState(traffic, look, shouldShow(look.shown(traffic.now)))
        withContext(mainDispatcher) {
            _iconState.value = iconState.copy()
            iconControllerEx.setNetworkSpeedIcon(SLOT_NETWORK_SPEED, iconState)
        }
    }

    private fun rate(before: Long, after: Long, elapsedMs: Long): Long =
        if (before > 0L && after > before) (after - before) * 1000 / elapsedMs else 0L

    private fun readCounters(): Counters {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        if (rx > 0 || tx > 0) return Counters(max(rx, 0L), max(tx, 0L))
        return Counters(readIfaceBytes("rx_bytes"), readIfaceBytes("tx_bytes"))
    }

    private fun readIfaceBytes(counter: String): Long =
        runCatching {
            File("/sys/class/net").listFiles().orEmpty()
                .filter { it.name != "lo" }
                .sumOf { File(it, "statistics/$counter").readText().trim().toLongOrNull() ?: 0L }
        }.getOrDefault(0L)

    /** [speed] is what the indicator shows, in bytes a second. */
    private fun shouldShow(speed: Long): Boolean {
        if (!isConnected || !isSwitchOn) return false
        if (thresholdBytes <= 0L) return true
        return speed > thresholdBytes
    }

    fun isSwitchOn(): Boolean = isSwitchOn

    private data class IndicatorConfig(val enabled: Boolean, val thresholdKb: Int, val look: SpeedLook)

    private data class Counters(val rx: Long, val tx: Long)

    companion object {
        const val SLOT_NETWORK_SPEED = "network_speed"
        const val ICON_HIDE_LIST = "icon_blacklist"
        const val REFRESH_INTERVAL_MS = 1000L
        const val DEFAULT_THRESHOLD_KB = 1
        private const val SHORTEST_MEASUREMENT_MS = 500L
        private const val KB = 1024L
        private const val PREFS_NAME = "network_speed"
        private const val MIGRATION_PREF = "unhidden"
    }
}
