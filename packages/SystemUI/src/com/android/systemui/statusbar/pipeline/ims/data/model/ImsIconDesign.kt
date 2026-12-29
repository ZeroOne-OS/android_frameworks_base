/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.pipeline.ims.data.model

/**
 * The looks of the dedicated VoLTE, VoNR and VoWiFi icons. The values are stored in the settings
 * and listed in status_bar_ims_icon_design_values.
 */
enum class ImsIconDesign(val value: Int) {
    /** The name in two lines, "Vo" above "LTE". */
    TWO_LINES(0),
    /** A handset next to the network that carries the call. */
    HANDSET(1);

    companion object {
        @JvmField val DEFAULT = TWO_LINES

        fun fromSetting(value: Int): ImsIconDesign =
            entries.firstOrNull { it.value == value } ?: DEFAULT
    }
}
