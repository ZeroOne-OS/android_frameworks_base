/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.systemstatusicons.policy.data.repository

import com.android.systemui.dagger.SysUISingleton
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What [com.android.systemui.statusbar.phone.PhoneStatusBarPolicy] knows about the icons that
 * Google's Compose status icons do not have. It keeps following them for the old icon views, so
 * there is no second set of listeners.
 */
@SysUISingleton
class PolicyIconsRepository @Inject constructor() {
    /** Whether NFC is on. */
    val isNfcEnabled = MutableStateFlow(false)

    /** Whether the app in front is kept off the network. */
    val isFirewallActive = MutableStateFlow(false)

    /** Whether rotation is locked to portrait (true) or landscape (false), null when unlocked. */
    val rotationLockedToPortrait = MutableStateFlow<Boolean?>(null)

    /** Battery level of the connected Bluetooth device, or -1 to not show one. */
    val bluetoothBatteryLevel = MutableStateFlow(-1)
}
