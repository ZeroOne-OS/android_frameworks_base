/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone.charging

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.CrossWindowBlurListeners
import android.view.MotionEvent
import android.view.View
import android.view.animation.AnimationUtils
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.systemui.res.R
import com.android.systemui.shared.system.BlurUtils
import kotlin.math.min
import kotlin.math.roundToInt
import org.zeroone.support.charging.ChargingArt
import org.zeroone.support.charging.ChargingFrame

/**
 * The whole screen while the charger is being plugged in. What is behind is blurred and darkened, so
 * the animation can be read over anything. Touches go to what is behind, and send this away.
 */
@SuppressLint("ViewConstructor")
class ZeroOneChargingView(
    context: Context,
    private val frame: ChargingFrame,
    private val onEnd: (ZeroOneChargingView) -> Unit,
) : View(context) {
    private val art = ChargingArt()
    private val blurRadius = resources.getDimensionPixelSize(R.dimen.max_shade_window_blur_radius)
    private var blur: BackgroundBlurDrawable? = null

    /** When the first frame was drawn; the screen may still be turning on when this is added. */
    private var began = 0L

    /** The time in seconds at which something sent this away. */
    private var leftAt = Float.MAX_VALUE
    private var ended = false

    private val step =
        object : Runnable {
            override fun run() {
                if (ended) return
                val time = now()
                if (time >= ChargingArt.DURATION || time >= leftAt + LEAVE) {
                    ended = true
                    onEnd(this@ZeroOneChargingView)
                    return
                }
                blur?.setBlurRadius((blurRadius * presence(time)).roundToInt())
                invalidate()
                postOnAnimation(this)
            }
        }

    private fun now(): Float =
        if (began == 0L) 0f else (AnimationUtils.currentAnimationTimeMillis() - began) / 1000f

    /** 0 to 1: how much of this is there, on its way in and out. */
    private fun presence(time: Float): Float = min((time / ARRIVE).coerceIn(0f, 1f), remaining(time))

    private fun remaining(time: Float): Float {
        val atEnd = (ChargingArt.DURATION - time) / ChargingArt.FADE
        val sentAway = 1 - (time - leftAt) / LEAVE
        return min(atEnd, sentAway).coerceIn(0f, 1f)
    }

    /** Goes away now, without waiting for the end. */
    fun leave() {
        if (leftAt == Float.MAX_VALUE) leftAt = now()
    }

    /** The charger has said how fast it is. */
    fun onCharger(speedText: String, detail: String?) {
        if (speedText == (frame.speedText ?: frame.status) && detail == frame.detail) return
        frame.status = frame.speedText ?: frame.status
        frame.speedText = speedText
        frame.detail = detail
        frame.knownAt = now()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        frame.cornerRadius =
            display?.getRoundedCorner(android.view.RoundedCorner.POSITION_BOTTOM_LEFT)?.radius?.toFloat() ?: 0f
        if (BlurUtils.supportsBlursOnWindows() &&
            CrossWindowBlurListeners.getInstance().isCrossWindowBlurEnabled
        ) {
            blur = viewRootImpl?.createBackgroundBlurDrawable()
            blur?.setBlurRadius(0)
            background = blur
        }
        postOnAnimation(step)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(step)
        ended = true
        background = null
        blur = null
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) leave()
        return false
    }

    override fun onDraw(canvas: Canvas) {
        if (began == 0L) began = AnimationUtils.currentAnimationTimeMillis()
        val time = now()
        val shade = if (blur != null) SHADE_OVER_BLUR else SHADE
        canvas.drawColor((shade * presence(time) * 255).roundToInt() shl 24 or GROUND)
        frame.time = time
        val left = remaining(time)
        if (left < 1f) {
            val count = canvas.saveLayerAlpha(null, (left * 255).roundToInt())
            art.drawPlug(canvas, width.toFloat(), height.toFloat(), frame)
            canvas.restoreToCount(count)
        } else {
            art.drawPlug(canvas, width.toFloat(), height.toFloat(), frame)
        }
    }

    private companion object {
        /** Seconds */
        const val ARRIVE = 0.28f
        const val LEAVE = 0.2f

        const val GROUND = 0x0A080A

        /** White text stays readable over a white app with either. */
        const val SHADE_OVER_BLUR = 0.68f
        const val SHADE = 0.82f
    }
}
