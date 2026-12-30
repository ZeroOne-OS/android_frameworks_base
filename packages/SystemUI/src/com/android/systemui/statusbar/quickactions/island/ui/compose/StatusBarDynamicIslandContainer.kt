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

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.systemui.axdynamicbar.shared.DynamicIslandTheme
import com.android.systemui.axdynamicbar.shared.IslandActions
import com.android.systemui.axdynamicbar.shared.LocalIslandTheme
import com.android.systemui.axdynamicbar.shared.rememberObservedIslandTheme
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupChipId
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupChipModel
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Phone-only centered dynamic island that pages through active popup chips. */
@Composable
fun StatusBarDynamicIslandContainer(
    chips: List<PopupChipModel.Shown>,
    onMediaControlPopupVisibilityChanged: (Boolean) -> Unit,
    islandActions: IslandActions,
    onIslandBoundsChanged: (android.graphics.Rect) -> Unit = {},
    modifier: Modifier = Modifier,
    sideEdge: DynamicIslandCutoutEdge? = null,
) {
    val topCutoutSpec = rememberDynamicIslandCutoutSpec()
    val sideCutoutSpec = rememberDynamicIslandSideCutoutSpec(sideEdge)
    val cutoutSpec = if (sideEdge != null) sideCutoutSpec else topCutoutSpec
    var naturalCenterX by remember { mutableFloatStateOf(Float.NaN) }
    // How far the pill has to move to stay on the camera while a bubble hangs on its end.
    val bubbleShiftPx = remember { mutableFloatStateOf(0f) }
    var selectedChipId by remember { mutableStateOf<PopupChipId?>(null) }
    // Every chip that was in front, the latest last. The one before comes back when a short event
    // such as a charger is over, and waits in the bubble until then.
    var shownBefore by remember { mutableStateOf<List<PopupChipId>>(emptyList()) }
    // True while the popup only has the quick buttons.
    var popupQuick by remember { mutableStateOf(false) }
    var popupAnchorChip by remember { mutableStateOf<PopupChipModel.Shown?>(null) }
    var popupVisible by remember { mutableStateOf(false) }
    var knownChipIds by remember { mutableStateOf<List<PopupChipId>>(emptyList()) }
    var chipBoundsInScreen by remember { mutableStateOf<Rect?>(null) }
    val islandView = LocalView.current

    LaunchedEffect(chips) {
        val currentChipIds = chips.map { it.chipId }
        val newestChipId =
            if (knownChipIds.isEmpty()) {
                null
            } else {
                currentChipIds.lastOrNull { it !in knownChipIds }
            }
        selectedChipId =
            when {
                newestChipId != null -> newestChipId
                selectedChipId in currentChipIds -> selectedChipId
                else ->
                    shownBefore.lastOrNull { it in currentChipIds } ?: currentChipIds.firstOrNull()
            }
        knownChipIds = currentChipIds
    }

    LaunchedEffect(selectedChipId, knownChipIds) {
        shownBefore =
            shownBefore.filter { it != selectedChipId && it in knownChipIds } +
                listOfNotNull(selectedChipId)
    }

    val selectedIndex = chips.indexOfFirst { it.chipId == selectedChipId }.coerceAtLeast(0)
    val selectedChip = chips.getOrNull(selectedIndex)
    val secondaryChip =
        if (chips.size >= 2 && sideEdge == null) {
            shownBefore
                .lastOrNull { id -> id != selectedChip?.chipId && chips.any { it.chipId == id } }
                ?.let { id -> chips.first { it.chipId == id } }
                ?: chips[(selectedIndex + 1) % chips.size]
        } else {
            null
        }
    // Keeps what the bubble showed while it fades away.
    var bubbleChip by remember { mutableStateOf<PopupChipModel.Shown?>(null) }
    if (secondaryChip != null) bubbleChip = secondaryChip
    val shownChip = chips.firstOrNull { it.isPopupShown }
    val hasNotifAlert by islandActions.hasNotificationAlert.collectAsStateWithLifecycle()
    val stackChips = remember(chips) { islandCardStack(chips) }
    // Chosen when the popup opens and kept until it closes, so dismissing cards never swaps
    // the stack for the single-card popup while it is open.
    var stacked by remember { mutableStateOf(false) }

    // Apple iPhone Dynamic Island mutual exclusion: incoming notification smoothly yields
    // the expanded live-activity popup so the two windows never stack on top of each other.
    LaunchedEffect(hasNotifAlert) {
        if (hasNotifAlert && shownChip != null) {
            shownChip.hidePopup()
        }
    }

    LaunchedEffect(shownChip) {
        if (shownChip != null) {
            islandActions.dismissNotificationAlert()
            if (popupAnchorChip == null) {
                stacked =
                    stackChips.size >= ISLAND_STACK_MIN_CARDS &&
                        stackChips.any { it.chipId == shownChip.chipId }
            } else if (popupAnchorChip?.chipId != shownChip.chipId) {
                // Something else took over, such as a call that rings.
                popupQuick = false
            }
            selectedChipId = shownChip.chipId
            popupAnchorChip = shownChip
            popupVisible = true
        } else if (popupAnchorChip != null) {
            popupVisible = false
            delay(ISLAND_POPUP_CLOSE_MS)
            popupAnchorChip = null
            popupQuick = false
            stacked = false
        }
    }

    LaunchedEffect(chips) {
        onMediaControlPopupVisibilityChanged(
            chips.any { it.chipId == PopupChipId.MediaControl && it.isPopupShown }
        )
    }

    fun selectRelative(direction: Int) {
        if (chips.size <= 1) return
        val newIndex = (selectedIndex + direction).mod(chips.size)
        val newChip = chips[newIndex]
        selectedChipId = newChip.chipId
        if (popupVisible) {
            newChip.showPopup()
        }
    }

    val theme = rememberObservedIslandTheme()
    val pillSize = rememberIslandPillSize(ink = theme == DynamicIslandTheme.INK)
    val cutoutCenterX = if (sideEdge == null) cutoutSpec.cutoutCenterX else null
    CompositionLocalProvider(LocalIslandTheme provides theme) {
    Box(
        modifier =
            modifier
                .padding(horizontal = if (sideEdge != null) 0.dp else 4.dp)
                .then(
                    if (cutoutCenterX != null) {
                        // The status bar's centred area has uneven side paddings, so its centre is
                        // not the screen's. Line the main pill up with the camera from where it
                        // actually lands, making up for the bubble on its end.
                        Modifier.onPlaced { naturalCenterX = it.boundsInWindow().center.x }
                            .graphicsLayer {
                                val natural = naturalCenterX
                                val base =
                                    if (natural.isNaN() || natural == 0f) 0f
                                    else cutoutCenterX - natural
                                translationX = base + bubbleShiftPx.floatValue
                            }
                    } else {
                        Modifier.offset(x = cutoutSpec.horizontalOffset)
                    }
                )
                .offset(y = cutoutSpec.verticalOffset)
                .onGloballyPositioned { coordinates ->
                    if (selectedChip == null) {
                        onIslandBoundsChanged(android.graphics.Rect())
                    } else {
                        val bounds = coordinates.boundsInWindow()
                        onIslandBoundsChanged(
                            android.graphics.Rect(
                                bounds.left.toInt(),
                                bounds.top.toInt(),
                                bounds.right.toInt(),
                                bounds.bottom.toInt(),
                            )
                        )
                    }
                }
                // Docked to a side camera: turn the whole pill with its edge. The reported bounds
                // above are of the turned pill.
                .rotatedLayout(sideEdge?.quarterTurns ?: 0),
        contentAlignment = Alignment.Center,
    ) {
        if (selectedChip == null) return@Box

        IslandWithBubble(shiftPx = bubbleShiftPx) {
        AnimatedContent(
            targetState = selectedChip.chipId,
            transitionSpec = {
                if (targetState == initialState) {
                    fadeIn(animationSpec = tween(150)) togetherWith
                        fadeOut(animationSpec = tween(150))
                } else {
                    val slideDirection =
                        if (
                            chips.indexOfFirst { it.chipId == targetState } >
                                chips.indexOfFirst { it.chipId == initialState }
                        ) {
                            1
                        } else {
                            -1
                        }
                    (slideInHorizontally(
                        animationSpec = tween(220),
                        initialOffsetX = { fullWidth -> slideDirection * fullWidth / 2 },
                    ) + fadeIn(animationSpec = tween(180))) togetherWith
                        (slideOutHorizontally(
                            animationSpec = tween(200),
                            targetOffsetX = { fullWidth -> -slideDirection * fullWidth / 3 },
                        ) + fadeOut(animationSpec = tween(140)))
                }
            },
            label = "dynamic_island_chip",
        ) { chipId ->
            val chip = chips.firstOrNull { it.chipId == chipId } ?: return@AnimatedContent
            // The gesture handlers below keep running across recompositions, so they read the
            // latest chip and pager state instead of what they were created with.
            val currentChip by rememberUpdatedState(chip)
            val currentSelectRelative by rememberUpdatedState { direction: Int ->
                selectRelative(direction)
            }
            var horizontalDragPx by remember(chipId, chips.size) { mutableFloatStateOf(0f) }
            val thresholdPx = with(LocalDensity.current) { 36.dp.toPx() }

            val activity = islandActivityForChip(chip, islandActions)
            // The popup grows out of the pill and shrinks back into it, so only one of them shows.
            val isCovered = popupVisible && popupAnchorChip?.chipId == chipId
            val pillAlpha by
                animateFloatAsState(
                    targetValue = if (isCovered) 0f else 1f,
                    animationSpec =
                        if (isCovered) tween(durationMillis = 80, delayMillis = 60)
                        else tween(durationMillis = 80, delayMillis = 130),
                    label = "island_pill_alpha",
                )

            ProvideDynamicIslandPillTurns(sideEdge?.quarterTurns ?: 0) {
                StatusBarDynamicIslandChip(
                    activity = activity,
                    size = pillSize,
                    cutoutSpec = cutoutSpec,
                    hasCamera = cutoutSpec.cutoutCenterX != null || sideEdge != null,
                    modifier =
                        Modifier.onGloballyPositioned { coordinates ->
                                chipBoundsInScreen = coordinates.boundsInScreen(islandView)
                            }
                            .graphicsLayer { alpha = pillAlpha }
                            .swipeUpToHide(chip.chipId, thresholdPx) { currentChip.hide() }
                            .pointerInput(chips.size, chip.chipId) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        when {
                                            chips.size <= 1 && abs(horizontalDragPx) >= thresholdPx ->
                                                currentChip.hide()
                                            horizontalDragPx <= -thresholdPx ->
                                                currentSelectRelative(1)
                                            horizontalDragPx >= thresholdPx ->
                                                currentSelectRelative(-1)
                                        }
                                        horizontalDragPx = 0f
                                    },
                                    onDragCancel = { horizontalDragPx = 0f },
                                    onHorizontalDrag = { change, dragAmount ->
                                        horizontalDragPx += dragAmount
                                        if (chips.size > 1 && abs(horizontalDragPx) > 8f) {
                                            change.consume()
                                        }
                                    },
                                )
                            },
                    onTap = {
                        popupQuick = false
                        if (chip.isPopupShown) chip.hidePopup() else chip.showPopup()
                    },
                    onLongPress = {
                        popupQuick = sideEdge == null && activity.buttons.isNotEmpty()
                        chip.showPopup()
                    },
                )
            }
        }

        AnimatedVisibility(
            visible = secondaryChip != null && !popupVisible,
            enter =
                fadeIn(tween(150)) +
                    scaleIn(
                        initialScale = 0.6f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                    ),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.6f, animationSpec = tween(140)),
        ) {
            bubbleChip?.let { second ->
                StatusBarDynamicIslandBubble(
                    activity = islandActivityForChip(second, islandActions),
                    height = pillSize.height,
                    onTap = { selectedChipId = second.chipId },
                )
            }
        }
        }

        popupAnchorChip?.let { anchoredChip ->
            StatusBarPopup(
                viewModel = anchoredChip,
                isVisible = popupVisible,
                islandActions = islandActions,
                chipBoundsInScreen = chipBoundsInScreen,
                sideEdge = sideEdge,
                cameraCenterY = if (sideEdge == null) cutoutSpec.cutoutCenterY else null,
                cameraGap = cutoutSpec.embeddedGapWidth,
                pillHeight = pillSize.height,
                isQuick = popupQuick,
                onExpand = { popupQuick = false },
                stackedChips = if (stacked) stackChips else null,
            )
        }
    }
    }
}

/**
 * The pill with a bubble hanging on its end. [shiftPx] gets the distance from the middle of the two
 * to the middle of the pill, which has to stay on the camera.
 */
@Composable
private fun IslandWithBubble(shiftPx: MutableFloatState, content: @Composable () -> Unit) {
    Layout(content = content) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val bubble = measurables.getOrNull(1)?.measure(loose)
        val taken = bubble?.width?.takeIf { it > 0 }?.let { it + BubbleGap.roundToPx() } ?: 0
        val pill =
            measurables
                .first()
                .measure(
                    if (loose.hasBoundedWidth) {
                        loose.copy(maxWidth = (loose.maxWidth - taken).coerceAtLeast(0))
                    } else {
                        loose
                    }
                )
        val height = maxOf(pill.height, bubble?.height ?: 0)
        shiftPx.floatValue = taken / 2f
        layout(pill.width + taken, height) {
            pill.place(0, (height - pill.height) / 2)
            bubble?.place(pill.width + taken - bubble.width, (height - bubble.height) / 2)
        }
    }
}

private val BubbleGap = 8.dp

/** Hides the island on a swipe up; a pull down is left to the shade. */
private fun Modifier.swipeUpToHide(key: Any, slopPx: Float, onHide: () -> Unit): Modifier =
    pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var change = down
            while (change.pressed) {
                change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                val delta = change.position - down.position
                if (-delta.y >= slopPx && -delta.y > abs(delta.x)) {
                    change.consume()
                    onHide()
                    break
                }
            }
        }
    }
