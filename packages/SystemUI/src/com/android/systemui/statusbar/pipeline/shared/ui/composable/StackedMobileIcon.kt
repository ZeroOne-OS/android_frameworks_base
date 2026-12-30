/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.systemui.statusbar.pipeline.shared.ui.composable

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.ui.graphics.painter.rememberDrawablePainter
import com.android.systemui.common.ui.compose.load
import com.android.systemui.res.R
import com.android.systemui.statusbar.connectivity.ThemeIconController
import com.android.systemui.statusbar.pipeline.mobile.ui.compose.TextIcon
import com.android.systemui.statusbar.pipeline.mobile.ui.model.DualSim
import com.android.systemui.statusbar.pipeline.mobile.ui.model.NetworkType
import com.android.systemui.statusbar.pipeline.mobile.ui.viewmodel.StackedMobileIconViewModel
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.BarBaseHeightFiveBarsSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.BarBaseHeightFourBarsSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.BarsLevelIncrementSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.BarsVerticalPaddingSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.ExclamationCutoutRadiusSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.ExclamationDiameterSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.ExclamationHeightSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.ExclamationHorizontalOffset
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.ExclamationVerticalSpacing
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.HorizontalPaddingFiveBarsSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.HorizontalPaddingFourBarsSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.IconHeightSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.IconSpacingSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.IconWidthFiveBarsSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.IconWidthFourBarsSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.RatIndicatorPaddingSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.RoamingIconHeightSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.RoamingIconPaddingTopSp
import com.android.systemui.statusbar.pipeline.shared.ui.composable.StackedMobileIconDimensions.SecondaryBarHeightSp
import kotlin.math.max

/**
 * The dual sim icon that shows both connections stacked vertically with the active connection on
 * top
 */
@Composable
fun StackedMobileIcon(viewModel: StackedMobileIconViewModel, modifier: Modifier = Modifier) {
    val dualSim = viewModel.dualSim ?: return

    val contentColor = LocalContentColor.current
    val horizontalArrangement = with(LocalDensity.current) { spacedBy(IconSpacingSp.toDp()) }

    Row(
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier.clearAndSetSemantics {
                viewModel.contentDescription?.let { contentDescription = it }
            },
    ) {
        if (viewModel.activityContainerVisible) {
            ActivityIndicators(
                isActivityInVisible = viewModel.activityInVisible,
                isActivityOutVisible = viewModel.activityOutVisible,
                color = contentColor,
            )
        }

        val config = LocalConfiguration.current
        viewModel.networkTypeIcon?.let {
            // Provide the RAT context needed for the resource overlays
            val ratContext = viewModel.mobileContext ?: LocalContext.current
            key(ratContext) {
                CompositionLocalProvider(LocalContext provides ratContext) {
                    val height = with(LocalDensity.current) { IconHeightSp.toDp() }
                    val paddingEnd = with(LocalDensity.current) { RatIndicatorPaddingSp.toDp() }
                    when (it) {
                        is NetworkType.Drawable -> {
                            // Not painterResource: icon packs may replace this with any drawable.
                            val ratDrawable =
                                remember(it.wrapped.resId, ratContext, config) {
                                    runCatching {
                                            ContextCompat.getDrawable(ratContext, it.wrapped.resId)
                                        }
                                        .getOrNull()
                                }
                            Image(
                                painter = rememberDrawablePainter(ratDrawable),
                                contentDescription = null, // content description is set above
                                modifier =
                                    Modifier.height(height)
                                        .padding(end = paddingEnd)
                                        .clearAndSetSemantics {},
                                colorFilter = ColorFilter.tint(contentColor, BlendMode.SrcIn),
                                contentScale = ContentScale.FillHeight,
                            )
                        }

                        is NetworkType.Text -> {
                            it.text.load()?.let { text ->
                                TextIcon(text = text, modifier = Modifier.padding(end = paddingEnd))
                            }
                        }
                    }
                }
            }
        }

        StackedMobileIcon(viewModel = dualSim, color = contentColor)

        if (viewModel.roaming) {
            val context = LocalContext.current
            val height = with(LocalDensity.current) { RoamingIconHeightSp.toDp() }
            val paddingTop = with(LocalDensity.current) { RoamingIconPaddingTopSp.toDp() }
            val roamingDrawable =
                remember(config) {
                    runCatching {
                        ContextCompat.getDrawable(context, R.drawable.stat_sys_roaming_updated)
                    }.getOrNull()
                }
            Image(
                painter = rememberDrawablePainter(roamingDrawable),
                contentDescription = null, // set on the top level Row
                modifier = Modifier.height(height).offset(y = paddingTop).clearAndSetSemantics {},
                colorFilter = ColorFilter.tint(contentColor, BlendMode.SrcIn),
                contentScale = ContentScale.FillHeight,
            )
        }
    }
}

@Composable
private fun StackedMobileIcon(viewModel: DualSim, color: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val themeVer = ThemeIconController.themeVersion.collectAsStateWithLifecycle()
    val hasThemedSignal = remember(themeVer.value) {
        ThemeIconController.hasThemedSignalIcons(context)
    }
    if (hasThemedSignal) {
        StackedMobileIconOverlay(viewModel, color, themeVer.value, modifier)
    } else {
        StackedMobileIconCanvas(viewModel, color, modifier)
    }
}

internal fun DrawScope.drawMobileIconBar(
    level: Int,
    bar: Int,
    topLeft: Offset,
    size: Size,
    activeColor: Color,
    inactiveColor: Color = activeColor.copy(alpha = .3f),
    cornerRadius: CornerRadius = CornerRadius(size.width / 2),
) {
    drawRoundRect(
        color = if (level >= bar) activeColor else inactiveColor,
        topLeft = topLeft,
        size = size,
        cornerRadius = cornerRadius,
    )
}

internal fun DrawScope.drawExclamationCutout(color: Color) {
    // Exclamation mark is bottom aligned with the canvas
    val exclamationDiameterPx = ExclamationDiameterSp.toPx()
    val exclamationRadiusPx = ExclamationDiameterSp.toPx() / 2
    val exclamationTotalHeight =
        ExclamationHeightSp.toPx() + ExclamationVerticalSpacing.toPx() + exclamationDiameterPx
    val exclamationDotCenter =
        Offset(size.width - ExclamationHorizontalOffset.toPx(), size.height - exclamationRadiusPx)
    val exclamationMarkTopLeft =
        Offset(exclamationDotCenter.x - exclamationRadiusPx, size.height - exclamationTotalHeight)
    val exclamationCornerRadius = CornerRadius(exclamationRadiusPx)
    val cutoutCenter = Offset(exclamationDotCenter.x, size.height - (exclamationTotalHeight / 2))

    // Transparent cutout
    drawCircle(
        color = Color.Transparent,
        radius = ExclamationCutoutRadiusSp.toPx(),
        center = cutoutCenter,
        blendMode = BlendMode.SrcIn,
    )

    // Top bar for the exclamation mark
    drawRoundRect(
        color = color,
        topLeft = exclamationMarkTopLeft,
        size = Size(exclamationDiameterPx, ExclamationHeightSp.toPx()),
        cornerRadius = exclamationCornerRadius,
    )

    // Bottom circle for the exclamation mark
    drawCircle(color = color, center = exclamationDotCenter, radius = exclamationRadiusPx)
}

internal abstract class BarsDependentDimensions(
    val totalWidth: TextUnit,
    val barsHorizontalPadding: TextUnit,
    val barBaseHeight: TextUnit,
)

internal object FourBarsDimensions :
    BarsDependentDimensions(
        IconWidthFourBarsSp,
        HorizontalPaddingFourBarsSp,
        BarBaseHeightFourBarsSp,
    )

internal object FiveBarsDimensions :
    BarsDependentDimensions(
        IconWidthFiveBarsSp,
        HorizontalPaddingFiveBarsSp,
        BarBaseHeightFiveBarsSp,
    )

internal object StackedMobileIconDimensions {
    // Common dimensions
    val IconHeightSp = 12.sp
    val IconSpacingSp = 2.sp
    val BarsVerticalPaddingSp = 1.5.sp
    val BarsLevelIncrementSp = 1.sp
    val SecondaryBarHeightSp = 3.sp
    val RatIndicatorPaddingSp = 4.sp // 6.sp total between RAT and bars
    val RoamingIconHeightSp = 10.sp
    val RoamingIconPaddingTopSp = 1.sp

    // Exclamation cutout dimensions
    val ExclamationCutoutRadiusSp = 5.sp
    val ExclamationDiameterSp = 1.5.sp
    val ExclamationHeightSp = 4.5.sp
    val ExclamationVerticalSpacing = 1.sp
    val ExclamationHorizontalOffset = 1.sp

    // Dimensions dependent on the number of total bars
    val IconWidthFiveBarsSp = 18.5.sp
    val IconWidthFourBarsSp = 16.sp
    val HorizontalPaddingFiveBarsSp = 1.5.sp
    val HorizontalPaddingFourBarsSp = 2.sp
    val BarBaseHeightFiveBarsSp = 3.5.sp
    val BarBaseHeightFourBarsSp = 4.5.sp
}
