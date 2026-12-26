/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose.zeroone

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Brush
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

/** Lit from above: a thin edge that fades out toward the bottom. */
private fun glassEdge(top: Float, bottom: Float) =
    ZeroOneBorderSpec(
        width = 0.8.dp,
        brush =
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = top), Color.White.copy(alpha = bottom))
            ),
    )

/** Grey glass with white text in both themes; what is on is a white disc with a dark icon. */
internal fun oneUiStyleSpec(): ZeroOneCcStyleSpec {
    val edge = glassEdge(top = 0.24f, bottom = 0.08f)
    return stackedStyle(
            preset = ZeroOneQsPreset.ONE_UI,
            colors =
                StackedColors(
                    surface = Color(0x4D1B1C21),
                    onSurface = WhiteInk,
                    tile = Color(0x4D101114),
                    active = Color(0xFFF7F8FA),
                    onActive = DarkInk,
                    sliderFill = Color(0xFFF7F8FA),
                    onSliderFill = DarkInk,
                ),
            heroCorner = 34.dp,
            cardCorner = 34.dp,
            sliderCorner = 32.dp,
            tileShape = CircleShape,
            tileSize = 54.dp,
            topHeight = 148.dp,
            columns = 4,
            rows = 2,
        )
        .copy(
            heroActiveBorder = edge,
            heroInactiveBorder = edge,
            mediaCardBorder = edge,
            sliderTrackBg = Color(0x47FFFFFF),
            sliderBorder = edge,
            usesTileCard = true,
            useMediaStrip = true,
            sunIcon = true,
            iconSet = ZeroOneIconSet.ROUND,
        )
}

internal val OriginBlue = Color(0xFF3D8BFF)
internal val OriginGreen = Color(0xFF4FCB74)
internal val OriginOrange = Color(0xFFFFA62B)

/**
 * Clear glass with a thin edge and white text in both themes. What is on is a white squircle with
 * a blue icon, and the connections have a colored disc each.
 */
internal fun originStyleSpec(): ZeroOneCcStyleSpec {
    val glass = Color(0x29FFFFFF)
    val edge = glassEdge(top = 0.36f, bottom = 0.10f)
    return stackedStyle(
            preset = ZeroOneQsPreset.ORIGIN_OS,
            colors =
                StackedColors(
                    surface = glass,
                    onSurface = WhiteInk,
                    tile = glass,
                    active = Color(0xFFF3F7FC),
                    onActive = OriginBlue,
                    sliderFill = Color(0xFFF1F3F6),
                    onSliderFill = OriginBlue,
                ),
            heroCorner = 24.dp,
            cardCorner = 24.dp,
            sliderCorner = 22.dp,
            tileShape = RoundedCornerShape(21.dp),
            tileSize = 64.dp,
            topHeight = 164.dp,
            columns = 4,
            rows = 3,
        )
        .copy(
            heroIconDiscActiveBg = OriginBlue,
            heroIconActiveTint = Color.White,
            heroActiveBorder = edge,
            heroInactiveBorder = edge,
            mediaCardBorder = edge,
            mediaAccentTint = Color.White,
            sliderBorder = edge,
            brightnessIconOnFill = OriginOrange,
            brightnessIconOnTrack = OriginOrange,
            volumeIconOnFill = OriginBlue,
            volumeIconOnTrack = Color.White,
            tileActiveBorder = edge,
            tileInactiveBorder = edge,
            footerPillBorder = edge,
            heroTileCount = 3,
            hasWideRow = false,
            defaultRingerModule = true,
            useThumbnailMediaCard = true,
            sunIcon = true,
            iconSet = ZeroOneIconSet.SOLID,
        )
}

/**
 * The style for the first pull-down. That one stands on the panel color of the theme, and clear
 * glass with white on it cannot be read on a light one.
 */
internal fun ZeroOneCcStyleSpec.onLightPanel(): ZeroOneCcStyleSpec {
    val glass =
        when (preset) {
            ZeroOneQsPreset.ORIGIN_OS -> Color(0xB33A4660)
            ZeroOneQsPreset.ONE_UI -> Color(0xA63C4150)
            ZeroOneQsPreset.HYPER_STACK -> Color(0x8F2A2C33)
            else -> return this
        }
    return copy(
        heroActiveBg = glass,
        heroInactiveBg = glass,
        tileInactiveBg = glass,
        tileUnavailableBg = glass.copy(alpha = glass.alpha * 0.6f),
        tileLabelColor = DarkInk,
    )
}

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
            iconSet = ZeroOneIconSet.LINE,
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
            sunIcon = true,
            iconSet = ZeroOneIconSet.SOLID,
        )
