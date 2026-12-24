/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.pipeline.shared.ui.binder

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import com.android.settingslib.Utils
import com.android.systemui.res.R

/** What the clock chip styles look like, for the view and the Compose clock. */
object ClockChipAppearance {
    /** [android.provider.Settings.System.STATUSBAR_CLOCK_CHIP]: a strip of the home wallpaper. */
    const val STYLE_WALLPAPER_THUMBNAIL = 13

    /** Styles 1 to 12, in order. */
    private val backgrounds =
        listOf(
            R.drawable.sb_date_bg1,
            R.drawable.sb_date_bg2,
            R.drawable.sb_date_bg3,
            R.drawable.sb_date_bg4,
            R.drawable.sb_date_bg5,
            R.drawable.sb_date_bg6,
            R.drawable.sb_date_bg7,
            R.drawable.sb_date_bg8,
            R.drawable.sb_date_bg9,
            R.drawable.sb_date_bg10,
            R.drawable.sb_date_bg11,
            R.drawable.sb_date_bg12,
        )

    /** The background of [style], or null when it has none of its own. */
    @DrawableRes fun background(style: Int): Int? = backgrounds.getOrNull(style - 1)

    /**
     * Styles that are only an outline keep the color of the status bar icons; the others need text
     * that is readable on their fill.
     */
    fun isOutline(style: Int): Boolean = style == 2 || style == 8

    /**
     * Background color used for chip text contrast. Must match the battery icon, which tints glyphs
     * against [Utils.getColorAccentDefaultColor] (light accent in dark theme → dark text).
     *
     * Style 5 sits on neumorph paper rather than accent; style 9 has a full-size scrim.
     */
    fun contrastBackground(context: Context, style: Int): Int {
        val accent = Utils.getColorAccentDefaultColor(context)
        return when (style) {
            5 ->
                ColorUtils.blendARGB(
                    context.getColor(R.color.neumorph_outline_start),
                    context.getColor(R.color.neumorph_outline_end),
                    0.5f,
                )
            9 -> ColorUtils.compositeColors(context.getColor(R.color.clock_chip_overlay), accent)
            else -> accent
        }
    }
}
