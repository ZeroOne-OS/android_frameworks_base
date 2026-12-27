/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.statusbar.policy.networkspeed

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import kotlin.math.ceil
import org.zeroone.support.speed.SpeedArt
import org.zeroone.support.speed.SpeedColors
import org.zeroone.support.speed.SpeedLook
import org.zeroone.support.speed.SpeedTraffic

/** Draws the speed in the look the user has chosen. As wide as it needs to be. */
class SpeedIndicatorView(context: Context) : View(context) {
    private val art = SpeedArt()
    private val unit = resources.displayMetrics.density
    private var traffic = SpeedTraffic(emptyList())
    private var look = SpeedLook()
    private var ink = Color.WHITE
    private var colors = SpeedColors.of(context, ink, themed = false)
    private var wide = 0

    /** When the numbers changed, or 0 when nothing moves. */
    private var changedAt = 0L

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(traffic: SpeedTraffic, look: SpeedLook) {
        if (traffic == this.traffic && look == this.look && wide > 0) return
        this.traffic = traffic
        this.look = look
        // The wallpaper may have changed too
        colors = SpeedColors.of(context, ink, look.themed)
        val now = ceil(art.width(unit, look, traffic)).toInt()
        if (now != wide) {
            wide = now
            requestLayout()
        }
        changedAt =
            if (look.style.moves && ValueAnimator.areAnimatorsEnabled()) SystemClock.uptimeMillis() else 0L
        invalidate()
    }

    fun setInk(color: Int) {
        if (color == ink) return
        ink = color
        colors = SpeedColors.of(context, ink, look.themed)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val high = ceil(HEIGHT * unit * look.size / 100f).toInt()
        setMeasuredDimension(wide, resolveSize(high, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val progress =
            if (changedAt == 0L) 1f
            else ((SystemClock.uptimeMillis() - changedAt) / MOVE_MS).coerceIn(0f, 1f)
        art.draw(canvas, width.toFloat(), height / 2f, unit, look, traffic, colors, progress)
        // A few frames after every change, and then none: this is always on the screen
        if (progress < 1f) postInvalidateDelayed(FRAME_MS)
    }

    private companion object {
        /** In dp, at the normal size. */
        const val HEIGHT = 20f
        const val MOVE_MS = 450f
        const val FRAME_MS = 28L
    }
}
