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

package com.android.systemui.statusbar.pipeline.shared.ui.composable

import android.content.Context
import android.graphics.Rect
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.LinearLayout
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.modifiers.padding
import com.android.compose.modifiers.thenIf
import com.android.compose.settings.rememberSystemIntSetting
import com.android.compose.theme.PlatformTheme
import com.android.systemui.Flags
import com.android.systemui.agenticon.shared.StatusBarAgentIcon
import com.android.systemui.agenticon.shared.model.AgentIconLocation
import com.android.systemui.agenticon.ui.composable.AgentIcon
import com.android.systemui.agenticon.ui.viewmodel.AgentIconViewModel
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.ui.AxDynamicBarChipViewModel
import com.android.systemui.axdynamicbar.ui.compose.AxDynamicBarChip
import com.android.systemui.clock.ClockModernization
import com.android.systemui.clock.ui.composable.Clock
import com.android.systemui.clock.ui.viewmodel.ClockViewModel
import com.android.systemui.common.ui.compose.gestures.detectLongPressGesture
import com.android.systemui.common.ui.compose.gestures.detectTapGesturesStrict
import com.android.systemui.common.ui.compose.windowinsets.LocalDisplayCutout
import com.android.systemui.common.ui.compose.windowinsets.rememberDisplayCutout
import com.android.systemui.compose.modifiers.sysUiResTagContainer
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.display.dagger.DisplayAware
import com.android.systemui.display.dagger.PerDisplaySingleton
import com.android.systemui.headline.shared.StatusBarHeadline
import com.android.systemui.headline.ui.composable.Headline
import com.android.systemui.headline.ui.composable.drawWithHeadlineScrim
import com.android.systemui.headline.ui.model.HeadlineFormat
import com.android.systemui.headline.ui.viewmodel.HeadlineViewModel
import com.android.systemui.initOnBackPressedDispatcherOwner
import com.android.systemui.lifecycle.WindowLifecycleState
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.lifecycle.repeatWhenAttached
import com.android.systemui.lifecycle.viewModel
import com.android.systemui.media.controls.ui.controller.MediaHierarchyManager
import com.android.systemui.plugins.DarkIconDispatcher
import com.android.systemui.res.R
import com.android.systemui.scene.ui.view.WindowRootView
import com.android.systemui.shade.TouchLogger
import com.android.systemui.statusbar.chips.ui.compose.OngoingActivityChips
import com.android.systemui.statusbar.core.NewStatusBarIcons
import com.android.systemui.statusbar.core.StatusBarEventForwardingModernization
import com.android.systemui.statusbar.core.StatusBarForDesktop
import com.android.systemui.statusbar.events.domain.interactor.SystemStatusEventAnimationInteractor
import com.android.systemui.statusbar.layout.ui.viewmodel.AppHandlesViewModel
import com.android.systemui.statusbar.layout.ui.viewmodel.StatusBarBoundsViewModel
import com.android.systemui.statusbar.layout.ui.viewmodel.StatusBarContentInsetsViewModel
import com.android.systemui.statusbar.notification.headsup.HeadsUpManager
import com.android.systemui.statusbar.notification.icon.NotificationIconsInCompose
import com.android.systemui.statusbar.notification.icon.ui.compose.NotificationIconContainer
import com.android.systemui.statusbar.notification.icon.ui.viewbinder.ConnectedDisplaysStatusBarNotificationIconViewStore
import com.android.systemui.statusbar.notification.icon.ui.viewbinder.NotificationIconContainerStatusBarViewBinder
import com.android.systemui.statusbar.notification.icon.ui.viewbinder.NotificationIconContainerViewBinder
import com.android.systemui.statusbar.notification.icon.ui.viewmodel.NotificationIconContainerStatusBarViewModel
import com.android.systemui.statusbar.phone.NotificationIconContainer
import com.android.systemui.statusbar.phone.PhoneStatusBarView
import com.android.systemui.statusbar.phone.StatusBarLocation
import com.android.systemui.statusbar.phone.StatusIconContainer
import com.android.systemui.statusbar.phone.domain.interactor.IsAreaDark
import com.android.systemui.statusbar.phone.ui.CombinedNotificationCounter
import com.android.systemui.statusbar.phone.ui.DarkIconManager
import com.android.systemui.statusbar.phone.ui.StatusBarIconController
import com.android.systemui.statusbar.phone.ui.TintedIconManager
import com.android.systemui.statusbar.pipeline.battery.ui.composable.BatteryWithPercent
import com.android.systemui.statusbar.pipeline.battery.ui.viewmodel.BatteryViewModel
import com.android.systemui.statusbar.pipeline.shared.domain.model.ClockPosition
import com.android.systemui.statusbar.pipeline.shared.ui.binder.HomeStatusBarIconBlockListBinder
import com.android.systemui.statusbar.pipeline.shared.ui.binder.HomeStatusBarTouchExclusionRegionBinder
import com.android.systemui.statusbar.pipeline.shared.ui.binder.HomeStatusBarViewBinder
import com.android.systemui.statusbar.pipeline.shared.ui.model.VisibilityModel
import com.android.systemui.statusbar.pipeline.shared.ui.view.SystemStatusIconsLayoutHelper
import com.android.systemui.statusbar.pipeline.shared.ui.viewmodel.HomeStatusBarViewModel
import com.android.systemui.statusbar.pipeline.shared.ui.viewmodel.HomeStatusBarViewModel.HomeStatusBarViewModelFactory
import com.android.systemui.statusbar.pipeline.shared.ui.viewmodel.LargeScreenStatusBarViewModel
import com.android.systemui.statusbar.policy.Clock
import com.android.systemui.statusbar.policy.KeyguardStateController
import com.android.systemui.statusbar.policy.NetworkSpeedController
import com.android.systemui.statusbar.policy.networkspeed.NetworkSpeedStatusBarIcon
import com.android.systemui.statusbar.quickactions.island.shared.DynamicIslandFeatureSettings.observeDynamicIslandVerticalOffset
import com.android.systemui.statusbar.quickactions.island.ui.DynamicIslandSideEdgeHost
import com.android.systemui.statusbar.quickactions.island.ui.compose.CallMinWidth
import com.android.systemui.statusbar.quickactions.island.ui.compose.DynamicIslandCutoutEdge
import com.android.systemui.statusbar.quickactions.island.ui.compose.DynamicIslandEdge
import com.android.systemui.statusbar.quickactions.island.ui.compose.StatusBarDynamicIslandContainer
import com.android.systemui.statusbar.quickactions.island.ui.compose.resolveDynamicIslandCutoutEdge
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupChipId
import com.android.systemui.statusbar.systemstatusicons.SystemStatusIconsInCompose
import com.android.systemui.statusbar.systemstatusicons.domain.interactor.SystemStatusIconBlocklistInteractor
import com.android.systemui.statusbar.systemstatusicons.ui.compose.SystemStatusIcons
import com.android.systemui.statusbar.systemstatusicons.ui.viewmodel.SystemStatusIconsViewModel
import com.android.systemui.statusbar.ui.viewmodel.StatusBarRegionSamplingViewModel
import com.android.systemui.util.boundsOnScreen
import com.android.wm.shell.shared.bubbles.ContextUtils.isRtl
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import org.zeroone.support.speed.SpeedSide

/** Factory to simplify the dependency management for [StatusBarRoot] */
@PerDisplaySingleton
class StatusBarRootFactory
@Inject
constructor(
    private val notificationIconsBinder: NotificationIconContainerStatusBarViewBinder,
    private val notificationIconsViewModel: NotificationIconContainerStatusBarViewModel,
    private val iconViewStoreFactory: ConnectedDisplaysStatusBarNotificationIconViewStore.Factory,
    private val clockViewModelFactory: ClockViewModel.Factory,
    private val darkIconManagerFactory: DarkIconManager.Factory,
    private val tintedIconManagerFactory: TintedIconManager.Factory,
    private val agentIconComposer: AgentIcon,
    private val headlineComposer: Headline,
    private val iconController: StatusBarIconController,
    @DisplayAware private val eventAnimationInteractor: SystemStatusEventAnimationInteractor,
    @DisplayAware private val darkIconDispatcher: DarkIconDispatcher,
    @DisplayAware private val homeStatusBarViewBinder: HomeStatusBarViewBinder,
    @DisplayAware private val homeStatusBarViewModelFactory: HomeStatusBarViewModelFactory,
    private val largeScreenStatusBarViewModelFactory: LargeScreenStatusBarViewModel.Factory,
    @DisplayAware private val agentIconViewModel: AgentIconViewModel,
    @DisplayAware private val headlineViewModelFactory: HeadlineViewModel.Factory,
    private val statusBarRegionSamplingViewModelFactory: StatusBarRegionSamplingViewModel.Factory,
    @DisplayAware private val statusBarContentInsetsViewModel: StatusBarContentInsetsViewModel,
    private val shadeWindowRootView: WindowRootView,
    private val keyguardStateController: KeyguardStateController,
    private val headsUpManager: HeadsUpManager,
    private val mediaHierarchyManager: MediaHierarchyManager,
    private val axDynamicBarChipViewModel: AxDynamicBarChipViewModel,
    private val networkSpeedController: NetworkSpeedController,
) {
    fun create(root: ViewGroup, andThen: (ViewGroup) -> Unit): ComposeView {
        val composeView = ComposeView(root.context)

        var windowInsets by mutableStateOf<WindowInsets?>(null)

        if (StatusBarHeadline.isEnabled || StatusBarAgentIcon.isEnabled) {
            composeView.setOnApplyWindowInsetsListener { _, insets ->
                windowInsets = insets
                if (StatusBarAgentIcon.isEnabled) {
                    statusBarContentInsetsViewModel.onWindowInsetsChanged()
                }
                insets
            }
        }

        composeView.apply {
            setContent {
                PlatformTheme {
                    val content =
                        @Composable {
                            StatusBarRoot(
                                parent = root,
                                shadeWindowRootView = shadeWindowRootView,
                                statusBarViewModelFactory = homeStatusBarViewModelFactory,
                                largeScreenStatusBarViewModelFactory =
                                    largeScreenStatusBarViewModelFactory,
                                statusBarViewBinder = homeStatusBarViewBinder,
                                notificationIconsBinder = notificationIconsBinder,
                                notificationIconsViewModel = notificationIconsViewModel,
                                iconViewStoreFactory = iconViewStoreFactory,
                                clockViewModelFactory = clockViewModelFactory,
                                darkIconManagerFactory = darkIconManagerFactory,
                                tintedIconManagerFactory = tintedIconManagerFactory,
                                agentIconViewModel = agentIconViewModel,
                                agentIconComposer = agentIconComposer,
                                headlineViewModelFactory = headlineViewModelFactory,
                                headlineComposer = headlineComposer,
                                iconController = iconController,
                                darkIconDispatcher = darkIconDispatcher,
                                eventAnimationInteractor = eventAnimationInteractor,
                                statusBarRegionSamplingViewModelFactory =
                                    statusBarRegionSamplingViewModelFactory,
                                keyguardStateController = keyguardStateController,
                                headsUpManager = headsUpManager,
                                mediaHierarchyManager = mediaHierarchyManager,
                                axDynamicBarChipViewModel = axDynamicBarChipViewModel,
                                networkSpeedController = networkSpeedController,
                                onViewCreated = andThen,
                                modifier = Modifier.sysUiResTagContainer(),
                            )
                        }

                    if (StatusBarHeadline.isEnabled || StatusBarAgentIcon.isEnabled) {
                        CompositionLocalProvider(
                            LocalDisplayCutout provides rememberDisplayCutout { windowInsets }
                        ) {
                            content()
                        }
                    } else {
                        content()
                    }
                }
            }
        }

        return composeView
    }
}

/**
 * For now, this class exists only to replace the former CollapsedStatusBarFragment. We simply stand
 * up the PhoneStatusBarView here (allowing the component to be initialized from the [init] block).
 * This is the place, for now, where we can manually set up lingering dependencies that came from
 * the fragment until we can move them to recommended-arch style repos.
 *
 * @param onViewCreated called immediately after the view is inflated, and takes as a parameter the
 *   newly-inflated PhoneStatusBarView. This lambda is useful for tying together old initialization
 *   logic until it can be replaced.
 */
@Composable
fun StatusBarRoot(
    parent: ViewGroup,
    shadeWindowRootView: WindowRootView,
    statusBarViewModelFactory: HomeStatusBarViewModelFactory,
    largeScreenStatusBarViewModelFactory: LargeScreenStatusBarViewModel.Factory,
    statusBarViewBinder: HomeStatusBarViewBinder,
    notificationIconsBinder: NotificationIconContainerStatusBarViewBinder,
    notificationIconsViewModel: NotificationIconContainerStatusBarViewModel,
    iconViewStoreFactory: ConnectedDisplaysStatusBarNotificationIconViewStore.Factory,
    clockViewModelFactory: ClockViewModel.Factory,
    darkIconManagerFactory: DarkIconManager.Factory,
    tintedIconManagerFactory: TintedIconManager.Factory,
    agentIconViewModel: AgentIconViewModel,
    agentIconComposer: AgentIcon,
    headlineViewModelFactory: HeadlineViewModel.Factory,
    headlineComposer: Headline,
    iconController: StatusBarIconController,
    darkIconDispatcher: DarkIconDispatcher,
    eventAnimationInteractor: SystemStatusEventAnimationInteractor,
    statusBarRegionSamplingViewModelFactory: StatusBarRegionSamplingViewModel.Factory,
    keyguardStateController: KeyguardStateController? = null,
    headsUpManager: HeadsUpManager? = null,
    mediaHierarchyManager: MediaHierarchyManager? = null,
    axDynamicBarChipViewModel: AxDynamicBarChipViewModel,
    networkSpeedController: NetworkSpeedController? = null,
    onViewCreated: (ViewGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    val displayId = parent.context.displayId
    val statusBarViewModel =
        rememberViewModel("HomeStatusBar") { statusBarViewModelFactory.create() }
    val largeScreenStatusBarViewModel =
        rememberViewModel("LargeScreenStatusBar") {
            largeScreenStatusBarViewModelFactory.create(displayId)
        }
    val iconViewStore: NotificationIconContainerViewBinder.IconViewStore =
        rememberViewModel("HomeStatusBar.IconViewStore[$displayId]") {
            iconViewStoreFactory.create(displayId)
        }
    val appHandlesViewModel =
        rememberViewModel("AppHandleBounds") {
            statusBarViewModel.appHandlesViewModelFactory.create(displayId)
        }

    // TODO: b/532166531 - Re-enable agent icon UI on all displays, not just default display.
    val shouldShowAgentIconUi =
        StatusBarAgentIcon.isEnabled &&
            statusBarViewModel.isAgentIconSupported &&
            displayId == Display.DEFAULT_DISPLAY
    val headlineViewModel =
        if (StatusBarHeadline.isEnabled) {
            rememberViewModel("HeadlineViewModel") { headlineViewModelFactory.create() }
        } else {
            null
        }
    var touchableExclusionRegionDisposableHandle: DisposableHandle? = null
    var statusBarPositionInRoot by remember { mutableStateOf(Offset.Zero) }

    val touchSlop = LocalViewConfiguration.current.touchSlop

    // Let the DesktopStatusBar compose all the UI if [useDesktopStatusBar] is true.
    if (StatusBarForDesktop.isEnabled && statusBarViewModel.useDesktopStatusBar) {
        DesktopStatusBar(
            viewModel = statusBarViewModel,
            largeScreenViewModel = largeScreenStatusBarViewModel,
            clockViewModelFactory = clockViewModelFactory,
            statusBarIconController = iconController,
            iconManagerFactory = tintedIconManagerFactory,
            iconViewStore = iconViewStore,
            appHandlesViewModel = appHandlesViewModel,
            modifier =
                modifier.forwardVerticalDragAndSwipeToShadeRootView(
                    shadeWindowRootView,
                    touchSlop,
                ) { position, size ->
                    // This call is needed to make sure the shade is preemptively moved to the
                    // display that the user is currently interacting with.
                    statusBarViewModel.onShadeExpansionIntent(position.x, size.width)
                },
        )
        return
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    top = {
                        if (StatusBarHeadline.isEnabled) {
                            statusBarViewModel.contentInsets.top
                        } else {
                            0
                        }
                    }
                )
                .thenIf(StatusBarEventForwardingModernization.isEnabled) {
                    Modifier.forwardVerticalDragAndSwipeToShadeRootView(
                        shadeWindowRootView,
                        touchSlop,
                    ) { position, size ->
                        // This call is needed to make sure the shade is preemptively moved to the
                        // display that the user is currently interacting with.
                        statusBarViewModel.onShadeExpansionIntent(position.x, size.width)
                    }
                }
    ) {
        if (shouldShowAgentIconUi || StatusBarHeadline.isEnabled) {
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            parent.initOnBackPressedDispatcherOwner(lifecycle, force = true)
        }

        AndroidView(
            factory = { context ->
                val inflater = LayoutInflater.from(context)
                val phoneStatusBarView =
                    inflater.inflate(R.layout.status_bar, parent, false) as PhoneStatusBarView

                addStartSideComposable(
                    phoneStatusBarView = phoneStatusBarView,
                    clockViewModelFactory = clockViewModelFactory,
                    statusBarViewModel = statusBarViewModel,
                    iconViewStore = iconViewStore,
                    appHandlesViewModel = appHandlesViewModel,
                    axDynamicBarChipViewModel = axDynamicBarChipViewModel,
                    context = context,
                    notificationIconsViewModel = notificationIconsViewModel,
                    headlineComposer = headlineComposer,
                    headlineViewModel = headlineViewModel,
                    agentIconViewModel = agentIconViewModel,
                    networkSpeedController = networkSpeedController,
                )

                touchableExclusionRegionDisposableHandle =
                    HomeStatusBarTouchExclusionRegionBinder.bind(
                        phoneStatusBarView,
                        appHandlesViewModel,
                    )

                // Make sure the legacy AndroidView primary chip is hidden.
                phoneStatusBarView
                    .requireViewById<View>(R.id.ongoing_activity_chip_primary)
                    .visibility = View.GONE

                // For notifications, first inflate the [NotificationIconContainer]
                val notificationIconArea =
                    phoneStatusBarView.requireViewById<ViewGroup>(R.id.notification_icon_area)
                if (NotificationIconsInCompose.isEnabled) {
                    notificationIconArea.visibility = View.GONE
                } else {
                    inflater.inflate(R.layout.notification_icon_area, notificationIconArea, true)
                    // Then bind it using the icons binder
                    val notificationIconContainer =
                        phoneStatusBarView.requireViewById<NotificationIconContainer>(
                            R.id.notificationIcons
                        )
                    notificationIconsBinder.bindWhileAttached(
                        notificationIconContainer,
                        context.displayId,
                    )

                    // Setup combined notification counter with KeyguardStateController and HeadsUpManager
                    val combinedCounter =
                        notificationIconArea.findViewById<CombinedNotificationCounter>(
                            R.id.combined_notification_counter
                        )
                    if (combinedCounter != null) {
                        combinedCounter.setKeyguardStateController(keyguardStateController)
                        combinedCounter.setHeadsUpManager(headsUpManager)
                        // Register with DarkIconDispatcher for color updates
                        darkIconDispatcher.addDarkReceiver(combinedCounter)
                        // Bind to notification count flow
                        notificationIconsBinder.bindCombinedCounter(combinedCounter, context.displayId)
                    }

                    if (StatusBarHeadline.isEnabled && headlineViewModel != null) {
                        val startSideExceptHeadsUp =
                            phoneStatusBarView.requireViewById<LinearLayout>(
                                R.id.status_bar_start_side_except_heads_up
                            )
                        val notificationIconAreaIndex =
                            startSideExceptHeadsUp.indexOfDirectChild(notificationIconArea)
                        val headlineComposeView =
                            ComposeView(context).apply {
                                layoutParams =
                                    LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.WRAP_CONTENT,
                                        LinearLayout.LayoutParams.MATCH_PARENT,
                                    )
                                setContent {
                                    val isExpanded =
                                        headlineViewModel.format == HeadlineFormat.EXPANDED
                                    SideEffect {
                                        visibility =
                                            if (isExpanded) {
                                                View.VISIBLE
                                            } else {
                                                View.GONE
                                            }
                                    }
                                    // TODO(b/487716357): Fix the icons jumping horizontally when
                                    // opening app
                                    if (isExpanded) {
                                        headlineComposer.ExpandedContent(
                                            headlineViewModel,
                                            modifier = Modifier,
                                        )
                                    }
                                }
                            }
                        startSideExceptHeadsUp.addView(
                            headlineComposeView,
                            notificationIconAreaIndex + 1,
                        )
                    }
                }

                // If the flag is enabled, create and add a compose section to the end
                // of the system_icons container
                if (SystemStatusIconsInCompose.isEnabled) {
                    phoneStatusBarView.requireViewById<View>(R.id.system_icons).visibility =
                        View.GONE
                    addEndSideComposable(
                        phoneStatusBarView,
                        statusBarViewModel,
                        networkSpeedController,
                    )
                } else {
                    val statusIconContainer =
                        phoneStatusBarView.requireViewById<StatusIconContainer>(R.id.statusIcons)
                    val darkIconManager =
                        darkIconManagerFactory.create(
                            statusIconContainer,
                            StatusBarLocation.HOME,
                            darkIconDispatcher,
                        )

                    HomeStatusBarIconBlockListBinder.bind(
                        statusIconContainer,
                        darkIconManager,
                        statusBarViewModel.iconBlockList,
                        iconController,
                    )

                    if (NewStatusBarIcons.isEnabled) {
                        addBatteryComposable(phoneStatusBarView, statusBarViewModel)
                        // Also adjust the paddings :)
                        SystemStatusIconsLayoutHelper.configurePaddingForNewStatusBarIcons(
                            phoneStatusBarView.requireViewById(R.id.statusIcons)
                        )
                    }
                }

                if (ClockModernization.isEnabled) {
                    addCenterAndEndClockComposables(
                        phoneStatusBarView,
                        clockViewModelFactory,
                        statusBarViewModel,
                    )
                }

                bindRegionSamplingViewModel(
                    context.displayId,
                    phoneStatusBarView,
                    statusBarRegionSamplingViewModelFactory,
                )

                // This binder handles everything else
                statusBarViewBinder.bind(
                    context.displayId,
                    phoneStatusBarView,
                    statusBarViewModel,
                    eventAnimationInteractor::animateStatusBarContentForChipEnter,
                    eventAnimationInteractor::animateStatusBarContentForChipExit,
                )
                onViewCreated(phoneStatusBarView)
                phoneStatusBarView
            },
            update = { phoneStatusBarView ->
                phoneStatusBarView.setDynamicIslandBounds(statusBarViewModel.dynamicIslandBounds)
            },
            modifier =
                Modifier.onPlaced { statusBarPositionInRoot = it.positionInRoot() }
                    .thenIf(StatusBarEventForwardingModernization.isEnabled) {
                        Modifier.pointerInput(Unit) {
                            val isClickOnExpandedHeadline: (Offset) -> Boolean = { offset ->
                                val uiBounds = headlineViewModel?.uiBounds ?: ComposeRect.Zero
                                headlineViewModel?.format == HeadlineFormat.EXPANDED &&
                                    !uiBounds.isEmpty &&
                                    ComposeRect(
                                            uiBounds.left - statusBarPositionInRoot.x,
                                            uiBounds.top - statusBarPositionInRoot.y,
                                            uiBounds.right - statusBarPositionInRoot.x,
                                            uiBounds.bottom - statusBarPositionInRoot.y,
                                        )
                                        .contains(offset)
                            }

                            if (Flags.scrollToTopFeature()) {
                                detectTapGesturesStrict(
                                    onTap = { statusBarViewModel.onStatusBarTap(it.x) },
                                    onLongPress = { offset ->
                                        if (!isClickOnExpandedHeadline(offset)) {
                                            statusBarViewModel.onStatusBarLongPressed()
                                        }
                                    },
                                )
                            } else {
                                detectLongPressGesture { offset ->
                                    if (!isClickOnExpandedHeadline(offset)) {
                                        statusBarViewModel.onStatusBarLongPressed()
                                    }
                                }
                            }
                        }
                    }
                    .drawWithHeadlineScrim(headlineViewModel),
            onRelease = { touchableExclusionRegionDisposableHandle?.dispose() },
        )

        // Scene container hides the home status bar on lockscreen/shade. The island is a Compose
        // sibling of PhoneStatusBarView, so it must follow the same allowed state.
        val isHomeStatusBarAllowed by statusBarViewModel.isHomeStatusBarAllowed.collectAsState()
        val showDynamicIsland =
            isHomeStatusBarAllowed && statusBarViewModel.dynamicIslandChips.isNotEmpty()
        val statusBarView = LocalView.current
        var sideEdge by remember { mutableStateOf<DynamicIslandCutoutEdge?>(null) }
        DisposableEffect(statusBarView) {
            fun update() {
                val resolved =
                    resolveDynamicIslandCutoutEdge(statusBarView)?.takeIf {
                        it.edge != DynamicIslandEdge.TOP &&
                            statusBarView.display?.displayId == Display.DEFAULT_DISPLAY
                    }
                if (resolved != sideEdge) sideEdge = resolved
            }
            val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> update() }
            statusBarView.addOnLayoutChangeListener(listener)
            update()
            onDispose { statusBarView.removeOnLayoutChangeListener(listener) }
        }
        val dockToSide = showDynamicIsland && sideEdge != null
        val sideHostContext = LocalContext.current
        val sideEdgeHost =
            remember(sideHostContext) {
                DynamicIslandSideEdgeHost(sideHostContext) {
                    edge,
                    onBoundsChanged,
                    onActiveChanged ->
                    val chips = statusBarViewModel.dynamicIslandChips
                    SideEffect { onActiveChanged(chips.isNotEmpty()) }
                    StatusBarDynamicIslandContainer(
                        chips = chips,
                        onMediaControlPopupVisibilityChanged = { popupShowing ->
                            mediaHierarchyManager?.isMediaControlPopupShowing = popupShowing
                        },
                        islandActions = axDynamicBarChipViewModel.interactor,
                        onIslandBoundsChanged = onBoundsChanged,
                        sideEdge = edge,
                    )
                }
            }
        LaunchedEffect(showDynamicIsland, dockToSide) {
            if (!showDynamicIsland || dockToSide) {
                statusBarViewModel.onIslandBoundsChanged(Rect())
            }
        }
        val sideDensity = LocalDensity.current
        val statusBarHeightPx =
            with(sideDensity) { dimensionResource(R.dimen.status_bar_height).roundToPx() }
        val sideVerticalOffsetPercent by
            remember(sideHostContext) { observeDynamicIslandVerticalOffset(sideHostContext) }
                .collectAsState(initial = 0)
        DisposableEffect(dockToSide, sideEdge, sideVerticalOffsetPercent, statusBarHeightPx) {
            val edge = sideEdge
            if (dockToSide && edge != null) {
                // No separate horizontal offset here. Turn the vertical one with the pill so it
                // still moves the island away from a side camera.
                val yPx = (statusBarHeightPx * sideVerticalOffsetPercent / 100f).roundToInt()
                sideEdgeHost.show(edge, edge.rotateOffset(0, yPx))
            } else {
                sideEdgeHost.hide()
            }
            onDispose { sideEdgeHost.hide() }
        }
        if (showDynamicIsland && !dockToSide) {
            StatusBarDynamicIslandContainer(
                chips = statusBarViewModel.dynamicIslandChips,
                onMediaControlPopupVisibilityChanged = { popupShowing ->
                    mediaHierarchyManager?.isMediaControlPopupShowing = popupShowing
                },
                islandActions = axDynamicBarChipViewModel.interactor,
                onIslandBoundsChanged = statusBarViewModel::onIslandBoundsChanged,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // TODO: b/514310130 - Integrate agenticon as part of a nested STL with headline.
        if (shouldShowAgentIconUi && statusBarViewModel.isAgentIconVisible) {
            AgentIconContent(
                agentIconViewModel = agentIconViewModel,
                statusBarViewModel = statusBarViewModel,
                agentIconComposer = agentIconComposer,
                displayId = displayId,
            )
        }

        if (StatusBarHeadline.isEnabled && headlineViewModel != null) {
            CarouselHeadlineContent(headlineComposer, headlineViewModel)
        }
    }
}

/** Adds the composable chips shown on the start side of the status bar. */
private fun addStartSideComposable(
    phoneStatusBarView: PhoneStatusBarView,
    clockViewModelFactory: ClockViewModel.Factory,
    statusBarViewModel: HomeStatusBarViewModel,
    iconViewStore: NotificationIconContainerViewBinder.IconViewStore?,
    appHandlesViewModel: AppHandlesViewModel,
    axDynamicBarChipViewModel: AxDynamicBarChipViewModel,
    context: Context,
    notificationIconsViewModel: NotificationIconContainerStatusBarViewModel,
    headlineComposer: Headline,
    headlineViewModel: HeadlineViewModel?,
    agentIconViewModel: AgentIconViewModel?,
    networkSpeedController: NetworkSpeedController?,
) {
    val startSideExceptHeadsUp =
        phoneStatusBarView.requireViewById<LinearLayout>(R.id.status_bar_start_side_except_heads_up)
    val startSideContainerView =
        phoneStatusBarView.requireViewById<View>(R.id.status_bar_start_side_container)
    val clockView = phoneStatusBarView.requireViewById<Clock>(R.id.clock)

    val composeView =
        ComposeView(context).apply {
            layoutParams =
                LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                    )
                    .apply {
                        if (ClockModernization.isEnabled) {
                            gravity = android.view.Gravity.CENTER_VERTICAL
                        }
                    }

            setContent {
                val statusBarBoundsViewModel =
                    rememberViewModel("HomeStatusBar.Bounds") {
                        statusBarViewModel.statusBarBoundsViewModelFactory.create(
                            startSideContainerView = startSideContainerView,
                            clockView = clockView,
                        )
                    }

                agentIconViewModel?.let {
                    SetStartSideContainerBounds(
                        agentIconViewModel = it,
                        bounds = statusBarBoundsViewModel.startSideContainerBounds,
                    )
                }

                // The chips get what the network speed leaves of the room beside the clock
                var networkSpeedWidth by remember { mutableIntStateOf(0) }

                val chips =
                    @Composable {
                        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                        val density = context.resources.displayMetrics.density

                        val chipsMaxWidth: Dp =
                            remember(
                                appHandlesViewModel.appHandleBounds,
                                statusBarBoundsViewModel.startSideContainerBounds,
                                statusBarBoundsViewModel.clockBounds,
                                statusBarViewModel.dynamicIslandBounds,
                                networkSpeedWidth,
                                isRtl,
                                density,
                            ) {
                                val besideClock = chipsMaxWidth(
                                    appHandles = appHandlesViewModel.appHandleBounds,
                                    startSideContainerBounds =
                                        statusBarBoundsViewModel.startSideContainerBounds,
                                    clockBounds = statusBarBoundsViewModel.clockBounds,
                                    islandBounds = statusBarViewModel.dynamicIslandBounds,
                                    isRtl = isRtl,
                                    density = density,
                                )
                                (besideClock - (networkSpeedWidth / density).dp).coerceAtLeast(0.dp)
                            }

                        val axEnabled by axDynamicBarChipViewModel.interactor.settings.isEnabled.collectAsState()
                        val barState by axDynamicBarChipViewModel.chipState.collectAsState()
                        if (axEnabled) {
                            // chipsMaxWidth is 0 until the clock and start-side bounds are measured, and
                            // also when that measurement is missed. A max of 0 collapses the chip.
                            // A call pill stays at least CallMinWidth so the tap misses the proximity sensor.
                            val callOnBar =
                                (barState?.notificationAlert ?: barState?.event) is IslandEvent.Call
                            val dynamicBarMaxWidth =
                                if (callOnBar) maxOf(chipsMaxWidth, CallMinWidth)
                                else chipsMaxWidth.coerceAtLeast(25.dp)
                            AxDynamicBarChip(
                                viewModel = axDynamicBarChipViewModel,
                                modifier = Modifier.widthIn(max = dynamicBarMaxWidth),
                            )
                        }

                        val chipsVisibilityModel = statusBarViewModel.ongoingActivityChips
                        val shouldHideLegacyScreenRecordChip =
                            statusBarViewModel.dynamicIslandChips.any {
                                it.chipId == PopupChipId.ScreenRecord
                            }
                        if (
                            chipsVisibilityModel.areChipsAllowed &&
                                !shouldHideLegacyScreenRecordChip
                        ) {
                            AnimatedVisibility(
                                visible = !chipsVisibilityModel.isSuppressed,
                                enter = fadeIn(),
                                exit = fadeOut(),
                            ) {
                                OngoingActivityChips(
                                    chips = chipsVisibilityModel.chips,
                                    iconViewStore = iconViewStore,
                                    onChipBoundsChanged = statusBarViewModel::onChipBoundsChanged,
                                    modifier =
                                        Modifier.sysUiResTagContainer().widthIn(max = chipsMaxWidth),
                                )
                            }
                        }
                    }

                val showClock = ClockModernization.isEnabled
                val showNotificationIcons = NotificationIconsInCompose.isEnabled

                if (!showClock && StatusBarAgentIcon.isEnabled) {
                    with(LocalDensity.current) {
                        clockView.setOverrideStartPaddingPx(
                            statusBarViewModel.clockPaddingStart.toPx().toInt()
                        )
                    }
                }

                if (showClock || showNotificationIcons) {
                    Row(
                        modifier = Modifier.fillMaxHeight(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showClock) {
                            // TODO: b/509988259 - Investigate functional desktop mode test failures
                            // when isClockVisible is a hydrated state instead of a Flow.
                            val isClockVisible by
                                statusBarViewModel.isClockVisible.collectAsStateWithLifecycle(
                                    initialValue = VisibilityModel(View.VISIBLE, false)
                                )
                            val clockPosition by
                                statusBarViewModel.clockPosition.collectAsStateWithLifecycle(
                                    initialValue = ClockPosition.Start
                                )

                            clockView.visibility = View.GONE

                            if (clockPosition == ClockPosition.Start) {
                                ClockVisibility(isClockVisible) {
                                    StatusBarClock(
                                        clockViewModelFactory = clockViewModelFactory,
                                        statusBarViewModel = statusBarViewModel,
                                        traceName = "HomeStatusBar.Clock",
                                        modifier =
                                            Modifier.padding(
                                                    start = statusBarViewModel.clockPaddingStart,
                                                    end = 2.dp,
                                                )
                                                .wrapContentSize()
                                                .onPlaced { coordinates ->
                                                    val boundsInWindow =
                                                        coordinates.boundsInWindow()
                                                    val bounds =
                                                        Rect(
                                                            boundsInWindow.left.toInt(),
                                                            boundsInWindow.top.toInt(),
                                                            boundsInWindow.right.toInt(),
                                                            boundsInWindow.bottom.toInt(),
                                                        )
                                                    statusBarBoundsViewModel
                                                        .updateComposeClockBounds(bounds)
                                                },
                                    )
                                }
                            }

                            if (
                                clockPosition != ClockPosition.Start ||
                                    isClockVisible.visibility != View.VISIBLE
                            ) {
                                CollapseClockBoundsToStartEdge(statusBarBoundsViewModel)
                            }
                        }
                        if (networkSpeedController != null) {
                            StartSideNetworkSpeed(
                                controller = networkSpeedController,
                                statusBarViewModel = statusBarViewModel,
                                modifier = Modifier.onSizeChanged { networkSpeedWidth = it.width },
                            )
                        }
                        chips()

                        if (showNotificationIcons) {
                            WithAdaptiveTint(
                                isDarkProvider = { bounds ->
                                    statusBarViewModel.areaDark.isDarkTheme(bounds)
                                }
                            ) { tint ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    NotificationIconContainer(
                                        viewModel = notificationIconsViewModel,
                                        visibility =
                                            statusBarViewModel.isNotificationIconContainerVisible,
                                        tint = tint,
                                        modifier = Modifier.sysUiResTagContainer(),
                                    )
                                    if (StatusBarHeadline.isEnabled && headlineViewModel != null) {
                                        ExpandedHeadlineContent(headlineComposer, headlineViewModel)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    chips()
                }
            }
        }

    // Add the composable container for ongoingActivityChips before the
    // notification_icon_area to maintain the same ordering for ongoing activity
    // chips in the status bar layout.
    val notificationIconAreaIndex =
        startSideExceptHeadsUp.indexOfDirectChild(
            startSideExceptHeadsUp.requireViewById(R.id.notification_icon_area)
        )
    startSideExceptHeadsUp.addView(composeView, notificationIconAreaIndex)
}

/** The network speed beside the clock, for those who want it there. Takes no room otherwise. */
@Composable
private fun StartSideNetworkSpeed(
    controller: NetworkSpeedController,
    statusBarViewModel: HomeStatusBarViewModel,
    modifier: Modifier = Modifier,
) {
    val systemInfo by statusBarViewModel.systemInfoCombinedVis.collectAsStateWithLifecycle()
    Box(modifier) {
        // It goes and comes with the icons on the other side
        if (systemInfo.baseVisibility.visibility == View.VISIBLE) {
            NetworkSpeedStatusBarIcon(
                controller = controller,
                isDark = statusBarViewModel.areaDark,
                side = SpeedSide.START,
                modifier = Modifier.wholeOrNothing().padding(horizontal = 4.dp),
            )
        }
    }
}

/** Leaves the content out when it does not fit, for example beside a wide island. */
private fun Modifier.wholeOrNothing() = layout { measurable, constraints ->
    val placeable =
        measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    if (placeable.width > constraints.maxWidth) {
        layout(constraints.minWidth, constraints.minHeight) {}
    } else {
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }
}

/** Index of the child of this view that is [descendant] or contains it. */
private fun ViewGroup.indexOfDirectChild(descendant: View): Int {
    var child = descendant
    while (child.parent !== this) {
        child = child.parent as View
    }
    return indexOfChild(child)
}

private fun addCenterAndEndClockComposables(
    phoneStatusBarView: PhoneStatusBarView,
    clockViewModelFactory: ClockViewModel.Factory,
    statusBarViewModel: HomeStatusBarViewModel,
) {
    val centeredArea = phoneStatusBarView.requireViewById<ViewGroup>(R.id.centered_area)
    centeredArea.addView(
        createPositionedClockView(
            phoneStatusBarView.context,
            ClockPosition.Center,
            clockViewModelFactory,
            statusBarViewModel,
        ),
        centeredArea.indexOfChild(centeredArea.requireViewById<View>(R.id.clock_center)),
    )
    phoneStatusBarView
        .requireViewById<ViewGroup>(R.id.status_bar_end_side_content)
        .addView(
            createPositionedClockView(
                phoneStatusBarView.context,
                ClockPosition.End,
                clockViewModelFactory,
                statusBarViewModel,
            )
        )
}

private fun createPositionedClockView(
    context: Context,
    position: ClockPosition,
    clockViewModelFactory: ClockViewModel.Factory,
    statusBarViewModel: HomeStatusBarViewModel,
): ComposeView =
    ComposeView(context).apply {
        layoutParams =
            LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                .apply { gravity = Gravity.CENTER_VERTICAL }

        setContent {
            val clockPosition by
                statusBarViewModel.clockPosition.collectAsStateWithLifecycle(
                    initialValue = ClockPosition.Start
                )
            // The centered island takes the place of a centered clock.
            val isReplacedByIsland =
                position == ClockPosition.Center &&
                    rememberSystemIntSetting(Settings.System.STATUS_BAR_SHOW_DYNAMIC_ISLAND, 0) != 0
            if (clockPosition == position && !isReplacedByIsland) {
                val isClockVisible by
                    statusBarViewModel.isClockVisible.collectAsStateWithLifecycle(
                        initialValue = VisibilityModel(View.GONE, false)
                    )
                val paddingModifier =
                    if (position == ClockPosition.End) {
                        Modifier.padding(
                            start = dimensionResource(R.dimen.status_bar_clock_starting_padding),
                            end = dimensionResource(R.dimen.status_bar_clock_end_padding),
                        )
                    } else {
                        Modifier
                    }
                ClockVisibility(isClockVisible) {
                    StatusBarClock(
                        clockViewModelFactory = clockViewModelFactory,
                        statusBarViewModel = statusBarViewModel,
                        traceName = "HomeStatusBar.Clock.$position",
                        modifier = paddingModifier.wrapContentSize(),
                    )
                }
            }
        }
    }

@Composable
private fun StatusBarClock(
    clockViewModelFactory: ClockViewModel.Factory,
    statusBarViewModel: HomeStatusBarViewModel,
    traceName: String,
    modifier: Modifier = Modifier,
) {
    val amPmStyle = statusBarViewModel.clockAmPmStyle
    val clockViewModel =
        rememberViewModel(traceName, key = amPmStyle) { clockViewModelFactory.create(amPmStyle) }
    WithAdaptiveTint(
        isDarkProvider = { bounds -> statusBarViewModel.areaDark.isDarkTheme(bounds) }
    ) { tint ->
        StatusBarClockChip(modifier) { chipTextColor ->
            Clock(
                clockViewModel = clockViewModel,
                textColor = chipTextColor ?: tint,
                showDate = true,
            )
        }
    }
}

// Unlike ModelDrivenVisibility, a hidden clock must not keep its space in the layout.
@Composable
private fun ClockVisibility(visibilityModel: VisibilityModel, content: @Composable () -> Unit) {
    val shouldAnimate = visibilityModel.shouldAnimateChange
    AnimatedVisibility(
        visible = visibilityModel.visibility == View.VISIBLE,
        enter = if (shouldAnimate) fadeIn() else EnterTransition.None,
        exit = if (shouldAnimate) fadeOut() else ExitTransition.None,
    ) {
        content()
    }
}

@Composable
private fun CollapseClockBoundsToStartEdge(statusBarBoundsViewModel: StatusBarBoundsViewModel) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val containerBounds = statusBarBoundsViewModel.startSideContainerBounds
    // Chips are sized against the clock bounds, so they must not reserve room for a hidden clock.
    LaunchedEffect(containerBounds, isRtl) {
        val startEdge = if (isRtl) containerBounds.right else containerBounds.left
        statusBarBoundsViewModel.updateComposeClockBounds(
            Rect(startEdge, containerBounds.top, startEdge, containerBounds.bottom)
        )
    }
}

@Composable
private fun SetStartSideContainerBounds(agentIconViewModel: AgentIconViewModel, bounds: Rect) {
    SideEffect { agentIconViewModel.startSideContainerBounds = bounds }
}

@Composable
private fun BoxScope.AgentIconContent(
    agentIconViewModel: AgentIconViewModel,
    statusBarViewModel: HomeStatusBarViewModel,
    agentIconComposer: AgentIcon,
    displayId: Int,
) {
    val insetStart =
        with(LocalDensity.current) {
            val insets = statusBarViewModel.contentInsets
            if (LocalContext.current.isRtl) {
                    insets.right
                } else {
                    insets.left
                }
                .toDp()
        }
    WithAdaptiveTint(
        isDarkProvider = { bounds -> statusBarViewModel.areaDark.isDarkTheme(bounds) },
        modifier = Modifier.align(Alignment.CenterStart),
    ) { tint ->
        val maxHeight = dimensionResource(R.dimen.status_bar_height)
        agentIconComposer.Content(
            viewModel = agentIconViewModel,
            location = AgentIconLocation.STATUS_BAR,
            iconColor = tint,
            insetStart = insetStart,
            onAgentIconWidthChangedForStatusBar = statusBarViewModel::onAgentIconWidthChanged,
            onAgentIconBoundsChangedForExternalApp = { bounds ->
                agentIconViewModel.updateAgentStateIconBounds(
                    displayId = displayId,
                    bounds = bounds,
                )
            },
            modifier = Modifier.align(Alignment.TopCenter).heightIn(max = maxHeight),
        )
    }

    // Clear the agent icon sizes when this composable is disposed
    DisposableEffect(agentIconViewModel) {
        onDispose {
            statusBarViewModel.onAgentIconWidthChanged(0.dp)
            agentIconViewModel.updateAgentStateIconBounds(displayId = displayId, bounds = null)
        }
    }
}

@Composable
private fun CarouselHeadlineContent(
    headlineComposer: Headline,
    headlineViewModel: HeadlineViewModel,
) {
    if (headlineViewModel.format == HeadlineFormat.CAROUSEL) {
        headlineComposer.Content(headlineViewModel, modifier = Modifier)
    }
}

@Composable
private fun ExpandedHeadlineContent(
    headlineComposer: Headline,
    headlineViewModel: HeadlineViewModel,
    modifier: Modifier = Modifier,
) {
    if (headlineViewModel.format == HeadlineFormat.EXPANDED) {
        val paddingStart = with(LocalDensity.current) { 8.sp.toDp() }
        headlineComposer.ExpandedContent(
            headlineViewModel,
            modifier = modifier.animateHorizontalPlacement().padding(start = paddingStart),
        )
    }
}

@VisibleForTesting
fun chipsMaxWidth(
    appHandles: List<Rect>,
    startSideContainerBounds: Rect,
    clockBounds: Rect,
    isRtl: Boolean,
    density: Float,
    islandBounds: Rect = Rect(),
): Dp {
    val relevantAppHandles =
        appHandles
            .filterNot { it.isEmpty }
            // Only care about app handles in the same possible region as the chips
            .filter { Rect.intersects(it, startSideContainerBounds) }
    val islandGapPx = (8f * density).toInt()

    val widthInPx =
        if (isRtl) {
                val chipsLeftBasedOnAppHandles =
                    relevantAppHandles.maxOfOrNull { it.right } ?: Int.MIN_VALUE
                val chipsLeftBasedOnContainer = startSideContainerBounds.left
                val chipsLeftBasedOnIsland =
                    if (islandBounds.isEmpty) Int.MIN_VALUE else islandBounds.right + islandGapPx
                val chipsLeft =
                    maxOf(
                        chipsLeftBasedOnAppHandles,
                        chipsLeftBasedOnContainer,
                        chipsLeftBasedOnIsland,
                    )
                /* width= */ clockBounds.left - chipsLeft
            } else { // LTR
                val chipsRightBasedOnAppHandles =
                    relevantAppHandles.minOfOrNull { it.left } ?: Int.MAX_VALUE
                val chipsRightBasedOnContainer = startSideContainerBounds.right
                val chipsRightBasedOnIsland =
                    if (islandBounds.isEmpty) Int.MAX_VALUE else islandBounds.left - islandGapPx
                val chipsRight =
                    minOf(
                        chipsRightBasedOnAppHandles,
                        chipsRightBasedOnContainer,
                        chipsRightBasedOnIsland,
                    )
                /* width= */ chipsRight - clockBounds.right
            }
            .coerceAtLeast(0)

    return (widthInPx / density).dp
}

/** Create a new [BatteryWithPercent] and add it to the end of the system_icons container */
private fun addBatteryComposable(
    phoneStatusBarView: PhoneStatusBarView,
    statusBarViewModel: HomeStatusBarViewModel,
) {
    val batteryComposeView =
        ComposeView(phoneStatusBarView.context).apply {
            setContent {
                val viewModel =
                    rememberViewModel(traceName = "UnifiedBattery") {
                        statusBarViewModel.unifiedBatteryViewModel.create()
                    }
                BatteryWithPercent(
                    modifier = Modifier.sysUiResTagContainer().wrapContentSize(),
                    viewModel = viewModel,
                    isDarkProvider = { statusBarViewModel.areaDark },
                    showPercent = viewModel.isBatteryPercentSettingEnabled,
                )
            }
            setId(R.id.battery_composable_view)
        }
    phoneStatusBarView.findViewById<ViewGroup>(R.id.system_icons).apply {
        addView(batteryComposeView, getChildCount() - 1)
    }
}

/**
 * Create a composable that will replace the status_bar_end_side_content. This is added to the end
 * of the status_bar_end_side_container
 */
private fun addEndSideComposable(
    phoneStatusBarView: PhoneStatusBarView,
    statusBarViewModel: HomeStatusBarViewModel,
    networkSpeedController: NetworkSpeedController?,
) {
    val endSideContainerView =
        phoneStatusBarView.requireViewById<View>(R.id.status_bar_end_side_container)
    val systemStatusIconsComposeView =
        ComposeView(phoneStatusBarView.context).apply {
            setContent {
                val endSideWidth by rememberViewWidthAsState(endSideContainerView)
                val batteryViewModel =
                    rememberViewModel(traceName = "UnifiedBattery") {
                        statusBarViewModel.unifiedBatteryViewModel.create()
                    }
                val isBatteryVisible by
                    statusBarViewModel.isBatteryVisible.collectAsStateWithLifecycle(
                        initialValue = true
                    )

                SystemStatusIconsContainer(
                    viewModelFactory = statusBarViewModel.systemStatusIconsViewModelFactory,
                    isDark = statusBarViewModel.areaDark,
                    systemStatusIconBlockListInteractor =
                        statusBarViewModel.systemStatusIconBlockListInteractor,
                    batteryViewModel = batteryViewModel,
                    isBatteryVisible = isBatteryVisible,
                    networkSpeedController = networkSpeedController,
                    modifier =
                        Modifier.widthIn(max = with(LocalDensity.current) { endSideWidth.toDp() })
                            .sysUiResTagContainer()
                            .sysuiResTag("system_icons"),
                )
            }
        }

    phoneStatusBarView.findViewById<ViewGroup>(R.id.status_bar_end_side_content).apply {
        addView(systemStatusIconsComposeView)
    }
}

// Public for testing
@Composable
fun SystemStatusIconsContainer(
    viewModelFactory: SystemStatusIconsViewModel.Factory,
    isDark: IsAreaDark,
    systemStatusIconBlockListInteractor: SystemStatusIconBlocklistInteractor,
    batteryViewModel: BatteryViewModel,
    modifier: Modifier = Modifier,
    isBatteryVisible: Boolean = true,
    networkSpeedController: NetworkSpeedController? = null,
) {
    var bounds by remember { mutableStateOf(Rect()) }
    val tint = if (isDark.isDarkTheme(bounds)) Color.White else Color.Black

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        if (networkSpeedController != null) {
            NetworkSpeedStatusBarIcon(
                controller = networkSpeedController,
                isDark = isDark,
                side = SpeedSide.END,
            )
        }
        SystemStatusIcons(
            viewModelFactory = viewModelFactory,
            tint = tint,
            modifier =
                Modifier.weight(1f, fill = false).onLayoutRectChanged { relativeLayoutBounds ->
                    bounds =
                        with(relativeLayoutBounds.boundsInScreen) { Rect(left, top, right, bottom) }
                },
            systemStatusIconBlocklistInteractor = systemStatusIconBlockListInteractor,
        )

        if (isBatteryVisible) {
            BatteryWithPercent(
                viewModel = batteryViewModel,
                isDarkProvider = { isDark },
                modifier = Modifier.wrapContentSize(),
                showPercent = batteryViewModel.isBatteryPercentSettingEnabled,
            )
        }
    }
}

private fun bindRegionSamplingViewModel(
    displayId: Int,
    phoneStatusBarView: PhoneStatusBarView,
    statusBarRegionSamplingViewModelFactory: StatusBarRegionSamplingViewModel.Factory,
) {
    phoneStatusBarView.repeatWhenAttached {
        phoneStatusBarView.viewModel(
            traceName = "StatusBarRegionSamplingViewModel",
            minWindowLifecycleState = WindowLifecycleState.ATTACHED,
            factory = {
                statusBarRegionSamplingViewModelFactory.create(
                    displayId = displayId,
                    attachStateView = phoneStatusBarView,
                    startSideContainerView =
                        phoneStatusBarView.requireViewById(R.id.status_bar_start_side_container),
                    startSideIconView = phoneStatusBarView.requireViewById(R.id.clock),
                    endSideContainerView =
                        phoneStatusBarView.requireViewById(R.id.status_bar_end_side_container),
                    endSideIconView = phoneStatusBarView.requireViewById(R.id.system_icons),
                )
            },
        ) {
            awaitCancellation()
        }
    }
}

/**
 * Tracks the width of a given [view] in pixels and returns it as a [MutableIntState]. The state is
 * updated whenever the view's layout changes.
 */
@Composable
private fun rememberViewWidthAsState(view: View): MutableIntState {
    val viewWidth = remember(view) { mutableIntStateOf(view.boundsOnScreen.width()) }

    DisposableEffect(view) {
        val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            viewWidth.intValue = view.boundsOnScreen.width()
        }
        view.addOnLayoutChangeListener(layoutListener)

        onDispose { view.removeOnLayoutChangeListener(layoutListener) }
    }
    return viewWidth
}

/**
 * A pointer input modifier that intercepts events and forwards them to a provided view if there is
 * a vertical drag or swipe.
 *
 * It works by:
 * 1. Observing pointer events in the 'Initial' pass, before they reach child composables.
 * 2. Caching events (ACTION_DOWN, ACTION_MOVE) until the vertical drag distance exceeds the system
 *    touch slop.
 * 3. Once the slop is exceeded, it begins "intercepting". It dispatches the entire cached gesture
 *    (starting from ACTION_DOWN) to the provided [view].
 * 4. For the remainder of the gesture, it continues dispatching events directly to the [view] and
 *    consumes them, preventing any child composables from receiving them.
 */
@VisibleForTesting
fun Modifier.forwardVerticalDragAndSwipeToShadeRootView(
    view: View,
    touchSlop: Float,
    onDragStarted: (downPosition: Offset, size: IntSize) -> Unit,
): Modifier =
    pointerInput(view) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)

            val cachedEvents = mutableListOf<MotionEvent>()
            var isIntercepting = false

            // Always cache the down event.
            currentEvent.motionEvent?.let {
                val copy = MotionEvent.obtain(it)
                cachedEvents.add(copy)
                TouchLogger.logCachedTouch("StatusBarRoot", copy)
            }

            try {
                // Loop to process events for the current gesture.
                do {
                    val pass =
                        if (isIntercepting) PointerEventPass.Initial else PointerEventPass.Final
                    val event = awaitPointerEvent(pass = pass)
                    val mainChange = event.changes.first()

                    if (isIntercepting) {
                        // If we are already intercepting, dispatch and consume.
                        dispatchAndConsume(event, view)
                    } else if (!mainChange.isConsumed) {
                        // If not intercepting and the event was not consumed by a child, check if
                        // we should start.
                        if (mainChange.exceedsTouchSlop(down.position, touchSlop)) {
                            isIntercepting = true

                            // The initial down was consumed, but we are now intercepting a drag.
                            // Re-trigger the down callback to ensure the expansion intent is set.
                            onDragStarted(down.position, size)

                            // Slop exceeded. Dispatch the cached events...
                            cachedEvents.forEach {
                                val result = view.dispatchTouchEvent(it)
                                TouchLogger.logDispatchTouch("StatusBarRoot(cached)", it, result)
                            }
                            // ...and the current event, then consume it.
                            dispatchAndConsume(event, view)
                        } else {
                            // Slop not exceeded, just cache the event.
                            event.motionEvent?.let {
                                val copy = MotionEvent.obtain(it)
                                cachedEvents.add(copy)
                                TouchLogger.logCachedTouch("StatusBarRoot", copy)
                            }
                        }
                    }

                    // Continue tracking until ALL pointers involved in the gesture are lifted.
                    // This ensures downstream nodes receive their terminal events during
                    // multi-touch gestures.
                } while (event.changes.any { it.pressed })
            } finally {
                // Ensure all cached events are recycled at the end of the gesture.
                cachedEvents.forEach { it.recycle() }
            }
        }
    }

/** Helper to dispatch a copy of the MotionEvent and consume all PointerChanges. */
private fun dispatchAndConsume(event: PointerEvent, legacyView: View) {
    event.motionEvent?.let {
        val copy = MotionEvent.obtain(it)
        try {
            val result = legacyView.dispatchTouchEvent(copy)
            TouchLogger.logDispatchTouch("StatusBarRoot", copy, result)
        } finally {
            copy.recycle()
        }
    }
    event.changes.forEach { it.consume() }
}

internal fun PointerInputChange.exceedsTouchSlop(downPosition: Offset, touchSlop: Float): Boolean {
    return (position - downPosition).getDistance() > touchSlop
}

/**
 * Helper modifier to smoothly animate horizontal placement changes using the official Compose
 * layout placement animation pattern completely free of parent measure phase evaluations.
 */
@Composable
private fun Modifier.animateHorizontalPlacement(
    animationSpec: AnimationSpec<Float> = spring()
): Modifier {
    val coroutineScope = rememberCoroutineScope()
    var targetX by remember { mutableFloatStateOf(Float.NaN) }
    var animatable by remember { mutableStateOf<Animatable<Float, AnimationVector1D>?>(null) }
    return this.onPlaced { coordinates ->
            val currentX = coordinates.positionInParent().x
            targetX = currentX
            val anim =
                animatable ?: Animatable(currentX, Float.VectorConverter).also { animatable = it }
            if (anim.targetValue != currentX) {
                coroutineScope.launch { anim.animateTo(currentX, animationSpec) }
            }
        }
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                val offsetX =
                    animatable?.let {
                        if (!targetX.isNaN()) (it.value - targetX).roundToInt() else 0
                    } ?: 0
                placeable.placeRelative(offsetX, 0)
            }
        }
}
