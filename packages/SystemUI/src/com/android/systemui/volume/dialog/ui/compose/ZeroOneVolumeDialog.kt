/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.volume.dialog.ui.compose

import android.app.Dialog
import android.content.Context
import android.media.AudioManager
import android.view.HapticFeedbackConstants
import android.view.View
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessAlarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.theme.PlatformTheme
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.settingslib.volume.shared.model.RingerMode
import com.android.systemui.common.ui.view.BackgroundBlurAlphaSync
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.plugins.VolumeDialogController
import com.android.systemui.res.R
import com.android.systemui.statusbar.SurfaceBlurSettings
import com.android.systemui.volume.dialog.appvolume.domain.VolumeDialogAppVolumeButtonInteractor
import com.android.systemui.volume.dialog.captions.domain.VolumeDialogCaptionsButtonInteractor
import com.android.systemui.volume.dialog.dagger.scope.VolumeDialogScope
import com.android.systemui.volume.dialog.domain.interactor.VolumeDialogStateInteractor
import com.android.systemui.volume.dialog.domain.interactor.VolumeDialogVisibilityInteractor
import com.android.systemui.volume.dialog.ringer.domain.VolumeDialogRingerInteractor
import com.android.systemui.volume.dialog.settings.domain.VolumeDialogSettingsButtonInteractor
import com.android.systemui.volume.dialog.shared.model.VolumeDialogStateModel
import com.android.systemui.volume.dialog.shared.model.VolumeDialogVisibilityModel
import com.android.systemui.window.domain.interactor.WindowRootViewBlurInteractor
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

const val ZEROONE_VOLUME_PANEL_STYLE_KEY = "zeroone_volume_panel_style"

enum class ZeroOneVolumePanelStyle(val id: Int, val centerWhenExpanded: Boolean) {
    STOCK(0, false),
    EXPANDABLE(1, false),
    ONE_UI(2, true),
    MY_UI(3, true),
    COLOR_OS(4, false),
    HYPER_OS(5, false);

    companion object {
        fun fromId(id: Int): ZeroOneVolumePanelStyle =
            entries.firstOrNull { it.id == id } ?: STOCK
    }
}

private data class StreamSliderItem(
    val stream: Int,
    val label: String,
    val level: Int,
    val min: Int,
    val max: Int,
    val muted: Boolean,
    val isRing: Boolean = false,
)

@VolumeDialogScope
class ZeroOneVolumeDialogViewBinder
@Inject
constructor(
    @Application private val context: Context,
    @Background private val backgroundContext: CoroutineContext,
    private val stateInteractor: VolumeDialogStateInteractor,
    private val visibilityInteractor: VolumeDialogVisibilityInteractor,
    private val controller: VolumeDialogController,
    private val settingsInteractor: VolumeDialogSettingsButtonInteractor,
    private val captionsInteractor: VolumeDialogCaptionsButtonInteractor,
    private val appVolumeInteractor: VolumeDialogAppVolumeButtonInteractor,
    private val ringerInteractor: VolumeDialogRingerInteractor,
    private val blurInteractor: WindowRootViewBlurInteractor,
) {
    private val audioManager: AudioManager by lazy {
        context.getSystemService(AudioManager::class.java)
    }

    fun CoroutineScope.bind(
        dialog: Dialog,
        root: ComposeView,
        style: ZeroOneVolumePanelStyle,
        isOnLeftFlow: StateFlow<Boolean>,
        onTouchableBoundsChanged: (left: Int, top: Int, right: Int, bottom: Int) -> Unit,
    ) {
        val visibleFlow = MutableStateFlow(false)
        val expandedFlow = MutableStateFlow(false)

        // Volume changes from the sliders are applied one at a time, in the order they were made,
        // like the stock slider's single collector. A coroutine per change on the multi-threaded
        // background pool let a fast drag reach AudioService out of order (2, 0, 1), so the
        // stream stayed audible with the slider at the bottom.
        val volumeRequests = Channel<Pair<Int, Int>>(Channel.UNLIMITED)
        launch(backgroundContext) {
            for ((stream, level) in volumeRequests) {
                controller.setStreamVolume(stream, level, true)
                controller.setActiveStream(stream, true)
            }
        }

        visibilityInteractor.dialogVisibility
            .onEach { model ->
                when (model) {
                    is VolumeDialogVisibilityModel.Visible -> {
                        visibleFlow.value = true
                    }
                    is VolumeDialogVisibilityModel.Dismissed -> {
                        visibleFlow.value = false
                        delay(190L)
                        dialog.dismiss()
                    }
                    is VolumeDialogVisibilityModel.Invisible -> Unit
                }
            }
            .launchIn(this)

        root.setContent {
            PlatformTheme {
                val visible by visibleFlow.collectAsStateWithLifecycle()
                val expanded by expandedFlow.collectAsStateWithLifecycle()
                val onLeft by isOnLeftFlow.collectAsStateWithLifecycle()
                val dialogState by stateInteractor.volumeDialogState.collectAsStateWithLifecycle(
                    initialValue = VolumeDialogStateModel()
                )
                val blurSupported by blurInteractor.isBlurCurrentlySupported.collectAsStateWithLifecycle()
                val captionsVisible by captionsInteractor.isVisible.collectAsStateWithLifecycle()
                val captionsEnabled by captionsInteractor.isEnabled.collectAsStateWithLifecycle()
                val settingsVisible by settingsInteractor.isVisible.collectAsStateWithLifecycle()
                val appVolumeVisible by appVolumeInteractor.isVisible.collectAsStateWithLifecycle()

                LaunchedEffect(expanded) {
                    visibilityInteractor.resetDismissTimeout()
                }

                val toggleExpand: (Boolean) -> Unit = { target ->
                    expandedFlow.value = target
                    visibilityInteractor.resetDismissTimeout()
                }

                val onSetVolume: (Int, Int) -> Unit = { stream, level ->
                    visibilityInteractor.resetDismissTimeout()
                    volumeRequests.trySend(stream to level)
                }

                val onCycleRinger: () -> Unit = {
                    visibilityInteractor.resetDismissTimeout()
                    val current = dialogState.ringerModeInternal
                    val hasVibrator = controller.hasVibrator()
                    val next = when (current) {
                        AudioManager.RINGER_MODE_NORMAL ->
                            if (hasVibrator) AudioManager.RINGER_MODE_VIBRATE
                            else AudioManager.RINGER_MODE_SILENT
                        AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                        else -> AudioManager.RINGER_MODE_NORMAL
                    }
                    ringerInteractor.setRingerMode(RingerMode(next))
                    ringerInteractor.scheduleTouchFeedback()
                }

                ZeroOneVolumeDialogContent(
                    style = style,
                    visible = visible,
                    expanded = expanded,
                    onLeft = onLeft,
                    blurSupported = blurSupported,
                    dialogState = dialogState,
                    audioManager = audioManager,
                    captionsVisible = captionsVisible,
                    captionsEnabled = captionsEnabled,
                    settingsVisible = settingsVisible,
                    appVolumeVisible = appVolumeVisible,
                    onToggleExpand = toggleExpand,
                    onSetVolume = onSetVolume,
                    onCycleRinger = onCycleRinger,
                    onToggleCaptions = {
                        visibilityInteractor.resetDismissTimeout()
                        captionsInteractor.onButtonClicked()
                    },
                    onOpenSettings = { settingsInteractor.onButtonClicked() },
                    onOpenAppVolume = { appVolumeInteractor.onButtonClicked() },
                    onUserTouch = { visibilityInteractor.resetDismissTimeout() },
                    onTouchableBoundsChanged = onTouchableBoundsChanged,
                )
            }
        }
    }
}

@Composable
private fun ZeroOneVolumeDialogContent(
    style: ZeroOneVolumePanelStyle,
    visible: Boolean,
    expanded: Boolean,
    onLeft: Boolean,
    blurSupported: Boolean,
    dialogState: VolumeDialogStateModel,
    audioManager: AudioManager,
    captionsVisible: Boolean,
    captionsEnabled: Boolean,
    settingsVisible: Boolean,
    appVolumeVisible: Boolean,
    onToggleExpand: (Boolean) -> Unit,
    onSetVolume: (stream: Int, level: Int) -> Unit,
    onCycleRinger: () -> Unit,
    onToggleCaptions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAppVolume: () -> Unit,
    onUserTouch: () -> Unit,
    onTouchableBoundsChanged: (left: Int, top: Int, right: Int, bottom: Int) -> Unit,
) {
    val activeStream = when {
        dialogState.activeStream != VolumeDialogStateModel.NO_ACTIVE_STREAM -> dialogState.activeStream
        else -> AudioManager.STREAM_MUSIC
    }

    val activeItem = remember(dialogState, activeStream) {
        buildStreamItem(activeStream, dialogState, audioManager)
    }

    // Order matches Screenshot 1 (One UI): Call, Alarm, Ring, Media (rightmost = thumb-reachable Media)
    val expandedStreams = remember(dialogState, activeStream, onLeft) {
        val baseOrder = if (onLeft) {
            listOf(
                AudioManager.STREAM_MUSIC,
                AudioManager.STREAM_RING,
                AudioManager.STREAM_ALARM,
                AudioManager.STREAM_VOICE_CALL,
            )
        } else {
            listOf(
                AudioManager.STREAM_VOICE_CALL,
                AudioManager.STREAM_ALARM,
                AudioManager.STREAM_RING,
                AudioManager.STREAM_MUSIC,
            )
        }
        baseOrder.map { buildStreamItem(it, dialogState, audioManager) }
    }

    val sideAlignment = if (onLeft) Alignment.CenterStart else Alignment.CenterEnd
    val expandedAlignment = if (style.centerWhenExpanded) Alignment.Center else sideAlignment
    val sidePaddingStart = if (onLeft) 14.dp else 12.dp
    val sidePaddingEnd = if (onLeft) 12.dp else 14.dp
    val edgeOrigin = TransformOrigin(if (onLeft) 0f else 1f, 0.5f)
    val centeredOrigin = TransformOrigin(if (onLeft) 0.22f else 0.78f, 0.5f)

    // Render collapsed pill and expanded panel as independent full-size GPU-animated layers inside
    // a fixed MATCH_PARENT window. Neither view is ever width-squished by SizeTransform and
    // expanding/collapsing triggers zero WindowManager relayouts during the animation.
    Box(modifier = Modifier.fillMaxSize()) {
        // Layer 1: Collapsed side pill
        AnimatedVisibility(
            visible = visible && !expanded,
            modifier = Modifier
                .align(sideAlignment)
                .padding(
                    start = sidePaddingStart,
                    end = sidePaddingEnd,
                    top = 12.dp,
                    bottom = 12.dp,
                )
                .onGloballyPositioned { coords ->
                    if (!expanded && coords.size.width > 0 && coords.size.height > 0) {
                        val pos = coords.positionInWindow()
                        onTouchableBoundsChanged(
                            pos.x.roundToInt(),
                            pos.y.roundToInt(),
                            (pos.x + coords.size.width).roundToInt(),
                            (pos.y + coords.size.height).roundToInt(),
                        )
                    }
                },
            enter = fadeIn(tween(130)) +
                slideInHorizontally(
                    initialOffsetX = { if (onLeft) -it / 3 else it / 3 },
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 500f),
                ) +
                scaleIn(
                    initialScale = 0.90f,
                    transformOrigin = edgeOrigin,
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 500f),
                ),
            exit = fadeOut(tween(90)) +
                scaleOut(
                    targetScale = 0.90f,
                    transformOrigin = edgeOrigin,
                    animationSpec = tween(105),
                ),
        ) {
            when (style) {
                ZeroOneVolumePanelStyle.ONE_UI -> OneUiCollapsedPill(
                    item = activeItem,
                    ringerMode = dialogState.ringerModeInternal,
                    blurSupported = blurSupported,
                    onExpand = { onToggleExpand(true) },
                    onSetVolume = onSetVolume,
                    onIconTap = {
                        if (activeItem.isRing) onCycleRinger()
                        else onSetVolume(
                            activeItem.stream,
                            if (activeItem.level > activeItem.min) activeItem.min
                            else (activeItem.max / 2).coerceAtLeast(1),
                        )
                    },
                    onUserTouch = onUserTouch,
                )

                ZeroOneVolumePanelStyle.MY_UI -> MyUiCollapsedPill(
                    item = activeItem,
                    ringerMode = dialogState.ringerModeInternal,
                    blurSupported = blurSupported,
                    onExpand = { onToggleExpand(true) },
                    onSetVolume = onSetVolume,
                    onCycleRinger = onCycleRinger,
                    onUserTouch = onUserTouch,
                )

                ZeroOneVolumePanelStyle.COLOR_OS -> ColorOsCollapsedPill(
                    item = activeItem,
                    ringerMode = dialogState.ringerModeInternal,
                    blurSupported = blurSupported,
                    onExpand = { onToggleExpand(true) },
                    onSetVolume = onSetVolume,
                    onCycleRinger = onCycleRinger,
                    onUserTouch = onUserTouch,
                )

                ZeroOneVolumePanelStyle.HYPER_OS -> HyperOsCollapsedPill(
                    item = activeItem,
                    ringerMode = dialogState.ringerModeInternal,
                    blurSupported = blurSupported,
                    onExpand = { onToggleExpand(true) },
                    onSetVolume = onSetVolume,
                    onCycleRinger = onCycleRinger,
                    onUserTouch = onUserTouch,
                )

                else -> ExpandableCollapsedPill(
                    item = activeItem,
                    ringerMode = dialogState.ringerModeInternal,
                    blurSupported = blurSupported,
                    onExpand = { onToggleExpand(true) },
                    onSetVolume = onSetVolume,
                    onCycleRinger = onCycleRinger,
                    onUserTouch = onUserTouch,
                )
            }
        }

        // Layer 2: Full-width expanded multi-stream panel
        val expandedEnter = if (style.centerWhenExpanded) {
            fadeIn(tween(150)) +
                slideInHorizontally(
                    initialOffsetX = { if (onLeft) -it / 5 else it / 5 },
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 460f),
                ) +
                scaleIn(
                    initialScale = 0.86f,
                    transformOrigin = centeredOrigin,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 460f),
                )
        } else {
            fadeIn(tween(140)) +
                scaleIn(
                    initialScale = 0.84f,
                    transformOrigin = edgeOrigin,
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 480f),
                )
        }
        val expandedExit = if (style.centerWhenExpanded) {
            fadeOut(tween(115)) +
                slideOutHorizontally(
                    targetOffsetX = { if (onLeft) -it / 6 else it / 6 },
                    animationSpec = tween(125),
                ) +
                scaleOut(
                    targetScale = 0.88f,
                    transformOrigin = centeredOrigin,
                    animationSpec = tween(125),
                )
        } else {
            fadeOut(tween(110)) +
                scaleOut(
                    targetScale = 0.86f,
                    transformOrigin = edgeOrigin,
                    animationSpec = tween(125),
                )
        }

        AnimatedVisibility(
            visible = visible && expanded,
            modifier = Modifier
                .align(expandedAlignment)
                .padding(
                    start = if (style.centerWhenExpanded) 16.dp else sidePaddingStart,
                    end = if (style.centerWhenExpanded) 16.dp else sidePaddingEnd,
                    top = 12.dp,
                    bottom = 12.dp,
                )
                .onGloballyPositioned { coords ->
                    if (expanded && coords.size.width > 0 && coords.size.height > 0) {
                        val pos = coords.positionInWindow()
                        onTouchableBoundsChanged(
                            pos.x.roundToInt(),
                            pos.y.roundToInt(),
                            (pos.x + coords.size.width).roundToInt(),
                            (pos.y + coords.size.height).roundToInt(),
                        )
                    }
                },
            enter = expandedEnter,
            exit = expandedExit,
        ) {
            when (style) {
                ZeroOneVolumePanelStyle.ONE_UI -> OneUiExpandedPanel(
                    streams = expandedStreams,
                    ringerMode = dialogState.ringerModeInternal,
                    blurSupported = blurSupported,
                    captionsVisible = captionsVisible,
                    captionsEnabled = captionsEnabled,
                    settingsVisible = settingsVisible,
                    appVolumeVisible = appVolumeVisible,
                    onCollapse = { onToggleExpand(false) },
                    onSetVolume = onSetVolume,
                    onCycleRinger = onCycleRinger,
                    onToggleCaptions = onToggleCaptions,
                    onOpenSettings = onOpenSettings,
                    onOpenAppVolume = onOpenAppVolume,
                    onUserTouch = onUserTouch,
                )

                ZeroOneVolumePanelStyle.MY_UI -> MyUiExpandedPanel(
                    streams = expandedStreams,
                    ringerMode = dialogState.ringerModeInternal,
                    blurSupported = blurSupported,
                    captionsVisible = captionsVisible,
                    captionsEnabled = captionsEnabled,
                    settingsVisible = settingsVisible,
                    onCollapse = { onToggleExpand(false) },
                    onSetVolume = onSetVolume,
                    onCycleRinger = onCycleRinger,
                    onToggleCaptions = onToggleCaptions,
                    onOpenSettings = onOpenSettings,
                    onUserTouch = onUserTouch,
                )

                ZeroOneVolumePanelStyle.COLOR_OS -> ColorOsExpandedPanel(
                    streams = expandedStreams,
                    ringerMode = dialogState.ringerModeInternal,
                    blurSupported = blurSupported,
                    settingsVisible = settingsVisible,
                    onCollapse = { onToggleExpand(false) },
                    onSetVolume = onSetVolume,
                    onCycleRinger = onCycleRinger,
                    onOpenSettings = onOpenSettings,
                    onUserTouch = onUserTouch,
                )

                ZeroOneVolumePanelStyle.HYPER_OS -> HyperOsExpandedPanel(
                    streams = expandedStreams,
                    ringerMode = dialogState.ringerModeInternal,
                    blurSupported = blurSupported,
                    captionsVisible = captionsVisible,
                    captionsEnabled = captionsEnabled,
                    settingsVisible = settingsVisible,
                    onCollapse = { onToggleExpand(false) },
                    onSetVolume = onSetVolume,
                    onCycleRinger = onCycleRinger,
                    onToggleCaptions = onToggleCaptions,
                    onOpenSettings = onOpenSettings,
                    onUserTouch = onUserTouch,
                )

                else -> ExpandableSidePanel(
                    streams = expandedStreams,
                    ringerMode = dialogState.ringerModeInternal,
                    blurSupported = blurSupported,
                    settingsVisible = settingsVisible,
                    onCollapse = { onToggleExpand(false) },
                    onSetVolume = onSetVolume,
                    onCycleRinger = onCycleRinger,
                    onOpenSettings = onOpenSettings,
                    onUserTouch = onUserTouch,
                )
            }
        }
    }
}

// =============================================================================
// 1. ONE UI STYLE (Matches Screenshots 1 & 2)
// =============================================================================

@Composable
private fun OneUiCollapsedPill(
    item: StreamSliderItem,
    ringerMode: Int,
    blurSupported: Boolean,
    onExpand: () -> Unit,
    onSetVolume: (Int, Int) -> Unit,
    onIconTap: () -> Unit,
    onUserTouch: () -> Unit,
) {
    val isDark = isSystemInDarkTheme()
    val corner = 27.dp
    val shape = RoundedCornerShape(corner)
    val blurFill = if (isDark) Color(0x8A565A66) else Color(0xA6DFE3EC)
    val fallbackFill = if (isDark) Color(0xE8323640) else Color(0xF2E6E9F0)
    val activeFill = Color(0xFFF6F8FC)
    val iconOnActive = Color(0xFF141720)
    val dotsColor = if (isDark) Color(0xFF181B24) else Color(0xFF1E222D)

    Box(
        modifier = Modifier
            .width(54.dp)
            .height(236.dp)
            .shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .volumeFrostedBlur(shape, corner, blurFill, fallbackFill, blurSupported),
    ) {
        VerticalPillSlider(
            item = item,
            ringerMode = ringerMode,
            trackColor = Color.Transparent,
            fillColor = activeFill,
            iconColor = iconOnActive,
            cornerRadius = corner,
            topInsetForExpand = 36.dp,
            onSetVolume = onSetVolume,
            onIconTap = onIconTap,
            onUserTouch = onUserTouch,
            percentageColor = if (isDark) Color.White else Color(0xFF141720),
            modifier = Modifier.fillMaxSize(),
        )
        // Top "..." expand button
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(38.dp)
                .clickable(onClick = onExpand),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = "Expand volume",
                tint = dotsColor,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun OneUiExpandedPanel(
    streams: List<StreamSliderItem>,
    ringerMode: Int,
    blurSupported: Boolean,
    captionsVisible: Boolean,
    captionsEnabled: Boolean,
    settingsVisible: Boolean,
    appVolumeVisible: Boolean,
    onCollapse: () -> Unit,
    onSetVolume: (Int, Int) -> Unit,
    onCycleRinger: () -> Unit,
    onToggleCaptions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAppVolume: () -> Unit,
    onUserTouch: () -> Unit,
) {
    val isDark = isSystemInDarkTheme()
    val corner = 28.dp
    val shape = RoundedCornerShape(corner)
    val blurFill = if (isDark) Color(0x94707582) else Color(0xB8E6EAF2)
    val fallbackFill = if (isDark) Color(0xEB2F333E) else Color(0xF5ECEFF5)
    val headerFg = if (isDark) Color(0xFF141720) else Color(0xFF141720)
    val labelFg = if (isDark) Color(0xCC161922) else Color(0xB8161922)
    val trackTint = if (isDark) Color(0x4D2A2E38) else Color(0x3D6A7080)
    val fillTint = Color(0xFFF6F8FC)

    Column(
        modifier = Modifier
            .width(316.dp)
            .shadow(22.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .volumeFrostedBlur(shape, corner, blurFill, fallbackFill, blurSupported)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header: ^  [LiveCaption]   Volume   [AppVol] [Settings]
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.align(Alignment.CenterStart),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onCollapse),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "Collapse",
                        tint = headerFg,
                        modifier = Modifier.size(22.dp),
                    )
                }
                if (captionsVisible) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleCaptions),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (captionsEnabled) {
                                Icons.Rounded.ClosedCaption
                            } else {
                                Icons.Rounded.ClosedCaptionDisabled
                            },
                            contentDescription = "Live Caption",
                            tint = headerFg,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Text(
                text = "Volume",
                color = headerFg,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.Center),
            )

            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (appVolumeVisible) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenAppVolume),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Apps,
                            contentDescription = "App volume",
                            tint = headerFg,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (settingsVisible) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenSettings),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Volume settings",
                            tint = headerFg,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // 4 Tall Vertical Pill Sliders (Call, Alarm, Ring, Media)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.Bottom,
        ) {
            streams.forEach { item ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VerticalPillSlider(
                        item = item,
                        ringerMode = ringerMode,
                        trackColor = trackTint,
                        fillColor = fillTint,
                        iconColor = Color(0xFF141720),
                        cornerRadius = 26.dp,
                        topInsetForExpand = 0.dp,
                        onSetVolume = onSetVolume,
                        onIconTap = {
                            if (item.isRing) onCycleRinger()
                        },
                        onUserTouch = onUserTouch,
                        percentageColor = if (isDark) Color.White else Color(0xFF141720),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(192.dp),
                    )
                    Text(
                        text = item.label,
                        color = labelFg,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// =============================================================================
// 2. EXPANDABLE SIDE PANEL (Card #2 in Screenshot 2)
// =============================================================================

@Composable
private fun ExpandableCollapsedPill(
    item: StreamSliderItem,
    ringerMode: Int,
    blurSupported: Boolean,
    onExpand: () -> Unit,
    onSetVolume: (Int, Int) -> Unit,
    onCycleRinger: () -> Unit,
    onUserTouch: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = isSystemInDarkTheme()
    val corner = 26.dp
    val shape = RoundedCornerShape(corner)
    val blurFill = if (isDark) Color(0xB8181C26) else Color(0xCCF4F6FA)
    val fallbackFill = if (isDark) Color(0xEE181C26) else Color(0xF5F4F6FA)
    val onBg = if (isDark) Color.White else Color(0xFF141720)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(192.dp)
                .shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .volumeFrostedBlur(shape, corner, blurFill, fallbackFill, blurSupported),
        ) {
            VerticalPillSlider(
                item = item,
                ringerMode = ringerMode,
                trackColor = Color.Transparent,
                fillColor = scheme.primary,
                iconColor = scheme.onPrimary,
                cornerRadius = corner,
                topInsetForExpand = 0.dp,
                onSetVolume = onSetVolume,
                onIconTap = { if (item.isRing) onCycleRinger() },
                onUserTouch = onUserTouch,
                percentageColor = onBg,
                modifier = Modifier.fillMaxSize(),
            )
        }
        VolumeActionCircle(
            icon = Icons.Rounded.MoreHoriz,
            blurFill = blurFill,
            fallbackFill = fallbackFill,
            fg = onBg,
            blurSupported = blurSupported,
            onClick = onExpand,
        )
    }
}

@Composable
private fun ExpandableSidePanel(
    streams: List<StreamSliderItem>,
    ringerMode: Int,
    blurSupported: Boolean,
    settingsVisible: Boolean,
    onCollapse: () -> Unit,
    onSetVolume: (Int, Int) -> Unit,
    onCycleRinger: () -> Unit,
    onOpenSettings: () -> Unit,
    onUserTouch: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = isSystemInDarkTheme()
    val corner = 26.dp
    val shape = RoundedCornerShape(corner)
    val blurFill = if (isDark) Color(0xBD181C26) else Color(0xCCF4F6FA)
    val fallbackFill = if (isDark) Color(0xF0181C26) else Color(0xF5F4F6FA)
    val trackTint = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
    val onBg = if (isDark) Color.White else Color(0xFF141720)

    Column(
        modifier = Modifier
            .width(276.dp)
            .shadow(18.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .volumeFrostedBlur(shape, corner, blurFill, fallbackFill, blurSupported)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            streams.forEach { item ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VerticalPillSlider(
                        item = item,
                        ringerMode = ringerMode,
                        trackColor = trackTint,
                        fillColor = scheme.primary,
                        iconColor = scheme.onPrimary,
                        cornerRadius = 22.dp,
                        topInsetForExpand = 0.dp,
                        onSetVolume = onSetVolume,
                        onIconTap = { if (item.isRing) onCycleRinger() },
                        onUserTouch = onUserTouch,
                        percentageColor = onBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp),
                    )
                    Text(
                        text = item.label,
                        color = onBg.copy(alpha = 0.80f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallChipButton(Icons.Rounded.KeyboardArrowUp, onBg, trackTint, onCollapse)
            SmallChipButton(ringerIconFor(ringerMode), onBg, trackTint, onCycleRinger)
            if (settingsVisible) {
                SmallChipButton(Icons.Rounded.Tune, onBg, trackTint, onOpenSettings)
            }
        }
    }
}

// =============================================================================
// 3. MYUI PRECISION SLIM SLIDER STYLE (Card #4 in Screenshot 2)
// =============================================================================

@Composable
private fun MyUiCollapsedPill(
    item: StreamSliderItem,
    ringerMode: Int,
    blurSupported: Boolean,
    onExpand: () -> Unit,
    onSetVolume: (Int, Int) -> Unit,
    onCycleRinger: () -> Unit,
    onUserTouch: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val corner = 24.dp
    val shape = RoundedCornerShape(corner)
    val blurFill = Color(0xCC12151E)
    val fallbackFill = Color(0xF212151E)

    Column(
        modifier = Modifier
            .width(50.dp)
            .shadow(16.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .volumeFrostedBlur(shape, corner, blurFill, fallbackFill, blurSupported)
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onExpand),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = "Expand",
                tint = Color.White.copy(alpha = 0.80f),
                modifier = Modifier.size(18.dp),
            )
        }
        SlimKnobVerticalSlider(
            item = item,
            activeColor = accent,
            trackColor = Color.White.copy(alpha = 0.22f),
            thumbColor = Color.White,
            onSetVolume = onSetVolume,
            onUserTouch = onUserTouch,
            modifier = Modifier
                .width(36.dp)
                .height(148.dp),
        )
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable { if (item.isRing) onCycleRinger() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = streamIconFor(item, ringerMode),
                contentDescription = item.label,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun MyUiExpandedPanel(
    streams: List<StreamSliderItem>,
    ringerMode: Int,
    blurSupported: Boolean,
    captionsVisible: Boolean,
    captionsEnabled: Boolean,
    settingsVisible: Boolean,
    onCollapse: () -> Unit,
    onSetVolume: (Int, Int) -> Unit,
    onCycleRinger: () -> Unit,
    onToggleCaptions: () -> Unit,
    onOpenSettings: () -> Unit,
    onUserTouch: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val corner = 26.dp
    val shape = RoundedCornerShape(corner)
    val blurFill = Color(0xD412151E)
    val fallbackFill = Color(0xF512151E)

    Column(
        modifier = Modifier
            .width(296.dp)
            .shadow(22.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .volumeFrostedBlur(shape, corner, blurFill, fallbackFill, blurSupported)
            .border(1.dp, Color.White.copy(alpha = 0.11f), shape)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            streams.forEach { item ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = streamIconFor(item, ringerMode),
                        contentDescription = item.label,
                        tint = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { if (item.isRing) onCycleRinger() },
                    )
                    SlimKnobVerticalSlider(
                        item = item,
                        activeColor = accent,
                        trackColor = Color.White.copy(alpha = 0.22f),
                        thumbColor = Color.White,
                        onSetVolume = onSetVolume,
                        onUserTouch = onUserTouch,
                        modifier = Modifier
                            .width(42.dp)
                            .height(164.dp),
                    )
                    Text(
                        text = item.label,
                        color = Color.White.copy(alpha = 0.68f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Precision horizontal bottom bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallChipButton(Icons.Rounded.KeyboardArrowUp, Color.White, Color.Transparent, onCollapse)
            SmallChipButton(ringerIconFor(ringerMode), Color.White, Color.Transparent, onCycleRinger)
            if (captionsVisible) {
                SmallChipButton(
                    if (captionsEnabled) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled,
                    Color.White,
                    Color.Transparent,
                    onToggleCaptions,
                )
            }
            if (settingsVisible) {
                SmallChipButton(Icons.Rounded.Tune, Color.White, Color.Transparent, onOpenSettings)
            }
        }
    }
}

// =============================================================================
// 4. COLOROS ROUNDED-RECT + DETACHED CONTROLS (Card #5 in Screenshot 2)
// =============================================================================

@Composable
private fun ColorOsCollapsedPill(
    item: StreamSliderItem,
    ringerMode: Int,
    blurSupported: Boolean,
    onExpand: () -> Unit,
    onSetVolume: (Int, Int) -> Unit,
    onCycleRinger: () -> Unit,
    onUserTouch: () -> Unit,
) {
    val isDark = isSystemInDarkTheme()
    val corner = 18.dp
    val shape = RoundedCornerShape(corner)
    val blurFill = if (isDark) Color(0xA620242E) else Color(0xC8ECEFF6)
    val fallbackFill = if (isDark) Color(0xEE1F232C) else Color(0xF5ECEFF6)
    val onBg = if (isDark) Color.White else Color(0xFF141720)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .width(50.dp)
                .height(196.dp)
                .shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .volumeFrostedBlur(shape, corner, blurFill, fallbackFill, blurSupported),
        ) {
            VerticalPillSlider(
                item = item,
                ringerMode = ringerMode,
                trackColor = Color.Transparent,
                fillColor = Color(0xFFF7F9FC),
                iconColor = Color(0xFF141720),
                cornerRadius = corner,
                topInsetForExpand = 0.dp,
                onSetVolume = onSetVolume,
                onIconTap = { if (item.isRing) onCycleRinger() },
                onUserTouch = onUserTouch,
                percentageColor = onBg,
                modifier = Modifier.fillMaxSize(),
            )
        }
        VolumeActionCircle(
            icon = Icons.Rounded.MoreHoriz,
            blurFill = blurFill,
            fallbackFill = fallbackFill,
            fg = onBg,
            blurSupported = blurSupported,
            onClick = onExpand,
        )
    }
}

@Composable
private fun ColorOsExpandedPanel(
    streams: List<StreamSliderItem>,
    ringerMode: Int,
    blurSupported: Boolean,
    settingsVisible: Boolean,
    onCollapse: () -> Unit,
    onSetVolume: (Int, Int) -> Unit,
    onCycleRinger: () -> Unit,
    onOpenSettings: () -> Unit,
    onUserTouch: () -> Unit,
) {
    val isDark = isSystemInDarkTheme()
    val corner = 24.dp
    val shape = RoundedCornerShape(corner)
    val blurFill = if (isDark) Color(0xB020242E) else Color(0xCCF0F3F9)
    val fallbackFill = if (isDark) Color(0xF01F232C) else Color(0xF5F0F3F9)
    val trackTint = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.09f)
    val onBg = if (isDark) Color.White else Color(0xFF141720)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .width(272.dp)
                .shadow(18.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .volumeFrostedBlur(shape, corner, blurFill, fallbackFill, blurSupported)
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            streams.forEach { item ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VerticalPillSlider(
                        item = item,
                        ringerMode = ringerMode,
                        trackColor = trackTint,
                        fillColor = Color(0xFFF7F9FC),
                        iconColor = Color(0xFF141720),
                        cornerRadius = 16.dp,
                        topInsetForExpand = 0.dp,
                        onSetVolume = onSetVolume,
                        onIconTap = { if (item.isRing) onCycleRinger() },
                        onUserTouch = onUserTouch,
                        percentageColor = onBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp),
                    )
                    Text(
                        text = item.label,
                        color = onBg.copy(alpha = 0.78f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VolumeActionCircle(Icons.Rounded.KeyboardArrowUp, blurFill, fallbackFill, onBg, blurSupported, onCollapse)
            VolumeActionCircle(ringerIconFor(ringerMode), blurFill, fallbackFill, onBg, blurSupported, onCycleRinger)
            if (settingsVisible) {
                VolumeActionCircle(Icons.Rounded.Tune, blurFill, fallbackFill, onBg, blurSupported, onOpenSettings)
            }
        }
    }
}

// =============================================================================
// 5. HYPEROS 3 BORDERLESS SMOKED GLASS (Matches HyperOS QS & Folders)
// =============================================================================

@Composable
private fun HyperOsCollapsedPill(
    item: StreamSliderItem,
    ringerMode: Int,
    blurSupported: Boolean,
    onExpand: () -> Unit,
    onSetVolume: (Int, Int) -> Unit,
    onCycleRinger: () -> Unit,
    onUserTouch: () -> Unit,
) {
    val corner = 24.dp
    val shape = RoundedCornerShape(corner)
    val blurFill = Color(0x6E14161C)
    val fallbackFill = Color(0xE81C1E24)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .width(54.dp)
                .height(208.dp)
                .shadow(16.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .volumeFrostedBlur(shape, corner, blurFill, fallbackFill, blurSupported),
        ) {
            VerticalPillSlider(
                item = item,
                ringerMode = ringerMode,
                trackColor = Color.Transparent,
                fillColor = Color(0xF7FFFFFF),
                iconColor = hyperOsAccentFor(item.stream),
                cornerRadius = corner,
                topInsetForExpand = 0.dp,
                onSetVolume = onSetVolume,
                onIconTap = { if (item.isRing) onCycleRinger() },
                onUserTouch = onUserTouch,
                percentageColor = Color.White,
                percentageOnFillColor = Color(0xFF141720),
                modifier = Modifier.fillMaxSize(),
            )
        }
        VolumeActionCircle(
            icon = Icons.Rounded.MoreHoriz,
            blurFill = blurFill,
            fallbackFill = fallbackFill,
            fg = Color.White,
            blurSupported = blurSupported,
            onClick = onExpand,
        )
    }
}

@Composable
private fun HyperOsExpandedPanel(
    streams: List<StreamSliderItem>,
    ringerMode: Int,
    blurSupported: Boolean,
    captionsVisible: Boolean,
    captionsEnabled: Boolean,
    settingsVisible: Boolean,
    onCollapse: () -> Unit,
    onSetVolume: (Int, Int) -> Unit,
    onCycleRinger: () -> Unit,
    onToggleCaptions: () -> Unit,
    onOpenSettings: () -> Unit,
    onUserTouch: () -> Unit,
) {
    val corner = 28.dp
    val shape = RoundedCornerShape(corner)
    val blurFill = Color(0x7514161C)
    val fallbackFill = Color(0xEB1C1E24)
    val trackTint = Color.Black.copy(alpha = 0.24f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier
                .width(284.dp)
                .shadow(20.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .volumeFrostedBlur(shape, corner, blurFill, fallbackFill, blurSupported)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                streams.forEach { item ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VerticalPillSlider(
                            item = item,
                            ringerMode = ringerMode,
                            trackColor = trackTint,
                            fillColor = Color(0xF7FFFFFF),
                            iconColor = hyperOsAccentFor(item.stream),
                            cornerRadius = 22.dp,
                            topInsetForExpand = 0.dp,
                            onSetVolume = onSetVolume,
                            onIconTap = { if (item.isRing) onCycleRinger() },
                            onUserTouch = onUserTouch,
                            percentageColor = Color.White,
                            percentageOnFillColor = Color(0xFF141720),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(184.dp),
                        )
                        Text(
                            text = item.label,
                            color = Color.White.copy(alpha = 0.84f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VolumeActionCircle(Icons.Rounded.KeyboardArrowUp, blurFill, fallbackFill, Color.White, blurSupported, onCollapse)
            VolumeActionCircle(ringerIconFor(ringerMode), blurFill, fallbackFill, Color.White, blurSupported, onCycleRinger)
            if (captionsVisible) {
                VolumeActionCircle(
                    if (captionsEnabled) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled,
                    blurFill,
                    fallbackFill,
                    Color.White,
                    blurSupported,
                    onToggleCaptions,
                )
            }
            if (settingsVisible) {
                VolumeActionCircle(Icons.Rounded.Tune, blurFill, fallbackFill, Color.White, blurSupported, onOpenSettings)
            }
        }
    }
}

// =============================================================================
// SHARED INTERACTIVE SLIDERS, BUTTONS & LIVE BLUR MODIFIER
// =============================================================================

@Composable
private fun VerticalPillSlider(
    item: StreamSliderItem,
    ringerMode: Int,
    trackColor: Color,
    fillColor: Color,
    iconColor: Color,
    cornerRadius: Dp,
    topInsetForExpand: Dp,
    onSetVolume: (Int, Int) -> Unit,
    onIconTap: () -> Unit,
    onUserTouch: () -> Unit,
    percentageColor: Color,
    modifier: Modifier = Modifier,
    percentageOnFillColor: Color = iconColor,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val showPercentage = rememberVolumePercentageEnabled()
    val topInsetPx = with(density) { topInsetForExpand.toPx() }
    val range = (item.max - item.min).coerceAtLeast(1)
    val externalFraction = ((item.level - item.min).toFloat() / range.toFloat()).coerceIn(0f, 1f)

    var dragging by remember(item.stream) { mutableStateOf(false) }
    var dragFraction by remember(item.stream) { mutableFloatStateOf(externalFraction) }
    var lastSentLevel by remember(item.stream) { mutableIntStateOf(item.level) }
    var heightPx by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(externalFraction, dragging) {
        if (!dragging) {
            dragFraction = externalFraction
            lastSentLevel = item.level
        }
    }

    val animatedFraction by animateFloatAsState(
        targetValue = if (dragging) dragFraction else externalFraction,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 560f),
        label = "vol_pill_frac_${item.stream}",
    )

    val shape = RoundedCornerShape(cornerRadius)

    fun updateFromY(y: Float) {
        val usableH = (heightPx - topInsetPx).coerceAtLeast(1f)
        val frac = (1f - ((y - topInsetPx) / usableH)).coerceIn(0f, 1f)
        dragFraction = frac
        val targetLevel = (item.min + (frac * range).roundToInt()).coerceIn(item.min, item.max)
        if (targetLevel != lastSentLevel) {
            lastSentLevel = targetLevel
            onSetVolume(item.stream, targetLevel)
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(trackColor)
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(item.stream, item.min, item.max, topInsetPx) {
                detectTapGestures { offset ->
                    onUserTouch()
                    if (offset.y < topInsetPx) return@detectTapGestures
                    if (offset.y > heightPx - 44.dp.toPx() && item.isRing) {
                        onIconTap()
                        return@detectTapGestures
                    }
                    updateFromY(offset.y)
                }
            }
            .pointerInput(item.stream, item.min, item.max, topInsetPx) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        if (offset.y < topInsetPx) return@detectVerticalDragGestures
                        dragging = true
                        onUserTouch()
                        updateFromY(offset.y)
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                    onVerticalDrag = { change, _ ->
                        if (!dragging) return@detectVerticalDragGestures
                        change.consume()
                        onUserTouch()
                        updateFromY(change.position.y)
                    },
                )
            },
    ) {
        // Active progress fill rising from bottom
        if (animatedFraction > 0.005f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(animatedFraction.coerceIn(0f, 1f))
                    .background(fillColor),
            )
        }
        // The fill passes over the percentage, which changes its color exactly at that line
        if (showPercentage) {
            val shownLevel = if (dragging) lastSentLevel else item.level
            val position = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (topInsetForExpand > 0.dp) topInsetForExpand else 12.dp)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithContent {
                        clipRect(bottom = size.height * (1f - animatedFraction.coerceIn(0f, 1f))) {
                            this@drawWithContent.drawContent()
                        }
                    },
            ) {
                VolumePercentage(shownLevel, item.min, item.max, percentageColor, position)
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clearAndSetSemantics {}
                    .drawWithContent {
                        clipRect(top = size.height * (1f - animatedFraction.coerceIn(0f, 1f))) {
                            this@drawWithContent.drawContent()
                        }
                    },
            ) {
                VolumePercentage(shownLevel, item.min, item.max, percentageOnFillColor, position)
            }
        }
        // Bottom embedded stream icon
        Icon(
            imageVector = streamIconFor(item, ringerMode),
            contentDescription = item.label,
            tint = iconColor,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .size(20.dp),
        )
    }
}

@Composable
private fun SlimKnobVerticalSlider(
    item: StreamSliderItem,
    activeColor: Color,
    trackColor: Color,
    thumbColor: Color,
    onSetVolume: (Int, Int) -> Unit,
    onUserTouch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val range = (item.max - item.min).coerceAtLeast(1)
    val externalFraction = ((item.level - item.min).toFloat() / range.toFloat()).coerceIn(0f, 1f)

    var dragging by remember(item.stream) { mutableStateOf(false) }
    var dragFraction by remember(item.stream) { mutableFloatStateOf(externalFraction) }
    var lastSentLevel by remember(item.stream) { mutableIntStateOf(item.level) }
    var heightPx by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(externalFraction, dragging) {
        if (!dragging) {
            dragFraction = externalFraction
            lastSentLevel = item.level
        }
    }

    val frac by animateFloatAsState(
        targetValue = if (dragging) dragFraction else externalFraction,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 560f),
        label = "myui_frac_${item.stream}",
    )

    fun updateFromY(y: Float) {
        val f = (1f - (y / heightPx.coerceAtLeast(1f))).coerceIn(0f, 1f)
        dragFraction = f
        val target = (item.min + (f * range).roundToInt()).coerceIn(item.min, item.max)
        if (target != lastSentLevel) {
            lastSentLevel = target
            onSetVolume(item.stream, target)
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    if (rememberVolumePercentageEnabled()) {
        VolumePercentage(
            level = if (dragging) lastSentLevel else item.level,
            min = item.min,
            max = item.max,
            color = thumbColor,
        )
    }
    Box(
        modifier = modifier
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(item.stream, item.min, item.max) {
                detectTapGestures { offset ->
                    onUserTouch()
                    updateFromY(offset.y)
                }
            }
            .pointerInput(item.stream, item.min, item.max) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        onUserTouch()
                        updateFromY(offset.y)
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        onUserTouch()
                        updateFromY(change.position.y)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        // Slim background track
        Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(trackColor),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(frac.coerceIn(0f, 1f))
                    .background(activeColor),
            )
        }
        // Precision circular thumb knob
        val thumbSizePx = with(LocalDensity.current) { 14.dp.toPx() }
        val offsetY = ((1f - frac) * (heightPx - thumbSizePx)).roundToInt()
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, offsetY) }
                .size(14.dp)
                .shadow(4.dp, CircleShape)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}

@Composable
private fun VolumeActionCircle(
    icon: ImageVector,
    blurFill: Color,
    fallbackFill: Color,
    fg: Color,
    blurSupported: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .shadow(10.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
            .volumeFrostedBlur(CircleShape, 23.dp, blurFill, fallbackFill, blurSupported)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SmallChipButton(
    icon: ImageVector,
    fg: Color,
    bg: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(19.dp),
        )
    }
}

private class BlurDrawCache(
    var colorArgb: Int = 0,
    var radius: Int = -1,
    var cornerPx: Float = -1f,
    var width: Int = -1,
    var height: Int = -1,
)

@Composable
private fun Modifier.volumeFrostedBlur(
    shape: Shape,
    cornerRadius: Dp,
    blurFillColor: Color,
    fallbackFillColor: Color,
    blurSupported: Boolean,
): Modifier {
    val view = LocalView.current
    val density = LocalDensity.current
    val baseRadiusPx = with(density) {
        dimensionResource(R.dimen.volume_dialog_background_surface_blur_radius).roundToPx()
    }
    val effectiveRadius = if (blurSupported) {
        SurfaceBlurSettings.scaleRadius(baseRadiusPx, SurfaceBlurSettings.getVolumeBlurIntensity())
    } else {
        0
    }
    var blurDrawable by remember(view) {
        mutableStateOf(view.viewRootImpl?.createBackgroundBlurDrawable()?.apply { setBlurRadius(0) })
    }
    val cache = remember(view) { BlurDrawCache() }
    DisposableEffect(view) {
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (blurDrawable == null) {
                    blurDrawable = v.viewRootImpl?.createBackgroundBlurDrawable()?.apply {
                        setBlurRadius(0)
                    }
                }
                v.removeOnAttachStateChangeListener(this)
            }

            override fun onViewDetachedFromWindow(v: View) {}
        }
        if (!view.isAttachedToWindow) {
            view.addOnAttachStateChangeListener(attachListener)
        } else if (blurDrawable == null) {
            blurDrawable = view.viewRootImpl?.createBackgroundBlurDrawable()?.apply {
                setBlurRadius(0)
            }
        }
        val alphaSync = BackgroundBlurAlphaSync(view) { blurDrawable }.start()
        onDispose {
            view.removeOnAttachStateChangeListener(attachListener)
            alphaSync.dispose()
            blurDrawable?.setBlurRadius(0)
            blurDrawable?.setVisible(false, false)
        }
    }

    val active = blurSupported && effectiveRadius > 0 && blurDrawable != null
    SideEffect {
        if (!active) {
            blurDrawable?.setBlurRadius(0)
            cache.radius = 0
        }
    }
    val clipped = clip(shape)
    if (!active) {
        return clipped.background(fallbackFillColor)
    }
    val drawable = blurDrawable!!
    val fillArgb = blurFillColor.toArgb()
    return clipped.drawBehind {
        val w = size.width.toInt()
        val h = size.height.toInt()
        val cornerPx = cornerRadius.toPx()
        if (cache.colorArgb != fillArgb) {
            drawable.setColor(fillArgb)
            cache.colorArgb = fillArgb
        }
        if (cache.radius != effectiveRadius) {
            drawable.setBlurRadius(effectiveRadius)
            cache.radius = effectiveRadius
        }
        if (cache.cornerPx != cornerPx) {
            drawable.setCornerRadius(cornerPx)
            cache.cornerPx = cornerPx
        }
        if (cache.width != w || cache.height != h) {
            drawable.setBounds(0, 0, w, h)
            cache.width = w
            cache.height = h
        }
        drawIntoCanvas { canvas -> drawable.draw(canvas.nativeCanvas) }
    }
}

private fun buildStreamItem(
    stream: Int,
    state: VolumeDialogStateModel,
    audioManager: AudioManager,
): StreamSliderItem {
    val model = state.streamModels[stream]
    val min = model?.levelMin ?: runCatching { audioManager.getStreamMinVolume(stream) }.getOrDefault(0)
    val max = (model?.levelMax?.takeIf { it > min })
        ?: runCatching { audioManager.getStreamMaxVolume(stream) }.getOrDefault(15).coerceAtLeast(min + 1)
    val level = (model?.level ?: runCatching { audioManager.getStreamVolume(stream) }.getOrDefault(min))
        .coerceIn(min, max)
    val muted = model?.muted ?: (level <= min)
    val label = when (stream) {
        AudioManager.STREAM_VOICE_CALL -> "Call"
        AudioManager.STREAM_ALARM -> "Alarm"
        AudioManager.STREAM_RING -> "Ring"
        AudioManager.STREAM_NOTIFICATION -> "Notif"
        AudioManager.STREAM_ACCESSIBILITY -> "A11y"
        else -> "Media"
    }
    return StreamSliderItem(
        stream = stream,
        label = label,
        level = level,
        min = min,
        max = max,
        muted = muted,
        isRing = stream == AudioManager.STREAM_RING,
    )
}

private fun streamIconFor(item: StreamSliderItem, ringerMode: Int): ImageVector = when (item.stream) {
    AudioManager.STREAM_VOICE_CALL -> Icons.Rounded.Call
    AudioManager.STREAM_ALARM -> Icons.Rounded.AccessAlarm
    AudioManager.STREAM_RING -> ringerIconFor(ringerMode)
    AudioManager.STREAM_NOTIFICATION ->
        if (item.muted || item.level <= item.min) Icons.Rounded.NotificationsOff
        else Icons.Rounded.Notifications
    else -> if (item.muted || item.level <= item.min) Icons.Rounded.VolumeOff else Icons.Rounded.MusicNote
}

private fun ringerIconFor(ringerMode: Int): ImageVector = when (ringerMode) {
    AudioManager.RINGER_MODE_VIBRATE -> Icons.Rounded.Vibration
    AudioManager.RINGER_MODE_SILENT -> Icons.Rounded.NotificationsOff
    else -> Icons.Rounded.NotificationsActive
}

private fun hyperOsAccentFor(stream: Int): Color = when (stream) {
    AudioManager.STREAM_VOICE_CALL -> Color(0xFF7767F9)
    AudioManager.STREAM_ALARM -> Color(0xFFFF9F05)
    AudioManager.STREAM_RING -> Color(0xFF1DCD3A)
    else -> Color(0xFF3482FF)
}
