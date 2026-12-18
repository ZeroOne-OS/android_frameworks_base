/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.shared.clocks.controller

import android.content.Context
import android.content.res.Resources
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.icu.util.TimeZone
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import com.android.systemui.customization.R
import com.android.systemui.customization.clocks.view.DefaultClockFaceLayout
import com.android.systemui.plugins.keyguard.VPointF
import com.android.systemui.plugins.keyguard.VRect
import com.android.systemui.plugins.keyguard.VRectF
import com.android.systemui.plugins.keyguard.data.model.AlarmData
import com.android.systemui.plugins.keyguard.data.model.WeatherData
import com.android.systemui.plugins.keyguard.data.model.ZenData
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAnimations
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAxisStyle
import com.android.systemui.plugins.keyguard.ui.clocks.ClockConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockController
import com.android.systemui.plugins.keyguard.ui.clocks.ClockEventListeners
import com.android.systemui.plugins.keyguard.ui.clocks.ClockEvents
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceController
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceEvents
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFaceLayout
import com.android.systemui.plugins.keyguard.ui.clocks.ClockPositionAnimationArgs
import com.android.systemui.plugins.keyguard.ui.clocks.ClockSettings
import com.android.systemui.plugins.keyguard.ui.clocks.ClockViewIds
import com.android.systemui.plugins.keyguard.ui.clocks.ThemeConfig
import com.android.systemui.plugins.keyguard.ui.clocks.TimeFormatKind
import com.android.systemui.shared.clocks.ZEROONE_LOCK_STUDIO_CLOCK_ID
import java.io.PrintWriter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan
import org.json.JSONObject

/**
 * Native AOSP ClockController for ZeroOne Lock Studio.
 *
 * Registered in DefaultClockProvider so the exact user-crafted Lock Studio clock renders natively:
 *   - Inside SystemUI's LockscreenElementKeys.Clock.Large & Clock.Small (with native burnInAware,
 *     nonAuthUI, SceneContainer transitions, Smartspace, MediaCarousel, and Notification layout)
 *   - Live inside ThemePicker (Wallpaper & Style) lockscreen preview and clock picker carousel
 */
class ZeroOneLockStudioClockController(
    private val context: Context,
    private val resources: Resources,
    private val settings: ClockSettings,
) : ClockController {

    override val smallClock = ZeroOneLockStudioFaceController(context, settings, isLargeClock = false)
    override val largeClock = ZeroOneLockStudioFaceController(context, settings, isLargeClock = true)

    override val config: ClockConfig by lazy {
        ClockConfig(
            id = ZEROONE_LOCK_STUDIO_CLOCK_ID,
            name = resources.getString(R.string.clock_zeroone_lock_studio_name),
            description = resources.getString(R.string.clock_zeroone_lock_studio_description),
        )
    }

    override val events =
        object : ClockEvents {
            override fun onTimeZoneChanged(timeZone: TimeZone) {
                smallClock.onTimeZoneChanged(timeZone)
                largeClock.onTimeZoneChanged(timeZone)
            }

            override fun onTimeFormatChanged(formatKind: TimeFormatKind) {
                smallClock.onTimeFormatChanged(formatKind)
                largeClock.onTimeFormatChanged(formatKind)
            }

            override fun onLocaleChanged(locale: Locale) {
                smallClock.onLocaleChanged(locale)
                largeClock.onLocaleChanged(locale)
            }

            override fun onWeatherDataChanged(data: WeatherData) = Unit

            override fun onAlarmDataChanged(data: AlarmData) = Unit

            override fun onZenDataChanged(data: ZenData) = Unit
        }

    override val eventListeners = ClockEventListeners()

    override fun initialize(isDarkTheme: Boolean, dozeFraction: Float, foldFraction: Float) {
        smallClock.onBoundsChanged = {
            eventListeners.fire { onBoundsChanged(it, isLargeClock = false) }
        }
        smallClock.onMaxSizeChanged = {
            eventListeners.fire { onMaxSizeChanged(it, isLargeClock = false) }
        }
        largeClock.onBoundsChanged = {
            eventListeners.fire { onBoundsChanged(it, isLargeClock = true) }
        }
        largeClock.onMaxSizeChanged = {
            eventListeners.fire { onMaxSizeChanged(it, isLargeClock = true) }
        }
        smallClock.events.onThemeChanged(smallClock.theme.copy(isDarkTheme = isDarkTheme))
        smallClock.animations.doze(dozeFraction)
        smallClock.events.onTimeTick()

        largeClock.events.onThemeChanged(largeClock.theme.copy(isDarkTheme = isDarkTheme))
        largeClock.animations.doze(dozeFraction)
        largeClock.events.onTimeTick()
    }

    override fun dump(pw: PrintWriter) {
        pw.println("ZeroOneLockStudioClockController: large=${largeClock.clockView.specSummary()}")
    }
}

class ZeroOneLockStudioFaceController(
    context: Context,
    settings: ClockSettings,
    private val isLargeClock: Boolean,
) : ClockFaceController {

    val clockView = ZeroOneLockStudioClockView(context, isLargeClock).apply {
        id = if (isLargeClock) {
            ClockViewIds.LOCKSCREEN_CLOCK_VIEW_LARGE
        } else {
            ClockViewIds.LOCKSCREEN_CLOCK_VIEW_SMALL
        }
        layoutParams = FrameLayout.LayoutParams(
            MATCH_PARENT,
            if (isLargeClock) MATCH_PARENT else WRAP_CONTENT,
        ).apply {
            gravity = if (isLargeClock) Gravity.CENTER else Gravity.TOP or Gravity.CENTER_HORIZONTAL
        }
    }

    var onBoundsChanged: ((VRectF) -> Unit)?
        get() = clockView.onBoundsChanged
        set(value) { clockView.onBoundsChanged = value }

    var onMaxSizeChanged: ((VPointF) -> Unit)?
        get() = clockView.onMaxSizeChanged
        set(value) { clockView.onMaxSizeChanged = value }

    override val view: View
        get() = clockView

    override val layout: ClockFaceLayout = DefaultClockFaceLayout(clockView)

    override val config = ClockFaceConfig(hasCustomPositionUpdatedAnimation = false)

    override var theme = ThemeConfig(isDarkTheme = true, seedColor = settings.seedColor)

    override val events =
        object : ClockFaceEvents {
            override fun onTimeTick() {
                clockView.onTimeTick()
            }

            override fun onThemeChanged(theme: ThemeConfig) {
                this@ZeroOneLockStudioFaceController.theme = theme
                clockView.onThemeChanged(theme)
            }

            override fun onFontSettingChanged(fontSizePx: Float) {
                clockView.requestLayout()
                clockView.invalidate()
            }

            override fun onTargetRegionChanged(targetRegion: VRect) {
                clockView.requestLayout()
                clockView.invalidate()
            }

            override fun onSecondaryDisplayChanged(onSecondaryDisplay: Boolean) = Unit
        }

    override val animations =
        object : ClockAnimations {
            override fun enter() {
                clockView.refreshSpecIfChanged()
                clockView.invalidate()
            }

            override fun doze(fraction: Float) {
                clockView.setDozeFraction(fraction)
            }

            override fun fold(fraction: Float) = Unit

            override fun charge() = Unit

            override fun onPositionAnimated(anim: ClockPositionAnimationArgs) = Unit

            override fun onPickerCarouselSwiping(swipingFraction: Float) {
                clockView.invalidate()
            }

            override fun onFidgetTap(x: Float, y: Float) = Unit

            override fun onFontAxesChanged(style: ClockAxisStyle) = Unit
        }

    fun onTimeZoneChanged(timeZone: TimeZone) {
        clockView.onTimeZoneChanged(timeZone)
    }

    fun onTimeFormatChanged(formatKind: TimeFormatKind) {
        clockView.onTimeFormatChanged(formatKind)
    }

    fun onLocaleChanged(locale: Locale) {
        clockView.onLocaleChanged(locale)
    }
}

private data class StudioSpec(
    val presetName: String = "Liquid Glass 0ne",
    val layout: Int = 0,
    val fontFamily: Int = 0,
    val fontWeight: Int = 800,
    val hourWeight: Int = -1,
    val scale: Float = 1.08f,
    val stretchX: Float = 1.0f,
    val slantDeg: Float = 0f,
    val letterSpacing: Float = 0f,
    val lineHeightScale: Float = 0.84f,
    val rotationDeg: Float = 0f,
    val offsetX: Float = 0f,
    val offsetY: Float = -0.14f,
    val alignment: Int = 0,
    val use24h: Int = 0,
    val showSeconds: Boolean = false,
    val material: Int = 1,
    val colorMode: Int = 0,
    val primaryColor: Int = 0xFFFFFFFF.toInt(),
    val secondaryColor: Int = 0xFF7DD3FC.toInt(),
    val opacity: Float = 0.96f,
    val strokeWidth: Float = 3.5f,
    val shadowRadius: Float = 12f,
    val shadowOpacity: Float = 0.36f,
    val aodOutlineMorph: Boolean = true,
    val showDate: Boolean = true,
    val datePosition: Int = 0,
    val dateFormat: Int = 0,
    val tagline: String = "",
    val parallaxStrength: Float = 0.45f,
) {
    companion object {
        const val SECURE_KEY = "zeroone_lock_studio_config"

        fun readRaw(context: Context): String? = runCatching {
            Settings.Secure.getString(context.contentResolver, SECURE_KEY)
        }.getOrNull()

        fun read(context: Context): StudioSpec = parse(readRaw(context))

        fun parse(raw: String?): StudioSpec {
            if (raw.isNullOrBlank()) return StudioSpec()
            return runCatching {
                val j = JSONObject(raw)
                StudioSpec(
                    presetName = j.optString("presetName", "Custom"),
                    layout = j.optInt("layout", 0).coerceIn(0, 13),
                    fontFamily = j.optInt("fontFamily", 0).coerceIn(0, 6),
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
                    material = j.optInt("material", 1).coerceIn(0, 10),
                    colorMode = j.optInt("colorMode", 0).coerceIn(0, 2),
                    primaryColor = j.optInt("primaryColor", 0xFFFFFFFF.toInt()),
                    secondaryColor = j.optInt("secondaryColor", 0xFF7DD3FC.toInt()),
                    opacity = j.optDouble("opacity", 0.96).toFloat().coerceIn(0.20f, 1.0f),
                    strokeWidth = j.optDouble("strokeWidth", 3.5).toFloat().coerceIn(1.0f, 12.0f),
                    shadowRadius = j.optDouble("shadowRadius", 12.0).toFloat().coerceIn(0f, 36f),
                    shadowOpacity = j.optDouble("shadowOpacity", 0.36).toFloat().coerceIn(0f, 0.95f),
                    aodOutlineMorph = j.optBoolean("aodOutlineMorph", true),
                    showDate = j.optBoolean("showDate", true),
                    datePosition = j.optInt("datePosition", 0).coerceIn(0, 2),
                    dateFormat = j.optInt("dateFormat", 0).coerceIn(0, 3),
                    tagline = j.optString("tagline", "").take(48),
                    parallaxStrength = j.optDouble("parallaxStrength", 0.45).toFloat().coerceIn(0f, 1.0f),
                )
            }.getOrDefault(StudioSpec())
        }
    }
}

/**
 * Hardware-accelerated native View rendering the active ZeroOne Lock Studio clock with all
 * 14 layouts, 11 GPU AGSL shaders, gyro specular tilt, AOD outline morph, and native sizing.
 */
class ZeroOneLockStudioClockView(
    context: Context,
    private val isLargeClock: Boolean,
) : View(context) {

    private var lastRawConfig: String? = StudioSpec.readRaw(context)
    private var spec: StudioSpec = StudioSpec.parse(lastRawConfig)
    private var themeConfig: ThemeConfig = ThemeConfig(isDarkTheme = true, seedColor = null)
    private var dozeFraction: Float = 0f
    private var formatKindOverride: TimeFormatKind? = null
    private var customTimeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    private var currentLocale: Locale = Locale.getDefault()
    private var nowMs: Long = System.currentTimeMillis()
    private val animStartNs: Long = System.nanoTime()

    private var tiltX: Float = 0f
    private var tiltY: Float = 0f
    private var gyroRegistered = false
    private var sensorManager: SensorManager? = null
    private var gyroRefInit = false
    private var gyroRefX = 0f
    private var gyroRefY = 0f

    private val handler = Handler(Looper.getMainLooper())
    private val locBuf = IntArray(2)

    var onBoundsChanged: ((VRectF) -> Unit)? = null
    var onMaxSizeChanged: ((VPointF) -> Unit)? = null

    private val configObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            refreshSpecIfChanged()
        }
    }

    fun refreshSpecIfChanged() {
        val raw = StudioSpec.readRaw(context)
        if (raw == lastRawConfig) return
        lastRawConfig = raw
        spec = StudioSpec.parse(raw)
        updateSensorsAndTickers()
        requestLayout()
        invalidate()
    }

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val gx = (event.values[0] / 9.81f).coerceIn(-1f, 1f)
            val gy = (event.values[1] / 9.81f).coerceIn(-1f, 1f)
            if (!gyroRefInit) {
                gyroRefX = gx
                gyroRefY = gy
                gyroRefInit = true
            } else {
                gyroRefX += (gx - gyroRefX) * 0.012f
                gyroRefY += (gy - gyroRefY) * 0.012f
            }
            val dx = ((gx - gyroRefX) * 2.2f).coerceIn(-1f, 1f)
            val dy = ((gy - gyroRefY) * 2.2f).coerceIn(-1f, 1f)
            tiltX += (dx - tiltX) * 0.16f
            tiltY += (dy - tiltY) * 0.16f
            invalidate()
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val liveTicker = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow || dozeFraction >= 0.5f) return
            nowMs = System.currentTimeMillis()
            invalidate()
            val delayMs = if (spec.material == MATERIAL_AURORA_SILK) 33L else 1000L
            handler.postDelayed(this, delayMs)
        }
    }

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun specSummary(): String = "${spec.presetName} (layout=${spec.layout}, mat=${spec.material})"

    fun onTimeTick() {
        refreshSpecIfChanged()
        nowMs = System.currentTimeMillis()
        invalidate()
    }

    fun onThemeChanged(theme: ThemeConfig) {
        themeConfig = theme
        invalidate()
    }

    fun onTimeZoneChanged(timeZone: TimeZone) {
        customTimeZone = java.util.TimeZone.getTimeZone(timeZone.id)
        nowMs = System.currentTimeMillis()
        invalidate()
    }

    fun onTimeFormatChanged(formatKind: TimeFormatKind) {
        formatKindOverride = formatKind
        invalidate()
    }

    fun onLocaleChanged(locale: Locale) {
        currentLocale = locale
        invalidate()
    }

    fun setDozeFraction(fraction: Float) {
        val prevDozing = dozeFraction >= 0.5f
        dozeFraction = fraction.coerceIn(0f, 1f)
        if (prevDozing != (dozeFraction >= 0.5f)) {
            updateSensorsAndTickers()
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastRawConfig = StudioSpec.readRaw(context)
        spec = StudioSpec.parse(lastRawConfig)
        nowMs = System.currentTimeMillis()
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(StudioSpec.SECURE_KEY),
                false,
                configObserver,
            )
        }
        updateSensorsAndTickers()
        requestLayout()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        runCatching { context.contentResolver.unregisterContentObserver(configObserver) }
        stopGyro()
        handler.removeCallbacks(liveTicker)
        super.onDetachedFromWindow()
    }

    private fun updateSensorsAndTickers() {
        val awake = isAttachedToWindow && dozeFraction < 0.5f
        val needsGyro = awake && (
            spec.material == MATERIAL_LIQUID_GLASS ||
                spec.material == MATERIAL_GYRO_METALLIC ||
                spec.material == MATERIAL_IRIDESCENT ||
                spec.material == MATERIAL_LIQUID_CHROME ||
                spec.material == MATERIAL_AURORA_SILK ||
                spec.material == MATERIAL_FROSTED_GLASS ||
                spec.parallaxStrength > 0.05f
            )
        if (needsGyro) startGyro() else stopGyro()

        handler.removeCallbacks(liveTicker)
        if (awake && (spec.showSeconds || spec.material == MATERIAL_AURORA_SILK)) {
            handler.post(liveTicker)
        }
    }

    private fun startGyro() {
        if (gyroRegistered) return
        val sm = sensorManager ?: context.getSystemService(SensorManager::class.java).also {
            sensorManager = it
        } ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        gyroRefInit = false
        runCatching {
            sm.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_UI)
            gyroRegistered = true
        }
    }

    private fun stopGyro() {
        if (!gyroRegistered) return
        runCatching { sensorManager?.unregisterListener(sensorListener) }
        gyroRegistered = false
        tiltX = 0f
        tiltY = 0f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val dm = resources.displayMetrics
        val density = dm.density
        val availW = when (MeasureSpec.getMode(widthMeasureSpec)) {
            MeasureSpec.EXACTLY, MeasureSpec.AT_MOST -> MeasureSpec.getSize(widthMeasureSpec)
            else -> dm.widthPixels
        }.coerceAtLeast(1)

        val measuredH = if (isLargeClock) {
            when (MeasureSpec.getMode(heightMeasureSpec)) {
                MeasureSpec.EXACTLY -> MeasureSpec.getSize(heightMeasureSpec)
                MeasureSpec.AT_MOST -> MeasureSpec.getSize(heightMeasureSpec)
                else -> (dm.heightPixels * 0.62f).roundToInt()
            }.coerceAtLeast((180f * density).roundToInt())
        } else {
            val sDens = density * (availW / (390f * density)).coerceIn(0.32f, 1.35f)
            val wordLines = currentWordLineCount()
            val compactScale = computeSmallClockScale(availW.toFloat(), dm.heightPixels.toFloat(), sDens, wordLines)
            val (topRel, botRel) = estimateLocalExtents(availW.toFloat(), sDens, compactScale, wordLines)
            val desiredH = ((botRel - topRel) + 20f * sDens).roundToInt()
                .coerceIn((72f * sDens).roundToInt(), (204f * sDens).roundToInt())
            when (MeasureSpec.getMode(heightMeasureSpec)) {
                MeasureSpec.EXACTLY -> MeasureSpec.getSize(heightMeasureSpec)
                MeasureSpec.AT_MOST -> min(desiredH, MeasureSpec.getSize(heightMeasureSpec))
                else -> desiredH
            }
        }
        setMeasuredDimension(availW, measuredH)
        onMaxSizeChanged?.invoke(VPointF(availW.toFloat(), measuredH.toFloat()))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val w = (right - left).toFloat()
        val h = (bottom - top).toFloat()
        if (w > 0f && h > 0f) {
            onBoundsChanged?.invoke(VRectF(0f, 0f, w, h))
        }
    }

    private fun resolveColors(): Pair<Int, Int> {
        return when (spec.colorMode) {
            1 -> 0xFFFFFFFF.toInt() to 0xFFE2E8F0.toInt()
            2 -> spec.primaryColor to spec.secondaryColor
            else -> {
                // Match Lock Studio Live Preview 1:1 (bright Monet accent1_100 + accent2_200)
                val primary = runCatching {
                    context.getColor(android.R.color.system_accent1_100)
                }.getOrDefault(0xFFFFFFFF.toInt())
                val secondary = runCatching {
                    context.getColor(android.R.color.system_accent2_200)
                }.getOrDefault(0xFF7DD3FC.toInt())
                primary to secondary
            }
        }
    }

    private fun currentWordLineCount(): Int {
        if (spec.layout != LAYOUT_WORD_CLOCK) return 2
        val cal = Calendar.getInstance(customTimeZone, currentLocale).apply { timeInMillis = nowMs }
        val is24 = when (spec.use24h) {
            1 -> true
            2 -> false
            else -> when (formatKindOverride) {
                TimeFormatKind.FULL_DAY -> true
                TimeFormatKind.HALF_DAY -> false
                else -> DateFormat.is24HourFormat(context)
            }
        }
        val hourInt = if (is24) cal.get(Calendar.HOUR_OF_DAY) else {
            val h12 = cal.get(Calendar.HOUR)
            if (h12 == 0) 12 else h12
        }
        return buildWordClockLines(hourInt, cal.get(Calendar.MINUTE), is24).size
    }

    private fun estimateLocalExtents(
        w: Float,
        sDens: Float,
        scale: Float,
        wordLineCount: Int = 2,
    ): Pair<Float, Float> {
        val lh = spec.lineHeightScale
        var topY: Float
        var bottomY: Float
        when (spec.layout) {
            LAYOUT_HORIZONTAL -> {
                val ts = w * 0.25f * scale
                topY = -0.58f * ts; bottomY = 0.58f * ts
            }
            LAYOUT_MINIMAL_PILL -> {
                val ts = w * 0.19f * scale
                val padY = 14f * sDens
                topY = -0.58f * ts - padY; bottomY = 0.58f * ts + padY
            }
            LAYOUT_SPLIT_BAR -> {
                val ts = w * 0.24f * scale
                topY = -0.58f * ts; bottomY = 0.58f * ts
            }
            LAYOUT_ANALOG_HYBRID -> {
                val r = w * 0.24f * scale
                topY = -r - 4f * sDens; bottomY = r + 4f * sDens
            }
            LAYOUT_DOT_MATRIX -> {
                val cell = (w * 0.74f * scale) / 25.5f
                val totalH = cell * 7f
                topY = -totalH / 2f - 4f * sDens; bottomY = totalH / 2f + 4f * sDens
            }
            LAYOUT_WORD_CLOCK -> {
                val ts = w * 0.145f * scale
                val totalH = ts * 1.02f * lh * wordLineCount.coerceIn(2, 3).toFloat()
                topY = -totalH / 2f; bottomY = totalH / 2f + ts * 0.24f
            }
            LAYOUT_MAGAZINE_FRAME -> {
                val ts = w * 0.24f * scale
                topY = -0.58f * ts - 26f * sDens; bottomY = 0.58f * ts + 22f * sDens
            }
            LAYOUT_ORBIT_RINGS -> {
                val r = w * 0.26f * scale
                topY = -r - 6f * sDens; bottomY = r + 6f * sDens
            }
            LAYOUT_DIAGONAL -> {
                val ts = w * 0.34f * scale
                val stepY = ts * 0.42f * lh
                topY = -stepY - 0.92f * ts; bottomY = stepY + 0.80f * ts
            }
            LAYOUT_ASYMMETRIC -> {
                val ts = w * 0.34f * scale
                topY = -0.68f * ts; bottomY = 0.68f * ts
            }
            LAYOUT_VERTICAL -> {
                val ts = w * 0.28f * scale
                val step = ts * 0.88f * lh
                val firstY = -step * 2f + step * 0.82f
                topY = firstY - 0.92f * ts; bottomY = firstY + step * 3f + 0.24f * ts
            }
            else -> {
                val ts = when (spec.layout) {
                    LAYOUT_GIANT_BLEED -> w * 0.54f * scale
                    LAYOUT_EDITORIAL -> w * 0.36f * scale
                    else -> w * 0.38f * scale
                }
                val lineGap = ts * 0.84f * lh
                topY = -lineGap * 0.10f - 0.92f * ts; bottomY = lineGap * 0.90f + 0.24f * ts
            }
        }
        val metaSize = 15.5f * sDens * scale.coerceIn(0.75f, 1.35f)
        if (spec.showDate) {
            when (spec.datePosition) {
                DATE_BELOW -> bottomY += 26f * sDens + metaSize * 0.35f
                DATE_EDITORIAL_HEADER -> topY -= 12f * sDens + metaSize * 1.05f
                else -> topY -= 18f * sDens + metaSize * 1.05f
            }
        }
        if (spec.tagline.isNotBlank()) {
            bottomY += if (spec.showDate && spec.datePosition == DATE_BELOW) 28f * sDens else 30f * sDens
        }
        return topY to bottomY
    }

    private fun computeSmallClockScale(
        w: Float,
        screenH: Float,
        sDens: Float,
        wordLineCount: Int = 2,
    ): Float {
        val (ft, fb) = estimateLocalExtents(w, sDens, spec.scale, wordLineCount)
        val fullH = (fb - ft).coerceAtLeast(1f)
        val maxCompactH = when (spec.layout) {
            LAYOUT_HORIZONTAL, LAYOUT_MINIMAL_PILL, LAYOUT_ASYMMETRIC, LAYOUT_SPLIT_BAR, LAYOUT_DOT_MATRIX ->
                min(148f * sDens, screenH * 0.175f)
            LAYOUT_ANALOG_HYBRID, LAYOUT_ORBIT_RINGS -> min(172f * sDens, screenH * 0.20f)
            LAYOUT_MAGAZINE_FRAME -> min(168f * sDens, screenH * 0.195f)
            else -> min(188f * sDens, screenH * 0.215f)
        }
        return min(spec.scale * 0.84f, spec.scale * (maxCompactH / fullH)).coerceIn(0.36f, 1.00f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 1f || h <= 1f) return

        val dm = resources.displayMetrics
        val density = dm.density
        val screenW = dm.widthPixels.toFloat().coerceAtLeast(1f)
        val screenH = dm.heightPixels.toFloat().coerceAtLeast(1f)
        val uiScale = (w / (390f * density)).coerceIn(0.32f, 1.35f)
        val sDens = density * uiScale

        val cal = Calendar.getInstance(customTimeZone, currentLocale).apply { timeInMillis = nowMs }
        val is24 = when (spec.use24h) {
            1 -> true
            2 -> false
            else -> when (formatKindOverride) {
                TimeFormatKind.FULL_DAY -> true
                TimeFormatKind.HALF_DAY -> false
                else -> DateFormat.is24HourFormat(context)
            }
        }
        val hourInt = if (is24) cal.get(Calendar.HOUR_OF_DAY) else {
            val h12 = cal.get(Calendar.HOUR)
            if (h12 == 0) 12 else h12
        }
        val minInt = cal.get(Calendar.MINUTE)
        val secInt = cal.get(Calendar.SECOND)
        val hourStr = String.format(Locale.US, "%02d", hourInt)
        val minStr = String.format(Locale.US, "%02d", minInt)
        val secStr = String.format(Locale.US, "%02d", secInt)

        val (primaryArgb, secondaryArgb) = resolveColors()
        val timeSec = ((System.nanoTime() - animStartNs) / 1_000_000_000.0).toFloat()
        val aodMorphActive = spec.aodOutlineMorph && dozeFraction > 0.5f
        val effectiveMaterial = if (aodMorphActive) MATERIAL_HOLLOW else spec.material
        val effectiveOpacity = if (dozeFraction > 0.5f) 0.82f else spec.opacity
        val effectiveShadowAlpha = spec.shadowOpacity * (1f - dozeFraction)

        val effectiveScale: Float
        val anchorX: Float
        val anchorY: Float
        val rotation: Float

        if (isLargeClock) {
            effectiveScale = spec.scale
            val parallaxShift = 6f * sDens * spec.parallaxStrength * (1f - dozeFraction)
            anchorX = w * (0.5f + spec.offsetX) + tiltX * parallaxShift
            val isFullScreenLock = w >= screenW * 0.82f && h >= screenH * 0.45f
            anchorY = if (isFullScreenLock) {
                getLocationInWindow(locBuf)
                val targetScreenY = screenH * (0.5f + spec.offsetY)
                (targetScreenY - locBuf[1].toFloat()) + tiltY * parallaxShift
            } else {
                // ThemePicker scaled preview card: anchor proportionally inside the preview bounds
                h * (0.5f + spec.offsetY * 0.7f) + tiltY * parallaxShift
            }
            rotation = spec.rotationDeg
        } else {
            val wordLines = if (spec.layout == LAYOUT_WORD_CLOCK) {
                buildWordClockLines(hourInt, minInt, is24).size
            } else {
                2
            }
            effectiveScale = computeSmallClockScale(w, screenH, sDens, wordLines)
            val (ct, cb) = estimateLocalExtents(w, sDens, effectiveScale, wordLines)
            anchorX = w * (0.5f + spec.offsetX * 0.25f)
            anchorY = (h - (ct + cb)) * 0.5f
            rotation = spec.rotationDeg * 0.25f
        }

        val dateText = if (spec.showDate) formatLockDate(Date(nowMs), spec.dateFormat, currentLocale) else ""
        val taglineText = spec.tagline.trim()

        canvas.save()
        canvas.translate(anchorX, anchorY)
        canvas.rotate(rotation)

        val baseTextSize = when (spec.layout) {
            LAYOUT_GIANT_BLEED -> w * 0.54f * effectiveScale
            LAYOUT_STACKED -> w * 0.38f * effectiveScale
            LAYOUT_VERTICAL -> w * 0.28f * effectiveScale
            LAYOUT_DIAGONAL -> w * 0.34f * effectiveScale
            LAYOUT_EDITORIAL -> w * 0.36f * effectiveScale
            LAYOUT_ASYMMETRIC -> w * 0.34f * effectiveScale
            LAYOUT_MINIMAL_PILL -> w * 0.19f * effectiveScale
            LAYOUT_SPLIT_BAR -> w * 0.24f * effectiveScale
            LAYOUT_ANALOG_HYBRID -> w * 0.24f * effectiveScale
            LAYOUT_DOT_MATRIX -> w * 0.22f * effectiveScale
            LAYOUT_WORD_CLOCK -> w * 0.145f * effectiveScale
            LAYOUT_MAGAZINE_FRAME -> w * 0.24f * effectiveScale
            LAYOUT_ORBIT_RINGS -> w * 0.26f * effectiveScale
            else -> w * 0.25f * effectiveScale
        }

        val hourWeight = if (spec.hourWeight > 0) spec.hourWeight else spec.fontWeight
        val minWeight = spec.fontWeight
        val skewX = -tan(Math.toRadians(spec.slantDeg.toDouble())).toFloat()

        fun makePaint(weight: Int, isMinute: Boolean, sizePx: Float): Paint {
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                textSize = sizePx
                typeface = resolveTypeface(spec.fontFamily, weight, spec.slantDeg)
                textScaleX = spec.stretchX
                textSkewX = skewX
                letterSpacing = spec.letterSpacing / 100f
                textAlign = when (spec.alignment) {
                    1 -> Paint.Align.LEFT
                    2 -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
            }
            val color = if (isMinute && effectiveMaterial == MATERIAL_DUOTONE) secondaryArgb else primaryArgb
            val finalArgb = applyAlpha(color, effectiveOpacity)
            when (effectiveMaterial) {
                MATERIAL_HOLLOW -> {
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = (if (aodMorphActive) 2.2f else spec.strokeWidth) * sDens
                    p.strokeJoin = Paint.Join.ROUND
                    p.color = finalArgb
                }
                MATERIAL_DUOTONE -> {
                    if (isMinute) {
                        p.style = Paint.Style.STROKE
                        p.strokeWidth = spec.strokeWidth * sDens
                        p.strokeJoin = Paint.Join.ROUND
                        p.color = finalArgb
                    } else {
                        p.style = Paint.Style.FILL
                        p.color = finalArgb
                    }
                }
                MATERIAL_NEON -> {
                    p.style = Paint.Style.FILL
                    p.color = applyAlpha(0xFFFFFFFF.toInt(), effectiveOpacity)
                    val glowColor = applyAlpha(secondaryArgb, 0.92f * (1f - dozeFraction * 0.5f))
                    p.setShadowLayer(spec.shadowRadius.coerceAtLeast(14f) * sDens, 0f, 0f, glowColor)
                }
                MATERIAL_LIQUID_GLASS,
                MATERIAL_GYRO_METALLIC,
                MATERIAL_IRIDESCENT,
                MATERIAL_LIQUID_CHROME,
                MATERIAL_AURORA_SILK,
                MATERIAL_FROSTED_GLASS,
                MATERIAL_GRADIENT -> {
                    p.style = Paint.Style.FILL
                    p.shader = buildMaterialShader(
                        effectiveMaterial, sizePx * 2.4f, sizePx * 2.2f,
                        tiltX, tiltY, primaryArgb, secondaryArgb, effectiveOpacity, timeSec,
                    )
                    p.color = finalArgb
                }
                else -> {
                    p.style = Paint.Style.FILL
                    p.color = finalArgb
                }
            }
            if (effectiveMaterial != MATERIAL_NEON && spec.shadowRadius > 0.5f && effectiveShadowAlpha > 0.01f) {
                val shadowColor = Color.argb((effectiveShadowAlpha * 255f).toInt().coerceIn(0, 255), 0, 0, 0)
                p.setShadowLayer(spec.shadowRadius * sDens, 0f, 3f * sDens, shadowColor)
            }
            return p
        }

        fun drawGlassRim(text: String, x: Float, y: Float, basePaint: Paint) {
            if ((effectiveMaterial != MATERIAL_LIQUID_GLASS && effectiveMaterial != MATERIAL_FROSTED_GLASS) || aodMorphActive) return
            val rim = Paint(basePaint).apply {
                shader = null
                clearShadowLayer()
                style = Paint.Style.STROKE
                strokeWidth = (1.35f * sDens).coerceAtLeast(1.2f)
                color = applyAlpha(0xFFFFFFFF.toInt(), 0.72f * effectiveOpacity)
            }
            canvas.drawText(text, x, y, rim)
        }

        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = 15.5f * sDens * effectiveScale.coerceIn(0.75f, 1.35f)
            typeface = resolveTypeface(if (spec.layout == LAYOUT_EDITORIAL) 1 else spec.fontFamily, 600, 0f)
            letterSpacing = if (spec.dateFormat == 1) 0.14f else 0.03f
            color = applyAlpha(primaryArgb, 0.88f * effectiveOpacity)
            textAlign = when (spec.alignment) {
                1 -> Paint.Align.LEFT
                2 -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            if (effectiveShadowAlpha > 0.01f) {
                setShadowLayer(6f * sDens, 0f, 2f * sDens, Color.argb((effectiveShadowAlpha * 200f).toInt(), 0, 0, 0))
            }
        }

        val alignX = when (spec.alignment) {
            1 -> -w * 0.36f
            2 -> w * 0.36f
            else -> 0f
        }

        var topY = 0f
        var bottomY = 0f

        when (spec.layout) {
            LAYOUT_HORIZONTAL, LAYOUT_MINIMAL_PILL -> {
                val timeText = if (spec.showSeconds && dozeFraction < 0.5f) "$hourStr:$minStr:$secStr" else "$hourStr:$minStr"
                val p = makePaint(hourWeight, false, baseTextSize)
                val fm = p.fontMetrics
                val baseline = -(fm.ascent + fm.descent) / 2f
                val pillPadY = if (spec.layout == LAYOUT_MINIMAL_PILL) 14f * sDens else 0f
                if (spec.layout == LAYOUT_MINIMAL_PILL && !aodMorphActive) {
                    val tw = p.measureText(timeText)
                    val padX = 28f * sDens
                    val left = alignX - when (spec.alignment) { 1 -> padX; 2 -> tw + padX; else -> tw / 2f + padX }
                    val right = left + tw + padX * 2f
                    val top = baseline + fm.ascent - pillPadY
                    val bottom = baseline + fm.descent + pillPadY
                    val pillFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb((64 * (1f - dozeFraction)).toInt(), 20, 22, 28)
                    }
                    val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1.2f * sDens
                        color = applyAlpha(primaryArgb, 0.38f * (1f - dozeFraction))
                    }
                    val corner = (bottom - top) / 2f
                    canvas.drawRoundRect(left, top, right, bottom, corner, corner, pillFill)
                    canvas.drawRoundRect(left, top, right, bottom, corner, corner, pillStroke)
                }
                canvas.drawText(timeText, alignX, baseline, p)
                drawGlassRim(timeText, alignX, baseline, p)
                topY = baseline + fm.ascent - pillPadY
                bottomY = baseline + fm.descent + pillPadY
            }
            LAYOUT_SPLIT_BAR -> {
                val hp = makePaint(hourWeight, false, baseTextSize)
                val mp = makePaint(minWeight, true, baseTextSize)
                hp.textAlign = Paint.Align.RIGHT
                mp.textAlign = Paint.Align.LEFT
                val gap = 14f * sDens
                val fm = hp.fontMetrics
                val base = -(fm.ascent + fm.descent) / 2f
                val barH = baseTextSize * 0.72f
                val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = applyAlpha(secondaryArgb, 0.90f * effectiveOpacity)
                    strokeWidth = 3f * sDens
                    strokeCap = Paint.Cap.ROUND
                }
                canvas.drawLine(alignX, -barH / 2f, alignX, barH / 2f, barPaint)
                canvas.drawText(hourStr, alignX - gap, base, hp)
                drawGlassRim(hourStr, alignX - gap, base, hp)
                canvas.drawText(minStr, alignX + gap, base, mp)
                drawGlassRim(minStr, alignX + gap, base, mp)
                topY = base + fm.ascent
                bottomY = base + fm.descent
            }
            LAYOUT_ANALOG_HYBRID -> {
                val radius = baseTextSize
                val cx = alignX
                if (!aodMorphActive) {
                    val dialFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb((44 * (1f - dozeFraction)).toInt(), 14, 17, 24)
                    }
                    canvas.drawCircle(cx, 0f, radius, dialFill)
                }
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (if (aodMorphActive) 1.5f else 2.2f) * sDens
                    color = applyAlpha(primaryArgb, 0.55f * effectiveOpacity)
                }
                canvas.drawCircle(cx, 0f, radius, ringPaint)
                val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
                for (i in 0 until 12) {
                    val angle = Math.toRadians((i * 30.0) - 90.0)
                    val isCardinal = i % 3 == 0
                    val outerR = radius * 0.90f
                    val innerR = radius * (if (isCardinal) 0.74f else 0.82f)
                    tickPaint.strokeWidth = (if (isCardinal) 2.6f else 1.4f) * sDens
                    tickPaint.color = applyAlpha(
                        if (isCardinal) secondaryArgb else primaryArgb,
                        (if (isCardinal) 0.92f else 0.45f) * effectiveOpacity,
                    )
                    canvas.drawLine(
                        cx + (cos(angle) * innerR).toFloat(), (sin(angle) * innerR).toFloat(),
                        cx + (cos(angle) * outerR).toFloat(), (sin(angle) * outerR).toFloat(),
                        tickPaint,
                    )
                }
                val subPaint = makePaint(600, false, radius * 0.25f).apply { textAlign = Paint.Align.CENTER }
                canvas.drawText("$hourStr:$minStr", cx, radius * 0.48f, subPaint)
                val hourAngle = Math.toRadians(((cal.get(Calendar.HOUR) + minInt / 60.0) * 30.0) - 90.0)
                val handPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeCap = Paint.Cap.ROUND
                    color = applyAlpha(primaryArgb, effectiveOpacity)
                }
                handPaint.strokeWidth = (if (aodMorphActive) 2.6f else 4.2f) * sDens
                canvas.drawLine(cx, 0f, cx + (cos(hourAngle) * radius * 0.46f).toFloat(), (sin(hourAngle) * radius * 0.46f).toFloat(), handPaint)
                val minAngle = Math.toRadians(((minInt + secInt / 60.0) * 6.0) - 90.0)
                handPaint.strokeWidth = (if (aodMorphActive) 1.8f else 2.8f) * sDens
                canvas.drawLine(cx, 0f, cx + (cos(minAngle) * radius * 0.68f).toFloat(), (sin(minAngle) * radius * 0.68f).toFloat(), handPaint)
                if (spec.showSeconds && dozeFraction < 0.5f) {
                    val secAngle = Math.toRadians((secInt * 6.0) - 90.0)
                    val secPaint = Paint(handPaint).apply {
                        strokeWidth = 1.6f * sDens
                        color = applyAlpha(secondaryArgb, 0.95f * effectiveOpacity)
                    }
                    canvas.drawLine(
                        cx - (cos(secAngle) * radius * 0.14f).toFloat(), -(sin(secAngle) * radius * 0.14f).toFloat(),
                        cx + (cos(secAngle) * radius * 0.74f).toFloat(), (sin(secAngle) * radius * 0.74f).toFloat(),
                        secPaint,
                    )
                }
                canvas.drawCircle(cx, 0f, 4f * sDens, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = applyAlpha(secondaryArgb, effectiveOpacity) })
                topY = -radius - 4f * sDens
                bottomY = radius + 4f * sDens
            }
            LAYOUT_DOT_MATRIX -> {
                val timeGlyphs = "$hourStr:$minStr"
                val colsPerChar = intArrayOf(5, 5, 2, 5, 5)
                val gapCols = 1.2f
                val totalCols = 22f + gapCols * 4f
                val cell = (w * 0.74f * effectiveScale) / totalCols
                val totalW = totalCols * cell
                val totalH = 7f * cell
                val startX = alignX - when (spec.alignment) { 1 -> 0f; 2 -> totalW; else -> totalW / 2f }
                val startY = -totalH / 2f
                val dotR = cell * 0.37f
                val hourDotPaint = makePaint(hourWeight, false, totalH)
                val minDotPaint = makePaint(minWeight, true, totalH)
                val colonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = if (effectiveMaterial == MATERIAL_HOLLOW) Paint.Style.STROKE else Paint.Style.FILL
                    strokeWidth = 1.6f * sDens
                    color = applyAlpha(secondaryArgb, effectiveOpacity)
                }
                val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = applyAlpha(primaryArgb, 0.09f * (1f - dozeFraction))
                }
                var cursorX = startX
                timeGlyphs.forEachIndexed { idx, ch ->
                    val rows = dotMatrixRows(ch)
                    val cols = colsPerChar[idx]
                    val activePaint = when { ch == ':' -> colonPaint; idx >= 3 -> minDotPaint; else -> hourDotPaint }
                    for (r in 0 until 7) {
                        val rowBits = rows[r]
                        for (c in 0 until cols) {
                            val bit = (rowBits shr (cols - 1 - c)) and 1
                            val px = cursorX + (c + 0.5f) * cell
                            val py = startY + (r + 0.5f) * cell
                            if (bit == 1) canvas.drawCircle(px, py, dotR, activePaint)
                            else if (dozeFraction < 0.5f && ch != ':') canvas.drawCircle(px, py, dotR * 0.72f, dimPaint)
                        }
                    }
                    cursorX += (cols + gapCols) * cell
                }
                topY = startY - 4f * sDens
                bottomY = startY + totalH + 4f * sDens
            }
            LAYOUT_WORD_CLOCK -> {
                val lines = buildWordClockLines(hourInt, minInt, is24)
                val probeHp = makePaint(hourWeight, false, baseTextSize)
                val maxLineW = lines.maxOf { probeHp.measureText(it) }.coerceAtLeast(1f)
                val fitSize = if (maxLineW > w * 0.86f) baseTextSize * (w * 0.86f / maxLineW) else baseTextSize
                val hp = makePaint(hourWeight, false, fitSize)
                val mp = makePaint(minWeight, true, fitSize * 0.92f)
                val lineStep = fitSize * 1.02f * spec.lineHeightScale
                var y = -(lineStep * lines.size) / 2f + lineStep * 0.80f
                topY = y + hp.fontMetrics.ascent
                lines.forEachIndexed { idx, line ->
                    val p = if (idx == 0) hp else mp
                    canvas.drawText(line, alignX, y, p)
                    drawGlassRim(line, alignX, y, p)
                    if (idx == lines.lastIndex) bottomY = y + p.fontMetrics.descent
                    y += lineStep
                }
            }
            LAYOUT_MAGAZINE_FRAME -> {
                val timeText = if (spec.showSeconds && dozeFraction < 0.5f) "$hourStr:$minStr:$secStr" else "$hourStr:$minStr"
                val p = makePaint(hourWeight, false, baseTextSize)
                val fm = p.fontMetrics
                val baseline = -(fm.ascent + fm.descent) / 2f
                val halfRuleW = w * 0.38f
                val topRuleY = baseline + fm.ascent - 10f * sDens
                val botRuleY = baseline + fm.descent + 12f * sDens
                val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = applyAlpha(primaryArgb, 0.55f * effectiveOpacity)
                    strokeWidth = 1.1f * sDens
                }
                canvas.drawLine(alignX - halfRuleW, topRuleY, alignX + halfRuleW, topRuleY, rulePaint)
                canvas.drawLine(alignX - halfRuleW, botRuleY, alignX + halfRuleW, botRuleY, rulePaint)
                val issueLabel = SimpleDateFormat("MMMM yyyy", currentLocale).format(Date(nowMs)).uppercase(currentLocale)
                val mastPaint = Paint(metaPaint).apply {
                    textSize = 11f * sDens * effectiveScale.coerceIn(0.8f, 1.25f)
                    letterSpacing = 0.28f
                    textAlign = Paint.Align.CENTER
                    color = applyAlpha(secondaryArgb, 0.92f * effectiveOpacity)
                }
                canvas.drawText("EDITION · $issueLabel", alignX, topRuleY - 7f * sDens, mastPaint)
                canvas.drawText(timeText, alignX, baseline, p)
                drawGlassRim(timeText, alignX, baseline, p)
                topY = topRuleY - 20f * sDens
                bottomY = botRuleY + 8f * sDens
            }
            LAYOUT_ORBIT_RINGS -> {
                val radius = baseTextSize
                val cx = alignX
                val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.4f * sDens
                    color = applyAlpha(primaryArgb, 0.18f * effectiveOpacity)
                }
                val outerArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
                    strokeWidth = (if (aodMorphActive) 2.2f else 3.6f) * sDens
                    color = applyAlpha(primaryArgb, 0.92f * effectiveOpacity)
                }
                val midArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
                    strokeWidth = (if (aodMorphActive) 1.8f else 2.8f) * sDens
                    color = applyAlpha(secondaryArgb, 0.92f * effectiveOpacity)
                }
                val rOuter = radius * 0.96f; val rMid = radius * 0.80f; val rInner = radius * 0.66f
                canvas.drawCircle(cx, 0f, rOuter, trackPaint)
                canvas.drawCircle(cx, 0f, rMid, trackPaint)
                val hourSweep = ((cal.get(Calendar.HOUR) + minInt / 60f) / 12f) * 360f
                val minSweep = ((minInt + secInt / 60f) / 60f) * 360f
                canvas.drawArc(RectF(cx - rOuter, -rOuter, cx + rOuter, rOuter), -90f, hourSweep.coerceAtLeast(8f), false, outerArc)
                canvas.drawArc(RectF(cx - rMid, -rMid, cx + rMid, rMid), -90f, minSweep.coerceAtLeast(6f), false, midArc)
                if (spec.showSeconds && dozeFraction < 0.5f) {
                    val secSweep = (secInt / 60f) * 360f
                    val innerArc = Paint(midArc).apply {
                        strokeWidth = 1.8f * sDens
                        color = applyAlpha(0xFFFFFFFF.toInt(), 0.78f * effectiveOpacity)
                    }
                    canvas.drawArc(RectF(cx - rInner, -rInner, cx + rInner, rInner), -90f, secSweep.coerceAtLeast(4f), false, innerArc)
                }
                val corePaint = makePaint(hourWeight, false, radius * 0.44f).apply { textAlign = Paint.Align.CENTER }
                val cfm = corePaint.fontMetrics
                val cBase = -(cfm.ascent + cfm.descent) / 2f
                canvas.drawText("$hourStr:$minStr", cx, cBase, corePaint)
                drawGlassRim("$hourStr:$minStr", cx, cBase, corePaint)
                topY = -radius - 6f * sDens
                bottomY = radius + 6f * sDens
            }
            LAYOUT_DIAGONAL -> {
                val hp = makePaint(hourWeight, false, baseTextSize)
                val mp = makePaint(minWeight, true, baseTextSize)
                val shiftX = baseTextSize * 0.28f
                val stepY = baseTextSize * 0.42f * spec.lineHeightScale
                val hBase = -stepY
                val mBase = stepY + baseTextSize * 0.56f
                canvas.drawText(hourStr, alignX - shiftX, hBase, hp)
                drawGlassRim(hourStr, alignX - shiftX, hBase, hp)
                canvas.drawText(minStr, alignX + shiftX, mBase, mp)
                drawGlassRim(minStr, alignX + shiftX, mBase, mp)
                topY = hBase + hp.fontMetrics.ascent
                bottomY = mBase + mp.fontMetrics.descent
            }
            LAYOUT_ASYMMETRIC -> {
                val hp = makePaint(hourWeight, false, baseTextSize * 1.18f)
                val mp = makePaint(minWeight, true, baseTextSize * 0.78f)
                hp.textAlign = Paint.Align.RIGHT
                mp.textAlign = Paint.Align.LEFT
                val gap = 10f * sDens
                val base = -(hp.fontMetrics.ascent + hp.fontMetrics.descent) / 2f
                canvas.drawText(hourStr, alignX - gap, base, hp)
                drawGlassRim(hourStr, alignX - gap, base, hp)
                canvas.drawText(minStr, alignX + gap, base - baseTextSize * 0.16f, mp)
                drawGlassRim(minStr, alignX + gap, base - baseTextSize * 0.16f, mp)
                topY = base + hp.fontMetrics.ascent
                bottomY = base + hp.fontMetrics.descent
            }
            LAYOUT_VERTICAL -> {
                val digits = "$hourStr$minStr"
                val p = makePaint(hourWeight, false, baseTextSize)
                val lineStep = baseTextSize * 0.88f * spec.lineHeightScale
                var y = -(lineStep * digits.length) / 2f + lineStep * 0.82f
                topY = y + p.fontMetrics.ascent
                digits.forEachIndexed { idx, ch ->
                    val dp = if (idx >= 2) makePaint(minWeight, true, baseTextSize) else p
                    val s = ch.toString()
                    canvas.drawText(s, alignX, y, dp)
                    drawGlassRim(s, alignX, y, dp)
                    if (idx == digits.lastIndex) bottomY = y + dp.fontMetrics.descent
                    y += lineStep
                }
            }
            else -> {
                val hp = makePaint(hourWeight, false, baseTextSize)
                val mp = makePaint(minWeight, true, baseTextSize)
                val lineGap = baseTextSize * 0.84f * spec.lineHeightScale
                val hBase = -lineGap * 0.10f
                val mBase = lineGap * 0.90f
                canvas.drawText(hourStr, alignX, hBase, hp)
                drawGlassRim(hourStr, alignX, hBase, hp)
                canvas.drawText(minStr, alignX, mBase, mp)
                drawGlassRim(minStr, alignX, mBase, mp)
                if (spec.showSeconds && dozeFraction < 0.5f) {
                    val sp = makePaint(500, true, baseTextSize * 0.24f)
                    canvas.drawText(":$secStr", alignX + baseTextSize * 0.68f, mBase, sp)
                }
                topY = hBase + hp.fontMetrics.ascent
                bottomY = mBase + mp.fontMetrics.descent
            }
        }

        if (dateText.isNotEmpty()) {
            val dateY = when (spec.datePosition) {
                DATE_BELOW -> bottomY + 26f * sDens
                DATE_EDITORIAL_HEADER -> topY - 12f * sDens
                else -> topY - 18f * sDens
            }
            canvas.drawText(dateText, alignX, dateY, metaPaint)
            if (spec.datePosition == DATE_EDITORIAL_HEADER) {
                val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = applyAlpha(primaryArgb, 0.35f * effectiveOpacity)
                    strokeWidth = 1f * sDens
                }
                canvas.drawLine(alignX - w * 0.22f, dateY + 7f * sDens, alignX + w * 0.22f, dateY + 7f * sDens, rulePaint)
            }
        }

        if (taglineText.isNotEmpty()) {
            val tagPaint = Paint(metaPaint).apply {
                textSize = 12.5f * sDens * effectiveScale.coerceIn(0.8f, 1.3f)
                letterSpacing = 0.22f
                color = applyAlpha(secondaryArgb, 0.85f * effectiveOpacity)
            }
            val tagY = if (spec.datePosition == DATE_BELOW && dateText.isNotEmpty()) {
                bottomY + 50f * sDens
            } else {
                bottomY + 26f * sDens
            }
            canvas.drawText(taglineText.uppercase(currentLocale), alignX, tagY, tagPaint)
        }

        canvas.restore()
    }

    companion object {
        private const val LAYOUT_STACKED = 0
        private const val LAYOUT_HORIZONTAL = 1
        private const val LAYOUT_GIANT_BLEED = 2
        private const val LAYOUT_DIAGONAL = 3
        private const val LAYOUT_EDITORIAL = 4
        private const val LAYOUT_ASYMMETRIC = 5
        private const val LAYOUT_VERTICAL = 6
        private const val LAYOUT_MINIMAL_PILL = 7
        private const val LAYOUT_SPLIT_BAR = 8
        private const val LAYOUT_ANALOG_HYBRID = 9
        private const val LAYOUT_DOT_MATRIX = 10
        private const val LAYOUT_WORD_CLOCK = 11
        private const val LAYOUT_MAGAZINE_FRAME = 12
        private const val LAYOUT_ORBIT_RINGS = 13

        private const val MATERIAL_LIQUID_GLASS = 1
        private const val MATERIAL_GYRO_METALLIC = 2
        private const val MATERIAL_IRIDESCENT = 3
        private const val MATERIAL_HOLLOW = 4
        private const val MATERIAL_NEON = 5
        private const val MATERIAL_DUOTONE = 6
        private const val MATERIAL_GRADIENT = 7
        private const val MATERIAL_LIQUID_CHROME = 8
        private const val MATERIAL_AURORA_SILK = 9
        private const val MATERIAL_FROSTED_GLASS = 10

        private const val DATE_BELOW = 1
        private const val DATE_EDITORIAL_HEADER = 2

        private const val LIQUID_GLASS_AGSL = """
            uniform float2 uSize; uniform float2 uTilt; uniform float4 uTint; uniform float4 uAccent; uniform float uOpacity;
            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
                float2 p = uv * 2.0 - 1.0;
                float2 lightDir = normalize(float2(-0.55 + uTilt.x * 0.9, -0.75 + uTilt.y * 0.9));
                float sweep = dot(p, lightDir);
                float caustic = 0.5 + 0.5 * sin((uv.x * 5.2 + uv.y * 3.8 + uTilt.x * 1.4) * 3.14159);
                float rim = smoothstep(0.15, 0.95, abs(sweep));
                float spec = pow(clamp(1.0 - abs(sweep - 0.18), 0.0, 1.0), 4.2);
                float3 baseCol = mix(uTint.rgb, float3(1.0), 0.44);
                float3 chroma = float3(
                    mix(baseCol.r, 1.0, spec * 0.88),
                    mix(baseCol.g, mix(1.0, uAccent.g, 0.55), caustic * 0.25 + spec * 0.55),
                    mix(baseCol.b, mix(1.0, uAccent.b, 0.65), rim * 0.35 + spec * 0.75)
                );
                float glassAlpha = clamp((0.64 + 0.18 * rim + 0.22 * spec) * uOpacity, 0.42, 0.98);
                return half4(half3(chroma * glassAlpha), half(glassAlpha));
            }
        """

        private const val GYRO_METALLIC_AGSL = """
            uniform float2 uSize; uniform float2 uTilt; uniform float4 uTint; uniform float4 uAccent; uniform float uOpacity;
            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
                float grain = 0.92 + 0.08 * sin(fragCoord.y * 1.85 + fragCoord.x * 0.25);
                float diag = (uv.x * 0.82 + uv.y * 0.57) - (0.68 + uTilt.x * 0.55 + uTilt.y * 0.25);
                float band1 = exp(-diag * diag * 26.0);
                float band2 = exp(-(diag - 0.22) * (diag - 0.22) * 90.0) * 0.65;
                float darkTrough = smoothstep(0.0, 0.45, abs(diag + 0.14));
                float3 col = mix(uTint.rgb * 0.52, mix(uTint.rgb * 0.90, uAccent.rgb * 0.76, 0.25), darkTrough) * grain;
                col = mix(col, float3(1.0), clamp(band1 * 0.92 + band2, 0.0, 1.0));
                return half4(half3(col * uOpacity), half(uOpacity));
            }
        """

        private const val IRIDESCENT_AGSL = """
            uniform float2 uSize; uniform float2 uTilt; uniform float4 uTint; uniform float4 uAccent; uniform float uOpacity;
            float3 spectral(float t) { return 0.55 + 0.45 * cos(6.28318 * (t + float3(0.0, 0.33, 0.67))); }
            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
                float phase = uv.x * 0.65 + uv.y * 0.55 + uTilt.x * 0.42 - uTilt.y * 0.32;
                float3 rainbow = spectral(phase);
                float shimmer = pow(0.5 + 0.5 * cos((uv.x - uv.y + uTilt.x) * 8.0), 3.0);
                float3 col = mix(mix(uTint.rgb, rainbow, 0.68), float3(1.0), shimmer * 0.32);
                return half4(half3(col * uOpacity), half(uOpacity));
            }
        """

        private const val LIQUID_CHROME_AGSL = """
            uniform float2 uSize; uniform float2 uTilt; uniform float4 uTint; uniform float4 uAccent; uniform float uOpacity;
            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
                float ripple = 0.055 * sin(uv.x * 9.0 + uTilt.x * 3.2) + 0.035 * cos(uv.y * 7.0 - uTilt.y * 2.5);
                float horizon = uv.y + ripple - (0.50 + uTilt.y * 0.28);
                float skyMask = smoothstep(-0.04, 0.04, -horizon);
                float3 sky = mix(float3(0.96, 0.98, 1.0), uAccent.rgb, clamp(uv.y * 1.1, 0.0, 0.55));
                float3 ground = mix(uTint.rgb * 0.26, uTint.rgb * 0.72, smoothstep(0.0, 0.42, horizon));
                float3 col = mix(ground, sky, skyMask);
                float ridge = exp(-horizon * horizon * 260.0);
                float glint = pow(clamp(1.0 - abs(uv.x - (0.5 + uTilt.x * 0.45)), 0.0, 1.0), 6.0);
                col = mix(col, float3(1.0), clamp(ridge * 0.95 + glint * 0.45, 0.0, 1.0));
                return half4(half3(col * uOpacity), half(uOpacity));
            }
        """

        private const val AURORA_SILK_AGSL = """
            uniform float2 uSize; uniform float2 uTilt; uniform float4 uTint; uniform float4 uAccent; uniform float uOpacity; uniform float uTime;
            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
                float t = uTime * 1.15;
                float w1 = 0.5 + 0.5 * sin(uv.x * 4.2 + uv.y * 2.1 + t + uTilt.x * 2.0);
                float w2 = 0.5 + 0.5 * cos(uv.x * 2.8 - uv.y * 4.6 - t * 0.8 + uTilt.y * 1.8);
                float ribbon = smoothstep(0.25, 0.95, w1 * 0.6 + w2 * 0.4);
                float3 thirdCol = float3(uAccent.b, uTint.r, max(uAccent.g, 0.72));
                float3 col = mix(uTint.rgb, uAccent.rgb, w1);
                col = mix(col, thirdCol, w2 * 0.45);
                col = mix(col, float3(1.0), pow(ribbon, 3.0) * 0.35);
                return half4(half3(col * uOpacity), half(uOpacity));
            }
        """

        private const val FROSTED_GLASS_AGSL = """
            uniform float2 uSize; uniform float2 uTilt; uniform float4 uTint; uniform float4 uAccent; uniform float uOpacity;
            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
                float keyLight = clamp(1.0 - (uv.x * 0.65 + uv.y * 0.85) + uTilt.x * 0.25 + uTilt.y * 0.25, 0.0, 1.0);
                float noise = 0.96 + 0.04 * sin(fragCoord.x * 1.7 + fragCoord.y * 2.3);
                float3 milk = mix(uTint.rgb, float3(0.98, 0.99, 1.0), 0.60);
                float3 col = mix(milk * 0.84, float3(1.0), pow(keyLight, 2.2) * 0.65) * noise;
                col = mix(col, uAccent.rgb, (1.0 - keyLight) * 0.14);
                float a = clamp((0.72 + keyLight * 0.22) * uOpacity, 0.46, 0.98);
                return half4(half3(col * a), half(a));
            }
        """

        private fun applyAlpha(argb: Int, alphaFraction: Float): Int {
            val a = (Color.alpha(argb) * alphaFraction.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
            return Color.argb(a, Color.red(argb), Color.green(argb), Color.blue(argb))
        }

        private fun buildMaterialShader(
            material: Int,
            w: Float,
            h: Float,
            tiltX: Float,
            tiltY: Float,
            primaryArgb: Int,
            secondaryArgb: Int,
            opacity: Float,
            timeSec: Float,
        ): Shader? {
            val sw = w.coerceAtLeast(1f)
            val sh = h.coerceAtLeast(1f)
            return when (material) {
                MATERIAL_LIQUID_GLASS -> createAgsl(LIQUID_GLASS_AGSL, sw, sh, tiltX, tiltY, primaryArgb, secondaryArgb, opacity)
                MATERIAL_GYRO_METALLIC -> createAgsl(GYRO_METALLIC_AGSL, sw, sh, tiltX, tiltY, primaryArgb, secondaryArgb, opacity)
                MATERIAL_IRIDESCENT -> createAgsl(IRIDESCENT_AGSL, sw, sh, tiltX, tiltY, primaryArgb, secondaryArgb, opacity)
                MATERIAL_LIQUID_CHROME -> createAgsl(LIQUID_CHROME_AGSL, sw, sh, tiltX, tiltY, primaryArgb, secondaryArgb, opacity)
                MATERIAL_AURORA_SILK -> createAgsl(AURORA_SILK_AGSL, sw, sh, tiltX, tiltY, primaryArgb, secondaryArgb, opacity, timeSec)
                MATERIAL_FROSTED_GLASS -> createAgsl(FROSTED_GLASS_AGSL, sw, sh, tiltX, tiltY, primaryArgb, secondaryArgb, opacity)
                MATERIAL_GRADIENT -> LinearGradient(
                    -sw * 0.45f, -sh * 0.45f, sw * 0.45f, sh * 0.45f,
                    applyAlpha(primaryArgb, opacity), applyAlpha(secondaryArgb, opacity),
                    Shader.TileMode.CLAMP,
                )
                else -> null
            }
        }

        private fun createAgsl(
            src: String,
            w: Float,
            h: Float,
            tiltX: Float,
            tiltY: Float,
            primaryArgb: Int,
            secondaryArgb: Int,
            opacity: Float,
            timeSec: Float? = null,
        ): Shader? = runCatching {
            RuntimeShader(src).apply {
                setFloatUniform("uSize", w, h)
                setFloatUniform("uTilt", tiltX, tiltY)
                setFloatUniform("uTint", Color.red(primaryArgb) / 255f, Color.green(primaryArgb) / 255f, Color.blue(primaryArgb) / 255f, 1f)
                setFloatUniform("uAccent", Color.red(secondaryArgb) / 255f, Color.green(secondaryArgb) / 255f, Color.blue(secondaryArgb) / 255f, 1f)
                setFloatUniform("uOpacity", opacity.coerceIn(0.15f, 1f))
                if (timeSec != null) setFloatUniform("uTime", timeSec)
            }
        }.getOrNull()

        private fun resolveTypeface(fontFamily: Int, weight: Int, slantDeg: Float): Typeface {
            val base = when (fontFamily) {
                1 -> Typeface.SERIF
                2 -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
                3 -> Typeface.MONOSPACE
                4 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
                5 -> Typeface.create("serif", Typeface.BOLD)
                6 -> Typeface.create("cursive", Typeface.NORMAL)
                else -> Typeface.SANS_SERIF
            }
            return Typeface.create(base, weight.coerceIn(100, 900), abs(slantDeg) >= 6f && slantDeg > 0f)
        }

        private fun formatLockDate(date: Date, formatId: Int, locale: Locale): String {
            val pattern = when (formatId) {
                1 -> "EEEE · d MMM"
                2 -> "dd.MM.yyyy"
                3 -> "M/d (E)"
                else -> "EEE, MMM d"
            }
            val formatted = SimpleDateFormat(pattern, locale).format(date)
            return if (formatId == 1) formatted.uppercase(locale) else formatted
        }

        private fun dotMatrixRows(ch: Char): IntArray = when (ch) {
            '0' -> intArrayOf(0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110)
            '1' -> intArrayOf(0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110)
            '2' -> intArrayOf(0b01110, 0b10001, 0b00001, 0b00110, 0b01000, 0b10000, 0b11111)
            '3' -> intArrayOf(0b01110, 0b10001, 0b00001, 0b00110, 0b00001, 0b10001, 0b01110)
            '4' -> intArrayOf(0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010)
            '5' -> intArrayOf(0b11111, 0b10000, 0b11110, 0b00001, 0b00001, 0b10001, 0b01110)
            '6' -> intArrayOf(0b00110, 0b01000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110)
            '7' -> intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000)
            '8' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110)
            '9' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00010, 0b01100)
            ':' -> intArrayOf(0b00, 0b00, 0b11, 0b00, 0b11, 0b00, 0b00)
            else -> intArrayOf(0, 0, 0, 0, 0, 0, 0)
        }

        private fun buildWordClockLines(hour: Int, minute: Int, is24h: Boolean): List<String> {
            val ones = arrayOf(
                "ZERO", "ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN", "EIGHT", "NINE",
                "TEN", "ELEVEN", "TWELVE", "THIRTEEN", "FOURTEEN", "FIFTEEN", "SIXTEEN",
                "SEVENTEEN", "EIGHTEEN", "NINETEEN",
            )
            val tens = arrayOf("", "", "TWENTY", "THIRTY", "FORTY", "FIFTY")
            val hourWord = when {
                hour == 0 -> if (is24h) "ZERO" else "TWELVE"
                hour < 20 -> ones[hour]
                hour == 20 -> "TWENTY"
                else -> "TWENTY ${ones[hour - 20]}"
            }
            return when {
                minute == 0 -> listOf(hourWord, "O'CLOCK")
                minute < 10 -> listOf(hourWord, "OH ${ones[minute]}")
                minute < 20 -> listOf(hourWord, ones[minute])
                minute % 10 == 0 -> listOf(hourWord, tens[minute / 10])
                else -> listOf(hourWord, tens[minute / 10], ones[minute % 10])
            }
        }
    }
}
