/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.shade.ui.composable

import android.annotation.SuppressLint
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.approachLayout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.ElementKey
import com.android.compose.animation.scene.LowestZIndexContentPicker
import com.android.compose.gesture.NestedScrollableBound
import com.android.compose.modifiers.surfaceShadow
import com.android.compose.modifiers.thenIf
import com.android.compose.settings.rememberSystemIntSetting
import com.android.mechanics.behavior.VerticalExpandContainerSpec
import com.android.mechanics.behavior.verticalExpandContainerBackground
import com.android.mechanics.compose.modifier.motionDriver
import com.android.mechanics.compose.modifier.rememberMotionDriverState
import com.android.systemui.qs.ui.composable.TileRevealFlag
import com.android.systemui.res.R
import com.android.systemui.scene.ui.composable.ShadeDimens
import com.android.systemui.shade.ui.ShadeColors.shadePanel
import com.android.systemui.shade.ui.ShadeColors.shadePanelScrimBehind
import com.android.systemui.shade.ui.composable.OverlayShade.Colors
import com.android.systemui.shade.ui.composable.OverlayShade.Dimensions
import com.android.systemui.shade.ui.composable.OverlayShade.rememberShadeExpansionMotion
import com.android.systemui.shared.Flags.enableSurfaceShadow
import com.android.systemui.statusbar.SurfaceBlurSettings
import kotlin.math.min

/** Renders a lightweight shade UI container, as an overlay. */
@Composable
fun ContentScope.OverlayShade(
    slidingContentElement: ElementKey,
    panelElement: ElementKey,
    alignmentOnWideScreens: Alignment.Horizontal,
    statusBarHeightPx: Int,
    enableTransparency: Boolean,
    addShadow: Boolean = false,
    onScrimClicked: () -> Unit,
    modifier: Modifier = Modifier,
    panelTopSpacing: Dp = 0.dp,
    panelBackgroundColor: Color? = null,
    /** Behind a panel that has no color of its own; null for the panel color of the theme. */
    fullBleedColor: Color? = null,
    onBackgroundPlaced: (bounds: Rect, topCornerRadius: Float, bottomCornerRadius: Float) -> Unit =
        { _, _, _ ->
        },
    panelOverlay: @Composable BoxScope.() -> Unit = {},
    footerIndicator: (@Composable BoxScope.() -> Unit)? = null,
    header: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val isFullWidth = ShadeDimens.IsFullWidth
    val panelSpec = rememberShadeExpansionMotion(isFullWidth)
    val panelCornerRadiusPx = with(LocalDensity.current) { panelSpec.radius.toPx() }
    val panelAlignment =
        when {
            isFullWidth -> Alignment.TopCenter
            alignmentOnWideScreens == Alignment.End -> Alignment.TopEnd
            else -> Alignment.TopStart
        }

    val isFullBleedPanel = panelBackgroundColor == Color.Transparent
    Box(modifier) {
        OverlayScrim(
            showBackgroundColor = enableTransparency || isFullBleedPanel,
            backgroundColor =
                if (isFullBleedPanel) {
                    fullBleedColor ?: Colors.fullBleedBackdrop(enableTransparency)
                } else {
                    Colors.ScrimBackground
                },
            onClicked = onScrimClicked,
        )

        Box {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .panelContainerPadding(
                            isFullWidth,
                            alignmentOnWideScreens,
                            statusBarHeightPx,
                            panelTopSpacing,
                        ),
                contentAlignment = panelAlignment,
            ) {
                Box(Modifier.element(slidingContentElement)) {
                    Panel(
                        enableTransparency = enableTransparency,
                        panelBackgroundColor = panelBackgroundColor,
                        spec = panelSpec,
                        modifier =
                            Modifier.overscroll(verticalOverscrollEffect)
                                .element(panelElement)
                                .thenIf(addShadow) {
                                    if (enableSurfaceShadow()) {
                                        Modifier.surfaceShadow(
                                            shape = RoundedCornerShape(panelSpec.radius)
                                        )
                                    } else {
                                        Modifier.shadow(
                                            elevation = 6.dp,
                                            shape = RoundedCornerShape(panelSpec.radius),
                                        )
                                    }
                                }
                                .then(
                                    if (TileRevealFlag.isEnabledInDualShade) {
                                        var containerHeight by remember {
                                            mutableFloatStateOf(Float.NaN)
                                        }
                                        Modifier.onSizeChanged {
                                                containerHeight = it.height.toFloat()
                                            }
                                            .motionDriver(
                                                state =
                                                    rememberMotionDriverState(
                                                        input = { containerHeight }
                                                    ),
                                                label = "OverlayShade",
                                            )
                                    } else {
                                        Modifier
                                    }
                                )
                                .width(Dimensions.PanelWidth)
                                // TODO(440566878): Investigate if this can be optimized by replacing
                                // with onLayoutRectChanged.
                                .onPlaced { coordinates ->
                                    val bounds = coordinates.boundsInWindow()
                                    val isTopRounded = panelSpec.isFloating
                                    val bottomCornerRadius: Float =
                                        if (isTopRounded) {
                                            min(panelCornerRadiusPx, bounds.height / 2)
                                        } else {
                                            min(panelCornerRadiusPx, bounds.height)
                                        }
                                    val topCornerRadius =
                                        if (isTopRounded) bottomCornerRadius else 0f
                                    onBackgroundPlaced(bounds, topCornerRadius, bottomCornerRadius)
                                },
                        header = header.takeIf { isFullWidth },
                        overlay = panelOverlay,
                        content = {
                            Box(
                                Modifier
                                    // Prevent this element from resizing during the container reveal
                                    // animation. The parent clips the content, so remeasuring the
                                    // children (especially text) on every frame is unnecessary and
                                    // can cause performance issues (jank).
                                    .approachLayout(
                                        isMeasurementApproachInProgress = {
                                            layoutState.isTransitioning()
                                        }
                                    ) { measurable, constraints ->
                                        if (layoutState.currentTransition == null) {
                                            return@approachLayout measurable.measure(constraints).run {
                                                layout(width, height) { place(0, 0) }
                                            }
                                        }

                                        // Make sure that this layout node has the same size than when
                                        // we are at rest.
                                        val widthAtRest = lookaheadSize.width
                                        val fixedWidthConstraints =
                                            constraints.copy(
                                                minWidth = widthAtRest,
                                                maxWidth = widthAtRest,
                                            )
                                        measurable.measure(fixedWidthConstraints).run {
                                            layout(width, height) { place(IntOffset.Zero) }
                                        }
                                    }
                            ) {
                                DualShadeMotionContent { content() }
                            }
                        },
                    )
                }
            }

            if (!isFullWidth) {
                Box(Modifier.element(OverlayShade.Elements.Header)) { header() }
            }
        }

        if (footerIndicator != null && isFullWidth) {
            Box(
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(top = 6.dp, bottom = 10.dp),
                contentAlignment = Alignment.Center,
                content = footerIndicator,
            )
        }
    }
}

/**
 * Minimalist Material 3 Expressive Dual Shade page indicator capsule (`— •` / `• —`).
 * Displays which Dual Shade panel is active and lets the user tap to switch directly.
 */
@Composable
fun DualShadePageIndicator(
    activePage: Int,
    onTogglePage: () -> Unit,
    glassStyle: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val capsuleShape = RoundedCornerShape(16.dp)
    Row(
        modifier =
            modifier
                .clip(capsuleShape)
                .background(
                    if (glassStyle) Color(0x661C222B)
                    else colors.surfaceContainerLow.copy(alpha = 0.86f)
                )
                .thenIf(glassStyle) {
                    Modifier.border(
                        0.85.dp,
                        Color.White.copy(alpha = 0.24f),
                        capsuleShape,
                    )
                }
                .clickable(onClick = onTogglePage)
                .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val leftActive = activePage == 0
        Box(
            modifier =
                Modifier.width(if (leftActive) 22.dp else 7.dp)
                    .height(7.dp)
                    .clip(CircleShape)
                    .background(
                        if (leftActive) colors.primaryContainer
                        else colors.onSurfaceVariant.copy(alpha = 0.45f)
                    )
        )
        Box(
            modifier =
                Modifier.width(if (!leftActive) 22.dp else 7.dp)
                    .height(7.dp)
                    .clip(CircleShape)
                    .background(
                        if (!leftActive) colors.primaryContainer
                        else colors.onSurfaceVariant.copy(alpha = 0.45f)
                    )
        )
    }
}

@Composable
private fun ContentScope.Panel(
    enableTransparency: Boolean,
    panelBackgroundColor: Color?,
    spec: VerticalExpandContainerSpec,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)?,
    overlay: @Composable BoxScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    val bgColor = panelBackgroundColor ?: Colors.panelBackground(enableTransparency)
    Box(
        modifier =
            modifier
                .disableSwipesWhenScrolling(bounds = NestedScrollableBound.TopOrLeft)
                .thenIf(bgColor != Color.Transparent) {
                    Modifier.verticalExpandContainerBackground(bgColor, spec)
                }
    ) {
        overlay()
        Column {
            header?.invoke()
            content()
        }
    }
}

@Composable
@ReadOnlyComposable
@SuppressLint("ConfigurationScreenWidthHeight")
private fun getHalfScreenWidth() = LocalConfiguration.current.screenWidthDp.dp / 2

@Composable
private fun Modifier.panelContainerPadding(
    isFullWidthPanel: Boolean,
    alignment: Alignment.Horizontal,
    statusBarHeightPx: Int,
    topSpacing: Dp,
): Modifier {
    if (isFullWidthPanel) {
        return this
    }
    // On wide screens, the shade panel width is limited to half the screen width.
    val halfScreenWidth = getHalfScreenWidth()
    val (startPadding, endPadding) =
        when (alignment) {
            Alignment.Start -> Dimensions.PanelPaddingHorizontal to halfScreenWidth
            Alignment.End -> halfScreenWidth to Dimensions.PanelPaddingHorizontal
            else -> Dimensions.PanelPaddingHorizontal to Dimensions.PanelPaddingHorizontal
        }
    val paddings = PaddingValues(start = startPadding, end = endPadding)
    val layoutDirection = LocalLayoutDirection.current
    return windowInsetsPadding(
            WindowInsets.safeDrawing
                .union(WindowInsets(top = statusBarHeightPx))
                .union(
                    WindowInsets(
                        left = paddings.calculateLeftPadding(layoutDirection),
                        right = paddings.calculateRightPadding(layoutDirection),
                    )
                )
        )
        .padding(top = topSpacing)
}

object OverlayShade {
    object Elements {
        val Scrim = ElementKey("OverlayShadeScrim", contentPicker = LowestZIndexContentPicker)
        val NotificationsSlidingContent = ElementKey("NotificationsShadeSlidingContent")
        val QuickSettingsSlidingContent = ElementKey("QuickSettingsShadeSlidingContent")
        val Header = ElementKey("DualShadeHeader")
    }

    object Colors {
        val ScrimBackground: Color
            @Composable
            @ReadOnlyComposable
            get() = Color(shadePanelScrimBehind(LocalContext.current))

        @Composable
        fun fullBleedBackdrop(transparencyEnabled: Boolean): Color {
            LocalConfiguration.current
            val shadeOpacity =
                rememberSystemIntSetting(
                    Settings.System.SHADE_BLUR_OPACITY,
                    SurfaceBlurSettings.DEFAULT_OPACITY,
                )
            return Color(
                shadePanel(
                    context = LocalContext.current,
                    blurSupported = transparencyEnabled,
                    withScrim = true,
                    opacityPct = shadeOpacity,
                )
            )
        }

        @Composable
        fun panelBackground(transparencyEnabled: Boolean): Color {
            LocalConfiguration.current
            val shadeOpacity =
                rememberSystemIntSetting(
                    Settings.System.SHADE_BLUR_OPACITY,
                    SurfaceBlurSettings.DEFAULT_OPACITY,
                )
            return Color(
                shadePanel(
                    context = LocalContext.current,
                    blurSupported = transparencyEnabled,
                    withScrim = false,
                    opacityPct = shadeOpacity,
                )
            )
        }
    }

    object Dimensions {
        val PanelCornerRadius: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(R.dimen.overlay_panel_shape_radius)

        val PanelPaddingHorizontal: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(R.dimen.overlay_panel_margin_horizontal)

        val PanelWidth: Dp
            @Composable @ReadOnlyComposable get() = dimensionResource(R.dimen.overlay_panel_width)
    }

    @Composable
    fun rememberShadeExpansionMotion(isFullWidth: Boolean): VerticalExpandContainerSpec {
        val radius = Dimensions.PanelCornerRadius
        return remember(radius, isFullWidth) {
            VerticalExpandContainerSpec(isFloating = !isFullWidth, radius = radius)
        }
    }
}
