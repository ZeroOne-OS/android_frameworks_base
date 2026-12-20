package com.android.systemui.axdynamicbar.ui.compose

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.shared.*
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.res.R
import com.android.systemui.statusbar.quickactions.island.ui.compose.CallIslandCard
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ExpandedIslandContent(
    events: List<IslandEvent>,
    interactor: IslandActions,
    onCollapse: () -> Unit,
    expandedFilter: String? = null,
    pinnedEventId: String? = null,
    hapticsViewModelFactory: SliderHapticsViewModel.Factory,
) {
    if (events.isEmpty()) return

    val filteredEvents =
        remember(events, expandedFilter, pinnedEventId) {
            if (expandedFilter != null) {
                events.filter {
                    EVENT_TYPE_IDS[it::class.java] == expandedFilter
                }
            } else {
                val base = events.filter { it !is IslandEvent.Notification }
                val pinned = base.find { it.id == pinnedEventId }
                if (pinned != null) {
                    listOf(pinned) + base.filter { it.id != pinned.id }
                } else {
                    base
                }
            }
        }

    val notifIds =
        remember(filteredEvents) {
            filteredEvents.filterIsInstance<IslandEvent.Notification>().map { it.id }
        }
    LaunchedEffect(notifIds) { notifIds.forEach { interactor.onNotificationInteraction(it) } }
    DisposableEffect(notifIds) {
        onDispose { notifIds.forEach { interactor.onNotificationInteractionEnd(it) } }
    }

    LaunchedEffect(filteredEvents) {
        if (filteredEvents.isEmpty()) {
            delay(200)
            onCollapse()
        }
    }

    if (filteredEvents.isEmpty()) return

    val isNotificationFilter = expandedFilter == "notification"
    val notifGroups =
        remember(filteredEvents, isNotificationFilter) {
            if (!isNotificationFilter) return@remember emptyList()
            filteredEvents
                .filterIsInstance<IslandEvent.Notification>()
                .groupBy { it.sbn.packageName }
                .values
                .toList()
        }

    val expandedGroups = remember(expandedFilter) { mutableStateMapOf<String, Boolean>() }
    val swipeLock = remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val collapseThresholdPx = with(LocalDensity.current) { 42.dp.toPx() }

    val capsuleModifier =
        Modifier
            .widthIn(max = ObsidianMaxWidth)
            .fillMaxWidth()
            .wrapContentHeight()
            .padding(horizontal = IslandPanelHorizontalPadding, vertical = 4.dp)
            .animateContentSize(
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 460f),
            )

    CompositionLocalProvider(LocalDismissSwipeLock provides swipeLock) {
        if (isNotificationFilter && notifGroups.isNotEmpty()) {
            val pagerState = rememberPagerState(initialPage = 0) { notifGroups.size }
            Column(
                modifier = capsuleModifier,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (notifGroups.size == 1) {
                    NotificationGroupCapsuleItem(
                        group = notifGroups.first(),
                        expandedGroups = expandedGroups,
                        interactor = interactor,
                    )
                } else {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = !swipeLock.value,
                        pageSpacing = 10.dp,
                        verticalAlignment = Alignment.Top,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .swipeUpToCollapse(collapseThresholdPx, onCollapse),
                    ) { page ->
                        val group = notifGroups.getOrNull(page) ?: return@HorizontalPager
                        NotificationGroupCapsuleItem(
                            group = group,
                            expandedGroups = expandedGroups,
                            interactor = interactor,
                            wrapSwipeDismiss = false,
                        )
                    }
                    ObsidianPagerIndicator(
                        pageCount = notifGroups.size,
                        currentPage = pagerState.currentPage,
                        onSelectPage = { target ->
                            scope.launch { pagerState.animateScrollToPage(target) }
                        },
                    )
                }
            }
            return@CompositionLocalProvider
        }

        Column(
            modifier = capsuleModifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (filteredEvents.size == 1) {
                val event = filteredEvents.first()
                MagneticSwipeToDismiss(
                    onDismiss = { interactor.dismissEvent(event) },
                    allowUpDismiss = true,
                ) {
                    SingleObsidianEventCapsule(
                        event = event,
                        interactor = interactor,
                        hapticsViewModelFactory = hapticsViewModelFactory,
                    )
                }
            } else {
                val pagerState = rememberPagerState(initialPage = 0) { filteredEvents.size }
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !swipeLock.value,
                    pageSpacing = 10.dp,
                    verticalAlignment = Alignment.Top,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .swipeUpToCollapse(collapseThresholdPx, onCollapse),
                ) { page ->
                    val event = filteredEvents.getOrNull(page) ?: return@HorizontalPager
                    SingleObsidianEventCapsule(
                        event = event,
                        interactor = interactor,
                        hapticsViewModelFactory = hapticsViewModelFactory,
                    )
                }
                ObsidianPagerIndicator(
                    pageCount = filteredEvents.size,
                    currentPage = pagerState.currentPage,
                    onSelectPage = { target ->
                        scope.launch { pagerState.animateScrollToPage(target) }
                    },
                )
            }
        }
    }
}

@Composable
private fun NotificationGroupCapsuleItem(
    group: List<IslandEvent.Notification>,
    expandedGroups: MutableMap<String, Boolean>,
    interactor: IslandActions,
    wrapSwipeDismiss: Boolean = true,
) {
    val content: @Composable () -> Unit = {
        if (group.size == 1) {
            val event = group.first()
            PrimaryCard(accent = accentColorFor(event)) {
                NotificationExpanded(event, interactor)
            }
        } else {
            val pkg = group.first().sbn.packageName
            val isExpanded = expandedGroups[pkg] == true
            PrimaryCard(accent = BlueAccent) {
                NotificationGroupCard(
                    notifications = group,
                    isExpanded = isExpanded,
                    onToggleExpand = { expandedGroups[pkg] = !isExpanded },
                    interactor = interactor,
                )
            }
        }
    }
    if (wrapSwipeDismiss) {
        MagneticSwipeToDismiss(
            onDismiss = { group.forEach { interactor.dismissEvent(it) } },
            allowUpDismiss = true,
        ) {
            content()
        }
    } else {
        content()
    }
}

@Composable
private fun SingleObsidianEventCapsule(
    event: IslandEvent,
    interactor: IslandActions,
    hapticsViewModelFactory: SliderHapticsViewModel.Factory,
) {
    when (event) {
        is IslandEvent.Media -> {
            val mediaControlModel by interactor.mediaControlChipModel.collectAsStateWithLifecycle()
            val isLyricsEnabled by interactor.isLyricsEnabled.collectAsStateWithLifecycle()
            val model = mediaControlModel
            val hasLyrics =
                isLyricsEnabled &&
                    model != null &&
                    (!model.lyrics.isNullOrBlank() ||
                        !model.syncedLyrics.isNullOrBlank() ||
                        model.timedLyrics.isNotEmpty())
            MediaCard(
                event = event,
                interactor = interactor,
                lyricsModel = if (hasLyrics) model else null,
            )
        }
        is IslandEvent.Call -> {
            CallIslandCard(event = event, modifier = Modifier.fillMaxWidth())
        }
        else -> {
            val aura = obsidianAuraFor(event)
            PrimaryCard(accent = aura) {
                AnimatedContent(
                    targetState = event,
                    transitionSpec = {
                        ((fadeIn(tween(160)) +
                            scaleIn(
                                initialScale = 0.96f,
                                animationSpec = tween(220),
                            )) togetherWith
                            (fadeOut(tween(120)) +
                                scaleOut(
                                    targetScale = 0.96f,
                                    animationSpec = tween(160),
                                ))).using(sizeTransform = null)
                    },
                    contentKey = { it::class.simpleName + it.id },
                    label = "expanded_card",
                ) { animatedEvent ->
                    ExpandedEventContent(animatedEvent, interactor, hapticsViewModelFactory)
                }
            }
        }
    }
}

@Composable
private fun obsidianAuraFor(event: IslandEvent): Color =
    when (event) {
        is IslandEvent.Torch -> ObsidianAmber
        is IslandEvent.Charging -> ObsidianEmerald
        is IslandEvent.AudioRecording -> ObsidianCrimson
        is IslandEvent.Timer -> ObsidianSky
        is IslandEvent.Stopwatch -> ObsidianEmerald
        is IslandEvent.Trip -> when (event.type) {
            IslandEvent.TripType.RIDE -> ObsidianEmerald
            IslandEvent.TripType.FOOD -> ObsidianAmber
            IslandEvent.TripType.PACKAGE -> ObsidianSky
        }
        is IslandEvent.Otp -> ObsidianAccent
        is IslandEvent.Privacy -> ObsidianEmerald
        else -> accentColorFor(event)
    }

private fun Modifier.swipeUpToCollapse(thresholdPx: Float, onCollapse: () -> Unit): Modifier =
    pointerInput(thresholdPx, onCollapse) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var change = down
            while (change.pressed) {
                change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                val delta = change.position - down.position
                if (-delta.y >= thresholdPx && -delta.y > abs(delta.x) * 1.3f) {
                    change.consume()
                    onCollapse()
                    break
                }
            }
        }
    }

@Composable
internal fun ExpandedEventContent(
    event: IslandEvent,
    interactor: IslandActions,
    hapticsViewModelFactory: SliderHapticsViewModel.Factory,
) {
    when (event) {
        is IslandEvent.AudioRecording -> AudioRecordingExpanded(event, interactor)
        is IslandEvent.PromotedOngoing -> PromotedOngoingExpanded(event, interactor)
        is IslandEvent.Sports -> SportsExpanded(event, interactor)
        is IslandEvent.Trip -> TripExpanded(event, interactor)
        is IslandEvent.Otp -> OtpExpanded(event, interactor)
        is IslandEvent.Privacy -> PrivacyExpanded(event, interactor)
        is IslandEvent.NowPlaying -> NowPlayingExpanded(event, interactor)
        is IslandEvent.Media -> MediaExpanded(event, interactor)
        is IslandEvent.Bluetooth -> BluetoothExpanded(event, interactor)
        is IslandEvent.Hotspot -> HotspotExpanded(event)
        is IslandEvent.Charging -> ChargingExpanded(event)
        is IslandEvent.Alarm -> AlarmExpanded(event, interactor)
        is IslandEvent.Timer -> TimerExpanded(event, interactor)
        is IslandEvent.Stopwatch -> StopwatchExpanded(event, interactor)
        is IslandEvent.RingerMode -> RingerModeExpanded(event, interactor)
        is IslandEvent.Vpn -> VpnExpanded(event)
        is IslandEvent.Clipboard -> ClipboardExpanded(event, interactor)
        is IslandEvent.Call ->
            CallIslandCard(event = event, modifier = Modifier.fillMaxWidth())
        is IslandEvent.Notification -> NotificationExpanded(event, interactor)
        is IslandEvent.AppSwitch -> AppHistoryExpanded(event, interactor)
        is IslandEvent.Torch -> TorchExpanded(event, interactor, hapticsViewModelFactory)
        is IslandEvent.BiometricUnlock -> BiometricUnlockExpanded(event)
        is IslandEvent.KeyguardIndication -> {}
        is IslandEvent.AospChip -> {}
    }
}

@Composable
internal fun BiometricUnlockExpanded(event: IslandEvent.BiometricUnlock) {
    ExpandedCardLayout(
        accentColor = ObsidianEmerald,
        icon = { Icon(Icons.Filled.Check, null, tint = ObsidianEmerald, modifier = Modifier.size(22.dp)) },
        title = {
            Text(stringResource(R.string.ax_dynamic_bar_device_unlocked), color = OnCardText, style = MaterialTheme.typography.titleSmall)
            Text(event.sourceName, color = SubtleGray, style = MaterialTheme.typography.labelSmall)
        },
    )
}

@Composable
internal fun PrimaryCard(
    accent: Color = MaterialTheme.colorScheme.primary,
    showShadow: Boolean = true,
    content: @Composable () -> Unit,
) {
    ObsidianCapsuleContainer(
        accent = accent,
        modifier = Modifier.fillMaxWidth().wrapContentHeight(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        showShadow = showShadow,
    ) {
        content()
    }
}
