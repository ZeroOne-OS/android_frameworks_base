/*
 * Copyright (C) 2026 ZeroOne-OS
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
package com.android.systemui.axdynamicbar.ui.compose

import android.graphics.drawable.Drawable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.axdynamicbar.shared.IslandLookColors
import com.android.systemui.axdynamicbar.shared.LobedShape
import com.android.systemui.axdynamicbar.shared.ObsidianCapsuleContainer
import com.android.systemui.axdynamicbar.shared.ObsidianMaxWidth
import com.android.systemui.axdynamicbar.shared.islandLookColors
import com.android.systemui.axdynamicbar.shared.toScaledBitmap
import kotlin.math.min
import kotlin.math.roundToInt

/** Where the camera sits in the card when the card lies over it. */
internal data class IslandCardCamera(
    /** From the top of the card to the middle of the camera. */
    val centerY: Dp,
    val gap: Dp,
)

/**
 * The card of [activity] in the look of the current theme. With [camera] the top row runs on both
 * sides of the camera.
 */
@Composable
internal fun IslandActivityCard(
    activity: IslandActivity,
    modifier: Modifier = Modifier,
    camera: IslandCardCamera? = null,
    showShadow: Boolean = true,
) {
    val colors = islandLookColors(activity.tone)
    val rim = activity.progress.takeIf { colors.ink }
    ObsidianCapsuleContainer(
        accent = colors.accent,
        modifier =
            modifier
                .widthIn(max = ObsidianMaxWidth)
                .fillMaxWidth()
                .then(
                    if (rim != null) {
                        Modifier.islandRim(
                            animatedProgress(rim),
                            colors.accent,
                            InkCardRimTrack,
                            stroke = 3.dp,
                            radius = 44.dp,
                        )
                    } else {
                        Modifier
                    }
                ),
        contentPadding = islandCardPadding(colors.ink, camera),
        showShadow = showShadow,
    ) {
        IslandActivityBody(activity, colors, camera)
    }
}

/** The space around the content of a card, with its top row in line with the camera. */
internal fun islandCardPadding(ink: Boolean, camera: IslandCardCamera?): PaddingValues {
    val side = if (ink) 24.dp else 18.dp
    val top = if (ink) 13.dp else 14.dp
    return PaddingValues(
        start = side,
        end = side,
        top = camera?.let { (it.centerY - TopRowHeight / 2).coerceAtLeast(4.dp) } ?: top,
        bottom = if (ink) 12.dp else 18.dp,
    )
}

/** The content of a card on its own, for a place that has a surface already. */
@Composable
internal fun IslandActivityBody(
    activity: IslandActivity,
    colors: IslandLookColors = islandLookColors(activity.tone),
    camera: IslandCardCamera? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier =
                if (activity.onOpen != null) {
                    Modifier.clickable(
                        interactionSource = null,
                        indication = null,
                        role = Role.Button,
                        onClick = activity.onOpen,
                    )
                } else {
                    Modifier
                },
        ) {
            IslandTopRow(activity.app, activity.side, colors, camera?.gap)
            activity.strip?.let { IslandStripRow(it, colors) }
            if (activity.title.isNotEmpty()) IslandHeadline(activity, colors)
        }
        activity.progress?.takeUnless { colors.ink }?.let { IslandBar(it, colors, height = 8.dp) }
        activity.extra?.let { IslandExtraRow(it, colors) }
        if (activity.hasButtonsInCard && activity.buttons.isNotEmpty()) {
            IslandButtonRow(activity.buttons, colors)
        }
    }
}

/** The app on one side of the camera, and the time or the state on the other. */
@Composable
internal fun IslandTopRow(
    app: String,
    side: String,
    colors: IslandLookColors,
    gap: Dp?,
    onSide: (() -> Unit)? = null,
) {
    val style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    Row(
        modifier = Modifier.fillMaxWidth().height(TopRowHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = app,
            color = colors.secondary,
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(gap ?: 12.dp))
        Text(
            text = side,
            color = colors.secondary,
            style = style.copy(fontFeatureSettings = "tnum", textAlign = TextAlign.End),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier.weight(1f)
                    .then(
                        if (onSide != null) {
                            Modifier.clickable(role = Role.Button, onClick = onSide)
                        } else {
                            Modifier
                        }
                    ),
        )
    }
}

@Composable
private fun IslandStripRow(strip: IslandStrip, colors: IslandLookColors) {
    val style =
        TextStyle(
            fontSize = if (colors.ink) 15.sp else 14.sp,
            fontWeight = if (colors.ink) FontWeight.Medium else FontWeight.SemiBold,
        )
    val open =
        strip.onClick?.let { Modifier.clickable(role = Role.Button, onClick = it) } ?: Modifier
    Column {
        Row(
            modifier =
                if (colors.ink) {
                    Modifier.fillMaxWidth().then(open).padding(bottom = 12.dp)
                } else {
                    Modifier.fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.strip)
                        .then(open)
                        .padding(horizontal = 16.dp)
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                strip.name,
                color = colors.onStrip,
                style = style,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                strip.side,
                color = colors.onStrip,
                style = style.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
        }
        if (colors.ink) HorizontalDivider(thickness = 1.dp, color = colors.track)
    }
}

@Composable
private fun IslandHeadline(activity: IslandActivity, colors: IslandLookColors) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (colors.ink) 16.dp else 14.dp),
    ) {
        activity.lead?.let { IslandLeadMark(it, colors) }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val size = titleSize(activity)
            Text(
                text = activity.title,
                color = colors.text,
                style =
                    TextStyle(
                        fontSize = size,
                        lineHeight = size * if (colors.ink) 1.2f else 1.13f,
                        fontWeight = if (colors.ink) FontWeight.Normal else FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                maxLines = if (activity.isLongTitle) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (activity.sub.isNotBlank()) {
                Text(
                    text = activity.sub,
                    color = colors.secondary,
                    style = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Large for a time or a name, smaller for a sentence. */
private fun titleSize(activity: IslandActivity): TextUnit =
    when {
        activity.title.length > 34 -> 20.sp
        activity.isLongTitle || activity.title.length > 16 -> 24.sp
        else -> 30.sp
    }

@Composable
private fun IslandLeadMark(lead: IslandLead, colors: IslandLookColors) {
    when (lead) {
        is IslandLead.Picture ->
            Image(
                bitmap = lead.image.toScaledBitmap(LeadSize),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier.size(LeadSize).clip(if (colors.ink) CircleShape else LobedShape(6)),
            )
        is IslandLead.Letter ->
            Box(
                modifier =
                    Modifier.size(if (colors.ink) 58.dp else LeadSize)
                        .clip(if (colors.ink) CircleShape else LobedShape(6))
                        .background(colors.letter),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    lead.text,
                    color = colors.onLetter,
                    fontSize = if (colors.ink) 24.sp else 25.sp,
                    fontWeight = if (colors.ink) FontWeight.Medium else FontWeight.Bold,
                    maxLines = 1,
                )
            }
        is IslandLead.Symbol ->
            if (colors.ink) {
                Icon(
                    lead.icon,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(44.dp),
                )
            } else {
                Box(
                    modifier =
                        Modifier.size(LeadSize).clip(LobedShape(8)).background(colors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        lead.icon,
                        contentDescription = null,
                        tint = colors.onAccent,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
    }
}

@Composable
private fun IslandExtraRow(extra: IslandExtra, colors: IslandLookColors) {
    val height = if (colors.ink) 6.dp else 8.dp
    when (extra) {
        is IslandExtra.Steps ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                repeat(extra.total) { step ->
                    Box(
                        Modifier.weight(1f)
                            .height(height)
                            .clip(CircleShape)
                            .background(if (step < extra.done) colors.accent else colors.track)
                    )
                }
            }
        is IslandExtra.Meters ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                extra.items.forEach { meter ->
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row {
                            Text(
                                meter.label,
                                color = colors.secondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${meter.percent}%",
                                color = colors.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        IslandBar(meter.percent / 100f, colors, height)
                    }
                }
            }
        is IslandExtra.Slider -> IslandSlider(extra, colors)
        is IslandExtra.Sound ->
            WaveformAnimation(
                color = if (extra.isLive) colors.accent else colors.secondary,
                modifier = Modifier.fillMaxWidth().height(28.dp),
                isAnimating = extra.isLive,
                barCount = 44,
            )
        is IslandExtra.Content -> extra.content()
    }
}

@Composable
private fun IslandBar(progress: Float, colors: IslandLookColors, height: Dp) {
    Box(
        Modifier.fillMaxWidth().height(height).clip(CircleShape).background(colors.track)
    ) {
        Box(
            Modifier.fillMaxHeight()
                .fillMaxWidth(animatedProgress(progress))
                .clip(CircleShape)
                .background(colors.accent)
        )
    }
}

@Composable
private fun animatedProgress(progress: Float): Float =
    animateFloatAsState(
            targetValue = progress.coerceIn(0f, 1f),
            animationSpec = spring(stiffness = Spring.StiffnessLow),
            label = "island_progress",
        )
        .value

/** A thick slider that cannot go below the first step, so it never turns the thing off. */
@Composable
private fun IslandSlider(slider: IslandExtra.Slider, colors: IslandLookColors) {
    val maxLevel = slider.maxLevel.coerceAtLeast(1)
    val haptic = LocalHapticFeedback.current
    val swipeLock = LocalDismissSwipeLock.current
    val onChange by rememberUpdatedState(slider.onChange)
    val onDone by rememberUpdatedState(slider.onDone)
    var isDragging by remember { mutableStateOf(false) }
    var level by remember { mutableIntStateOf(slider.level.coerceIn(1, maxLevel)) }
    LaunchedEffect(slider.level, maxLevel) {
        if (!isDragging) level = slider.level.coerceIn(1, maxLevel)
    }
    fun moveTo(x: Float, width: Int) {
        val fraction = (x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
        val next = (fraction * maxLevel).roundToInt().coerceIn(1, maxLevel)
        if (next == level) return
        level = next
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onChange(next)
    }
    fun finish() {
        isDragging = false
        swipeLock.value = false
        onDone(level)
    }
    Box(
        modifier =
            Modifier.fillMaxWidth()
                // The touch area is taller than what is drawn.
                .height(if (colors.ink) 32.dp else 40.dp)
                .semantics {
                    progressBarRangeInfo =
                        ProgressBarRangeInfo(level.toFloat(), 1f..maxLevel.toFloat())
                    setProgress { target ->
                        level = target.roundToInt().coerceIn(1, maxLevel)
                        onDone(level)
                        true
                    }
                }
                .pointerInput(maxLevel) {
                    detectTapGestures { offset ->
                        moveTo(offset.x, size.width)
                        onDone(level)
                    }
                }
                .pointerInput(maxLevel) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            swipeLock.value = true
                            moveTo(offset.x, size.width)
                        },
                        onDragEnd = { finish() },
                        onDragCancel = { finish() },
                        onHorizontalDrag = { change, _ ->
                            moveTo(change.position.x, size.width)
                            change.consume()
                        },
                    )
                },
        contentAlignment = Alignment.Center,
    ) {
        IslandBar(level.toFloat() / maxLevel, colors, if (colors.ink) 14.dp else 28.dp)
    }
}

@Composable
internal fun IslandButtonRow(
    buttons: List<IslandButton>,
    colors: IslandLookColors,
    modifier: Modifier = Modifier,
    height: Dp = if (colors.ink) 52.dp else 56.dp,
) {
    val shown = buttons.take(MAX_BUTTONS)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (colors.ink) 0.dp else 6.dp),
    ) {
        shown.forEach { IslandActionButton(it, colors, height, isCrowded = shown.size > 2) }
    }
}

@Composable
private fun RowScope.IslandActionButton(
    button: IslandButton,
    colors: IslandLookColors,
    height: Dp,
    isCrowded: Boolean,
) {
    val stands = button.role == IslandButtonRole.MAIN || button.role == IslandButtonRole.ANSWER
    val container =
        when {
            colors.ink -> Color.Transparent
            button.isOn || button.role == IslandButtonRole.MAIN -> colors.accent
            button.role == IslandButtonRole.END -> colors.end
            button.role == IslandButtonRole.ANSWER -> colors.answer
            else -> colors.button
        }
    val content =
        when {
            button.role == IslandButtonRole.END -> colors.onEnd
            button.role == IslandButtonRole.ANSWER -> colors.onAnswer
            button.isOn || button.role == IslandButtonRole.MAIN ->
                if (colors.ink) colors.accent else colors.onAccent
            else -> colors.onButton
        }
    val isRound = button.role != IslandButtonRole.NORMAL || button.isOn
    val interactions = remember { MutableInteractionSource() }
    val isPressed by interactions.collectIsPressedAsState()
    val radius by
        animateDpAsState(
            // A round button gets squarer under the finger, a square one rounder.
            targetValue =
                when {
                    isRound -> if (isPressed) 14.dp else height / 2
                    isPressed -> 10.dp
                    else -> 18.dp
                },
            animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
            label = "island_button_corner",
        )
    Row(
        modifier =
            Modifier.weight(if (stands && !colors.ink) 1.25f else 1f)
                .height(height)
                .clip(RoundedCornerShape(radius))
                .background(container)
                .clickable(
                    interactionSource = interactions,
                    indication = ripple(color = content),
                    role = Role.Button,
                    onClick = button.onClick,
                )
                .semantics { if (button.isOn) selected = true }
                .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val showsLabel = button.hasLabel || button.icon == null
        button.icon?.let {
            Icon(
                it,
                contentDescription = button.label.takeUnless { showsLabel },
                tint = content,
                modifier = Modifier.size(if (showsLabel) 22.dp else 26.dp),
            )
        }
        if (showsLabel) {
            Text(
                text = button.label,
                color = content,
                fontSize = if (isCrowded && button.label.length > 9) 13.sp else 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** An app's picture or the symbol of [activity], in the badge of the Tonal look or bare in Ink. */
@Composable
internal fun IslandBadge(
    activity: IslandActivity,
    colors: IslandLookColors,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val picture: Drawable? = activity.picture
    when {
        picture != null ->
            Image(
                bitmap = picture.toScaledBitmap(size),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    modifier
                        .size(size)
                        .clip(if (colors.ink) CircleShape else LobedShape(activity.lobes)),
            )
        colors.ink ->
            Icon(
                activity.symbol,
                contentDescription = null,
                tint = colors.onBadge,
                modifier = modifier.size(size),
            )
        else ->
            Box(
                modifier =
                    modifier
                        .size(size)
                        .clip(LobedShape(activity.lobes))
                        .background(colors.badge),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    activity.symbol,
                    contentDescription = null,
                    tint = colors.onBadge,
                    modifier = Modifier.size(size * 0.56f),
                )
            }
    }
}

/**
 * Draws [progress] along the edge of a pill or a card, clockwise from the middle of the top, on top
 * of the content.
 */
internal fun Modifier.islandRim(
    progress: Float,
    color: Color,
    track: Color,
    stroke: Dp,
    radius: Dp,
): Modifier = drawWithCache {
    val width = stroke.toPx()
    val inset = width / 2f
    val bounds = Rect(inset, inset, size.width - inset, size.height - inset)
    val corner = min(radius.toPx(), size.minDimension / 2f) - inset
    val edge = edgeFromTop(bounds, corner.coerceAtLeast(0f))
    val measure = PathMeasure().apply { setPath(edge, false) }
    val done = Path()
    measure.getSegment(0f, measure.length * progress.coerceIn(0f, 1f), done, true)
    val style = Stroke(width, cap = StrokeCap.Round)
    onDrawWithContent {
        drawContent()
        drawPath(edge, track, style = style)
        if (progress > 0f) drawPath(done, color, style = style)
    }
}

private fun edgeFromTop(bounds: Rect, corner: Float): Path =
    Path().apply {
        val across = corner * 2f
        moveTo(bounds.center.x, bounds.top)
        lineTo(bounds.right - corner, bounds.top)
        arcTo(
            Rect(bounds.right - across, bounds.top, bounds.right, bounds.top + across),
            -90f,
            90f,
            false,
        )
        lineTo(bounds.right, bounds.bottom - corner)
        arcTo(
            Rect(bounds.right - across, bounds.bottom - across, bounds.right, bounds.bottom),
            0f,
            90f,
            false,
        )
        lineTo(bounds.left + corner, bounds.bottom)
        arcTo(
            Rect(bounds.left, bounds.bottom - across, bounds.left + across, bounds.bottom),
            90f,
            90f,
            false,
        )
        lineTo(bounds.left, bounds.top + corner)
        arcTo(
            Rect(bounds.left, bounds.top, bounds.left + across, bounds.top + across),
            180f,
            90f,
            false,
        )
        lineTo(bounds.center.x, bounds.top)
    }

private val TopRowHeight = 20.dp
private val LeadSize = 60.dp
private val InkCardRimTrack = Color(0xFF23292B)
private const val MAX_BUTTONS = 3
