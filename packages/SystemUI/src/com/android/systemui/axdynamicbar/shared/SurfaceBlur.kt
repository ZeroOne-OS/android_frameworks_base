/*
 * SPDX-FileCopyrightText: DerpFest AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.axdynamicbar.shared

import android.view.CrossWindowBlurListeners
import android.view.View
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.ColorUtils
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.systemui.common.ui.view.BackgroundBlurAlphaSync
import com.android.systemui.res.R
import com.android.systemui.shared.system.BlurUtils
import com.android.systemui.statusbar.SurfaceBlurSettings
import com.android.systemui.statusbar.notification.row.HeadsUpBlurSetting
import java.util.function.Consumer

/**
 * True when surface blur should actually be drawn: the blur-on-surfaces flag is on, this device
 * can blur, and cross-window blur is not currently suppressed (battery saver, thermal, tunnel).
 */
@Composable
internal fun rememberSurfaceBlurActive(): Boolean {
    val eligible = BlurUtils.isVolumeAndPowerBlurEnabled() && BlurUtils.supportsBlursOnWindows()
    val context = LocalContext.current
    var enabled by remember {
        mutableStateOf(
            eligible && CrossWindowBlurListeners.getInstance().isCrossWindowBlurEnabled
        )
    }
    DisposableEffect(eligible) {
        if (!eligible) {
            enabled = false
            return@DisposableEffect onDispose {}
        }
        val listeners = CrossWindowBlurListeners.getInstance()
        val consumer = Consumer<Boolean> { enabled = it }
        listeners.addListener(context.mainExecutor, consumer)
        onDispose { listeners.removeListener(consumer) }
    }
    return eligible && enabled
}

/**
 * Frosted fill used by the volume panel and the media bottom sheet: [surfaceEffect0] over
 * [surfaceEffect2]. Falls back to an opaque surface when blur cannot run.
 */
@Composable
internal fun expressiveCardContainerColor(
    blurActive: Boolean = rememberSurfaceBlurActive(),
): Color {
    val scheme = LocalAndroidColorScheme.current
    return when {
        blurActive ->
            Color(
                ColorUtils.compositeColors(
                    scheme.surfaceEffect0.toArgb(),
                    scheme.surfaceEffect2.toArgb(),
                )
            )
        BlurUtils.isVolumeAndPowerBlurEnabled() -> scheme.surfaceEffect0Fallback
        else -> ExpressiveCardColor
    }
}

/**
 * Clips to [shape] and, when surface blur is active, blurs what is behind the window inside the
 * card. Otherwise paints [expressiveCardContainerColor] as a plain fill.
 */
@Composable
internal fun Modifier.surfaceBlur(shape: Shape, cornerRadius: Dp): Modifier {
    val active = rememberSurfaceBlurActive()
    val color = expressiveCardContainerColor(active)
    val drawable = rememberBackgroundBlurDrawable()
    val blurRadius = dimensionResource(R.dimen.volume_dialog_background_surface_blur_radius)
    val density = LocalDensity.current
    val clipped = clip(shape)
    SideEffect {
        if (!active) drawable?.setBlurRadius(0)
    }
    if (!active || drawable == null) {
        return clipped.background(color)
    }
    return clipped.drawBlur(drawable, color, with(density) { blurRadius.roundToPx() }, cornerRadius)
}

/**
 * Clips to [shape] and applies live cross-window backdrop blur tinted with [blurFillColor],
 * gracefully falling back to solid [fallbackFillColor] when blur is unavailable or suppressed.
 */
@Composable
internal fun Modifier.surfaceBlurTinted(
    shape: Shape,
    cornerRadius: Dp,
    blurFillColor: Color,
    fallbackFillColor: Color,
): Modifier {
    val active = rememberSurfaceBlurActive()
    val drawable = rememberBackgroundBlurDrawable()
    val blurRadius = dimensionResource(R.dimen.volume_dialog_background_surface_blur_radius)
    val density = LocalDensity.current
    val clipped = clip(shape)
    SideEffect {
        if (!active) drawable?.setBlurRadius(0)
    }
    if (!active || drawable == null) {
        return clipped.background(fallbackFillColor)
    }
    return clipped.drawBlur(drawable, blurFillColor, with(density) { blurRadius.roundToPx() }, cornerRadius)
}

internal data class HeadsUpBlurConfig(
    val enabled: Boolean,
    val intensityPct: Int,
    val opacityPct: Int,
) {
    val shouldBlur: Boolean
        get() = enabled && intensityPct > 0
}

@Composable
internal fun rememberHeadsUpBlurConfig(): HeadsUpBlurConfig {
    var config by remember {
        mutableStateOf(
            HeadsUpBlurConfig(
                enabled = HeadsUpBlurSetting.isEnabled(),
                intensityPct = SurfaceBlurSettings.getHeadsUpBlurIntensity(),
                opacityPct = SurfaceBlurSettings.getHeadsUpOpacity(),
            )
        )
    }
    DisposableEffect(Unit) {
        val update = Runnable {
            config = HeadsUpBlurConfig(
                enabled = HeadsUpBlurSetting.isEnabled(),
                intensityPct = SurfaceBlurSettings.getHeadsUpBlurIntensity(),
                opacityPct = SurfaceBlurSettings.getHeadsUpOpacity(),
            )
        }
        HeadsUpBlurSetting.addListener(update)
        SurfaceBlurSettings.addHeadsUpBlurListener(update)
        update.run()
        onDispose {
            HeadsUpBlurSetting.removeListener(update)
            SurfaceBlurSettings.removeHeadsUpBlurListener(update)
        }
    }
    return config
}

/**
 * Clips to [shape] and applies live heads-up cross-window backdrop blur controlled by
 * ZeroOneHub's HEADS_UP_BLUR / HEADS_UP_BLUR_INTENSITY / HEADS_UP_BLUR_OPACITY settings.
 */
@Composable
internal fun Modifier.headsUpSurfaceBlur(
    shape: Shape,
    cornerRadius: Dp,
    config: HeadsUpBlurConfig,
    defaultBlurFillColor: Color,
    fallbackFillColor: Color,
): Modifier {
    val active = rememberSurfaceBlurActive() && config.shouldBlur
    val drawable = rememberBackgroundBlurDrawable()
    val baseBlurRadius = dimensionResource(R.dimen.notification_background_blur_radius)
    val density = LocalDensity.current
    val clipped = clip(shape)
    val scaledRadiusPx = remember(baseBlurRadius, config.intensityPct, density) {
        val basePx = with(density) { baseBlurRadius.roundToPx() }
        SurfaceBlurSettings.scaleRadius(basePx, config.intensityPct)
    }
    val blurTintColor = remember(defaultBlurFillColor, config.opacityPct) {
        if (config.opacityPct >= 0) {
            defaultBlurFillColor.copy(alpha = (config.opacityPct / 100f).coerceIn(0f, 1f))
        } else {
            defaultBlurFillColor
        }
    }
    SideEffect {
        if (!active || scaledRadiusPx <= 0) drawable?.setBlurRadius(0)
    }
    if (!active || drawable == null || scaledRadiusPx <= 0) {
        return clipped.background(fallbackFillColor)
    }
    return clipped.drawBlur(drawable, blurTintColor, scaledRadiusPx, cornerRadius)
}

@Composable
private fun Modifier.drawBlur(
    drawable: BackgroundBlurDrawable,
    color: Color,
    radiusPx: Int,
    cornerRadius: Dp,
): Modifier {
    val presence = LocalBlurPresence.current
    // The drawable draws nothing at alpha 0, so what was recorded then has to be drawn again
    val present by remember(presence) { derivedStateOf { presence == null || presence.value > 0f } }
    return drawBehind {
        if (!present) return@drawBehind
        drawable.setColor(color.toArgb())
        drawable.setBlurRadius(radiusPx)
        drawable.setCornerRadius(cornerRadius.toPx())
        drawable.setBounds(0, 0, size.width.toInt(), size.height.toInt())
        drawIntoCanvas { canvas -> drawable.draw(canvas.nativeCanvas) }
    }
}

/** How much of the blurred surfaces inside is there, 0..1; null when nothing fades them. */
private val LocalBlurPresence = compositionLocalOf<State<Float>?> { null }

/**
 * Fades the blur of every surface in [content] with this AnimatedVisibility. SurfaceFlinger draws
 * the blur, not Compose, so the fade of the content leaves it at full strength.
 *
 * On the way out the blur has to be gone in [exitMillis], a few frames before the exit animation
 * ends: a blur region is only taken away with a frame, and once the content has left, a window that
 * wraps it is empty and draws none. The blur then stayed on the screen, as large as the last
 * step of the animation, until the window itself was removed.
 */
@Composable
internal fun AnimatedVisibilityScope.FadeBlurWithVisibility(
    enterMillis: Int,
    exitMillis: Int,
    enterDelayMillis: Int = 0,
    content: @Composable () -> Unit,
) {
    val presence =
        transition.animateFloat(
            transitionSpec = {
                if (targetState == EnterExitState.Visible) tween(enterMillis, enterDelayMillis)
                else tween(exitMillis)
            },
            label = "blurPresence",
        ) { state ->
            when (state) {
                // Not 0: the surface is recorded once, on the first frame
                EnterExitState.PreEnter -> MIN_BLUR_PRESENCE
                EnterExitState.Visible -> 1f
                EnterExitState.PostExit -> 0f
            }
        }
    CompositionLocalProvider(LocalBlurPresence provides presence, content = content)
}

private const val MIN_BLUR_PRESENCE = 0.01f

@Composable
private fun rememberBackgroundBlurDrawable(): BackgroundBlurDrawable? {
    val view = LocalView.current
    val presence by rememberUpdatedState(LocalBlurPresence.current)
    var drawable by remember(view) {
        mutableStateOf(view.viewRootImpl?.createBackgroundBlurDrawable()?.apply { setBlurRadius(0) })
    }
    DisposableEffect(view) {
        val attachListener =
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    if (drawable == null) {
                        drawable =
                            v.viewRootImpl?.createBackgroundBlurDrawable()?.apply { setBlurRadius(0) }
                    }
                    v.removeOnAttachStateChangeListener(this)
                }

                override fun onViewDetachedFromWindow(v: View) {}
            }
        if (!view.isAttachedToWindow) {
            view.addOnAttachStateChangeListener(attachListener)
        } else if (drawable == null) {
            drawable = view.viewRootImpl?.createBackgroundBlurDrawable()?.apply { setBlurRadius(0) }
        }
        val alphaSync =
            BackgroundBlurAlphaSync(view, contentAlpha = { presence?.value ?: 1f }) { drawable }.start()
        onDispose {
            view.removeOnAttachStateChangeListener(attachListener)
            alphaSync.dispose()
            drawable?.setBlurRadius(0)
        }
    }
    return drawable
}
