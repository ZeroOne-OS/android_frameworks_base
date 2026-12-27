/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone.charging

import android.animation.ValueAnimator
import android.view.RoundedCorner
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.zeroone.support.charging.ChargingArt
import org.zeroone.support.charging.ChargingColors
import org.zeroone.support.charging.ChargingFrame
import org.zeroone.support.charging.ChargingStyle

/** About 30 frames a second are enough for something this slow, and cost a quarter of 120. */
private const val PAUSE_BETWEEN_FRAMES_MS = 25L

/**
 * The calm animation behind the clock and the notifications while the phone is charging. Nothing of
 * it runs when the screen is off, on the ambient display, or once the phone is unlocked.
 */
@Composable
fun ZeroOneChargingBackdrop(visible: Boolean, modifier: Modifier = Modifier) {
    val state = ZeroOneChargingState
    val style = state.style.value
    val show = visible && state.charging.value && !state.plugShowing.value && style != ChargingStyle.NONE
    val presence =
        animateFloatAsState(
            targetValue = if (show) 1f else 0f,
            animationSpec = tween(if (show) 700 else 150),
            label = "charging_presence",
        )
    val present by remember { derivedStateOf { presence.value > 0f } }
    if (!present && !show) return

    val context = LocalContext.current
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val art = remember { ChargingArt() }
    val frame =
        remember(context, configuration, style) {
            ChargingFrame(style, ChargingColors.of(context)).apply {
                cornerRadius =
                    view.display?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius?.toFloat() ?: 0f
            }
        }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(present) {
        if (!present || !ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        val began = withFrameMillis { it } - (time * 1000).toLong()
        while (true) {
            delay(PAUSE_BETWEEN_FRAMES_MS)
            withFrameMillis { time = (it - began) / 1000f }
        }
    }
    // A badge has no place of its own; it leaves when a notification comes down that far
    val room by remember {
        derivedStateOf { state.lowerEdge.floatValue - state.contentEdge.floatValue }
    }
    val fits = room >= with(LocalDensity.current) { 140.dp.toPx() }
    val badge = animateFloatAsState(if (fits) 1f else 0f, tween(200), label = "charging_badge")

    Canvas(modifier.fillMaxSize().graphicsLayer { alpha = presence.value }) {
        frame.time = time
        frame.level = state.level.intValue
        val lower = state.lowerEdge.floatValue.takeIf { it > 0f } ?: (size.height * 0.88f)
        drawIntoCanvas { art.drawCalm(it.nativeCanvas, size.width, size.height, frame, lower, badge.value) }
    }
}
