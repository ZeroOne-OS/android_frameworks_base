/*
 * SPDX-FileCopyrightText: AxionOS Project
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.statusbar.policy.networkspeed

import org.zeroone.support.speed.SpeedLook
import org.zeroone.support.speed.SpeedTraffic

/** What the network speed indicator shows now, and how. */
data class NetworkSpeedIconState(
    val traffic: SpeedTraffic,
    val look: SpeedLook,
    private var shown: Boolean,
) {
    fun isVisible(): Boolean = shown

    fun setVisible(visible: Boolean) {
        shown = visible
    }
}
