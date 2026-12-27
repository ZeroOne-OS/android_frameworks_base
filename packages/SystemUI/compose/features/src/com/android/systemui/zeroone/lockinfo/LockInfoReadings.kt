/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone.lockinfo

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.zeroone.support.lockinfo.LockInfoItem
import org.zeroone.support.lockinfo.LockInfoValue

/** The speeds change all the time; more often than this is only restless and costs battery. */
private const val SPEED_INTERVAL_MS = 2000L

/** What was measured last. A value nobody could read stays null and is not shown. */
internal data class LockInfoReadings(
    private val battery: Battery? = null,
    private val volume: Volume? = null,
    private val speeds: Speeds = Speeds(),
) {
    data class Battery(val percent: Int, val isCharging: Boolean, val tenths: Int?)

    data class Volume(val step: Int, val steps: Int)

    data class Speeds(val cpuKhz: Int? = null, val gpuMhz: Int? = null)

    val percent: Int
        get() = battery?.percent ?: 0

    fun value(item: LockInfoItem, fahrenheit: Boolean): LockInfoValue? =
        when (item) {
            LockInfoItem.BATTERY -> battery?.let { LockInfoValue.battery(it.percent, it.isCharging) }
            LockInfoItem.VOLUME -> volume?.let { LockInfoValue.volume(it.step, it.steps) }
            LockInfoItem.CPU -> speeds.cpuKhz?.let { LockInfoValue.cpu(it, SpeedFiles.maxCpuKhz) }
            LockInfoItem.GPU -> speeds.gpuMhz?.let { LockInfoValue.gpu(it, SpeedFiles.maxGpuMhz) }
            LockInfoItem.TEMPERATURE ->
                battery?.tenths?.let { LockInfoValue.temperature(it, fahrenheit) }
        }
}

/**
 * Measures only what is shown and only while it is shown. While dozing nothing is measured, and what
 * the battery reports by itself is passed on once a minute, together with the clock.
 */
@Composable
internal fun rememberLockInfoReadings(
    items: List<LockInfoItem>,
    isDozing: Boolean,
): LockInfoReadings {
    val context = LocalContext.current

    val latest = remember(context) { mutableStateOf<LockInfoReadings.Battery?>(null) }
    var battery by remember(context) { mutableStateOf<LockInfoReadings.Battery?>(null) }
    val dozing by rememberUpdatedState(isDozing)
    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(receiverContext: Context, intent: Intent) {
                    if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                        latest.value = readBattery(intent)
                    }
                    if (!dozing || battery == null || intent.action == Intent.ACTION_TIME_TICK) {
                        battery = latest.value
                    }
                }
            }
        val filter =
            IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply { addAction(Intent.ACTION_TIME_TICK) }
        runCatching { context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED) }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    LaunchedEffect(isDozing) { if (!isDozing) latest.value?.let { battery = it } }

    var volume by remember(context) { mutableStateOf<LockInfoReadings.Volume?>(null) }
    if (LockInfoItem.VOLUME in items) {
        val scope = rememberCoroutineScope()
        DisposableEffect(context) {
            val audio = context.getSystemService(AudioManager::class.java)
            fun read() {
                scope.launch { volume = withContext(Dispatchers.IO) { readVolume(audio) } }
            }
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(receiverContext: Context, intent: Intent) = read()
                }
            val filter =
                IntentFilter(AudioManager.VOLUME_CHANGED_ACTION).apply {
                    addAction(AudioManager.STREAM_MUTE_CHANGED_ACTION)
                    // Every output has a volume of its own
                    addAction(AudioManager.STREAM_DEVICES_CHANGED_ACTION)
                }
            runCatching {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            }
            read()
            onDispose { runCatching { context.unregisterReceiver(receiver) } }
        }
    }

    var speeds by remember { mutableStateOf(LockInfoReadings.Speeds()) }
    val wantsCpu = LockInfoItem.CPU in items
    val wantsGpu = LockInfoItem.GPU in items
    LaunchedEffect(context, wantsCpu, wantsGpu, isDozing) {
        if (isDozing || (!wantsCpu && !wantsGpu)) return@LaunchedEffect
        val power = context.getSystemService(PowerManager::class.java)
        while (true) {
            if (power?.isInteractive != false) {
                speeds =
                    withContext(Dispatchers.IO) {
                        LockInfoReadings.Speeds(
                            cpuKhz = if (wantsCpu) SpeedFiles.cpuKhz() else null,
                            gpuMhz = if (wantsGpu) SpeedFiles.gpuMhz() else null,
                        )
                    }
            }
            delay(SPEED_INTERVAL_MS)
        }
    }

    return LockInfoReadings(battery, volume, speeds)
}

private fun readBattery(intent: Intent): LockInfoReadings.Battery {
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
    val tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
    return LockInfoReadings.Battery(
        percent = (level * 100 / scale).coerceIn(0, 100),
        isCharging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0,
        tenths = tenths.takeIf { it != Int.MIN_VALUE },
    )
}

private fun readVolume(audio: AudioManager?): LockInfoReadings.Volume? =
    runCatching {
            audio?.let {
                LockInfoReadings.Volume(
                    step = it.getStreamVolume(AudioManager.STREAM_MUSIC),
                    steps = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                )
            }
        }
        .getOrNull()

/** The kernel's files with the speeds of the processor and, on Qualcomm chips, of the graphics. */
private object SpeedFiles {
    private const val CPU_POLICIES = "/sys/devices/system/cpu/cpufreq"
    private const val GPU_CLOCK = "/sys/class/kgsl/kgsl-3d0/gpuclk"
    private const val USUAL_GPU_MHZ = 1000

    private val policies: List<File> by lazy {
        runCatching { File(CPU_POLICIES).listFiles { file -> file.name.startsWith("policy") } }
            .getOrNull()
            ?.toList()
            .orEmpty()
    }

    val maxCpuKhz: Int by lazy {
        policies.mapNotNull { number(File(it, "cpuinfo_max_freq")) }.maxOrNull()?.toInt() ?: 0
    }

    /** The limit is in a file apps may not read, so it is the fastest that was seen. */
    @Volatile
    var maxGpuMhz: Int = USUAL_GPU_MHZ
        private set

    /** Another chip, or not allowed: do not ask again every two seconds. */
    @Volatile private var hasGpu = true

    /** The speed of the fastest cores running now. */
    fun cpuKhz(): Int? {
        // Read here for the first time, and not while drawing
        if (maxCpuKhz <= 0) return null
        return policies.mapNotNull { number(File(it, "scaling_cur_freq")) }.maxOrNull()?.toInt()
    }

    fun gpuMhz(): Int? {
        if (!hasGpu) return null
        val hertz = number(File(GPU_CLOCK))
        if (hertz == null) {
            hasGpu = false
            return null
        }
        val mhz = (hertz / 1_000_000).toInt()
        maxGpuMhz = max(maxGpuMhz, mhz)
        return mhz
    }

    private fun number(file: File): Long? =
        runCatching { file.readText().trim().toLong() }.getOrNull()
}

/** The last answer, so the colors are right from the first frame the next time. */
@Volatile private var lastDarkInk = false

/** True when the wallpaper of the lock screen is so light that dark text is needed on it. */
@Composable
internal fun rememberDarkInk(): State<Boolean> {
    val context = LocalContext.current
    return produceState(lastDarkInk, context) {
        val manager = WallpaperManager.getInstance(context)
        fun read() {
            launch(Dispatchers.IO) {
                val hints =
                    runCatching { manager.getWallpaperColors(WallpaperManager.FLAG_LOCK) }
                        .getOrNull()
                        ?.colorHints ?: 0
                val isLight = (hints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
                lastDarkInk = isLight
                value = isLight
            }
        }
        val listener = WallpaperManager.OnColorsChangedListener { _, _ -> read() }
        runCatching {
            manager.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
        }
        read()
        awaitDispose { runCatching { manager.removeOnColorsChangedListener(listener) } }
    }
}
