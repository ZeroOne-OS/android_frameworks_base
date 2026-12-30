package com.android.systemui.axdynamicbar.domain

import android.app.Notification
import android.content.Intent
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.provider.Settings.Global
import com.android.systemui.axdynamicbar.data.IslandEventRepository
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.model.IslandState
import com.android.systemui.axdynamicbar.model.IslandUiState
import com.android.systemui.axdynamicbar.model.RecordingState
import com.android.systemui.axdynamicbar.shared.IslandActions
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.media.MediaSessionManager
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.plugins.statusbar.StatusBarStateController
import com.android.systemui.shade.data.repository.ShadeRepository
import com.android.systemui.shade.domain.interactor.ShadeInteractor
import com.android.systemui.statusbar.KeyguardIndicationController
import com.android.systemui.statusbar.StatusBarState
import com.android.systemui.statusbar.policy.KeyguardStateController
import com.android.systemui.statusbar.policy.ZenModeController
import com.android.systemui.util.settings.GlobalSettings
import java.util.concurrent.ConcurrentHashMap
import com.android.systemui.statusbar.quickactions.island.media.domain.interactor.MediaControlChipInteractor
import com.android.systemui.statusbar.quickactions.island.media.shared.model.MediaControlChipModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

@SysUISingleton
class AxDynamicBarInteractor
@Inject
constructor(
    @Application private val applicationScope: CoroutineScope,
    private val repository: IslandEventRepository,
    val settings: AxDynamicBarSettings,
    private val statusBarStateController: StatusBarStateController,
    private val keyguardStateController: KeyguardStateController,
    override val sliderHapticsViewModelFactory: SliderHapticsViewModel.Factory,
    override val mediaSessionManager: MediaSessionManager,
    private val activityStarter: ActivityStarter,
    private val indicationController: KeyguardIndicationController,
    private val shadeInteractor: ShadeInteractor,
    private val shadeRepository: ShadeRepository,
    private val zenModeController: ZenModeController,
    private val globalSettings: GlobalSettings,
    private val audioManager: AudioManager,
    private val mediaControlChipInteractor: MediaControlChipInteractor,
) : IslandActions {
    override val isLyricsEnabled: StateFlow<Boolean> =
        combine(
            settings.isEnabled,
            settings.disabledEventTypes
        ) { isEnabled, disabledEvents ->
            isEnabled && "lyrics" !in disabledEvents
        }
        .stateIn(applicationScope, SharingStarted.Eagerly, false)

    override val mediaControlChipModel: StateFlow<MediaControlChipModel?> =
        mediaControlChipInteractor.mediaControlChipModel

    private val _uiState = MutableStateFlow(IslandUiState())
    val uiState: StateFlow<IslandUiState> = _uiState.asStateFlow()

    override val hasNotificationAlert: StateFlow<Boolean> =
        _uiState
            .map { it.notificationAlert != null }
            .stateIn(applicationScope, SharingStarted.Eagerly, false)

    private val autoDismissJobs = ConcurrentHashMap<String, Job>()
    @Volatile private var notifAlertJob: Job? = null
    @Volatile private var alertHeld = false
    @Volatile private var alertReplyActive = false
    @Volatile private var overlayImeVisible = false

    private val dismissedEventIds: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override var onFocusableRequested: ((Boolean) -> Unit)? = null

    var onCollapseRequested: (() -> Unit)? = null

    var onAlertReplyCaptureRequested: ((Boolean) -> Unit)? = null

    private var isInitialized = false

    @Volatile private var panelBlocking = false
    @Volatile private var headsUpEnabled = true
    private val headsUpObserver =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                updateHeadsUpEnabled()
            }
        }
    private val _isPanelExpanded = MutableStateFlow(false)
    
    val isPanelExpanded: StateFlow<Boolean> = _isPanelExpanded.asStateFlow()
    
    val qsExpansion: StateFlow<Float> = shadeInteractor.qsExpansionFlow
    
    val legacyShadeExpansion: StateFlow<Float> = shadeRepository.legacyShadeExpansion
    private val _isOnKeyguard = MutableStateFlow(false)
    val isOnKeyguard: StateFlow<Boolean> = _isOnKeyguard.asStateFlow()
    private val _isKeyguardFadingAway = MutableStateFlow(false)
    val isKeyguardFadingAway: StateFlow<Boolean> = _isKeyguardFadingAway.asStateFlow()
    private val _isBouncerShowing = MutableStateFlow(false)
    val isBouncerShowing: StateFlow<Boolean> = _isBouncerShowing.asStateFlow()
    private val _isDozing = MutableStateFlow(statusBarStateController.isDozing)
    val isDozing: StateFlow<Boolean> = _isDozing.asStateFlow()
    private val _dozeAmount = MutableStateFlow(0f)
    
    val dozeAmount: StateFlow<Float> = _dozeAmount.asStateFlow()
    @Volatile private var isDreaming = false

    private val statusBlocking: Boolean
        get() = _isDozing.value || isDreaming

    /** Whether the centered island is on, which then shows [IslandEvent.CENTER_TYPES]. */
    private val inCenter: Boolean
        get() = settings.isDynamicIslandEnabled.value

    companion object {
        private const val TAG = "AxDynamicBarInteractor"
        private const val NOTIF_ALERT_DURATION_MS = 4500L

        // How long the centered island keeps what the chip beside the clock may keep for longer.
        private const val CENTER_CHARGING_MS = 5_000L
        private const val CENTER_CLIPBOARD_MS = 8_000L
        private const val CENTER_BLUETOOTH_MS = 12_000L

        private fun IslandEvent.Notification.isActiveCall(): Boolean {
            val extras = sbn.notification?.extras ?: return false
            return extras.containsKey(Notification.EXTRA_ANSWER_INTENT) ||
                extras.containsKey(Notification.EXTRA_DECLINE_INTENT) ||
                extras.containsKey(Notification.EXTRA_HANG_UP_INTENT)
        }
    }

    fun init() {
        if (isInitialized) return
        isInitialized = true

        settings.init()

        repository.system.onChargingStarted = {
            scheduleAutoDismiss(it, if (inCenter) CENTER_CHARGING_MS else null)
        }
        repository.system.onLowBattery = { scheduleAutoDismiss(it) }
        repository.system.onRingerChanged = { scheduleAutoDismiss(it) }
        repository.system.onClipboardCopied = {
            scheduleAutoDismiss(it, if (inCenter) CENTER_CLIPBOARD_MS else null)
        }

        repository.notification.activeMediaPackageProvider = { repository.media.activeMediaPackage }
        settings.activeMediaPackageProvider = { repository.media.activeMediaPackage }
        repository.notification.onAlarmEvent = {
            scheduleAutoDismiss(it, if (it.isRinging) 30_000L else 5_000L)
        }

        repository.media.onMediaSessionLost = { repository.media.clear() }

        repository.biometric.onBiometricUnlock = { scheduleAutoDismiss(it) }

        applicationScope.launch {
            repository.notification.audioRecordingEvent.collect { event ->
                if (event?.state == RecordingState.SAVED) {
                    scheduleAutoDismiss(event, 5_000L)
                }
            }
        }

        applicationScope.launch {
            repository.notification.otpEvent.collect { event ->
                if (event != null) scheduleAutoDismiss(event)
            }
        }

        applicationScope.launch {
            // A device that just connected is news for a moment, not for as long as it is in use.
            repository.connectivity.bluetoothEvent
                .distinctUntilChangedBy { it?.address }
                .collect { event ->
                    if (event != null && inCenter) scheduleAutoDismiss(event, CENTER_BLUETOOTH_MS)
                }
        }

        applicationScope.launch {
            // The microphone only stays off for the call it was turned off in.
            repository.notification.callEvents
                .map { calls -> calls.any { it.connected } }
                .distinctUntilChanged()
                .collect { inCall -> if (!inCall) unmuteCallMic() }
        }

        applicationScope.launch {
            repository.notification.notificationFlow.collect { notification ->
                if (!settings.isNotificationEventsActive()) return@collect
                if (shouldSuppressNotification(notification)) return@collect
                repository.notification.coalesceNotification(notification)
                showNotificationAlert(notification)
            }
        }

        applicationScope.launch {
            repository.notification.notificationRemovedFlow.collect { key ->
                val alert = _uiState.value.notificationAlert ?: return@collect
                if (alert.sbn.key == key) dismissNotificationAlert()
            }
        }

        applicationScope.launch {
            combine(
                _uiState.map { state ->
                    state.shouldShow &&
                        state.events.any { it is IslandEvent.Media && it.isPlaying && it.duration > 0L }
                },
                _isPanelExpanded,
                qsExpansion.map { it > 0f },
                isDozing,
            ) { mediaActive, panelExpanded, qsOpen, dozing ->
                mediaActive && !panelExpanded && !qsOpen && !dozing
            }.distinctUntilChanged().collect { needsPolling ->
                if (needsPolling) repository.media.startProgressPolling()
                else repository.media.stopProgressPolling()
            }
        }

        _isOnKeyguard.value = statusBarStateController.state == StatusBarState.KEYGUARD
        _isKeyguardFadingAway.value = keyguardStateController.isKeyguardFadingAway
        _isBouncerShowing.value = keyguardStateController.isPrimaryBouncerShowing

        keyguardStateController.addCallback(
            object : KeyguardStateController.Callback {
                override fun onKeyguardFadingAwayChanged() {
                    _isKeyguardFadingAway.value = keyguardStateController.isKeyguardFadingAway
                }

                override fun onPrimaryBouncerShowingChanged() {
                    _isBouncerShowing.value = keyguardStateController.isPrimaryBouncerShowing
                }
            }
        )

        statusBarStateController.addCallback(
            object : StatusBarStateController.StateListener {
                override fun onExpandedChanged(isExpanded: Boolean) {
                    onPanelExpandedChanged(isExpanded)
                }

                override fun onStateChanged(newState: Int) {
                    _isOnKeyguard.value = newState == StatusBarState.KEYGUARD
                    updateChipVisibility()
                }

                override fun onDozingChanged(dozing: Boolean) {
                    _isDozing.value = dozing
                    updateChipVisibility()
                }

                override fun onDozeAmountChanged(linear: Float, eased: Float) {
                    _dozeAmount.value = linear
                }

                override fun onDreamingChanged(dreaming: Boolean) {
                    isDreaming = dreaming
                    updateChipVisibility()
                }
            }
        )

        indicationController.addIndicationListener { type, text ->
            val indicationType = mapIndicationType(type) ?: return@addIndicationListener
            if (indicationType == IslandEvent.KeyguardIndication.IndicationType.BIOMETRIC &&
                !settings.isKeyguardBiometricUnlockEventsActive()) {
                return@addIndicationListener
            }
            if (text != null && text.isNotEmpty()) {
                val event = IslandEvent.KeyguardIndication(
                    text = text.toString(),
                    indicationType = indicationType,
                )
                repository.updateIndicationEvent(event)
                scheduleAutoDismiss(event)
            } else {
                repository.clearIndicationEvent(indicationType)
            }
        }

        applicationScope.launch {
            combine(
                settings.isEnabled,
                settings.isLockscreenMediaEnabled,
                settings.isLockscreenMediaLyricsEnabled,
                settings.isDynamicIslandEnabled,
                settings.isDynamicIslandOngoingActive,
                settings.isDynamicIslandCallsActive,
            ) { args ->
                args.any { it }
            }.collect { active ->
                if (active) {
                    repository.startListening()
                    repository.refreshListeners()
                } else {
                    repository.stopListening()
                    autoDismissJobs.values.forEach { it.cancel() }
                    autoDismissJobs.clear()
                    dismissedEventIds.clear()
                    repository.clearAllIndicationEvents()
                    _uiState.value = IslandUiState()
                }
            }
        }

        applicationScope.launch {
            settings.disabledEventTypes.collect {
                repository.refreshListeners()
            }
        }

        applicationScope.launch {
            combine(
                settings.isEnabled,
                settings.isDynamicIslandEnabled,
                settings.disabledEventTypes,
            ) { _, _, _ ->
                settings.isNotificationEventsActive()
            }.distinctUntilChanged().collect { notifActive ->
                if (!notifActive) {
                    dismissNotificationAlert()
                }
            }
        }

        applicationScope.launch {
            settings.excludedPackages.collect { excluded ->
                if (excluded.isNotEmpty()) {
                    repository.notification.pruneExcludedPackages(excluded)
                    val alertPkg = _uiState.value.notificationAlert?.sbn?.packageName
                    if (alertPkg != null && alertPkg in excluded) {
                        dismissNotificationAlert()
                    }
                }
            }
        }

        updateHeadsUpEnabled()
        globalSettings.registerContentObserverAsync(
            globalSettings.getUriFor(Global.HEADS_UP_NOTIFICATIONS_ENABLED),
            true,
            headsUpObserver,
        )

        zenModeController.addCallback(
            object : ZenModeController.Callback {
                override fun onZenChanged(zen: Int) {
                    if (zen != Global.ZEN_MODE_OFF) {
                        dismissNotificationAlertIfNonCall()
                    }
                }
            }
        )

        applicationScope.launch {
            settings.isGamingModeActive.collect { inGame ->
                if (inGame && !_isOnKeyguard.value) {
                    dismissNotificationAlertIfNonCall()
                }
                updateChipVisibility()
            }
        }

        applicationScope.launch {
            combine(
                repository.events,
                settings.disabledEventTypes,
                _isOnKeyguard,
                settings.isKeyguardEnabled,
                settings.isLockscreenMediaEnabled,
                settings.isEnabled,
                settings.isLockscreenMediaLyricsEnabled,
                settings.isDynamicIslandOngoingActive,
                settings.isDynamicIslandCallsActive,
                settings.keyguardBatteryChipMode,
                settings.isGamingModeActive,
                settings.isDynamicIslandEnabled,
            ) { args ->
                @Suppress("UNCHECKED_CAST")
                val raw = args[0] as List<IslandEvent>
                val kg = args[2] as Boolean
                val kgEnabled = args[3] as Boolean
                val lockscreenMediaEnabled = args[4] as Boolean
                val isMainEnabled = args[5] as Boolean
                val lockscreenMediaLyricsEnabled = args[6] as Boolean
                val isDynamicIslandOngoingActive = args[7] as Boolean
                val isDynamicIslandCallsActive = args[8] as Boolean
                val batteryChipMode = args[9] as Int
                val inGame = !kg && (args[10] as Boolean)

                val filteredRaw = raw.filter { event ->
                    if (inGame && event !is IslandEvent.Call && event !is IslandEvent.Alarm) {
                        false
                    } else if (event is IslandEvent.Media) {
                        settings.isEventEnabled(event) || (kg && (lockscreenMediaEnabled || lockscreenMediaLyricsEnabled))
                    } else if (event is IslandEvent.PromotedOngoing) {
                        settings.isEventEnabled(event) &&
                            (isMainEnabled || isDynamicIslandOngoingActive) &&
                            !settings.isPackageExcluded(event.sbn.packageName)
                    } else if (event is IslandEvent.Call) {
                        (settings.isEventEnabled(event) || isDynamicIslandCallsActive) &&
                            !settings.isPackageExcluded(event.sbn.packageName)
                    } else if (event is IslandEvent.Notification) {
                        settings.isEventEnabled(event) &&
                            !settings.isPackageExcluded(event.sbn.packageName)
                    } else {
                        settings.isEventEnabled(event)
                    }
                }
                FilteredEventsResult(
                    rawEvents = filteredRaw,
                    onKeyguard = kg,
                    kgEnabled = kgEnabled,
                    lockscreenMediaEnabled = lockscreenMediaEnabled,
                    isMainEnabled = isMainEnabled,
                    lockscreenMediaLyricsEnabled = lockscreenMediaLyricsEnabled,
                    isDynamicIslandOngoingActive = isDynamicIslandOngoingActive,
                    isDynamicIslandCallsActive = isDynamicIslandCallsActive,
                    isDynamicIslandEnabled = args[11] as Boolean,
                    batteryChipMode = batteryChipMode,
                )
            }.collect { result ->
                val rawEvents = result.rawEvents
                val onKeyguard = result.onKeyguard
                val kgEnabled = result.kgEnabled
                val lockscreenMediaEnabled = result.lockscreenMediaEnabled
                val isMainEnabled = result.isMainEnabled
                val lockscreenMediaLyricsEnabled = result.lockscreenMediaLyricsEnabled
                val isDynamicIslandOngoingActive = result.isDynamicIslandOngoingActive
                val isDynamicIslandCallsActive = result.isDynamicIslandCallsActive
                val batteryChipMode = result.batteryChipMode

                if (!isMainEnabled && !lockscreenMediaEnabled && !lockscreenMediaLyricsEnabled && !result.isDynamicIslandEnabled) return@collect

                dismissedEventIds.removeAll { id -> rawEvents.none { it.id == id } }
                val events = rawEvents.filter { e ->
                    e.id !in dismissedEventIds &&
                        if (onKeyguard) {
                            if (e is IslandEvent.Media) {
                                lockscreenMediaEnabled || lockscreenMediaLyricsEnabled
                            } else {
                                isMainEnabled && kgEnabled &&
                                    e !is IslandEvent.Notification &&
                                    e !is IslandEvent.Clipboard &&
                                    (e !is IslandEvent.Charging || batteryChipMode > 0) &&
                                    e !is IslandEvent.AppSwitch
                            }
                        } else {
                            (isMainEnabled && e !is IslandEvent.KeyguardIndication) ||
                                (e is IslandEvent.PromotedOngoing && isDynamicIslandOngoingActive) ||
                                (e is IslandEvent.Call && isDynamicIslandCallsActive) ||
                                (e.isForCenter && result.isDynamicIslandEnabled)
                        }
                }

                val current = _uiState.value

                val hasNewEvents = events.any { e -> current.events.none { it.id == e.id } }

                val userInitiatedRefresh =
                    events.any { e ->
                        e is IslandEvent.Torch &&
                            current.events.firstOrNull { it.id == e.id }?.let { it != e } == true
                    }

                val hasSignificantChange =
                    !hasNewEvents &&
                        events.any { e ->
                            val old =
                                current.events.firstOrNull { it.id == e.id } ?: return@any false
                            when {
                                e is IslandEvent.Media && old is IslandEvent.Media ->
                                    e.track != old.track || e.artist != old.artist
                                else -> false
                            }
                        }

                val isLockscreenMediaActive = onKeyguard && (lockscreenMediaEnabled || lockscreenMediaLyricsEnabled) && events.any { it is IslandEvent.Media }
                val newState =
                    when {
                        events.isEmpty() -> IslandState.HIDDEN
                        panelBlocking -> IslandState.HIDDEN
                        statusBlocking && !isLockscreenMediaActive -> IslandState.HIDDEN
                        else -> IslandState.CHIP
                    }

                val prevPinnedId =
                    current.events.getOrNull(current.pinnedEventIndex)?.id

                val pinnedIndex =
                    when {
                        hasNewEvents -> {
                            val currentIds = current.events.map { it.id }.toSet()
                            events.indexOfFirst { it.id !in currentIds }.coerceAtLeast(0)
                        }
                        hasSignificantChange -> {
                            val idx =
                                events.indexOfFirst { e ->
                                    val old =
                                        current.events.firstOrNull { it.id == e.id }
                                            ?: return@indexOfFirst false
                                    when {
                                        e is IslandEvent.Media && old is IslandEvent.Media ->
                                            e.track != old.track || e.artist != old.artist
                                        else -> false
                                    }
                                }
                            if (idx >= 0) idx
                            else resolveByIdOrFallback(prevPinnedId, events, current)
                        }
                        userInitiatedRefresh -> 0
                        else -> resolveByIdOrFallback(prevPinnedId, events, current)
                    }
                val shouldReset = hasNewEvents || userInitiatedRefresh || hasSignificantChange

                _uiState.value =
                    IslandUiState(
                        events = events,
                        islandState = newState,
                        pinnedEventIndex = pinnedIndex,
                        manuallyHidden = if (shouldReset) false else current.manuallyHidden,
                        forceVisible = false,
                        notificationAlert = current.notificationAlert,
                    )
            }
        }
    }

    fun cycleNext() {
        val current = _uiState.value
        if (current.events.size <= 1) return
        val next = (current.pinnedEventIndex + 1) % current.events.size
        _uiState.value = current.copy(pinnedEventIndex = next)
    }

    fun cyclePrev() {
        val current = _uiState.value
        if (current.events.size <= 1) return
        val prev = (current.pinnedEventIndex - 1 + current.events.size) % current.events.size
        _uiState.value = current.copy(pinnedEventIndex = prev)
    }

    fun pinEventAt(index: Int) {
        val current = _uiState.value
        if (index < 0 || index >= current.events.size) return
        _uiState.value = current.copy(pinnedEventIndex = index)
    }

    override fun dismissEvent(event: IslandEvent) {
        autoDismissJobs[event.id]?.cancel()
        autoDismissJobs.remove(event.id)
        if (event.behavior.suppressOnDismiss) {
            dismissedEventIds.add(event.id)
        }

        val current = _uiState.value
        val updatedEvents = current.events.filter { it.id != event.id }
        val newIndex =
            current.pinnedEventIndex.coerceAtMost((updatedEvents.size - 1).coerceAtLeast(0))

        _uiState.value =
            current.copy(
                events = updatedEvents,
                pinnedEventIndex = newIndex,
                islandState =
                    if (updatedEvents.isEmpty()) IslandState.HIDDEN else current.islandState,
            )

        when (event) {
            is IslandEvent.AudioRecording ->
                if (event.state == RecordingState.SAVED) {
                    repository.notification.clearAudioRecording()
                } else {
                    repository.notification.dismissAudioRecording()
                }
            is IslandEvent.Sports ->
                repository.notification.clearSportsEvent(
                    event.key,
                    event.team1Name,
                    event.team2Name,
                )
            is IslandEvent.Trip -> repository.notification.clearTrip(event.sbn.key)
            is IslandEvent.Navigation ->
                repository.notification.clearNavigation(event.sbn.key)
            is IslandEvent.MissedCall ->
                repository.notification.clearMissedCall(event.sbn.key)
            is IslandEvent.Otp -> repository.notification.clearOtp()
            is IslandEvent.Privacy -> repository.privacy.clear()
            is IslandEvent.NowPlaying -> repository.notification.dismissNowPlaying()
            is IslandEvent.PromotedOngoing ->
                repository.notification.clearPromotedOngoing(event.sbn.key)
            is IslandEvent.Media -> repository.media.clear()
            is IslandEvent.Bluetooth -> repository.connectivity.clearBluetooth()
            is IslandEvent.Hotspot -> repository.connectivity.clearHotspot()
            is IslandEvent.Charging -> repository.system.clearCharging()
            is IslandEvent.LowBattery -> repository.system.clearLowBattery()
            is IslandEvent.Alarm -> repository.notification.clearAlarm()
            is IslandEvent.Call -> repository.notification.clearCall(event.sbn.key)
            is IslandEvent.Timer -> repository.notification.clearTimer()
            is IslandEvent.Stopwatch -> repository.notification.clearStopwatch()
            is IslandEvent.RingerMode -> repository.system.clearRinger()
            is IslandEvent.Vpn -> repository.connectivity.clearVpn()
            is IslandEvent.Clipboard ->
                // Beside the clock this is the clipboard history and clearing it is the point. The
                // centered island only shows what was copied, for a moment.
                if (inCenter) repository.system.hideClipboard()
                else repository.system.clearClipboard()
            is IslandEvent.Notification -> repository.notification.dismissNotification(event)
            is IslandEvent.AppSwitch -> repository.appTracking.clear()
            is IslandEvent.Torch -> {
                if (repository.torch.isEnabled) {
                    repository.torch.toggleTorch()
                }
                repository.torch.clear()
            }
            is IslandEvent.BiometricUnlock -> repository.biometric.clear()
            is IslandEvent.KeyguardIndication -> repository.clearIndicationEvent(event.indicationType)
            is IslandEvent.AospChip -> {}
        }
    }

    fun getTopEvent(): IslandEvent? = _uiState.value.topEvent

    override fun collapseIsland() {
        onCollapseRequested?.invoke()
    }

    override fun onNotificationInteraction(eventId: String) {
        autoDismissJobs[eventId]?.cancel()
        autoDismissJobs.remove(eventId)
    }

    override fun onNotificationInteractionEnd(eventId: String) {
        val event = _uiState.value.events.find { it.id == eventId } ?: return
        val centerMs =
            when (event) {
                is IslandEvent.Charging -> CENTER_CHARGING_MS
                is IslandEvent.Clipboard -> CENTER_CLIPBOARD_MS
                is IslandEvent.Bluetooth -> CENTER_BLUETOOTH_MS
                else -> null
            }
        scheduleAutoDismiss(event, centerMs?.takeIf { inCenter })
    }

    override fun onNotificationAlertInteractionStart() {
        alertHeld = true
        notifAlertJob?.cancel()
        notifAlertJob = null
    }

    override fun onNotificationAlertInteractionEnd() {
        alertHeld = false
        val current = _uiState.value
        val alert = current.notificationAlert ?: return
        if (alert.isActiveCall()) return
        notifAlertJob = applicationScope.launch {
            delay(settings.alertDurationMs.value)
            dismissNotificationAlert()
        }
    }

    override fun onAlertReplyActiveChanged(active: Boolean) {
        val newActive = active && _uiState.value.notificationAlert != null
        if (newActive == alertReplyActive) return
        alertReplyActive = newActive
        onAlertReplyCaptureRequested?.invoke(newActive)
    }

    fun onOverlayTouchOutsideCard() {
        if (alertReplyActive) abandonAlertReply()
    }

    fun dismissNotificationAlertIfNonCall() {
        if (alertReplyActive) return
        val alert = _uiState.value.notificationAlert ?: return
        if (!alert.isActiveCall()) {
            dismissNotificationAlert()
        }
    }

    fun onOverlayImeVisibilityChanged(visible: Boolean) {
        val wasVisible = overlayImeVisible
        overlayImeVisible = visible
        if (wasVisible && !visible && alertReplyActive) abandonAlertReply()
    }

    private fun abandonAlertReply() {
        if (_uiState.value.notificationAlert == null) {
            alertReplyActive = false
            onAlertReplyCaptureRequested?.invoke(false)
            return
        }
        dismissNotificationAlert()
    }

    override fun dismissNotificationAlert() {
        alertHeld = false
        if (alertReplyActive) {
            alertReplyActive = false
            onFocusableRequested?.invoke(false)
            onAlertReplyCaptureRequested?.invoke(false)
        }
        notifAlertJob?.cancel()
        notifAlertJob = null
        val current = _uiState.value
        if (current.notificationAlert != null) {
            _uiState.value = current.copy(notificationAlert = null)
        }
    }

    private fun updateHeadsUpEnabled() {
        val enabled =
            globalSettings.getInt(Global.HEADS_UP_NOTIFICATIONS_ENABLED, Global.HEADS_UP_ON) !=
                Global.HEADS_UP_OFF
        headsUpEnabled = enabled
        if (!enabled) {
            dismissNotificationAlertIfNonCall()
        }
    }

    private fun shouldSuppressNotification(notification: IslandEvent.Notification): Boolean {
        if (notification.isActiveCall()) return false
        val category = notification.sbn.notification?.category
        if (category == Notification.CATEGORY_CALL) return false
        val headsUpAllowed =
            headsUpEnabled &&
                globalSettings.getInt(
                    Global.HEADS_UP_NOTIFICATIONS_ENABLED,
                    Global.HEADS_UP_ON,
                ) != Global.HEADS_UP_OFF
        if (!headsUpAllowed && category != Notification.CATEGORY_ALARM) return true
        return shouldSuppressForDndOrRinger(notification)
    }

    private fun shouldSuppressForDndOrRinger(notification: IslandEvent.Notification): Boolean {
        if (notification.isActiveCall()) return false
        val category = notification.sbn.notification?.category
        if (category == Notification.CATEGORY_CALL) return false
        val zenMode = zenModeController.zen
        return when (zenMode) {
            Global.ZEN_MODE_OFF -> false
            Global.ZEN_MODE_NO_INTERRUPTIONS -> true
            Global.ZEN_MODE_ALARMS -> category != Notification.CATEGORY_ALARM
            Global.ZEN_MODE_IMPORTANT_INTERRUPTIONS ->
                category != Notification.CATEGORY_ALARM && !notification.bypassedDnd
            else -> !notification.bypassedDnd
        }
    }

    private fun showNotificationAlert(
        notification: IslandEvent.Notification,
    ) {
        if (panelBlocking || statusBlocking || _isOnKeyguard.value) return
        if (shouldSuppressNotification(notification)) return
        val current = _uiState.value
        val existingAlert = current.notificationAlert
        if (existingAlert != null &&
            existingAlert.isActiveCall() &&
            !notification.isActiveCall()
        ) return

        val hasProgress = notification.progress >= 0 || notification.isProgressIndeterminate
        val isSameKey = existingAlert != null && existingAlert.sbn.key == notification.sbn.key

        if (alertHeld && existingAlert != null) {
            if (isSameKey) _uiState.value = current.copy(notificationAlert = notification)
            return
        }

        if (isSameKey && hasProgress) {
            _uiState.value = current.copy(notificationAlert = notification)
            return
        }

        notifAlertJob?.cancel()
        // Apple iPhone Dynamic Island single-surface handoff: if the user had the expanded
        // live-activity card open, smoothly collapse it so the incoming notification takes focus
        // instead of stacking behind an open popup.
        onCollapseRequested?.invoke()
        _uiState.value = current.copy(notificationAlert = notification)

        if (hasProgress) return

        val duration =
            if (!notification.isActiveCall()) settings.alertDurationMs.value else null
        if (duration != null) {
            notifAlertJob = applicationScope.launch {
                delay(duration)
                dismissNotificationAlert()
            }
        }
    }

    override fun togglePlayPause() = repository.media.togglePlayPause()

    override fun skipNext() = repository.media.skipNext()

    override fun skipPrev() = repository.media.skipPrev()

    override fun sendCustomAction(action: String) = repository.media.sendCustomAction(action)

    override fun openMediaOutputSwitcher() = repository.media.openMediaOutputSwitcher()

    override fun disconnectBluetooth(address: String) = repository.connectivity.disconnectBluetooth(address)

    override fun openUrl(url: String) = repository.system.openUrl(url)

    override fun openMediaApp() = repository.media.openMediaApp()

    override fun seekTo(position: Long) = repository.media.seekTo(position)

    override fun setRingerMode(mode: Int) = repository.system.setRingerMode(mode)

    override fun toggleTorch() = repository.torch.toggleTorch()

    private val _isCallMicMuted = MutableStateFlow(false)
    override val isCallMicMuted: StateFlow<Boolean> = _isCallMicMuted.asStateFlow()

    override fun toggleCallMic() {
        val mute = !_isCallMicMuted.value
        audioManager.isMicrophoneMute = mute
        _isCallMicMuted.value = mute
    }

    private fun unmuteCallMic() {
        if (!_isCallMicMuted.value) return
        audioManager.isMicrophoneMute = false
        _isCallMicMuted.value = false
    }

    override val isChargeLimitOn: StateFlow<Boolean?> = repository.system.isChargeLimitOn

    override fun toggleChargeLimit() = repository.system.toggleChargeLimit()

    override fun turnOffHotspot() = repository.connectivity.turnOffHotspot()

    override fun turnOnBatterySaver() = repository.system.turnOnBatterySaver()

    override fun openBluetoothSettings() {
        activityStarter.postStartActivityDismissingKeyguard(
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
            0,
        )
    }

    override fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        activityStarter.postStartActivityDismissingKeyguard(
            Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            0,
        )
    }

    override fun launchNotificationDismissingKeyguard(event: IslandEvent.Notification) {
        val intent = event.sbn.notification?.contentIntent ?: return
        activityStarter.startPendingIntentDismissingKeyguard(intent)
    }

    override fun setTorchLevel(level: Int) = repository.torch.setLevel(level)

    override fun setTorchLevelTemporary(level: Int) = repository.torch.setLevelTemporary(level)

    override fun copyToClipboard(text: String) = repository.system.copyToClipboard(text)

    override fun copySensitiveToClipboard(text: String) =
        repository.system.copySensitiveToClipboard(text)

    override fun copyUriToClipboard(uri: Uri) = repository.system.copyUriToClipboard(uri)

    override fun removeClipboardItem(id: Long) = repository.system.removeClipboardItem(id)

    override fun switchToApp(taskId: Int) = repository.appTracking.switchToApp(taskId)

    override fun killApp(taskId: Int) = repository.appTracking.killApp(taskId)

    fun onPanelExpandedChanged(expanded: Boolean) {
        panelBlocking = expanded
        _isPanelExpanded.value = expanded
        if (expanded) dismissNotificationAlert()
        updateChipVisibility()
    }

    private fun updateChipVisibility() {
        val current = _uiState.value
        val isLockscreenMediaActive = _isOnKeyguard.value && (settings.isLockscreenMediaEnabled.value || settings.isLockscreenMediaLyricsEnabled.value) && current.events.any { it is IslandEvent.Media }
        val inGameHide = !(_isOnKeyguard.value) && settings.isGamingModeActive.value &&
            current.events.none { it is IslandEvent.Call || it is IslandEvent.Alarm }
        val shouldHide = panelBlocking || inGameHide || (statusBlocking && !isLockscreenMediaActive)
        if (shouldHide && current.islandState == IslandState.CHIP) {
            _uiState.value = current.copy(islandState = IslandState.HIDDEN)
        } else if (!shouldHide && current.events.isNotEmpty() && current.islandState == IslandState.HIDDEN && !current.manuallyHidden) {
            _uiState.value = current.copy(islandState = IslandState.CHIP)
        }
    }

    private fun scheduleAutoDismiss(event: IslandEvent, delayOverride: Long? = null) {
        val ms = delayOverride ?: event.behavior.autoDismissMs ?: return
        val eventId = event.id
        autoDismissJobs[eventId]?.cancel()
        autoDismissJobs[eventId] =
            applicationScope.launch {
                delay(ms)
                val current = _uiState.value.events.find { it.id == eventId } ?: event
                dismissEvent(current)
            }
    }

    private fun resolveByIdOrFallback(
        pinnedId: String?,
        events: List<IslandEvent>,
        current: IslandUiState,
    ): Int {
        if (pinnedId != null) {
            val idx = events.indexOfFirst { it.id == pinnedId }
            if (idx >= 0) return idx
        }
        return current.pinnedEventIndex.coerceAtMost(
            (events.size - 1).coerceAtLeast(0)
        )
    }

    private fun mapIndicationType(type: Int): IslandEvent.KeyguardIndication.IndicationType? =
        when (type) {
            KeyguardIndicationController.AX_TYPE_BIOMETRIC ->
                IslandEvent.KeyguardIndication.IndicationType.BIOMETRIC
            KeyguardIndicationController.AX_TYPE_TRANSIENT ->
                IslandEvent.KeyguardIndication.IndicationType.TRANSIENT
            KeyguardIndicationController.AX_TYPE_TRUST ->
                IslandEvent.KeyguardIndication.IndicationType.TRUST
            KeyguardIndicationController.AX_TYPE_DISCLOSURE ->
                IslandEvent.KeyguardIndication.IndicationType.DISCLOSURE
            KeyguardIndicationController.AX_TYPE_OWNER_INFO ->
                IslandEvent.KeyguardIndication.IndicationType.OWNER_INFO
            KeyguardIndicationController.AX_TYPE_ALIGNMENT ->
                IslandEvent.KeyguardIndication.IndicationType.ALIGNMENT
            KeyguardIndicationController.AX_TYPE_PERSISTENT_UNLOCK ->
                IslandEvent.KeyguardIndication.IndicationType.PERSISTENT_UNLOCK
            else -> null
        }
}

private data class FilteredEventsResult(
    val rawEvents: List<IslandEvent>,
    val onKeyguard: Boolean,
    val kgEnabled: Boolean,
    val lockscreenMediaEnabled: Boolean,
    val isMainEnabled: Boolean,
    val lockscreenMediaLyricsEnabled: Boolean,
    val isDynamicIslandOngoingActive: Boolean,
    val isDynamicIslandCallsActive: Boolean,
    val isDynamicIslandEnabled: Boolean,
    val batteryChipMode: Int,
)
