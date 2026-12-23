/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** A circle in display pixels. */
internal data class Circle(val cx: Float, val cy: Float, val radius: Float)

/** What the user changed by hand, in tenths of a millimetre, with the phone held upright. */
internal data class RingTuning(val diameter: Int = 0, val x: Int = 0, val y: Int = 0)

/** A square window that holds the ring, and the ring inside of it. */
internal data class RingPlacement(
    val left: Int,
    val top: Int,
    val size: Int,
    val ring: Circle,
    val stroke: Float,
)

/** Where the battery ring goes. Nothing here depends on the display size setting (dpi). */
internal object CameraRingGeometry {
    private const val GAP_PX = 2f
    private const val TENTHS_MM_PER_INCH = 254f

    /**
     * The camera hole within the bounds of the display's cutout path.
     *
     * Most devices draw the hole itself. Some draw a box from the edge of the screen down to the
     * hole: the hole then sits at the inner end of that box.
     */
    fun hole(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        displayWidth: Int,
        displayHeight: Int,
    ): Circle {
        val w = right - left
        val h = bottom - top
        val cx = (left + right) / 2f
        val cy = (top + bottom) / 2f
        val r = min(w, h) / 2f
        return when {
            h > w && top <= 0f -> Circle(cx, bottom - r, r)
            h > w && bottom >= displayHeight -> Circle(cx, top + r, r)
            w > h && left <= 0f -> Circle(right - r, cy, r)
            w > h && right >= displayWidth -> Circle(left + r, cy, r)
            else -> Circle(cx, cy, max(w, h) / 2f)
        }
    }

    /** [rotation] is a Surface.ROTATION_ value: the tuning turns along with the camera. */
    fun place(
        hole: Circle,
        stroke: Float,
        tuning: RingTuning,
        rotation: Int,
        dpi: Float,
    ): RingPlacement {
        val px = dpi / TENTHS_MM_PER_INCH
        val dx = tuning.x * px
        val dy = tuning.y * px
        val (rx, ry) =
            when (rotation) {
                1 -> dy to -dx
                2 -> -dx to -dy
                3 -> -dy to dx
                else -> dx to dy
            }
        val radius =
            (hole.radius + GAP_PX + stroke / 2f + tuning.diameter * px / 2f).coerceAtLeast(stroke)
        val cx = hole.cx + rx
        val cy = hole.cy + ry
        val half = radius + stroke / 2f + 1f
        val left = floor(cx - half).toInt()
        val top = floor(cy - half).toInt()
        val size = ceil(half * 2f).toInt() + 1
        return RingPlacement(left, top, size, Circle(cx - left, cy - top, radius), stroke)
    }
}
