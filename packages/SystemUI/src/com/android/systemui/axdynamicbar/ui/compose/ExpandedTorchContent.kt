package com.android.systemui.axdynamicbar.ui.compose

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.shared.*
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.res.R
import kotlin.math.roundToInt

@Composable
internal fun RowScope.TorchPill(event: IslandEvent.Torch) {
    val style = eventStyleFor(event)
    style.icon?.let { Icon(it, null, tint = style.accent, modifier = Modifier.size(15.dp)) }
    Spacer(Modifier.width(SpaceSm))
    Text(stringResource(style.labelRes), color = OnCardText, style = PillPrimary)
    if (event.supportsLevel && event.maxLevel > 0) {
        Spacer(Modifier.width(SpaceSm))
        val pct = (event.level.toFloat() / event.maxLevel * 100).toInt()
        Text("$pct%", color = style.accent, style = PillAccent)
    }
}

@Composable
internal fun TorchExpanded(
    event: IslandEvent.Torch,
    interactor: IslandActions,
    @Suppress("UNUSED_PARAMETER") hapticsViewModelFactory: SliderHapticsViewModel.Factory,
) {
    val style = eventStyleFor(event)
    val obsidian = LocalObsidianIsland.current
    val accent = if (obsidian) ObsidianAmber else style.accent
    val maxLevel = event.maxLevel.coerceAtLeast(1)
    val supportsSlider = event.supportsLevel && event.maxLevel > 1

    var isDragging by remember { mutableStateOf(false) }
    var localLevel by remember { mutableIntStateOf(event.level.coerceIn(0, maxLevel)) }
    var dragFraction by remember {
        mutableFloatStateOf((event.level.toFloat() / maxLevel).coerceIn(0f, 1f))
    }

    LaunchedEffect(event.level, maxLevel) {
        if (!isDragging) {
            val clamped = event.level.coerceIn(0, maxLevel)
            localLevel = clamped
            dragFraction = (clamped.toFloat() / maxLevel).coerceIn(0f, 1f)
        }
    }

    val displayLevel = if (isDragging) localLevel else event.level.coerceIn(0, maxLevel)
    val displayPct = ((displayLevel.toFloat() / maxLevel) * 100f).roundToInt().coerceIn(0, 100)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.FlashlightOn,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(19.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = stringResource(style.labelRes),
                    color = ObsidianOnCard,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text =
                        if (supportsSlider) {
                            "$displayPct%"
                        } else {
                            stringResource(R.string.ax_dynamic_bar_on)
                        },
                    color = ObsidianSecondary,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
            }

            Row(
                modifier =
                    Modifier
                        .height(32.dp)
                        .clip(ShapeChip)
                        .background(if (obsidian) ObsidianPillBg else DestructiveBg)
                        .clickable { interactor.dismissEvent(event) }
                        .padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = stringResource(R.string.ax_dynamic_bar_dismiss),
                    color = if (obsidian) ObsidianOnCard else OnDestructiveText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }

        if (supportsSlider) {
            TorchHorizontalSlider(
                fraction = dragFraction,
                isDragging = isDragging,
                maxLevel = maxLevel,
                accent = accent,
                onDragStart = { startFrac ->
                    isDragging = true
                    dragFraction = startFrac
                    val level = (startFrac * maxLevel).roundToInt().coerceIn(1, maxLevel)
                    if (level != localLevel) {
                        localLevel = level
                        interactor.setTorchLevelTemporary(level)
                    }
                },
                onDrag = { newFrac ->
                    dragFraction = newFrac
                    val level = (newFrac * maxLevel).roundToInt().coerceIn(1, maxLevel)
                    if (level != localLevel) {
                        localLevel = level
                        interactor.setTorchLevelTemporary(level)
                        true
                    } else {
                        false
                    }
                },
                onDragFinish = { finalFrac ->
                    val finalLevel = (finalFrac * maxLevel).roundToInt().coerceIn(1, maxLevel)
                    localLevel = finalLevel
                    dragFraction = (finalLevel.toFloat() / maxLevel).coerceIn(0f, 1f)
                    isDragging = false
                    interactor.setTorchLevel(finalLevel)
                },
                onDragCancel = {
                    isDragging = false
                    val clamped = event.level.coerceIn(0, maxLevel)
                    localLevel = clamped
                    dragFraction = (clamped.toFloat() / maxLevel).coerceIn(0f, 1f)
                },
            )
        }
    }
}

@Composable
private fun TorchHorizontalSlider(
    fraction: Float,
    isDragging: Boolean,
    maxLevel: Int,
    accent: Color,
    onDragStart: (Float) -> Unit,
    onDrag: (Float) -> Boolean,
    onDragFinish: (Float) -> Unit,
    onDragCancel: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val swipeLock = LocalDismissSwipeLock.current
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragFinish by rememberUpdatedState(onDragFinish)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)

    val animatedFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "torch_slider_frac",
    )
    val visualFraction = if (isDragging) fraction.coerceIn(0f, 1f) else animatedFraction

    val fillBrush = remember(accent) {
        Brush.horizontalGradient(
            colors = listOf(
                Color(0xFFF59E0B),
                accent,
            )
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.FlashlightOff,
            contentDescription = null,
            tint = OnCardSecondary.copy(alpha = 0.65f),
            modifier = Modifier.size(15.dp),
        )

        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .height(32.dp)
                    .pointerInput(swipeLock) {
                        awaitEachGesture {
                            awaitPointerEvent()
                            swipeLock.value = true
                            try {
                                do {
                                    val ev = awaitPointerEvent()
                                } while (ev.changes.any { it.pressed })
                            } finally {
                                swipeLock.value = false
                            }
                        }
                    }
                    .pointerInput(maxLevel) {
                        detectTapGestures { offset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val f = (offset.x / w).coerceIn(0f, 1f)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnDragFinish(f)
                        }
                    }
                    .pointerInput(maxLevel) {
                        var latestFrac = visualFraction
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                latestFrac = (offset.x / w).coerceIn(0f, 1f)
                                currentOnDragStart(latestFrac)
                            },
                            onDragEnd = {
                                currentOnDragFinish(latestFrac)
                            },
                            onDragCancel = {
                                currentOnDragCancel()
                            },
                            onHorizontalDrag = { change, _ ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                latestFrac = (change.position.x / w).coerceIn(0f, 1f)
                                if (currentOnDrag(latestFrac)) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                change.consume()
                            },
                        )
                    },
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(ObsidianPillBg),
            ) {
                val minFill = 22.dp
                val targetW = (maxWidth * visualFraction).coerceIn(
                    if (visualFraction > 0.01f) minFill else 0.dp,
                    maxWidth,
                )
                if (targetW > 0.dp) {
                    Box(
                        modifier =
                            Modifier
                                .width(targetW)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(9.dp))
                                .background(fillBrush),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .padding(end = 5.dp)
                                    .size(width = 4.dp, height = 10.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF06070A).copy(alpha = 0.65f)),
                        )
                    }
                }
            }
        }

        Icon(
            imageVector = Icons.Filled.FlashlightOn,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun RowScope.CompactTorchRow(event: IslandEvent.Torch) {
    val style = eventStyleFor(event)
    style.icon?.let { Icon(it, null, tint = style.accent, modifier = Modifier.size(SpaceXxl)) }
    Spacer(Modifier.width(SpaceSm))
    Text(
        stringResource(style.labelRes),
        color = SubtleGray,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        modifier = Modifier.weight(1f),
    )
    if (event.supportsLevel && event.maxLevel > 0) {
        val pct = (event.level.toFloat() / event.maxLevel * 100).toInt()
        Text("$pct%", color = style.accent, style = PillAccent)
    } else {
        Text(stringResource(R.string.ax_dynamic_bar_on), color = style.accent, style = PillAccent)
    }
}
