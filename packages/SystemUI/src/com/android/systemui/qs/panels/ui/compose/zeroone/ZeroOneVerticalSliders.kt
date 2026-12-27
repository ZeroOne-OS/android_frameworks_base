/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose.zeroone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.lifecycle.DisposableEffectWithLifecycle
import com.android.compose.modifiers.thenIf
import com.android.compose.settings.rememberSystemIntSetting
import com.android.compose.ui.graphics.drawInOverlay
import com.android.systemui.brightness.domain.model.GammaBrightness
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.brightness.ui.viewmodel.Drag
import com.android.systemui.res.R
import com.android.systemui.shade.ui.composable.dualShadeControlGesture
import com.android.systemui.util.policy.PolicyRestriction
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.SliderState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Tall vertical capsule Brightness slider styled for the active [ZeroOneCcStyleSpec].
 * Supports vertical drag, tap-to-seek, brightness mirror, policy restrictions, haptics, and
 * tapping the bottom sun icon to toggle Adaptive Brightness.
 */
@Composable
fun ZeroOneVerticalBrightnessSlider(
    viewModel: BrightnessSliderViewModel,
    spec: ZeroOneCcStyleSpec,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val gamma = viewModel.currentBrightness.value
    val minVal = viewModel.minBrightness.value
    val maxVal = viewModel.maxBrightness.value
    val span = (maxVal - minVal).coerceAtLeast(1)
    val autoMode = viewModel.autoMode
    val restriction by
        viewModel.policyRestriction.collectAsStateWithLifecycle(
            initialValue = PolicyRestriction.NoRestriction
        )
    val overriddenByApp by viewModel.brightnessOverriddenByWindow.collectAsStateWithLifecycle()
    val hapticsEnabled =
        rememberSystemIntSetting(Settings.System.QS_BRIGHTNESS_SLIDER_HAPTIC, 1) == 1

    val isRestricted = restriction is PolicyRestriction.Restricted
    val externalFraction =
        if (gamma == BrightnessSliderViewModel.initialValue.value) {
            0.5f
        } else {
            ((gamma - minVal).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        }

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(externalFraction) }
    var lastHapticBucket by remember { mutableIntStateOf(-1) }

    DisposableEffectWithLifecycle(Unit) {
        onDispose {
            if (isDragging) {
                isDragging = false
                viewModel.setIsDragging(false)
            }
        }
    }

    val targetFraction = if (isDragging) dragFraction else externalFraction
    val animatedFraction by
        animateFloatAsState(
            targetValue = targetFraction,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "ZeroOneVertBrightnessFill",
        )
    val displayFraction = if (isDragging) dragFraction else animatedFraction

    val iconRes =
        if (spec.sunIcon) {
            R.drawable.zeroone_ic_sun
        } else {
            BrightnessSliderViewModel.getIconForPercentage((displayFraction * 100f).coerceIn(0f, 100f))
        }
    val iconColor by
        animateColorAsState(
            targetValue =
                if (displayFraction > 0.22f) spec.brightnessIconOnFill
                else spec.brightnessIconOnTrack,
            label = "ZeroOneVertBrightnessIconTint",
        )

    fun fractionToGamma(f: Float): Int =
        (minVal + (f.coerceIn(0f, 1f) * span).roundToInt()).coerceIn(minVal, maxVal)

    fun maybeTick(f: Float) {
        if (!hapticsEnabled) return
        val bucket = (f.coerceIn(0f, 1f) * 16f).roundToInt()
        if (bucket != lastHapticBucket) {
            lastHapticBucket = bucket
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    val hasAutoBrightness = remember(context) {
        context.resources.getBoolean(com.android.internal.R.bool.config_automatic_brightness_available)
    }

    ZeroOneVerticalCapsuleSlider(
        fraction = displayFraction,
        isDragging = isDragging,
        isVolume = false,
        spec = spec,
        iconRes = iconRes,
        iconTint = iconColor,
        autoIndicatorActive = hasAutoBrightness && autoMode,
        contentDescription = "Brightness",
        modifier =
            modifier.then(if (viewModel.showMirror) Modifier.drawInOverlay() else Modifier),
        onDragStart = { startFrac ->
            if (isRestricted) {
                val r = restriction
                if (r is PolicyRestriction.Restricted) viewModel.showPolicyRestrictionDialog(r)
                return@ZeroOneVerticalCapsuleSlider
            }
            if (overriddenByApp) {
                viewModel.showToast(
                    context,
                    com.android.internal.R.string.brightness_unable_adjust_msg,
                )
                return@ZeroOneVerticalCapsuleSlider
            }
            isDragging = true
            dragFraction = startFrac
            lastHapticBucket = (startFrac * 16f).roundToInt()
            viewModel.setIsDragging(true)
            scope.launch {
                viewModel.onDrag(Drag.Dragging(GammaBrightness(fractionToGamma(startFrac))))
            }
        },
        onDragFraction = { newFrac ->
            if (!isDragging) return@ZeroOneVerticalCapsuleSlider
            dragFraction = newFrac
            maybeTick(newFrac)
            scope.launch {
                viewModel.onDrag(Drag.Dragging(GammaBrightness(fractionToGamma(newFrac))))
            }
        },
        onDragEnd = {
            if (!isDragging) return@ZeroOneVerticalCapsuleSlider
            val finalGamma = fractionToGamma(dragFraction)
            isDragging = false
            viewModel.setIsDragging(false)
            viewModel.emitBrightnessTouchForFalsing()
            scope.launch { viewModel.onDrag(Drag.Stopped(GammaBrightness(finalGamma))) }
        },
        onTapSeek = { tapFrac ->
            if (isRestricted) {
                val r = restriction
                if (r is PolicyRestriction.Restricted) viewModel.showPolicyRestrictionDialog(r)
                return@ZeroOneVerticalCapsuleSlider
            }
            if (overriddenByApp) {
                viewModel.showToast(
                    context,
                    com.android.internal.R.string.brightness_unable_adjust_msg,
                )
                return@ZeroOneVerticalCapsuleSlider
            }
            if (hapticsEnabled) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            val targetGamma = fractionToGamma(tapFrac)
            viewModel.emitBrightnessTouchForFalsing()
            scope.launch { viewModel.onDrag(Drag.Stopped(GammaBrightness(targetGamma))) }
        },
        onBottomIconTap = {
            if (hasAutoBrightness && !isRestricted) {
                if (hapticsEnabled) {
                    view.performHapticFeedback(
                        if (autoMode) HapticFeedbackConstants.TOGGLE_OFF
                        else HapticFeedbackConstants.TOGGLE_ON
                    )
                }
                viewModel.onIconClick()
            }
        },
        onLongPress = {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        },
    )
}

/**
 * Tall vertical capsule Media Volume slider styled for the active [ZeroOneCcStyleSpec].
 * Uses [AudioStreamSliderViewModel] when available and falls back seamlessly to [AudioManager]
 * so the volume capsule always works regardless of detailed-view flags.
 */
@Composable
fun ZeroOneVerticalVolumeSlider(
    viewModel: AudioStreamSliderViewModel?,
    spec: ZeroOneCcStyleSpec,
    onSettingsClicked: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (viewModel != null) {
        ZeroOneVerticalVolumeSliderVm(
            viewModel = viewModel,
            spec = spec,
            onSettingsClicked = onSettingsClicked,
            modifier = modifier,
        )
    } else {
        ZeroOneVerticalVolumeSliderFallback(
            spec = spec,
            onSettingsClicked = onSettingsClicked,
            modifier = modifier,
        )
    }
}

@Composable
private fun ZeroOneVerticalVolumeSliderVm(
    viewModel: AudioStreamSliderViewModel,
    spec: ZeroOneCcStyleSpec,
    onSettingsClicked: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val sliderState by viewModel.slider.collectAsStateWithLifecycle()
    val hapticsEnabled =
        rememberSystemIntSetting(Settings.System.QS_BRIGHTNESS_SLIDER_HAPTIC, 1) == 1

    val minVal = sliderState.valueRange.start
    val maxVal = sliderState.valueRange.endInclusive
    val span = (maxVal - minVal).coerceAtLeast(1f)
    val externalFraction =
        if (sliderState is SliderState.Empty) 0.5f
        else ((sliderState.value - minVal) / span).coerceIn(0f, 1f)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(externalFraction) }
    var lastVolumeStep by remember { mutableIntStateOf(-1) }

    val targetFraction = if (isDragging) dragFraction else externalFraction
    val animatedFraction by
        animateFloatAsState(
            targetValue = targetFraction,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "ZeroOneVertVolumeFill",
        )
    val displayFraction = if (isDragging) dragFraction else animatedFraction

    val iconRes = volumeIconForFraction(displayFraction, spec.preset)
    val iconColor by
        animateColorAsState(
            targetValue =
                if (displayFraction > 0.22f) spec.volumeIconOnFill else spec.volumeIconOnTrack,
            label = "ZeroOneVertVolumeIconTint",
        )

    fun emitFraction(f: Float) {
        if (!sliderState.isEnabled || sliderState is SliderState.Empty) return
        val newVal = (minVal + f.coerceIn(0f, 1f) * span).coerceIn(minVal, maxVal)
        val rounded = newVal.roundToInt()
        if (rounded != lastVolumeStep) {
            lastVolumeStep = rounded
            if (hapticsEnabled) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            viewModel.onValueChanged(sliderState, rounded.toFloat())
        }
    }

    ZeroOneVerticalCapsuleSlider(
        fraction = displayFraction,
        isDragging = isDragging,
        isVolume = true,
        spec = spec,
        iconRes = iconRes,
        iconTint = iconColor,
        autoIndicatorActive = false,
        contentDescription = sliderState.a11yContentDescription.ifEmpty { "Media volume" },
        modifier = modifier,
        onDragStart = { startFrac ->
            if (!sliderState.isEnabled) return@ZeroOneVerticalCapsuleSlider
            isDragging = true
            dragFraction = startFrac
            lastVolumeStep = -1
            emitFraction(startFrac)
        },
        onDragFraction = { newFrac ->
            if (!isDragging) return@ZeroOneVerticalCapsuleSlider
            dragFraction = newFrac
            emitFraction(newFrac)
        },
        onDragEnd = {
            if (!isDragging) return@ZeroOneVerticalCapsuleSlider
            isDragging = false
            viewModel.onValueChangeFinished()
        },
        onTapSeek = { tapFrac ->
            if (!sliderState.isEnabled) return@ZeroOneVerticalCapsuleSlider
            lastVolumeStep = -1
            emitFraction(tapFrac)
            viewModel.onValueChangeFinished()
        },
        onBottomIconTap = {
            if (sliderState.isEnabled && sliderState !is SliderState.Empty) {
                if (hapticsEnabled) {
                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                }
                viewModel.toggleMuted(sliderState)
            }
        },
        onLongPress = onSettingsClicked?.let { cb ->
            {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                cb()
            }
        },
    )
}

@Composable
private fun ZeroOneVerticalVolumeSliderFallback(
    spec: ZeroOneCcStyleSpec,
    onSettingsClicked: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    val maxVol = remember(audioManager) {
        (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
    }
    var currentVol by remember {
        mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 7)
    }
    var lastNonZeroVol by remember { mutableIntStateOf(currentVol.coerceAtLeast(1)) }

    DisposableEffect(context, audioManager) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val v = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: return
                    currentVol = v
                    if (v > 0) lastNonZeroVol = v
                }
            }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(currentVol.toFloat() / maxVol) }
    val targetFraction = if (isDragging) dragFraction else (currentVol.toFloat() / maxVol)
    val animatedFraction by
        animateFloatAsState(
            targetValue = targetFraction,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "ZeroOneVertVolumeFallbackFill",
        )
    val displayFraction = if (isDragging) dragFraction else animatedFraction
    val iconColor by
        animateColorAsState(
            targetValue =
                if (displayFraction > 0.22f) spec.volumeIconOnFill else spec.volumeIconOnTrack,
            label = "ZeroOneVertVolumeFallbackTint",
        )

    fun setVolumeFromFraction(f: Float) {
        val step = (f.coerceIn(0f, 1f) * maxVol).roundToInt().coerceIn(0, maxVol)
        if (step != currentVol) {
            currentVol = step
            if (step > 0) lastNonZeroVol = step
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
        }
    }

    ZeroOneVerticalCapsuleSlider(
        fraction = displayFraction,
        isDragging = isDragging,
        isVolume = true,
        spec = spec,
        iconRes = volumeIconForFraction(displayFraction, spec.preset),
        iconTint = iconColor,
        autoIndicatorActive = false,
        contentDescription = "Media volume",
        modifier = modifier,
        onDragStart = { startFrac ->
            isDragging = true
            dragFraction = startFrac
            setVolumeFromFraction(startFrac)
        },
        onDragFraction = { newFrac ->
            if (!isDragging) return@ZeroOneVerticalCapsuleSlider
            dragFraction = newFrac
            setVolumeFromFraction(newFrac)
        },
        onDragEnd = { isDragging = false },
        onTapSeek = { setVolumeFromFraction(it) },
        onBottomIconTap = {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            val target = if (currentVol > 0) 0 else lastNonZeroVol.coerceIn(1, maxVol)
            currentVol = target
            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        },
        onLongPress = onSettingsClicked?.let { cb ->
            {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                cb()
            }
        },
    )
}

@DrawableRes
private fun volumeIconForFraction(
    fraction: Float,
    preset: ZeroOneQsPreset = ZeroOneQsPreset.DEFAULT,
): Int =
    if (preset == ZeroOneQsPreset.HYPER_OS || preset == ZeroOneQsPreset.ORIGIN_OS) {
        if (fraction <= 0.01f) R.drawable.ic_speaker_mute else R.drawable.ic_speaker_on
    } else {
        when {
            fraction <= 0.01f -> R.drawable.ic_volume_media_mute
            else -> R.drawable.ic_volume_media
        }
    }

/**
 * Shared vertical capsule slider shell used by both Brightness and Volume sliders.
 * Uses pure GPU-friendly gradients and specular borders (zero extra blur passes) for 120 fps smoothness.
 */
@Composable
private fun ZeroOneVerticalCapsuleSlider(
    fraction: Float,
    isDragging: Boolean,
    spec: ZeroOneCcStyleSpec,
    @DrawableRes iconRes: Int,
    iconTint: Color,
    autoIndicatorActive: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
    isVolume: Boolean = false,
    onDragStart: (Float) -> Unit,
    onDragFraction: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onTapSeek: (Float) -> Unit,
    onBottomIconTap: () -> Unit,
    onLongPress: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(spec.sliderCorner)
    val density = LocalDensity.current
    val bottomIconZonePx = remember(density) { with(density) { 46.dp.toPx() } }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }

    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragFraction by rememberUpdatedState(onDragFraction)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnTapSeek by rememberUpdatedState(onTapSeek)
    val latestOnBottomIconTap by rememberUpdatedState(onBottomIconTap)
    val latestOnLongPress by rememberUpdatedState(onLongPress)
    val latestFraction by rememberUpdatedState(fraction)

    var overscrollNorm by remember { mutableFloatStateOf(0f) }
    val animatedOverscroll by animateFloatAsState(
        targetValue = overscrollNorm,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 420f),
        label = "ZeroOneSliderOverscroll",
    )
    val overscrollTranslationPx = with(density) { (animatedOverscroll * 5.dp.toPx()) }

    val scaleXAnim by animateFloatAsState(
        targetValue = if (isDragging) 1.035f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
        label = "ZeroOneSliderScaleX",
    )
    val scaleYAnim by animateFloatAsState(
        targetValue = if (isDragging) 1.012f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
        label = "ZeroOneSliderScaleY",
    )
    val grabBarAlpha by animateFloatAsState(
        targetValue =
            if (
                spec.preset == ZeroOneQsPreset.HYPER_OS ||
                    spec.preset == ZeroOneQsPreset.ORIGIN_OS
            ) {
                0f
            } else if (fraction > 0.16f) (if (isDragging) 0.42f else 0.22f)
            else 0f,
        animationSpec = tween(160),
        label = "ZeroOneSliderGrabAlpha",
    )

    fun yToFraction(y: Float): Float {
        val h = sizePx.height.toFloat().coerceAtLeast(1f)
        return (1f - (y / h)).coerceIn(0f, 1f)
    }

    Box(
        modifier =
            modifier
                .graphicsLayer {
                    val stretch = abs(animatedOverscroll)
                    scaleX = scaleXAnim - (stretch * 0.025f)
                    scaleY = scaleYAnim + (stretch * 0.045f)
                    translationY = -overscrollTranslationPx
                }
                .dualShadeControlGesture()
                .clip(shape)
                .then(
                    if (spec.sliderTrackBrush != null) {
                        Modifier.background(spec.sliderTrackBrush, shape)
                    } else {
                        Modifier.background(spec.sliderTrackBg, shape)
                    }
                )
                .onSizeChanged { sizePx = it }
                .semantics {
                    this.contentDescription = contentDescription
                    this.progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            val h = sizePx.height.toFloat()
                            if (h > 0f && (h - offset.y) <= bottomIconZonePx) {
                                latestOnBottomIconTap()
                            } else {
                                latestOnTapSeek(yToFraction(offset.y))
                            }
                        },
                        onLongPress = { latestOnLongPress?.invoke() },
                    )
                }
                .pointerInput(Unit) {
                    var currentDragFrac = 0f
                    var rawDragFrac = 0f
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            // Start smoothly from the current fill or finger position.
                            val fingerFrac = yToFraction(startOffset.y)
                            currentDragFrac =
                                if (abs(fingerFrac - latestFraction) > 0.15f) fingerFrac
                                else latestFraction
                            rawDragFrac = currentDragFrac
                            overscrollNorm = 0f
                            latestOnDragStart(currentDragFrac)
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val h = sizePx.height.toFloat().coerceAtLeast(1f)
                            rawDragFrac -= dragAmount / h
                            currentDragFrac = rawDragFrac.coerceIn(0f, 1f)
                            overscrollNorm =
                                when {
                                    rawDragFrac > 1f -> ((rawDragFrac - 1f) * 2.2f).coerceIn(0f, 1f)
                                    rawDragFrac < 0f -> (rawDragFrac * 2.2f).coerceIn(-1f, 0f)
                                    else -> 0f
                                }
                            latestOnDragFraction(currentDragFrac)
                        },
                        onDragEnd = {
                            overscrollNorm = 0f
                            latestOnDragEnd()
                        },
                        onDragCancel = {
                            overscrollNorm = 0f
                            latestOnDragEnd()
                        },
                    )
                }
    ) {
        // Active bottom-up fill clipped smoothly inside the slender capsule
        val fillBrush = if (isVolume) spec.volumeSliderFillBrush else spec.sliderFillBrush
        val fillColor = if (isVolume) spec.volumeSliderFillBg else spec.sliderFillBg
        val inset = spec.sliderFillInset
        val fillShape =
            when {
                inset > 0.dp -> RoundedCornerShape((spec.sliderCorner - inset).coerceAtLeast(10.dp))
                spec.sliderFillTopCorner > 0.dp ->
                    RoundedCornerShape(
                        topStart = spec.sliderFillTopCorner,
                        topEnd = spec.sliderFillTopCorner,
                    )
                else -> RoundedCornerShape(0.dp)
            }
        val grabColor =
            if (spec.preset == ZeroOneQsPreset.M3_EXPRESSIVE) {
                iconTint.copy(alpha = grabBarAlpha * 1.15f)
            } else {
                Color(0xFF14161A).copy(alpha = grabBarAlpha)
            }

        Box(
            modifier =
                Modifier.fillMaxSize()
                    .thenIf(inset > 0.dp) { Modifier.padding(inset) }
        ) {
            Box(
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(fraction.coerceIn(0f, 1f))
                        .clip(fillShape)
                        .then(
                            if (fillBrush != null) {
                                Modifier.background(fillBrush, fillShape)
                            } else {
                                Modifier.background(fillColor, fillShape)
                            }
                        )
            ) {
                // Subtle tactile waterline grab-bar just below the top of the fill
                // (omitted in Liquid Acrylic & HyperOS for uninterrupted crisp white fills)
                if (
                    grabBarAlpha > 0.01f &&
                        spec.preset != ZeroOneQsPreset.LIQUID_ACRYLIC &&
                        spec.preset != ZeroOneQsPreset.HYPER_OS
                ) {
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 7.dp)
                                .width(
                                    if (spec.preset == ZeroOneQsPreset.M3_EXPRESSIVE) 22.dp
                                    else 18.dp
                                )
                                .height(
                                    if (spec.preset == ZeroOneQsPreset.M3_EXPRESSIVE) 3.5.dp
                                    else 3.dp
                                )
                                .clip(CircleShape)
                                .background(grabColor)
                    )
                }
            }
        }

        // Subtle glass top highlight sheen for iOS Liquid Glass / ColorOS 16
        if (
            spec.preset == ZeroOneQsPreset.IOS_GLASS ||
                spec.preset == ZeroOneQsPreset.COLOR_OS
        ) {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.16f),
                                    Color.Transparent,
                                    Color.Transparent,
                                )
                            )
                        )
            )
        }

        // Live tabular percentage readout near top (0=while dragging, 1=always, 2=hidden)
        val showPct = when (spec.sliderPercentMode) {
            1 -> true
            2 -> false
            else -> isDragging
        }
        AnimatedVisibility(
            visible = showPct,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
        ) {
            val pct = (fraction * 100f).roundToInt().coerceIn(0, 100)
            val pctColor =
                if (fraction > 0.84f) iconTint.copy(alpha = 0.88f)
                else {
                    if (isVolume) spec.volumeIconOnTrack.copy(alpha = 0.90f)
                    else spec.brightnessIconOnTrack.copy(alpha = 0.90f)
                }
            BasicText(
                text = "$pct%",
                style =
                    TextStyle(
                        color = pctColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    ),
                maxLines = 1,
            )
        }

        // Centered bottom icon + sleek minimal Auto-Brightness dot indicator
        Column(
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(
                modifier =
                    Modifier.size(34.dp)
                        .thenIf(spec.sliderIconBadgeBg != null && fraction > 0.22f) {
                            Modifier.clip(CircleShape).background(spec.sliderIconBadgeBg!!)
                        },
                contentAlignment = Alignment.Center,
            ) {
                val sunRotation =
                    if (!isVolume && spec.sunIcon) fraction * 180f else 0f
                Icon(
                    painter = safePainterResource(iconRes),
                    contentDescription = null,
                    tint = iconTint,
                    modifier =
                        Modifier.size(
                            when (spec.preset) {
                                ZeroOneQsPreset.HYPER_OS,
                                ZeroOneQsPreset.LIQUID_ACRYLIC -> 23.dp
                                else -> 21.dp
                            }
                        )
                            .graphicsLayer { rotationZ = sunRotation },
                )
                // An A for automatic brightness: in the sun when it is filled, beside it otherwise
                if (autoIndicatorActive) {
                    val color =
                        when {
                            !spec.sunIcon -> iconTint
                            iconTint.luminance() > 0.7f -> Color(0xFF14161A)
                            else -> Color.White
                        }
                    BasicText(
                        text = "A",
                        style = TextStyle(
                            color = color,
                            fontSize = if (spec.sunIcon) 7.sp else 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                        ),
                        modifier =
                            if (spec.sunIcon) {
                                Modifier
                            } else {
                                Modifier.align(Alignment.BottomEnd)
                                    .padding(end = 1.dp, bottom = 1.dp)
                            },
                    )
                }
            }
        }

        // Specular outer rim drawn over fill + track so edges stay crisp at 100% fill
        spec.sliderBorder?.let { rim ->
            Box(modifier = Modifier.fillMaxSize().border(rim.width, rim.brush, shape))
        }
    }
}

/**
 * Horizontal capsule Brightness slider (Nothing OS Control Center style, Image 6).
 * Supports horizontal drag, tap-to-seek, haptics, and tapping the left sun icon to toggle
 * Adaptive Brightness while locking horizontal shade swipe via [dualShadeControlGesture].
 */
@Composable
fun ZeroOneHorizontalBrightnessSlider(
    viewModel: BrightnessSliderViewModel,
    spec: ZeroOneCcStyleSpec,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val gamma = viewModel.currentBrightness.value
    val minVal = viewModel.minBrightness.value
    val maxVal = viewModel.maxBrightness.value
    val span = (maxVal - minVal).coerceAtLeast(1)
    val autoMode = viewModel.autoMode
    val restriction by
        viewModel.policyRestriction.collectAsStateWithLifecycle(
            initialValue = PolicyRestriction.NoRestriction
        )
    val hapticsEnabled =
        rememberSystemIntSetting(Settings.System.QS_BRIGHTNESS_SLIDER_HAPTIC, 1) == 1
    val isRestricted = restriction is PolicyRestriction.Restricted
    val externalFraction =
        if (gamma == BrightnessSliderViewModel.initialValue.value) {
            0.5f
        } else {
            ((gamma - minVal).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        }

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(externalFraction) }
    var lastHapticBucket by remember { mutableIntStateOf(-1) }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }

    DisposableEffectWithLifecycle(Unit) {
        onDispose {
            if (isDragging) {
                isDragging = false
                viewModel.setIsDragging(false)
            }
        }
    }

    val targetFraction = if (isDragging) dragFraction else externalFraction
    val animatedFraction by
        animateFloatAsState(
            targetValue = targetFraction,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "ZeroOneHorizBrightnessFill",
        )
    val displayFraction = if (isDragging) dragFraction else animatedFraction
    val iconRes =
        if (spec.sunIcon) {
            R.drawable.zeroone_ic_sun
        } else {
            BrightnessSliderViewModel.getIconForPercentage((displayFraction * 100f).coerceIn(0f, 100f))
        }
    val hasAutoBrightness = remember(context) {
        context.resources.getBoolean(com.android.internal.R.bool.config_automatic_brightness_available)
    }

    fun fractionToGamma(f: Float): Int =
        (minVal + (f.coerceIn(0f, 1f) * span).roundToInt()).coerceIn(minVal, maxVal)

    fun maybeTick(f: Float) {
        if (!hapticsEnabled) return
        val bucket = (f.coerceIn(0f, 1f) * 16f).roundToInt()
        if (bucket != lastHapticBucket) {
            lastHapticBucket = bucket
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    val shape = CircleShape
    val currentRestricted by rememberUpdatedState(isRestricted)
    val currentAutoMode by rememberUpdatedState(autoMode)

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(54.dp * spec.sliderScale)
                .dualShadeControlGesture()
                .clip(shape)
                .background(spec.sliderTrackBg, shape)
                .onSizeChanged { sizePx = it }
                .pointerInput(hasAutoBrightness) {
                    detectTapGestures { offset ->
                        if (currentRestricted) return@detectTapGestures
                        val w = sizePx.width.toFloat().coerceAtLeast(1f)
                        if (hasAutoBrightness && offset.x <= 56.dp.toPx()) {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            val next =
                                if (currentAutoMode) Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                                else Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                            Settings.System.putInt(
                                context.contentResolver,
                                Settings.System.SCREEN_BRIGHTNESS_MODE,
                                next,
                            )
                        } else {
                            val f = (offset.x / w).coerceIn(0f, 1f)
                            maybeTick(f)
                            scope.launch { viewModel.onDrag(Drag.Stopped(GammaBrightness(fractionToGamma(f)))) }
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            if (currentRestricted) return@detectHorizontalDragGestures
                            val w = sizePx.width.toFloat().coerceAtLeast(1f)
                            val f = (startOffset.x / w).coerceIn(0f, 1f)
                            isDragging = true
                            dragFraction = f
                            viewModel.setIsDragging(true)
                            maybeTick(f)
                            scope.launch { viewModel.onDrag(Drag.Dragging(GammaBrightness(fractionToGamma(f)))) }
                        },
                        onHorizontalDrag = { change, _ ->
                            if (!isDragging || currentRestricted) return@detectHorizontalDragGestures
                            change.consume()
                            val w = sizePx.width.toFloat().coerceAtLeast(1f)
                            val f = (change.position.x / w).coerceIn(0f, 1f)
                            dragFraction = f
                            maybeTick(f)
                            scope.launch { viewModel.onDrag(Drag.Dragging(GammaBrightness(fractionToGamma(f)))) }
                        },
                        onDragEnd = {
                            if (!isDragging) return@detectHorizontalDragGestures
                            val finalF = dragFraction
                            isDragging = false
                            viewModel.setIsDragging(false)
                            scope.launch { viewModel.onDrag(Drag.Stopped(GammaBrightness(fractionToGamma(finalF)))) }
                        },
                        onDragCancel = {
                            if (!isDragging) return@detectHorizontalDragGestures
                            isDragging = false
                            viewModel.setIsDragging(false)
                        },
                    )
                },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Active capsule fill
        val fillMod = Modifier.fillMaxHeight()
            .fillMaxWidth(displayFraction.coerceIn(0.14f, 1f))
            .clip(shape)
            .let { base ->
                if (spec.sliderFillBrush != null) base.background(spec.sliderFillBrush, shape)
                else base.background(spec.sliderFillBg, shape)
            }
        Box(modifier = fillMod)
        // Left sun / auto-brightness icon
        Box(
            modifier = Modifier.padding(start = 16.dp).size(26.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = safePainterResource(iconRes),
                contentDescription = "Brightness",
                tint = spec.brightnessIconOnFill,
                modifier = Modifier.size(21.dp),
            )
        }
        spec.sliderBorder?.let { rim ->
            Box(modifier = Modifier.fillMaxSize().border(rim.width, rim.brush, shape))
        }
    }
}

/**
 * Horizontal pill volume slider matching [ZeroOneHorizontalBrightnessSlider] for the
 * ZeroOne Glass Control Center preset. Supports horizontal drag, tap-to-seek, mute toggle on
 * left speaker icon tap, and opening volume settings on long press.
 */
@Composable
fun ZeroOneHorizontalVolumeSlider(
    viewModel: AudioStreamSliderViewModel?,
    spec: ZeroOneCcStyleSpec,
    onSettingsClicked: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val hapticsEnabled =
        rememberSystemIntSetting(Settings.System.QS_BRIGHTNESS_SLIDER_HAPTIC, 1) == 1
    val shape = CircleShape

    if (viewModel != null) {
        val sliderState by viewModel.slider.collectAsStateWithLifecycle()
        val minVal = sliderState.valueRange.start
        val maxVal = sliderState.valueRange.endInclusive
        val span = (maxVal - minVal).coerceAtLeast(1f)
        val externalFraction =
            if (sliderState is SliderState.Empty) 0.5f
            else ((sliderState.value - minVal) / span).coerceIn(0f, 1f)

        var isDragging by remember { mutableStateOf(false) }
        var dragFraction by remember { mutableFloatStateOf(externalFraction) }
        var lastStep by remember { mutableIntStateOf(-1) }
        var sizePx by remember { mutableStateOf(IntSize.Zero) }

        val targetFraction = if (isDragging) dragFraction else externalFraction
        val animatedFraction by
            animateFloatAsState(
                targetValue = targetFraction,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "ZeroOneHorizVolumeFill",
            )
        val displayFraction = if (isDragging) dragFraction else animatedFraction
        val iconRes = volumeIconForFraction(displayFraction, spec.preset)

        fun emitFraction(f: Float) {
            if (!sliderState.isEnabled || sliderState is SliderState.Empty) return
            val rounded = (minVal + f.coerceIn(0f, 1f) * span).coerceIn(minVal, maxVal).roundToInt()
            if (rounded != lastStep) {
                lastStep = rounded
                if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                viewModel.onValueChanged(sliderState, rounded.toFloat())
            }
        }

        val latestSliderState by rememberUpdatedState(sliderState)
        val latestEmitFraction by rememberUpdatedState<(Float) -> Unit>({ f -> emitFraction(f) })

        Box(
            modifier =
                modifier
                    .fillMaxWidth()
                    .height(52.dp * spec.sliderScale)
                    .dualShadeControlGesture()
                    .clip(shape)
                    .background(spec.sliderTrackBg, shape)
                    .onSizeChanged { sizePx = it }
                    .pointerInput(viewModel) {
                        detectTapGestures(
                            onTap = { offset ->
                                val st = latestSliderState
                                if (!st.isEnabled) return@detectTapGestures
                                val w = sizePx.width.toFloat().coerceAtLeast(1f)
                                if (offset.x <= 56.dp.toPx() && st !is SliderState.Empty) {
                                    if (hapticsEnabled) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    }
                                    viewModel.toggleMuted(st)
                                } else {
                                    lastStep = -1
                                    latestEmitFraction((offset.x / w).coerceIn(0f, 1f))
                                    viewModel.onValueChangeFinished()
                                }
                            },
                            onLongPress = onSettingsClicked?.let { cb ->
                                {
                                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    cb()
                                }
                            },
                        )
                    }
                    .pointerInput(viewModel) {
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                if (!latestSliderState.isEnabled) return@detectHorizontalDragGestures
                                val w = sizePx.width.toFloat().coerceAtLeast(1f)
                                val f = (startOffset.x / w).coerceIn(0f, 1f)
                                isDragging = true
                                dragFraction = f
                                lastStep = -1
                                latestEmitFraction(f)
                            },
                            onHorizontalDrag = { change, _ ->
                                if (!isDragging || !latestSliderState.isEnabled) return@detectHorizontalDragGestures
                                change.consume()
                                val w = sizePx.width.toFloat().coerceAtLeast(1f)
                                val f = (change.position.x / w).coerceIn(0f, 1f)
                                dragFraction = f
                                latestEmitFraction(f)
                            },
                            onDragEnd = {
                                if (!isDragging) return@detectHorizontalDragGestures
                                isDragging = false
                                viewModel.onValueChangeFinished()
                            },
                            onDragCancel = {
                                if (!isDragging) return@detectHorizontalDragGestures
                                isDragging = false
                                viewModel.onValueChangeFinished()
                            },
                        )
                    },
            contentAlignment = Alignment.CenterStart,
        ) {
            val fillMod = Modifier.fillMaxHeight()
                .fillMaxWidth(displayFraction.coerceIn(0.14f, 1f))
                .clip(shape)
                .let { base ->
                    if (spec.volumeSliderFillBrush != null) base.background(spec.volumeSliderFillBrush, shape)
                    else base.background(spec.volumeSliderFillBg, shape)
                }
            Box(modifier = fillMod)
            Box(
                modifier = Modifier.padding(start = 16.dp).size(26.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = safePainterResource(iconRes),
                    contentDescription = sliderState.a11yContentDescription.ifEmpty { "Media volume" },
                    tint = spec.volumeIconOnFill,
                    modifier = Modifier.size(21.dp),
                )
            }
            spec.sliderBorder?.let { rim ->
                Box(modifier = Modifier.fillMaxSize().border(rim.width, rim.brush, shape))
            }
        }
    } else {
        val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
        val maxVol = remember(audioManager) {
            (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
        }
        var currentVol by remember {
            mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 7)
        }
        var lastNonZeroVol by remember { mutableIntStateOf(currentVol.coerceAtLeast(1)) }
        var sizePx by remember { mutableStateOf(IntSize.Zero) }

        DisposableEffect(context, audioManager) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val v = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: return
                    currentVol = v
                    if (v > 0) lastNonZeroVol = v
                }
            }
            context.registerReceiver(
                receiver,
                IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
                Context.RECEIVER_EXPORTED,
            )
            onDispose { runCatching { context.unregisterReceiver(receiver) } }
        }

        val displayFraction = (currentVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
        val iconRes = volumeIconForFraction(displayFraction, spec.preset)

        fun setVolFraction(f: Float) {
            val target = (f.coerceIn(0f, 1f) * maxVol).roundToInt().coerceIn(0, maxVol)
            if (target != currentVol) {
                currentVol = target
                if (target > 0) lastNonZeroVol = target
                if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            }
        }

        Box(
            modifier =
                modifier
                    .fillMaxWidth()
                    .height(52.dp * spec.sliderScale)
                    .dualShadeControlGesture()
                    .clip(shape)
                    .background(spec.sliderTrackBg, shape)
                    .onSizeChanged { sizePx = it }
                    .pointerInput(audioManager) {
                        detectTapGestures(
                            onTap = { offset ->
                                val w = sizePx.width.toFloat().coerceAtLeast(1f)
                                if (offset.x <= 56.dp.toPx()) {
                                    val next = if (currentVol > 0) 0 else lastNonZeroVol.coerceIn(1, maxVol)
                                    currentVol = next
                                    if (hapticsEnabled) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    }
                                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                                } else {
                                    setVolFraction((offset.x / w).coerceIn(0f, 1f))
                                }
                            },
                            onLongPress = onSettingsClicked?.let { cb ->
                                {
                                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    cb()
                                }
                            },
                        )
                    }
                    .pointerInput(audioManager) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            val w = sizePx.width.toFloat().coerceAtLeast(1f)
                            setVolFraction((change.position.x / w).coerceIn(0f, 1f))
                        }
                    },
            contentAlignment = Alignment.CenterStart,
        ) {
            val fillMod = Modifier.fillMaxHeight()
                .fillMaxWidth(displayFraction.coerceIn(0.14f, 1f))
                .clip(shape)
                .let { base ->
                    if (spec.volumeSliderFillBrush != null) base.background(spec.volumeSliderFillBrush, shape)
                    else base.background(spec.volumeSliderFillBg, shape)
                }
            Box(modifier = fillMod)
            Box(
                modifier = Modifier.padding(start = 16.dp).size(26.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = safePainterResource(iconRes),
                    contentDescription = "Media volume",
                    tint = spec.volumeIconOnFill,
                    modifier = Modifier.size(21.dp),
                )
            }
            spec.sliderBorder?.let { rim ->
                Box(modifier = Modifier.fillMaxSize().border(rim.width, rim.brush, shape))
            }
        }
    }
}

/**
 * Unified frosted glass horizontal slider deck for [ZeroOneQsPreset.ZEROONE_GLASS]:
 * Brightness pill + circular frosted Auto-brightness (`A`) toggle on top, Volume pill below.
 */
@Composable
fun ZeroOneHorizontalGlassSliderDeck(
    brightnessViewModel: BrightnessSliderViewModel,
    volumeViewModel: AudioStreamSliderViewModel?,
    showBrightness: Boolean,
    showVolume: Boolean,
    spec: ZeroOneCcStyleSpec,
    onVolumeSettingsClicked: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val autoMode = brightnessViewModel.autoMode
    val hasAutoBrightness = remember(context) {
        context.resources.getBoolean(com.android.internal.R.bool.config_automatic_brightness_available)
    }
    val deckShape = RoundedCornerShape(spec.mediaCorner)

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(deckShape)
                .background(spec.mediaCardBg, deckShape)
                .let { base ->
                    spec.mediaCardBorder?.let { rim -> base.border(rim.width, rim.brush, deckShape) }
                        ?: base
                }
                .padding(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showBrightness) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ZeroOneHorizontalBrightnessSlider(
                        viewModel = brightnessViewModel,
                        spec = spec,
                        modifier = Modifier.weight(1f).height(52.dp * spec.sliderScale),
                    )
                    if (hasAutoBrightness) {
                        val autoBg = if (autoMode) spec.tileActiveBg else spec.footerPillBg
                        val autoFg = if (autoMode) spec.tileActiveIcon else spec.footerIconTint
                        val autoRim = if (autoMode) spec.tileActiveBorder else spec.footerPillBorder
                        Box(
                            modifier =
                                Modifier.size(52.dp * spec.sliderScale)
                                    .clip(CircleShape)
                                    .background(autoBg, CircleShape)
                                    .let { b ->
                                        autoRim?.let { r -> b.border(r.width, r.brush, CircleShape) }
                                            ?: b
                                    }
                                    .pointerInput(autoMode) {
                                        detectTapGestures {
                                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                            val next =
                                                if (autoMode) Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                                                else Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                                            Settings.System.putInt(
                                                context.contentResolver,
                                                Settings.System.SCREEN_BRIGHTNESS_MODE,
                                                next,
                                            )
                                        }
                                    },
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = "A",
                                style = TextStyle(
                                    color = autoFg,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                        }
                    }
                }
            }
            if (showVolume) {
                ZeroOneHorizontalVolumeSlider(
                    viewModel = volumeViewModel,
                    spec = spec,
                    onSettingsClicked = onVolumeSettingsClicked,
                )
            }
        }
    }
}
