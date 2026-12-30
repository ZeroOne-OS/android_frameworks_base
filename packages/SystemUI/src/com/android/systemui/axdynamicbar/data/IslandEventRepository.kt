package com.android.systemui.axdynamicbar.data

import android.util.Log
import com.android.systemui.axdynamicbar.data.source.AospChipIslandManager
import com.android.systemui.axdynamicbar.data.source.AppTrackingIslandManager
import com.android.systemui.axdynamicbar.data.source.BiometricIslandManager
import com.android.systemui.axdynamicbar.data.source.ConnectivityIslandManager
import com.android.systemui.axdynamicbar.data.source.MediaIslandManager
import com.android.systemui.axdynamicbar.data.source.NotificationIslandManager
import com.android.systemui.axdynamicbar.data.source.PrivacyIslandManager
import com.android.systemui.axdynamicbar.data.source.SystemIslandManager
import com.android.systemui.axdynamicbar.data.source.TorchIslandManager
import com.android.systemui.axdynamicbar.domain.AxDynamicBarSettings
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.dagger.SysUISingleton
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@SysUISingleton
class IslandEventRepository
@Inject
constructor(
    val media: MediaIslandManager,
    val connectivity: ConnectivityIslandManager,
    val system: SystemIslandManager,
    val notification: NotificationIslandManager,
    val appTracking: AppTrackingIslandManager,
    val torch: TorchIslandManager,
    val biometric: BiometricIslandManager,
    val privacy: PrivacyIslandManager,
    val aospChip: AospChipIslandManager,
    private val settings: AxDynamicBarSettings,
) {
    companion object {
        private const val TAG = "IslandEventRepository"
    }

    @Volatile private var listenersStarted = false

    private val _indicationEvents =
        MutableStateFlow<Map<String, IslandEvent.KeyguardIndication>>(emptyMap())

    fun updateIndicationEvent(event: IslandEvent.KeyguardIndication) {
        _indicationEvents.update { it + (event.indicationType.name to event) }
    }

    fun clearIndicationEvent(type: IslandEvent.KeyguardIndication.IndicationType) {
        _indicationEvents.update { it - type.name }
    }

    fun clearAllIndicationEvents() {
        _indicationEvents.value = emptyMap()
    }

    val events: Flow<List<IslandEvent>> = buildEventsFlow()

    private val disabled get() = settings.disabledEventTypes.value

    private fun isTypeEnabled(typeId: String): Boolean = typeId !in disabled

    fun startListening() {
        if (listenersStarted) return
        listenersStarted = true
        Log.d(TAG, "Starting event listeners")
        syncListeners()
    }

    fun stopListening() {
        if (!listenersStarted) return
        listenersStarted = false
        Log.d(TAG, "Stopping event listeners")
        media.stopListening()
        // Each source runs on its own switch, so each one is stopped on its own as well.
        connectivity.stopBluetooth()
        connectivity.stopHotspot()
        connectivity.stopVpn()
        system.stopCharging()
        system.stopRinger()
        system.stopClipboard()
        notification.stopListening()
        torch.stopListening()
        appTracking.stopListening()
        biometric.stopListening()
        privacy.stopListening()
    }

    fun refreshListeners() {
        if (!listenersStarted) return
        syncListeners()
    }

    /**
     * Runs exactly the sources that something shows: the chip beside the clock takes all of them,
     * the centered island those in [IslandEvent.CENTER_TYPES], the lockscreen its media.
     */
    private fun syncListeners() {
        syncDisabledTypes()

        val side = settings.isEnabled.value
        val center = settings.isDynamicIslandEnabled.value
        val lockscreenMedia =
            settings.isLockscreenMediaEnabled.value || settings.isLockscreenMediaLyricsEnabled.value

        fun run(wanted: Boolean, start: () -> Unit, stop: () -> Unit) =
            if (wanted) start() else stop()

        run(
            (side && isTypeEnabled("media")) || lockscreenMedia,
            media::startListening,
            media::stopListening,
        )
        run(
            (side || center) && isTypeEnabled("bluetooth"),
            connectivity::startBluetooth,
            connectivity::stopBluetooth,
        )
        run(
            (side || center) && isTypeEnabled("hotspot"),
            connectivity::startHotspot,
            connectivity::stopHotspot,
        )
        run(side && isTypeEnabled("vpn"), connectivity::startVpn, connectivity::stopVpn)
        run(
            (side || center) && isTypeEnabled("charging"),
            system::startCharging,
            system::stopCharging,
        )
        run(side && isTypeEnabled("ringer"), system::startRinger, system::stopRinger)
        run(
            (side || center) && isTypeEnabled("clipboard"),
            system::startClipboard,
            system::stopClipboard,
        )
        run(side || center, notification::startListening, notification::stopListening)
        run(
            side && isTypeEnabled("app_switch"),
            appTracking::startListening,
            appTracking::stopListening,
        )
        run(side && isTypeEnabled("torch"), torch::startListening, torch::stopListening)
        run(
            side && isTypeEnabled("biometric_unlock"),
            biometric::startListening,
            biometric::stopListening,
        )
        run(side && isTypeEnabled("privacy"), privacy::startListening, privacy::stopListening)
    }

    private fun syncDisabledTypes() {
        notification.disabledTypes = disabled
    }

    private fun buildEventsFlow(): Flow<List<IslandEvent>> {

        val sportsGroup = notification.sportsEvents.map { sports ->
            if (!isTypeEnabled("sports")) emptyList() else sports
        }
        val tripAndOtpGroup = combine(
            notification.tripEvents,
            notification.navigationEvents,
            notification.missedCallEvents,
            notification.otpEvent,
        ) { trips, navigation, missedCalls, otp ->
            (if (isTypeEnabled("trip")) trips else emptyList()) +
                (if (isTypeEnabled("navigation")) navigation else emptyList()) +
                (if (isTypeEnabled("call")) missedCalls else emptyList()) +
                listOfNotNull(otp?.takeIf { isTypeEnabled("otp") })
        }
        val promotedGroup = combine(
            notification.promotedOngoingEvents,
            sportsGroup,
            tripAndOtpGroup,
            settings.isDynamicIslandOngoingActive,
        ) { promoted, sports, tripAndOtp, isDynamicIslandOngoingActive ->
            (if (isTypeEnabled("promoted_ongoing") || isDynamicIslandOngoingActive) promoted else emptyList()) +
                sports +
                tripAndOtp
        }
        val highGroup = combine(
            notification.callEvents,
            torch.torchEvent,
            biometric.biometricEvent,
            settings.isDynamicIslandCallsActive,
        ) { call, t, bio, isDynamicIslandCallsActive ->
            val calls =
                if (isTypeEnabled("call") || isDynamicIslandCallsActive) call else emptyList()
            // Blink flashlight on call toggles the torch at the configured rate. Each on
            // transition shows up as a new "torch" event, which re-pins the chip and resets
            // its state several times a second, so the call can't be answered or declined.
            val ringing = calls.any { it.callType == "Phone:incoming" }
            calls +
                listOfNotNull(
                    t?.takeIf { isTypeEnabled("torch") && !ringing },
                    bio?.takeIf { isTypeEnabled("biometric_unlock") },
                )
        }

        val isLockscreenMediaActiveFlow = combine(
            settings.isLockscreenMediaEnabled,
            settings.isLockscreenMediaLyricsEnabled
        ) { lockscreenMedia, lockscreenLyrics ->
            lockscreenMedia || lockscreenLyrics
        }

        val activeMediaEventFlow = combine(
            media.mediaEvent,
            isLockscreenMediaActiveFlow
        ) { m, lockscreenMediaActive ->
            m?.takeIf { isTypeEnabled("media") || lockscreenMediaActive }
        }

        val batteryEvents =
            combine(system.chargingEvent, system.lowBatteryEvent) { charging, low ->
                if (isTypeEnabled("charging")) listOfNotNull(charging, low) else emptyList()
            }

        val midGroup =
            combine(
                activeMediaEventFlow,
                connectivity.bluetoothEvent,
                connectivity.hotspotEvent,
                batteryEvents,
                notification.alarmEvent,
            ) { m, bt, hotspot, battery, alarm ->
                listOfNotNull(
                    m,
                    bt?.takeIf { isTypeEnabled("bluetooth") },
                    hotspot?.takeIf { isTypeEnabled("hotspot") },
                    alarm?.takeIf { isTypeEnabled("alarm") },
                ) + battery
            }
        val lowGroupA =
            combine(
                notification.timerEvent,
                notification.stopwatchEvent,
                system.ringerEvent,
                connectivity.vpnEvent,
                system.clipboardEvent,
            ) { timer, stopwatch, ringer, vpn, clipboard ->
                listOfNotNull(
                    timer?.takeIf { isTypeEnabled("timer") },
                    stopwatch?.takeIf { isTypeEnabled("stopwatch") },
                    ringer?.takeIf { isTypeEnabled("ringer") },
                    vpn?.takeIf { isTypeEnabled("vpn") },
                    clipboard?.takeIf { isTypeEnabled("clipboard") },
                )
            }

        val lowGroup =
            combine(
                lowGroupA,
                appTracking.appSwitchEvent,
                notification.audioRecordingEvent,
                privacy.privacyEvent,
            ) { a, appSwitch, audioRec, priv ->
                a + listOfNotNull(
                    appSwitch?.takeIf { isTypeEnabled("app_switch") },
                    audioRec?.takeIf { isTypeEnabled("audio_recording") },
                    priv?.takeIf { isTypeEnabled("privacy") },
                )
            }
        val transientGroup = combine(midGroup, lowGroup) { mid, low -> mid + low }

        val indicationGroup = _indicationEvents.map { it.values.toList() }

        val allEvents = combine(
            highGroup,
            transientGroup,
            promotedGroup,
            indicationGroup,
            aospChip.snapshot,
        ) { high, transient, promoted, indication, aosp ->
            val transientFiltered =
                if (aosp.hasChronometerChip) {
                    transient.filterNot { it is IslandEvent.Timer || it is IslandEvent.Stopwatch }
                } else {
                    transient
                }
            val promotedFiltered =
                promoted.filterNot {
                    it is IslandEvent.PromotedOngoing && it.sbn.key in aosp.notificationKeys
                }
            high + transientFiltered + promotedFiltered + indication + aosp.events
        }

        return allEvents.map { events ->
            events.sorted()
        }.distinctUntilChanged { old, new ->
            old.size == new.size && old.indices.all { i ->
                old[i].withoutDrawables() == new[i].withoutDrawables()
            }
        }
    }
}
