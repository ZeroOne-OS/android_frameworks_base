/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone.charging

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Handler
import android.os.UserHandle
import android.provider.Settings
import android.text.format.Formatter
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import com.android.settingslib.fuelgauge.BatteryStatus
import com.android.systemui.CoreStartable
import com.android.systemui.charging.dagger.ChargingRippleUiThread
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.keyguard.ScreenLifecycle
import com.android.systemui.keyguard.WakefulnessLifecycle
import com.android.systemui.res.R
import com.android.systemui.statusbar.commandline.Command
import com.android.systemui.statusbar.commandline.CommandRegistry
import com.android.systemui.statusbar.policy.BatteryController
import com.android.systemui.util.time.SystemClock
import java.io.PrintWriter
import java.util.concurrent.Executor
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.min
import org.zeroone.support.charging.ChargingColors
import org.zeroone.support.charging.ChargingFrame
import org.zeroone.support.charging.ChargingStyle

private const val TAG = "ZeroOneCharging"

/** The screen may take this long to turn on; after that the moment has passed. */
private const val WAIT_FOR_SCREEN_MS = 3000L

/** A loose cable must not play it again and again: the pause doubles with every try. */
private const val PAUSE_MS = 2000L
private const val MAX_PAUSE_DOUBLINGS = 3

/** Chargers agree on a voltage and a current one to two seconds after they are plugged in. */
private val ASK_CHARGER_AFTER_MS = longArrayOf(1100L, 2000L)

private const val FAST_WATTS = 15f
private const val TURBO_WATTS = 30f

/**
 * Plays the animation of plugging in the charger, wired or wireless, and tells the lock screen when
 * the phone is charging ([ZeroOneChargingState]). It is the only one to do so: AOSP's own ripples
 * for wired and for wireless charging are not used.
 */
@SysUISingleton
class ZeroOneChargingController
@Inject
constructor(
    private val context: Context,
    private val windowManager: WindowManager,
    private val batteryController: BatteryController,
    private val wakefulnessLifecycle: WakefulnessLifecycle,
    private val screenLifecycle: ScreenLifecycle,
    private val commandRegistry: CommandRegistry,
    private val systemClock: SystemClock,
    @Main private val mainHandler: Handler,
    @Background private val bgExecutor: Executor,
    @ChargingRippleUiThread private val uiHandler: Handler,
) : CoreStartable {
    private var known = false
    private var pluggedIn = false
    private var waiting = false
    private var lastPlug = Long.MIN_VALUE / 2
    private var doublings = 0

    /** Only on the thread of [uiHandler]. */
    private var view: ZeroOneChargingView? = null

    /** How fast the last charge was, for the pace of the next animation until its own is known. */
    @Volatile private var lastSpeed = 1

    private val giveUp = Runnable { waiting = false }

    private val batteryCallback =
        object : BatteryController.BatteryStateChangeCallback {
            override fun onBatteryLevelChanged(level: Int, nowPluggedIn: Boolean, charging: Boolean) {
                ZeroOneChargingState.level.intValue = level.coerceIn(0, 100)
                ZeroOneChargingState.charging.value = nowPluggedIn && charging
                // The first call only tells how it has been all along
                val plugged = known && nowPluggedIn && !pluggedIn
                val unplugged = pluggedIn && !nowPluggedIn
                known = true
                pluggedIn = nowPluggedIn
                if (plugged && !batteryController.isChargingSourceDock) onPlugged()
                if (unplugged) sendAway()
            }
        }

    private val wakefulnessObserver =
        object : WakefulnessLifecycle.Observer {
            override fun onStartedWakingUp() = playIfVisible()

            override fun onFinishedWakingUp() = playIfVisible()

            override fun onStartedGoingToSleep() = sendAway()
        }

    private val screenObserver =
        object : ScreenLifecycle.Observer {
            override fun onScreenTurnedOn() = playIfVisible()
        }

    override fun start() {
        readStyle()
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(ChargingStyle.SETTING),
            false,
            object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) = readStyle()
            },
            UserHandle.USER_ALL,
        )
        wakefulnessLifecycle.addObserver(wakefulnessObserver)
        screenLifecycle.addObserver(screenObserver)
        batteryController.addCallback(batteryCallback)
        commandRegistry.registerCommand("charging-animation") { PlayCommand() }
    }

    private fun readStyle() {
        ZeroOneChargingState.style.value =
            ChargingStyle.of(
                Settings.System.getIntForUser(
                    context.contentResolver,
                    ChargingStyle.SETTING,
                    ChargingStyle.DEFAULT.id,
                    UserHandle.USER_CURRENT,
                )
            )
    }

    private fun onPlugged() {
        // Another user may have chosen another one
        readStyle()
        if (ZeroOneChargingState.style.value == ChargingStyle.NONE) return
        val now = systemClock.elapsedRealtime()
        val tooSoon = now - lastPlug <= PAUSE_MS shl doublings
        lastPlug = now
        doublings = if (tooSoon) min(MAX_PAUSE_DOUBLINGS, doublings + 1) else 0
        if (tooSoon) return
        waiting = true
        mainHandler.removeCallbacks(giveUp)
        mainHandler.postDelayed(giveUp, WAIT_FOR_SCREEN_MS)
        playIfVisible()
    }

    /** Plugging in turns the screen on, which takes a while: nothing of it must be missed. */
    private fun playIfVisible() {
        if (!waiting || screenLifecycle.screenState != ScreenLifecycle.SCREEN_ON) return
        val wakefulness = wakefulnessLifecycle.wakefulness
        if (wakefulness != WakefulnessLifecycle.WAKEFULNESS_AWAKE &&
            wakefulness != WakefulnessLifecycle.WAKEFULNESS_WAKING
        ) {
            return
        }
        waiting = false
        mainHandler.removeCallbacks(giveUp)
        play()
    }

    private fun play() {
        val style = ZeroOneChargingState.style.value
        // Nobody who has turned animations off wants this one
        if (style == ChargingStyle.NONE || !ValueAnimator.areAnimatorsEnabled()) return
        val frame =
            ChargingFrame(style, ChargingColors.of(context)).apply {
                level = ZeroOneChargingState.level.intValue
                speed = lastSpeed
                status = context.getString(chargingText(0, level))
                val port = port()
                portX = port.first
                portY = port.second
            }
        uiHandler.post { show(frame) }
    }

    private fun show(frame: ChargingFrame) {
        if (view != null) return
        val next = ZeroOneChargingView(context, frame, ::hide)
        try {
            windowManager.addView(next, layoutParams())
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot show the charging animation", e)
            return
        }
        view = next
        mainHandler.post { ZeroOneChargingState.plugShowing.value = true }
        if (frame.level < 100) {
            ASK_CHARGER_AFTER_MS.forEach { delay ->
                uiHandler.postDelayed({ if (view === next) bgExecutor.execute { askCharger(next, frame.level) } }, delay)
            }
        }
    }

    private fun hide(shown: ZeroOneChargingView) {
        if (view !== shown) return
        view = null
        try {
            windowManager.removeViewImmediate(shown)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "The charging animation is gone already", e)
        }
        mainHandler.post { ZeroOneChargingState.plugShowing.value = false }
    }

    private fun sendAway() {
        waiting = false
        mainHandler.removeCallbacks(giveUp)
        uiHandler.post { view?.leave() }
    }

    /** On a background thread. */
    private fun askCharger(asking: ZeroOneChargingView, level: Int) {
        val battery =
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val manager = context.getSystemService(BatteryManager::class.java) ?: return
        val microamperes = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val millivolts = battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        val watts =
            if (microamperes == Int.MIN_VALUE) 0f else abs(microamperes.toLong()) * millivolts / 1e9f
        val told = BatteryStatus(battery).getChargingSpeed(context)
        val speed =
            when {
                told == BatteryStatus.CHARGING_OEM || watts >= TURBO_WATTS -> 2
                told == BatteryStatus.CHARGING_FAST || watts >= FAST_WATTS -> 1
                else -> 0
            }
        lastSpeed = speed
        val left = manager.computeChargeTimeRemaining()
        val detail =
            if (left > 0) {
                context.getString(
                    com.android.settingslib.R.string.power_remaining_charging_duration_only,
                    Formatter.formatShortElapsedTimeRoundingUpToMinutes(context, left),
                )
            } else {
                null
            }
        val text = context.getString(chargingText(speed, level))
        uiHandler.post { if (view === asking) asking.onCharger(text, detail) }
    }

    private fun chargingText(speed: Int, level: Int): Int =
        when {
            level >= 100 -> com.android.settingslib.R.string.battery_info_status_full_charged
            speed == 2 -> R.string.zeroone_turbo_charging
            speed == 1 -> com.android.settingslib.R.string.battery_info_status_charging_fast_v2
            else -> com.android.settingslib.R.string.battery_info_status_charging
        }

    /** Where the current comes in, as a part of the width and height of the screen as it is held. */
    private fun port(): Pair<Float, Float> {
        // A wireless charger is behind the middle of the phone
        if (batteryController.isPluggedInWireless) return 0.5f to 0.5f
        val x = context.resources.getFloat(R.dimen.physical_charger_port_location_normalized_x)
        val y = context.resources.getFloat(R.dimen.physical_charger_port_location_normalized_y)
        return when (context.display?.rotation) {
            Surface.ROTATION_90 -> y to 1 - x
            Surface.ROTATION_180 -> 1 - x to 1 - y
            Surface.ROTATION_270 -> 1 - y to x
            else -> x to y
        }
    }

    private fun layoutParams() =
        WindowManager.LayoutParams().apply {
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = WindowManager.LayoutParams.MATCH_PARENT
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            format = PixelFormat.TRANSLUCENT
            type = WindowManager.LayoutParams.TYPE_KEYGUARD_DIALOG
            fitInsetsTypes = 0
            title = "ZeroOne Charging Animation"
            packageName = context.opPackageName
            flags =
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            setTrustedOverlay()
        }

    private inner class PlayCommand : Command {
        override fun execute(pw: PrintWriter, args: List<String>) = play()

        override fun help(pw: PrintWriter) {
            pw.println("Usage: adb shell cmd statusbar charging-animation")
        }
    }
}
