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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.shared.IslandActions
import com.android.systemui.axdynamicbar.shared.IslandCardAction
import com.android.systemui.axdynamicbar.shared.LocalIslandTheme
import com.android.systemui.axdynamicbar.shared.ObsidianAmber
import com.android.systemui.axdynamicbar.shared.ObsidianCrimson
import com.android.systemui.axdynamicbar.shared.ObsidianEmerald
import com.android.systemui.axdynamicbar.shared.ObsidianMaxWidth
import com.android.systemui.axdynamicbar.shared.ObsidianPagerIndicator
import com.android.systemui.axdynamicbar.shared.rememberObservedIslandTheme
import com.android.systemui.axdynamicbar.ui.compose.AlarmExpanded
import com.android.systemui.axdynamicbar.ui.compose.LocalDismissSwipeLock
import com.android.systemui.axdynamicbar.ui.compose.MediaCard
import com.android.systemui.axdynamicbar.ui.compose.PrimaryCard
import com.android.systemui.axdynamicbar.ui.compose.PromotedOngoingExpanded
import com.android.systemui.axdynamicbar.ui.compose.ScreenRecordExpanded
import com.android.systemui.axdynamicbar.ui.compose.SportsExpanded
import com.android.systemui.axdynamicbar.ui.compose.StopwatchExpanded
import com.android.systemui.axdynamicbar.ui.compose.TorchExpanded
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.media.MediaSessionManager
import com.android.systemui.res.R
import com.android.systemui.statusbar.quickactions.island.screenrecord.shared.model.ScreenRecordPopupModel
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
 * Displays a popup in the status bar area. The offset is calculated to draw the popup below the
 * status bar.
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
    IslandPopupWindow(
        sideEdge = sideEdge,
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

        val scaleX = remember { Animatable(initialScaleFromChip.x) }
        val scaleY = remember { Animatable(initialScaleFromChip.y) }
        val alpha = remember { Animatable(0f) }
        val translationX = remember { Animatable(enterOffset.x) }
        val translationY = remember { Animatable(enterOffset.y) }

        LaunchedEffect(isVisible, popupBoundsInScreen != null, sideEdge) {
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
            exit = fadeOut(animationSpec = tween(160)),
        ) {
            val swipeLock = remember { mutableStateOf(false) }
            val pagerScope = rememberCoroutineScope()
            val islandTheme = rememberObservedIslandTheme()
            CompositionLocalProvider(
                LocalDismissSwipeLock provides swipeLock,
                LocalIslandTheme provides islandTheme,
            ) {
                Box(
                    modifier =
                        Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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
                                this.scaleX = scaleX.value
                                this.scaleY = scaleY.value
                                this.alpha = alpha.value
                                this.translationX = translationX.value
                                this.translationY = translationY.value
                                this.transformOrigin = transformOrigin
                            }
                ) {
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
                                IslandPopupBody(stackedChip, actionsFor(stackedChip), mediaColor)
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
                        IslandPopupBody(viewModel, actionsFor(viewModel), mediaColor)
                    }
                }
            }
        }
    }
}

@Composable
private fun IslandPopupBody(
    chip: PopupChipModel.Shown,
    popupActions: IslandActions,
    mediaColor: Int,
) {
    val context = LocalContext.current
    val hapticsFactory =
        popupActions.sliderHapticsViewModelFactory ?: unsupportedHapticsFactory()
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
                            )
                        }
                    }
                    is PopupContentModel.ScreenRecord -> {
                        Box(modifier = Modifier.widthIn(min = 336.dp, max = ObsidianMaxWidth)) {
                            PrimaryCard(accent = ObsidianCrimson, showShadow = false) {
                                when (val model = popupContent.model) {
                                    is ScreenRecordPopupModel.Starting ->
                                        ScreenRecordExpanded(
                                            countdownSeconds = model.secondsUntilStarted,
                                            startElapsedRealtimeMs = 0L,
                                            onStop = null,
                                        )
                                    is ScreenRecordPopupModel.Recording ->
                                        ScreenRecordExpanded(
                                            countdownSeconds = null,
                                            startElapsedRealtimeMs = model.startElapsedRealtimeMs,
                                            onStop = {
                                                model.stopRecording()
                                                chip.hidePopup()
                                            },
                                        )
                                }
                            }
                        }
                    }
                    is PopupContentModel.LiveScore -> {
                        val model = popupContent.model
                        val eventSports =
                            remember(model) {
                                val titleParts =
                                    model.title?.split(
                                        Regex("\\s*vs\\s*|\\s*-\\s*|\\s*@\\s*"),
                                        limit = 2,
                                    ) ?: emptyList()
                                val scoreParts =
                                    model.score.split(Regex("\\s*-\\s*|\\s*:\\s*"), limit = 2)
                                IslandEvent.Sports(
                                    team1Name =
                                        titleParts.getOrNull(0) ?: model.title ?: model.appName,
                                    team2Name = titleParts.getOrNull(1) ?: "",
                                    score1 = scoreParts.getOrNull(0) ?: model.score,
                                    score2 = scoreParts.getOrNull(1) ?: "",
                                    team1Icon = (model.icon as? Icon.Loaded)?.drawable,
                                    statusDetail = model.subtitle.orEmpty(),
                                    league = model.appName,
                                    key = model.key,
                                )
                            }
                        Box(modifier = Modifier.widthIn(min = 336.dp, max = ObsidianMaxWidth)) {
                            PrimaryCard(showShadow = false) {
                                SportsExpanded(event = eventSports, interactor = popupActions)
                            }
                        }
                    }
                    is PopupContentModel.Flashlight -> {
                        val model = popupContent.model
                        val eventTorch =
                            remember(model) {
                                IslandEvent.Torch(
                                    level = model.level ?: -1,
                                    maxLevel = model.maxLevel ?: -1,
                                )
                            }
                        Box(modifier = Modifier.widthIn(min = 336.dp, max = ObsidianMaxWidth)) {
                            PrimaryCard(accent = ObsidianAmber, showShadow = false) {
                                TorchExpanded(
                                    event = eventTorch,
                                    interactor = popupActions,
                                    hapticsViewModelFactory = hapticsFactory,
                                )
                            }
                        }
                    }
                    is PopupContentModel.Stopwatch -> {
                        val model = popupContent.model
                        val startTimeMs =
                            remember(model.baseElapsedRealtimeMs, model.isRunning) {
                                val elapsedMs =
                                    (android.os.SystemClock.elapsedRealtime() -
                                            model.baseElapsedRealtimeMs)
                                        .coerceAtLeast(0L)
                                System.currentTimeMillis() - elapsedMs
                            }
                        val event =
                            IslandEvent.Stopwatch(
                                label =
                                    model.subtitle?.takeIf { it.isNotBlank() } ?: model.title,
                                startTimeMs = startTimeMs,
                                isRunning = model.isRunning,
                            )
                        val openClock =
                            stringResource(R.string.dynamic_island_open_clock_action)
                        val cardActions =
                            buildList {
                                model.actions.forEach { action ->
                                    add(
                                        IslandCardAction(
                                            label = action.label,
                                            onClick = action.onClick,
                                            emphasized = action.emphasized,
                                        )
                                    )
                                }
                                model.onOpen?.let { open ->
                                    add(IslandCardAction(label = openClock, onClick = open))
                                }
                            }
                        Box(modifier = Modifier.widthIn(min = 336.dp, max = ObsidianMaxWidth)) {
                            PrimaryCard(accent = ObsidianEmerald, showShadow = false) {
                                StopwatchExpanded(
                                    event = event,
                                    interactor = popupActions,
                                    frozenElapsedText = model.elapsedTimeText,
                                    cardActions = cardActions,
                                )
                            }
                        }
                    }
                    is PopupContentModel.Alarm -> {
                        val model = popupContent.model
                        val event =
                            IslandEvent.Alarm(
                                label = model.title,
                                triggerTimeMs = model.triggerTimeMs,
                                isRinging = model.actions.isNotEmpty(),
                            )
                        val openClock =
                            stringResource(R.string.dynamic_island_open_clock_action)
                        val cardActions =
                            buildList {
                                model.actions.forEach { action ->
                                    add(
                                        IslandCardAction(
                                            label = action.label,
                                            onClick = action.onClick,
                                            emphasized = action.emphasized,
                                        )
                                    )
                                }
                                model.onOpen?.let { open ->
                                    add(IslandCardAction(label = openClock, onClick = open))
                                }
                            }
                        Box(modifier = Modifier.widthIn(min = 336.dp, max = ObsidianMaxWidth)) {
                            PrimaryCard(accent = ObsidianAmber, showShadow = false) {
                                AlarmExpanded(
                                    event = event,
                                    interactor = popupActions,
                                    timeText = model.fullTimeText,
                                    cardActions = cardActions,
                                )
                            }
                        }
                    }
                    is PopupContentModel.PromotedOngoing -> {
                        Box(modifier = Modifier.widthIn(min = 336.dp, max = ObsidianMaxWidth)) {
                            PrimaryCard(showShadow = false) {
                                PromotedOngoingExpanded(
                                    event = popupContent.event,
                                    interactor = popupActions,
                                )
                            }
                        }
                    }
                    is PopupContentModel.OngoingCall -> {
                        CallIslandCard(event = popupContent.event)
                    }
                    PopupContentModel.None -> Unit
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
        val topCenterProvider =
            remember(chipBoundsInScreen, topMarginPx, sideMarginPx, cutoutBottomPx, belowCutoutGapPx) {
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

private fun unsupportedHapticsFactory(): SliderHapticsViewModel.Factory {
    return object : SliderHapticsViewModel.Factory {
        override fun create(
            interactionSource: androidx.compose.foundation.interaction.InteractionSource,
            sliderRange: ClosedFloatingPointRange<Float>,
            orientation: androidx.compose.foundation.gestures.Orientation,
            sliderHapticFeedbackConfig: com.android.systemui.haptics.slider.SliderHapticFeedbackConfig,
            sliderTrackerConfig: com.android.systemui.haptics.slider.SeekableSliderTrackerConfig,
        ): SliderHapticsViewModel {
            throw UnsupportedOperationException()
        }
    }
}
