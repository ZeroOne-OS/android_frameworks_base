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

package com.android.systemui.statusbar.quickactions.island.ui.compose

import android.content.res.Configuration
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.shared.IslandActions
import com.android.systemui.axdynamicbar.shared.LocalIslandTheme
import com.android.systemui.axdynamicbar.shared.ObsidianCapsuleContainer
import com.android.systemui.axdynamicbar.shared.ObsidianCapsuleCorner
import com.android.systemui.axdynamicbar.shared.ObsidianMaxWidth
import com.android.systemui.axdynamicbar.shared.ObsidianPagerIndicator
import com.android.systemui.axdynamicbar.shared.currentIslandPalette
import com.android.systemui.axdynamicbar.shared.islandLookColors
import com.android.systemui.axdynamicbar.shared.rememberObservedIslandTheme
import com.android.systemui.axdynamicbar.ui.compose.IslandActivity
import com.android.systemui.axdynamicbar.ui.compose.IslandActivityCard
import com.android.systemui.axdynamicbar.ui.compose.IslandButtonRow
import com.android.systemui.axdynamicbar.ui.compose.IslandCardCamera
import com.android.systemui.axdynamicbar.ui.compose.LocalDismissSwipeLock
import com.android.systemui.axdynamicbar.ui.compose.MediaCard
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.media.MediaSessionManager
import com.android.systemui.media.controls.shared.model.MediaAction
import com.android.systemui.statusbar.quickactions.island.media.shared.model.MediaControlChipModel
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupChipModel
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupContentModel
import com.android.systemui.statusbar.util.MediaSessionTrackHelper
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Displays the card of an island chip. With a camera in the middle of the top edge the card lies over
 * the pill, with its top row on both sides of the camera, and grows out of the pill. Otherwise it
 * opens below the status bar.
 *
 * While [isQuick] only the pill and its buttons show, and a tap on it calls [onExpand].
 *
 * With a [sideEdge] camera the island is docked to the left or right edge, so the popup opens
 * beside the pill instead: next to it on the inner side and centered on the camera, growing out
 * of the pill from that edge.
 */
@Composable
fun StatusBarPopup(
    viewModel: PopupChipModel.Shown,
    isVisible: Boolean,
    islandActions: IslandActions,
    chipBoundsInScreen: Rect? = null,
    sideEdge: DynamicIslandCutoutEdge? = null,
    cameraCenterY: Float? = null,
    cameraGap: Dp = 0.dp,
    pillHeight: Dp = 40.dp,
    isQuick: Boolean = false,
    onExpand: () -> Unit = {},
    stackedChips: List<PopupChipModel.Shown>? = null,
) {
    val context = LocalContext.current
    val density = Density(context)
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Anchor around the top camera cutout in portrait (~6dp), and add breathing room (~16dp)
    // in landscape so the popup never hugs the top bezel when the cutout sits on a side edge.
    val topMarginPx = with(density) { (if (isLandscape) 16.dp else 6.dp).roundToPx() }
    val sideGapPx = with(density) { 4.dp.roundToPx() }
    val sideMarginPx = with(density) { 8.dp.roundToPx() }
    val slideInPx = with(density) { 20.dp.toPx() }
    val slideOutPx = with(density) { 14.dp.toPx() }
    val collapseThresholdPx = with(density) { 40.dp.toPx() }
    val enterOffset =
        when (sideEdge?.edge) {
            null,
            DynamicIslandEdge.TOP -> Offset.Zero
            DynamicIslandEdge.LEFT -> Offset(-slideInPx, 0f)
            DynamicIslandEdge.RIGHT -> Offset(slideInPx, 0f)
        }
    val exitOffset =
        when (sideEdge?.edge) {
            null,
            DynamicIslandEdge.TOP -> Offset.Zero
            DynamicIslandEdge.LEFT -> Offset(-slideOutPx, 0f)
            DynamicIslandEdge.RIGHT -> Offset(slideOutPx, 0f)
        }
    val screenCenterX =
        LocalConfiguration.current.windowConfiguration.maxBounds.exactCenterX()
    val nearCameraPx = with(density) { 12.dp.toPx() }
    val isOverCamera =
        cameraCenterY != null &&
            chipBoundsInScreen != null &&
            abs(chipBoundsInScreen.center.x - screenCenterX) <= nearCameraPx &&
            abs(chipBoundsInScreen.center.y - cameraCenterY) <= nearCameraPx
    val cardTopPx =
        if (isOverCamera && cameraCenterY != null) {
            with(density) { (cameraCenterY - CameraFromCardTop.toPx()).coerceAtLeast(2.dp.toPx()) }
        } else {
            null
        }
    val camera =
        cardTopPx?.let { top ->
            IslandCardCamera(
                centerY = with(density) { ((cameraCenterY ?: top) - top).toDp() },
                gap = (cameraGap - 6.dp).coerceAtLeast(20.dp),
            )
        }
    IslandPopupWindow(
        sideEdge = sideEdge,
        cardTopPx = cardTopPx,
        topMarginPx = topMarginPx,
        chipBoundsInScreen = chipBoundsInScreen,
        sideGapPx = sideGapPx,
        sideMarginPx = sideMarginPx,
        onDismissRequest = { viewModel.hidePopup() },
    ) {
        val popupView = LocalView.current
        var mediaColor by remember { mutableIntStateOf(0) }
        val mediaSessionManager = islandActions.mediaSessionManager
        DisposableEffect(viewModel.popupContent, mediaSessionManager) {
            if (mediaSessionManager == null) {
                return@DisposableEffect onDispose {}
            }
            val listener =
                object : MediaSessionManager.MediaDataListener {
                    override fun onMediaColorsChanged(color: Int?) {
                        mediaColor = color ?: 0
                    }
                }
            mediaSessionManager.addListener(listener)
            onDispose { mediaSessionManager.removeListener(listener) }
        }

        var popupBoundsInScreen by remember { mutableStateOf<Rect?>(null) }

        val transformOrigin by remember {
            derivedStateOf {
                val chip = chipBoundsInScreen
                val popup = popupBoundsInScreen
                if (chip == null || popup == null || popup.width <= 0f) {
                    TransformOrigin(0.5f, 0f)
                } else if (sideEdge != null && sideEdge.edge != DynamicIslandEdge.TOP) {
                    // Grow out of the pill on the edge: pivot on the popup side facing it, level
                    // with the camera.
                    val pivotX = ((chip.center.x - popup.left) / popup.width).coerceIn(0f, 1f)
                    val pivotY =
                        if (popup.height > 0f) {
                            ((chip.center.y - popup.top) / popup.height).coerceIn(0f, 1f)
                        } else {
                            0.5f
                        }
                    TransformOrigin(pivotX, pivotY)
                } else {
                    val pivotX =
                        ((chip.center.x - popup.left) / popup.width).coerceIn(0.05f, 0.95f)
                    val pivotY =
                        if (popup.height > 0f) {
                            ((chip.center.y - popup.top) / popup.height).coerceIn(0f, 0.3f)
                        } else {
                            0f
                        }
                    TransformOrigin(pivotX, pivotY)
                }
            }
        }

        val initialScaleFromChip by remember {
            derivedStateOf {
                val chip = chipBoundsInScreen
                val popup = popupBoundsInScreen
                if (chip == null || popup == null || popup.width <= 0f || popup.height <= 0f) {
                    Offset(0.4f, 0.4f)
                } else {
                    Offset(
                        x = (chip.width / popup.width).coerceIn(0.2f, 1f),
                        y = (chip.height / popup.height).coerceIn(0.15f, 1f),
                    )
                }
            }
        }

        val islandTheme = rememberObservedIslandTheme()
        // The blur of a live blur theme fills the bounds of the card, so it cannot follow a shape
        // that grows. Those themes keep scaling the whole card.
        val growsFromPill =
            (sideEdge == null || sideEdge.edge == DynamicIslandEdge.TOP) &&
                !currentIslandPalette(islandTheme).useLiveBlur
        val growth = remember { Animatable(0f) }
        val cardCorner = ObsidianCapsuleCorner
        val pillColor =
            with(islandActivityForChip(viewModel, islandActions)) {
                islandLookColors(tone, isWarm, islandTheme).pill
            }

        val scaleX = remember { Animatable(initialScaleFromChip.x) }
        val scaleY = remember { Animatable(initialScaleFromChip.y) }
        val alpha = remember { Animatable(0f) }
        val translationX = remember { Animatable(enterOffset.x) }
        val translationY = remember { Animatable(enterOffset.y) }

        LaunchedEffect(isVisible, popupBoundsInScreen != null, sideEdge, growsFromPill) {
            if (growsFromPill) {
                if (isVisible && popupBoundsInScreen != null) {
                    coroutineScope {
                        launch { alpha.animateTo(1f, tween(70)) }
                        launch {
                            growth.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 380f))
                        }
                    }
                } else if (!isVisible) {
                    coroutineScope {
                        launch { growth.animateTo(0f, tween(200, easing = FastOutSlowInEasing)) }
                        launch { alpha.animateTo(0f, tween(60, delayMillis = 170)) }
                    }
                }
                return@LaunchedEffect
            }
            if (isVisible && popupBoundsInScreen != null) {
                scaleX.snapTo(initialScaleFromChip.x)
                scaleY.snapTo(initialScaleFromChip.y)
                alpha.snapTo(0f)
                translationX.snapTo(enterOffset.x)
                translationY.snapTo(enterOffset.y)
                coroutineScope {
                    launch {
                        scaleX.animateTo(
                            targetValue = 1f,
                            animationSpec =
                                spring(dampingRatio = 0.72f, stiffness = 390f),
                        )
                    }
                    launch {
                        scaleY.animateTo(
                            targetValue = 1f,
                            animationSpec =
                                spring(dampingRatio = 0.74f, stiffness = 390f),
                        )
                    }
                    launch {
                        translationX.animateTo(
                            targetValue = 0f,
                            animationSpec =
                                spring(
                                    dampingRatio = 0.78f,
                                    stiffness = 420f,
                                ),
                        )
                    }
                    launch {
                        translationY.animateTo(
                            targetValue = 0f,
                            animationSpec =
                                spring(
                                    dampingRatio = 0.78f,
                                    stiffness = 420f,
                                ),
                        )
                    }
                    launch { alpha.animateTo(1f, animationSpec = tween(85)) }
                }
            } else if (!isVisible) {
                coroutineScope {
                    launch {
                        scaleX.animateTo(
                            targetValue = initialScaleFromChip.x,
                            animationSpec =
                                spring(
                                    dampingRatio = 0.8f,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                        )
                    }
                    launch {
                        scaleY.animateTo(
                            targetValue = initialScaleFromChip.y,
                            animationSpec =
                                spring(
                                    dampingRatio = 0.8f,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                        )
                    }
                    launch {
                        translationX.animateTo(
                            targetValue = exitOffset.x,
                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        )
                    }
                    launch {
                        translationY.animateTo(
                            exitOffset.y,
                            animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        )
                    }
                    launch { alpha.animateTo(0f, animationSpec = tween(160)) }
                }
            }
        }

        fun actionsFor(chip: PopupChipModel.Shown): IslandActions {
            val mediaModel = (chip.popupContent as? PopupContentModel.Media)?.model
            return object : IslandActions by islandActions {
                override fun collapseIsland() {
                    chip.hidePopup()
                    islandActions.collapseIsland()
                }

                override fun dismissEvent(event: IslandEvent) {
                    if (event is IslandEvent.Torch) {
                        turnOffFlashlightIfShown()
                    }
                    islandActions.dismissEvent(event)
                    chip.hidePopup()
                }

                override fun toggleTorch() {
                    if (!turnOffFlashlightIfShown()) {
                        islandActions.toggleTorch()
                    }
                }

                override fun setTorchLevel(level: Int) {
                    val content = chip.popupContent
                    if (content is PopupContentModel.Flashlight) content.model.setLevel(level)
                    else islandActions.setTorchLevel(level)
                }

                override fun setTorchLevelTemporary(level: Int) {
                    val content = chip.popupContent
                    if (content is PopupContentModel.Flashlight) {
                        content.model.setLevelTemporary(level)
                    } else {
                        islandActions.setTorchLevelTemporary(level)
                    }
                }

                override fun togglePlayPause() {
                    mediaModel?.playOrPause?.action?.run() ?: islandActions.togglePlayPause()
                }

                override fun skipNext() {
                    mediaModel?.nextAction?.action?.run() ?: islandActions.skipNext()
                }

                override fun skipPrev() {
                    mediaModel?.previousAction?.action?.run() ?: islandActions.skipPrev()
                }

                override fun seekTo(position: Long) {
                    mediaModel?.seekTo?.invoke(position) ?: islandActions.seekTo(position)
                }

                override fun openMediaApp() {
                    mediaModel?.openApp?.invoke() ?: islandActions.openMediaApp()
                }

                override fun sendCustomAction(action: String) {
                    mediaModel?.customActionFor(action)?.action?.run()
                        ?: islandActions.sendCustomAction(action)
                }

                fun turnOffFlashlightIfShown(): Boolean {
                    val content = chip.popupContent
                    if (content !is PopupContentModel.Flashlight) return false
                    content.model.turnOff.invoke()
                    return true
                }
            }
        }

        DisposableEffect(popupView) {
            val listener =
                ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                    if (!hasFocus) {
                        viewModel.hidePopup()
                    }
                }
            popupView.viewTreeObserver.addOnWindowFocusChangeListener(listener)
            onDispose { popupView.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
        }

        AnimatedVisibility(
            visible = isVisible,
            enter = fadeIn(animationSpec = tween(60)),
            exit =
                fadeOut(
                    animationSpec =
                        if (growsFromPill) tween(durationMillis = 40, delayMillis = 190)
                        else tween(160)
                ),
        ) {
            val swipeLock = remember { mutableStateOf(false) }
            val pagerScope = rememberCoroutineScope()
            CompositionLocalProvider(
                LocalDismissSwipeLock provides swipeLock,
                LocalIslandTheme provides islandTheme,
            ) {
                Box(
                    modifier =
                        Modifier.padding(horizontal = 8.dp, vertical = CardOuterPadding)
                            .wrapContentSize()
                            .animateContentSize(
                                animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f),
                            )
                            .onGloballyPositioned { coordinates ->
                                popupBoundsInScreen = coordinates.boundsInScreen(popupView)
                            }
                            .pointerInput(collapseThresholdPx) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    var change = down
                                    while (change.pressed) {
                                        change =
                                            awaitPointerEvent().changes.firstOrNull {
                                                it.id == down.id
                                            } ?: break
                                        val delta = change.position - down.position
                                        if (
                                            -delta.y >= collapseThresholdPx &&
                                                -delta.y > abs(delta.x) * 1.3f
                                        ) {
                                            change.consume()
                                            viewModel.hidePopup()
                                            break
                                        }
                                    }
                                }
                            }
                            .graphicsLayer {
                                if (growsFromPill) {
                                    this.alpha = alpha.value
                                    val grown = growth.value.coerceIn(0f, 1f)
                                    val pill = chipBoundsInScreen
                                    val card = popupBoundsInScreen
                                    if (grown < 1f && pill != null && card != null) {
                                        shape =
                                            GrowingCardShape(
                                                pill = pill.translate(-card.left, -card.top),
                                                cardCorner = cardCorner,
                                                grown = grown,
                                            )
                                        clip = true
                                    }
                                    return@graphicsLayer
                                }
                                this.scaleX = scaleX.value
                                this.scaleY = scaleY.value
                                this.alpha = alpha.value
                                this.translationX = translationX.value
                                this.translationY = translationY.value
                                this.transformOrigin = transformOrigin
                            }
                            .drawWithContent {
                                drawContent()
                                // The pill fades out of the card while it grows.
                                val pillLeft = 1f - growth.value / PILL_COLOR_UNTIL
                                if (growsFromPill && pillLeft > 0f) {
                                    drawRect(pillColor, alpha = pillLeft.coerceAtMost(1f))
                                }
                            },
                    contentAlignment = Alignment.TopCenter,
                ) {
                    AnimatedContent(
                        targetState = isQuick,
                        transitionSpec = {
                            (fadeIn(tween(180, delayMillis = 60)) togetherWith fadeOut(tween(90)))
                                .using(null)
                        },
                        contentAlignment = Alignment.TopCenter,
                        label = "island_quick",
                    ) { quick ->
                    if (quick) {
                        IslandQuickPanel(
                            activity = islandActivityForChip(viewModel, actionsFor(viewModel)),
                            camera = camera,
                            pillHeight = pillHeight,
                            onExpand = onExpand,
                        )
                        return@AnimatedContent
                    }
                    if (stackedChips != null && stackedChips.size > 1) {
                        val initialIdx =
                            remember(stackedChips, viewModel.chipId) {
                                stackedChips.indexOfFirst { it.chipId == viewModel.chipId }
                                    .coerceAtLeast(0)
                            }
                        val pagerState =
                            rememberPagerState(initialPage = initialIdx) { stackedChips.size }
                        Column(
                            modifier = Modifier.widthIn(min = 336.dp, max = ObsidianMaxWidth),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HorizontalPager(
                                state = pagerState,
                                userScrollEnabled = !swipeLock.value,
                                pageSpacing = 10.dp,
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.fillMaxWidth(),
                            ) { page ->
                                val stackedChip =
                                    stackedChips.getOrNull(page) ?: return@HorizontalPager
                                IslandPopupBody(
                                    stackedChip,
                                    actionsFor(stackedChip),
                                    mediaColor,
                                    camera,
                                )
                            }
                            ObsidianPagerIndicator(
                                pageCount = stackedChips.size,
                                currentPage = pagerState.currentPage,
                                onSelectPage = { target ->
                                    pagerScope.launch { pagerState.animateScrollToPage(target) }
                                },
                            )
                        }
                    } else {
                        IslandPopupBody(viewModel, actionsFor(viewModel), mediaColor, camera)
                    }
                    }
                }
            }
        }
    }
}

/**
 * The pill with the buttons that are used the most, for a press and hold. A tap opens the card.
 */
@Composable
private fun IslandQuickPanel(
    activity: IslandActivity,
    camera: IslandCardCamera?,
    pillHeight: Dp,
    onExpand: () -> Unit,
) {
    val colors = islandLookColors(activity.tone, warm = activity.isWarm)
    ObsidianCapsuleContainer(
        accent = colors.accent,
        modifier = Modifier.width(QuickPanelWidth),
        contentPadding =
            PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top =
                    camera?.let { (it.centerY - pillHeight / 2).coerceAtLeast(0.dp) } ?: 6.dp,
                bottom = 12.dp,
            ),
        showShadow = false,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IslandPillRow(
                activity = activity,
                // It lies on the card here and not on the pill.
                colors = colors.copy(onPill = colors.text),
                height = pillHeight,
                cameraGap = camera?.gap ?: 20.dp,
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .clickable(role = Role.Button, onClick = onExpand),
                sidePadding = 4.dp,
            )
            IslandButtonRow(buttons = activity.buttons, colors = colors)
        }
    }
}

@Composable
private fun IslandPopupBody(
    chip: PopupChipModel.Shown,
    popupActions: IslandActions,
    mediaColor: Int,
    camera: IslandCardCamera?,
) {
    val context = LocalContext.current
    // Something that goes away on its own stays for as long as its card is open.
    val heldEventId = (chip.popupContent as? PopupContentModel.Event)?.event?.id
    DisposableEffect(heldEventId) {
        heldEventId?.let { popupActions.onNotificationInteraction(it) }
        onDispose { heldEventId?.let { popupActions.onNotificationInteractionEnd(it) } }
    }
    when (val popupContent = chip.popupContent) {
                    is PopupContentModel.Media -> {
                        val model = popupContent.model
                        val eventMedia =
                            remember(model, mediaColor) {
                                val helper = MediaSessionTrackHelper.getInstance(context)
                                val albumArtDrawable =
                                    (model.artworkIcon as? Icon.Loaded)?.drawable
                                        ?: helper.getMediaBitmap()?.let {
                                            BitmapDrawable(context.resources, it)
                                        }
                                val appIconDrawable = (model.appIcon as? Icon.Loaded)?.drawable
                                IslandEvent.Media(
                                    track = model.songName?.toString().orEmpty(),
                                    artist = model.artistName?.toString().orEmpty(),
                                    isPlaying = model.isPlaying,
                                    albumArt = albumArtDrawable,
                                    progress =
                                        if (model.durationMs > 0L) {
                                            model.positionMs.toFloat() / model.durationMs
                                        } else {
                                            0f
                                        },
                                    duration = model.durationMs,
                                    position = model.positionMs,
                                    packageName = model.packageName.orEmpty(),
                                    appIcon = appIconDrawable,
                                    mediaColor = mediaColor,
                                    customActions = model.toIslandCustomActions(),
                                )
                            }
                        val hasLyrics =
                            model.isDynamicIslandLyricsEnabled &&
                                (!model.lyrics.isNullOrBlank() ||
                                    !model.syncedLyrics.isNullOrBlank() ||
                                    model.timedLyrics.isNotEmpty())
                        Box(modifier = Modifier.widthIn(min = 336.dp, max = ObsidianMaxWidth)) {
                            MediaCard(
                                event = eventMedia,
                                interactor = popupActions,
                                lyricsModel = if (hasLyrics) model else null,
                                showShadow = false,
                                camera = camera,
                            )
                        }
                    }
                    PopupContentModel.None -> Unit
                    else ->
                        IslandActivityCard(
                            activity = islandActivityForChip(chip, popupActions),
                            camera = camera,
                            showShadow = false,
                        )
    }
}

private fun MediaControlChipModel.toIslandCustomActions(): List<IslandEvent.MediaCustomAction> {
    return listOfNotNull(customAction0?.toIslandCustomAction(), customAction1?.toIslandCustomAction())
}

private fun MediaAction.toIslandCustomAction(): IslandEvent.MediaCustomAction? {
    if (action == null && icon == null) return null
    val label = contentDescription?.toString().orEmpty()
    return IslandEvent.MediaCustomAction(
        label = label,
        action = label,
        icon = icon,
        onClick = action?.let { runnable -> { runnable.run() } },
    )
}

private fun MediaControlChipModel.customActionFor(action: String): MediaAction? {
    return listOfNotNull(customAction0, customAction1).firstOrNull {
        it.contentDescription?.toString() == action
    }
}

internal fun LayoutCoordinates.boundsInScreen(view: View): Rect {
    val location = IntArray(2)
    view.getLocationOnScreen(location)
    return boundsInRoot().translate(Offset(location[0].toFloat(), location[1].toFloat()))
}

@Composable
private fun IslandPopupWindow(
    sideEdge: DynamicIslandCutoutEdge?,
    /** Where the card starts when it lies over the camera, or null to open below it. */
    cardTopPx: Float?,
    topMarginPx: Int,
    chipBoundsInScreen: Rect?,
    sideGapPx: Int,
    sideMarginPx: Int,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    // Disable system-bar clipping so the expanded iOS-style Dynamic Island capsule anchors
    // directly around the top camera cutout instead of floating below the status bar.
    val properties =
        PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            clippingEnabled = false,
        )
    val edge = sideEdge
    if (edge != null && edge.edge != DynamicIslandEdge.TOP) {
        val positionProvider =
            remember(edge.edge, chipBoundsInScreen, sideGapPx, sideMarginPx, topMarginPx) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize,
                    ): IntOffset {
                        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                        val chip = chipBoundsInScreen
                        if (chip != null) {
                            val x =
                                when (edge.edge) {
                                    DynamicIslandEdge.RIGHT ->
                                        chip.left.roundToInt() - sideGapPx - popupContentSize.width
                                    else -> chip.right.roundToInt() + sideGapPx
                                }.coerceIn(0, maxX)
                            val maxY =
                                (windowSize.height - popupContentSize.height - sideMarginPx)
                                    .coerceAtLeast(sideMarginPx)
                            val y =
                                (chip.center.y.roundToInt() - popupContentSize.height / 2)
                                    .coerceIn(sideMarginPx, maxY)
                            return IntOffset(x, y)
                        }
                        val x =
                            (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(0, maxX)
                        return IntOffset(x, topMarginPx)
                    }
                }
            }
        Popup(
            popupPositionProvider = positionProvider,
            onDismissRequest = onDismissRequest,
            properties = properties,
            content = content,
        )
    } else {
        val hostView = LocalView.current
        val density = Density(LocalContext.current)
        val cutoutBottomPx =
            hostView.rootWindowInsets?.displayCutout?.boundingRectTop?.bottom ?: 0
        val belowCutoutGapPx = with(density) { 6.dp.roundToPx() }
        val cardOuterPaddingPx = with(density) { CardOuterPadding.toPx() }
        val topCenterProvider =
            remember(
                chipBoundsInScreen,
                cardTopPx,
                topMarginPx,
                sideMarginPx,
                cutoutBottomPx,
                belowCutoutGapPx,
            ) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize,
                    ): IntOffset {
                        val maxX =
                            (windowSize.width - popupContentSize.width - sideMarginPx)
                                .coerceAtLeast(0)
                        val centerX =
                            chipBoundsInScreen?.center?.x?.roundToInt()
                                ?: (windowSize.width / 2)
                        if (cardTopPx != null) {
                            // Dead centre on the camera, which sits in the middle of the top row.
                            return IntOffset(
                                x = centerX - popupContentSize.width / 2,
                                y = (cardTopPx - cardOuterPaddingPx).roundToInt(),
                            )
                        }
                        val x =
                            (centerX - popupContentSize.width / 2)
                                .coerceIn(sideMarginPx.coerceAtMost(maxX), maxX)
                        // Position cleanly below the top camera cutout & compact pill so the
                        // punch-hole camera never obscures the title row of expanded cards.
                        val topClearancePx =
                            maxOf(
                                cutoutBottomPx,
                                chipBoundsInScreen?.bottom?.roundToInt() ?: 0,
                            )
                        val y =
                            if (topClearancePx > 0) {
                                topClearancePx + belowCutoutGapPx
                            } else {
                                topMarginPx
                            }
                        return IntOffset(x, y)
                    }
                }
            }
        Popup(
            popupPositionProvider = topCenterProvider,
            onDismissRequest = onDismissRequest,
            properties = properties,
            content = content,
        )
    }
}

/** The outline of the card on its way from the [pill] to its full size. */
private data class GrowingCardShape(
    private val pill: Rect,
    private val cardCorner: Dp,
    private val grown: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val bounds = lerp(pill, Rect(Offset.Zero, size), grown)
        val corner = lerp(pill.height / 2f, with(density) { cardCorner.toPx() }, grown)
        return Outline.Rounded(RoundRect(bounds, CornerRadius(corner)))
    }
}

/** How long the popup takes to shrink back into the pill, after which its window can go. */
internal const val ISLAND_POPUP_CLOSE_MS = 240L

/** From the top of the card to the middle of the camera. */
private val CameraFromCardTop = 24.dp
private val CardOuterPadding = 4.dp
private val QuickPanelWidth = 316.dp
private const val PILL_COLOR_UNTIL = 0.35f
