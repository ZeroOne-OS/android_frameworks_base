/*
 * Copyright (C) 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.shade

import android.content.Context
import android.graphics.Point
import android.hardware.display.AmbientDisplayConfiguration
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.android.systemui.Dumpable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dock.DockManager
import com.android.systemui.dump.DumpManager
import com.android.systemui.keyguard.domain.interactor.DozeInteractor
import com.android.systemui.plugins.FalsingManager
import com.android.systemui.plugins.FalsingManager.LOW_PENALTY
import com.android.systemui.plugins.statusbar.StatusBarStateController
import com.android.systemui.power.domain.interactor.PowerInteractor
import com.android.systemui.settings.UserTracker
import com.android.systemui.tuner.TunerService
import com.android.systemui.tuner.TunerService.Tunable
import java.io.PrintWriter
import javax.inject.Inject
import kotlin.math.abs

/**
 * If tap and/or double tap to wake is enabled, this gestureListener will wake the display on
 * tap/double tap when the device is pulsing (AoD2) or transitioning to AoD. Taps are gated by the
 * proximity sensor and falsing manager.
 *
 * Touches go through the [NotificationShadeWindowViewController] when the device is dozing but the
 * screen is still ON and not in the true AoD display state. When the device is in the true AoD
 * display state, wake-ups are handled by [com.android.systemui.doze.DozeSensors].
 */
@SysUISingleton
class PulsingGestureListener
@Inject
constructor(
    private val context: Context,
    private val falsingManager: FalsingManager,
    private val dockManager: DockManager,
    private val powerInteractor: PowerInteractor,
    private val ambientDisplayConfiguration: AmbientDisplayConfiguration,
    private val statusBarStateController: StatusBarStateController,
    private val shadeLogger: ShadeLogger,
    private val dozeInteractor: DozeInteractor,
    private val userTracker: UserTracker,
    tunerService: TunerService,
    dumpManager: DumpManager
) : GestureDetector.SimpleOnGestureListener(), Dumpable {
    private val vibrator: Vibrator =
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    private var doubleTapEnabled = false
    private var singleTapEnabled = false
    private var doubleTapEnabledNative = false
    private var singleTapVibrate = false
    private var doubleTapVibrate = false

    init {
        val tunable = Tunable { key: String?, value: String? ->
            when (key) {
                Settings.Secure.DOUBLE_TAP_TO_WAKE ->
                    doubleTapEnabledNative = TunerService.parseIntegerSwitch(value, false)
                Settings.Secure.DOZE_DOUBLE_TAP_GESTURE ->
                    doubleTapEnabled =
                        ambientDisplayConfiguration.doubleTapGestureEnabled(userTracker.userId)
                Settings.Secure.DOZE_TAP_SCREEN_GESTURE ->
                    singleTapEnabled =
                        ambientDisplayConfiguration.tapGestureEnabled(userTracker.userId)
                Settings.Secure.DOZE_TAP_GESTURE_VIBRATE ->
                    singleTapVibrate =
                        ambientDisplayConfiguration.tapGestureVibrate(userTracker.userId)
                Settings.Secure.DOZE_DOUBLE_TAP_GESTURE_VIBRATE ->
                    doubleTapVibrate =
                        ambientDisplayConfiguration.doubleTapGestureVibrate(userTracker.userId)
            }
        }
        tunerService.addTunable(
            tunable,
            Settings.Secure.DOUBLE_TAP_TO_WAKE,
            Settings.Secure.DOZE_DOUBLE_TAP_GESTURE,
            Settings.Secure.DOZE_TAP_SCREEN_GESTURE,
            Settings.Secure.DOZE_TAP_GESTURE_VIBRATE,
            Settings.Secure.DOZE_DOUBLE_TAP_GESTURE_VIBRATE
        )

        dumpManager.registerDumpable(this)
    }

    /*
     * A tap on the dozing panel moves further between down and up than the regular touch slop
     * (8 dp) allows: on onyx a pulsing notification often ignored taps because the
     * GestureDetector took them for a scroll or the falsing tap classifier rejected them
     * ("dY too big for a tap: 43.0 vs 25.0"), and only the power key woke the screen. Taps that
     * reach the shade window while dozing are therefore measured here against a wider slop.
     */
    private val dozeTapSlop =
        ViewConfiguration.get(context).scaledTouchSlop * DOZE_TAP_SLOP_SCALE
    private var dozeDownX = 0f
    private var dozeDownY = 0f
    private var dozeDownTime = 0L
    private var dozeTapCandidate = false

    /**
     * Receives every touch event that reaches the shade window while dozing (the same events the
     * pulsing [GestureDetector] gets) and wakes the device on a single tap. A tap is one pointer,
     * shorter than a long press, that stays within [dozeTapSlop] of where it went down.
     */
    fun onDozingTouchEvent(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dozeDownX = e.x
                dozeDownY = e.y
                dozeDownTime = e.eventTime
                dozeTapCandidate = true
            }
            MotionEvent.ACTION_MOVE ->
                if (dozeTapCandidate && !isWithinDozeTapSlop(e)) dozeTapCandidate = false
            MotionEvent.ACTION_POINTER_DOWN,
            MotionEvent.ACTION_CANCEL -> dozeTapCandidate = false
            MotionEvent.ACTION_UP -> {
                if (
                    dozeTapCandidate &&
                        isWithinDozeTapSlop(e) &&
                        e.eventTime - dozeDownTime < ViewConfiguration.getLongPressTimeout()
                ) {
                    handleSingleTap(e.x, e.y, checkFalseTap = false)
                }
                dozeTapCandidate = false
            }
        }
    }

    private fun isWithinDozeTapSlop(e: MotionEvent): Boolean =
        abs(e.x - dozeDownX) < dozeTapSlop && abs(e.y - dozeDownY) < dozeTapSlop

    override fun onSingleTapUp(e: MotionEvent): Boolean {
        // The pulsing GestureDetector only runs while dozing, next to onDozingTouchEvent, which
        // handles its taps with the doze slop.
        return statusBarStateController.isDozing && singleTapEnabled
    }

    fun onSingleTapUp(x: Float, y: Float): Boolean = handleSingleTap(x, y, checkFalseTap = true)

    private fun handleSingleTap(x: Float, y: Float, checkFalseTap: Boolean): Boolean {
        val isNotDocked = !dockManager.isDocked
        shadeLogger.logSingleTapUp(statusBarStateController.isDozing, singleTapEnabled, isNotDocked)
        if (statusBarStateController.isDozing && singleTapEnabled && isNotDocked) {
            val proximityIsNotNear = !falsingManager.isProximityNear
            val isNotAFalseTap = !checkFalseTap || !falsingManager.isFalseTap(LOW_PENALTY)
            shadeLogger.logSingleTapUpFalsingState(proximityIsNotNear, isNotAFalseTap)
            if (proximityIsNotNear && isNotAFalseTap) {
                shadeLogger.d("Single tap handled, requesting centralSurfaces.wakeUpIfDozing")
                if (singleTapVibrate) wakeVibrate()
                dozeInteractor.setLastTapToWakePosition(Point(x.toInt(), y.toInt()))
                powerInteractor.wakeUpIfDozing("PULSING_SINGLE_TAP", PowerManager.WAKE_REASON_TAP)
            }

            return true
        }

        shadeLogger.d("onSingleTapUp event ignored")
        return false
    }

    /**
     * Receives [MotionEvent.ACTION_DOWN], [MotionEvent.ACTION_MOVE], and [MotionEvent.ACTION_UP]
     * motion events for a double tap.
     */
    override fun onDoubleTapEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_UP) {
            return false
        }

        return onDoubleTapEvent()
    }

    fun onDoubleTapEvent(): Boolean {
        // React to the [MotionEvent.ACTION_UP] event after double tap is detected. Falsing
        // checks MUST be on the ACTION_UP event.
        if (
            statusBarStateController.isDozing &&
                (doubleTapEnabled ||
                    singleTapEnabled ||
                    doubleTapEnabledNative ||
                    // A double tap has shown this pulse, so the next one wakes the device.
                    ambientDisplayConfiguration.pulseOnDoubleTapWakeKeyEnabled(
                        userTracker.userId
                    )) &&
                !falsingManager.isProximityNear &&
                !falsingManager.isFalseDoubleTap
        ) {
            if (doubleTapVibrate) wakeVibrate()
            powerInteractor.wakeUpIfDozing("PULSING_DOUBLE_TAP", PowerManager.WAKE_REASON_TAP)
            return true
        }

        return false
    }

    private fun wakeVibrate() {
        if (!vibrator.hasVibrator()) return
        var effect = VibrationEffect.createWaveform(longArrayOf(0, 100), -1)
        if (vibrator.areAllEffectsSupported(VibrationEffect.EFFECT_CLICK) ==
                Vibrator.VIBRATION_EFFECT_SUPPORT_YES) {
            effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        }
        vibrator.vibrate(
            effect,
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK)
        )
    }

    override fun dump(pw: PrintWriter, args: Array<out String>) {
        pw.println("singleTapEnabled=$singleTapEnabled")
        pw.println("doubleTapEnabled=$doubleTapEnabled")
        pw.println("doubleTapEnabledNative=$doubleTapEnabledNative")
        pw.println("singleTapVibrate=$singleTapVibrate")
        pw.println("doubleTapVibrate=$doubleTapVibrate")
        pw.println("isDocked=${dockManager.isDocked}")
        pw.println("isProxCovered=${falsingManager.isProximityNear}")
        pw.println("dozeTapSlop=$dozeTapSlop")
    }

    private companion object {
        /** The doze tap slop, as a multiple of the regular scaled touch slop (8 dp). */
        const val DOZE_TAP_SLOP_SCALE = 3f
    }
}
