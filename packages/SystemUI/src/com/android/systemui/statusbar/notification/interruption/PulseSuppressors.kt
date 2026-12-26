/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.notification.interruption

import android.app.Notification
import android.os.UserHandle
import android.provider.Settings
import com.android.systemui.plugins.statusbar.StatusBarStateController
import com.android.systemui.statusbar.notification.collection.NotificationEntry
import com.android.systemui.statusbar.notification.headsup.AlertModel
import com.android.systemui.statusbar.notification.headsup.HeadsUpManager
import com.android.systemui.statusbar.notification.headsup.OnHeadsUpChangedListener
import com.android.systemui.statusbar.notification.interruption.VisualInterruptionType.PULSE
import com.android.systemui.util.settings.SystemSettings
import com.android.systemui.util.time.SystemClock

private fun NotificationEntry.isCallOrAlarm(): Boolean {
    val notification = sbn.notification
    return notification.fullScreenIntent != null ||
        notification.category == Notification.CATEGORY_CALL ||
        notification.category == Notification.CATEGORY_ALARM ||
        notification.isStyle(Notification.CallStyle::class.java)
}

/**
 * Keeps the screen off when a notification changes shortly after it was shown on the ambient
 * display, such as the next messages of a chat. It still makes its sound and is on the lock screen.
 */
class PulseRecentlyShownSuppressor(
    private val headsUpManager: HeadsUpManager,
    private val statusBarStateController: StatusBarStateController,
    private val systemClock: SystemClock,
) :
    VisualInterruptionFilter(types = setOf(PULSE), reason = "was just shown on the ambient display") {

    private val endedAt = HashMap<String, Long>()

    override fun start() {
        headsUpManager.addListener(
            object : OnHeadsUpChangedListener {
                override fun onHeadsUpStateChanged(alert: AlertModel, isHeadsUp: Boolean) {
                    val now = systemClock.elapsedRealtime()
                    endedAt.values.removeIf { now - it >= QUIET_TIME_MS }
                    if (isHeadsUp || !statusBarStateController.isDozing) {
                        endedAt.remove(alert.key)
                    } else {
                        endedAt[alert.key] = now
                    }
                }
            }
        )
    }

    override fun shouldSuppress(entry: NotificationEntry): Boolean {
        val ended = endedAt[entry.key] ?: return false
        return systemClock.elapsedRealtime() - ended < QUIET_TIME_MS && !entry.isCallOrAlarm()
    }

    private companion object {
        const val QUIET_TIME_MS = 10_000L
    }
}

/** With the setting on, only people, calls, alarms and reminders turn the screen on. */
class PulseImportantOnlySuppressor(private val systemSettings: SystemSettings) :
    VisualInterruptionFilter(types = setOf(PULSE), reason = "not important enough to pulse") {

    override fun shouldSuppress(entry: NotificationEntry): Boolean {
        val importantOnly =
            systemSettings.getIntForUser(
                Settings.System.ZEROONE_PULSE_IMPORTANT_ONLY,
                0,
                UserHandle.USER_CURRENT,
            ) != 0
        return importantOnly &&
            !entry.ranking.isConversation &&
            entry.sbn.notification.category !in IMPORTANT_CATEGORIES &&
            !entry.isCallOrAlarm()
    }

    private companion object {
        val IMPORTANT_CATEGORIES =
            setOf(
                Notification.CATEGORY_MESSAGE,
                Notification.CATEGORY_MISSED_CALL,
                Notification.CATEGORY_REMINDER,
                Notification.CATEGORY_EVENT,
            )
    }
}
