/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.pipeline.battery.ui.composable

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.hypot
import kotlin.math.min

/**
 * The charge level inside a battery icon, as large as the icon allows.
 *
 * The size comes from the ink of the digits, not from a font size, so it fills the icon the same
 * way at every status bar height and with every system font. All levels with the same number of
 * digits get the same size.
 */
internal class BatteryLevelText {
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = Typeface.create(Typeface.DEFAULT, /* weight= */ 800, /* italic= */ false)
        }
    private val reference = Rect()
    private val ink = Rect()
    private var text = ""
    private var scale = 0f

    /**
     * Sizes [level] to fit [maxWidth] x [maxHeight] and, inside a round icon, a circle of
     * [maxDiagonal]. [condense] below 1 narrows the digits to make them taller in a narrow box.
     */
    fun fit(
        level: Int,
        maxWidth: Float,
        maxHeight: Float,
        maxDiagonal: Float = Float.MAX_VALUE,
        condense: Float = 1f,
    ) {
        text = level.toString()
        paint.textScaleX = condense
        paint.textSize = MEASURE_SIZE
        paint.getTextBounds("8".repeat(text.length), 0, text.length, reference)
        paint.getTextBounds(text, 0, text.length, ink)
        val w = reference.width().coerceAtLeast(1).toFloat()
        val h = reference.height().coerceAtLeast(1).toFloat()
        scale = min(min(maxWidth / w, maxHeight / h), maxDiagonal / hypot(w, h))
    }

    /** Draws the fitted level with its ink centered on ([cx], [cy]). */
    fun draw(scope: DrawScope, cx: Float, cy: Float, color: Color) {
        prepare()
        paint.color = color.toArgb()
        drawInk(scope, cx, cy)
    }

    /**
     * Clears a rim of [width] around the level, so it reads on top of other marks. Needs a layer
     * of its own below, see the offscreen compositing of [BatteryLayout].
     */
    fun clearRim(scope: DrawScope, cx: Float, cy: Float, width: Float) {
        prepare()
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = width * 2f
        paint.xfermode = CLEAR
        drawInk(scope, cx, cy)
        paint.xfermode = null
        paint.style = Paint.Style.FILL
    }

    private fun prepare() {
        paint.textSize = MEASURE_SIZE * scale
    }

    private fun drawInk(scope: DrawScope, cx: Float, cy: Float) {
        scope.drawContext.canvas.nativeCanvas.drawText(
            text,
            cx - ink.exactCenterX() * scale,
            cy - reference.exactCenterY() * scale,
            paint,
        )
    }

    private companion object {
        /** Large, so that the whole-pixel bounds are exact enough to scale down. */
        const val MEASURE_SIZE = 200f
        val CLEAR = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
}

/** Height of the digits in the stock icon: 9 of the 13 units of the frame. */
internal const val LEVEL_HEIGHT = 9f / 13f
