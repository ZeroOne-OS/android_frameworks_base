/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone.charging

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import org.zeroone.support.charging.ChargingStyle

/** What the lock screen needs to know to show that the phone is charging. Main thread only. */
object ZeroOneChargingState {
    val style = mutableStateOf(ChargingStyle.DEFAULT)
    val charging = mutableStateOf(false)
    val level = mutableIntStateOf(0)

    /** The animation of plugging in is in front of the lock screen. */
    val plugShowing = mutableStateOf(false)

    /** The upper edge of what is at the lower end of the lock screen: the sensor, or a card. */
    val lowerEdge = mutableFloatStateOf(0f)

    /** The lower edge of the clock, the notifications and the rest above; 0 when not known. */
    val contentEdge = mutableFloatStateOf(0f)
}
