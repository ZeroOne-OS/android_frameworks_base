/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.systemui.statusbar.quickactions.island.ui.compose

import android.graphics.Rect
import android.graphics.RectF
import android.view.DisplayCutout
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.axdynamicbar.shared.IslandLookColors
import com.android.systemui.axdynamicbar.shared.LobedShape
import com.android.systemui.axdynamicbar.shared.islandLookColors
import com.android.systemui.axdynamicbar.shared.toScaledBitmap
import com.android.systemui.axdynamicbar.ui.compose.IslandActivity
import com.android.systemui.axdynamicbar.ui.compose.IslandBadge
import com.android.systemui.axdynamicbar.ui.compose.islandRim
import com.android.systemui.res.R
import com.android.systemui.statusbar.quickactions.island.shared.DynamicIslandFeatureSettings
import com.android.systemui.statusbar.quickactions.island.shared.DynamicIslandFeatureSettings.observeDynamicIslandScale
import com.android.systemui.statusbar.quickactions.island.shared.DynamicIslandFeatureSettings.observeDynamicIslandVerticalOffset
import com.android.systemui.statusbar.quickactions.island.shared.DynamicIslandFeatureSettings.observeDynamicIslandWidth
import kotlin.math.ceil

/** The height of the pill and how wide it may get, from the settings and the status bar. */
@Immutable
internal data class IslandPillSize(val height: Dp, val minWidth: Dp, val maxWidth: Dp)

@Composable
internal fun rememberIslandPillSize(ink: Boolean): IslandPillSize {
    val statusBarHeight = dimensionResource(R.dimen.status_bar_height)
    val fits = (statusBarHeight - PillVerticalMargin * 2).coerceIn(MinPillHeight, MaxPillHeight)
    val height = fits * rememberDynamicIslandHeightScale() * if (ink) INK_HEIGHT else 1f
    return IslandPillSize(height, rememberDynamicIslandWidth(), MaxDynamicIslandWidth)
}

/**
 * The island at rest: what goes on in the badge on one side of the camera, and the one thing worth
 * reading on the other.
 */
@Composable
internal fun StatusBarDynamicIslandChip(
    activity: IslandActivity,
    size: IslandPillSize,
    cutoutSpec: DynamicIslandCutoutSpec,
    /** False without a camera to go around. */
    hasCamera: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val colors = islandLookColors(activity.tone, warm = activity.isWarm)
    val shape = RoundedCornerShape(50)
    val description =
        listOf(activity.app, activity.value.ifEmpty { activity.title })
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString()
    IslandPillRow(
        activity = activity,
        colors = colors,
        height = size.height,
        cameraGap = if (hasCamera) cutoutSpec.embeddedGapWidth else NoCameraGap,
        modifier =
            modifier
                .widthIn(min = size.minWidth, max = size.maxWidth)
                .clip(shape)
                .background(colors.pill)
                .border(width = 1.dp, color = colors.pillBorder, shape = shape)
                .islandPillProgress(activity, colors)
                .combinedClickable(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        onTap()
                    },
                    onLongClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        onLongPress()
                    },
                )
                .semantics(mergeDescendants = true) { contentDescription = description },
    )
}

/** The content of the pill, which the quick buttons also have at their top. */
@Composable
internal fun IslandPillRow(
    activity: IslandActivity,
    colors: IslandLookColors,
    height: Dp,
    cameraGap: Dp,
    modifier: Modifier = Modifier,
    sidePadding: Dp = if (colors.ink) 12.dp else 5.dp,
) {
    CameraSplitRow(
        leadingCount = 1,
        cameraGap = cameraGap,
        modifier = modifier.heightIn(min = height).padding(horizontal = sidePadding),
    ) {
        UprightContent {
            IslandBadge(
                activity = activity,
                colors = colors,
                size = if (colors.ink) height * 0.53f else height - 10.dp,
            )
        }
        val isPlaying = activity.isPlaying
        if (isPlaying != null) {
            UprightContent(modifier = Modifier.padding(end = if (colors.ink) 0.dp else 6.dp)) {
                AudioReactiveBars(
                    isPlaying = isPlaying,
                    color = colors.accent,
                    barWidth = 3.5.dp,
                    maxBarHeight = 16.dp,
                    spacing = 3.dp,
                )
            }
        } else {
            UprightContent(modifier = Modifier.padding(end = if (colors.ink) 0.dp else 6.dp)) {
                Text(
                    text = activity.value,
                    color = colors.onPill,
                    style = islandValueStyle(colors.ink, height),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 16 sp, but never too tall for the pill when the font size is turned up. */
@Composable
private fun islandValueStyle(ink: Boolean, height: Dp): TextStyle =
    with(LocalDensity.current) {
        val fontSize = minOf(16.sp.toPx(), (height * 0.45f).toPx()).toSp()
        TextStyle(
            fontSize = fontSize,
            lineHeight = fontSize * 1.2f,
            fontWeight = if (ink) FontWeight.Medium else FontWeight.Bold,
            fontFeatureSettings = "tnum",
        )
    }

/** Ink draws the progress along the edge of the pill. Tonal keeps it for the bubble and the card. */
private fun Modifier.islandPillProgress(
    activity: IslandActivity,
    colors: IslandLookColors,
): Modifier {
    val progress = activity.progress ?: return this
    if (!colors.ink) return this
    return islandRim(progress, colors.accent, colors.track, stroke = 2.5.dp, radius = 100.dp)
}

/** A second activity, small and round beside the pill. A tap swaps the two. */
@Composable
internal fun StatusBarDynamicIslandBubble(
    activity: IslandActivity,
    height: Dp,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val colors = islandLookColors(activity.tone, warm = activity.isWarm)
    val progress = activity.progress
    val picture = activity.picture
    val description = activity.app.ifEmpty { activity.title }
    Box(
        modifier =
            modifier
                .size(height)
                .clip(CircleShape)
                .background(colors.bubble)
                .border(width = 1.dp, color = colors.pillBorder, shape = CircleShape)
                .combinedClickable(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        onTap()
                    }
                )
                .semantics(mergeDescendants = true) { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (progress != null) {
            // Inside the edge in Tonal, on the edge in Ink.
            Box(
                Modifier.size(if (colors.ink) height else height - 3.dp)
                    .islandRim(
                        progress = progress,
                        color = colors.onBubble,
                        track = if (colors.ink) colors.track else colors.onBubble.copy(alpha = 0.22f),
                        stroke = if (colors.ink) 2.5.dp else 3.dp,
                        radius = height,
                    )
            )
        }
        if (picture != null) {
            Image(
                bitmap = picture.toScaledBitmap(height * 0.6f),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier.size(height * 0.6f)
                        .clip(if (colors.ink) CircleShape else LobedShape(activity.lobes)),
            )
        } else {
            Icon(
                activity.symbol,
                contentDescription = null,
                tint = colors.onBubble,
                modifier = Modifier.size(height * 0.45f),
            )
        }
    }
}

/**
 * Keeps the first [leadingCount] children before a centred gap and the rest after it. Both sides
 * take the same width so the gap stays over the camera.
 */
@Composable
private fun CameraSplitRow(
    leadingCount: Int,
    cameraGap: Dp,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gapPx = cameraGap.roundToPx()
        val spacingPx = CameraSplitSpacing.roundToPx()
        val sideMaxPx = ((constraints.maxWidth - gapPx) / 2).coerceAtLeast(0)

        fun measureSide(items: List<Measurable>): List<Placeable> {
            var remaining = sideMaxPx
            return items.map { item ->
                item
                    .measure(
                        Constraints(
                            maxWidth = remaining.coerceAtLeast(0),
                            maxHeight = constraints.maxHeight,
                        )
                    )
                    .also { remaining -= it.width + spacingPx }
            }
        }

        fun List<Placeable>.span() =
            if (isEmpty()) 0 else sumOf { it.width } + spacingPx * (size - 1)

        val leading = measureSide(measurables.take(leadingCount))
        val trailing = measureSide(measurables.drop(leadingCount))
        val side = maxOf(leading.span(), trailing.span())
        val width = (side * 2 + gapPx).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height =
            (leading + trailing)
                .maxOfOrNull { it.height }
                ?.coerceIn(constraints.minHeight, constraints.maxHeight)
                ?: constraints.minHeight
        layout(width, height) {
            var x = 0
            leading.forEach {
                it.placeRelative(x, (height - it.height) / 2)
                x += it.width + spacingPx
            }
            x = width
            trailing.asReversed().forEach {
                x -= it.width
                it.placeRelative(x, (height - it.height) / 2)
                x -= spacingPx
            }
        }
    }
}

private val CameraSplitSpacing = 6.dp
private val NoCameraGap = 10.dp
private val PillVerticalMargin = 3.dp
private val MinPillHeight = 32.dp
private val MaxPillHeight = 40.dp
private const val INK_HEIGHT = 0.95f
internal val CallExtraHeight = 2.dp
internal val CallMinWidth = 146.dp
private val MinDynamicIslandWidth = 72.dp
private val MaxDynamicIslandWidth = 196.dp
private val DynamicIslandEmbeddedGapFallbackWidth = 34.dp
private val DynamicIslandEmbeddedGapMinWidth = 28.dp
private val DynamicIslandEmbeddedGapMaxWidth = 76.dp
private val DynamicIslandEmbeddedGapSidePadding = 6.dp

data class DynamicIslandCutoutSpec(
    val embeddedGapWidth: Dp,
    val horizontalOffset: Dp,
    /** The camera's centre in window pixels, or null with no top cutout. */
    val cutoutCenterX: Float? = null,
    val cutoutCenterY: Float? = null,
    val verticalOffset: Dp,
)

@Composable
fun rememberDynamicIslandCutoutSpec(): DynamicIslandCutoutSpec {
    val density = LocalDensity.current
    val view = LocalView.current
    val verticalOffsetPercent = rememberDynamicIslandVerticalOffsetPercent()
    val statusBarHeight = dimensionResource(R.dimen.status_bar_height)
    var cameraAlignOffsetYPx by remember { mutableFloatStateOf(0f) }
    DisposableEffect(view) {
        val listener =
            View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                val hole =
                    (v.rootWindowInsets?.displayCutout ?: v.display?.cutout)
                        ?.dynamicIslandHoleRect()
                cameraAlignOffsetYPx =
                    dynamicIslandCameraCenterOffsetYPx(
                        v,
                        hole,
                        v.resources.displayMetrics.density,
                    )
            }
        view.addOnLayoutChangeListener(listener)
        listener.onLayoutChange(view, 0, 0, 0, 0, 0, 0, 0, 0)
        onDispose { view.removeOnLayoutChangeListener(listener) }
    }
    val displayCutout = view.rootWindowInsets?.displayCutout ?: view.display?.cutout
    val topCutout = displayCutout?.topBoundingRectOrNull()
    val rootWidthPx =
        when {
            view.rootView.width > 0 -> view.rootView.width
            view.width > 0 -> view.width
            else -> view.resources.configuration.windowConfiguration.maxBounds.width()
        }

    return with(density) {
        // Percent of the status bar, so the same setting is the same fraction of the bar at
        // every density and resolution.
        // The user's offset stays "extra". The camera alignment is added underneath it.
        val verticalOffsetDp =
            statusBarHeight * (verticalOffsetPercent / 100f) + cameraAlignOffsetYPx.toDp()
        if (topCutout == null || rootWidthPx <= 0) {
            DynamicIslandCutoutSpec(
                embeddedGapWidth = DynamicIslandEmbeddedGapFallbackWidth,
                horizontalOffset = 0.dp,
                verticalOffset = verticalOffsetDp,
            )
        } else {
            val embeddedGapWidthDp =
                (topCutout.width().toDp() + (DynamicIslandEmbeddedGapSidePadding * 2))
                    .coerceIn(
                        DynamicIslandEmbeddedGapMinWidth,
                        DynamicIslandEmbeddedGapMaxWidth,
                    )
            val horizontalOffsetDp = (topCutout.exactCenterX() - (rootWidthPx / 2f)).toDp()
            DynamicIslandCutoutSpec(
                embeddedGapWidth = embeddedGapWidthDp,
                horizontalOffset = horizontalOffsetDp,
                cutoutCenterX = topCutout.exactCenterX(),
                cutoutCenterY = topCutout.exactCenterY(),
                verticalOffset = verticalOffsetDp,
            )
        }
    }
}

/**
 * Spec for an island docked to a camera on a side edge. The pill is laid out in its own rotated
 * frame, where its main axis runs along the edge, so the camera gap is the hole's height. A null
 * [edge] is unused; callers always invoke this so the composition stays stable when docking.
 */
@Composable
fun rememberDynamicIslandSideCutoutSpec(
    edge: DynamicIslandCutoutEdge?
): DynamicIslandCutoutSpec {
    val density = LocalDensity.current
    return remember(edge, density) {
        if (edge == null) {
            DynamicIslandCutoutSpec(
                embeddedGapWidth = DynamicIslandEmbeddedGapFallbackWidth,
                horizontalOffset = 0.dp,
                verticalOffset = 0.dp,
            )
        } else {
            with(density) {
                val embeddedGapWidthDp =
                    (edge.hole.height().toDp() + (DynamicIslandEmbeddedGapSidePadding * 2))
                        .coerceIn(
                            DynamicIslandEmbeddedGapMinWidth,
                            DynamicIslandEmbeddedGapMaxWidth,
                        )
                DynamicIslandCutoutSpec(
                    embeddedGapWidth = embeddedGapWidthDp,
                    horizontalOffset = 0.dp,
                    verticalOffset = 0.dp,
                )
            }
        }
    }
}

/**
 * The top cutout's extent, from its path when there is one. Some devices' bounding rects do not
 * match their cutout (phone2 reports 454-540 for a camera drawn at 511-569), and the island has
 * to sit on the camera itself.
 */
internal fun DisplayCutout.dynamicIslandHoleRect(): Rect? = topBoundingRectOrNull()

/**
 * The camera hole inside [boundingRect], a bounding rect of this cutout on a side edge. The top
 * edge keeps [dynamicIslandHoleRect], whose path bounds are not clipped to the reported rect,
 * because some devices' top rect does not contain the camera.
 */
fun DisplayCutout.dynamicIslandHoleWithin(boundingRect: Rect): Rect {
    val path = cutoutPath ?: return Rect(boundingRect)
    val pathBounds = RectF()
    path.computeBounds(pathBounds, true)
    if (pathBounds.isEmpty) return Rect(boundingRect)
    val hole = Rect()
    pathBounds.roundOut(hole)
    return if (Rect.intersects(hole, boundingRect)) hole else Rect(boundingRect)
}

private fun DisplayCutout.topBoundingRectOrNull(): Rect? {
    val top = getBoundingRectTop().takeUnless { it.isEmpty } ?: return null
    val path = cutoutPath ?: return top
    val bounds = RectF()
    path.computeBounds(bounds, true)
    if (bounds.isEmpty || bounds.top > top.bottom) return top
    return Rect(
        bounds.left.toInt(),
        bounds.top.toInt(),
        ceil(bounds.right).toInt(),
        ceil(bounds.bottom).toInt(),
    )
}

@Composable
private fun rememberDynamicIslandWidth(): Dp {
    val context = LocalContext.current
    val widthDp by
        remember { observeDynamicIslandWidth(context) }.collectAsState(initial = DynamicIslandFeatureSettings.WIDTH_DEFAULT)
    return widthDp.dp.coerceIn(MinDynamicIslandWidth, MaxDynamicIslandWidth)
}

@Composable
private fun rememberDynamicIslandHeightScale(): Float {
    val context = LocalContext.current
    val heightScale by
        remember { observeDynamicIslandScale(context, DynamicIslandFeatureSettings.HEIGHT_SCALE) }
            .collectAsState(initial = 1f)
    return heightScale
}

@Composable
private fun rememberDynamicIslandVerticalOffsetPercent(): Int {
    val context = LocalContext.current
    val verticalOffsetPercent by
        remember { observeDynamicIslandVerticalOffset(context) }
            .collectAsState(initial = 0)
    return verticalOffsetPercent
}
