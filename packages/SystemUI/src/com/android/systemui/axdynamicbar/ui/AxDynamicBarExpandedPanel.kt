package com.android.systemui.axdynamicbar.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.android.compose.theme.PlatformTheme
import com.android.systemui.shared.recents.utilities.Utilities
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.shared.DynamicIslandTheme
import com.android.systemui.axdynamicbar.shared.ExpandedMaxWidth
import com.android.systemui.axdynamicbar.shared.FadeBlurWithVisibility
import com.android.systemui.axdynamicbar.shared.IslandNotifStyle
import com.android.systemui.axdynamicbar.shared.IslandOpenAnimStyle
import com.android.systemui.axdynamicbar.shared.IslandPanelHorizontalPadding
import com.android.systemui.axdynamicbar.shared.LocalExpressiveMedia
import com.android.systemui.axdynamicbar.shared.LocalIslandTheme
import com.android.systemui.axdynamicbar.ui.compose.ExpandedIslandContent
import com.android.systemui.axdynamicbar.ui.compose.NotificationAlertCard
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import android.os.Handler
import android.os.Looper
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import android.view.WindowInsets
import androidx.compose.ui.input.pointer.PointerEvent

private const val EXIT_ANIM_DURATION = 300L

// The blur's own fade, see FadeBlurWithVisibility: the exits below take 150 ms or more
private const val BLUR_ENTER_MS = 100
private const val BLUR_EXIT_MS = 100

@SysUISingleton
class AxDynamicBarExpandedPanel
@Inject
constructor(
    @Application private val context: Context,
    private val windowManager: WindowManager,
    @Application private val applicationScope: CoroutineScope,
    @Main private val mainHandler: Handler,
    private val viewModel: AxDynamicBarChipViewModel,
) {
    private var overlayView: ComposeView? = null
    private var panelLifecycleOwner: PanelLifecycleOwner? = null
    private var hideOverlayJob: Job? = null

    private var replyCaptureActive = false
    private var imeVisible = false
    private var imeHeight = 0

    private val touchableInsetsListener =
        ViewTreeObserver.OnComputeInternalInsetsListener { info ->
            if (!replyCaptureActive) return@OnComputeInternalInsetsListener
            val v = overlayView ?: return@OnComputeInternalInsetsListener
            val touchableBottom = when {
                !imeVisible -> v.height
                imeHeight > 0 -> v.height - imeHeight
                else -> v.height / 2 // IME height unknown: never cover the keyboard
            }
            info.setTouchableInsets(ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_REGION)
            info.touchableRegion.set(0, 0, v.width, touchableBottom.coerceAtLeast(0))
        }

    fun init() {
        viewModel.interactor.onCollapseRequested = { viewModel.statusBarExpansion.collapse() }
        viewModel.interactor.onFocusableRequested = { focusable -> setOverlayFocusable(focusable) }
        viewModel.interactor.onAlertReplyCaptureRequested = { enabled -> setReplyCapture(enabled) }

        val needsOverlay =
            combine(
                viewModel.isExpanded,
                viewModel.interactor.uiState.map { it.notificationAlert },
                viewModel.isOnKeyguard,
            ) { expanded, alert, onKeyguard ->
                !onKeyguard && (expanded || alert != null)
            }

        needsOverlay
            .onEach { needed ->
                if (needed) {
                    hideOverlayJob?.cancel()
                    hideOverlayJob = null
                    showOverlay()
                } else {
                    
                    hideOverlayJob?.cancel()
                    hideOverlayJob =
                        applicationScope.launch {
                            delay(400)
                            hideOverlay()
                        }
                }
            }
            .launchIn(applicationScope)

        viewModel.isExpanded
            .onEach { expanded ->
                updateOverlay(expanded)
            }
            .launchIn(applicationScope)
    }

    private fun ensureMainThread(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action()
        else mainHandler.post(action)
    }

    private fun showOverlay() {
        ensureMainThread { showOverlayInternal() }
    }

    private fun showOverlayInternal() {
        if (overlayView != null) return

        val lifecycleOwner = PanelLifecycleOwner()
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleOwner.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        val windowMetrics = windowManager.currentWindowMetrics
        val statusBarTop = windowMetrics.windowInsets
            .getInsets(WindowInsets.Type.statusBars())
            .top
        val hasCutout = windowMetrics.windowInsets
            .getInsets(WindowInsets.Type.displayCutout())
            .top > 0

        val view =
            ComposeView(context).apply {
                setContent { PlatformTheme { OverlayContent(viewModel, statusBarTop, hasCutout) } }
                // Outside taps on the expanded island are handled in Compose. Do NOT dismiss
                // transient notification alerts on outside touches (e.g. typing on the keyboard
                // or scrolling the active app); they dismiss via timeout, swipe, or tap.
                setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN && replyCaptureActive) {
                        viewModel.interactor.onOverlayTouchOutsideCard()
                        true
                    } else {
                        false
                    }
                }
                setOnApplyWindowInsetsListener { v, insets ->
                    val visible = insets.isVisible(WindowInsets.Type.ime())
                    val height = insets.getInsets(WindowInsets.Type.ime()).bottom
                    if (visible != imeVisible || height != imeHeight) {
                        imeVisible = visible
                        imeHeight = height
                        if (replyCaptureActive) v.requestLayout() // recompute touchable region
                    }
                    viewModel.interactor.onOverlayImeVisibilityChanged(visible)
                    v.onApplyWindowInsets(insets)
                }
                viewTreeObserver.addOnComputeInternalInsetsListener(touchableInsetsListener)
            }

        view.setViewTreeLifecycleOwner(lifecycleOwner)
        view.setViewTreeSavedStateRegistryOwner(lifecycleOwner)
        view.setViewTreeOnBackPressedDispatcherOwner(lifecycleOwner)
        panelLifecycleOwner = lifecycleOwner

        val isCurrentlyExpanded = viewModel.isExpanded.value
        // Not focusable until a reply field asks. Expanding must not take the
        // foreground app's window focus or its IME session.
        val flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE

        val params =
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                if (isCurrentlyExpanded) WindowManager.LayoutParams.MATCH_PARENT
                else WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_STATUS_BAR_SUB_PANEL,
                flags,
                PixelFormat.TRANSLUCENT,
            )
        params.gravity = Gravity.TOP or Gravity.FILL_HORIZONTAL
        params.title = "AxDynamicBarExpanded"
        // TYPE_STATUS_BAR_SUB_PANEL is not trusted by type, and while a reply is typed this window
        // covers the whole display: the touches on the keyboard below it would be dropped
        params.setTrustedOverlay()

        windowManager.addView(view, params)
        overlayView = view
    }

    private fun hideOverlay() {
        ensureMainThread { hideOverlayInternal() }
    }

    private fun hideOverlayInternal() {
        shrinkRunnable?.let { mainHandler.removeCallbacks(it) }
        shrinkRunnable = null
        overlayView?.let { view ->
            view.viewTreeObserver.takeIf { it.isAlive }
                ?.removeOnComputeInternalInsetsListener(touchableInsetsListener)
            panelLifecycleOwner?.apply {
                handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
            windowManager.removeViewImmediate(view)
        }
        overlayView = null
        panelLifecycleOwner = null
        replyCaptureActive = false
        imeVisible = false
        imeHeight = 0
    }

    private var shrinkRunnable: Runnable? = null

    private fun updateOverlay(expanded: Boolean) = ensureMainThread {
        shrinkRunnable?.let { mainHandler.removeCallbacks(it) }
        shrinkRunnable = null
        val view = overlayView ?: return@ensureMainThread
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return@ensureMainThread
        if (expanded || replyCaptureActive) {
            params.height = WindowManager.LayoutParams.MATCH_PARENT
            windowManager.updateViewLayout(view, params)
        } else {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            windowManager.updateViewLayout(view, params)
            val runnable = Runnable {
                val v = overlayView ?: return@Runnable
                val p = v.layoutParams as? WindowManager.LayoutParams ?: return@Runnable
                if (replyCaptureActive || viewModel.isExpanded.value) return@Runnable
                p.height = WindowManager.LayoutParams.WRAP_CONTENT
                windowManager.updateViewLayout(v, p)
            }
            shrinkRunnable = runnable
            mainHandler.postDelayed(runnable, EXIT_ANIM_DURATION)
        }
    }

    private fun setReplyCapture(enabled: Boolean) = ensureMainThread {
        if (replyCaptureActive == enabled) return@ensureMainThread
        replyCaptureActive = enabled
        val view = overlayView ?: return@ensureMainThread
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return@ensureMainThread
        params.height =
            if (enabled || viewModel.isExpanded.value) WindowManager.LayoutParams.MATCH_PARENT
            else WindowManager.LayoutParams.WRAP_CONTENT
        windowManager.updateViewLayout(view, params)
    }

    private fun setOverlayFocusable(focusable: Boolean) = ensureMainThread {
        val view = overlayView ?: return@ensureMainThread
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return@ensureMainThread
        if (focusable) {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        windowManager.updateViewLayout(view, params)
    }
}

@Composable
private fun OverlayContent(viewModel: AxDynamicBarChipViewModel, statusBarHeightPx: Int, hasCutout: Boolean) {
    val density = LocalDensity.current
    val isLargeScreen = Utilities.isLargeScreen(LocalContext.current)
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val view = LocalView.current
    val largeScreenExtra = if (isLargeScreen) 4.dp else 0.dp
    val cutoutBottomPx =
        view.rootWindowInsets?.displayCutout?.boundingRectTop?.bottom ?: 0
    val windowLocation = remember { IntArray(2) }
    // WindowManager already insets TYPE_STATUS_BAR_SUB_PANEL below the visible status bar;
    // subtract the window's actual screen Y so portrait alerts sit right below the status bar
    // and camera cutout without double-applying statusBarHeightPx, while still clearing the
    // punch-hole camera in fullscreen/immersive apps where windowTopOnScreenPx == 0.
    var windowTopOnScreenPx by remember(isLandscape, statusBarHeightPx) {
        mutableIntStateOf(if (isLandscape) 0 else statusBarHeightPx)
    }
    val desiredTopPx =
        if (isLandscape) {
            with(density) { (16.dp + largeScreenExtra).roundToPx() }
        } else {
            maxOf(cutoutBottomPx, statusBarHeightPx) +
                with(density) { (6.dp + largeScreenExtra).roundToPx() }
        }
    val minGapPx = with(density) { (4.dp + largeScreenExtra).roundToPx() }
    val topPad =
        with(density) { (desiredTopPx - windowTopOnScreenPx).coerceAtLeast(minGapPx).toDp() }
    val trackWindowTopModifier =
        Modifier.onGloballyPositioned {
            view.getLocationOnScreen(windowLocation)
            if (windowTopOnScreenPx != windowLocation[1]) {
                windowTopOnScreenPx = windowLocation[1]
            }
        }
    val chipState by viewModel.chipState.collectAsStateWithLifecycle()
    val isExpanded by viewModel.isExpanded.collectAsStateWithLifecycle()
    val uiState by viewModel.interactor.uiState.collectAsStateWithLifecycle()
    val isOnKeyguard by viewModel.isOnKeyguard.collectAsStateWithLifecycle()
    val notifAlert = uiState.notificationAlert
    val compactNotifs by viewModel.interactor.settings.compactNotifications.collectAsStateWithLifecycle()
    val notifStyleId by viewModel.interactor.settings.notifAlertStyle.collectAsStateWithLifecycle()
    val openAnimStyleId by viewModel.interactor.settings.openAnimStyle.collectAsStateWithLifecycle()
    val expressiveMedia by viewModel.interactor.settings.expressiveMedia.collectAsStateWithLifecycle()
    val alertCornerDp by viewModel.interactor.settings.alertCornerRadiusDp.collectAsStateWithLifecycle()
    val alertShowActions by viewModel.interactor.settings.alertShowActions.collectAsStateWithLifecycle()
    val alertShowAppName by viewModel.interactor.settings.alertShowAppName.collectAsStateWithLifecycle()
    val notifStyle = remember(notifStyleId) { IslandNotifStyle.fromId(notifStyleId) }
    val openAnimStyle = remember(openAnimStyleId) { IslandOpenAnimStyle.fromId(openAnimStyleId) }
    val islandThemeId by viewModel.islandTheme.collectAsStateWithLifecycle()
    val islandTheme = remember(islandThemeId) { DynamicIslandTheme.fromId(islandThemeId) }

    val lastAlert = remember { mutableStateOf<IslandEvent.Notification?>(null) }
    if (notifAlert != null) lastAlert.value = notifAlert

    val expandedVisible = remember { MutableTransitionState(false) }
    val showNotif = !isExpanded && notifAlert != null
    val notifVisible = remember { MutableTransitionState(false) }

    LaunchedEffect(isExpanded) {
        expandedVisible.targetState = isExpanded
    }

    LaunchedEffect(showNotif) {
        notifVisible.targetState = showNotif
    }

    LaunchedEffect(chipState, isExpanded) {
        val filtered = chipState?.allEvents?.filter { it !is IslandEvent.AospChip }
        if (filtered.isNullOrEmpty() && isExpanded) {
            viewModel.statusBarExpansion.collapse()
        }
    }

    val origin = TransformOrigin(0.5f, 0f)
    val panelEnter = remember(openAnimStyle) {
        when (openAnimStyle) {
            IslandOpenAnimStyle.LIQUID_DROP ->
                fadeIn(tween(80)) +
                    slideInVertically(
                        animationSpec = spring(dampingRatio = 0.60f, stiffness = 320f),
                        initialOffsetY = { -it * 3 / 5 },
                    ) +
                    scaleIn(
                        animationSpec = spring(dampingRatio = 0.56f, stiffness = 310f),
                        initialScale = 0.30f,
                        transformOrigin = origin,
                    )
            IslandOpenAnimStyle.SOFT_BOUNCE ->
                fadeIn(tween(120)) +
                    slideInVertically(
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 280f),
                        initialOffsetY = { -it / 4 },
                    ) +
                    scaleIn(
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 280f),
                        initialScale = 0.78f,
                        transformOrigin = origin,
                    )
            IslandOpenAnimStyle.MORPH ->
                fadeIn(tween(95)) +
                    scaleIn(
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 390f),
                        initialScale = 0.46f,
                        transformOrigin = origin,
                    )
        }
    }
    val panelExit = remember(openAnimStyle) {
        when (openAnimStyle) {
            IslandOpenAnimStyle.LIQUID_DROP ->
                fadeOut(tween(120)) +
                    slideOutVertically(
                        animationSpec = tween(160),
                        targetOffsetY = { -it / 2 },
                    ) +
                    scaleOut(
                        animationSpec = tween(160),
                        targetScale = 0.36f,
                        transformOrigin = origin,
                    )
            IslandOpenAnimStyle.SOFT_BOUNCE ->
                fadeOut(tween(130)) +
                    slideOutVertically(
                        animationSpec = tween(150),
                        targetOffsetY = { -it / 5 },
                    ) +
                    scaleOut(
                        animationSpec = tween(150),
                        targetScale = 0.82f,
                        transformOrigin = origin,
                    )
            IslandOpenAnimStyle.MORPH ->
                fadeOut(tween(130)) +
                    scaleOut(
                        animationSpec = tween(160),
                        targetScale = 0.52f,
                        transformOrigin = origin,
                    )
        }
    }

    CompositionLocalProvider(
        LocalIslandTheme provides islandTheme,
        LocalExpressiveMedia provides expressiveMedia,
    ) {
    AnimatedVisibility(
        visibleState = expandedVisible,
        enter = panelEnter,
        exit = panelExit,
    ) {
        
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(trackWindowTopModifier)
                .pointerInput(Unit) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        
                        var ev: PointerEvent
                        do {
                            ev = awaitPointerEvent(PointerEventPass.Final)
                        } while (!ev.changes.any { it.changedToDownIgnoreConsumed() })
                        val downPos = ev.changes[0].position
                        
                        val downConsumed = ev.changes[0].isConsumed
                        
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) {
                                if (!downConsumed && !change.isConsumed) {
                                    val dx = change.position.x - downPos.x
                                    val dy = change.position.y - downPos.y
                                    if (dx * dx + dy * dy <= slop * slop) {
                                        viewModel.statusBarExpansion.collapse()
                                    }
                                }
                                break
                            }
                        }
                    }
                }
                .padding(top = topPad),
            contentAlignment = Alignment.TopCenter,
        ) {
            chipState?.let { state ->
                val filtered = state.allEvents.filter { it !is IslandEvent.AospChip }
                if (filtered.isEmpty()) return@let
                this@AnimatedVisibility.FadeBlurWithVisibility(BLUR_ENTER_MS, BLUR_EXIT_MS) {
                    ExpandedIslandContent(
                        events = filtered,
                        interactor = viewModel.interactor,
                        onCollapse = { viewModel.statusBarExpansion.collapse() },
                        pinnedEventId = state.event.id,
                        hapticsViewModelFactory = viewModel.interactor.sliderHapticsViewModelFactory,
                    )
                }
            }
        }
    }

    AnimatedVisibility(
        visibleState = notifVisible,
        enter = panelEnter,
        exit = panelExit,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(trackWindowTopModifier)
                .padding(top = topPad),
            contentAlignment = Alignment.TopCenter,
        ) {
            val alert = lastAlert.value
            if (alert != null) {
                this@AnimatedVisibility.FadeBlurWithVisibility(BLUR_ENTER_MS, BLUR_EXIT_MS) {
                    NotificationAlertCard(
                        notification = alert,
                        interactor = viewModel.interactor,
                        onDismiss = { viewModel.interactor.dismissNotificationAlert() },
                        initiallyCompact = compactNotifs,
                        notifStyle = notifStyle,
                        customCornerDp = alertCornerDp,
                        showActions = alertShowActions,
                        showAppName = alertShowAppName,
                        modifier =
                            Modifier.widthIn(max = ExpandedMaxWidth)
                                .fillMaxWidth()
                                .padding(horizontal = IslandPanelHorizontalPadding),
                    )
                }
            }
        }
    }
    }
}

private class PanelLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner,
    OnBackPressedDispatcherOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val backDispatcher = OnBackPressedDispatcher()

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override val onBackPressedDispatcher: OnBackPressedDispatcher
        get() = backDispatcher

    init {
        savedStateRegistryController.performRestore(null)
    }

    fun handleLifecycleEvent(event: Lifecycle.Event) {
        lifecycleRegistry.handleLifecycleEvent(event)
    }
}

