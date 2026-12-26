/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone.lockstudio

import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object LockStudioKeys {
    const val SECURE_CONFIG = "zeroone_lock_studio_config"
    const val SECURE_MASK_REV = "zeroone_lock_studio_mask_rev"
    const val NATIVE_CLOCK_ID = "ZEROONE_LOCK_STUDIO"
    const val DATA_DIR = "/data/misc/zeroone_lockstudio"
    const val SUBJECT_PNG = "depth_subject.png"
    const val BG_PNG = "depth_bg.png"

    const val LAYOUT_STACKED = 0
    const val LAYOUT_HORIZONTAL = 1
    const val LAYOUT_GIANT_BLEED = 2
    const val LAYOUT_DIAGONAL = 3
    const val LAYOUT_EDITORIAL = 4
    const val LAYOUT_ASYMMETRIC = 5
    const val LAYOUT_VERTICAL = 6
    const val LAYOUT_MINIMAL_PILL = 7
    const val LAYOUT_SPLIT_BAR = 8
    const val LAYOUT_ANALOG_HYBRID = 9
    const val LAYOUT_DOT_MATRIX = 10
    const val LAYOUT_WORD_CLOCK = 11
    const val LAYOUT_MAGAZINE_FRAME = 12
    const val LAYOUT_ORBIT_RINGS = 13

    const val FONT_SANS = 0
    const val FONT_SERIF = 1
    const val FONT_CONDENSED = 2
    const val FONT_MONO = 3
    const val FONT_GEOMETRIC = 4
    const val FONT_SLAB = 5
    const val FONT_CURSIVE = 6

    const val MATERIAL_SOLID = 0
    const val MATERIAL_LIQUID_GLASS = 1
    const val MATERIAL_GYRO_METALLIC = 2
    const val MATERIAL_IRIDESCENT = 3
    const val MATERIAL_HOLLOW = 4
    const val MATERIAL_NEON = 5
    const val MATERIAL_DUOTONE = 6
    const val MATERIAL_GRADIENT = 7
    const val MATERIAL_LIQUID_CHROME = 8
    const val MATERIAL_AURORA_SILK = 9
    const val MATERIAL_FROSTED_GLASS = 10

    const val BACKDROP_ORIGINAL = 0
    const val BACKDROP_COLOR_POP_BW = 1
    const val BACKDROP_CINEMA = 2
    const val BACKDROP_POSTER = 3
    const val BACKDROP_MATTE_FRAME = 4

    const val AMBIENT_NONE = 0
    const val AMBIENT_BOKEH = 1
    const val AMBIENT_STARLIGHT = 2
    const val AMBIENT_AURORA = 3
    const val AMBIENT_RAIN = 4

    const val COLOR_ADAPTIVE = 0
    const val COLOR_WHITE = 1
    const val COLOR_CUSTOM = 2

    const val DATE_ABOVE = 0
    const val DATE_BELOW = 1
    const val DATE_EDITORIAL_HEADER = 2

    const val NOTIF_FADE_AND_COMPACT = 0
    const val NOTIF_FADE_DEPTH_ONLY = 1
    const val NOTIF_KEEP_DEPTH = 2
}

@Immutable
data class ZeroOneLockStudioConfig(
    val enabled: Boolean = false,
    val presetName: String = "Liquid Glass 0ne",
    // Layout & Typography
    val layout: Int = LockStudioKeys.LAYOUT_STACKED,
    val fontFamily: Int = LockStudioKeys.FONT_SANS,
    val fontWeight: Int = 700,
    val hourWeight: Int = -1,
    val scale: Float = 1.0f,
    val stretchX: Float = 1.0f,
    val slantDeg: Float = 0f,
    val letterSpacing: Float = 0f,
    val lineHeightScale: Float = 0.86f,
    val rotationDeg: Float = 0f,
    val offsetX: Float = 0f,
    val offsetY: Float = -0.14f,
    val alignment: Int = 0, // 0 center, 1 start, 2 end
    val use24h: Int = 0, // 0 system, 1 24h, 2 12h
    val showSeconds: Boolean = false,
    // Material & Colors
    val material: Int = LockStudioKeys.MATERIAL_LIQUID_GLASS,
    val colorMode: Int = LockStudioKeys.COLOR_ADAPTIVE,
    val primaryColor: Int = 0xFFFFFFFF.toInt(),
    val secondaryColor: Int = 0xFF7DD3FC.toInt(),
    val opacity: Float = 0.96f,
    val strokeWidth: Float = 3.5f,
    val shadowRadius: Float = 12f,
    val shadowOpacity: Float = 0.36f,
    val glassBlur: Float = 12f,
    val aodOutlineMorph: Boolean = true,
    // Date & Tagline
    val showDate: Boolean = true,
    val datePosition: Int = LockStudioKeys.DATE_ABOVE,
    val dateFormat: Int = 0,
    val tagline: String = "",
    // Depth & 3D Parallax
    val depthEnabled: Boolean = false,
    val depthWallpaperId: Int = -1,
    val depthScale: Float = 1.0f,
    val depthOffsetX: Float = 0f,
    val depthOffsetY: Float = 0f,
    val depthOpacity: Float = 1.0f,
    val depthFeatherPx: Float = 0f,
    val subjectCastShadow: Float = 0f,
    val bgDim: Float = 0f,
    val bgBlur: Float = 0f,
    val backdropStyle: Int = LockStudioKeys.BACKDROP_ORIGINAL,
    val ambientEffect: Int = LockStudioKeys.AMBIENT_NONE,
    val parallaxStrength: Float = 0.45f,
    val notifBehavior: Int = LockStudioKeys.NOTIF_FADE_AND_COMPACT,
) {
    companion object {
        private const val TAG = "ZeroOneLockStudio"

        fun fromJson(raw: String?): ZeroOneLockStudioConfig {
            if (raw.isNullOrBlank()) return ZeroOneLockStudioConfig()
            return runCatching {
                val j = JSONObject(raw)
                ZeroOneLockStudioConfig(
                    enabled = j.optBoolean("enabled", false),
                    presetName = j.optString("presetName", "Custom"),
                    layout = j.optInt("layout", LockStudioKeys.LAYOUT_STACKED).coerceIn(0, 13),
                    fontFamily = j.optInt("fontFamily", LockStudioKeys.FONT_SANS).coerceIn(0, 6),
                    fontWeight = j.optInt("fontWeight", 700).coerceIn(100, 900),
                    hourWeight = j.optInt("hourWeight", -1).let { if (it < 0) -1 else it.coerceIn(100, 900) },
                    scale = j.optDouble("scale", 1.0).toFloat().coerceIn(0.45f, 2.2f),
                    stretchX = j.optDouble("stretchX", 1.0).toFloat().coerceIn(0.65f, 1.45f),
                    slantDeg = j.optDouble("slantDeg", 0.0).toFloat().coerceIn(-18f, 18f),
                    letterSpacing = j.optDouble("letterSpacing", 0.0).toFloat().coerceIn(-8f, 24f),
                    lineHeightScale = j.optDouble("lineHeightScale", 0.86).toFloat().coerceIn(0.70f, 1.25f),
                    rotationDeg = j.optDouble("rotationDeg", 0.0).toFloat().coerceIn(-30f, 30f),
                    offsetX = j.optDouble("offsetX", 0.0).toFloat().coerceIn(-0.45f, 0.45f),
                    offsetY = j.optDouble("offsetY", -0.14).toFloat().coerceIn(-0.42f, 0.42f),
                    alignment = j.optInt("alignment", 0).coerceIn(0, 2),
                    use24h = j.optInt("use24h", 0).coerceIn(0, 2),
                    showSeconds = j.optBoolean("showSeconds", false),
                    material = j.optInt("material", LockStudioKeys.MATERIAL_LIQUID_GLASS).coerceIn(0, 10),
                    colorMode = j.optInt("colorMode", LockStudioKeys.COLOR_ADAPTIVE).coerceIn(0, 2),
                    primaryColor = j.optInt("primaryColor", 0xFFFFFFFF.toInt()),
                    secondaryColor = j.optInt("secondaryColor", 0xFF7DD3FC.toInt()),
                    opacity = j.optDouble("opacity", 0.96).toFloat().coerceIn(0.20f, 1.0f),
                    strokeWidth = j.optDouble("strokeWidth", 3.5).toFloat().coerceIn(1.0f, 12.0f),
                    shadowRadius = j.optDouble("shadowRadius", 12.0).toFloat().coerceIn(0f, 36f),
                    shadowOpacity = j.optDouble("shadowOpacity", 0.36).toFloat().coerceIn(0f, 0.95f),
                    glassBlur = j.optDouble("glassBlur", 12.0).toFloat().coerceIn(0f, 24f),
                    aodOutlineMorph = j.optBoolean("aodOutlineMorph", true),
                    showDate = j.optBoolean("showDate", true),
                    datePosition = j.optInt("datePosition", LockStudioKeys.DATE_ABOVE).coerceIn(0, 2),
                    dateFormat = j.optInt("dateFormat", 0).coerceIn(0, 3),
                    tagline = j.optString("tagline", "").take(48),
                    depthEnabled = j.optBoolean("depthEnabled", false),
                    depthWallpaperId = j.optInt("depthWallpaperId", -1),
                    depthScale = j.optDouble("depthScale", 1.0).toFloat().coerceIn(0.80f, 1.30f),
                    depthOffsetX = j.optDouble("depthOffsetX", 0.0).toFloat().coerceIn(-0.25f, 0.25f),
                    depthOffsetY = j.optDouble("depthOffsetY", 0.0).toFloat().coerceIn(-0.25f, 0.25f),
                    depthOpacity = j.optDouble("depthOpacity", 1.0).toFloat().coerceIn(0.25f, 1.0f),
                    depthFeatherPx = j.optDouble("depthFeatherPx", 0.0).toFloat().coerceIn(0f, 14f),
                    subjectCastShadow = j.optDouble("subjectCastShadow", 0.0).toFloat().coerceIn(0f, 1.0f),
                    bgDim = j.optDouble("bgDim", 0.0).toFloat().coerceIn(0f, 0.65f),
                    bgBlur = j.optDouble("bgBlur", 0.0).toFloat().coerceIn(0f, 24f),
                    backdropStyle = j.optInt("backdropStyle", LockStudioKeys.BACKDROP_ORIGINAL).coerceIn(0, 4),
                    ambientEffect = j.optInt("ambientEffect", LockStudioKeys.AMBIENT_NONE).coerceIn(0, 4),
                    parallaxStrength = j.optDouble("parallaxStrength", 0.45).toFloat().coerceIn(0f, 1.0f),
                    notifBehavior = j.optInt("notifBehavior", LockStudioKeys.NOTIF_FADE_AND_COMPACT).coerceIn(0, 2),
                )
            }.onFailure {
                Log.w(TAG, "Failed to parse LockStudio config JSON, using defaults", it)
            }.getOrDefault(ZeroOneLockStudioConfig())
        }

        fun readSelectedClockId(context: Context): String? {
            val raw = runCatching {
                Settings.Secure.getStringForUser(
                    context.contentResolver,
                    Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_FACE,
                    UserHandle.USER_CURRENT,
                )
            }.getOrNull()
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val id = JSONObject(raw).optString("clockId", "")
                id.ifBlank { null }
            }.getOrNull()
        }

        fun read(context: Context): ZeroOneLockStudioConfig {
            val raw = runCatching {
                Settings.Secure.getStringForUser(
                    context.contentResolver,
                    LockStudioKeys.SECURE_CONFIG,
                    UserHandle.USER_CURRENT,
                )
            }.getOrNull()
            val parsed = fromJson(raw)
            val activeClockId = readSelectedClockId(context)
            return when {
                activeClockId == LockStudioKeys.NATIVE_CLOCK_ID -> parsed.copy(enabled = true)
                activeClockId != null -> parsed.copy(enabled = false)
                parsed.enabled -> {
                    // One-time seamless migration for users upgrading with Lock Studio already enabled
                    runCatching {
                        Settings.Secure.putStringForUser(
                            context.contentResolver,
                            Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_FACE,
                            """{"clockId":"${LockStudioKeys.NATIVE_CLOCK_ID}"}""",
                            UserHandle.USER_CURRENT,
                        )
                    }
                    parsed
                }
                else -> parsed
            }
        }

        fun readMaskRev(context: Context): Int = runCatching {
            Settings.Secure.getIntForUser(
                context.contentResolver,
                LockStudioKeys.SECURE_MASK_REV,
                0,
                UserHandle.USER_CURRENT,
            )
        }.getOrDefault(0)
    }
}

@Immutable
data class LockStudioBitmaps(
    val subject: ImageBitmap? = null,
    val subjectRaw: Bitmap? = null,
    val background: ImageBitmap? = null,
)

@Immutable
data class GyroTilt(val x: Float = 0f, val y: Float = 0f)

@Composable
fun rememberZeroOneLockStudioConfig(): State<ZeroOneLockStudioConfig> {
    val context = LocalContext.current
    val state = remember(context) { mutableStateOf(ZeroOneLockStudioConfig.read(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                state.value = ZeroOneLockStudioConfig.read(context)
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(LockStudioKeys.SECURE_CONFIG),
                false,
                observer,
                UserHandle.USER_ALL,
            )
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_FACE),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
        // It may have changed between the first read and the registration.
        state.value = ZeroOneLockStudioConfig.read(context)
        onDispose {
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }
    return state
}

@Composable
fun rememberZeroOneLockStudioBitmaps(
    enabled: Boolean,
    depthEnabled: Boolean,
    needsBackdrop: Boolean = false,
    depthWallpaperId: Int = -1,
): LockStudioBitmaps {
    val context = LocalContext.current
    var rev by remember(context) { mutableIntStateOf(ZeroOneLockStudioConfig.readMaskRev(context)) }
    var wallpaperTick by remember(context) { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                rev = ZeroOneLockStudioConfig.readMaskRev(context)
            }
        }
        val wallpaperReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                wallpaperTick++
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(LockStudioKeys.SECURE_MASK_REV),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
        runCatching {
            context.registerReceiver(
                wallpaperReceiver,
                IntentFilter(Intent.ACTION_WALLPAPER_CHANGED),
                Context.RECEIVER_NOT_EXPORTED,
            )
        }
        onDispose {
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
            runCatching { context.unregisterReceiver(wallpaperReceiver) }
        }
    }

    var bitmaps by remember { mutableStateOf(LockStudioBitmaps()) }
    LaunchedEffect(enabled, depthEnabled, needsBackdrop, depthWallpaperId, rev, wallpaperTick) {
        if (!enabled || (!depthEnabled && !needsBackdrop)) {
            bitmaps = LockStudioBitmaps()
            return@LaunchedEffect
        }
        bitmaps = withContext(Dispatchers.IO) {
            val dm = context.resources.displayMetrics
            val nativeMaxDim = maxOf(dm.widthPixels, dm.heightPixels).coerceIn(2400, 3200)
            val currentWpId = getCurrentLockWallpaperId(context)
            val cutoutMatchesWallpaper =
                depthWallpaperId <= 0 || currentWpId <= 0 || currentWpId == depthWallpaperId
            val subjectBmp = if (depthEnabled && cutoutMatchesWallpaper) {
                decodeSafeBitmap(File(LockStudioKeys.DATA_DIR, LockStudioKeys.SUBJECT_PNG), nativeMaxDim)
            } else {
                null
            }
            val bgBmp = if (depthEnabled || needsBackdrop) {
                // Always prefer the live system lockscreen wallpaper when the user changed it
                // in Wallpaper & Style, falling back to saved depth_bg.png when matched.
                val savedBg = if (cutoutMatchesWallpaper) {
                    decodeSafeBitmap(File(LockStudioKeys.DATA_DIR, LockStudioKeys.BG_PNG), nativeMaxDim)
                } else {
                    null
                }
                savedBg ?: decodeWallpaperFallback(context, nativeMaxDim)
            } else {
                null
            }
            LockStudioBitmaps(
                subject = subjectBmp?.asImageBitmap(),
                subjectRaw = subjectBmp,
                background = bgBmp?.asImageBitmap(),
            )
        }
    }
    return bitmaps
}

private fun getCurrentLockWallpaperId(context: Context): Int {
    val wm = context.getSystemService(WallpaperManager::class.java) ?: return -1
    val lockId = runCatching { wm.getWallpaperId(WallpaperManager.FLAG_LOCK) }.getOrDefault(-1)
    if (lockId > 0) return lockId
    return runCatching { wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(-1)
}

private fun decodeWallpaperFallback(context: Context, maxDim: Int): Bitmap? {
    val wm = context.getSystemService(WallpaperManager::class.java) ?: return null
    for (flag in intArrayOf(WallpaperManager.FLAG_LOCK, WallpaperManager.FLAG_SYSTEM)) {
        val bmp = runCatching {
            wm.getWallpaperFile(flag)?.use { pfd ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@use null
                var sample = 1
                while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, opts)
            }
        }.getOrNull()
        if (bmp != null) return bmp
    }
    return null
}

private fun decodeSafeBitmap(file: File, maxDim: Int): Bitmap? {
    if (!file.isFile || file.length() <= 0L) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    }.getOrNull()
}

/**
 * Low-pass filtered device tilt in [-1f, 1f] driven by TYPE_GAME_ROTATION_VECTOR (or TYPE_GRAVITY).
 * Only registers a sensor listener while [active] is true, ensuring zero idle/AOD battery drain.
 */
@Composable
fun rememberGyroTilt(active: Boolean): GyroTilt {
    val context = LocalContext.current
    var tiltX by remember { mutableFloatStateOf(0f) }
    var tiltY by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context, active) {
        if (!active) {
            tiltX = 0f
            tiltY = 0f
            return@DisposableEffect onDispose {}
        }
        val sm = context.getSystemService(SensorManager::class.java)
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sm == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }
        var smoothX = 0f
        var smoothY = 0f
        var refX = 0f
        var refY = 0f
        var initialized = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val gx = (event.values[0] / 9.81f).coerceIn(-1f, 1f)
                val gy = (event.values[1] / 9.81f).coerceIn(-1f, 1f)
                if (!initialized) {
                    refX = gx
                    refY = gy
                    initialized = true
                } else {
                    // Gently adapt baseline so holding the phone at any comfortable angle stays centered
                    refX += (gx - refX) * 0.012f
                    refY += (gy - refY) * 0.012f
                }
                val dx = ((gx - refX) * 2.2f).coerceIn(-1f, 1f)
                val dy = ((gy - refY) * 2.2f).coerceIn(-1f, 1f)
                smoothX += (dx - smoothX) * 0.16f
                smoothY += (dy - smoothY) * 0.16f
                tiltX = smoothX
                tiltY = smoothY
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        runCatching {
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            runCatching { sm.unregisterListener(listener) }
        }
    }
    return GyroTilt(tiltX, tiltY)
}
