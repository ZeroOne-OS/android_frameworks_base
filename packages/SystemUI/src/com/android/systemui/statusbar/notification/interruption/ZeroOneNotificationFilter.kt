/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.notification.interruption

import android.app.Notification
import android.database.ContentObserver
import android.os.Handler
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.service.notification.StatusBarNotification
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.util.settings.SystemSettings
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Shared SystemUI filter for ZeroOne Smart Notification Cooldown and Promo Keyword Mute.
 *
 * <p>Used by both {@link PeekZeroOneFilterSuppressor} (AOSP heads-up) and
 * {@code NotificationIslandManager} (Dynamic Island alerts). Tracks allowed notification stamps
 * per package so repeated evaluations of the same notification (unlogged + logged heads-up check,
 * or Dynamic Island + HeadsUpCoordinator) never self-trigger cooldown on the first alert.
 */
@SysUISingleton
class ZeroOneNotificationFilter @Inject constructor(
    @Main private val mainHandler: Handler,
    private val systemSettings: SystemSettings,
) {
    @Volatile private var initialized = false
    @Volatile private var cooldownSec: Int = 0
    @Volatile private var muteKeywords: List<String> = emptyList()
    @Volatile private var exemptPackages: Set<String> = emptySet()

    private data class AllowedRecord(val stamp: String, val uptimeMs: Long)
    private val lastAllowedByPkg = ConcurrentHashMap<String, AllowedRecord>()

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refresh()
        }
    }

    init {
        refresh()
    }

    fun init() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            initialized = true
            refresh()
            listOf(
                Settings.System.ZEROONE_NOTIF_COOLDOWN_SEC,
                Settings.System.ZEROONE_NOTIF_MUTE_KEYWORDS,
                Settings.System.ZEROONE_NOTIF_COOLDOWN_EXEMPT,
            ).forEach { key ->
                systemSettings.registerContentObserverForUserSync(
                    key,
                    false,
                    observer,
                    UserHandle.USER_ALL,
                )
            }
        }
    }

    private fun refresh() {
        val cd = systemSettings.getIntForUser(
            Settings.System.ZEROONE_NOTIF_COOLDOWN_SEC,
            0,
            UserHandle.USER_CURRENT,
        ).coerceIn(0, 300)
        val kwRaw = systemSettings.getStringForUser(
            Settings.System.ZEROONE_NOTIF_MUTE_KEYWORDS,
            UserHandle.USER_CURRENT,
        ).orEmpty()
        val exRaw = systemSettings.getStringForUser(
            Settings.System.ZEROONE_NOTIF_COOLDOWN_EXEMPT,
            UserHandle.USER_CURRENT,
        ).orEmpty()

        cooldownSec = cd
        muteKeywords = kwRaw.split("|")
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.length >= 2 }
        exemptPackages = exRaw.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        if (cd == 0) {
            lastAllowedByPkg.clear()
        }
    }

    fun isExemptNotification(sbn: StatusBarNotification): Boolean {
        val notif = sbn.notification ?: return true
        val cat = notif.category
        if (cat == Notification.CATEGORY_CALL ||
            cat == Notification.CATEGORY_ALARM ||
            notif.fullScreenIntent != null ||
            sbn.isOngoing ||
            (notif.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        ) {
            return true
        }
        val extras = notif.extras
        if (extras != null && (extras.containsKey(Notification.EXTRA_ANSWER_INTENT) ||
                extras.containsKey(Notification.EXTRA_DECLINE_INTENT) ||
                extras.containsKey(Notification.EXTRA_HANG_UP_INTENT))
        ) {
            return true
        }
        return false
    }

    fun matchesMuteKeyword(sbn: StatusBarNotification): Boolean {
        val kws = muteKeywords
        if (kws.isEmpty()) return false
        if (isExemptNotification(sbn)) return false
        val extras = sbn.notification?.extras ?: return false
        val sb = StringBuilder()
        extras.getCharSequence(Notification.EXTRA_TITLE)?.let { sb.append(it).append(' ') }
        extras.getCharSequence(Notification.EXTRA_TEXT)?.let { sb.append(it).append(' ') }
        extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.let { sb.append(it) }
        if (sb.isEmpty()) return false
        val hay = sb.toString().lowercase(Locale.ROOT)
        return kws.any { hay.contains(it) }
    }

    /**
     * Returns true if this notification's visual popup (heads-up / Dynamic Island) should be
     * suppressed by either keyword mute or package cooldown.
     */
    fun shouldSuppressPopup(sbn: StatusBarNotification): Boolean {
        if (isExemptNotification(sbn)) return false
        if (matchesMuteKeyword(sbn)) return true

        val cd = cooldownSec
        if (cd <= 0) return false

        val notif = sbn.notification ?: return false
        val pkg = sbn.packageName ?: return false
        if (pkg in exemptPackages) return false

        val now = SystemClock.uptimeMillis()
        val windowMs = cd * 1000L
        val prev = lastAllowedByPkg[pkg]

        // Group summaries must not start a cooldown window, but if the package is already in
        // cooldown (after a child alert), suppress the summary too so HeadsUpCoordinator does
        // not transfer the summary's heads-up onto a cooled-down child.
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
            return prev != null && (now - prev.uptimeMs) < windowMs
        }

        val stamp = "${sbn.key}@${sbn.postTime}"
        if (prev != null) {
            if (prev.stamp == stamp) {
                // Same notification being evaluated by both AOSP HUN & Dynamic Island
                return false
            }
            if ((now - prev.uptimeMs) < windowMs) {
                return true
            }
        }
        lastAllowedByPkg[pkg] = AllowedRecord(stamp, now)
        return false
    }
}
