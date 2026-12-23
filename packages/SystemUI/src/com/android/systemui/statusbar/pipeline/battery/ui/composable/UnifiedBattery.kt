/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.statusbar.pipeline.battery.ui.composable

import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFirstOrNull
import com.android.systemui.battery.ThemedBatteryBody
import com.android.systemui.common.ui.compose.load
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.statusbar.phone.domain.interactor.IsAreaDark
import com.android.systemui.statusbar.pipeline.battery.data.repository.BatteryRepository
import com.android.systemui.statusbar.pipeline.battery.shared.BATTERY_FULL
import com.android.systemui.statusbar.pipeline.battery.shared.ui.BatteryColors
import com.android.systemui.statusbar.pipeline.battery.shared.ui.BatteryFrame
import com.android.systemui.statusbar.pipeline.battery.shared.ui.BatteryGlyph
import com.android.systemui.statusbar.pipeline.battery.shared.ui.PathSpec
import com.android.systemui.statusbar.pipeline.battery.ui.viewmodel.BatteryViewModel
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Digits are round at the corners, so their box may stick out of the circle a little. */
private const val ROUND_FIT = 1.04f

// Experimentally-determined value
private const val INTER_GLYPH_PADDING_PX = 0.8f

/** Calculate the right-edge of the clip for the fill-rect, based on a level of [0-BATTERY_FULL] */
private fun Int.scaledLevel(): Float {
    val endSide = BatteryFrame.innerWidth
    return ceil((toFloat() / BATTERY_FULL) * endSide)
}

/**
 * A battery icon that will optionally display the percentage inside. Battery state attributions are
 * layered on top with a cutout path around them for visibility.
 *
 * This icon is designed to be parameterized on the height. The only valid way to use it is by
 * explicitly setting `Modifier.height()`, and using `Modifier.wrapContentWidth()` together.
 *
 * @param showProtection If true, the frame of the battery will draw a protection path using the
 *   attribution color. The protection path is [BatteryFrame.protectionPathWidth] wide.
 */
@Composable
fun UnifiedBattery(
    viewModel: BatteryViewModel,
    isDarkProvider: () -> IsAreaDark,
    modifier: Modifier = Modifier,
    /** When false (e.g. quick settings), do not apply accent tint even if setting is on */
    useAccentTintInContext: Boolean = true,
    /** When set, fill/attribution use this color so the icon matches nearby status icons. */
    iconTint: Color? = null,
    showProtection: Boolean = false,
) {
    var bounds by remember { mutableStateOf(Rect()) }

    val effectiveColorProfile =
        if (useAccentTintInContext) viewModel.colorProfile else viewModel.stateColorProfile

    val colorProvider = {
        val base =
            if (isDarkProvider().isDarkTheme(bounds)) {
                effectiveColorProfile.dark
            } else {
                effectiveColorProfile.light
            }
        val tint = iconTint
        if (tint != null && !base.hasStateFill()) {
            BatteryColors.MatchedIconTint(base, tint)
        } else {
            base
        }
    }

    BatteryLayout(
        attribution = viewModel.attribution,
        iconStyleProvider = { viewModel.batteryIconStyle },
        levelProvider = { viewModel.level },
        showLevelProvider = { viewModel.glyphList.isNotEmpty() },
        isFullProvider = { viewModel.isFull },
        glyphsProvider = { viewModel.glyphList },
        colorsProvider = colorProvider,
        modifier =
            modifier.sysuiResTag(BatteryViewModel.TEST_TAG).onLayoutRectChanged {
                relativeLayoutBounds ->
                bounds =
                    with(relativeLayoutBounds.boundsInScreen) { Rect(left, top, right, bottom) }
            },
        contentDescription = viewModel.contentDescription.load() ?: "",
        showProtection = showProtection,
    )
}

@Composable
fun BatteryLayout(
    attribution: BatteryGlyph?,
    iconStyleProvider: () -> Int,
    levelProvider: () -> Int?,
    showLevelProvider: () -> Boolean,
    isFullProvider: () -> Boolean,
    glyphsProvider: () -> List<BatteryGlyph>,
    colorsProvider: () -> BatteryColors,
    modifier: Modifier = Modifier,
    contentDescription: String = "",
    showProtection: Boolean = false,
) {
    Layout(
        content = {
            val iconStyle = iconStyleProvider()

            if (iconStyle == BatteryRepository.ICON_STYLE_THEMED) {
                ThemedBatteryBody(
                    levelProvider = levelProvider,
                    colorsProvider = colorsProvider,
                    showLevelProvider = showLevelProvider,
                    attr = attribution,
                    contentDescription = contentDescription,
                )
            } else if (
                iconStyle == BatteryRepository.ICON_STYLE_CIRCLE ||
                    iconStyle == BatteryRepository.ICON_STYLE_CIRCLE_DOTTED
            ) {
                CircleBatteryBody(
                    attr = attribution,
                    iconStyleProvider = iconStyleProvider,
                    levelProvider = levelProvider,
                    showLevelProvider = showLevelProvider,
                    colorsProvider = colorsProvider,
                    modifier = Modifier.layoutId(BatteryMeasurePolicy.LayoutId.FrameCircle),
                    contentDescription = contentDescription,
                    showProtection = showProtection,
                )
            } else if (iconStyle == BatteryRepository.ICON_STYLE_FULL_CIRCLE) {
                FullCircleBatteryBody(
                    attr = attribution,
                    levelProvider = levelProvider,
                    showLevelProvider = showLevelProvider,
                    colorsProvider = colorsProvider,
                    modifier = Modifier.layoutId(BatteryMeasurePolicy.LayoutId.FrameCircle),
                    contentDescription = contentDescription,
                )
            } else if (
                iconStyle in
                    BatteryRepository.ICON_STYLE_IOS..BatteryRepository.ICON_STYLE_SQUIRCLE
            ) {
                ZeroOneCustomBatteryBody(
                    iconStyle = iconStyle,
                    attr = attribution,
                    levelProvider = levelProvider,
                    showLevelProvider = showLevelProvider,
                    colorsProvider = colorsProvider,
                    contentDescription = contentDescription,
                )
            } else if (iconStyle == BatteryRepository.ICON_STYLE_TEXT) {
                // Empty on purpose
            } else {
                BatteryBody(
                    pathSpec = BatteryFrame.bodyPathSpec,
                    levelProvider = levelProvider,
                    glyphsProvider = glyphsProvider,
                    isFullProvider = isFullProvider,
                    colorsProvider = colorsProvider,
                    modifier = Modifier.layoutId(BatteryMeasurePolicy.LayoutId.Frame),
                    contentDescription = contentDescription,
                    showProtection = showProtection,
                )
                if (attribution != null) {
                    BatteryAttribution(
                        attr = attribution,
                        colorsProvider = colorsProvider,
                        modifier =
                            Modifier.layoutId(
                                BatteryMeasurePolicy.LayoutId.Attribution(wrapped = attribution)
                            ),
                    )
                } else {
                    BatteryCap(
                        colorsProvider = colorsProvider,
                        isFullProvider = isFullProvider,
                        glyphsProvider = glyphsProvider,
                        modifier = Modifier.layoutId(BatteryMeasurePolicy.LayoutId.Cap),
                    )
                }
            }
        },
        measurePolicy = BatteryMeasurePolicy(),
        // [Offscreen] Enables the BlendMode.Clear usage for the battery attribution
        modifier = modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    )
}

class BatteryMeasurePolicy : MeasurePolicy {
    sealed class LayoutId {
        data object Frame : LayoutId()

        data object FrameCircle : LayoutId()

        data class FrameThemed(val width: Float, val height: Float) : LayoutId()

        data object Cap : LayoutId()

        // We don't have to depend on the whole [BatteryGlyph] here, we just need to know the
        // size so we can scale and measure appropriately
        data class Attribution(val wrapped: BatteryGlyph) : LayoutId()
    }

    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints,
    ): MeasureResult {
        val batteryFrame =
            measurables.fastFirstOrNull {
                it.layoutId == LayoutId.Frame || it.layoutId == LayoutId.FrameCircle
                    || it.layoutId is LayoutId.FrameThemed
            } ?: return layout(0, 0) {}

        // We will scale the entire battery icon based on the given height
        val scale =
            constraints.maxHeight /
                (BatteryFrame.innerHeight + (2 * BatteryFrame.protectionPathWidth))
        // Only the standard battery draws its body inside of the protection path; circles and themed
        // batteries have nothing to take back from their width.
        val protectionPathScaled =
            if (batteryFrame.layoutId == LayoutId.Frame) {
                (scale * BatteryFrame.protectionPathWidth).roundToInt()
            } else {
                0
            }

        val batterySize = BatteryFrame.bodyPathSpec.scaledSize(scale)
        val themed = batteryFrame.layoutId as? LayoutId.FrameThemed
        val frameW: Int
        val frameH: Int
        if (themed != null) {
            // As tall as the body of the standard battery, which leaves room for its protection path
            frameH = (BatteryFrame.innerHeight * scale).roundToInt()
            frameW = (themed.width * frameH / themed.height).roundToInt()
        } else if (batteryFrame.layoutId == LayoutId.FrameCircle) {
            frameW = batterySize.height.roundToInt()
            frameH = batterySize.height.roundToInt()
        } else {
            frameW = batterySize.width.roundToInt()
            frameH = batterySize.height.roundToInt()
        }
        val batteryFramePlaceable =
            batteryFrame.measure(
                constraints =
                    constraints.copy(
                        minWidth = frameW,
                        maxWidth = frameW,
                        minHeight = frameH,
                        maxHeight = frameH,
                    )
            )

        val cap = measurables.fastFirstOrNull { it.layoutId == LayoutId.Cap }
        val capPlaceable = run {
            cap?.let {
                val size = BatteryFrame.capPathSpec.scaledSize(scale)
                val w = size.width.roundToInt()
                val h = size.height.roundToInt()
                it.measure(
                    constraints =
                        constraints.copy(minWidth = w, maxWidth = w, minHeight = h, maxHeight = h)
                )
            }
        }

        val attr = measurables.fastFirstOrNull { it.layoutId is LayoutId.Attribution }
        val attrPlaceable = run {
            attr?.let {
                val ps = (it.layoutId as LayoutId.Attribution).wrapped
                val size = ps.scaledSize(scale)
                val w = size.width.roundToInt()
                val h = size.height.roundToInt()
                it.measure(
                    constraints =
                        constraints.copy(minWidth = w, maxWidth = w, minHeight = h, maxHeight = h)
                )
            }
        }

        var totalWidth: Int = batteryFramePlaceable.width
        if (attrPlaceable != null) {
            totalWidth += (attrPlaceable.width * 0.8).roundToInt()
        } else if (capPlaceable != null) {
            // 1dp of padding * scale for the cap
            totalWidth += capPlaceable.width + scale.roundToInt()
        }
        // End attributions can utilize [BatteryFrame.protectionPathWidth] for padding, so that can
        // be subtracted from the total width.
        totalWidth -= protectionPathScaled

        val totalHeight = batterySize.height.roundToInt()
        val frameY = (totalHeight - batteryFramePlaceable.height) / 2
        return layout(totalWidth, totalHeight) {
            if (layoutDirection == LayoutDirection.Rtl) {
                val (offsetX, placeable) =
                    when {
                        // Attr overlaps the battery frame by 20% of its own width
                        attrPlaceable != null ->
                            (attrPlaceable.width * (1 - attrOverlap)).roundToInt() to attrPlaceable

                        // Cap has exactly 1dp (scaled) of space after it
                        capPlaceable != null ->
                            capPlaceable.width + scale.roundToInt() to capPlaceable

                        else -> 0 to null
                    }

                // Place the battery frame first so the layers are in the right order
                batteryFramePlaceable.place(
                    x = offsetX - protectionPathScaled,
                    y = frameY,
                )

                // Then place the cap or attribution. In RTL, it always is left-aligned
                placeable?.apply {
                    placeCenteredVertically(
                        placeable = this,
                        containerHeight = totalHeight,
                        xOffset = 0,
                    )
                }
            } else {
                batteryFramePlaceable.place(0, frameY)

                val (xOffset, placeable) =
                    when {
                        attrPlaceable != null ->
                            (batteryFramePlaceable.width - (attrOverlap * attrPlaceable.width))
                                .roundToInt() to attrPlaceable
                        capPlaceable != null ->
                            (batteryFramePlaceable.width + scale).roundToInt() to capPlaceable
                        else -> 0 to null
                    }

                placeable?.apply {
                    placeCenteredVertically(
                        placeable = this,
                        containerHeight = totalHeight,
                        xOffset = xOffset - protectionPathScaled,
                    )
                }
            }
        }
    }

    private fun Placeable.PlacementScope.placeCenteredVertically(
        placeable: Placeable,
        containerHeight: Int,
        xOffset: Int,
    ) {
        placeable.place(x = xOffset, y = placeable.centerYOffset(containerHeight))
    }

    private fun Placeable.centerYOffset(outerHeight: Int) =
        ((outerHeight - height) / 2f).roundToInt()

    companion object {
        // Overlap the attribution by 20%
        private const val attrOverlap = 0.2f
    }
}

@Composable
fun CircleBatteryBody(
    attr: BatteryGlyph?,
    iconStyleProvider: () -> Int,
    levelProvider: () -> Int?,
    showLevelProvider: () -> Boolean,
    colorsProvider: () -> BatteryColors,
    modifier: Modifier = Modifier,
    contentDescription: String = "",
    showProtection: Boolean = false,
) {
    val colorError = MaterialTheme.colorScheme.error
    val levelText = remember { BatteryLevelText() }

    Canvas(modifier = modifier, contentDescription = contentDescription) {
        val iconStyle = iconStyleProvider()
        val level = levelProvider()
        val showLevel = showLevelProvider()
        val colors = colorsProvider()

        val levelInside = attr == null && showLevel && level != null && level < 100
        // Reserve space around the ring for the protection path, mirroring BatteryFrame.
        val protectionWidth =
            size.height *
                (BatteryFrame.protectionPathWidth /
                    (BatteryFrame.innerHeight + 2 * BatteryFrame.protectionPathWidth))
        val innerHeight = size.height - 2f * protectionWidth
        // A thinner ring leaves the level more room
        val strokeWidth = innerHeight / if (levelInside) 10f else 6.5f
        val outerRadius = innerHeight / 2f
        val radius = outerRadius - strokeWidth / 2f
        val center = Offset(size.width / 2, size.height / 2)

        if (showProtection && colors.needsProtection()) {
            // Draw the protection path first, then clear everything inside of the ring so only the
            // outer half of the stroke remains visible.
            drawCircle(
                color = colors.attribution,
                radius = outerRadius,
                center = center,
                style = Stroke(width = protectionWidth * 2f),
            )
            drawCircle(
                color = Color.Black,
                radius = outerRadius,
                center = center,
                blendMode = BlendMode.Clear,
            )
        }

        // Draw thin gray ring first
        drawCircle(colors.backgroundOnly, radius, center, style = Stroke(strokeWidth))

        // Draw colored arc representing charge level
        if (level != null && level > 0) {
            drawArc(
                circleFillColor(attr, level, colors, colorError),
                270f,
                3.6f * level,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2),
                style =
                    Stroke(
                        strokeWidth,
                        pathEffect =
                            if (iconStyle == BatteryRepository.ICON_STYLE_CIRCLE_DOTTED) {
                                PathEffect.dashPathEffect(
                                    floatArrayOf(3.dp.toPx(), 2.dp.toPx()),
                                    0f,
                                )
                            } else {
                                null
                            },
                    ),
            )
        }

        if (attr != null) {
            // Draw attribution
            inset(strokeWidth * 2f + protectionWidth) {
                val attrScale = attr.scaleTo(size.width, size.height)
                val pathBounds = attr.path.getBounds()
                withTransform({
                    scale(attrScale, Offset.Zero)
                    translate(
                        (size.width - (pathBounds.width * attrScale)) / 2f,
                        (size.height - (pathBounds.height * attrScale)) / 2f,
                    )
                }) {
                    drawPath(
                        path = attr.path,
                        color = Color.Black,
                        style = Stroke(2f),
                        blendMode = BlendMode.Clear,
                    )
                    drawPath(attr.path, colors.attribution)
                }
            }
        } else if (levelInside && level != null) {
            // Draw charge level
            val inner = (radius - strokeWidth / 2f) * 2f
            levelText.fit(level, inner, inner, maxDiagonal = inner * ROUND_FIT)
            levelText.draw(this, center.x, center.y, colors.attribution)
        }
    }
}

/**
 * Filled circle battery (PA / full-circle style). Charge level is a solid disk that grows from the
 * center, rather than a ring/arc.
 */
@Composable
fun FullCircleBatteryBody(
    attr: BatteryGlyph?,
    levelProvider: () -> Int?,
    showLevelProvider: () -> Boolean,
    colorsProvider: () -> BatteryColors,
    modifier: Modifier = Modifier,
    contentDescription: String = "",
) {
    val colorError = MaterialTheme.colorScheme.error
    val levelText = remember { BatteryLevelText() }

    Canvas(modifier = modifier, contentDescription = contentDescription) {
        val level = levelProvider()
        val showLevel = showLevelProvider()
        val colors = colorsProvider()

        // Same size as the body of the standard battery, which leaves room for its protection path
        val radius =
            size.minDimension / 2f *
                (BatteryFrame.innerHeight /
                    (BatteryFrame.innerHeight + 2 * BatteryFrame.protectionPathWidth))
        val center = Offset(size.width / 2, size.height / 2)
        val fillColor = circleFillColor(attr, level, colors, colorError)
        val drawFrac = if (level != null && level > 0) level / 100f else 0f

        drawCircle(colors.backgroundOnly, radius, center)
        if (drawFrac != 0f) {
            drawCircle(fillColor, radius * drawFrac, center)
        }

        if (attr is BatteryGlyph.Plus) {
            drawCircle(
                BatteryColors.DarkTheme.PowerSave.fill,
                radius,
                center,
                style = Stroke(size.height / 16f),
            )
        }

        if (attr != null) {
            inset(radius * 0.4f) {
                val attrScale = attr.scaleTo(size.width, size.height)
                val pathBounds = attr.path.getBounds()
                withTransform({
                    scale(attrScale, Offset.Zero)
                    translate(
                        (size.width - (pathBounds.width * attrScale)) / 2f,
                        (size.height - (pathBounds.height * attrScale)) / 2f,
                    )
                }) {
                    drawPath(
                        path = attr.path,
                        color = Color.Black,
                        style = Stroke(2f),
                        blendMode = BlendMode.Clear,
                    )
                    drawPath(attr.path, colors.attribution)
                }
            }
        } else if (showLevel && level != null && level < 100) {
            levelText.fit(level, size.width, size.height, maxDiagonal = radius * 2f * ROUND_FIT)
            // The disk grows from behind the level, so each part takes the color that shows on it
            levelText.draw(this, center.x, center.y, fillColor)
            clipPath(
                Path().apply { addOval(ComposeRect(center, radius * drawFrac)) }
            ) {
                levelText.draw(this, center.x, center.y, colors.glyph)
            }
        }
    }
}

private fun circleFillColor(
    attr: BatteryGlyph?,
    level: Int?,
    colors: BatteryColors,
    colorError: Color,
): Color {
    return if (attr is BatteryGlyph.Bolt || attr is BatteryGlyph.Defend) {
        BatteryColors.DarkTheme.Charging.fill
    } else if (attr is BatteryGlyph.Plus) {
        BatteryColors.DarkTheme.PowerSave.fill
    } else if (level != null && level <= 20) {
        colorError
    } else {
        colors.attribution
    }
}

/**
 * Custom ZeroOne status-bar battery styles (6..13):
 * - 6: iOS 17/18 Capsule
 * - 7: HyperOS Pill
 * - 8: One UI 7 Capless Pill
 * - 9: Classic Portrait
 * - 10: 5-Bar Segmented Capsule
 * - 11: Thick 270° Gauge Ring
 * - 12: ZeroOne Prism Gloss Pill
 * - 13: Squircle Liquid Tank
 */
@Composable
fun ZeroOneCustomBatteryBody(
    iconStyle: Int,
    attr: BatteryGlyph?,
    levelProvider: () -> Int?,
    showLevelProvider: () -> Boolean,
    colorsProvider: () -> BatteryColors,
    contentDescription: String = "",
) {
    val colorError = MaterialTheme.colorScheme.error
    val levelText = remember { BatteryLevelText() }
    val layoutId =
        when (iconStyle) {
            BatteryRepository.ICON_STYLE_PORTRAIT ->
                BatteryMeasurePolicy.LayoutId.FrameThemed(
                    // Two digits side by side need a wider body
                    width = if (showLevelProvider()) 10.4f else 8.6f,
                    height = 13f,
                )
            BatteryRepository.ICON_STYLE_RING_GAUGE,
            BatteryRepository.ICON_STYLE_SQUIRCLE ->
                BatteryMeasurePolicy.LayoutId.FrameThemed(width = 13f, height = 13f)
            else ->
                BatteryMeasurePolicy.LayoutId.FrameThemed(width = 24f, height = 12f)
        }

    Canvas(
        modifier = Modifier.layoutId(layoutId),
        contentDescription = contentDescription,
    ) {
        val level = (levelProvider() ?: 0).coerceIn(0, 100)
        val frac = level / 100f
        val showLevel = showLevelProvider()
        val colors = colorsProvider()
        val stateFill =
            when {
                attr is BatteryGlyph.Bolt || attr is BatteryGlyph.Defend -> colors.fill
                attr is BatteryGlyph.Plus -> colors.fill
                level <= 20 -> colorError
                else -> colors.fill
            }
        // Faint under a level: the digits past the fill are drawn in the color of the icon itself
        val trackColor =
            if (showLevel) colors.attribution.copy(alpha = 0.28f) else colors.backgroundOnly

        fun drawAttrCentered(boxLeft: Float, boxTop: Float, boxW: Float, boxH: Float, tint: Color) {
            if (attr == null) return
            val padX = boxW * 0.22f
            val padY = boxH * 0.20f
            val availW = (boxW - padX * 2f).coerceAtLeast(1f)
            val availH = (boxH - padY * 2f).coerceAtLeast(1f)
            val s = attr.scaleTo(availW, availH)
            val b = attr.path.getBounds()
            withTransform({
                translate(
                    left = boxLeft + (boxW - b.width * s) / 2f - b.left * s,
                    top = boxTop + (boxH - b.height * s) / 2f - b.top * s,
                )
                scale(s, Offset.Zero)
            }) {
                drawPath(
                    path = attr.path,
                    color = Color.Black,
                    style = Stroke(1.6f),
                    blendMode = BlendMode.Clear,
                )
                drawPath(attr.path, tint)
            }
        }

        fun drawDualContrastLevel(
            boxLeft: Float,
            boxTop: Float,
            boxW: Float,
            boxH: Float,
            fillClipLeft: Float,
            fillClipTop: Float,
            fillClipRight: Float,
            fillClipBottom: Float,
            maxWidth: Float,
            maxHeight: Float = boxH * LEVEL_HEIGHT,
            condense: Float = 1f,
        ) {
            levelText.fit(level, maxWidth, maxHeight, condense = condense)
            val cx = boxLeft + boxW / 2f
            val cy = boxTop + boxH / 2f
            levelText.draw(this, cx, cy, colors.attribution)
            if (fillClipRight > fillClipLeft && fillClipBottom > fillClipTop) {
                clipRect(fillClipLeft, fillClipTop, fillClipRight, fillClipBottom) {
                    levelText.draw(this, cx, cy, colors.glyph)
                }
            }
        }

        when (iconStyle) {
            BatteryRepository.ICON_STYLE_IOS -> {
                // Sleek iOS 17/18 horizontal capsule + subtle terminal nub
                val stroke = (size.height * 0.085f).coerceAtLeast(1f)
                val capGap = size.width * 0.035f
                val capW = size.width * 0.07f
                val bodyW = size.width - capW - capGap
                val bodyH = size.height
                val cr = bodyH * 0.30f

                // Outer translucent shell + subtle crisp border
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset.Zero,
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(cr, cr),
                )
                drawRoundRect(
                    color = colors.attribution.copy(alpha = 0.42f),
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(bodyW - stroke, bodyH - stroke),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(stroke),
                )
                // Right terminal nub
                val capH = bodyH * 0.36f
                drawRoundRect(
                    color = colors.attribution.copy(alpha = if (level >= 100) 0.92f else 0.48f),
                    topLeft = Offset(bodyW + capGap, (bodyH - capH) / 2f),
                    size = Size(capW, capH),
                    cornerRadius = CornerRadius(capW / 2f, capW / 2f),
                )
                // Inset fill
                val pad = stroke * 1.45f
                val innerW = (bodyW - pad * 2f).coerceAtLeast(0f)
                val innerH = (bodyH - pad * 2f).coerceAtLeast(0f)
                val fillW = innerW * frac
                if (fillW > 0.5f) {
                    clipRect(pad, pad, pad + fillW, pad + innerH) {
                        drawRoundRect(
                            color = stateFill,
                            topLeft = Offset(pad, pad),
                            size = Size(innerW, innerH),
                            cornerRadius = CornerRadius((cr - pad).coerceAtLeast(1f)),
                        )
                    }
                }
                if (showLevel) {
                    drawDualContrastLevel(
                        0f, 0f, bodyW, bodyH,
                        pad, pad, pad + fillW, pad + innerH,
                        maxWidth = bodyW - pad * 3f,
                    )
                } else if (attr != null) {
                    drawAttrCentered(0f, 0f, bodyW, bodyH, colors.attribution)
                }
            }

            BatteryRepository.ICON_STYLE_HYPEROS -> {
                // HyperOS thick full-pill body + crisp border + small rounded cap
                val stroke = (size.height * 0.105f).coerceAtLeast(1.1f)
                val capGap = size.width * 0.03f
                val capW = size.width * 0.065f
                val bodyW = size.width - capW - capGap
                val bodyH = size.height
                val cr = bodyH * 0.44f

                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset.Zero,
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(cr, cr),
                )
                val fillW = bodyW * frac
                if (fillW > 0.5f) {
                    clipRect(0f, 0f, fillW, bodyH) {
                        drawRoundRect(
                            color = stateFill,
                            topLeft = Offset.Zero,
                            size = Size(bodyW, bodyH),
                            cornerRadius = CornerRadius(cr, cr),
                        )
                    }
                }
                drawRoundRect(
                    color = colors.attribution.copy(alpha = 0.72f),
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(bodyW - stroke, bodyH - stroke),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(stroke),
                )
                val capH = bodyH * 0.38f
                drawRoundRect(
                    color = colors.attribution.copy(alpha = 0.72f),
                    topLeft = Offset(bodyW + capGap, (bodyH - capH) / 2f),
                    size = Size(capW, capH),
                    cornerRadius = CornerRadius(capW / 2f, capW / 2f),
                )
                if (showLevel) {
                    drawDualContrastLevel(
                        0f, 0f, bodyW, bodyH,
                        0f, 0f, fillW, bodyH,
                        maxWidth = bodyW - stroke * 4f,
                    )
                } else if (attr != null) {
                    drawAttrCentered(0f, 0f, bodyW, bodyH, colors.attribution)
                }
            }

            BatteryRepository.ICON_STYLE_ONEUI -> {
                // One UI 7 bold capless full-stadium pill
                val bodyW = size.width
                val bodyH = size.height
                val cr = bodyH / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset.Zero,
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(cr, cr),
                )
                val fillW = bodyW * frac
                if (fillW > 0.5f) {
                    clipRect(0f, 0f, fillW, bodyH) {
                        drawRoundRect(
                            color = stateFill,
                            topLeft = Offset.Zero,
                            size = Size(bodyW, bodyH),
                            cornerRadius = CornerRadius(cr, cr),
                        )
                    }
                }
                if (showLevel) {
                    drawDualContrastLevel(
                        0f, 0f, bodyW, bodyH,
                        0f, 0f, fillW, bodyH,
                        maxWidth = bodyW - cr,
                    )
                } else if (attr != null) {
                    drawAttrCentered(0f, 0f, bodyW, bodyH, colors.attribution)
                }
            }

            BatteryRepository.ICON_STYLE_PORTRAIT -> {
                // Classic upright vertical battery with top terminal cap
                val capH = size.height * 0.10f
                val capW = size.width * 0.44f
                val capGap = size.height * 0.03f
                val bodyTop = capH + capGap
                val bodyH = size.height - bodyTop
                val bodyW = size.width
                val cr = bodyW * 0.22f
                val levelInside = attr == null && showLevel && level < 100
                val stroke = (bodyW * if (levelInside) 0.07f else 0.11f).coerceAtLeast(1f)

                // Top cap
                drawRoundRect(
                    color = colors.attribution.copy(alpha = if (level >= 100) 0.95f else 0.55f),
                    topLeft = Offset((bodyW - capW) / 2f, 0f),
                    size = Size(capW, capH),
                    cornerRadius = CornerRadius(capH / 2f, capH / 2f),
                )
                // Body shell
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, bodyTop),
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(cr, cr),
                )
                val fillH = bodyH * frac
                val fillTop = bodyTop + (bodyH - fillH)
                if (fillH > 0.5f) {
                    clipRect(0f, fillTop, bodyW, bodyTop + bodyH) {
                        drawRoundRect(
                            color = stateFill,
                            topLeft = Offset(0f, bodyTop),
                            size = Size(bodyW, bodyH),
                            cornerRadius = CornerRadius(cr, cr),
                        )
                    }
                }
                drawRoundRect(
                    color = colors.attribution.copy(alpha = 0.55f),
                    topLeft = Offset(stroke / 2f, bodyTop + stroke / 2f),
                    size = Size(bodyW - stroke, bodyH - stroke),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(stroke),
                )
                if (attr != null) {
                    drawAttrCentered(0f, bodyTop, bodyW, bodyH, colors.attribution)
                } else if (levelInside) {
                    drawDualContrastLevel(
                        0f, bodyTop, bodyW, bodyH,
                        0f, fillTop, bodyW, bodyTop + bodyH,
                        maxWidth = bodyW - stroke * 3f,
                        condense = 0.88f,
                    )
                }
            }

            BatteryRepository.ICON_STYLE_SEGMENTS -> {
                // 5 crisp vertical segments inside rounded minimalist shell
                val stroke = (size.height * 0.09f).coerceAtLeast(1f)
                val capGap = size.width * 0.03f
                val capW = size.width * 0.065f
                val bodyW = size.width - capW - capGap
                val bodyH = size.height
                val cr = bodyH * 0.26f
                val activeColor = circleFillColor(attr, level, colors, colorError)

                drawRoundRect(
                    color = colors.attribution.copy(alpha = 0.55f),
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(bodyW - stroke, bodyH - stroke),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(stroke),
                )
                val capH = bodyH * 0.36f
                drawRoundRect(
                    color = colors.attribution.copy(alpha = 0.55f),
                    topLeft = Offset(bodyW + capGap, (bodyH - capH) / 2f),
                    size = Size(capW, capH),
                    cornerRadius = CornerRadius(capW / 2f, capW / 2f),
                )
                val padX = stroke * 1.9f
                val padY = stroke * 1.8f
                val segCount = 5
                val segGap = size.width * 0.035f
                val totalSegW = bodyW - padX * 2f - segGap * (segCount - 1)
                val segW = (totalSegW / segCount).coerceAtLeast(1f)
                val segH = (bodyH - padY * 2f).coerceAtLeast(1f)
                val segCr = (segW * 0.38f).coerceAtLeast(0.8f)
                val levelInside = attr == null && showLevel
                // The segments step back behind a level
                val segAlpha = if (levelInside) 0.45f else 1f

                for (i in 0 until segCount) {
                    val segStartPct = i * 20f
                    val segFill = ((level - segStartPct) / 20f).coerceIn(0f, 1f)
                    val sx = padX + i * (segW + segGap)
                    drawRoundRect(
                        color =
                            colors.backgroundOnly.copy(
                                alpha = colors.backgroundOnly.alpha * segAlpha
                            ),
                        topLeft = Offset(sx, padY),
                        size = Size(segW, segH),
                        cornerRadius = CornerRadius(segCr, segCr),
                    )
                    if (segFill > 0.05f) {
                        drawRoundRect(
                            color =
                                activeColor.copy(
                                    alpha = (0.35f + 0.65f * segFill).coerceIn(0f, 1f) * segAlpha
                                ),
                            topLeft = Offset(sx, padY),
                            size = Size(segW, segH),
                            cornerRadius = CornerRadius(segCr, segCr),
                        )
                    }
                }
                if (attr != null) {
                    drawAttrCentered(0f, 0f, bodyW, bodyH, colors.attribution)
                } else if (levelInside) {
                    levelText.fit(level, bodyW - stroke * 4f, bodyH * LEVEL_HEIGHT)
                    levelText.clearRim(this, bodyW / 2f, bodyH / 2f, stroke)
                    levelText.draw(this, bodyW / 2f, bodyH / 2f, colors.attribution)
                }
            }

            BatteryRepository.ICON_STYLE_RING_GAUGE -> {
                // Thick 270-degree open speedometer gauge with rounded stroke caps
                val levelInside = attr == null && showLevel && level < 100
                val stroke = size.height / if (levelInside) 9f else 5.2f
                val radius = size.minDimension / 2f - stroke / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                val arcTopLeft = Offset(center.x - radius, center.y - radius)
                val arcSize = Size(radius * 2f, radius * 2f)
                val activeColor = circleFillColor(attr, level, colors, colorError)

                drawArc(
                    color = colors.backgroundOnly,
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                if (level > 0) {
                    drawArc(
                        color = activeColor,
                        startAngle = 135f,
                        sweepAngle = 270f * frac,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
                if (attr != null) {
                    drawAttrCentered(0f, 0f, size.width, size.height, colors.attribution)
                } else if (levelInside) {
                    val inner = (radius - stroke / 2f) * 2f
                    levelText.fit(level, inner, inner, maxDiagonal = inner * ROUND_FIT)
                    levelText.draw(this, center.x, center.y, colors.attribution)
                }
            }

            BatteryRepository.ICON_STYLE_PRISM -> {
                // ZeroOne Prism capsule: crisp glass outline, glossy vertical-gradient fill, leading highlight
                val stroke = (size.height * 0.085f).coerceAtLeast(1f)
                val capGap = size.width * 0.03f
                val capW = size.width * 0.06f
                val bodyW = size.width - capW - capGap
                val bodyH = size.height
                val cr = bodyH * 0.48f

                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset.Zero,
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(cr, cr),
                )
                val fillW = bodyW * frac
                if (fillW > 0.5f) {
                    clipRect(0f, 0f, fillW, bodyH) {
                        drawRoundRect(
                            brush =
                                Brush.verticalGradient(
                                    listOf(stateFill, stateFill.copy(alpha = 0.78f))
                                ),
                            topLeft = Offset.Zero,
                            size = Size(bodyW, bodyH),
                            cornerRadius = CornerRadius(cr, cr),
                        )
                    }
                }
                drawRoundRect(
                    brush =
                        Brush.verticalGradient(
                            listOf(
                                colors.attribution.copy(alpha = 0.72f),
                                colors.attribution.copy(alpha = 0.22f),
                            )
                        ),
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(bodyW - stroke, bodyH - stroke),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(stroke),
                )
                val capH = bodyH * 0.34f
                drawRoundRect(
                    color = colors.attribution.copy(alpha = 0.65f),
                    topLeft = Offset(bodyW + capGap, (bodyH - capH) / 2f),
                    size = Size(capW, capH),
                    cornerRadius = CornerRadius(capW / 2f, capW / 2f),
                )
                if (showLevel) {
                    drawDualContrastLevel(
                        0f, 0f, bodyW, bodyH,
                        0f, 0f, fillW, bodyH,
                        maxWidth = bodyW - stroke * 4f,
                    )
                } else if (attr != null) {
                    drawAttrCentered(0f, 0f, bodyW, bodyH, colors.attribution)
                }
            }

            BatteryRepository.ICON_STYLE_SQUIRCLE -> {
                // Rounded squircle liquid tank filling bottom-to-top
                val levelInside = attr == null && showLevel && level < 100
                val stroke = (size.height * if (levelInside) 0.07f else 0.10f).coerceAtLeast(1f)
                val cr = size.minDimension * 0.30f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(cr, cr),
                )
                val fillH = size.height * frac
                val fillTop = size.height - fillH
                if (fillH > 0.5f) {
                    clipRect(0f, fillTop, size.width, size.height) {
                        drawRoundRect(
                            color = stateFill,
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = CornerRadius(cr, cr),
                        )
                    }
                }
                drawRoundRect(
                    color = colors.attribution.copy(alpha = 0.60f),
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(stroke),
                )
                if (attr != null) {
                    drawAttrCentered(0f, 0f, size.width, size.height, colors.attribution)
                } else if (levelInside) {
                    drawDualContrastLevel(
                        0f, 0f, size.width, size.height,
                        0f, fillTop, size.width, size.height,
                        maxWidth = size.width - stroke * 3.4f,
                    )
                }
            }
        }
    }
}

/**
 * Draws just the round-rect piece of the battery frame. If [glyphsProvider] is non-empty, then this
 * composable also renders the glyphs centered in the frame.
 *
 * Always shows the fill amount, clipped to the given [levelProvider]
 */
@Composable
fun BatteryBody(
    pathSpec: PathSpec,
    levelProvider: () -> Int?,
    glyphsProvider: () -> List<BatteryGlyph>,
    isFullProvider: () -> Boolean,
    colorsProvider: () -> BatteryColors,
    modifier: Modifier = Modifier,
    contentDescription: String = "",
    showProtection: Boolean = false,
) {
    Canvas(modifier = modifier, contentDescription = contentDescription) {
        val rtl = layoutDirection == LayoutDirection.Rtl

        val level = levelProvider()
        val colors = colorsProvider()
        val glyphs = glyphsProvider()
        val isFull = isFullProvider()
        val frameColor =
            getBatteryFrameColor(isFull = isFull, hasGlyphs = glyphs.isNotEmpty(), colors = colors)

        val totalGlyphWidth =
            if (glyphs.isEmpty()) {
                0f
            } else {
                // Pads in between each glyph, skipping the first
                glyphs.drop(1).fold(glyphs.first().width) { acc: Float, next: BatteryGlyph ->
                    acc + INTER_GLYPH_PADDING_PX + next.width
                }
            }

        val s = pathSpec.scaleTo(size.width, size.height)
        scale(scale = s, pivot = Offset.Zero) {
            if (isFull) {
                // 1. If we need protection, draw that first as a stroke
                if (showProtection && colors.needsProtection()) {
                    drawPath(
                        path = pathSpec.path,
                        color = colors.attribution,
                        style = Stroke(width = BatteryFrame.protectionPathWidth * 2),
                    )
                }
                // 2. Then draw the fill. When full, the frameColor is already the fill color.
                drawPath(pathSpec.path, frameColor)
            } else {
                // 1. If we need the protection path, draw that first as a stroke
                if (showProtection && colors.needsProtection()) {
                    drawPath(
                        path = pathSpec.path,
                        color = colors.attribution,
                        style = Stroke(width = BatteryFrame.protectionPathWidth * 2),
                    )
                    drawPath(pathSpec.path, frameColor, blendMode = BlendMode.Clear)
                }
                // 2. Draw body background
                drawPath(pathSpec.path, frameColor)

                // 3. clip the fill to the level if we have it
                if (level != null && level > 0) {
                    clipRect(
                        left =
                            if (!rtl) {
                                BatteryFrame.protectionPathWidth
                            } else {
                                BatteryFrame.protectionPathWidth + BatteryFrame.innerWidth -
                                    level.scaledLevel()
                            },
                        top = BatteryFrame.protectionPathWidth,
                        right =
                            if (!rtl) {
                                BatteryFrame.protectionPathWidth + level.scaledLevel()
                            } else {
                                BatteryFrame.protectionPathWidth + BatteryFrame.innerWidth
                            },
                        bottom = BatteryFrame.protectionPathWidth + BatteryFrame.innerHeight,
                    ) {
                        // 4. Draw the rounded rect fill fully, it'll be clipped above
                        drawRoundRect(
                            color = colors.fill,
                            topLeft =
                                Offset(
                                    BatteryFrame.protectionPathWidth,
                                    BatteryFrame.protectionPathWidth,
                                ),
                            size =
                                Size(
                                    width = BatteryFrame.innerWidth,
                                    height = BatteryFrame.innerHeight,
                                ),
                            CornerRadius(x = BatteryFrame.cornerRadius),
                        )
                    }
                }
            }

            // Next: draw the glyphs
            var horizontalOffset =
                (BatteryFrame.innerWidth - totalGlyphWidth) / 2f + BatteryFrame.protectionPathWidth
            for (glyph in glyphs) {
                // Move the glyph to the right spot
                val verticalOffset =
                    (BatteryFrame.innerHeight - glyph.height) / 2 + BatteryFrame.protectionPathWidth
                translate(left = horizontalOffset, top = verticalOffset) {
                    glyph.draw(this, colors)
                }
                horizontalOffset += glyph.width + INTER_GLYPH_PADDING_PX
            }
        }
    }
}

@Composable
fun BatteryCap(
    colorsProvider: () -> BatteryColors,
    isFullProvider: () -> Boolean,
    glyphsProvider: () -> List<BatteryGlyph>,
    modifier: Modifier = Modifier,
) {
    val pathSpec = BatteryFrame.capPathSpec
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Canvas(modifier = modifier.scale(scaleX = if (rtl) -1f else 1f, scaleY = 1f)) {
        val colors = colorsProvider()
        val isFull = isFullProvider()
        val hasGlyphs = glyphsProvider().isNotEmpty()
        val color = getBatteryFrameColor(isFull = isFull, hasGlyphs = hasGlyphs, colors = colors)

        val s = pathSpec.scaleTo(size.width, size.height)
        scale(s, pivot = Offset.Zero) { drawPath(pathSpec.path, color = color) }
    }
}

/**
 * Attribution glyph drawn beside the percentage when the battery style is text-only.
 * Hidden from accessibility so it is not announced separately from the percentage.
 */
@Composable
fun TextModeAttributionGlyph(
    attr: BatteryGlyph,
    color: () -> Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.clearAndSetSemantics {}) {
        val s = attr.scaleTo(size.width, size.height)
        scale(s, pivot = Offset.Zero) { drawPath(attr.path, color()) }
    }
}

@Composable
fun BatteryAttribution(
    attr: BatteryGlyph,
    colorsProvider: () -> BatteryColors,
    modifier: Modifier = Modifier,
) {
    val stroke = remember { Stroke(width = 2f) }
    // Do not RTL the attribution, because they are text-like. '?' shouldn't be flipped, for example
    Canvas(modifier = modifier) {
        val s = attr.scaleTo(size.width, size.height)
        val colors = colorsProvider()
        scale(s, pivot = Offset.Zero) {
            drawPath(
                path = attr.path,
                color = Color.Black,
                style = stroke,
                blendMode = BlendMode.Clear,
            )
            drawPath(attr.path, color = colors.attribution)
        }
    }
}

/**
 * Charging, power-save, and critical fills stay visible when a chip asks to match icon tint.
 * Matched by fill color so an accent-tinted frame with a state fill is included.
 */
private fun BatteryColors.hasStateFill(): Boolean =
    fill == BatteryColors.DarkTheme.Charging.fill ||
        fill == BatteryColors.DarkTheme.PowerSave.fill ||
        fill == BatteryColors.DarkTheme.Error.fill

/** Determines the correct color for the battery frame (body and cap) based on its state. */
private fun getBatteryFrameColor(
    isFull: Boolean,
    hasGlyphs: Boolean,
    colors: BatteryColors,
): Color {
    return when {
        isFull -> colors.fill
        hasGlyphs -> colors.backgroundWithGlyph
        else -> colors.backgroundOnly
    }
}

private fun BatteryColors.needsProtection(): Boolean {
    return when (this) {
        // Only the default color doesn't need protection, all other colors need it.
        is BatteryColors.DarkTheme.Default,
        BatteryColors.LightTheme.Default -> false
        else -> true
    }
}
