/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.axdynamicbar.shared

import android.graphics.Rect
import android.util.Log
import android.view.CompositionSamplingListener
import android.view.Display
import android.view.SurfaceControl
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext

/** The colors of what stands on a card, chosen for the ground the card really has. */
@Immutable
internal data class CardInk(val text: Color) {
    val secondary: Color
        get() = text.copy(alpha = text.alpha * 0.80f)

    /** Lifts a button off the ground, darker or lighter than it. */
    val overlay: Color
        get() = text.copy(alpha = text.alpha * 0.12f)
}

/** Takes the place of the text colors of the theme; null where the theme knows best. */
internal val LocalCardInk = compositionLocalOf<CardInk?> { null }

private val DARK_INK = Color(0xFF101319)
private val LIGHT_INK = Color(0xFFF7F8FA)

/** The least contrast of small text to its ground (WCAG AA). */
private const val READABLE = 4.5f

/** How much better the other color must be to change: a page that scrolls must not make it flicker. */
private const val CLEARLY_BETTER = 1.1f

private const val INK_FADE_MS = 150
private const val SETTLE_MS = 150L
private const val FRAME_MS = 16L

/** [fill] over something as bright as [luma]: 0 is black, 1 is white. */
private fun groundOf(fill: Color, luma: Float): Color =
    fill.compositeOver(luma.coerceIn(0f, 1f).let { Color(it, it, it) })

private fun contrast(a: Color, b: Color): Float {
    val first = a.luminance() + 0.05f
    val second = b.luminance() + 0.05f
    return maxOf(first, second) / minOf(first, second)
}

/**
 * Text colors for a card that lets the blurred screen shine through its [fill]. A dark card that is
 * hardly opaque is light over a light app, whatever the theme of the system is.
 *
 * @param fill the color laid over the blur, null when the card is not see-through
 * @param own the text color of the theme, kept whenever it can be read
 * @param bounds where the card is on the screen
 * @return null when [own] can be read over anything, which needs no look at the screen
 */
@Composable
internal fun rememberCardInk(fill: Color?, own: Color, bounds: () -> Rect?): CardInk? {
    val unsure =
        remember(fill, own) {
            fill != null &&
                (contrast(own, groundOf(fill, 0f)) < READABLE ||
                    contrast(own, groundOf(fill, 1f)) < READABLE)
        }
    val luma = rememberBackdropLuma(unsure, bounds)
    if (!unsure || fill == null) return null

    val other = if (own.luminance() > 0.5f) DARK_INK else LIGHT_INK
    val last = remember(own) { arrayOf(own) }
    val ink =
        remember(fill, own, luma) {
            val now = last[0]
            if (luma != null) {
                val ground = groundOf(fill, luma)
                val next = if (now == own) other else own
                if (contrast(next, ground) > contrast(now, ground) * CLEARLY_BETTER) last[0] = next
            }
            last[0]
        }
    val text by animateColorAsState(ink, tween(INK_FADE_MS), label = "island_ink")
    return CardInk(text)
}

/**
 * How bright the screen is behind this window inside [bounds], 0..1. The compositor measures it, as
 * it does for the gesture handle, and only when something there has changed.
 */
@Composable
private fun rememberBackdropLuma(active: Boolean, bounds: () -> Rect?): Float? {
    val view = LocalView.current
    val area by rememberUpdatedState(bounds)
    var luma by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(view, active) {
        luma = null
        // The compositor only samples the default display
        if (!active || view.display?.displayId != Display.DEFAULT_DISPLAY) return@LaunchedEffect
        val listener =
            object : CompositionSamplingListener(view.context.mainExecutor) {
                override fun onSampleCollected(medianLuma: Float) {
                    luma = medianLuma
                }
            }
        try {
            var registered = false
            snapshotFlow { area() }
                .filterNotNull()
                .collectLatest { rect ->
                    // The card moves while it comes in and follows a finger: wait until it rests
                    if (registered) delay(SETTLE_MS)
                    val own = surfaceOf(view)
                    try {
                        withContext(Dispatchers.Default) { sample(listener, own, rect) }
                    } finally {
                        own.release()
                    }
                    registered = true
                }
        } finally {
            listener.destroy()
        }
    }
    return luma
}

private fun sample(listener: CompositionSamplingListener, own: SurfaceControl, area: Rect) {
    try {
        CompositionSamplingListener.unregister(listener)
        // Everything below our own window, so the card does not measure itself
        CompositionSamplingListener.register(listener, Display.DEFAULT_DISPLAY, own, area)
    } catch (e: RuntimeException) {
        // The text keeps the color of the theme
        Log.w("IslandCardInk", "Cannot measure what is behind the card", e)
    }
}

/** A copy of the surface of the window of [view], once there is one. The caller releases it. */
private suspend fun surfaceOf(view: View): SurfaceControl {
    while (true) {
        val surface = view.viewRootImpl?.surfaceControl
        if (surface != null && surface.isValid) return SurfaceControl(surface, "IslandCardInk")
        delay(FRAME_MS)
    }
}
