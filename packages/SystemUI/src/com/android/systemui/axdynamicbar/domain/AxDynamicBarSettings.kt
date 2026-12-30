package com.android.systemui.axdynamicbar.domain

import android.database.ContentObserver
import android.os.Handler
import android.os.UserHandle
import android.provider.Settings
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.shared.EVENT_TYPE_IDS
import com.android.systemui.axdynamicbar.shared.IslandLook
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.util.settings.SecureSettings
import com.android.systemui.util.settings.SystemSettings
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

@SysUISingleton
class AxDynamicBarSettings @Inject constructor(
    @Main private val mainHandler: Handler,
    private val secureSettings: SecureSettings,
    private val systemSettings: SystemSettings,
) {
    companion object {
        const val KEY_ENABLED = "ax_dynamic_bar_enabled"
        const val KEY_EVENTS = "ax_dynamic_bar_events"
        const val KEY_KEYGUARD_ENABLED = "ax_dynamic_bar_keyguard_enabled"
        const val KEY_LOCKSCREEN_MEDIA_ENABLED = "ax_dynamic_bar_lockscreen_media_enabled"
        const val KEY_LOCKSCREEN_MEDIA_LYRICS_ENABLED = "ax_dynamic_bar_lockscreen_media_lyrics_enabled"
        const val KEY_KEYGUARD_BATTERY_CHIP_MODE = "ax_dynamic_bar_keyguard_battery_chip_mode"
        const val KEY_COMPACT_NOTIFICATIONS = "ax_dynamic_bar_compact_notifications"
        const val KEY_CHIP_STYLE = "ax_dynamic_bar_chip_style"
        const val KEY_THEME = "ax_dynamic_bar_theme"
        const val KEY_LOOK = IslandLook.KEY
        const val KEY_EXCLUDED_APPS = "ax_dynamic_bar_excluded_apps"
        const val KEY_ALERT_TIMEOUT = "ax_dynamic_bar_alert_timeout"
        const val KEY_NOTIF_ALERT_STYLE = "ax_dynamic_bar_notif_style"
        const val KEY_OPEN_ANIM_STYLE = "ax_dynamic_bar_open_anim"
        const val KEY_MEDIA_PILL_GESTURES = "ax_dynamic_bar_media_gestures"
        const val KEY_TORCH_SWIPE_DIM = "ax_dynamic_bar_torch_swipe"
        const val KEY_EXPRESSIVE_MEDIA = "ax_dynamic_bar_expressive_media"
        const val KEY_ALERT_CORNER_RADIUS = "ax_dynamic_bar_alert_corner_dp"
        const val KEY_ALERT_SHOW_ACTIONS = "ax_dynamic_bar_alert_show_actions"
        const val KEY_ALERT_SHOW_APP_NAME = "ax_dynamic_bar_alert_show_app_name"
        const val KEY_GAMING_MODE_ACTIVE = "ax_gaming_mode_active"
        const val DEFAULT_ALERT_TIMEOUT_MS = 4500L
        const val MIN_ALERT_TIMEOUT_MS = 2000L
        const val MAX_ALERT_TIMEOUT_MS = 10000L
    }

    private val _isEnabled = MutableStateFlow(false)
    @get:JvmName("getIsEnabled") val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _isGamingModeActive = MutableStateFlow(false)
    val isGamingModeActive: StateFlow<Boolean> = _isGamingModeActive.asStateFlow()

    private val _isKeyguardEnabled = MutableStateFlow(true)
    val isKeyguardEnabled: StateFlow<Boolean> = _isKeyguardEnabled.asStateFlow()

    private val _isLockscreenMediaEnabled = MutableStateFlow(false)
    val isLockscreenMediaEnabled: StateFlow<Boolean> = _isLockscreenMediaEnabled.asStateFlow()

    private val _isLockscreenMediaLyricsEnabled = MutableStateFlow(false)
    val isLockscreenMediaLyricsEnabled: StateFlow<Boolean> = _isLockscreenMediaLyricsEnabled.asStateFlow()

    private val _keyguardBatteryChipMode = MutableStateFlow(1)
    val keyguardBatteryChipMode: StateFlow<Int> = _keyguardBatteryChipMode.asStateFlow()

    private val _compactNotifications = MutableStateFlow(true)
    val compactNotifications: StateFlow<Boolean> = _compactNotifications.asStateFlow()

    private val _chipStyle = MutableStateFlow(0)
    val chipStyle: StateFlow<Int> = _chipStyle.asStateFlow()

    private val _islandTheme = MutableStateFlow(0)
    val islandTheme: StateFlow<Int> = _islandTheme.asStateFlow()

    private val _isDynamicIslandEnabled = MutableStateFlow(false)
    val isDynamicIslandEnabled: StateFlow<Boolean> = _isDynamicIslandEnabled.asStateFlow()

    private val _isDynamicIslandOngoingActive = MutableStateFlow(false)
    val isDynamicIslandOngoingActive: StateFlow<Boolean> = _isDynamicIslandOngoingActive.asStateFlow()

    private val _isDynamicIslandCallsActive = MutableStateFlow(false)
    val isDynamicIslandCallsActive: StateFlow<Boolean> = _isDynamicIslandCallsActive.asStateFlow()

    private val _isDynamicIslandScreenRecordingActive = MutableStateFlow(false)
    val isDynamicIslandScreenRecordingActive: StateFlow<Boolean> =
        _isDynamicIslandScreenRecordingActive.asStateFlow()

    private val _disabledEventTypes = MutableStateFlow<Set<String>>(emptySet())
    val disabledEventTypes: StateFlow<Set<String>> = _disabledEventTypes.asStateFlow()

    private val _excludedPackages = MutableStateFlow<Set<String>>(emptySet())
    val excludedPackages: StateFlow<Set<String>> = _excludedPackages.asStateFlow()

    private val _alertDurationMs = MutableStateFlow(DEFAULT_ALERT_TIMEOUT_MS)
    val alertDurationMs: StateFlow<Long> = _alertDurationMs.asStateFlow()

    private val _notifAlertStyle = MutableStateFlow(0)
    val notifAlertStyle: StateFlow<Int> = _notifAlertStyle.asStateFlow()

    private val _openAnimStyle = MutableStateFlow(0)
    val openAnimStyle: StateFlow<Int> = _openAnimStyle.asStateFlow()

    private val _mediaPillGestures = MutableStateFlow(true)
    val mediaPillGestures: StateFlow<Boolean> = _mediaPillGestures.asStateFlow()

    private val _torchSwipeDim = MutableStateFlow(true)
    val torchSwipeDim: StateFlow<Boolean> = _torchSwipeDim.asStateFlow()

    private val _expressiveMedia = MutableStateFlow(true)
    val expressiveMedia: StateFlow<Boolean> = _expressiveMedia.asStateFlow()

    private val _alertCornerRadiusDp = MutableStateFlow(-1)
    val alertCornerRadiusDp: StateFlow<Int> = _alertCornerRadiusDp.asStateFlow()

    private val _alertShowActions = MutableStateFlow(true)
    val alertShowActions: StateFlow<Boolean> = _alertShowActions.asStateFlow()

    private val _alertShowAppName = MutableStateFlow(true)
    val alertShowAppName: StateFlow<Boolean> = _alertShowAppName.asStateFlow()

    private val _areLyricsShowingOnLockscreen = MutableStateFlow(false)
    val areLyricsShowingOnLockscreen: StateFlow<Boolean> = _areLyricsShowingOnLockscreen.asStateFlow()

    @Volatile private var notificationListenerActive = false
    @Volatile var activeMediaPackageProvider: (() -> String?)? = null

    fun setAreLyricsShowingOnLockscreen(showing: Boolean) {
        _areLyricsShowingOnLockscreen.value = showing
    }

    fun setNotificationListenerActive(active: Boolean) {
        notificationListenerActive = active
    }

    fun isNotificationListenerActive(): Boolean = notificationListenerActive

    init {
        refresh()
    }

    private val settingsObserver =
        object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                refresh()
            }
        }

    private var initialized = false

    fun init() {
        if (initialized) return
        initialized = true
        refresh()
        secureSettings.registerContentObserverForUserSync(
            KEY_ENABLED,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        secureSettings.registerContentObserverForUserSync(
            KEY_EVENTS,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        secureSettings.registerContentObserverForUserSync(
            KEY_KEYGUARD_ENABLED,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        secureSettings.registerContentObserverForUserSync(
            KEY_LOCKSCREEN_MEDIA_ENABLED,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        secureSettings.registerContentObserverForUserSync(
            KEY_LOCKSCREEN_MEDIA_LYRICS_ENABLED,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        secureSettings.registerContentObserverForUserSync(
            KEY_KEYGUARD_BATTERY_CHIP_MODE,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        secureSettings.registerContentObserverForUserSync(
            KEY_COMPACT_NOTIFICATIONS,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        secureSettings.registerContentObserverForUserSync(
            KEY_CHIP_STYLE,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        secureSettings.registerContentObserverForUserSync(
            KEY_THEME,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        secureSettings.registerContentObserverForUserSync(
            KEY_EXCLUDED_APPS,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        secureSettings.registerContentObserverForUserSync(
            KEY_ALERT_TIMEOUT,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        listOf(
            KEY_LOOK,
            KEY_NOTIF_ALERT_STYLE,
            KEY_OPEN_ANIM_STYLE,
            KEY_MEDIA_PILL_GESTURES,
            KEY_TORCH_SWIPE_DIM,
            KEY_EXPRESSIVE_MEDIA,
            KEY_ALERT_CORNER_RADIUS,
            KEY_ALERT_SHOW_ACTIONS,
            KEY_ALERT_SHOW_APP_NAME,
            KEY_GAMING_MODE_ACTIVE,
        ).forEach { key ->
            secureSettings.registerContentObserverForUserSync(
                key,
                false,
                settingsObserver,
                UserHandle.USER_ALL,
            )
        }
        systemSettings.registerContentObserverForUserSync(
            Settings.System.STATUS_BAR_SHOW_DYNAMIC_ISLAND,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        systemSettings.registerContentObserverForUserSync(
            Settings.System.STATUS_BAR_DYNAMIC_ISLAND_ONGOING_ACTIVITIES,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        systemSettings.registerContentObserverForUserSync(
            Settings.System.STATUS_BAR_DYNAMIC_ISLAND_CALLS,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        systemSettings.registerContentObserverForUserSync(
            Settings.System.STATUS_BAR_DYNAMIC_ISLAND_SCREEN_RECORDING,
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
    }

    fun destroy() {
        if (!initialized) return
        initialized = false
        secureSettings.getContentResolver().unregisterContentObserver(settingsObserver)
        systemSettings.getContentResolver().unregisterContentObserver(settingsObserver)
    }

    private fun refresh() {
        _isEnabled.value =
            secureSettings.getIntForUser(KEY_ENABLED, 0, UserHandle.USER_CURRENT) == 1
        _isGamingModeActive.value =
            secureSettings.getIntForUser(KEY_GAMING_MODE_ACTIVE, 0, UserHandle.USER_CURRENT) == 1
        _isKeyguardEnabled.value =
            secureSettings.getIntForUser(KEY_KEYGUARD_ENABLED, 1, UserHandle.USER_CURRENT) == 1
        _isLockscreenMediaEnabled.value =
            secureSettings.getIntForUser(KEY_LOCKSCREEN_MEDIA_ENABLED, 0, UserHandle.USER_CURRENT) == 1
        _isLockscreenMediaLyricsEnabled.value =
            secureSettings.getIntForUser(KEY_LOCKSCREEN_MEDIA_LYRICS_ENABLED, 0, UserHandle.USER_CURRENT) == 1
        _keyguardBatteryChipMode.value =
            secureSettings.getIntForUser(KEY_KEYGUARD_BATTERY_CHIP_MODE, 1, UserHandle.USER_CURRENT)
        _compactNotifications.value =
            secureSettings.getIntForUser(KEY_COMPACT_NOTIFICATIONS, 1, UserHandle.USER_CURRENT) == 1
        _chipStyle.value =
            secureSettings.getIntForUser(KEY_CHIP_STYLE, 0, UserHandle.USER_CURRENT)
        _islandTheme.value =
            IslandLook.themeFor(
                    look =
                        IslandLook.fromId(
                            secureSettings.getIntForUser(KEY_LOOK, 0, UserHandle.USER_CURRENT)
                        ),
                    themeId = secureSettings.getIntForUser(KEY_THEME, 0, UserHandle.USER_CURRENT),
                )
                .id

        val diEnabled = systemSettings.getIntForUser(Settings.System.STATUS_BAR_SHOW_DYNAMIC_ISLAND, 0, UserHandle.USER_CURRENT) == 1
        _isDynamicIslandEnabled.value = diEnabled
        val ongoingEnabled = systemSettings.getIntForUser(Settings.System.STATUS_BAR_DYNAMIC_ISLAND_ONGOING_ACTIVITIES, 1, UserHandle.USER_CURRENT) == 1
        _isDynamicIslandOngoingActive.value = diEnabled && ongoingEnabled

        val callsEnabled = systemSettings.getIntForUser(Settings.System.STATUS_BAR_DYNAMIC_ISLAND_CALLS, 1, UserHandle.USER_CURRENT) == 1
        _isDynamicIslandCallsActive.value = diEnabled && callsEnabled

        val screenRecordingEnabled =
            systemSettings.getIntForUser(
                Settings.System.STATUS_BAR_DYNAMIC_ISLAND_SCREEN_RECORDING,
                1,
                UserHandle.USER_CURRENT,
            ) == 1
        _isDynamicIslandScreenRecordingActive.value = diEnabled && screenRecordingEnabled

        val json = secureSettings.getStringForUser(KEY_EVENTS, UserHandle.USER_CURRENT) ?: ""
        _disabledEventTypes.value =
            try {
                if (json.isBlank()) emptySet()
                else {
                    val arr = JSONArray(json)
                    (0 until arr.length()).mapNotNull { arr.optString(it) }.toSet()
                }
            } catch (_: Exception) {
                emptySet()
            }

        val excludedRaw =
            secureSettings.getStringForUser(KEY_EXCLUDED_APPS, UserHandle.USER_CURRENT) ?: ""
        _excludedPackages.value =
            if (excludedRaw.isBlank()) emptySet()
            else excludedRaw.split('|').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

        val timeoutMs =
            secureSettings.getIntForUser(
                KEY_ALERT_TIMEOUT,
                DEFAULT_ALERT_TIMEOUT_MS.toInt(),
                UserHandle.USER_CURRENT,
            ).toLong().coerceIn(MIN_ALERT_TIMEOUT_MS, MAX_ALERT_TIMEOUT_MS)
        _alertDurationMs.value = timeoutMs

        _notifAlertStyle.value =
            secureSettings.getIntForUser(KEY_NOTIF_ALERT_STYLE, 0, UserHandle.USER_CURRENT).coerceIn(0, 4)
        _openAnimStyle.value =
            secureSettings.getIntForUser(KEY_OPEN_ANIM_STYLE, 0, UserHandle.USER_CURRENT).coerceIn(0, 2)
        _mediaPillGestures.value =
            secureSettings.getIntForUser(KEY_MEDIA_PILL_GESTURES, 1, UserHandle.USER_CURRENT) == 1
        _torchSwipeDim.value =
            secureSettings.getIntForUser(KEY_TORCH_SWIPE_DIM, 1, UserHandle.USER_CURRENT) == 1
        _expressiveMedia.value =
            secureSettings.getIntForUser(KEY_EXPRESSIVE_MEDIA, 1, UserHandle.USER_CURRENT) == 1
        val cornerRaw =
            secureSettings.getIntForUser(KEY_ALERT_CORNER_RADIUS, -1, UserHandle.USER_CURRENT)
        _alertCornerRadiusDp.value = if (cornerRaw < 0) -1 else cornerRaw.coerceIn(8, 36)
        _alertShowActions.value =
            secureSettings.getIntForUser(KEY_ALERT_SHOW_ACTIONS, 1, UserHandle.USER_CURRENT) == 1
        _alertShowAppName.value =
            secureSettings.getIntForUser(KEY_ALERT_SHOW_APP_NAME, 1, UserHandle.USER_CURRENT) == 1
    }

    fun isPackageExcluded(packageName: String?): Boolean =
        !packageName.isNullOrEmpty() && packageName in _excludedPackages.value

    fun isEventEnabled(event: IslandEvent): Boolean {
        val typeId = EVENT_TYPE_IDS[event::class.java] ?: return true
        return typeId !in _disabledEventTypes.value
    }

    fun isNotificationEventsActive(): Boolean =
        (_isEnabled.value || _isDynamicIslandEnabled.value) &&
            "notification" !in _disabledEventTypes.value

    fun isCallEventsActive(): Boolean =
        (_isEnabled.value && "call" !in _disabledEventTypes.value) ||
            _isDynamicIslandCallsActive.value

    fun isKeyguardBiometricUnlockEventsActive(): Boolean =
        _isEnabled.value && _isKeyguardEnabled.value &&
            "biometric_unlock" !in _disabledEventTypes.value
}

/**
 * Stock lockscreen media stays up only when the dynamic bar is not the lockscreen player.
 * The bar setting is the Secure int written by ZeroOne Hub.
 */
fun SecureSettings.allowsStockLockscreenMediaPlayer(): Boolean {
    val dynamicBarMedia =
        getIntForUser(
            AxDynamicBarSettings.KEY_LOCKSCREEN_MEDIA_ENABLED,
            0,
            UserHandle.USER_CURRENT,
        ) == 1
    return !dynamicBarMedia &&
        getBoolForUser(Settings.Secure.MEDIA_CONTROLS_LOCK_SCREEN, true, UserHandle.USER_CURRENT)
}
