/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone

import android.app.StatusBarManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.hardware.input.InputManagerGlobal
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserHandle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import android.view.DisplayInfo
import android.view.Gravity
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.android.internal.util.ScreenshotHelper
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import org.json.JSONObject

/**
 * Unified SystemUI controller managing ZeroOne OS's optional visual overlays and edge gestures:
 *
 * - Battery ring around the punch-hole camera (the bar is [StatusBarBatteryBarView])
 * - Smart Pixels AMOLED Battery Extender (12% / 25% / 50% shifting checkerboard)
 * - One-Handed Edge Gestures (Good Lock OHO+ style straight / diagonal-up / diagonal-down)
 * - Action bridge for Back Tap screenshot & notification shade expansion
 *
 * Every overlay stays completely detached (zero WindowManager overhead) when turned off.
 */
@SysUISingleton
class ZeroOneOverlaysController @Inject constructor(
    private val context: Context,
) : CoreStartable {

    private val handler = Handler(Looper.getMainLooper())
    private val wm by lazy { context.getSystemService(WindowManager::class.java) }
    private val vibrator by lazy { context.getSystemService(Vibrator::class.java) }
    private val screenshotHelper by lazy { ScreenshotHelper(context) }
    private var torchCameraId: String? = null
    private var torchOn: Boolean = false

    // Battery ring state
    private var batteryRingOn = false
    private var batteryRingThicknessDp = 2
    private var batteryRingTuning = RingTuning()
    private var batteryRingPlacement: RingPlacement? = null
    private var batteryLevel = 100
    private var batteryCharging = false
    private var batteryRingView: BatteryRingOverlayView? = null
    private val displayManager by lazy { context.getSystemService(DisplayManager::class.java) }

    /** The camera moves within the display's coordinates when the screen turns. */
    private val ringDisplayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) updateBatteryRingOverlay()
        }
    }

    // Smart Pixels state
    private var smartPixelsMode = 0 // 0=off, 1=on, 2=auto on battery saver
    private var smartPixelsPct = 25
    private var powerSaveActive = false
    private var smartPixelsView: SmartPixelsOverlayView? = null
    private val shiftPixelsRunnable = object : Runnable {
        override fun run() {
            smartPixelsView?.shiftPhase()
            if (smartPixelsView != null) {
                handler.postDelayed(this, 60_000L)
            }
        }
    }

    // One-Handed Edge Gestures (OHO+)
    private var edgeEnabled = false
    private var edgeLeftStraight = "back"
    private var edgeLeftUp = "notifications"
    private var edgeLeftDown = "screenshot"
    private var edgeRightStraight = "back"
    private var edgeRightUp = "notifications"
    private var edgeRightDown = "screenshot"
    private var leftHandle: EdgeHandleView? = null
    private var rightHandle: EdgeHandleView? = null

    override fun start() {
        val pm = context.getSystemService(PowerManager::class.java)
        powerSaveActive = pm?.isPowerSaveMode == true

        reloadSettings()
        initTorchCallback()
        registerObservers()
        registerReceivers()
        applyAllOverlays()
    }

    private fun initTorchCallback() {
        runCatching {
            val cm = context.getSystemService(CameraManager::class.java) ?: return
            torchCameraId = cm.cameraIdList.firstOrNull {
                val cc = cm.getCameraCharacteristics(it)
                cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    cc.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
            cm.registerTorchCallback(
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        if (cameraId == torchCameraId) torchOn = enabled
                    }
                },
                handler,
            )
        }
    }

    private fun registerObservers() {
        val cr = context.contentResolver
        val obs = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                reloadSettings()
                applyAllOverlays()
            }
        }
        val keys = arrayOf(
            Settings.System.ZEROONE_BATTERY_BAR_MODE,
            Settings.System.ZEROONE_BATTERY_BAR_THICKNESS,
            Settings.System.ZEROONE_BATTERY_RING_SIZE,
            Settings.System.ZEROONE_BATTERY_RING_X,
            Settings.System.ZEROONE_BATTERY_RING_Y,
            Settings.System.ZEROONE_SMART_PIXELS_MODE,
            Settings.System.ZEROONE_SMART_PIXELS_PCT,
            Settings.System.ZEROONE_EDGE_GESTURES_CONFIG,
        )
        keys.forEach { k ->
            cr.registerContentObserver(Settings.System.getUriFor(k), false, obs, UserHandle.USER_ALL)
        }
    }

    private fun registerReceivers() {
        val sysFilter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        context.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val act = intent?.action ?: return
                    when (act) {
                        Intent.ACTION_BATTERY_CHANGED -> {
                            val raw = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, batteryLevel)
                            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                            batteryLevel = if (scale > 0) (raw * 100 / scale).coerceIn(0, 100) else batteryLevel
                            batteryCharging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                            batteryRingView?.updateState(batteryLevel, batteryCharging)
                        }
                        PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                            val pm = context.getSystemService(PowerManager::class.java)
                            powerSaveActive = pm?.isPowerSaveMode == true
                            updateSmartPixelsOverlay()
                        }
                    }
                }
            },
            sysFilter,
            Context.RECEIVER_EXPORTED,
        )

        // Action bridge restricted to system/privileged senders holding WRITE_SECURE_SETTINGS.
        val actionFilter = IntentFilter().apply {
            addAction("org.zeroone.action.TAKE_SCREENSHOT")
            addAction("org.zeroone.action.EXPAND_NOTIFICATIONS")
        }
        context.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    when (intent?.action) {
                        "org.zeroone.action.TAKE_SCREENSHOT" -> takeScreenshot()
                        "org.zeroone.action.EXPAND_NOTIFICATIONS" -> expandNotifications()
                    }
                }
            },
            actionFilter,
            android.Manifest.permission.WRITE_SECURE_SETTINGS,
            handler,
            Context.RECEIVER_EXPORTED,
        )
    }

    private fun reloadSettings() {
        val cr = context.contentResolver
        batteryRingOn = Settings.System.getIntForUser(
            cr, Settings.System.ZEROONE_BATTERY_BAR_MODE, 0, UserHandle.USER_CURRENT
        ) == BATTERY_MODE_RING
        batteryRingThicknessDp = Settings.System.getIntForUser(
            cr, Settings.System.ZEROONE_BATTERY_BAR_THICKNESS, 2, UserHandle.USER_CURRENT
        ).coerceIn(1, 5)
        fun tenthsMm(key: String, range: IntRange) =
            Settings.System.getIntForUser(cr, key, 0, UserHandle.USER_CURRENT).coerceIn(range)
        batteryRingTuning = RingTuning(
            diameter = tenthsMm(Settings.System.ZEROONE_BATTERY_RING_SIZE, -20..40),
            x = tenthsMm(Settings.System.ZEROONE_BATTERY_RING_X, -30..30),
            y = tenthsMm(Settings.System.ZEROONE_BATTERY_RING_Y, -30..30),
        )

        smartPixelsMode = Settings.System.getIntForUser(
            cr, Settings.System.ZEROONE_SMART_PIXELS_MODE, 0, UserHandle.USER_CURRENT
        ).coerceIn(0, 2)
        smartPixelsPct = Settings.System.getIntForUser(
            cr, Settings.System.ZEROONE_SMART_PIXELS_PCT, 25, UserHandle.USER_CURRENT
        ).let { if (it in setOf(12, 25, 50)) it else 25 }

        val edgeRaw = Settings.System.getStringForUser(
            cr, Settings.System.ZEROONE_EDGE_GESTURES_CONFIG, UserHandle.USER_CURRENT
        ).orEmpty()
        val ej = runCatching { JSONObject(edgeRaw) }.getOrElse { JSONObject() }
        edgeEnabled = ej.optBoolean("enabled", false)
        edgeLeftStraight = ej.optString("leftStraight", "back")
        edgeLeftUp = ej.optString("leftUp", "notifications")
        edgeLeftDown = ej.optString("leftDown", "screenshot")
        edgeRightStraight = ej.optString("rightStraight", "back")
        edgeRightUp = ej.optString("rightUp", "notifications")
        edgeRightDown = ej.optString("rightDown", "screenshot")
    }

    private fun applyAllOverlays() {
        updateBatteryRingOverlay()
        updateSmartPixelsOverlay()
        updateEdgeHandles()
    }

    // ==================== #9 BATTERY RING ====================

    private fun updateBatteryRingOverlay() {
        val manager = wm ?: return
        if (!batteryRingOn) {
            batteryRingView?.let {
                displayManager?.unregisterDisplayListener(ringDisplayListener)
                runCatching { manager.removeViewImmediate(it) }
            }
            batteryRingView = null
            batteryRingPlacement = null
            return
        }
        val placement = placeBatteryRing() ?: return
        val view = batteryRingView
        if (view == null) {
            val newView = BatteryRingOverlayView(context)
            val lp = passiveOverlayParams("ZeroOneBatteryRing", placement.size, placement.size)
            lp.x = placement.left
            lp.y = placement.top
            runCatching {
                manager.addView(newView, lp)
                batteryRingView = newView
                displayManager?.registerDisplayListener(
                    ringDisplayListener, handler, DisplayManager.EVENT_TYPE_DISPLAY_CHANGED
                )
            }
        } else if (placement != batteryRingPlacement) {
            val lp = view.layoutParams as? WindowManager.LayoutParams ?: return
            lp.width = placement.size
            lp.height = placement.size
            lp.x = placement.left
            lp.y = placement.top
            runCatching { manager.updateViewLayout(view, lp) }
        }
        batteryRingPlacement = placement
        batteryRingView?.setRing(placement.ring, placement.stroke)
        batteryRingView?.updateState(batteryLevel, batteryCharging)
    }

    /** Fits the ring to the camera hole itself, not to the larger box that apps keep clear. */
    private fun placeBatteryRing(): RingPlacement? {
        val info = DisplayInfo()
        val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        if (!display.getDisplayInfo(info)) return null
        // The panel's own density: the ring must not grow with the display size setting
        val density = DisplayMetrics.DENSITY_DEVICE_STABLE / DisplayMetrics.DENSITY_DEFAULT.toFloat()
        val bounds = RectF()
        info.displayCutout?.cutoutPath?.computeBounds(bounds, true)
        val hole = if (bounds.isEmpty) {
            Circle(info.logicalWidth / 2f, 18f * density, 11f * density)
        } else {
            CameraRingGeometry.hole(
                bounds.left, bounds.top, bounds.right, bounds.bottom,
                info.logicalWidth, info.logicalHeight,
            )
        }
        return CameraRingGeometry.place(
            hole = hole,
            stroke = (batteryRingThicknessDp * density).coerceAtLeast(2f),
            tuning = batteryRingTuning,
            rotation = info.rotation,
            dpi = info.physicalYDpi,
        )
    }

    /**
     * A window that is only there to be seen.
     *
     * It has to be a trusted overlay: the input dispatcher drops every touch on an app below an
     * untrusted window of another app, even if that window takes no touches and is see-through.
     */
    private fun passiveOverlayParams(name: String, width: Int, height: Int) =
        WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_STATUS_BAR_SUB_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            privateFlags = privateFlags or WindowManager.LayoutParams.PRIVATE_FLAG_NO_MOVE_ANIMATION
            setFitInsetsTypes(0)
            setTrustedOverlay()
            title = name
        }

    // ==================== #10 SMART PIXELS AMOLED EXTENDER ====================

    private fun updateSmartPixelsOverlay() {
        val manager = wm ?: return
        val shouldShow = smartPixelsMode == 1 || (smartPixelsMode == 2 && powerSaveActive)
        if (!shouldShow) {
            handler.removeCallbacks(shiftPixelsRunnable)
            smartPixelsView?.let { runCatching { manager.removeViewImmediate(it) } }
            smartPixelsView = null
            return
        }
        if (smartPixelsView == null) {
            val view = SmartPixelsOverlayView(context)
            val lp = passiveOverlayParams(
                "ZeroOneSmartPixels",
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
            )
            runCatching {
                manager.addView(view, lp)
                smartPixelsView = view
                handler.removeCallbacks(shiftPixelsRunnable)
                handler.postDelayed(shiftPixelsRunnable, 60_000L)
            }
        }
        smartPixelsView?.setDensityPercent(smartPixelsPct)
    }

    // ==================== #15 ONE-HANDED EDGE GESTURES (OHO+) ====================

    private fun updateEdgeHandles() {
        val manager = wm ?: return
        if (!edgeEnabled) {
            leftHandle?.let { runCatching { manager.removeViewImmediate(it) } }
            rightHandle?.let { runCatching { manager.removeViewImmediate(it) } }
            leftHandle = null
            rightHandle = null
            return
        }
        val dm = context.resources.displayMetrics
        val handleW = (18f * dm.density).toInt()
        val handleH = (dm.heightPixels * 0.38f).toInt()
        val yOffset = (dm.heightPixels * 0.14f).toInt()

        if (leftHandle == null) {
            val v = EdgeHandleView(context, isLeft = true) { dir ->
                val act = when (dir) {
                    1 -> edgeLeftUp
                    -1 -> edgeLeftDown
                    else -> edgeLeftStraight
                }
                performEdgeAction(act)
            }
            val lp = WindowManager.LayoutParams(
                handleW,
                handleH,
                WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.START or Gravity.BOTTOM
                y = yOffset
                title = "ZeroOneEdgeLeft"
            }
            runCatching {
                manager.addView(v, lp)
                leftHandle = v
            }
        }
        if (rightHandle == null) {
            val v = EdgeHandleView(context, isLeft = false) { dir ->
                val act = when (dir) {
                    1 -> edgeRightUp
                    -1 -> edgeRightDown
                    else -> edgeRightStraight
                }
                performEdgeAction(act)
            }
            val lp = WindowManager.LayoutParams(
                handleW,
                handleH,
                WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.END or Gravity.BOTTOM
                y = yOffset
                title = "ZeroOneEdgeRight"
            }
            runCatching {
                manager.addView(v, lp)
                rightHandle = v
            }
        }
    }

    private fun performEdgeAction(action: String) {
        if (action.isBlank() || action == "none") return
        runCatching {
            vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        }
        when (action) {
            "back" -> injectKey(KeyEvent.KEYCODE_BACK)
            "home" -> injectKey(KeyEvent.KEYCODE_HOME)
            "recents" -> injectKey(KeyEvent.KEYCODE_APP_SWITCH)
            "notifications", "notif" -> expandNotifications()
            "screenshot" -> takeScreenshot()
            "torch" -> toggleTorch()
            "camera" -> openCamera()
            "play_pause" -> togglePlayback()
        }
    }

    private fun injectKey(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        val im = InputManagerGlobal.getInstance()
        runCatching {
            im.injectInputEvent(
                KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM),
                InputManager.INJECT_INPUT_EVENT_MODE_ASYNC,
            )
            im.injectInputEvent(
                KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, 0,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM),
                InputManager.INJECT_INPUT_EVENT_MODE_ASYNC,
            )
        }
    }

    private fun expandNotifications() {
        runCatching {
            context.getSystemService(StatusBarManager::class.java)?.expandNotificationsPanel()
        }
    }

    private fun openCamera() {
        runCatching {
            context.startActivityAsUser(
                Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                UserHandle.CURRENT,
            )
        }
    }

    private fun togglePlayback() {
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java) ?: return
            val now = SystemClock.uptimeMillis()
            for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                audio.dispatchMediaKeyEvent(
                    KeyEvent(now, now, action, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0)
                )
            }
        }
    }

    private fun takeScreenshot() {
        runCatching {
            screenshotHelper.takeScreenshot(
                WindowManager.ScreenshotSource.SCREENSHOT_OTHER, handler, null
            )
        }
    }

    private fun toggleTorch() {
        runCatching {
            val cm = context.getSystemService(CameraManager::class.java) ?: return
            val id = torchCameraId ?: cm.cameraIdList.firstOrNull {
                val cc = cm.getCameraCharacteristics(it)
                cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    cc.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: return
            torchCameraId = id
            cm.setTorchMode(id, !torchOn)
        }
    }
}

/** [Settings.System.ZEROONE_BATTERY_BAR_MODE]: 1 is the bar, see [StatusBarBatteryBarView]. */
private const val BATTERY_MODE_RING = 2

private class BatteryRingOverlayView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x26FFFFFF
        style = Paint.Style.STROKE
    }
    private var ring = Circle(0f, 0f, 0f)
    private var level = 100
    private var charging = false

    fun setRing(ring: Circle, strokePx: Float) {
        this.ring = ring
        paint.strokeWidth = strokePx
        trackPaint.strokeWidth = strokePx
        invalidate()
    }

    fun updateState(level: Int, charging: Boolean) {
        this.level = level.coerceIn(0, 100)
        this.charging = charging
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        paint.color = when {
            charging -> 0xFF5AC8C0.toInt()
            level <= 20 -> 0xFFF38BA8.toInt()
            level <= 45 -> 0xFFF6C177.toInt()
            else -> 0xFF6EE7A0.toInt()
        }
        val (cx, cy, r) = ring
        canvas.drawCircle(cx, cy, r, trackPaint)
        canvas.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * (level / 100f), false, paint)
    }
}

private class SmartPixelsOverlayView(context: Context) : View(context) {
    private val paint = Paint()
    private var pct = 25
    private var phase = 0

    fun setDensityPercent(percent: Int) {
        if (pct == percent && paint.shader != null) return
        pct = percent
        rebuildPattern()
    }

    fun shiftPhase() {
        phase = (phase + 1) % 4
        rebuildPattern()
    }

    private fun rebuildPattern() {
        val tile = when (pct) {
            50 -> 2
            12 -> 4
            else -> 2
        }
        val bmp = Bitmap.createBitmap(tile, tile, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        when (pct) {
            50 -> {
                val p = phase % 2
                bmp.setPixel(p, 0, Color.BLACK)
                bmp.setPixel(1 - p, 1, Color.BLACK)
            }
            12 -> {
                val x = phase % 4
                val y = (phase / 2) % 4
                bmp.setPixel(x, y, Color.BLACK)
                bmp.setPixel((x + 2) % 4, (y + 2) % 4, Color.BLACK)
            }
            else -> { // 25%
                val x = phase % 2
                val y = (phase / 2) % 2
                bmp.setPixel(x, y, Color.BLACK)
            }
        }
        paint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (paint.shader == null) rebuildPattern()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}

private class EdgeHandleView(
    context: Context,
    private val isLeft: Boolean,
    private val onSwipe: (direction: Int) -> Unit, // 1 = diag up, 0 = straight, -1 = diag down
) : View(context) {

    private var downX = 0f
    private var downY = 0f
    private var triggered = false
    private val thresholdPx = 42f * resources.displayMetrics.density

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                triggered = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (triggered) return true
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                val inward = if (isLeft) dx else -dx
                if (inward > thresholdPx && hypot(dx.toDouble(), dy.toDouble()) > thresholdPx) {
                    triggered = true
                    val angleDeg = Math.toDegrees(atan2((-dy).toDouble(), inward.toDouble()))
                    val dir = when {
                        angleDeg > 25.0 -> 1
                        angleDeg < -25.0 -> -1
                        else -> 0
                    }
                    onSwipe(dir)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                triggered = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
