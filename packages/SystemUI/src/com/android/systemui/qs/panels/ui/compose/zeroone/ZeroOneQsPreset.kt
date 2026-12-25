/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose.zeroone

import android.content.res.Configuration
import android.provider.Settings
import android.service.quicksettings.Tile.STATE_ACTIVE
import android.service.quicksettings.Tile.STATE_INACTIVE
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.compose.settings.rememberSecureIntSetting
import com.android.compose.settings.rememberSystemIntSetting
import com.android.systemui.qs.panels.ui.compose.infinitegrid.QSTileBorder
import com.android.systemui.qs.panels.ui.compose.infinitegrid.TileColors

/** Settings.Secure key selecting the ZeroOne Control Center preset (a [ZeroOneQsPreset.id]). */
const val ZEROONE_QS_CC_STYLE_KEY = "zeroone_qs_cc_style"

/**
 * Optional label visibility override for Control Center tile grids:
 * - -1 = follow preset default
 * - 0 = force hide labels
 * - 1 = force show labels
 */
const val ZEROONE_QS_CC_SHOW_LABELS_KEY = "zeroone_qs_cc_show_labels"

/** Modular Control Center card toggles (-1 = preset default, 0 = hidden, 1 = visible). */
const val ZEROONE_QS_CC_SHOW_MEDIA_KEY = "zeroone_qs_cc_show_media"
const val ZEROONE_QS_CC_SHOW_SLIDERS_KEY = "zeroone_qs_cc_show_sliders"
const val ZEROONE_QS_CC_SHOW_RINGER_KEY = "zeroone_qs_cc_show_ringer"
const val ZEROONE_QS_CC_SHOW_WIDE_ROW_KEY = "zeroone_qs_cc_show_wide_row"
const val ZEROONE_QS_CC_SHOW_SMARTHUB_KEY = "zeroone_qs_cc_show_smarthub"

/** ZeroOne Custom QS Studio overrides (0 / -1 = follow active preset default). */
const val ZEROONE_QS_CC_TILE_SHAPE_KEY = "zeroone_qs_cc_tile_shape"
const val ZEROONE_QS_CC_TILE_RADIUS_KEY = "zeroone_qs_cc_tile_radius"
const val ZEROONE_QS_CC_CARD_RADIUS_KEY = "zeroone_qs_cc_card_radius"
const val ZEROONE_QS_CC_TILE_SIZE_KEY = "zeroone_qs_cc_tile_size"
const val ZEROONE_QS_CC_OPACITY_KEY = "zeroone_qs_cc_opacity"
const val ZEROONE_QS_CC_ACTIVE_COLOR_KEY = "zeroone_qs_cc_active_color"
const val ZEROONE_QS_CC_INACTIVE_COLOR_KEY = "zeroone_qs_cc_inactive_color"
const val ZEROONE_QS_CC_SLIDER_PERCENT_KEY = "zeroone_qs_cc_slider_percent"
const val ZEROONE_QS_CC_MEDIA_STYLE_KEY = "zeroone_qs_cc_media_style"
const val ZEROONE_QS_CC_MEDIA_BAR_KEY = "zeroone_qs_cc_media_bar"
const val ZEROONE_QS_CC_SHOW_WIDGET_KEY = "zeroone_qs_cc_show_widget"
const val ZEROONE_QS_CC_FOOTER_TELEMETRY_KEY = "zeroone_qs_cc_footer_telemetry"
const val ZEROONE_QS_CC_RIM_STYLE_KEY = "zeroone_qs_cc_rim_style"
const val ZEROONE_QS_CC_MORPH_STYLE_KEY = "zeroone_qs_cc_morph_style"
const val ZEROONE_QS_CC_TILE_SPACING_KEY = "zeroone_qs_cc_tile_spacing"

/** Available Quick Settings Control Center style presets. */
enum class ZeroOneQsPreset(val id: Int) {
    /** Standard Android 17 / ZeroOne Expressive QS layout. */
    DEFAULT(0),

    /** OxygenOS 15/16: Frosted smoked glass, white semantic discs, modular wide pills, labeled grid. */
    OXYGEN_OS(1),

    /** ColorOS 16: Luminous frosted glass cards & capsules with glossy top specular rim. */
    COLOR_OS(2),

    /** HyperOS 2/3: Smoked frosted glass, crisp white active plates, vertical icon-only circular grid. */
    HYPER_OS(3),

    /** iOS 26 (Liquid Glass): Floating translucent glass capsules with glowing specular rims. */
    IOS_GLASS(4),

    /** OriginOS 6: Vibrant Monet-tinted bento cards, vertical capsules, and squircle tile grid. */
    ORIGIN_OS(5),

    /** ZeroOne Prism: Smoked obsidian / frosted porcelain glass, Circle->Squircle morph, solar & acoustic sliders. */
    ZEROONE_PRISM(6),

    /** Material 3 Expressive: Rich Monet tonal surfaces, bold hero card morph, wavy media scrubber. */
    M3_EXPRESSIVE(7),

    /** Soft Depth Modern UI: Tactile spatial elevation, recessed slider wells, satin ceramic surfaces. */
    SOFT_DEPTH(8),

    /** Nothing OS: High-contrast matte obsidian circles, 2x2 device widget, 3-way ringer pill & Nothing Red accent. */
    NOTHING_OS(9),

    /** ZeroOne Glass: Frosted charcoal glass with specular rims, lavender hero pills, horizontal glass slider deck & squircle grid. */
    ZEROONE_GLASS(10),

    /** ColorOS 17 (Living Flow / Liquid Acrylic): Translucent frosted acrylic surfaces, Contour Glow rims, crisp white connectivity badges, comet-glow media player & pure-white vertical pill sliders. */
    LIQUID_ACRYLIC(11),

    /** Blocks: One card with three connections, sliders, a thin media strip and square tiles. */
    BLOCKS(12),

    /** One UI: Two pills, a card of round tiles, flat sliders with a button each and a media strip. */
    ONE_UI(13),

    /** Nothing Stack: The matte Nothing look, player first, with pills, sliders and circles in one long page. */
    NOTHING_STACK(14),

    /** HyperOS Stack: Player and sliders each beside two pills, blue discs, a card of small icons. */
    HYPER_STACK(15);

    companion object {
        fun fromId(id: Int): ZeroOneQsPreset = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** Observes the active [ZeroOneQsPreset] from Settings.Secure. */
@Composable
fun rememberZeroOneQsPreset(): ZeroOneQsPreset {
    val id = rememberSecureIntSetting(ZEROONE_QS_CC_STYLE_KEY, ZeroOneQsPreset.DEFAULT.id)
    return ZeroOneQsPreset.fromId(id)
}

/**
 * Resolves the active Control Center tile grid column count from the user's QS layout
 * column preference (`Settings.System.QS_LAYOUT_COLUMNS` / `_LANDSCAPE`), falling back to
 * [defaultColumns] and clamping to `2..6` so 2/3/4/5/6-column grids stay balanced across
 * Combined and Dual Shade.
 */
@Composable
fun rememberZeroOneCcGridColumns(defaultColumns: Int): Int {
    val isLandscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val key =
        if (isLandscape) Settings.System.QS_LAYOUT_COLUMNS_LANDSCAPE
        else Settings.System.QS_LAYOUT_COLUMNS
    return rememberSystemIntSetting(key, defaultColumns).coerceIn(2, 6)
}

/** Observes whether Control Center tiles should display labels underneath. */
@Composable
fun rememberZeroOneCcShowLabels(preset: ZeroOneQsPreset): Boolean {
    val override = rememberSecureIntSetting(ZEROONE_QS_CC_SHOW_LABELS_KEY, -1)
    return when (override) {
        0 -> false
        1 -> true
        else -> when (preset) {
            ZeroOneQsPreset.HYPER_OS,
            ZeroOneQsPreset.IOS_GLASS,
            ZeroOneQsPreset.NOTHING_OS,
            ZeroOneQsPreset.ONE_UI,
            ZeroOneQsPreset.NOTHING_STACK,
            ZeroOneQsPreset.HYPER_STACK -> false
            else -> true
        }
    }
}

internal fun ZeroOneQsPreset.moduleKey(key: String) = "$key.$id"

/** Uses the old global value as a fallback for presets that have not been edited yet. */
@Composable
fun rememberZeroOneCcModuleEnabled(
    preset: ZeroOneQsPreset,
    key: String,
    defaultEnabled: Boolean,
): Boolean {
    val legacy = rememberSecureIntSetting(key, -1)
    val value = rememberSecureIntSetting(preset.moduleKey(key), -1)
    return when (value) {
        0 -> false
        1 -> true
        else -> when (legacy) {
            0 -> false
            1 -> true
            else -> defaultEnabled
        }
    }
}

@Immutable
data class ZeroOneBorderSpec(
    val width: Dp,
    val brush: Brush,
)

@Immutable
data class ZeroOneCcStyleSpec(
    val preset: ZeroOneQsPreset,
    val heroPillCorner: Dp,
    val mediaCorner: Dp,
    val sliderCorner: Dp,
    val sliderWidth: Dp,
    val tileShape: Shape,
    val tileSize: Dp,
    val bentoHeight: Dp,
    val gridColumns: Int,
    val gridRowsWithLabels: Int,
    val gridRowsIconOnly: Int,
    // Hero connectivity pills (top 2 tiles)
    val heroUsesIconDisc: Boolean,
    val heroActiveBg: Color,
    val heroActiveBrush: Brush?,
    val heroInactiveBg: Color,
    val heroInactiveBrush: Brush?,
    val heroActiveBorder: ZeroOneBorderSpec?,
    val heroInactiveBorder: ZeroOneBorderSpec?,
    val heroIconDiscActiveBg: Color,
    val heroIconDiscInactiveBg: Color,
    val heroIconActiveTint: Color,
    val heroIconInactiveTint: Color,
    val heroTitleActive: Color,
    val heroTitleInactive: Color,
    val heroSubtitleActive: Color,
    val heroSubtitleInactive: Color,
    // Media card
    val mediaCardBg: Color,
    val mediaCardBrush: Brush?,
    val mediaCardBorder: ZeroOneBorderSpec?,
    val mediaContentPrimary: Color,
    val mediaContentSecondary: Color,
    val mediaAccentTint: Color,
    // Vertical & horizontal sliders
    val sliderTrackBg: Color,
    val sliderTrackBrush: Brush?,
    val sliderFillBg: Color,
    val sliderFillBrush: Brush?,
    val sliderBorder: ZeroOneBorderSpec?,
    val brightnessIconOnFill: Color,
    val brightnessIconOnTrack: Color,
    val volumeIconOnFill: Color,
    val volumeIconOnTrack: Color,
    val sliderIconBadgeBg: Color?,
    // Circular / squircle grid tiles
    val tileActiveBg: Color,
    val tileActiveBrush: Brush?,
    val tileInactiveBg: Color,
    val tileInactiveBrush: Brush?,
    val tileUnavailableBg: Color,
    val tileActiveIcon: Color,
    val tileInactiveIcon: Color,
    val tileUnavailableIcon: Color,
    val tileActiveBorder: ZeroOneBorderSpec?,
    val tileInactiveBorder: ZeroOneBorderSpec?,
    val tileLabelColor: Color,
    // Footer bar (pager dots + edit pill)
    val footerPillBg: Color,
    val footerPillBorder: ZeroOneBorderSpec?,
    val footerDotActive: Color,
    val footerDotInactive: Color,
    val footerIconTint: Color,
    // Expressive & Soft Depth extensions (backwards-compatible defaults for classic presets)
    val heroActiveCorner: Dp = heroPillCorner,
    val heroIconActiveCorner: Dp = 22.dp,
    val tileActiveCorner: Dp? = null,
    val tileInactiveCorner: Dp? = null,
    val volumeSliderFillBg: Color = sliderFillBg,
    val volumeSliderFillBrush: Brush? = sliderFillBrush,
    val sliderFillInset: Dp = 0.dp,
    val sliderFillTopCorner: Dp = 0.dp,
    val useWavyMediaProgress: Boolean = false,
    val cardShadowElevation: Dp = 0.dp,
    val cardAmbientShadowColor: Color = Color.Black,
    val activeTileShadowColor: Color = Color.Transparent,
    val footerEditCorner: Dp = 99.dp,
    // Authentic HyperOS 2/3, OxygenOS 15/16, & Nothing OS layout extensions
    val useColumnAlignedSliders: Boolean = false,
    val useSemanticHyperOsAccents: Boolean = false,
    val centerEditFooter: Boolean = false,
    val showHyperOsSmartHub: Boolean = false,
    val useVerticalTileGrid: Boolean = false,
    val defaultSecondaryWideRow: Boolean = false,
    val defaultRingerModule: Boolean = false,
    val twoLineTileLabels: Boolean = false,
    val isNothingLayout: Boolean = false,
    val useHorizontalGlassDeck: Boolean = false,
    // The connected devices are a small pill beside the ringer instead of a strip of their own
    val pairsDevicesWithRinger: Boolean = false,
    // Styles drawn by ZeroOneStackedControlCenterLayout
    val isStackedLayout: Boolean = false,
    /** How many of the first tiles are drawn large, in front of the grid. */
    val heroTileCount: Int = 2,
    val hasWideRow: Boolean = true,
    /** The ringer shows only the chosen mode, in the colors of an active tile. */
    val usesPlainRinger: Boolean = false,
    /** The tiles and their page dots sit in a card. */
    val usesTileCard: Boolean = false,
    /** One line of media instead of a card. */
    val useMediaStrip: Boolean = false,
    // ColorOS 17 Living Flow / Liquid Acrylic extensions
    val useCometMediaProgress: Boolean = false,
    val useContourGlow: Boolean = false,
    // Authentic HyperOS thumbnail media card (small rounded-square art top-left + borderless controls)
    val useThumbnailMediaCard: Boolean = false,
    // Custom QS Studio extensions
    val hideMediaArtwork: Boolean = false,
    val sliderPercentMode: Int = 0, // 0=while dragging, 1=always, 2=hidden
    val usePillTileAspect: Boolean = false,
    val tileSpacingMode: Int = 0, // 0=normal, 1=tight, 2=spacious
)

/**
 * Resolves authentic OEM semantic active icon colors (HyperOS 3 / OxygenOS 15-16)
 * so active white hero cards and circular tiles match stock Control Center semantics.
 */
internal fun resolveHyperOsSemanticAccent(
    tileSpec: String,
    heroIndex: Int = -1,
    fallback: Color = Color(0xFF3482FF),
): Color {
    val s = tileSpec.lowercase()
    return when {
        "cell" in s || "mobile" in s || "data" in s || (heroIndex == 1 && "wifi" !in s && "bt" !in s && "bluetooth" !in s) ->
            Color(0xFF1DCD3A) // cellular green
        "dnd" in s ->
            Color(0xFF7767F9) // DND violet
        "mute" in s || "silent" in s || "ringer" in s || "sound" in s || "alarm" in s || "record" in s ->
            Color(0xFFFF4F3F) // mute / screen record red
        "flashlight" in s || "torch" in s || "battery" in s || "saver" in s || "night" in s || "bright" in s ->
            Color(0xFFFF9F05) // flashlight / sun amber
        "dark" in s || "ui_mode" in s || "inversion" in s ->
            Color(0xFF1A1C1E) // dark mode high-contrast charcoal on white disc
        else -> fallback // #FF3482FF / #FF2979FF (Wi-Fi / BT / Location / Rotation / Controls)
    }
}

/** Resolves the complete visual tokens for [preset], adapting cleanly to dark and light themes. */
@Composable
fun rememberZeroOneCcStyleSpec(preset: ZeroOneQsPreset): ZeroOneCcStyleSpec {
    val isDark = isSystemInDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val sunAmber = Color(0xFFF5A623)
    val iOSBlue = Color(0xFF0A84FF)
    val oxygenBlue = Color(0xFF2979FF)

    val base = when (preset) {
        ZeroOneQsPreset.OXYGEN_OS -> {
            // Authentic OxygenOS 15/16 Control Center:
            // Translucent smoked frosted glass over full-bleed wallpaper blur, wide hero pills with
            // pure white semantic icon discs, column-aligned 2+1+1 Media + vertical luminous sliders,
            // 2-wide quick pills row (Mobile data / Flashlight), and 4-column circular labeled grid
            // with bright white active circles & semantic icon colors.
            val frostedGlass = if (isDark) Color(0x5C1B1E26) else Color(0xBAFFFFFF)
            val heroActiveGlass = if (isDark) Color(0x74242A36) else Color(0xE0FFFFFF)
            val activePlate = if (isDark) Color(0xFFF7FFFFFF) else Color(0xFF1A1C1E)
            val sliderTrack = if (isDark) Color(0x5C1B1E26) else Color(0x88CFD6E0)
            val sliderFill = if (isDark) Color(0xEBFFFFFF) else Color.White
            val sliderFillGrad = Brush.verticalGradient(
                if (isDark) {
                    listOf(Color(0xF5FFFFFF), Color(0xDCE6ECF5))
                } else {
                    listOf(Color.White, Color(0xFFF2F5FA))
                }
            )
            val subtleBorder = if (isDark) {
                ZeroOneBorderSpec(
                    width = 0.65.dp,
                    brush = SolidColor(Color.White.copy(alpha = 0.12f)),
                )
            } else {
                ZeroOneBorderSpec(
                    width = 0.75.dp,
                    brush = SolidColor(Color.Black.copy(alpha = 0.06f)),
                )
            }
            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 34.dp,
                mediaCorner = 26.dp,
                sliderCorner = 30.dp,
                sliderWidth = 64.dp,
                tileShape = CircleShape,
                tileSize = 60.dp,
                bentoHeight = 172.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = true,
                heroActiveBg = heroActiveGlass,
                heroActiveBrush = null,
                heroInactiveBg = frostedGlass,
                heroInactiveBrush = null,
                heroActiveBorder = subtleBorder,
                heroInactiveBorder = subtleBorder,
                heroIconDiscActiveBg = activePlate,
                heroIconDiscInactiveBg = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f),
                heroIconActiveTint = if (isDark) oxygenBlue else Color.White,
                heroIconInactiveTint = if (isDark) Color.White.copy(alpha = 0.88f) else Color(0xFF1E2022),
                heroTitleActive = if (isDark) Color.White else Color(0xFF141517),
                heroTitleInactive = if (isDark) Color.White.copy(alpha = 0.88f) else Color(0xFF1E2022),
                heroSubtitleActive = if (isDark) Color.White.copy(alpha = 0.72f) else Color(0xFF4A4D52),
                heroSubtitleInactive = if (isDark) Color.White.copy(alpha = 0.54f) else Color(0xFF6B7075),
                mediaCardBg = frostedGlass,
                mediaCardBrush = null,
                mediaCardBorder = subtleBorder,
                mediaContentPrimary = if (isDark) Color.White else Color(0xFF141517),
                mediaContentSecondary = if (isDark) Color.White.copy(alpha = 0.64f) else Color(0xFF55595E),
                mediaAccentTint = if (isDark) Color.White else oxygenBlue,
                sliderTrackBg = sliderTrack,
                sliderTrackBrush = null,
                sliderFillBg = sliderFill,
                sliderFillBrush = sliderFillGrad,
                sliderBorder = subtleBorder,
                brightnessIconOnFill = sunAmber,
                brightnessIconOnTrack = if (isDark) sunAmber else Color(0xFF5A5E63),
                volumeIconOnFill = oxygenBlue,
                volumeIconOnTrack = if (isDark) oxygenBlue else Color(0xFF3A3D42),
                sliderIconBadgeBg = null,
                tileActiveBg = activePlate,
                tileActiveBrush = null,
                tileInactiveBg = frostedGlass,
                tileInactiveBrush = null,
                tileUnavailableBg = frostedGlass.copy(alpha = 0.45f),
                tileActiveIcon = if (isDark) oxygenBlue else Color.White,
                tileInactiveIcon = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF1E2022),
                tileUnavailableIcon = if (isDark) Color.White.copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.36f),
                tileActiveBorder = null,
                tileInactiveBorder = subtleBorder,
                tileLabelColor = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF1E2022),
                footerPillBg = frostedGlass,
                footerPillBorder = subtleBorder,
                footerDotActive = if (isDark) Color.White else Color(0xFF141517),
                footerDotInactive = if (isDark) Color.White.copy(alpha = 0.34f) else Color.Black.copy(alpha = 0.25f),
                footerIconTint = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF1A1C1E),
                useColumnAlignedSliders = true,
                useSemanticHyperOsAccents = true,
                showHyperOsSmartHub = true,
                defaultSecondaryWideRow = true,
                defaultRingerModule = true,
                pairsDevicesWithRinger = true,
                twoLineTileLabels = true,
            )
        }

        ZeroOneQsPreset.COLOR_OS -> {
            // ColorOS 16: Soft translucent frosted glass surfaces, top sheen, 1dp specular rim,
            // Monet-accent active highlight, luminous white vertical slider fill.
            val glassBrush = Brush.verticalGradient(
                if (isDark) {
                    listOf(Color.White.copy(alpha = 0.19f), Color.White.copy(alpha = 0.09f))
                } else {
                    listOf(Color.White.copy(alpha = 0.78f), Color.White.copy(alpha = 0.54f))
                }
            )
            val activeAccentBrush = Brush.verticalGradient(
                listOf(scheme.primary.copy(alpha = 0.95f), scheme.primary.copy(alpha = 0.76f))
            )
            val glassRim = ZeroOneBorderSpec(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (isDark) 0.34f else 0.72f),
                        Color.White.copy(alpha = if (isDark) 0.06f else 0.18f),
                    )
                ),
            )
            val activeRim = ZeroOneBorderSpec(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.48f), Color.White.copy(alpha = 0.10f))
                ),
            )
            val sliderFillBrush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.98f), Color(0xFFEDF2FA).copy(alpha = 0.90f))
            )
            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 26.dp,
                mediaCorner = 24.dp,
                sliderCorner = 27.dp,
                sliderWidth = 56.dp,
                tileShape = CircleShape,
                tileSize = 64.dp,
                bentoHeight = 172.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = false,
                heroActiveBg = scheme.primary.copy(alpha = 0.88f),
                heroActiveBrush = activeAccentBrush,
                heroInactiveBg = if (isDark) Color.White.copy(alpha = 0.13f) else Color.White.copy(alpha = 0.64f),
                heroInactiveBrush = glassBrush,
                heroActiveBorder = activeRim,
                heroInactiveBorder = glassRim,
                heroIconDiscActiveBg = Color.White.copy(alpha = 0.22f),
                heroIconDiscInactiveBg = Color.White.copy(alpha = 0.14f),
                heroIconActiveTint = scheme.onPrimary,
                heroIconInactiveTint = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF1A1C1E),
                heroTitleActive = scheme.onPrimary,
                heroTitleInactive = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF1A1C1E),
                heroSubtitleActive = scheme.onPrimary.copy(alpha = 0.80f),
                heroSubtitleInactive = if (isDark) Color.White.copy(alpha = 0.62f) else Color(0xFF4F545A),
                mediaCardBg = if (isDark) Color.White.copy(alpha = 0.13f) else Color.White.copy(alpha = 0.64f),
                mediaCardBrush = glassBrush,
                mediaCardBorder = glassRim,
                mediaContentPrimary = if (isDark) Color.White else Color(0xFF16181A),
                mediaContentSecondary = if (isDark) Color.White.copy(alpha = 0.68f) else Color(0xFF52575D),
                mediaAccentTint = scheme.primary,
                sliderTrackBg = if (isDark) Color.Black.copy(alpha = 0.26f) else Color.Black.copy(alpha = 0.10f),
                sliderTrackBrush = glassBrush,
                sliderFillBg = Color.White.copy(alpha = 0.92f),
                sliderFillBrush = sliderFillBrush,
                sliderBorder = glassRim,
                brightnessIconOnFill = sunAmber,
                brightnessIconOnTrack = if (isDark) Color.White.copy(alpha = 0.86f) else Color(0xFF3E4247),
                volumeIconOnFill = lerp(scheme.primary, iOSBlue, 0.45f),
                volumeIconOnTrack = if (isDark) Color.White.copy(alpha = 0.86f) else Color(0xFF3E4247),
                sliderIconBadgeBg = null,
                tileActiveBg = Color.White.copy(alpha = 0.94f),
                tileActiveBrush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.96f), Color.White.copy(alpha = 0.86f))
                ),
                tileInactiveBg = if (isDark) Color.White.copy(alpha = 0.13f) else Color.White.copy(alpha = 0.60f),
                tileInactiveBrush = glassBrush,
                tileUnavailableBg = if (isDark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.42f),
                tileActiveIcon = scheme.primary,
                tileInactiveIcon = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF1E2024),
                tileUnavailableIcon = if (isDark) Color.White.copy(alpha = 0.48f) else Color.Black.copy(alpha = 0.40f),
                tileActiveBorder = activeRim,
                tileInactiveBorder = glassRim,
                tileLabelColor = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF1C1E21),
                footerPillBg = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.64f),
                footerPillBorder = glassRim,
                footerDotActive = if (isDark) Color.White else scheme.primary,
                footerDotInactive = if (isDark) Color.White.copy(alpha = 0.36f) else Color.Black.copy(alpha = 0.24f),
                footerIconTint = if (isDark) Color.White else Color(0xFF1A1C1E),
                defaultSecondaryWideRow = true,
            )
        }

        ZeroOneQsPreset.HYPER_OS -> {
            // Authentic HyperOS 3 (matching real HyperOS Control Center):
            // Translucent smoky dark squircle cards (22dp corners, zero borders),
            // crisp bright white active surfaces (#F5F4F6FA) with semantic per-tile icon accents,
            // bright white inactive Wi-Fi/BT icon & title, strict 2+1+1 column-aligned
            // thumbnail Media card + 22dp sliders, "ZeroOne Smart Hub" banner with clustered
            // floating device bubbles, and 4-column icon-only circular grid directly beneath.
            val smokedGlass = Color(0x52121318)
            val activeWhite = Color(0xF5F4F6FA)
            val hyperBlue = Color(0xFF3482FF)
            val hyperSunAmber = Color(0xFFFF9F05)
            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 22.dp,
                mediaCorner = 22.dp,
                sliderCorner = 22.dp,
                sliderWidth = 64.dp,
                tileShape = CircleShape,
                tileSize = 64.dp,
                bentoHeight = 166.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = false,
                heroActiveBg = activeWhite,
                heroActiveBrush = null,
                heroInactiveBg = smokedGlass,
                heroInactiveBrush = null,
                heroActiveBorder = null,
                heroInactiveBorder = null,
                heroIconDiscActiveBg = Color.Transparent,
                heroIconDiscInactiveBg = Color.Transparent,
                heroIconActiveTint = hyperBlue,
                heroIconInactiveTint = Color.White.copy(alpha = 0.92f),
                heroTitleActive = Color(0xFF000000),
                heroTitleInactive = Color.White.copy(alpha = 0.92f),
                heroSubtitleActive = Color(0x70000000),
                heroSubtitleInactive = Color.White.copy(alpha = 0.52f),
                mediaCardBg = smokedGlass,
                mediaCardBrush = null,
                mediaCardBorder = null,
                mediaContentPrimary = Color.White,
                mediaContentSecondary = Color(0x88FFFFFF),
                mediaAccentTint = hyperBlue,
                sliderTrackBg = smokedGlass,
                sliderTrackBrush = null,
                sliderFillBg = activeWhite,
                sliderFillBrush = null,
                sliderBorder = null,
                brightnessIconOnFill = hyperSunAmber,
                brightnessIconOnTrack = hyperSunAmber,
                volumeIconOnFill = hyperBlue,
                volumeIconOnTrack = hyperBlue,
                sliderIconBadgeBg = null,
                tileActiveBg = activeWhite,
                tileActiveBrush = null,
                tileInactiveBg = smokedGlass,
                tileInactiveBrush = null,
                tileUnavailableBg = Color.Black.copy(alpha = 0.20f),
                tileActiveIcon = hyperBlue,
                tileInactiveIcon = Color.White,
                tileUnavailableIcon = Color.White.copy(alpha = 0.42f),
                tileActiveBorder = null,
                tileInactiveBorder = null,
                tileLabelColor = Color.White.copy(alpha = 0.88f),
                footerPillBg = smokedGlass,
                footerPillBorder = null,
                footerDotActive = Color.White,
                footerDotInactive = Color.White.copy(alpha = 0.34f),
                footerIconTint = Color.White.copy(alpha = 0.92f),
                useColumnAlignedSliders = true,
                useSemanticHyperOsAccents = true,
                centerEditFooter = true,
                showHyperOsSmartHub = true,
                useVerticalTileGrid = true,
                useThumbnailMediaCard = true,
            )
        }

        ZeroOneQsPreset.IOS_GLASS -> {
            // iOS 26 (Liquid Glass): Floating translucent smoked glass with luminous diagonal
            // specular rim borders, full-pill 32dp vertical sliders, glowing white active discs.
            val liquidTrackBrush = Brush.verticalGradient(
                if (isDark) {
                    listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.08f))
                } else {
                    listOf(Color.White.copy(alpha = 0.68f), Color.White.copy(alpha = 0.38f))
                }
            )
            val liquidActiveBrush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.96f), Color.White.copy(alpha = 0.82f))
            )
            val liquidRim = ZeroOneBorderSpec(
                width = 1.25.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (isDark) 0.56f else 0.90f),
                        Color.White.copy(alpha = if (isDark) 0.14f else 0.30f),
                        Color.White.copy(alpha = if (isDark) 0.32f else 0.62f),
                    )
                ),
            )
            val liquidActiveRim = ZeroOneBorderSpec(
                width = 1.25.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.92f), Color.White.copy(alpha = 0.38f))
                ),
            )
            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 34.dp,
                mediaCorner = 28.dp,
                sliderCorner = 28.dp,
                sliderWidth = 56.dp,
                tileShape = CircleShape,
                tileSize = 66.dp,
                bentoHeight = 174.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = false,
                heroActiveBg = Color.White.copy(alpha = 0.90f),
                heroActiveBrush = liquidActiveBrush,
                heroInactiveBg = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.48f),
                heroInactiveBrush = liquidTrackBrush,
                heroActiveBorder = liquidActiveRim,
                heroInactiveBorder = liquidRim,
                heroIconDiscActiveBg = iOSBlue.copy(alpha = 0.16f),
                heroIconDiscInactiveBg = Color.White.copy(alpha = 0.14f),
                heroIconActiveTint = iOSBlue,
                heroIconInactiveTint = if (isDark) Color.White.copy(alpha = 0.94f) else Color(0xFF14161A),
                heroTitleActive = Color(0xFF111316),
                heroTitleInactive = if (isDark) Color.White.copy(alpha = 0.95f) else Color(0xFF14161A),
                heroSubtitleActive = Color(0xFF454A52),
                heroSubtitleInactive = if (isDark) Color.White.copy(alpha = 0.68f) else Color(0xFF4A4E56),
                mediaCardBg = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.48f),
                mediaCardBrush = liquidTrackBrush,
                mediaCardBorder = liquidRim,
                mediaContentPrimary = if (isDark) Color.White else Color(0xFF111316),
                mediaContentSecondary = if (isDark) Color.White.copy(alpha = 0.72f) else Color(0xFF4A4E56),
                mediaAccentTint = iOSBlue,
                sliderTrackBg = if (isDark) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.44f),
                sliderTrackBrush = liquidTrackBrush,
                sliderFillBg = Color.White.copy(alpha = 0.92f),
                sliderFillBrush = liquidActiveBrush,
                sliderBorder = liquidRim,
                brightnessIconOnFill = sunAmber,
                brightnessIconOnTrack = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF282C32),
                volumeIconOnFill = iOSBlue,
                volumeIconOnTrack = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF282C32),
                sliderIconBadgeBg = null,
                tileActiveBg = Color.White.copy(alpha = 0.92f),
                tileActiveBrush = liquidActiveBrush,
                tileInactiveBg = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.48f),
                tileInactiveBrush = liquidTrackBrush,
                tileUnavailableBg = if (isDark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.36f),
                tileActiveIcon = iOSBlue,
                tileInactiveIcon = if (isDark) Color.White.copy(alpha = 0.94f) else Color(0xFF16181C),
                tileUnavailableIcon = if (isDark) Color.White.copy(alpha = 0.48f) else Color.Black.copy(alpha = 0.40f),
                tileActiveBorder = liquidActiveRim,
                tileInactiveBorder = liquidRim,
                tileLabelColor = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF16181C),
                footerPillBg = if (isDark) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.50f),
                footerPillBorder = liquidRim,
                footerDotActive = Color.White,
                footerDotInactive = Color.White.copy(alpha = 0.38f),
                footerIconTint = if (isDark) Color.White else Color(0xFF14161A),
            )
        }

        ZeroOneQsPreset.ORIGIN_OS -> {
            // OriginOS 6: Vibrant Monet-tinted bento surfaces, gradient primary->tertiary hero cards,
            // tall capsules with soft circular bottom icon badges, and 18dp rounded-squircle tiles.
            val originTintSurface = lerp(
                if (isDark) Color(0xFF1D2430) else Color(0xFFF0F4FA),
                scheme.primaryContainer,
                if (isDark) 0.28f else 0.36f,
            ).copy(alpha = if (isDark) 0.78f else 0.82f)
            val originActiveGrad = Brush.linearGradient(
                listOf(scheme.primary, lerp(scheme.primary, scheme.tertiary, 0.55f))
            )
            val originRim = if (isDark) {
                null
            } else {
                ZeroOneBorderSpec(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.80f),
                            Color.White.copy(alpha = 0.05f),
                        )
                    ),
                )
            }
            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 22.dp,
                mediaCorner = 24.dp,
                sliderCorner = 25.dp,
                sliderWidth = 56.dp,
                tileShape = RoundedCornerShape(21.dp),
                tileSize = 64.dp,
                bentoHeight = 172.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = true,
                heroActiveBg = scheme.primary,
                heroActiveBrush = originActiveGrad,
                heroInactiveBg = originTintSurface,
                heroInactiveBrush = null,
                heroActiveBorder = originRim,
                heroInactiveBorder = originRim,
                heroIconDiscActiveBg = Color.White.copy(alpha = 0.24f),
                heroIconDiscInactiveBg = scheme.primary.copy(alpha = 0.16f),
                heroIconActiveTint = scheme.onPrimary,
                heroIconInactiveTint = if (isDark) Color.White.copy(alpha = 0.90f) else scheme.primary,
                heroTitleActive = scheme.onPrimary,
                heroTitleInactive = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF161A20),
                heroSubtitleActive = scheme.onPrimary.copy(alpha = 0.82f),
                heroSubtitleInactive = if (isDark) Color.White.copy(alpha = 0.62f) else Color(0xFF4D5460),
                mediaCardBg = originTintSurface,
                mediaCardBrush = null,
                mediaCardBorder = originRim,
                mediaContentPrimary = if (isDark) Color.White else Color(0xFF161A20),
                mediaContentSecondary = if (isDark) Color.White.copy(alpha = 0.66f) else Color(0xFF4E5562),
                mediaAccentTint = scheme.primary,
                sliderTrackBg = originTintSurface,
                sliderTrackBrush = null,
                sliderFillBg = Color.White.copy(alpha = 0.95f),
                sliderFillBrush = Brush.verticalGradient(
                    listOf(Color.White, lerp(Color.White, scheme.primaryContainer, 0.22f))
                ),
                sliderBorder = originRim,
                brightnessIconOnFill = sunAmber,
                brightnessIconOnTrack = if (isDark) Color.White.copy(alpha = 0.88f) else scheme.primary,
                volumeIconOnFill = scheme.primary,
                volumeIconOnTrack = if (isDark) Color.White.copy(alpha = 0.88f) else scheme.primary,
                sliderIconBadgeBg = scheme.primary.copy(alpha = 0.12f),
                tileActiveBg = Color.White.copy(alpha = 0.95f),
                tileActiveBrush = null,
                tileInactiveBg = originTintSurface,
                tileInactiveBrush = null,
                tileUnavailableBg = originTintSurface.copy(alpha = 0.62f),
                tileActiveIcon = scheme.primary,
                tileInactiveIcon = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF1B2028),
                tileUnavailableIcon = if (isDark) Color.White.copy(alpha = 0.48f) else Color.Black.copy(alpha = 0.40f),
                tileActiveBorder = originRim,
                tileInactiveBorder = originRim,
                tileLabelColor = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF161A20),
                footerPillBg = originTintSurface,
                footerPillBorder = originRim,
                footerDotActive = scheme.primary,
                footerDotInactive = if (isDark) Color.White.copy(alpha = 0.36f) else Color.Black.copy(alpha = 0.24f),
                footerIconTint = if (isDark) Color.White else Color(0xFF161A20),
                defaultSecondaryWideRow = true,
                useColumnAlignedSliders = true,
            )
        }

        ZeroOneQsPreset.ZEROONE_PRISM -> {
            // ZeroOne Prism (#6): Smoked Obsidian (dark) / Frosted Porcelain (light) prism glass
            // with diagonal specular rims, Circle->Luminous Monet Squircle spring morph, and
            // Solar Glow (Brightness) + Acoustic Glow (Volume) slender 56dp vertical sliders.
            val obsidianBg =
                if (isDark) Color(0xFF0B0E16).copy(alpha = 0.80f)
                else Color.White.copy(alpha = 0.74f)
            val prismAccentTop = lerp(scheme.primary, Color(0xFF80B8FF), 0.35f)
            val prismAccentBottom = lerp(scheme.primary, Color(0xFF4A82F5), 0.40f)
            val prismActiveBrush = Brush.linearGradient(listOf(prismAccentTop, prismAccentBottom))
            val prismHeroActiveBrush =
                if (isDark) {
                    Brush.horizontalGradient(
                        listOf(
                            prismAccentBottom.copy(alpha = 0.36f),
                            Color(0xFF0C101A).copy(alpha = 0.86f),
                        )
                    )
                } else {
                    Brush.horizontalGradient(
                        listOf(
                            lerp(Color(0xFFDBEAFE), scheme.primaryContainer, 0.45f).copy(alpha = 0.94f),
                            Color.White.copy(alpha = 0.88f),
                        )
                    )
                }
            val prismRim = ZeroOneBorderSpec(
                width = 1.dp,
                brush = Brush.linearGradient(
                    if (isDark) {
                        listOf(
                            Color.White.copy(alpha = 0.32f),
                            Color.White.copy(alpha = 0.06f),
                            Color.White.copy(alpha = 0.16f),
                        )
                    } else {
                        listOf(
                            Color.White.copy(alpha = 0.94f),
                            Color.White.copy(alpha = 0.36f),
                            Color.White.copy(alpha = 0.72f),
                        )
                    }
                ),
            )
            val prismActiveRim = ZeroOneBorderSpec(
                width = 1.15.dp,
                brush = Brush.linearGradient(
                    listOf(
                        prismAccentTop.copy(alpha = if (isDark) 0.58f else 0.44f),
                        Color.White.copy(alpha = if (isDark) 0.14f else 0.30f),
                    )
                ),
            )
            val solarFillBrush = Brush.verticalGradient(listOf(Color(0xFFFFF9E6), Color(0xFFFFD970)))
            val acousticFillBrush = Brush.verticalGradient(listOf(Color(0xFFF5FAFF), Color(0xFF96D0FF)))
            val onPrismActive = if (isDark) Color(0xFF06101F) else Color.White

            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 30.dp,
                heroActiveCorner = 30.dp,
                heroIconActiveCorner = 15.dp,
                mediaCorner = 28.dp,
                sliderCorner = 28.dp,
                sliderWidth = 56.dp,
                tileShape = CircleShape,
                tileActiveCorner = 22.dp,
                tileInactiveCorner = 33.dp,
                tileSize = 66.dp,
                bentoHeight = 174.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = true,
                heroActiveBg = obsidianBg,
                heroActiveBrush = prismHeroActiveBrush,
                heroInactiveBg = obsidianBg,
                heroInactiveBrush = null,
                heroActiveBorder = prismActiveRim,
                heroInactiveBorder = prismRim,
                heroIconDiscActiveBg = prismAccentBottom,
                heroIconDiscInactiveBg =
                    if (isDark) Color.White.copy(alpha = 0.11f)
                    else Color(0xFF0F172A).copy(alpha = 0.08f),
                heroIconActiveTint = onPrismActive,
                heroIconInactiveTint = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B),
                heroTitleActive = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A),
                heroTitleInactive = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A),
                heroSubtitleActive =
                    if (isDark) lerp(prismAccentTop, Color.White, 0.20f)
                    else lerp(scheme.primary, Color(0xFF2563EB), 0.40f),
                heroSubtitleInactive = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                mediaCardBg = obsidianBg,
                mediaCardBrush = null,
                mediaCardBorder = prismRim,
                mediaContentPrimary = if (isDark) Color.White else Color(0xFF0F172A),
                mediaContentSecondary = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569),
                mediaAccentTint = if (isDark) Color.White else prismAccentBottom,
                sliderTrackBg =
                    if (isDark) Color(0xFF0B0E16).copy(alpha = 0.84f)
                    else Color(0xFF1E293B).copy(alpha = 0.14f),
                sliderTrackBrush = null,
                sliderFillBg = Color(0xFFFFE599),
                sliderFillBrush = solarFillBrush,
                volumeSliderFillBg = Color(0xFFBAE0FF),
                volumeSliderFillBrush = acousticFillBrush,
                sliderBorder = prismRim,
                brightnessIconOnFill = Color(0xFFB45309),
                brightnessIconOnTrack = if (isDark) Color(0xFFFDE68A) else Color(0xFF92400E),
                volumeIconOnFill = Color(0xFF0F172A),
                volumeIconOnTrack = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B),
                sliderIconBadgeBg = null,
                tileActiveBg = prismAccentBottom,
                tileActiveBrush = prismActiveBrush,
                tileInactiveBg = obsidianBg,
                tileInactiveBrush = null,
                tileUnavailableBg = obsidianBg.copy(alpha = 0.62f),
                tileActiveIcon = onPrismActive,
                tileInactiveIcon = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B),
                tileUnavailableIcon = if (isDark) Color.White.copy(alpha = 0.48f) else Color.Black.copy(alpha = 0.40f),
                tileActiveBorder = prismActiveRim,
                tileInactiveBorder = prismRim,
                tileLabelColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B),
                footerPillBg = obsidianBg,
                footerPillBorder = prismRim,
                footerDotActive = if (isDark) Color.White else prismAccentBottom,
                footerDotInactive = if (isDark) Color.White.copy(alpha = 0.34f) else Color(0xFF0F172A).copy(alpha = 0.26f),
                footerIconTint = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A),
                footerEditCorner = 99.dp,
                showHyperOsSmartHub = true,
            )
        }

        ZeroOneQsPreset.M3_EXPRESSIVE -> {
            // Material 3 Expressive (#7): Rich Monet tonal surfaces (no translucent glass),
            // bold Hero pill->squircle shift, Primary (Brightness) + Tertiary (Volume) tonal
            // squircle sliders, wavy media scrubber, and Circle->16dp Expressive Squircle tiles.
            val tonalSurface =
                if (isDark) scheme.surfaceContainerHigh
                else scheme.surfaceContainerLowest
            val sliderTrackTonal =
                if (isDark) scheme.surfaceContainerHigh
                else scheme.surfaceContainerHighest
            val editBorder = if (isDark) {
                null
            } else {
                ZeroOneBorderSpec(
                    width = 1.dp,
                    brush = SolidColor(scheme.primary.copy(alpha = 0.38f)),
                )
            }

            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 34.dp,
                heroActiveCorner = 20.dp,
                heroIconActiveCorner = 14.dp,
                mediaCorner = 30.dp,
                sliderCorner = 22.dp,
                sliderWidth = 54.dp,
                sliderFillTopCorner = 14.dp,
                tileShape = CircleShape,
                tileActiveCorner = 18.dp,
                tileInactiveCorner = 33.dp,
                tileSize = 66.dp,
                bentoHeight = 174.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = true,
                heroActiveBg = scheme.primary,
                heroActiveBrush = null,
                heroInactiveBg = tonalSurface,
                heroInactiveBrush = null,
                heroActiveBorder = null,
                heroInactiveBorder = null,
                heroIconDiscActiveBg = scheme.primaryContainer,
                heroIconDiscInactiveBg = scheme.surfaceContainerHighest,
                heroIconActiveTint = scheme.onPrimaryContainer,
                heroIconInactiveTint = scheme.onSurface,
                heroTitleActive = scheme.onPrimary,
                heroTitleInactive = scheme.onSurface,
                heroSubtitleActive = scheme.onPrimary.copy(alpha = 0.84f),
                heroSubtitleInactive = scheme.onSurfaceVariant,
                mediaCardBg = tonalSurface,
                mediaCardBrush = null,
                mediaCardBorder = null,
                mediaContentPrimary = scheme.onSurface,
                mediaContentSecondary = scheme.onSurfaceVariant,
                mediaAccentTint = scheme.primary,
                useWavyMediaProgress = true,
                sliderTrackBg = sliderTrackTonal,
                sliderTrackBrush = null,
                sliderFillBg = scheme.primary,
                sliderFillBrush = null,
                volumeSliderFillBg = scheme.tertiary,
                volumeSliderFillBrush = null,
                sliderBorder = null,
                brightnessIconOnFill = scheme.onPrimary,
                brightnessIconOnTrack = scheme.onSurface,
                volumeIconOnFill = scheme.onTertiary,
                volumeIconOnTrack = scheme.onSurface,
                sliderIconBadgeBg = null,
                tileActiveBg = scheme.primary,
                tileActiveBrush = null,
                tileInactiveBg = tonalSurface,
                tileInactiveBrush = null,
                tileUnavailableBg = tonalSurface.copy(alpha = 0.62f),
                tileActiveIcon = scheme.onPrimary,
                tileInactiveIcon = scheme.onSurface,
                tileUnavailableIcon = scheme.onSurfaceVariant.copy(alpha = 0.48f),
                tileActiveBorder = null,
                tileInactiveBorder = null,
                tileLabelColor = scheme.onSurface,
                footerPillBg = if (isDark) scheme.surfaceContainerHighest else scheme.primaryContainer,
                footerPillBorder = editBorder,
                footerDotActive = scheme.primary,
                footerDotInactive = scheme.onSurfaceVariant.copy(alpha = 0.34f),
                footerIconTint = if (isDark) scheme.onSurface else scheme.onPrimaryContainer,
                footerEditCorner = 13.dp,
            )
        }

        ZeroOneQsPreset.SOFT_DEPTH -> {
            // Soft Depth Modern UI (#8): Tactile spatial elevation — Velvet Slate (dark) &
            // Ceramic Cloud (light) with top-light falloff gradients, hairline top specular bevel,
            // hardware-accelerated soft ambient shadow, recessed slider wells with 4dp floating
            // ceramic fill pills, and elevated 23dp satin squircle tiles.
            val softSurfaceBg = if (isDark) Color(0xFF1D2331) else Color(0xFFF9FBFE)
            val softSurfaceBrush = Brush.verticalGradient(
                if (isDark) listOf(Color(0xFF252D3D), Color(0xFF171C28))
                else listOf(Color(0xFFFFFFFF), Color(0xFFF1F5FB))
            )
            val softWellBrush = Brush.verticalGradient(
                if (isDark) listOf(Color(0xFF0A0E16), Color(0xFF161C28))
                else listOf(Color(0xFFD2DDEB), Color(0xFFE3EBF5))
            )
            val softRim = if (isDark) {
                null
            } else {
                ZeroOneBorderSpec(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.98f),
                            Color.White.copy(alpha = 0.30f),
                            Color(0xFFCBD5E1).copy(alpha = 0.50f),
                        )
                    ),
                )
            }
            val satinTop = lerp(Color(0xFF7DD3FC), scheme.primary, 0.28f)
            val satinBottom = lerp(Color(0xFF3B82F6), scheme.primary, 0.35f)
            val satinActiveBrush = Brush.linearGradient(listOf(satinTop, satinBottom))
            val softActiveRim = if (isDark) {
                null
            } else {
                ZeroOneBorderSpec(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.72f),
                            satinBottom.copy(alpha = 0.25f),
                        )
                    ),
                )
            }
            val softHeroActiveRim = if (isDark) {
                null
            } else {
                ZeroOneBorderSpec(
                    width = 1.1.dp,
                    brush = SolidColor(satinTop.copy(alpha = 0.32f)),
                )
            }
            val brightCeramicBrush = Brush.verticalGradient(
                if (isDark) listOf(Color(0xFFFFFFFF), Color(0xFFFDE68A))
                else listOf(Color(0xFFFFFFFF), Color(0xFFF3F6FC))
            )
            val volCeramicBrush = Brush.verticalGradient(
                if (isDark) listOf(Color(0xFFFFFFFF), Color(0xFFBAE6FD))
                else listOf(Color(0xFFFFFFFF), Color(0xFFF3F6FC))
            )
            val onSatin = if (isDark) Color(0xFF082F49) else Color.White

            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 26.dp,
                heroActiveCorner = 26.dp,
                heroIconActiveCorner = 16.dp,
                mediaCorner = 28.dp,
                sliderCorner = 28.dp,
                sliderWidth = 56.dp,
                sliderFillInset = 4.dp,
                tileShape = RoundedCornerShape(23.dp),
                tileSize = 66.dp,
                bentoHeight = 174.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = true,
                heroActiveBg = softSurfaceBg,
                heroActiveBrush = softSurfaceBrush,
                heroInactiveBg = softSurfaceBg,
                heroInactiveBrush = softSurfaceBrush,
                heroActiveBorder = softHeroActiveRim,
                heroInactiveBorder = softRim,
                heroIconDiscActiveBg = satinBottom,
                heroIconDiscInactiveBg = if (isDark) Color(0xFF0D121B) else Color(0xFFD8E2EF),
                heroIconActiveTint = onSatin,
                heroIconInactiveTint = if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155),
                heroTitleActive = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A),
                heroTitleInactive = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A),
                heroSubtitleActive = if (isDark) satinTop else Color(0xFF2563EB),
                heroSubtitleInactive = if (isDark) Color(0xFF64748B) else Color(0xFF64748B),
                mediaCardBg = softSurfaceBg,
                mediaCardBrush = softSurfaceBrush,
                mediaCardBorder = softRim,
                mediaContentPrimary = if (isDark) Color.White else Color(0xFF0F172A),
                mediaContentSecondary = if (isDark) Color(0xFFCBD5E1) else Color(0xFF64748B),
                mediaAccentTint = if (isDark) Color.White else Color(0xFF2563EB),
                sliderTrackBg = if (isDark) Color(0xFF0E131D) else Color(0xFFD9E3F0),
                sliderTrackBrush = softWellBrush,
                sliderFillBg = Color.White,
                sliderFillBrush = brightCeramicBrush,
                volumeSliderFillBg = Color.White,
                volumeSliderFillBrush = volCeramicBrush,
                sliderBorder = if (isDark) {
                    null
                } else {
                    ZeroOneBorderSpec(
                        width = 0.85.dp,
                        brush = SolidColor(Color.White.copy(alpha = 0.72f)),
                    )
                },
                brightnessIconOnFill = if (isDark) Color(0xFF92400E) else Color(0xFFD97706),
                brightnessIconOnTrack = if (isDark) Color(0xFFFDE68A) else Color(0xFFB45309),
                volumeIconOnFill = if (isDark) Color(0xFF0F172A) else Color(0xFF2563EB),
                volumeIconOnTrack = if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155),
                sliderIconBadgeBg = null,
                tileActiveBg = satinBottom,
                tileActiveBrush = satinActiveBrush,
                tileInactiveBg = softSurfaceBg,
                tileInactiveBrush = softSurfaceBrush,
                tileUnavailableBg = softSurfaceBg.copy(alpha = 0.64f),
                tileActiveIcon = onSatin,
                tileInactiveIcon = if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155),
                tileUnavailableIcon = if (isDark) Color.White.copy(alpha = 0.46f) else Color.Black.copy(alpha = 0.40f),
                tileActiveBorder = softActiveRim,
                tileInactiveBorder = softRim,
                tileLabelColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155),
                footerPillBg = softSurfaceBg,
                footerPillBorder = softRim,
                footerDotActive = if (isDark) satinTop else Color(0xFF2563EB),
                footerDotInactive = if (isDark) Color.White.copy(alpha = 0.28f) else Color(0xFF64748B).copy(alpha = 0.40f),
                footerIconTint = if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B),
                cardShadowElevation = if (isDark) 7.dp else 5.dp,
                cardAmbientShadowColor = if (isDark) Color(0xFF020409) else Color(0xFF1E293B),
                activeTileShadowColor = satinBottom,
                footerEditCorner = 99.dp,
                defaultRingerModule = true,
            )
        }

        ZeroOneQsPreset.NOTHING_OS -> {
            // Authentic Nothing OS 3.0 (Dark & Light):
            // Clean monochrome matte surfaces (Dark: #1F2124 inactive / #3E4147 active;
            // Light: #C8CACD inactive / #FFFFFF active), reserving Nothing Red (#D71920)
            // strictly for spotlight alert/utility tiles (Torch, Screen Record, DND, Mute).
            val matteInactive = if (isDark) Color(0xFF1F2124) else Color(0xFFC8CACD)
            val matteActive = if (isDark) Color(0xFF3E4147) else Color(0xFFFFFFFF)
            val matteTrack = if (isDark) Color(0xFF1B1D20) else Color(0xFFC8CACD)
            val sliderFill = if (isDark) Color(0xFF4A4D53) else Color(0xFFFFFFFF)
            val nothingRed = Color(0xFFD71920)
            val onActive = if (isDark) Color.White else Color(0xFF141517)
            val onInactive = if (isDark) Color.White.copy(alpha = 0.88f) else Color(0xFF1E2023)
            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 32.dp,
                mediaCorner = 24.dp,
                sliderCorner = 28.dp,
                sliderWidth = 60.dp,
                tileShape = CircleShape,
                tileSize = 66.dp,
                bentoHeight = 148.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = false,
                heroActiveBg = matteActive,
                heroActiveBrush = null,
                heroInactiveBg = matteInactive,
                heroInactiveBrush = null,
                heroActiveBorder = null,
                heroInactiveBorder = null,
                heroIconDiscActiveBg = Color.Transparent,
                heroIconDiscInactiveBg = Color.Transparent,
                heroIconActiveTint = onActive,
                heroIconInactiveTint = onInactive,
                heroTitleActive = onActive,
                heroTitleInactive = onInactive,
                heroSubtitleActive = onActive.copy(alpha = 0.68f),
                heroSubtitleInactive = onInactive.copy(alpha = 0.56f),
                mediaCardBg = matteInactive,
                mediaCardBrush = null,
                mediaCardBorder = null,
                mediaContentPrimary = if (isDark) Color.White else Color(0xFF141517),
                mediaContentSecondary = if (isDark) Color.White.copy(alpha = 0.64f) else Color(0xFF5A5E63),
                mediaAccentTint = nothingRed,
                sliderTrackBg = matteTrack,
                sliderTrackBrush = null,
                sliderFillBg = sliderFill,
                sliderFillBrush = null,
                sliderBorder = null,
                brightnessIconOnFill = onActive,
                brightnessIconOnTrack = onInactive,
                volumeIconOnFill = onActive,
                volumeIconOnTrack = onInactive,
                sliderIconBadgeBg = null,
                tileActiveBg = matteActive,
                tileActiveBrush = null,
                tileInactiveBg = matteInactive,
                tileInactiveBrush = null,
                tileUnavailableBg = matteInactive.copy(alpha = 0.55f),
                tileActiveIcon = onActive,
                tileInactiveIcon = onInactive,
                tileUnavailableIcon = onInactive.copy(alpha = 0.38f),
                tileActiveBorder = null,
                tileInactiveBorder = null,
                tileLabelColor = onInactive,
                footerPillBg = matteInactive,
                footerPillBorder = null,
                footerDotActive = onActive,
                footerDotInactive = onInactive.copy(alpha = 0.32f),
                footerIconTint = onInactive,
                useVerticalTileGrid = false,
                defaultRingerModule = true,
                isNothingLayout = true,
            )
        }

        ZeroOneQsPreset.ZEROONE_GLASS -> {
            // ZeroOne Glass: Frosted dark-charcoal / porcelain glass surfaces with crisp specular
            // rims, luminous lavender-Monet active hero pills & squircles, and a unified horizontal
            // frosted glass slider deck (Brightness + Auto + Volume).
            val glassCard = if (isDark) Color(0x78252C3A) else Color(0xCCF4F7FC)
            val glassDeckTrack = if (isDark) Color(0x70565978) else Color(0x528A8CB5)
            val glassRim = ZeroOneBorderSpec(
                width = 0.85.dp,
                brush = Brush.verticalGradient(
                    if (isDark) {
                        listOf(
                            Color.White.copy(alpha = 0.30f),
                            Color.White.copy(alpha = 0.08f),
                        )
                    } else {
                        listOf(
                            Color.White.copy(alpha = 0.92f),
                            Color.Black.copy(alpha = 0.08f),
                        )
                    }
                ),
            )
            val activeLavenderStart =
                if (isDark) lerp(scheme.primaryContainer, Color(0xFFCBC9FF), 0.42f)
                else lerp(scheme.primaryContainer, Color(0xFFC4C2FF), 0.35f)
            val activeLavenderEnd =
                if (isDark) lerp(scheme.primaryContainer, Color(0xFFAAB0FF), 0.48f)
                else lerp(scheme.primaryContainer, Color(0xFFA8AEFF), 0.40f)
            val activeHeroBrush = Brush.horizontalGradient(listOf(activeLavenderStart, activeLavenderEnd))
            val activeTilePlate =
                if (isDark) lerp(Color(0xFFF0EEFF), scheme.primaryContainer, 0.32f)
                else lerp(scheme.primaryContainer, Color(0xFFD8D6FF), 0.30f)
            val activeTileBrush = Brush.verticalGradient(
                listOf(
                    lerp(activeTilePlate, Color.White, 0.36f),
                    activeTilePlate,
                )
            )
            val activeSliderBrush = Brush.horizontalGradient(
                listOf(
                    lerp(activeTilePlate, Color.White, 0.42f),
                    activeLavenderStart,
                )
            )
            val activeRim = ZeroOneBorderSpec(
                width = 0.85.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.72f),
                        Color.White.copy(alpha = 0.16f),
                    )
                ),
            )
            val onLavenderInk = Color(0xFF141728)
            val inactiveInk = if (isDark) Color(0xFFF3F6FC) else Color(0xFF1A1F2B)

            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 28.dp,
                heroActiveCorner = 28.dp,
                mediaCorner = 24.dp,
                sliderCorner = 26.dp,
                sliderWidth = 60.dp,
                tileShape = RoundedCornerShape(22.dp),
                tileActiveCorner = 22.dp,
                tileInactiveCorner = 22.dp,
                tileSize = 64.dp,
                bentoHeight = 152.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = false,
                heroActiveBg = activeLavenderStart,
                heroActiveBrush = activeHeroBrush,
                heroInactiveBg = glassCard,
                heroInactiveBrush = null,
                heroActiveBorder = activeRim,
                heroInactiveBorder = glassRim,
                heroIconDiscActiveBg = Color.White.copy(alpha = 0.24f),
                heroIconDiscInactiveBg = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.07f),
                heroIconActiveTint = onLavenderInk,
                heroIconInactiveTint = inactiveInk,
                heroTitleActive = onLavenderInk,
                heroTitleInactive = inactiveInk,
                heroSubtitleActive = onLavenderInk.copy(alpha = 0.74f),
                heroSubtitleInactive = inactiveInk.copy(alpha = 0.64f),
                mediaCardBg = glassCard,
                mediaCardBrush = null,
                mediaCardBorder = glassRim,
                mediaContentPrimary = inactiveInk,
                mediaContentSecondary = inactiveInk.copy(alpha = 0.68f),
                mediaAccentTint = activeLavenderStart,
                sliderTrackBg = glassDeckTrack,
                sliderTrackBrush = null,
                sliderFillBg = activeTilePlate,
                sliderFillBrush = activeSliderBrush,
                volumeSliderFillBg = activeTilePlate,
                volumeSliderFillBrush = activeSliderBrush,
                sliderBorder = glassRim,
                brightnessIconOnFill = onLavenderInk,
                brightnessIconOnTrack = inactiveInk,
                volumeIconOnFill = onLavenderInk,
                volumeIconOnTrack = inactiveInk,
                sliderIconBadgeBg = null,
                tileActiveBg = activeTilePlate,
                tileActiveBrush = activeTileBrush,
                tileInactiveBg = glassCard,
                tileInactiveBrush = null,
                tileUnavailableBg = glassCard.copy(alpha = 0.45f),
                tileActiveIcon = onLavenderInk,
                tileInactiveIcon = inactiveInk,
                tileUnavailableIcon = inactiveInk.copy(alpha = 0.38f),
                tileActiveBorder = activeRim,
                tileInactiveBorder = glassRim,
                tileLabelColor = inactiveInk.copy(alpha = 0.90f),
                footerPillBg = glassCard,
                footerPillBorder = glassRim,
                footerDotActive = activeLavenderStart,
                footerDotInactive = inactiveInk.copy(alpha = 0.30f),
                footerIconTint = inactiveInk,
                twoLineTileLabels = false,
                useHorizontalGlassDeck = true,
            )
        }

        ZeroOneQsPreset.LIQUID_ACRYLIC -> {
            // ColorOS 17 (Living Flow / Liquid Acrylic):
            // Deep smoky translucent acrylic glass surfaces (never milky/cloudy fog) with
            // razor-sharp Contour Glow specular rims, pure-white active circular discs with
            // vivid ColorOS semantic icons, 4-column aligned chunky vertical sliders, 2-line
            // tile labels, comet-tail media card, and 3-way frosted ringer capsule.
            val colorOsBlue = Color(0xFF0A84FF)
            val colorOsSun = Color(0xFFFFA000)
            val acrylicCardBg = if (isDark) Color(0x5E15161E) else Color(0xC6FFFFFF)
            val acrylicActiveBg = if (isDark) Color(0x6E1B1D27) else Color(0xE0FFFFFF)
            val acrylicBrush = Brush.verticalGradient(
                if (isDark) {
                    listOf(
                        Color(0x701C1E28),
                        Color(0x5212131A),
                        Color(0x66191B24),
                    )
                } else {
                    listOf(
                        Color.White.copy(alpha = 0.88f),
                        Color.White.copy(alpha = 0.68f),
                        Color.White.copy(alpha = 0.80f),
                    )
                }
            )
            val acrylicActiveHeroBrush = Brush.verticalGradient(
                if (isDark) {
                    listOf(
                        Color(0x78222532),
                        Color(0x5C151721),
                        Color(0x701E202C),
                    )
                } else {
                    listOf(
                        Color.White.copy(alpha = 0.94f),
                        Color.White.copy(alpha = 0.78f),
                        Color.White.copy(alpha = 0.88f),
                    )
                }
            )
            val contourGlowRim = ZeroOneBorderSpec(
                width = 1.0.dp,
                brush = Brush.verticalGradient(
                    if (isDark) {
                        listOf(
                            Color.White.copy(alpha = 0.34f),
                            Color.White.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.24f),
                        )
                    } else {
                        listOf(
                            Color.White.copy(alpha = 0.96f),
                            Color.White.copy(alpha = 0.36f),
                            Color.White.copy(alpha = 0.68f),
                        )
                    }
                ),
            )
            val contourGlowActiveRim = ZeroOneBorderSpec(
                width = 1.15.dp,
                brush = Brush.verticalGradient(
                    if (isDark) {
                        listOf(
                            Color.White.copy(alpha = 0.48f),
                            Color.White.copy(alpha = 0.14f),
                            Color.White.copy(alpha = 0.32f),
                        )
                    } else {
                        listOf(
                            Color.White.copy(alpha = 1.0f),
                            Color.White.copy(alpha = 0.45f),
                            Color.White.copy(alpha = 0.78f),
                        )
                    }
                ),
            )
            val whitePlate = if (isDark) Color(0xFCFFFFFF) else Color(0xFF151822)
            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 34.dp,
                mediaCorner = 28.dp,
                sliderCorner = 30.dp,
                sliderWidth = 62.dp,
                tileShape = CircleShape,
                tileSize = 62.dp,
                bentoHeight = 160.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = true,
                heroActiveBg = acrylicActiveBg,
                heroActiveBrush = acrylicActiveHeroBrush,
                heroInactiveBg = acrylicCardBg,
                heroInactiveBrush = acrylicBrush,
                heroActiveBorder = contourGlowActiveRim,
                heroInactiveBorder = contourGlowRim,
                heroIconDiscActiveBg = whitePlate,
                heroIconDiscInactiveBg = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f),
                heroIconActiveTint = if (isDark) colorOsBlue else Color.White,
                heroIconInactiveTint = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF191D26),
                heroTitleActive = if (isDark) Color.White else Color(0xFF12151E),
                heroTitleInactive = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF232833),
                heroSubtitleActive = if (isDark) Color.White.copy(alpha = 0.68f) else Color(0xFF474E5E),
                heroSubtitleInactive = if (isDark) Color.White.copy(alpha = 0.54f) else Color(0xFF5A6273),
                mediaCardBg = acrylicCardBg,
                mediaCardBrush = acrylicBrush,
                mediaCardBorder = contourGlowRim,
                mediaContentPrimary = if (isDark) Color.White else Color(0xFF141821),
                mediaContentSecondary = if (isDark) Color.White.copy(alpha = 0.62f) else Color(0xFF4C5464),
                mediaAccentTint = colorOsBlue,
                sliderTrackBg = if (isDark) Color(0x5E15161E) else Color(0x42000000),
                sliderTrackBrush = acrylicBrush,
                sliderFillBg = Color(0xFFFFFFFF),
                sliderFillBrush = null,
                sliderBorder = contourGlowRim,
                brightnessIconOnFill = colorOsSun,
                brightnessIconOnTrack = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF2A303D),
                volumeIconOnFill = colorOsBlue,
                volumeIconOnTrack = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF2A303D),
                sliderIconBadgeBg = null,
                tileActiveBg = whitePlate,
                tileActiveBrush = null,
                tileInactiveBg = acrylicCardBg,
                tileInactiveBrush = acrylicBrush,
                tileUnavailableBg = acrylicCardBg.copy(alpha = 0.45f),
                tileActiveIcon = if (isDark) colorOsBlue else Color.White,
                tileInactiveIcon = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF191D26),
                tileUnavailableIcon = if (isDark) Color.White.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.36f),
                tileActiveBorder = null,
                tileInactiveBorder = contourGlowRim,
                tileLabelColor = if (isDark) Color.White.copy(alpha = 0.92f) else Color(0xFF191D26),
                footerPillBg = acrylicCardBg,
                footerPillBorder = contourGlowRim,
                footerDotActive = if (isDark) Color.White else Color(0xFF181C24),
                footerDotInactive = if (isDark) Color.White.copy(alpha = 0.34f) else Color.Black.copy(alpha = 0.24f),
                footerIconTint = if (isDark) Color.White else Color(0xFF181C24),
                useColumnAlignedSliders = true,
                useSemanticHyperOsAccents = isDark,
                defaultRingerModule = true,
                twoLineTileLabels = true,
                useCometMediaProgress = true,
                useContourGlow = true,
            )
        }

        ZeroOneQsPreset.BLOCKS -> blocksStyleSpec(isDark, scheme)
        ZeroOneQsPreset.ONE_UI -> oneUiStyleSpec(isDark, scheme)
        ZeroOneQsPreset.NOTHING_STACK -> nothingStackStyleSpec(isDark)
        ZeroOneQsPreset.HYPER_STACK -> hyperStackStyleSpec()

        ZeroOneQsPreset.DEFAULT -> {
            // Unused by Control Center layout (DEFAULT keeps stock AOSP/ZeroOne path),
            // provided for completeness.
            ZeroOneCcStyleSpec(
                preset = preset,
                heroPillCorner = 24.dp,
                mediaCorner = 24.dp,
                sliderCorner = 21.dp,
                sliderWidth = 60.dp,
                tileShape = CircleShape,
                tileSize = 56.dp,
                bentoHeight = 170.dp,
                gridColumns = 4,
                gridRowsWithLabels = 3,
                gridRowsIconOnly = 4,
                heroUsesIconDisc = false,
                heroActiveBg = scheme.primary,
                heroActiveBrush = null,
                heroInactiveBg = scheme.surfaceContainerHigh,
                heroInactiveBrush = null,
                heroActiveBorder = null,
                heroInactiveBorder = null,
                heroIconDiscActiveBg = scheme.primary,
                heroIconDiscInactiveBg = scheme.surfaceContainerHighest,
                heroIconActiveTint = scheme.onPrimary,
                heroIconInactiveTint = scheme.onSurface,
                heroTitleActive = scheme.onPrimary,
                heroTitleInactive = scheme.onSurface,
                heroSubtitleActive = scheme.onPrimary.copy(alpha = 0.8f),
                heroSubtitleInactive = scheme.onSurfaceVariant,
                mediaCardBg = scheme.surfaceContainerHigh,
                mediaCardBrush = null,
                mediaCardBorder = null,
                mediaContentPrimary = scheme.onSurface,
                mediaContentSecondary = scheme.onSurfaceVariant,
                mediaAccentTint = scheme.primary,
                sliderTrackBg = scheme.surfaceContainerHigh,
                sliderTrackBrush = null,
                sliderFillBg = scheme.primary,
                sliderFillBrush = null,
                sliderBorder = null,
                brightnessIconOnFill = scheme.onPrimary,
                brightnessIconOnTrack = scheme.onSurface,
                volumeIconOnFill = scheme.onPrimary,
                volumeIconOnTrack = scheme.onSurface,
                sliderIconBadgeBg = null,
                tileActiveBg = scheme.primary,
                tileActiveBrush = null,
                tileInactiveBg = scheme.surfaceContainerHigh,
                tileInactiveBrush = null,
                tileUnavailableBg = scheme.surface.copy(alpha = 0.18f),
                tileActiveIcon = scheme.onPrimary,
                tileInactiveIcon = scheme.onSurface,
                tileUnavailableIcon = scheme.onSurfaceVariant.copy(alpha = 0.38f),
                tileActiveBorder = null,
                tileInactiveBorder = null,
                tileLabelColor = scheme.onSurface,
                footerPillBg = scheme.surfaceContainerHigh,
                footerPillBorder = null,
                footerDotActive = scheme.onSurface,
                footerDotInactive = scheme.onSurfaceVariant.copy(alpha = 0.4f),
                footerIconTint = scheme.onSurface,
            )
        }
    }
    return applyZeroOneCcCustomizations(base)
}

internal fun contrastInkFor(bg: Color): Color {
    val luma = 0.299f * bg.red + 0.587f * bg.green + 0.114f * bg.blue
    return if (luma > 0.56f) Color(0xFF12141A) else Color(0xFFF6F8FC)
}

@Composable
private fun applyZeroOneCcCustomizations(base: ZeroOneCcStyleSpec): ZeroOneCcStyleSpec {
    val isDark = isSystemInDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val tileShapeMode = rememberSecureIntSetting(ZEROONE_QS_CC_TILE_SHAPE_KEY, 0)
    val tileRadiusDp = rememberSecureIntSetting(ZEROONE_QS_CC_TILE_RADIUS_KEY, 20).coerceIn(0, 32)
    val cardRadiusDp = rememberSecureIntSetting(ZEROONE_QS_CC_CARD_RADIUS_KEY, -1)
    val tileSizeMode = rememberSecureIntSetting(ZEROONE_QS_CC_TILE_SIZE_KEY, 0)
    val opacityPct = rememberSecureIntSetting(ZEROONE_QS_CC_OPACITY_KEY, 100).coerceIn(40, 100)
    val activeColorVal = rememberSecureIntSetting(ZEROONE_QS_CC_ACTIVE_COLOR_KEY, 0)
    val inactiveColorVal = rememberSecureIntSetting(ZEROONE_QS_CC_INACTIVE_COLOR_KEY, 0)
    val sliderPctMode = rememberSecureIntSetting(ZEROONE_QS_CC_SLIDER_PERCENT_KEY, 0).coerceIn(0, 2)
    val mediaStyle = rememberSecureIntSetting(ZEROONE_QS_CC_MEDIA_STYLE_KEY, 0).coerceIn(0, 3)
    val mediaBar = rememberSecureIntSetting(ZEROONE_QS_CC_MEDIA_BAR_KEY, 0).coerceIn(0, 2)
    val rimStyle = rememberSecureIntSetting(ZEROONE_QS_CC_RIM_STYLE_KEY, 0).coerceIn(0, 3)
    val morphStyle = rememberSecureIntSetting(ZEROONE_QS_CC_MORPH_STYLE_KEY, 0).coerceIn(0, 1)
    val spacingMode = rememberSecureIntSetting(ZEROONE_QS_CC_TILE_SPACING_KEY, 0).coerceIn(0, 2)

    if (tileShapeMode == 0 && cardRadiusDp < 0 && tileSizeMode == 0 && opacityPct == 100 &&
        activeColorVal == 0 && inactiveColorVal == 0 && sliderPctMode == 0 &&
        mediaStyle == 0 && mediaBar == 0 && rimStyle == 0 && morphStyle == 0 && spacingMode == 0
    ) {
        return base
    }

    var spec = base.copy(
        sliderPercentMode = sliderPctMode,
        tileSpacingMode = spacingMode,
    )

    // 1. Tile shape & custom corner radius (Pill uses adaptive horizontal capsule aspect)
    val customTileCorner: Dp? = when (tileShapeMode) {
        1 -> 99.dp // Circle
        2 -> 99.dp // Horizontal Pill Capsule
        3 -> 20.dp // Squircle
        4 -> 12.dp // Rounded Square
        5 -> tileRadiusDp.dp // Custom 0..32dp
        else -> null
    }
    if (customTileCorner != null) {
        val shape = if (tileShapeMode == 1) CircleShape else RoundedCornerShape(customTileCorner)
        spec = spec.copy(
            tileShape = shape,
            tileActiveCorner = customTileCorner,
            tileInactiveCorner = customTileCorner,
            usePillTileAspect = tileShapeMode == 2,
        )
    }

    // 1b. Active tile morph (Circle -> Squircle spring morph on toggle)
    if (morphStyle == 1 && !spec.usePillTileAspect) {
        spec = spec.copy(
            tileActiveCorner = 16.dp,
            tileInactiveCorner = 99.dp,
        )
    }

    // 2. Card corner radius override (8..32dp)
    if (cardRadiusDp in 4..36) {
        val r = cardRadiusDp.dp
        spec = spec.copy(
            heroPillCorner = r,
            heroActiveCorner = r,
            mediaCorner = r,
            sliderCorner = r,
        )
    }

    // 3. Tile size (0=Balanced, 1=Compact, 2=Large)
    when (tileSizeMode) {
        1 -> spec = spec.copy(tileSize = (spec.tileSize - 6.dp).coerceAtLeast(48.dp))
        2 -> spec = spec.copy(tileSize = (spec.tileSize + 6.dp).coerceAtMost(74.dp))
    }

    // 4. Glass translucency scale (40%..100%)
    if (opacityPct < 100) {
        val factor = opacityPct / 100f
        fun Color.scaleAlpha(): Color = copy(alpha = (alpha * factor).coerceIn(0.18f, 1f))
        spec = spec.copy(
            heroInactiveBg = spec.heroInactiveBg.scaleAlpha(),
            heroInactiveBrush = null,
            mediaCardBg = spec.mediaCardBg.scaleAlpha(),
            mediaCardBrush = null,
            sliderTrackBg = spec.sliderTrackBg.scaleAlpha(),
            sliderTrackBrush = null,
            tileInactiveBg = spec.tileInactiveBg.scaleAlpha(),
            tileInactiveBrush = null,
            footerPillBg = spec.footerPillBg.scaleAlpha(),
        )
    }

    // 5. Custom active tile color (1=Monet Primary, 2=Monet Tertiary, ARGB int)
    val resolvedActive: Color? = when (activeColorVal) {
        0 -> null
        1 -> scheme.primary
        2 -> scheme.tertiary
        else -> Color(activeColorVal)
    }
    if (resolvedActive != null) {
        val ink = contrastInkFor(resolvedActive)
        val luma = 0.299f * resolvedActive.red + 0.587f * resolvedActive.green + 0.114f * resolvedActive.blue
        val lightModeGuardRim = if (!isDark && luma > 0.72f && rimStyle == 0) {
            ZeroOneBorderSpec(0.8.dp, SolidColor(Color.Black.copy(alpha = 0.12f)))
        } else {
            spec.tileActiveBorder
        }
        spec = spec.copy(
            tileActiveBg = resolvedActive,
            tileActiveBrush = null,
            tileActiveIcon = ink,
            tileActiveBorder = lightModeGuardRim,
            heroActiveBg = resolvedActive,
            heroActiveBrush = null,
            heroActiveBorder = lightModeGuardRim,
            heroIconDiscActiveBg = ink.copy(alpha = 0.14f),
            heroIconActiveTint = ink,
            heroTitleActive = ink,
            heroSubtitleActive = ink.copy(alpha = 0.78f),
            sliderFillBg = resolvedActive,
            sliderFillBrush = null,
            volumeSliderFillBg = resolvedActive,
            volumeSliderFillBrush = null,
            brightnessIconOnFill = ink,
            volumeIconOnFill = ink,
            mediaAccentTint = resolvedActive,
            footerDotActive = resolvedActive,
            useSemanticHyperOsAccents = false,
        )
    }

    // 6. Custom inactive tile color (1=Monet Surface, ARGB int)
    val resolvedInactive: Color? = when (inactiveColorVal) {
        0 -> null
        1 -> scheme.surfaceContainerHigh
        else -> Color(inactiveColorVal)
    }
    if (resolvedInactive != null) {
        val scaled = if (opacityPct < 100) {
            resolvedInactive.copy(alpha = (resolvedInactive.alpha * (opacityPct / 100f)).coerceIn(0.18f, 1f))
        } else {
            resolvedInactive
        }
        val ink = contrastInkFor(resolvedInactive)
        spec = spec.copy(
            tileInactiveBg = scaled,
            tileInactiveBrush = null,
            tileInactiveIcon = ink,
            heroInactiveBg = scaled,
            heroInactiveBrush = null,
            heroIconDiscInactiveBg = ink.copy(alpha = 0.12f),
            heroIconInactiveTint = ink,
            heroTitleInactive = ink,
            heroSubtitleInactive = ink.copy(alpha = 0.72f),
            sliderTrackBg = scaled,
            sliderTrackBrush = null,
            brightnessIconOnTrack = ink,
            volumeIconOnTrack = ink,
        )
    }

    // 7. Media card style & progress bar style overrides
    when (mediaStyle) {
        1 -> spec = spec.copy(useThumbnailMediaCard = false, hideMediaArtwork = false)
        2 -> spec = spec.copy(useThumbnailMediaCard = true, hideMediaArtwork = false)
        3 -> spec = spec.copy(useThumbnailMediaCard = false, hideMediaArtwork = true)
    }
    when (mediaBar) {
        1 -> spec = spec.copy(useWavyMediaProgress = true, useCometMediaProgress = false)
        2 -> spec = spec.copy(useWavyMediaProgress = false, useCometMediaProgress = false)
    }

    // 8. Custom tile & card rim/border style (1=None, 2=Thin Glass, 3=Accent Glow)
    when (rimStyle) {
        1 -> {
            // When rims are removed on dark smoked-glass presets, ensure inactive surfaces stay
            // clearly legible over the dark blur scrim instead of blending into the background.
            fun Color.needsRimlessLift(): Boolean {
                if (!isDark || alpha >= 0.72f) return false
                val luma = 0.299f * red + 0.587f * green + 0.114f * blue
                return luma < 0.24f
            }
            fun Color.ensureRimlessDarkContrast(): Color =
                if (needsRimlessLift()) {
                    lerp(this, Color(0xFF2B3242), 0.30f).copy(alpha = alpha.coerceAtLeast(0.56f))
                } else {
                    this
                }
            spec = spec.copy(
                heroInactiveBg = spec.heroInactiveBg.ensureRimlessDarkContrast(),
                heroInactiveBrush = if (spec.heroInactiveBg.needsRimlessLift()) null else spec.heroInactiveBrush,
                mediaCardBg = spec.mediaCardBg.ensureRimlessDarkContrast(),
                mediaCardBrush = if (spec.mediaCardBg.needsRimlessLift()) null else spec.mediaCardBrush,
                tileInactiveBg = spec.tileInactiveBg.ensureRimlessDarkContrast(),
                tileInactiveBrush = if (spec.tileInactiveBg.needsRimlessLift()) null else spec.tileInactiveBrush,
                footerPillBg = spec.footerPillBg.ensureRimlessDarkContrast(),
                heroActiveBorder = null,
                heroInactiveBorder = null,
                mediaCardBorder = null,
                sliderBorder = null,
                tileActiveBorder = null,
                tileInactiveBorder = null,
                footerPillBorder = null,
            )
        }
        2 -> {
            val glassRim = ZeroOneBorderSpec(
                width = 0.85.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (isDark) 0.34f else 0.72f),
                        Color.White.copy(alpha = if (isDark) 0.08f else 0.22f),
                    )
                ),
            )
            spec = spec.copy(
                heroActiveBorder = glassRim,
                heroInactiveBorder = glassRim,
                mediaCardBorder = glassRim,
                sliderBorder = glassRim,
                tileActiveBorder = glassRim,
                tileInactiveBorder = glassRim,
                footerPillBorder = glassRim,
            )
        }
        3 -> {
            val accentCol = spec.tileActiveBg.copy(alpha = 0.85f)
            val glowRim = ZeroOneBorderSpec(
                width = 1.15.dp,
                brush = Brush.verticalGradient(listOf(accentCol, accentCol.copy(alpha = 0.28f))),
            )
            val softRim = ZeroOneBorderSpec(
                width = 0.85.dp,
                brush = Brush.verticalGradient(listOf(accentCol.copy(alpha = 0.55f), Color.Transparent)),
            )
            spec = spec.copy(
                heroActiveBorder = glowRim,
                heroInactiveBorder = softRim,
                mediaCardBorder = softRim,
                sliderBorder = softRim,
                tileActiveBorder = glowRim,
                tileInactiveBorder = softRim,
                footerPillBorder = softRim,
            )
        }
    }

    return spec
}

/**
 * Provides matching [TileColors] for QQS / Landscape / standard [Tile] instances whenever a
 * ZeroOne Control Center preset is active, keeping QQS and expanded QS visually unified.
 */
@Composable
fun zeroOnePresetTileColors(
    preset: ZeroOneQsPreset,
    visualState: Int,
    dualTarget: Boolean,
): TileColors? {
    if (preset == ZeroOneQsPreset.DEFAULT) return null
    if (visualState != STATE_ACTIVE && visualState != STATE_INACTIVE) return null
    val spec = rememberZeroOneCcStyleSpec(preset)
    val active = visualState == STATE_ACTIVE
    return if (active) {
        if (dualTarget && spec.heroUsesIconDisc) {
            TileColors(
                background = spec.heroActiveBg,
                iconBackground = spec.heroIconDiscActiveBg,
                label = spec.heroTitleActive,
                secondaryLabel = spec.heroSubtitleActive,
                icon = spec.heroIconActiveTint,
                backgroundBrush = spec.heroActiveBrush,
                outline = spec.heroIconDiscActiveBg,
            )
        } else {
            TileColors(
                background = spec.heroActiveBg,
                iconBackground = spec.heroIconDiscActiveBg,
                label = spec.heroTitleActive,
                secondaryLabel = spec.heroSubtitleActive,
                icon = spec.heroIconActiveTint,
                backgroundBrush = spec.heroActiveBrush,
                outline = spec.heroActiveBg,
            )
        }
    } else {
        TileColors(
            background = spec.heroInactiveBg,
            iconBackground = if (dualTarget) spec.heroIconDiscInactiveBg else Color.Transparent,
            label = spec.heroTitleInactive,
            secondaryLabel = spec.heroSubtitleInactive,
            icon = spec.heroIconInactiveTint,
            backgroundBrush = spec.heroInactiveBrush,
            outline = spec.heroIconInactiveTint,
        )
    }
}

/** Provides matching [QSTileBorder] for QQS / Landscape tiles when a Control Center preset is active. */
@Composable
fun zeroOnePresetTileBorder(
    preset: ZeroOneQsPreset,
    visualState: Int,
): QSTileBorder? {
    if (preset == ZeroOneQsPreset.DEFAULT) return null
    val spec = rememberZeroOneCcStyleSpec(preset)
    val rim = if (visualState == STATE_ACTIVE) spec.heroActiveBorder else spec.heroInactiveBorder
    return rim?.let { QSTileBorder(it.width, it.brush) }
}

/** Corner radius for horizontal fallback sliders (QQS / Landscape) when a preset is active. */
fun zeroOneHorizontalSliderCorner(preset: ZeroOneQsPreset): Dp? =
    when (preset) {
        ZeroOneQsPreset.DEFAULT -> null
        ZeroOneQsPreset.OXYGEN_OS -> 24.dp
        ZeroOneQsPreset.COLOR_OS -> 22.dp
        ZeroOneQsPreset.HYPER_OS -> 18.dp
        ZeroOneQsPreset.IOS_GLASS -> 26.dp
        ZeroOneQsPreset.ORIGIN_OS -> 20.dp
        ZeroOneQsPreset.ZEROONE_PRISM -> 26.dp
        ZeroOneQsPreset.M3_EXPRESSIVE -> 20.dp
        ZeroOneQsPreset.SOFT_DEPTH -> 26.dp
        ZeroOneQsPreset.NOTHING_OS -> 28.dp
        ZeroOneQsPreset.ZEROONE_GLASS -> 26.dp
        ZeroOneQsPreset.LIQUID_ACRYLIC -> 28.dp
        ZeroOneQsPreset.BLOCKS -> 24.dp
        ZeroOneQsPreset.ONE_UI -> 30.dp
        ZeroOneQsPreset.NOTHING_STACK -> 28.dp
        ZeroOneQsPreset.HYPER_STACK -> 28.dp
    }
