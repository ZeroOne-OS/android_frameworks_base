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

package com.android.systemui.qs.ui.composable

import android.provider.Settings
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.animation.Expandable
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.ElementKey
import com.android.compose.animation.scene.UserAction
import com.android.compose.animation.scene.UserActionResult
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.compose.gesture.gesturesDisabled
import com.android.compose.lifecycle.DisposableEffectWithLifecycle
import com.android.compose.lifecycle.LaunchedEffectWithLifecycle
import com.android.compose.modifiers.thenIf
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.internal.jank.Cuj
import com.android.internal.jank.InteractionJankMonitor
import com.android.systemui.Flags
import com.android.systemui.blur.ui.composable.blur
import com.android.systemui.brightness.ui.compose.BrightnessSliderContainer
import com.android.systemui.brightness.ui.compose.BrightnessSliderDimensions
import com.android.systemui.brightness.ui.compose.ContainerColors
import com.android.systemui.common.ui.compose.Icon as SysUiIcon
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.development.ui.compose.BuildNumber
import com.android.systemui.development.ui.viewmodel.BuildNumberViewModel
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.media.remedia.ui.compose.Media
import com.android.systemui.media.remedia.ui.compose.MediaPresentationStyle
import com.android.systemui.notifications.ui.composable.SnoozableHeadsUpPlaceholder
import com.android.systemui.plugins.qs.TileDetailsViewModel
import com.android.systemui.qs.composefragment.ui.GridAnchor
import com.android.systemui.qs.flags.QsDetailedView
import com.android.systemui.qs.footer.ui.viewmodel.FooterActionsButtonViewModel
import com.android.systemui.qs.footer.ui.viewmodel.FooterActionsDataUsageViewModel
import com.android.systemui.qs.panels.shared.model.QsShadeComponent
import com.android.systemui.qs.panels.ui.compose.EditMode
import com.android.systemui.qs.panels.ui.compose.LocalDeferQsTileContent
import com.android.systemui.qs.panels.ui.compose.QsShadeComponentsColumn
import com.android.systemui.qs.panels.ui.compose.TileDetails
import com.android.systemui.qs.panels.ui.compose.TileGrid
import com.android.systemui.qs.panels.ui.compose.toolbar.Toolbar
import com.android.systemui.qs.panels.ui.compose.zeroone.ZeroOneControlCenterLayout
import com.android.systemui.qs.panels.ui.compose.zeroone.ZeroOneQsPreset
import com.android.systemui.qs.panels.ui.compose.zeroone.ZeroOneStyleTheme
import com.android.systemui.qs.panels.ui.compose.zeroone.rememberZeroOneCcStyleSpec
import com.android.systemui.qs.panels.ui.compose.zeroone.rememberZeroOneQsBackdrop
import com.android.systemui.qs.panels.ui.compose.zeroone.rememberZeroOneQsPreset
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.toolbar.ToolbarViewModel
import com.android.systemui.qs.tiles.dialog.AudioDetailsViewModel
import com.android.systemui.qs.ui.composable.QuickSettingsShade.systemGestureExclusionInShade
import com.android.systemui.qs.ui.compose.rememberQsSystemBoolSetting
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import com.android.systemui.qs.ui.viewmodel.QuickSettingsShadeOverlayActionsViewModel
import com.android.systemui.qs.ui.viewmodel.QuickSettingsShadeOverlayContentViewModel
import com.android.systemui.res.R
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.scene.ui.composable.Overlay
import com.android.systemui.scene.ui.composable.ShadeDimens
import com.android.systemui.shade.ui.composable.ChipHighlightModel
import com.android.systemui.shade.ui.composable.DualShadePageIndicator
import com.android.systemui.shade.ui.composable.OverlayShade
import com.android.systemui.shade.ui.composable.OverlayShadeHeader
import com.android.systemui.shade.ui.composable.QsHeaderImage
import com.android.systemui.shade.ui.composable.QuickSettingsCarrierGroup
import com.android.systemui.shade.ui.composable.QuickSettingsOverlayHeader
import com.android.systemui.shade.ui.composable.QuickSettingsOverlayPrivacyChip
import com.android.systemui.shade.ui.composable.dualShadeControlGesture
import com.android.systemui.shade.ui.composable.dualShadePart
import com.android.systemui.shade.ui.composable.rememberDualShadeScrollState
import com.android.systemui.shade.ui.composable.shadePanelSwipe
import com.android.systemui.shade.ui.viewmodel.ShadeHeaderViewModel
import com.android.systemui.statusbar.notification.stack.shared.model.ShadeScrimBounds
import com.android.systemui.statusbar.notification.stack.shared.model.ShadeScrimShape
import com.android.systemui.statusbar.notification.stack.ui.view.NotificationScrollView
import com.android.systemui.statusbar.notification.stack.ui.viewmodel.NotificationsPlaceholderViewModel
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel
import com.android.systemui.volume.panel.component.volume.ui.composable.VolumeSliderDimensions
import dagger.Lazy
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow

@SysUISingleton
class QuickSettingsShadeOverlay
@Inject
constructor(
    private val actionsViewModelFactory: QuickSettingsShadeOverlayActionsViewModel.Factory,
    private val contentViewModelFactory: QuickSettingsShadeOverlayContentViewModel.Factory,
    private val quickSettingsContainerViewModelFactory: QuickSettingsContainerViewModel.Factory,
    private val notificationStackScrollView: Lazy<NotificationScrollView>,
    private val notificationsPlaceholderViewModelFactory: NotificationsPlaceholderViewModel.Factory,
) : Overlay {

    override val key = Overlays.QuickSettingsShade

    private val actionsViewModel: QuickSettingsShadeOverlayActionsViewModel by lazy {
        actionsViewModelFactory.create()
    }

    override val userActions: Flow<Map<UserAction, UserActionResult>> = actionsViewModel.actions

    override val alwaysCompose: Boolean = true

    override suspend fun activate(): Nothing {
        actionsViewModel.activate()
    }

    @Composable
    override fun ContentScope.Content(modifier: Modifier) {
        val coroutineScope = rememberCoroutineScope()
        val contentViewModel =
            rememberViewModel("QuickSettingsShadeOverlayContent", key = coroutineScope) {
                contentViewModelFactory.create(coroutineScope)
            }
        val useBrightnessMirrorInOverlay =
            useBrightnessMirrorInOverlay() && !contentViewModel.shadeModeInteractor.isDualShade
        val scrollState =
            rememberDualShadeScrollState(
                key = com.android.systemui.Prefs.Key.DUAL_SHADE_QUICK_SETTINGS_SCROLL
            )
        val quickSettingsContainerViewModel =
            rememberViewModel("QuickSettingsShadeOverlayContainer") {
                quickSettingsContainerViewModelFactory.create(
                    supportsBrightnessMirroring = useBrightnessMirrorInOverlay
                )
            }
        val hunPlaceholderViewModel =
            rememberViewModel("QuickSettingsShadeOverlayPlaceholder") {
                notificationsPlaceholderViewModelFactory.create(Overlays.QuickSettingsShade)
            }

        val isOverlayVisible = isAlwaysComposedContentVisible()
        val showBrightnessMirror =
            isOverlayVisible && quickSettingsContainerViewModel.brightnessSliderViewModel.showMirror
        val contentAlphaFromBrightnessMirror by
            animateFloatAsState(if (showBrightnessMirror) 0f else 1f)

        // Ensure transient drag/edit states never survive across overlay dismissal and freeze QS.
        LaunchedEffectWithLifecycle(isOverlayVisible) {
            if (!isOverlayVisible) {
                quickSettingsContainerViewModel.brightnessSliderViewModel.setIsDragging(false)
                if (quickSettingsContainerViewModel.editModeViewModel.isEditing) {
                    quickSettingsContainerViewModel.editModeViewModel.stopEditing()
                }
            }
        }

        val targetBlurRadiusPx: Float by
            remember(layoutState) {
                derivedStateOf {
                    contentViewModel.calculateTargetBlurRadius(layoutState.transitionState)
                }
            }
        val animatedBlurRadiusPx: Float by
            animateFloatAsState(targetValue = targetBlurRadiusPx, label = "NSOverlay-blurRadius")

        // Set the bounds to null when the QuickSettings overlay disappears.
        DisposableEffectWithLifecycle(Unit) {
            onDispose {
                contentViewModel.onPanelShapeInWindowChanged(null)
                contentViewModel.onShadeOverlayBoundsChanged(null)
            }
        }

        DisposableEffectWithLifecycle(contentViewModel.isDualShade) {
            // If Dual Shade got disabled while this overlay was shown, the overlay should be
            // replaced. This can happen when the device is folded.
            contentViewModel.replaceOverlayIfStale()

            onDispose {}
        }

        val zeroOnePreset = rememberZeroOneQsPreset()
        val zeroOneBackdrop = rememberZeroOneQsBackdrop(contentViewModel.isTransparencyEnabled)
        val tileDetailsOverlay =
            activeTileDetailsWhileVisible(quickSettingsContainerViewModel.detailsViewModel)
        val isEditingOverlay = quickSettingsContainerViewModel.editModeViewModel.isEditing
        val isDualShadeMode = contentViewModel.shadeModeInteractor.isDualShade
        val isFullWidthShade = ShadeDimens.IsFullWidth
        val useFullBleedBackdrop =
            tileDetailsOverlay == null &&
                (zeroOnePreset != ZeroOneQsPreset.DEFAULT ||
                    (isDualShadeMode && isFullWidthShade))

        Box(
            modifier =
                modifier
                    .graphicsLayer { alpha = contentAlphaFromBrightnessMirror }
                    .blur("QS-Overlay") { animatedBlurRadiusPx }
                    .thenIf(showBrightnessMirror) { Modifier.gesturesDisabled() }
        ) {
            OverlayShade(
                slidingContentElement = OverlayShade.Elements.QuickSettingsSlidingContent,
                panelElement = QuickSettingsShade.Elements.Panel,
                alignmentOnWideScreens = Alignment.End,
                statusBarHeightPx = contentViewModel.statusBarHeightPx,
                enableTransparency = contentViewModel.isTransparencyEnabled,
                addShadow = contentViewModel.addShadow && !useFullBleedBackdrop,
                onScrimClicked = contentViewModel::onScrimClicked,
                panelTopSpacing = 8.dp,
                // The details of a tile come with a panel, dark for a style with a dark backdrop
                panelBackgroundColor =
                    if (useFullBleedBackdrop) Color.Transparent else zeroOneBackdrop,
                fullBleedColor = zeroOneBackdrop,
                onBackgroundPlaced = { bounds, topCornerRadius, bottomCornerRadius ->
                    contentViewModel.onShadeOverlayBoundsChanged(bounds)
                    contentViewModel.onPanelShapeInWindowChanged(
                        ShadeScrimShape(
                            bounds = ShadeScrimBounds(bounds),
                            topRadius = topCornerRadius.roundToInt(),
                            bottomRadius = bottomCornerRadius.roundToInt(),
                        )
                    )
                },
                panelOverlay = {
                    QsHeaderImage(
                        viewModel = contentViewModel.qsHeaderImageViewModel,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                },
                footerIndicator =
                    if (isDualShadeMode && !isEditingOverlay && tileDetailsOverlay == null) {
                        {
                            DualShadePageIndicator(
                                activePage = 1,
                                onTogglePage =
                                    quickSettingsContainerViewModel
                                        .shadeHeaderViewModel::onNotificationsChipClicked,
                                glassStyle = zeroOnePreset == ZeroOneQsPreset.ZEROONE_GLASS,
                                modifier = Modifier.shadePanelSwipe(enabled = true),
                            )
                        }
                    } else {
                        null
                    },
                header = {
                    if (contentViewModel.showHeader) {
                        val headerViewModel = quickSettingsContainerViewModel.shadeHeaderViewModel
                        ZeroOneStyleTheme(zeroOnePreset) {
                            OverlayShadeHeader(
                                viewModel = headerViewModel,
                                notificationsHighlight = headerViewModel.inactiveChipHighlight,
                                quickSettingsHighlight = ChipHighlightModel.Strong,
                                showClock = true,
                                modifier =
                                    Modifier.element(QuickSettingsShade.Elements.StatusBar)
                                        .shadePanelSwipe(
                                            enabled = isDualShadeMode && !isEditingOverlay,
                                        ),
                            )
                        }
                    }
                },
            ) {
                ZeroOneStyleTheme(zeroOnePreset) {
                    QuickSettingsContainer(
                        contentViewModel = contentViewModel,
                        containerViewModel = quickSettingsContainerViewModel,
                        scrollState = scrollState,
                    )
                }
            }
            SnoozableHeadsUpPlaceholder(
                tag = "QSShadeOverlay",
                stackScrollView = notificationStackScrollView.get(),
                viewModel = hunPlaceholderViewModel,
            )
        }
    }
}

@Composable
internal fun ContentScope.activeTileDetailsWhileVisible(
    detailsViewModel: DetailsViewModel,
): TileDetailsViewModel? {
    if (!QsDetailedView.isEnabled || !isAlwaysComposedContentVisible()) {
        return null
    }
    if (
        contentKey != Overlays.QuickSettingsShade &&
            (layoutState.isInCurrentOverlays(Overlays.QuickSettingsShade) ||
                layoutState.isTransitioningFromOrTo(Overlays.QuickSettingsShade))
    ) {
        return null
    }
    return detailsViewModel.activeTileDetails
}

/** The possible states of the `ShadeBody`. */
private sealed interface ShadeBodyState {
    data object Editing : ShadeBodyState

    data object TileDetails : ShadeBodyState

    data object Default : ShadeBodyState
}

@Composable
@ReadOnlyComposable
private fun useBrightnessMirrorInOverlay(): Boolean {
    // The `config_useBrightnessMirrorInOverlay` config is true by default. If false, the Quick
    // Settings shade overlay will remain visible during brightness adjustments.
    return LocalResources.current.getBoolean(R.bool.config_useBrightnessMirrorInOverlay)
}

@Composable
private fun ContentScope.QuickSettingsContainer(
    contentViewModel: QuickSettingsShadeOverlayContentViewModel,
    containerViewModel: QuickSettingsContainerViewModel,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    val isEditing = containerViewModel.editModeViewModel.isEditing
    val tileDetails = activeTileDetailsWhileVisible(containerViewModel.detailsViewModel)

    val accessibilityTitle =
        when {
            isEditing -> stringResource(R.string.accessibility_desc_quick_settings_edit)
            (QsDetailedView.isEnabled && tileDetails != null) -> tileDetails.title
            else -> stringResource(R.string.accessibility_desc_quick_settings)
        }

    val focusRequester = remember { FocusRequester() }

    var currentHeight by remember { mutableStateOf(0) }

    LaunchedEffectWithLifecycle(focusRequester) {
        // Request focus on the `QuickSettingsContainer` without user interaction so that the user
        // can press the tab key once to enter the Quick Settings area. Without this line, the user
        // has to tab through unrelated views of the higher view hierarchy level.
        focusRequester.requestFocus()
    }

    LaunchedEffectWithLifecycle(Unit) { contentViewModel.detectIsShadeTouchable() }

    val fadeInDelay =
        LocalResources.current.getInteger(
            R.integer.quick_settings_shade_overlay_content_transition_fade_in_delay
        )
    val fadeInDuration =
        LocalResources.current.getInteger(
            R.integer.quick_settings_shade_overlay_content_transition_fade_in_duration
        )
    val fadeOutDuration =
        LocalResources.current.getInteger(
            R.integer.quick_settings_shade_overlay_content_transition_fade_out_duration
        )

    AnimatedContent(
        modifier =
            Modifier.focusRequester(focusRequester)
                .focusable()
                .onLayoutRectChanged { currentHeight = it.height }
                .semantics { paneTitle = accessibilityTitle }
                .sysuiResTag("quick_settings_container"),
        targetState =
            when {
                isEditing -> ShadeBodyState.Editing
                tileDetails != null -> ShadeBodyState.TileDetails
                else -> ShadeBodyState.Default
            },
        transitionSpec = {
            fadeIn(tween(fadeInDuration, delayMillis = fadeInDelay)) togetherWith
                fadeOut(tween(fadeOutDuration))
        },
    ) { state ->
        when (state) {
            ShadeBodyState.Editing -> {
                val activePreset = rememberZeroOneQsPreset()
                EditMode(
                    viewModel = containerViewModel.editModeViewModel,
                    modifier =
                        modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = QuickSettingsShade.Dimensions.HorizontalPadding,
                                vertical =
                                    if (activePreset == ZeroOneQsPreset.DEFAULT)
                                        QuickSettingsShade.Dimensions.VerticalPadding
                                    else 8.dp,
                            ),
                )
            }

            ShadeBodyState.TileDetails -> {
                TileDetails(
                    modifier = modifier,
                    containerViewModel.detailsViewModel,
                    initialHeight = { currentHeight },
                    clearPanelBottomCorner = true,
                )
            }

            ShadeBodyState.Default -> {
                QuickSettingsLayout(
                    qsContainerViewModel = containerViewModel,
                    contentViewModel = contentViewModel,
                    toolbarViewModelFactory = contentViewModel.toolbarViewModelFactory,
                    buildNumberViewModelFactory = contentViewModel.buildNumberViewModelFactory,
                    dataUsageViewModel = contentViewModel.dataUsageViewModel,
                    isTransparencyEnabled = contentViewModel.isTransparencyEnabled,
                    volumeSliderViewModel = contentViewModel.volumeSliderViewModel,
                    audioDetailsViewModelFactory = contentViewModel.audioDetailsViewModelFactory,
                    isDualShade = contentViewModel.shadeModeInteractor.isDualShade && !isEditing,
                    scrollState = scrollState,
                    modifier = modifier.sysuiResTag("quick_settings_panel"),
                )
            }
        }
    }
}

/** Column containing brightness, volume, tiles, and media in the edit-mode order. */
@Composable
private fun ContentScope.QuickSettingsLayout(
    qsContainerViewModel: QuickSettingsContainerViewModel,
    contentViewModel: QuickSettingsShadeOverlayContentViewModel,
    toolbarViewModelFactory: ToolbarViewModel.Factory,
    buildNumberViewModelFactory: BuildNumberViewModel.Factory,
    dataUsageViewModel: FooterActionsDataUsageViewModel,
    isTransparencyEnabled: Boolean,
    volumeSliderViewModel: AudioStreamSliderViewModel?,
    audioDetailsViewModelFactory: AudioDetailsViewModel.Factory,
    isDualShade: Boolean,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.padding(horizontal = QuickSettingsShade.Dimensions.HorizontalPadding),
    ) {
        if (ShadeDimens.IsFullWidth) {
            QuickSettingsOverlayPrivacyChip(
                qsContainerViewModel.shadeHeaderViewModel,
                modifier = Modifier.dualShadePart(rank = 0f, key = "privacy"),
            )
            VerticalSeparator(QuickSettingsShade.Dimensions.ShortPadding)
        } else {
            VerticalSeparator(QuickSettingsShade.Dimensions.VerticalPadding)
            QuickSettingsOverlayPrivacyChip(
                qsContainerViewModel.shadeHeaderViewModel,
                modifier =
                    Modifier.padding(bottom = QuickSettingsShade.Dimensions.ShortPadding)
                        .dualShadePart(rank = 0f, key = "privacy"),
            )
        }

        val toolbarViewModel =
            rememberViewModel("QuickSettingsLayout") { toolbarViewModelFactory.create() }
        val zeroOnePreset = rememberZeroOneQsPreset()

        if (zeroOnePreset != ZeroOneQsPreset.DEFAULT) {
            ZeroOneOemShadeHeader(
                preset = zeroOnePreset,
                headerViewModel = qsContainerViewModel.shadeHeaderViewModel,
                toolbarViewModel = toolbarViewModel,
                onEditClick = { qsContainerViewModel.editModeViewModel.startEditing() },
                modifier =
                    Modifier.fillMaxWidth()
                        .dualShadePart(rank = 0.2f, key = "zo_oem_header")
                        .shadePanelSwipe(enabled = isDualShade),
            )
            VerticalSeparator(10.dp)
        } else if (
            isDualShade &&
                ShadeDimens.IsFullWidth &&
                toolbarViewModel.securityInfoShowCollapsed
        ) {
            ZeroOneM3DualShadeUtilityHeader(
                headerViewModel = qsContainerViewModel.shadeHeaderViewModel,
                toolbarViewModel = toolbarViewModel,
                onEditClick = { qsContainerViewModel.editModeViewModel.startEditing() },
                modifier =
                    Modifier.fillMaxWidth()
                        .element(QuickSettingsShade.Elements.Header)
                        .dualShadePart(rank = 0.2f, key = "zo_m3_utility_header")
                        .sysuiResTag("quick_settings_toolbar")
                        .shadePanelSwipe(enabled = isDualShade),
            )
            VerticalSeparator(12.dp)
        } else {
            Toolbar(
                modifier =
                    Modifier.element(QuickSettingsShade.Elements.Toolbar)
                        .fillMaxWidth()
                        .requiredHeight(QuickSettingsShade.Dimensions.ToolbarHeight)
                        .sysuiResTag("quick_settings_toolbar")
                        .shadePanelSwipe(enabled = isDualShade),
                viewModel = toolbarViewModel,
                isFullyVisible = { layoutState.isIdle(contentKey) },
            )

            VerticalSeparator(QuickSettingsShade.Dimensions.ToolbarBottomPadding)

            if (ShadeDimens.IsFullWidth) {
                QuickSettingsOverlayHeader(
                    viewModel = qsContainerViewModel.shadeHeaderViewModel,
                    modifier =
                        Modifier.element(QuickSettingsShade.Elements.Header)
                            .dualShadePart(rank = 0f, key = "header")
                            .shadePanelSwipe(enabled = isDualShade),
                )
                VerticalSeparator(QuickSettingsShade.Dimensions.ShortPadding)
            }
        }

        Column(modifier = Modifier.fillMaxWidth().verticalScroll(scrollState)) {
            if (zeroOnePreset != ZeroOneQsPreset.DEFAULT) {
                ZeroOneControlCenterLayout(
                    preset = zeroOnePreset,
                    containerViewModel = qsContainerViewModel,
                    volumeSliderViewModel = volumeSliderViewModel,
                    mediaViewModelFactory = qsContainerViewModel.mediaViewModelFactory,
                    mediaUiBehavior = QuickSettingsContainerViewModel.mediaUiBehavior,
                    onVolumeSettingsClicked = {
                        qsContainerViewModel.detailsViewModel.onVolumeSettingsButtonClicked(
                            audioDetailsViewModelFactory.create()
                        )
                    },
                    isEditButtonAllowed = zeroOnePreset == ZeroOneQsPreset.HYPER_OS,
                    listening = { isAlwaysComposedContentVisible() },
                    useSharedElements = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
            val shadeComponentsViewModel =
                rememberViewModel("QuickSettingsLayout") {
                    qsContainerViewModel.shadeComponentsViewModelFactory.create(isDualShade = true)
                }
            val shadeComponents =
                shadeComponentsViewModel.qsShadeComponents.elements.filter { component ->
                    when (component) {
                        QsShadeComponent.BRIGHTNESS ->
                            qsContainerViewModel.isBrightnessSliderVisible
                        QsShadeComponent.VOLUME -> qsContainerViewModel.isVolumeSliderVisible
                        QsShadeComponent.MEDIA -> qsContainerViewModel.showMedia
                        QsShadeComponent.TILES_GRID -> true
                    }
                }
            QsShadeComponentsColumn(
                components = shadeComponents,
                brightness = {
                    if (qsContainerViewModel.isBrightnessSliderVisible) {
                        Box(
                            Modifier.dualShadePart(rank = 1f, key = "brightness")
                                .dualShadeControlGesture()
                                .systemGestureExclusionInShade(
                                    enabled = { layoutState.transitionState is TransitionState.Idle }
                                )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                BrightnessSliderContainer(
                                    viewModel = qsContainerViewModel.brightnessSliderViewModel,
                                    containerColors =
                                        ContainerColors(
                                            idleColor = Color.Transparent,
                                            mirrorColor =
                                                OverlayShade.Colors.panelBackground(
                                                    isTransparencyEnabled
                                                ),
                                        ),
                                    modifier = Modifier.weight(1f),
                                    dimensions =
                                        QuickSettingsShade.Dimensions.brightnessSliderDimensions,
                                )
                                if (contentViewModel.isNightLightButtonVisible) {
                                    Spacer(Modifier.width(8.dp))
                                    NightLightButton(viewModel = contentViewModel)
                                }
                            }
                        }
                    }
                },
                volume = {
                    if (
                        qsContainerViewModel.isVolumeSliderVisible && volumeSliderViewModel != null
                    ) {
                        Box(
                            Modifier.dualShadePart(rank = 1.12f, key = "volume")
                                .dualShadeControlGesture()
                                .systemGestureExclusionInShade(
                                    enabled = { layoutState.transitionState is TransitionState.Idle }
                                )
                        ) {
                            QsVolumeSliderRow(
                                viewModel = volumeSliderViewModel,
                                onSettingsClicked = {
                                    qsContainerViewModel.detailsViewModel
                                        .onVolumeSettingsButtonClicked(
                                            audioDetailsViewModelFactory.create()
                                        )
                                },
                                dimensions = QuickSettingsShade.Dimensions.VolumeSliderDimensions,
                            )
                        }
                    }
                },
                tiles = {
                    GridAnchor()
                    CompositionLocalProvider(LocalDeferQsTileContent provides true) {
                        TileGrid(
                            viewModel = qsContainerViewModel.tileGridViewModel,
                            modifier = Modifier.fillMaxWidth(),
                            enableRevealEffect = TileRevealFlag.isEnabledInDualShade,
                        )
                    }
                },
                media = {
                    if (qsContainerViewModel.showMedia) {
                        Media(
                            viewModelFactory = qsContainerViewModel.mediaViewModelFactory,
                            presentationStyle = MediaPresentationStyle.Compact,
                            behavior = QuickSettingsContainerViewModel.mediaUiBehavior,
                            onDismissed = qsContainerViewModel::onMediaSwipeToDismiss,
                            modifier =
                                Modifier.dualShadePart(rank = 1f, key = "media")
                                    .dualShadeControlGesture(),
                            location = Media.Location.QS,
                            headerGestureModifier = { Modifier.dualShadeControlGesture() },
                        )
                    }
                },
                mediaInRow = false,
                verticalArrangement = spacedBy(QuickSettingsShade.Dimensions.VerticalPadding),
                horizontalArrangement = spacedBy(QuickSettingsShade.Dimensions.HorizontalPadding),
                modifier = Modifier.fillMaxWidth(),
            )
            }

            val buildNumberViewModel =
                rememberViewModel("QuickSettingsShadeOverlay.BuildNumber") {
                    buildNumberViewModelFactory.create()
                }
            val dataUsageText by dataUsageViewModel.dataUsageText.collectAsStateWithLifecycle()
            val isDataUsageVisible by dataUsageViewModel.isVisible.collectAsStateWithLifecycle()

            if (
                buildNumberViewModel.buildNumber != null ||
                    (isDataUsageVisible && dataUsageText != null)
            ) {
                VerticalSeparator(QuickSettingsShade.Dimensions.ShortPadding)
                if (zeroOnePreset == ZeroOneQsPreset.DEFAULT && isDualShade) {
                    val m3Colors = MaterialTheme.colorScheme
                    Box(
                        modifier =
                            Modifier.align(Alignment.Start)
                                .dualShadePart(rank = 8f, key = "buildNumber")
                                .clip(RoundedCornerShape(20.dp))
                                .background(m3Colors.surfaceContainerHigh.copy(alpha = 0.88f))
                                .padding(start = 6.dp, end = 14.dp)
                    ) {
                        BuildNumber(
                            viewModel = buildNumberViewModel,
                            modifier = Modifier,
                            textColor = m3Colors.onSurfaceVariant,
                            dataUsageViewModel = dataUsageViewModel,
                        )
                    }
                } else if (
                    zeroOnePreset == ZeroOneQsPreset.ZEROONE_GLASS ||
                        zeroOnePreset == ZeroOneQsPreset.LIQUID_ACRYLIC
                ) {
                    val glassSpec = rememberZeroOneCcStyleSpec(zeroOnePreset)
                    val pillShape = RoundedCornerShape(20.dp)
                    Box(
                        modifier =
                            Modifier.align(Alignment.Start)
                                .dualShadePart(rank = 8f, key = "buildNumber")
                                .clip(pillShape)
                                .background(glassSpec.footerPillBg, pillShape)
                                .let { b ->
                                    glassSpec.footerPillBorder?.let { r ->
                                        b.border(r.width, r.brush, pillShape)
                                    } ?: b
                                }
                                .padding(start = 6.dp, end = 14.dp)
                    ) {
                        BuildNumber(
                            viewModel = buildNumberViewModel,
                            modifier = Modifier,
                            textColor = glassSpec.footerIconTint.copy(alpha = 0.88f),
                            dataUsageViewModel = dataUsageViewModel,
                        )
                    }
                } else {
                    BuildNumber(
                        viewModel = buildNumberViewModel,
                        modifier =
                            Modifier.align(Alignment.Start)
                                .dualShadePart(rank = 8f, key = "buildNumber")
                                .padding(start = QuickSettingsShade.Dimensions.HorizontalPadding),
                        dataUsageViewModel = dataUsageViewModel,
                    )
                }
            }

            VerticalSeparator(
                if (isDualShade) 52.dp else QuickSettingsShade.Dimensions.VerticalPadding
            )
        }
    }
}

/**
 * Compact Material 3 Expressive utility header for Dual Shade (Default preset only).
 * Integrates the carrier group on the left with 3 tonal circular action buttons on the right
 * so the brightness slider and tile grid sit cleanly without wasted vertical dead space.
 */
@Composable
private fun ZeroOneM3DualShadeUtilityHeader(
    headerViewModel: ShadeHeaderViewModel,
    toolbarViewModel: ToolbarViewModel,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val buttonBg = colors.surfaceContainerHighest.copy(alpha = 0.90f)
    val buttonFg = colors.onSurface
    val editDesc = stringResource(R.string.qs_edit_edit_tab)
    val showSettingsIcon =
        rememberQsSystemBoolSetting(Settings.System.QS_SHOW_SETTINGS_ICON, true)
    val showPowerMenuIcon =
        rememberQsSystemBoolSetting(Settings.System.QS_SHOW_POWER_MENU_ICON, true)

    Row(
        modifier = modifier.padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            QuickSettingsCarrierGroup(viewModel = headerViewModel)
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier.size(40.dp)
                        .clip(CircleShape)
                        .background(buttonBg)
                        .clickable(onClick = onEditClick)
                        .semantics {
                            contentDescription = editDesc
                            role = Role.Button
                        },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = null,
                    tint = buttonFg,
                    modifier = Modifier.size(19.dp),
                )
            }

            if (showSettingsIcon) {
                ZeroOneM3UtilityActionButton(
                    model = toolbarViewModel.settingsButtonViewModel,
                    containerColor = buttonBg,
                    iconTint = buttonFg,
                )
            }

            if (showPowerMenuIcon) {
                ZeroOneM3UtilityActionButton(
                    model = toolbarViewModel.powerButtonViewModel,
                    containerColor = buttonBg,
                    iconTint = buttonFg,
                )
            }
        }
    }
}

@Composable
private fun ZeroOneM3UtilityActionButton(
    model: FooterActionsButtonViewModel?,
    containerColor: Color,
    iconTint: Color,
) {
    if (model == null) return
    Expandable(
        color = containerColor,
        shape = CircleShape,
        onClick = model.onClick,
        modifier = Modifier.size(40.dp).semantics { role = Role.Button },
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SysUiIcon(
                icon = model.icon,
                tint = iconTint,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun ZeroOneOemShadeHeader(
    preset: ZeroOneQsPreset,
    headerViewModel: ShadeHeaderViewModel,
    toolbarViewModel: ToolbarViewModel,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spec = rememberZeroOneCcStyleSpec(preset)
    val dateText = headerViewModel.clockViewModel.dateTexts.shorterDateText.ifBlank { headerViewModel.clockViewModel.dateTexts.longerDateText }
    val showEditInHeader = preset != ZeroOneQsPreset.HYPER_OS
    val editAtStart = preset == ZeroOneQsPreset.NOTHING_STACK
    val chipBg = spec.footerPillBg
    val chipFg = spec.footerIconTint
    val chipBorder = spec.footerPillBorder
    val editDesc = stringResource(R.string.qs_edit_edit_tab)

    Row(
        modifier = modifier.padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (
            preset == ZeroOneQsPreset.ZEROONE_GLASS ||
                preset == ZeroOneQsPreset.LIQUID_ACRYLIC
        ) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                QuickSettingsCarrierGroup(viewModel = headerViewModel)
            }
        } else if (editAtStart) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                Box(
                    modifier =
                        Modifier.size(width = 60.dp, height = 36.dp)
                            .clip(CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.36f), CircleShape)
                            .clickable(onClick = onEditClick)
                            .semantics {
                                contentDescription = editDesc
                                role = Role.Button
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else if (preset == ZeroOneQsPreset.HYPER_STACK) {
            BasicText(
                text = stringResource(R.string.zeroone_qs_control_centre),
                style =
                    TextStyle(
                        color = Color.White.copy(alpha = 0.95f),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
        } else {
            BasicText(
                text = dateText,
                style =
                    TextStyle(
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.1.sp,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showEditInHeader && !editAtStart) {
                Box(
                    modifier =
                        Modifier.size(38.dp)
                            .clip(CircleShape)
                            .background(chipBg)
                            .let { b ->
                                chipBorder?.let { r -> b.border(r.width, r.brush, CircleShape) }
                                    ?: b
                            }
                            .clickable(onClick = onEditClick)
                            .semantics {
                                contentDescription = editDesc
                                role = Role.Button
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        tint = chipFg,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            ZeroOneOemHeaderActionButton(
                model = toolbarViewModel.settingsButtonViewModel,
                containerColor = chipBg,
                iconTint = chipFg,
                border = chipBorder,
            )

            if (showEditInHeader) {
                ZeroOneOemHeaderActionButton(
                    model = toolbarViewModel.powerButtonViewModel,
                    containerColor = chipBg,
                    iconTint = chipFg,
                    border = chipBorder,
                )
            }
        }
    }
}

@Composable
private fun ZeroOneOemHeaderActionButton(
    model: FooterActionsButtonViewModel?,
    containerColor: Color,
    iconTint: Color,
    border: com.android.systemui.qs.panels.ui.compose.zeroone.ZeroOneBorderSpec? = null,
) {
    if (model == null) return
    Expandable(
        color = containerColor,
        shape = CircleShape,
        onClick = model.onClick,
        modifier =
            Modifier.size(38.dp)
                .let { b ->
                    border?.let { r -> b.border(r.width, r.brush, CircleShape) } ?: b
                }
                .semantics { role = Role.Button },
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SysUiIcon(
                icon = model.icon,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun NightLightButton(
    viewModel: QuickSettingsShadeOverlayContentViewModel,
    modifier: Modifier = Modifier,
) {
    val isNightLightActivated = viewModel.isNightLightActivated
    IconToggleButton(
        checked = isNightLightActivated,
        onCheckedChange = { viewModel.toggleNightLight() },
        modifier =
            modifier.size(QuickSettingsShade.Dimensions.brightnessSliderDimensions.trackHeight),
        colors =
            IconButtonDefaults.iconToggleButtonColors(
                containerColor = LocalAndroidColorScheme.current.surfaceEffect1,
                contentColor = MaterialTheme.colorScheme.onSurface,
                checkedContainerColor = MaterialTheme.colorScheme.primary,
                checkedContentColor = MaterialTheme.colorScheme.onPrimary,
            ),
    ) {
        Icon(
            painter = painterResource(id = R.drawable.vd_night_light),
            contentDescription = stringResource(id = R.string.quick_settings_night_display_label),
            modifier =
                Modifier.size(QuickSettingsShade.Dimensions.brightnessSliderDimensions.iconSize),
        )
    }
}

object QuickSettingsShade {
    object Elements {
        val StatusBar = ElementKey("QuickSettingsShadeOverlayStatusBar")
        val Panel = ElementKey("QuickSettingsShadeOverlayPanel")
        val Header = ElementKey("QuickSettingsShadeOverlayHeader")
        val Toolbar = ElementKey("QuickSettingsShadeOverlayToolbar")
    }

    object Dimensions {
        val brightnessSliderDimensions: BrightnessSliderDimensions
            @Composable
            @ReadOnlyComposable
            get() =
                BrightnessSliderDimensions(
                    DpSize(sliderIconSize, sliderIconSize),
                    brightnessThumbHeight,
                    brightnessThumbWidth,
                    brightnessTrackHeight,
                    brightnessVerticalPadding,
                    brightnessRoundedCorner,
                    brightnessFrameWidth,
                    brightnessFrameHeight,
                )

        val HorizontalPadding: Dp
            @Composable
            @ReadOnlyComposable
            get() =
                if (Flags.unifiedShadeDimensions()) {
                    ShadeDimens.QuickSettings.contentPaddingHorizontal
                } else {
                    dimensionResource(id = R.dimen.overlay_qs_layout_horizontal_padding)
                }

        val VerticalPadding: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_vertical_padding)

        val VolumeSliderDimensions: VolumeSliderDimensions
            @Composable
            @ReadOnlyComposable
            get() =
                VolumeSliderDimensions(
                    sliderIconSize,
                    volumeThumbHeight,
                    volumeThumbWidth,
                    volumeTrackHeight,
                    volumeVerticalPadding,
                )

        val ToolbarBottomPadding: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.toolbar_bottom_padding)

        val VolumeSliderExtraPadding: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_volume_extra_padding)

        val ToolbarHeight: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_toolbar_height)

        // This is used around the header and toolbar
        val ShortPadding = 8.dp

        private val brightnessThumbHeight: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_brightness_thumb_height)

        private val brightnessThumbWidth: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_brightness_thumb_width)

        private val brightnessTrackHeight: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_brightness_track_height)

        private val brightnessVerticalPadding: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_brightness_vertical_padding)

        private val brightnessRoundedCorner: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_brightness_rounded_corner)

        private val brightnessFrameWidth: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_brightness_frame_width)

        private val brightnessFrameHeight: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_brightness_frame_height)

        private val sliderIconSize: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_brightness_icon_size)

        private val volumeVerticalPadding: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_volume_vertical_padding)

        private val volumeThumbHeight: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_volume_thumb_height)

        private val volumeThumbWidth: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_volume_thumb_width)

        private val volumeTrackHeight: Dp
            @Composable
            @ReadOnlyComposable
            get() = dimensionResource(id = R.dimen.overlay_qs_layout_volume_track_height)
    }

    /**
     * Applies system gesture exclusion to a component adding [Dimensions.Padding] to left and
     * right.
     */
    @Composable
    @ReadOnlyComposable
    fun Modifier.systemGestureExclusionInShade(enabled: () -> Boolean): Modifier {
        val density = LocalDensity.current
        val padding = Dimensions.HorizontalPadding
        return thenIf(enabled()) {
            Modifier.systemGestureExclusion { layoutCoordinates ->
                val sidePadding = with(density) { padding.toPx() }
                Rect(
                    offset = Offset(x = -sidePadding, y = 0f),
                    size =
                        Size(
                            width = layoutCoordinates.size.width.toFloat() + 2 * sidePadding,
                            height = layoutCoordinates.size.height.toFloat(),
                        ),
                )
            }
        }
    }
}

/** Monitors the transition animation for jank using [InteractionJankMonitor]. */
private class TransitionJankMonitor : RememberObserver {
    private val jankMonitor = InteractionJankMonitor.getInstance()

    /** The CUJ type of the currently running transition being tracked, or null if none. */
    @Cuj.CujType private var activeCuj: Int? = null

    override fun onRemembered() {}

    override fun onAbandoned() {
        maybeCancelCurrentMonitor()
    }

    override fun onForgotten() {
        maybeCancelCurrentMonitor()
    }

    /**
     * Tracks the transition animation states to manage the lifecycle of the jank monitor.
     *
     * It dynamically starts, ends, or cancels jank monitoring based on the animation's running
     * status and changes in target state (which may map to different CUJs).
     *
     * @param view The Android [View] required to initialize the jank monitor.
     * @param currentState The starting state of the current animation step.
     * @param targetState The target state of the animation transition.
     * @param isRunning True if the transition is currently animating.
     */
    fun track(
        view: View,
        currentState: ShadeBodyState,
        targetState: ShadeBodyState,
        isRunning: Boolean,
    ) {
        val cuj = calculateCujIfAny(currentState, targetState)

        if (isRunning) {
            // If the target state changes with a running transition, cancel the active jank
            // monitor session to start tracking the new target state transition instead.
            if (cuj != activeCuj) {
                maybeCancelCurrentMonitor()
            }

            if (cuj != null && activeCuj == null) {
                activeCuj = cuj
                jankMonitor.begin(view, cuj)
            }
        } else if (activeCuj != null) {
            jankMonitor.end(activeCuj!!)
            activeCuj = null
        }
    }

    /**
     * Cancels the active jank monitor session if one is currently being observed, and resets the
     * tracked active CUJ state.
     */
    private fun maybeCancelCurrentMonitor() {
        activeCuj?.let { cuj ->
            jankMonitor.cancel(cuj)
            activeCuj = null
        }
    }

    @Cuj.CujType
    private fun calculateCujIfAny(from: ShadeBodyState, to: ShadeBodyState): Int? {
        return when {
            from == ShadeBodyState.Default && to == ShadeBodyState.Editing -> {
                Cuj.CUJ_QS_SHADE_OVERLAY_FROM_DEFAULT_TO_EDIT
            }
            from == ShadeBodyState.Editing && to == ShadeBodyState.Default -> {
                Cuj.CUJ_QS_SHADE_OVERLAY_FROM_EDIT_TO_DEFAULT
            }
            from == ShadeBodyState.Default && to == ShadeBodyState.TileDetails -> {
                Cuj.CUJ_QS_SHADE_OVERLAY_FROM_DEFAULT_TO_TILE_DETAILS
            }
            from == ShadeBodyState.TileDetails && to == ShadeBodyState.Default -> {
                Cuj.CUJ_QS_SHADE_OVERLAY_FROM_TILE_DETAILS_TO_DEFAULT
            }
            else -> null
        }
    }
}
