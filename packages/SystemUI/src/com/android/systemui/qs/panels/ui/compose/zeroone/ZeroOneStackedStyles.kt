/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose.zeroone

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The few colors a stacked style is made of; [stackedStyle] fills in the rest. */
private class StackedColors(
    /** Behind cards, pills and slider tracks. */
    val surface: Color,
    val onSurface: Color,
    /** A tile or an icon disc that is off. */
    val tile: Color,
    val active: Color,
    val onActive: Color,
    val sliderFill: Color,
    val onSliderFill: Color,
)

private fun stackedStyle(
    preset: ZeroOneQsPreset,
    colors: StackedColors,
    heroCorner: Dp,
    cardCorner: Dp,
    sliderCorner: Dp,
    tileShape: Shape,
    tileSize: Dp,
    topHeight: Dp,
    columns: Int,
    rows: Int,
): ZeroOneCcStyleSpec {
    val ink = colors.onSurface
    return ZeroOneCcStyleSpec(
        preset = preset,
        heroPillCorner = heroCorner,
        mediaCorner = cardCorner,
        sliderCorner = sliderCorner,
        sliderWidth = 64.dp,
        tileShape = tileShape,
        tileSize = tileSize,
        bentoHeight = topHeight,
        gridColumns = columns,
        gridRowsWithLabels = rows,
        gridRowsIconOnly = rows,
        heroUsesIconDisc = true,
        heroActiveBg = colors.surface,
        heroActiveBrush = null,
        heroInactiveBg = colors.surface,
        heroInactiveBrush = null,
        heroActiveBorder = null,
        heroInactiveBorder = null,
        heroIconDiscActiveBg = colors.active,
        heroIconDiscInactiveBg = ink.copy(alpha = 0.12f),
        heroIconActiveTint = colors.onActive,
        heroIconInactiveTint = ink,
        heroTitleActive = ink,
        heroTitleInactive = ink,
        heroSubtitleActive = ink.copy(alpha = 0.66f),
        heroSubtitleInactive = ink.copy(alpha = 0.58f),
        mediaCardBg = colors.surface,
        mediaCardBrush = null,
        mediaCardBorder = null,
        mediaContentPrimary = ink,
        mediaContentSecondary = ink.copy(alpha = 0.64f),
        mediaAccentTint = colors.active,
        sliderTrackBg = colors.surface,
        sliderTrackBrush = null,
        sliderFillBg = colors.sliderFill,
        sliderFillBrush = null,
        sliderBorder = null,
        brightnessIconOnFill = colors.onSliderFill,
        brightnessIconOnTrack = ink,
        volumeIconOnFill = colors.onSliderFill,
        volumeIconOnTrack = ink,
        sliderIconBadgeBg = null,
        tileActiveBg = colors.active,
        tileActiveBrush = null,
        tileInactiveBg = colors.tile,
        tileInactiveBrush = null,
        tileUnavailableBg = colors.tile.copy(alpha = colors.tile.alpha * 0.5f),
        tileActiveIcon = colors.onActive,
        tileInactiveIcon = ink,
        tileUnavailableIcon = ink.copy(alpha = 0.40f),
        tileActiveBorder = null,
        tileInactiveBorder = null,
        tileLabelColor = ink,
        footerPillBg = colors.surface,
        footerPillBorder = null,
        footerDotActive = ink,
        footerDotInactive = ink.copy(alpha = 0.32f),
        footerIconTint = ink,
        isStackedLayout = true,
    )
}

private val SmokedSurface = Color(0x6614110F)
private val PaperSurface = Color(0xB8FFFFFF)
private val DarkInk = Color(0xFF1A1C1E)
private val WhiteInk = Color(0xF2FFFFFF)

/** Connections in one card, flat sliders, square tiles; white over smoke with a touch of accent. */
internal fun blocksStyleSpec(isDark: Boolean, scheme: ColorScheme): ZeroOneCcStyleSpec {
    val surface = if (isDark) SmokedSurface else PaperSurface
    val active = if (isDark) Color(0xFFFFFAF6) else scheme.primary
    // The primary color of the light theme: dark enough to read on white
    val onActive = if (isDark) scheme.inversePrimary else scheme.onPrimary
    return stackedStyle(
            preset = ZeroOneQsPreset.BLOCKS,
            colors =
                StackedColors(
                    surface = surface,
                    onSurface = if (isDark) WhiteInk else DarkInk,
                    tile = surface,
                    active = active,
                    onActive = onActive,
                    sliderFill = active,
                    onSliderFill = onActive,
                ),
            heroCorner = 24.dp,
            cardCorner = 26.dp,
            sliderCorner = 24.dp,
            tileShape = RoundedCornerShape(22.dp),
            tileSize = 66.dp,
            topHeight = 196.dp,
            columns = 4,
            rows = 3,
        )
        .copy(heroTileCount = 3, useMediaStrip = true)
}

/** Capsules, and the round tiles in a card; what is on takes the accent color. */
internal fun oneUiStyleSpec(isDark: Boolean, scheme: ColorScheme): ZeroOneCcStyleSpec =
    stackedStyle(
            preset = ZeroOneQsPreset.ONE_UI,
            colors =
                StackedColors(
                    surface = if (isDark) SmokedSurface else PaperSurface,
                    onSurface = if (isDark) WhiteInk else DarkInk,
                    tile = if (isDark) Color(0x40000000) else Color(0x12000000),
                    active = scheme.primary,
                    onActive = scheme.onPrimary,
                    sliderFill = Color(0xF0FFFFFF),
                    onSliderFill = DarkInk,
                ),
            heroCorner = 34.dp,
            cardCorner = 34.dp,
            sliderCorner = 32.dp,
            tileShape = CircleShape,
            tileSize = 52.dp,
            topHeight = 148.dp,
            columns = 4,
            rows = 2,
        )
        .let {
            // A white fill needs a track that is not white too
            if (isDark) it else it.copy(sliderTrackBg = Color(0x99C3CAD4))
        }
        .copy(usesTileCard = true, useMediaStrip = true)

/** Flat grey on near black, or on light grey; what is on turns to the opposite. No accent color. */
internal fun nothingStackStyleSpec(isDark: Boolean): ZeroOneCcStyleSpec {
    val surface = if (isDark) Color(0xFF1C1D1F) else Color(0xFFD3D5D8)
    val active = if (isDark) Color(0xFFE4E4E4) else DarkInk
    val onActive = if (isDark) Color(0xFF101113) else Color.White
    return stackedStyle(
            preset = ZeroOneQsPreset.NOTHING_STACK,
            colors =
                StackedColors(
                    surface = surface,
                    onSurface = if (isDark) WhiteInk else DarkInk,
                    tile = surface,
                    active = active,
                    onActive = onActive,
                    sliderFill = active,
                    onSliderFill = onActive,
                ),
            heroCorner = 37.dp,
            cardCorner = 26.dp,
            sliderCorner = 37.dp,
            tileShape = CircleShape,
            tileSize = 66.dp,
            topHeight = 148.dp,
            columns = 4,
            rows = 4,
        )
        .copy(
            hasWideRow = false,
            useVerticalTileGrid = true,
            usesPlainRinger = true,
            defaultRingerModule = true,
        )
}

/** Smoked glass with white ink in both themes, as in the HyperOS style, and blue for what is on. */
internal fun hyperStackStyleSpec(): ZeroOneCcStyleSpec =
    stackedStyle(
            preset = ZeroOneQsPreset.HYPER_STACK,
            colors =
                StackedColors(
                    surface = Color(0x66121318),
                    onSurface = WhiteInk,
                    tile = Color(0x14FFFFFF),
                    active = Color(0xFF1A66FF),
                    onActive = Color.White,
                    sliderFill = Color(0xF0F4F6FA),
                    onSliderFill = DarkInk,
                ),
            heroCorner = 36.dp,
            cardCorner = 28.dp,
            sliderCorner = 38.dp,
            tileShape = CircleShape,
            tileSize = 48.dp,
            topHeight = 152.dp,
            columns = 5,
            rows = 2,
        )
        .copy(
            heroTileCount = 4,
            hasWideRow = false,
            usesTileCard = true,
            useThumbnailMediaCard = true,
        )
