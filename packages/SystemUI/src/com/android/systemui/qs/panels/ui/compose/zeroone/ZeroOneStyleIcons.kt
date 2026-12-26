/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose.zeroone

import android.provider.Settings
import android.service.quicksettings.Tile.STATE_ACTIVE
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import com.android.compose.settings.rememberSecureStringSetting
import com.android.systemui.plugins.qs.QSTile
import com.android.systemui.qs.tileimpl.QSTileImpl
import com.android.systemui.res.R

/** The icons a style draws its tiles with. A tile that a set does not have keeps its own icon. */
enum class ZeroOneIconSet(private val own: Map<String, Int>) {
    /** Filled and heavy: HyperOS and OriginOS. */
    SOLID(emptyMap()),

    /** Filled with round ends: One UI. */
    ROUND(
        mapOf(
            "wifi" to R.drawable.zeroone_qs_round_wifi,
            "cell" to R.drawable.zeroone_qs_round_data,
            "bt" to R.drawable.zeroone_qs_round_bluetooth,
            "flashlight" to R.drawable.zeroone_qs_round_torch,
            "dnd" to R.drawable.zeroone_qs_round_dnd,
            "rotation" to R.drawable.zeroone_qs_round_rotation,
            "battery" to R.drawable.zeroone_qs_round_battery,
            "hotspot" to R.drawable.zeroone_qs_round_hotspot,
            "mictoggle" to R.drawable.zeroone_qs_round_mic,
            "dark" to R.drawable.zeroone_qs_round_dark,
        )
    ),

    /** Thin lines with square ends: Nothing. */
    LINE(
        mapOf(
            "wifi" to R.drawable.zeroone_qs_line_wifi,
            "cell" to R.drawable.zeroone_qs_line_data,
            "bt" to R.drawable.zeroone_qs_line_bluetooth,
            "flashlight" to R.drawable.zeroone_qs_line_torch,
            "dnd" to R.drawable.zeroone_qs_line_dnd,
            "rotation" to R.drawable.zeroone_qs_line_rotation,
            "battery" to R.drawable.zeroone_qs_line_battery,
            "cast" to R.drawable.zeroone_qs_line_cast,
            "screenrecord" to R.drawable.zeroone_qs_line_record,
            "mictoggle" to R.drawable.zeroone_qs_line_mic,
            "cameratoggle" to R.drawable.zeroone_qs_line_camera,
            "location" to R.drawable.zeroone_qs_line_location,
            "hotspot" to R.drawable.zeroone_qs_line_hotspot,
            "nfc" to R.drawable.zeroone_qs_line_nfc,
            "alarm" to R.drawable.zeroone_qs_line_alarm,
            "controls" to R.drawable.zeroone_qs_line_home,
            "qr_code_scanner" to R.drawable.zeroone_qs_line_scan,
            "dark" to R.drawable.zeroone_qs_line_dark,
            "inversion" to R.drawable.zeroone_qs_line_invert,
            "saver" to R.drawable.zeroone_qs_line_saver,
        )
    );

    /**
     * The icon for the tile [tileSpec], or null to keep [current]. The internet tile has the icon
     * of the connection in use, and a mode other than Do Not Disturb the one of that mode.
     */
    @DrawableRes
    fun iconFor(tileSpec: String, current: QSTile.Icon?, state: Int): Int? {
        val resId =
            when (current) {
                is QSTileImpl.ResourceIcon -> current.resId
                is QSTileImpl.DrawableIconWithRes -> current.resourceId
                else -> 0
            }
        val name =
            when (tileSpec) {
                // The bars of a mobile network are drawn, they are not a resource
                "internet" -> if (resId != 0) "wifi" else "cell"
                "modes_dnd" -> "dnd"
                "dnd" -> if (state != STATE_ACTIVE || resId in DND_ICONS) "dnd" else return null
                else -> tileSpec
            }
        return named(name)
    }

    /** The icon for a tile that is not running, as in the edit screen. */
    @DrawableRes
    fun iconFor(tileSpec: String): Int? =
        named(
            when (tileSpec) {
                "internet" -> "wifi"
                "modes_dnd" -> "dnd"
                else -> tileSpec
            }
        )

    private fun named(name: String): Int? = own[name] ?: SOLID_ICONS[name]

    private companion object {
        val DND_ICONS =
            setOf(
                com.android.internal.R.drawable.ic_zen_mode_type_special_dnd,
                com.android.internal.R.drawable.ic_zen_priority_modes,
            )

        val SOLID_ICONS =
            mapOf(
                "wifi" to R.drawable.zeroone_qs_solid_wifi,
                "cell" to R.drawable.zeroone_qs_solid_data,
                "bt" to R.drawable.zeroone_qs_solid_bluetooth,
                "airplane" to R.drawable.zeroone_qs_solid_airplane,
                "flashlight" to R.drawable.zeroone_qs_solid_torch,
                "dnd" to R.drawable.zeroone_qs_solid_dnd,
                "rotation" to R.drawable.zeroone_qs_solid_rotation,
                "battery" to R.drawable.zeroone_qs_solid_battery,
                "cast" to R.drawable.zeroone_qs_solid_cast,
                "screenrecord" to R.drawable.zeroone_qs_solid_record,
                "mictoggle" to R.drawable.zeroone_qs_solid_mic,
                "cameratoggle" to R.drawable.zeroone_qs_solid_camera,
                "location" to R.drawable.zeroone_qs_solid_location,
                "hotspot" to R.drawable.zeroone_qs_solid_hotspot,
                "nfc" to R.drawable.zeroone_qs_solid_nfc,
                "alarm" to R.drawable.zeroone_qs_solid_alarm,
                "controls" to R.drawable.zeroone_qs_solid_home,
                "wallet" to R.drawable.zeroone_qs_solid_wallet,
                "qr_code_scanner" to R.drawable.zeroone_qs_solid_scan,
                "dark" to R.drawable.zeroone_qs_solid_dark,
                "night" to R.drawable.zeroone_qs_solid_night,
                "inversion" to R.drawable.zeroone_qs_solid_invert,
                "saver" to R.drawable.zeroone_qs_solid_saver,
                "reduce_brightness" to R.drawable.zeroone_ic_sun,
            )
    }
}

/** Whether the user picked an icon pack for SystemUI, which then has the say over the icons. */
@Composable
internal fun rememberHasIconPack(): Boolean =
    rememberSecureStringSetting(Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES)
        ?.contains("android.theme.customization.icon_pack.systemui") == true
