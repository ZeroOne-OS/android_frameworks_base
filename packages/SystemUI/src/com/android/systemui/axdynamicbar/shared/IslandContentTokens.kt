@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.android.systemui.axdynamicbar.shared

import android.app.ActivityOptions
import android.app.BroadcastOptions
import com.android.systemui.res.R
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.core.graphics.ColorUtils
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.android.systemui.axdynamicbar.model.IslandEvent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.Icon
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.ImageVector

internal val SpaceXxs = 2.dp
internal val SpaceXs = 4.dp
internal val SpaceSm = 6.dp
internal val SpaceMd = 8.dp
internal val SpaceLg = 12.dp
internal val SpaceXl = 14.dp
internal val SpaceXxl = 16.dp
internal val SpaceSection = 20.dp
internal val SpacePanel = 24.dp
internal val SpacePanelLarge = 28.dp

internal val ShapeXs = RoundedCornerShape(8.dp)
internal val ShapeSm = RoundedCornerShape(12.dp)
internal val ShapeLg = RoundedCornerShape(24.dp)
internal val KeyguardCardCorner = 32.dp
internal val CardCorner = 28.dp
internal val ShapeXl = RoundedCornerShape(KeyguardCardCorner)
internal val ShapeCard = RoundedCornerShape(CardCorner)

internal val SizeBadge = 14.dp
internal val SizeIconSm = 20.dp
internal val SizeIconMd = 28.dp
internal val SizeButton = 48.dp
internal val SizeButtonLg = 48.dp
internal val SizeButtonXl = 64.dp
internal val SizeAlbumSm = 52.dp
internal val SizeAlbumLg = 200.dp
internal val SizeSeekHeight = 16.dp
internal val SizeProgressHeight = 8.dp
internal val SizeStrokeWidth = 2.dp
internal val SizeStrokeThin = 1.5f
internal val SizeCompactIcon = 40.dp
internal val SizeActionHeight = 48.dp

internal const val AlphaSecondary = 0.7f
internal const val AlphaTertiary = 0.5f
internal const val AlphaHint = 0.4f
internal const val AlphaDisabled = 0.3f
internal const val AlphaSubtle = 0.15f
internal const val AlphaFaint = 0.1f
internal const val AlphaBorder = 0.08f
internal const val AlphaStatusChip = 0.14f

/** How much event accent is mixed into the status bar Dynamic Bar pill (rest is theme surface). */
internal const val StatusBarDynamicChipAccentBlend = 0.18f
internal const val AlphaIconBg = 0.16f
internal const val AlphaTrack = 0.25f

internal val TsBadge: TextStyle
    @Composable get() = MaterialTheme.typography.labelSmall.copy(
        fontSize = 8.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )


internal val BatteryChargingColor = Color(0xFF66BB6A)
internal val BatteryPowerSaveColor = Color(0xFFFFA726)
internal val BatteryNeutralColor: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant
internal val ChipContentDark = Color(0xFF1B1B1B)

// Semantic accents follow the Monet scheme (primary / secondary / tertiary / error)
// instead of a fixed palette. Warm is the theme tertiary pulled toward error so
// alarms and hotspots stay distinct from charging (tertiary) and recording (error).
internal val RedAccent: Color
    @Composable get() = MaterialTheme.colorScheme.error
internal val PinkAccent: Color
    @Composable get() = MaterialTheme.colorScheme.error
internal val OrangeAccent: Color
    @Composable get() = warmAccent()
internal val YellowAccent: Color
    @Composable get() = warmAccent()
internal val GreenAccent: Color
    @Composable get() = MaterialTheme.colorScheme.tertiary
internal val MintAccent: Color
    @Composable get() = MaterialTheme.colorScheme.tertiary
internal val TealAccent: Color
    @Composable get() = MaterialTheme.colorScheme.secondary
internal val BlueAccent: Color
    @Composable get() = MaterialTheme.colorScheme.primary
internal val IndigoAccent: Color
    @Composable get() = MaterialTheme.colorScheme.secondary
internal val PurpleAccent: Color
    @Composable get() = MaterialTheme.colorScheme.primary
internal val PausedGray: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

internal val ExpressiveCardColor: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh

@Composable
private fun warmAccent(): Color =
    lerp(MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.error, 0.42f)

/** Event accent mixed into a scheme surface, the Material tonal-container equivalent. */
@Composable
internal fun tonalContainer(accent: Color, emphasis: Float = 0.22f): Color {
    val scheme = MaterialTheme.colorScheme
    val dark = ColorUtils.calculateLuminance(scheme.surface.toArgb()) < 0.5
    val amount = (if (dark) emphasis else emphasis * 0.65f).coerceIn(0f, 1f)
    return lerp(scheme.surfaceContainerHighest, accent, amount)
}

internal val LocalObsidianIsland = compositionLocalOf { false }

/**
 * Selectable visual themes for ZeroOne Dynamic Island (persisted in Secure
 * `ax_dynamic_bar_theme`). Changes apply live without restarting SystemUI.
 */
enum class DynamicIslandTheme(val id: Int) {
    OBSIDIAN(0),
    LIQUID_GLASS(1),
    MATERIAL_YOU(2),
    HYPER_OS(3),
    NEON_GLOW(4),
    MINIMAL_LIGHT(5),
    LIQUID_ACRYLIC(6),
    /** Draws [IslandLook.INK]. Never stored as a theme, see [IslandLook.themeFor]. */
    INK(7);

    companion object {
        fun fromId(id: Int): DynamicIslandTheme =
            entries.firstOrNull { it.id == id } ?: OBSIDIAN
    }
}

internal val LocalIslandTheme = compositionLocalOf { DynamicIslandTheme.OBSIDIAN }

internal val LocalExpressiveMedia = compositionLocalOf { true }

/**
 * Selectable notification / heads-up alert presentation variants (persisted in Secure
 * `ax_dynamic_bar_notif_style`).
 */
enum class IslandNotifStyle(val id: Int) {
    CLASSIC(0),
    EXPRESSIVE_CARD(1),
    LIQUID_GLASS(2),
    MINIMAL_TICKER(3),
    SPLIT_BUBBLE(4);

    companion object {
        fun fromId(id: Int): IslandNotifStyle =
            entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}

/**
 * Selectable open animation style for the expanded island and heads-up alert overlay
 * (persisted in Secure `ax_dynamic_bar_open_anim`).
 */
enum class IslandOpenAnimStyle(val id: Int) {
    MORPH(0),
    LIQUID_DROP(1),
    SOFT_BOUNCE(2);

    companion object {
        fun fromId(id: Int): IslandOpenAnimStyle =
            entries.firstOrNull { it.id == id } ?: MORPH
    }
}

/**
 * Observes the look and the theme live so centered Dynamic Island surfaces
 * (`StatusBarDynamicIslandChip` and `StatusBarPopup`) react instantly to a switch.
 */
@Composable
internal fun rememberObservedIslandTheme(): DynamicIslandTheme {
    val context = LocalContext.current
    fun readInt(key: String): Int =
        Settings.Secure.getIntForUser(context.contentResolver, key, 0, UserHandle.USER_CURRENT)
    fun read(): DynamicIslandTheme =
        IslandLook.themeFor(
            look = IslandLook.fromId(readInt(IslandLook.KEY)),
            themeId = readInt("ax_dynamic_bar_theme"),
        )
    var theme by remember(context) { mutableStateOf(read()) }
    DisposableEffect(context) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    theme = read()
                }
            }
        listOf("ax_dynamic_bar_theme", IslandLook.KEY).forEach { key ->
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(key),
                false,
                observer,
                UserHandle.USER_ALL,
            )
        }
        theme = read()
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return theme
}

internal data class IslandThemePalette(
    val bg: Color,
    val blurBg: Color,
    val surface: Color,
    val border: Color,
    val onCard: Color,
    val secondary: Color,
    val pillBg: Color,
    val iconBtnBg: Color,
    val cornerRadius: Dp,
    val auraAlpha: Float,
    val useLiveBlur: Boolean,
    val hasBorder: Boolean,
    val borderWidth: Dp,
    val accentBorder: Boolean,
    val shadowElevation: Dp,
    val pagerDotInactive: Color,
)

/** The colors of [theme], with the text colors of [LocalCardInk] where a card has set them. */
@Composable
internal fun currentIslandPalette(
    theme: DynamicIslandTheme = LocalIslandTheme.current,
): IslandThemePalette {
    val palette = islandThemePalette(theme)
    val ink = LocalCardInk.current ?: return palette
    return palette.copy(
        onCard = ink.text,
        secondary = ink.secondary,
        pillBg = ink.overlay,
        iconBtnBg = ink.overlay,
    )
}

@Composable
private fun islandThemePalette(theme: DynamicIslandTheme): IslandThemePalette {
    val scheme = MaterialTheme.colorScheme
    val isDark = isSystemInDarkTheme()
    return when (theme) {
        DynamicIslandTheme.OBSIDIAN -> IslandThemePalette(
            bg = Color(0xFF06070A),
            blurBg = Color(0xFF06070A),
            surface = Color(0xFF141822),
            border = Color.White.copy(alpha = 0.08f),
            onCard = Color(0xFFF6F8FF),
            secondary = Color(0xA6F6F8FF),
            pillBg = Color.White.copy(alpha = 0.11f),
            iconBtnBg = Color.White.copy(alpha = 0.09f),
            cornerRadius = 34.dp,
            auraAlpha = 0.24f,
            useLiveBlur = false,
            hasBorder = true,
            borderWidth = 1.dp,
            accentBorder = false,
            shadowElevation = 24.dp,
            pagerDotInactive = Color.White.copy(alpha = 0.30f),
        )
        DynamicIslandTheme.LIQUID_GLASS -> if (isDark) {
            IslandThemePalette(
                bg = Color(0xEE10141D),
                blurBg = Color(0x8F10141D),
                surface = Color(0xFF1C2230),
                border = Color.White.copy(alpha = 0.22f),
                onCard = Color(0xFFF6F9FF),
                secondary = Color(0xB8F6F9FF),
                pillBg = Color.White.copy(alpha = 0.14f),
                iconBtnBg = Color.White.copy(alpha = 0.12f),
                cornerRadius = 32.dp,
                auraAlpha = 0.16f,
                useLiveBlur = true,
                hasBorder = true,
                borderWidth = 1.dp,
                accentBorder = false,
                shadowElevation = 20.dp,
                pagerDotInactive = Color.White.copy(alpha = 0.34f),
            )
        } else {
            IslandThemePalette(
                bg = Color(0xF0F4F7FC),
                blurBg = Color(0x9EF4F7FC),
                surface = Color(0xFFE7ECF5),
                border = Color.White.copy(alpha = 0.72f),
                onCard = Color(0xFF121620),
                secondary = Color(0xA8121620),
                pillBg = Color.Black.copy(alpha = 0.08f),
                iconBtnBg = Color.Black.copy(alpha = 0.07f),
                cornerRadius = 32.dp,
                auraAlpha = 0.14f,
                useLiveBlur = true,
                hasBorder = true,
                borderWidth = 1.dp,
                accentBorder = false,
                shadowElevation = 18.dp,
                pagerDotInactive = Color.Black.copy(alpha = 0.24f),
            )
        }
        DynamicIslandTheme.MATERIAL_YOU -> {
            val darkSurface = ColorUtils.calculateLuminance(scheme.surfaceContainerHigh.toArgb()) < 0.5
            IslandThemePalette(
                bg = scheme.surfaceContainerHigh,
                blurBg = scheme.surfaceContainerHigh,
                surface = scheme.surfaceContainerHighest,
                border = Color.Transparent,
                onCard = scheme.onSurface,
                secondary = scheme.onSurfaceVariant,
                pillBg = scheme.secondaryContainer.copy(alpha = if (darkSurface) 0.55f else 0.78f),
                iconBtnBg = scheme.surfaceContainerHighest,
                cornerRadius = 34.dp,
                auraAlpha = 0.10f,
                useLiveBlur = false,
                hasBorder = false,
                borderWidth = 0.dp,
                accentBorder = false,
                shadowElevation = 16.dp,
                pagerDotInactive = scheme.onSurface.copy(alpha = 0.28f),
            )
        }
        DynamicIslandTheme.HYPER_OS -> if (isDark) {
            IslandThemePalette(
                bg = Color(0xEC16181E),
                blurBg = Color(0xB516181E),
                surface = Color(0xFF23262F),
                border = Color.Transparent,
                onCard = Color(0xFFF7F8FA),
                secondary = Color(0xA8F7F8FA),
                pillBg = Color.White.copy(alpha = 0.12f),
                iconBtnBg = Color.White.copy(alpha = 0.10f),
                cornerRadius = 30.dp,
                auraAlpha = 0f,
                useLiveBlur = true,
                hasBorder = false,
                borderWidth = 0.dp,
                accentBorder = false,
                shadowElevation = 18.dp,
                pagerDotInactive = Color.White.copy(alpha = 0.30f),
            )
        } else {
            IslandThemePalette(
                bg = Color(0xF0F4F6FA),
                blurBg = Color(0xC2F4F6FA),
                surface = Color(0xFFE6EAF2),
                border = Color.Transparent,
                onCard = Color(0xFF151821),
                secondary = Color(0x9E151821),
                pillBg = Color.Black.copy(alpha = 0.08f),
                iconBtnBg = Color.Black.copy(alpha = 0.07f),
                cornerRadius = 30.dp,
                auraAlpha = 0f,
                useLiveBlur = true,
                hasBorder = false,
                borderWidth = 0.dp,
                accentBorder = false,
                shadowElevation = 16.dp,
                pagerDotInactive = Color.Black.copy(alpha = 0.24f),
            )
        }
        DynamicIslandTheme.NEON_GLOW -> IslandThemePalette(
            bg = Color(0xFF000000),
            blurBg = Color(0xFF000000),
            surface = Color(0xFF0E1118),
            border = scheme.primary.copy(alpha = 0.72f),
            onCard = Color(0xFFFFFFFF),
            secondary = Color(0xB3F0F4FF),
            pillBg = Color.White.copy(alpha = 0.12f),
            iconBtnBg = Color.White.copy(alpha = 0.10f),
            cornerRadius = 34.dp,
            auraAlpha = 0.38f,
            useLiveBlur = false,
            hasBorder = true,
            borderWidth = 1.25.dp,
            accentBorder = true,
            shadowElevation = 24.dp,
            pagerDotInactive = Color.White.copy(alpha = 0.32f),
        )
        DynamicIslandTheme.MINIMAL_LIGHT -> IslandThemePalette(
            bg = Color(0xFFF8F9FC),
            blurBg = Color(0xFFF8F9FC),
            surface = Color(0xFFEBEEF5),
            border = Color.Black.copy(alpha = 0.07f),
            onCard = Color(0xFF141720),
            secondary = Color(0x9E141720),
            pillBg = Color.Black.copy(alpha = 0.07f),
            iconBtnBg = Color.Black.copy(alpha = 0.06f),
            cornerRadius = 28.dp,
            auraAlpha = 0f,
            useLiveBlur = false,
            hasBorder = true,
            borderWidth = 0.75.dp,
            accentBorder = false,
            shadowElevation = 14.dp,
            pagerDotInactive = Color.Black.copy(alpha = 0.22f),
        )
        DynamicIslandTheme.LIQUID_ACRYLIC -> IslandThemePalette(
            // ColorOS 17 Fluid Cloud / Liquid Acrylic: dark translucent frosted acrylic capsule
            // with album-art/accent bottom underglow and Contour Glow specular rim.
            bg = Color(0xEC0B0D14),
            blurBg = Color(0xA40A0C13),
            surface = Color(0xFF171B27),
            border = Color.White.copy(alpha = 0.44f),
            onCard = Color(0xFFF8FAFF),
            secondary = Color(0xB8F0F4FF),
            pillBg = Color.White.copy(alpha = 0.14f),
            iconBtnBg = Color.White.copy(alpha = 0.13f),
            cornerRadius = 32.dp,
            auraAlpha = 0.46f,
            useLiveBlur = true,
            hasBorder = true,
            borderWidth = 1.15.dp,
            accentBorder = false,
            shadowElevation = 22.dp,
            pagerDotInactive = Color.White.copy(alpha = 0.36f),
        )
        DynamicIslandTheme.INK -> IslandThemePalette(
            bg = Color.Black,
            blurBg = Color.Black,
            surface = Color(0xFF1A1F21),
            border = Color.Transparent,
            onCard = Color.White,
            secondary = Color(0xFFA9B5B9),
            pillBg = Color(0xFF23292B),
            iconBtnBg = Color(0xFF23292B),
            cornerRadius = 44.dp,
            auraAlpha = 0f,
            useLiveBlur = false,
            hasBorder = false,
            borderWidth = 0.dp,
            accentBorder = false,
            shadowElevation = 18.dp,
            pagerDotInactive = Color.White.copy(alpha = 0.32f),
        )
    }
}

internal val ObsidianBg: Color
    @Composable get() = currentIslandPalette().bg
internal val ObsidianSurface: Color
    @Composable get() = currentIslandPalette().surface
internal val ObsidianBorder: Color
    @Composable get() = currentIslandPalette().border
internal val ObsidianOnCard: Color
    @Composable get() = currentIslandPalette().onCard
internal val ObsidianSecondary: Color
    @Composable get() = currentIslandPalette().secondary
internal val ObsidianPillBg: Color
    @Composable get() = currentIslandPalette().pillBg
internal val ObsidianIconBtnBg: Color
    @Composable get() = currentIslandPalette().iconBtnBg
internal val ObsidianActiveTintBg = Color(0x428EA8FF)
internal val ObsidianActiveTintFg = Color(0xFFA5BCFF)
internal val ObsidianAccent = Color(0xFF6C8CFF)
internal val ObsidianOnAccent = Color(0xFF07102A)
internal val ObsidianCapsuleCorner: Dp
    @Composable get() = currentIslandPalette().cornerRadius
internal val ObsidianCapsuleShape: RoundedCornerShape
    @Composable get() = RoundedCornerShape(ObsidianCapsuleCorner)
/**
 * Cohesive max width matching Quick Settings (`R.dimen.overlay_panel_width`) so Dynamic Island
 * expanded panels and heads-up alerts stay aligned with QS at any DPI / Smallest Width while
 * staying bounded in landscape and tablet layouts.
 */
internal val ObsidianMaxWidth: Dp
    @Composable get() = dimensionResource(R.dimen.overlay_panel_width)
internal val ObsidianEmerald = Color(0xFF4ADE80)
internal val ObsidianAmber = Color(0xFFFBBF24)
internal val ObsidianCrimson = Color(0xFFEF4444)
internal val ObsidianCoral = Color(0xFFFB7185)
internal val ObsidianSky = Color(0xFF38BDF8)

internal val ExpandedMaxWidth: Dp
    @Composable get() = dimensionResource(R.dimen.overlay_panel_width)

internal val IslandPanelHorizontalPadding: Dp
    @Composable get() = dimensionResource(R.dimen.overlay_qs_layout_horizontal_padding)

internal val SubtleGray: Color
    @Composable get() =
        if (LocalObsidianIsland.current) ObsidianSecondary
        else MaterialTheme.colorScheme.onSurfaceVariant
internal val CardBg: Color
    @Composable get() =
        if (LocalObsidianIsland.current) ObsidianBg
        else MaterialTheme.colorScheme.surfaceBright
internal val DarkCard: Color
    @Composable get() =
        if (LocalObsidianIsland.current) ObsidianSurface
        else MaterialTheme.colorScheme.surfaceContainerHigh
internal val OnCardText: Color
    @Composable get() =
        if (LocalObsidianIsland.current) ObsidianOnCard
        else MaterialTheme.colorScheme.onSurface
internal val OnCardSecondary: Color
    @Composable get() =
        if (LocalObsidianIsland.current) ObsidianSecondary
        else MaterialTheme.colorScheme.onSurfaceVariant
internal val ActionBg: Color
    @Composable get() =
        if (LocalObsidianIsland.current) ObsidianPillBg
        else MaterialTheme.colorScheme.primary
internal val OnActionText: Color
    @Composable get() =
        if (LocalObsidianIsland.current) ObsidianOnCard
        else MaterialTheme.colorScheme.onPrimary
internal val DestructiveBg: Color
    @Composable get() =
        if (LocalObsidianIsland.current) ObsidianCrimson.copy(alpha = 0.20f)
        else MaterialTheme.colorScheme.errorContainer
internal val OnDestructiveText: Color
    @Composable get() =
        if (LocalObsidianIsland.current) ObsidianCrimson
        else MaterialTheme.colorScheme.onErrorContainer

internal val CardBorderBrush: Brush
    @Composable
    get() =
        Brush.verticalGradient(
            colors =
                listOf(
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.08f),
                )
        )

internal val PillPrimary: TextStyle
    @Composable get() = MaterialTheme.typography.labelSmall.copy(
        fontWeight = FontWeight.SemiBold,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

internal val PillAccent: TextStyle
    @Composable get() = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
internal val PillMono: TextStyle
    @Composable get() = MaterialTheme.typography.labelSmall.copy(
        fontFamily = FontFamily.Monospace,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
internal val TsMono: TextStyle
    @Composable get() = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace)

internal val ShapeIconLarge = RoundedCornerShape(20.dp)
internal val ShapeIconMedium = RoundedCornerShape(16.dp)
internal val ShapeAlbum = RoundedCornerShape(16.dp)
internal val ShapeChip = RoundedCornerShape(percent = 50)
internal val ShapeCompact = RoundedCornerShape(12.dp)

@Composable
internal fun accentColorFor(event: IslandEvent): Color = eventStyleFor(event).accent

internal fun chipContentColorOn(background: Color): Color {
    val luminance = ColorUtils.calculateLuminance(background.toArgb())
    return if (luminance > 0.4) ChipContentDark else Color.White
}

/** Status bar pill fill adapted to the active [DynamicIslandTheme]. */
@Composable
internal fun statusBarDynamicChipFill(accent: Color): Color {
    val theme = LocalIslandTheme.current
    val scheme = MaterialTheme.colorScheme
    val isDark = isSystemInDarkTheme()
    return when (theme) {
        DynamicIslandTheme.OBSIDIAN -> lerp(Color(0xFF0A0D14), accent, 0.16f)
        DynamicIslandTheme.LIQUID_GLASS -> if (isDark) {
            lerp(Color(0xD6121722), accent, 0.18f)
        } else {
            lerp(Color(0xE0F2F6FC), accent, 0.14f)
        }
        DynamicIslandTheme.MATERIAL_YOU -> lerp(scheme.surfaceContainerHigh, accent, 0.24f)
        DynamicIslandTheme.HYPER_OS -> if (isDark) {
            Color(0xD916181E)
        } else {
            Color(0xE8F4F6FA)
        }
        DynamicIslandTheme.NEON_GLOW -> lerp(Color(0xFF000000), accent, 0.14f)
        DynamicIslandTheme.MINIMAL_LIGHT -> lerp(Color(0xFFF8F9FC), accent, 0.10f)
        DynamicIslandTheme.LIQUID_ACRYLIC -> lerp(Color(0xD60C0E16), accent, 0.22f)
        DynamicIslandTheme.INK -> Color.Black
    }
}

/** Status bar pill hairline border for the active [DynamicIslandTheme], or null if borderless. */
@Composable
internal fun statusBarDynamicChipBorder(accent: Color): Color? {
    val theme = LocalIslandTheme.current
    val isDark = isSystemInDarkTheme()
    return when (theme) {
        DynamicIslandTheme.OBSIDIAN -> Color.White.copy(alpha = 0.14f)
        DynamicIslandTheme.LIQUID_GLASS ->
            if (isDark) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.72f)
        DynamicIslandTheme.MATERIAL_YOU -> null
        DynamicIslandTheme.HYPER_OS -> null
        DynamicIslandTheme.NEON_GLOW -> accent.copy(alpha = 0.78f)
        DynamicIslandTheme.MINIMAL_LIGHT -> Color.Black.copy(alpha = 0.08f)
        DynamicIslandTheme.LIQUID_ACRYLIC -> Color.White.copy(alpha = 0.44f)
        DynamicIslandTheme.INK -> null
    }
}

internal fun darkenColor(color: Color, keep: Float = 0.35f): Color =
    Color(
        red = color.red * keep,
        green = color.green * keep,
        blue = color.blue * keep,
        alpha = 1f,
    )

private const val DARK_THEME_MIN_L = 0.15
private const val LIGHT_THEME_MAX_L = 0.4

private fun ensureContrast(color: Color, isDark: Boolean): Color {
    val lum = ColorUtils.calculateLuminance(color.toArgb())
    if (isDark && lum >= DARK_THEME_MIN_L) return color
    if (!isDark && lum <= LIGHT_THEME_MAX_L) return color
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color.toArgb(), hsl)
    if (isDark) {
        hsl[2] = (hsl[2] + 0.15f).coerceAtMost(0.65f)
    } else {
        hsl[2] = (hsl[2] - 0.15f).coerceAtLeast(0.25f)
    }
    return Color(ColorUtils.HSLToColor(hsl))
}

internal data class IslandColorScheme(
    val accent: Color,
    val onAccent: Color,
    val tonal: Color,
    val surfaceTint: Color,
)

@Composable
internal fun rememberIslandColors(event: IslandEvent): IslandColorScheme =
    buildColorScheme(accentColorFor(event))

@Composable
internal fun rememberMediaColors(event: IslandEvent.Media): IslandColorScheme {
    val raw = if (event.mediaColor != 0) Color(event.mediaColor) else PurpleAccent
    return buildColorScheme(raw)
}

@Composable
private fun buildColorScheme(raw: Color): IslandColorScheme {
    val isDark = ColorUtils.calculateLuminance(
        MaterialTheme.colorScheme.surface.toArgb()
    ) < 0.5
    val accent = if (!isDark) ensureContrast(raw) else raw
    return IslandColorScheme(
        accent = accent,
        onAccent = chipContentColorOn(accent),
        tonal = tonalContainer(accent),
        surfaceTint = tonalContainer(accent, emphasis = 0.12f),
    )
}

private fun ensureContrast(color: Color): Color {
    val lum = ColorUtils.calculateLuminance(color.toArgb()).toFloat()
    return if (lum > 0.5f) darkenColor(color, keep = 0.55f) else color
}

@Composable
internal fun chipAccentColorFor(event: IslandEvent): Color {
    if (event is IslandEvent.Media && event.mediaColor != 0) {
        return darkenColor(Color(event.mediaColor))
    }
    if (event is IslandEvent.AppSwitch) {
        val app = event.previousApp ?: event.recentApps.firstOrNull()
        if (app?.appIcon != null) {
            val color = rememberPaletteColor(app.appIcon!!)
            if (color != null) return color
        }
    }
    if (event is IslandEvent.Notification && event.appIcon != null) {
        val isDark = isSystemInDarkTheme()
        val color = rememberPaletteColor(event.appIcon!!)
        if (color != null) return ensureContrast(color, isDark)
    }
    if (event is IslandEvent.AospChip) {
        val ctx = LocalContext.current
        return Color(event.active.colors.background(ctx).defaultColor)
    }
    return accentColorFor(event)
}

@Composable
private fun rememberPaletteColor(drawable: Drawable): Color? {
    val color by produceState<Color?>(null, drawable) {
        
        val bitmap = try {
            withContext(Dispatchers.Main) { drawable.toBitmap(24, 24) }
        } catch (_: Exception) { null }
        value = bitmap?.let {
            withContext(Dispatchers.Default) {
                try {
                    val palette = Palette.from(it).generate()
                    val swatch =
                        palette.darkVibrantSwatch
                            ?: palette.vibrantSwatch
                            ?: palette.darkMutedSwatch
                            ?: palette.dominantSwatch
                    swatch?.let { s -> Color(s.rgb) }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }
    return color
}

/**
 * Shared themed surface modifier for both expanded Dynamic Island capsules and incoming
 * notification alert cards. Applies live backdrop blur (Liquid Glass / HyperOS), optional radial
 * accent aura, and theme-appropriate rim or borderless finish.
 */
@Composable
internal fun Modifier.dynamicIslandSurface(
    accent: Color = MaterialTheme.colorScheme.primary,
    showShadow: Boolean = true,
): Modifier {
    val theme = LocalIslandTheme.current
    val isLiquidAcrylic = theme == DynamicIslandTheme.LIQUID_ACRYLIC
    val palette = currentIslandPalette(theme)
    val shape = RoundedCornerShape(palette.cornerRadius)
    val auraColor = remember(accent, palette.auraAlpha) {
        if (palette.auraAlpha > 0f) accent.copy(alpha = palette.auraAlpha) else Color.Transparent
    }
    val borderBrush = remember(accent, palette.border, palette.hasBorder, palette.accentBorder, isLiquidAcrylic) {
        if (!palette.hasBorder) {
            null
        } else if (isLiquidAcrylic) {
            // ColorOS 17 Contour Glow: crisp specular top rim -> soft mid -> accent-tinted luminous bottom edge
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = 0.46f),
                    0.50f to Color.White.copy(alpha = 0.12f),
                    1.0f to lerp(Color.White, accent, 0.45f).copy(alpha = 0.56f),
                )
            )
        } else if (palette.accentBorder) {
            Brush.verticalGradient(
                colors = listOf(
                    accent.copy(alpha = 0.80f),
                    accent.copy(alpha = 0.26f),
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    palette.border,
                    palette.border.copy(alpha = palette.border.alpha * 0.35f),
                )
            )
        }
    }

    val base = this
        .then(
            if (showShadow) {
                Modifier.shadow(
                    elevation = palette.shadowElevation,
                    shape = shape,
                    ambientColor = Color.Black,
                    spotColor = Color.Black,
                )
            } else {
                Modifier
            }
        )
        .then(
            if (palette.useLiveBlur) {
                Modifier.surfaceBlurTinted(
                    shape = shape,
                    cornerRadius = palette.cornerRadius,
                    blurFillColor = palette.blurBg,
                    fallbackFillColor = palette.bg,
                )
            } else {
                Modifier.clip(shape).background(palette.bg)
            }
        )
        .then(
            if (isLiquidAcrylic) {
                // ColorOS 17 ambient bottom underglow synced to album art / event accent
                Modifier.drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.45f to Color.Transparent,
                                1.0f to accent.copy(alpha = 0.42f),
                            )
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.50f),
                                accent.copy(alpha = 0.16f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.50f, size.height * 1.15f),
                            radius = size.width * 0.65f,
                        ),
                        radius = size.width * 0.65f,
                        center = Offset(size.width * 0.50f, size.height * 1.15f),
                    )
                }
            } else if (palette.auraAlpha > 0f) {
                Modifier.drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(auraColor, Color.Transparent),
                            center = Offset(size.width * 0.20f, 0f),
                            radius = size.width * 0.62f,
                        ),
                        radius = size.width * 0.62f,
                        center = Offset(size.width * 0.20f, 0f),
                    )
                }
            } else {
                Modifier
            }
        )
        .then(
            if (borderBrush != null && palette.borderWidth > 0.dp) {
                Modifier.border(palette.borderWidth, borderBrush, shape)
            } else {
                Modifier
            }
        )
    return base
}

/**
 * Fluid themed Capsule container for ZeroOne Dynamic Island 2.0.
 */
@Composable
internal fun ObsidianCapsuleContainer(
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    showShadow: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    CompositionLocalProvider(LocalObsidianIsland provides true) {
        Box(
            modifier =
                modifier
                    .dynamicIslandSurface(accent, showShadow = showShadow)
                    .padding(contentPadding),
            content = content,
        )
    }
}

/** Compact animated pill-dot indicator for paging multiple live activities in one capsule. */
@Composable
internal fun ObsidianPagerIndicator(
    pageCount: Int,
    currentPage: Int,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pageCount <= 1) return
    val palette = currentIslandPalette()
    Row(
        modifier =
            modifier
                .clip(ShapeChip)
                .background(palette.bg.copy(alpha = 0.88f))
                .then(
                    if (palette.hasBorder) {
                        Modifier.border(0.75.dp, palette.border, ShapeChip)
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until pageCount) {
            val active = i == currentPage
            val dotWidth by animateDpAsState(
                targetValue = if (active) 16.dp else 5.dp,
                animationSpec = spring(dampingRatio = 0.76f, stiffness = 480f),
                label = "island_pager_dot_w",
            )
            val dotColor by animateColorAsState(
                targetValue = if (active) palette.onCard else palette.pagerDotInactive,
                label = "island_pager_dot_c",
            )
            Box(
                modifier =
                    Modifier
                        .height(5.dp)
                        .width(dotWidth)
                        .clip(CircleShape)
                        .background(dotColor)
                        .clickable { onSelectPage(i) },
            )
        }
    }
}

@Composable
internal fun StatusChip(text: String, color: Color = SubtleGray) {
    val obsidian = LocalObsidianIsland.current
    Box(
        modifier =
            Modifier.background(
                color.copy(alpha = if (obsidian) 0.18f else AlphaSubtle),
                ShapeChip,
            ).padding(
                horizontal = if (obsidian) 10.dp else SpaceXl,
                vertical = if (obsidian) 3.dp else SpaceSm,
            )
    ) {
        Text(
            text,
            color = color,
            style = if (obsidian) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun CircleButton(
    color: Color = ActionBg,
    size: Dp = 48.dp,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.size(size),
        shape = CircleShape,
        color = color,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) { content() }
    }
}

@Composable
internal fun ExpandedCardLayout(
    accentColor: Color,
    icon: @Composable () -> Unit,
    iconSize: Dp = 44.dp,
    iconBackground: Boolean = true,
    title: @Composable ColumnScope.() -> Unit,
    trailing: @Composable (() -> Unit)? = null,
    actions: @Composable (ColumnScope.() -> Unit)? = null,
) {
    val obsidian = LocalObsidianIsland.current
    if (obsidian) {
        val compactIconSize = iconSize.coerceAtMost(42.dp)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (iconBackground) {
                    Box(
                        modifier =
                            Modifier
                                .size(compactIconSize)
                                .clip(RoundedCornerShape(14.dp))
                                .background(accentColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) { icon() }
                } else {
                    Box(
                        modifier = Modifier.size(compactIconSize),
                        contentAlignment = Alignment.Center,
                    ) { icon() }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) { title() }
                trailing?.invoke()
            }
            actions?.invoke(this)
        }
        return
    }

    val blurActive = rememberSurfaceBlurActive()
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpaceLg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ShapeLg)
                .background(
                    if (blurActive) accentColor.copy(alpha = AlphaIconBg)
                    else tonalContainer(accentColor)
                )
                .padding(SpaceLg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SpaceLg),
        ) {
            if (iconBackground) {
                Box(
                    modifier = Modifier
                        .size(iconSize)
                        .clip(CircleShape)
                        .background(
                            if (blurActive) accentColor.copy(alpha = AlphaSubtle)
                            else tonalContainer(accentColor, emphasis = 0.4f)
                        ),
                    contentAlignment = Alignment.Center,
                ) { icon() }
            } else {
                Box(
                    modifier = Modifier.size(iconSize),
                    contentAlignment = Alignment.Center,
                ) { icon() }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(SpaceXs),
            ) { title() }
            trailing?.invoke()
        }
        actions?.invoke(this)
    }
}

@Composable
internal fun ActionChip(
    label: String,
    icon: ImageVector? = null,
    color: Color = OnActionText,
    bg: Color = ActionBg,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val obsidian = LocalObsidianIsland.current
    Surface(
        onClick = onClick,
        shape = ShapeChip,
        color = bg,
        modifier = modifier,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .height(if (obsidian) 38.dp else SizeActionHeight)
                    .padding(horizontal = if (obsidian) 14.dp else SpacePanel),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(
                if (obsidian) 6.dp else SpaceMd,
                Alignment.CenterHorizontally,
            ),
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    null,
                    tint = color,
                    modifier = Modifier.size(if (obsidian) 16.dp else SizeIconSm),
                )
            }
            Text(
                label,
                color = color,
                style =
                    if (obsidian) MaterialTheme.typography.labelMedium
                    else MaterialTheme.typography.labelLargeEmphasized,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/** Click action supplied by a caller that does not have a notification [android.app.PendingIntent]. */
internal data class IslandCardAction(
    val label: String,
    val onClick: () -> Unit,
    val emphasized: Boolean = false,
)

@Composable
internal fun IslandCardActionRow(actions: List<IslandCardAction>, accent: Color) {
    if (actions.isEmpty()) return
    if (actions.size == 1) {
        val action = actions.first()
        ActionChip(
            label = action.label,
            color = if (action.emphasized) accent else OnActionText,
            bg = if (action.emphasized) accent.copy(alpha = AlphaIconBg) else ActionBg,
            modifier = Modifier.fillMaxWidth(),
            onClick = action.onClick,
        )
        return
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SpaceMd)) {
        actions.forEach { action ->
            ActionChip(
                label = action.label,
                color = if (action.emphasized) accent else OnActionText,
                bg = if (action.emphasized) accent.copy(alpha = AlphaIconBg) else ActionBg,
                modifier = Modifier.weight(1f),
                onClick = action.onClick,
            )
        }
    }
}

@Composable
internal fun ExpressivePillButton(
    label: String,
    icon: ImageVector? = null,
    contentColor: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(percent = 50),
        color = backgroundColor,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = SpaceXxl),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SpaceMd, Alignment.CenterHorizontally),
        ) {
            if (icon != null) {
                Icon(
                    icon, null, tint = contentColor, modifier = Modifier.size(SizeIconSm),
                )
            }
            Text(
                label,
                color = contentColor,
                style = MaterialTheme.typography.labelLargeEmphasized,
                maxLines = 1,
            )
        }
    }
}

internal data class MediaProgress(val progress: Float, val positionMs: Long)

@Composable
internal fun rememberMediaProgress(event: IslandEvent.Media): MediaProgress {
    return MediaProgress(event.progress, event.position)
}

internal fun formatElapsedTime(ms: Long): String {
    val secs = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(secs / 60, secs % 60)
}

internal fun formatCountdownSeconds(secs: Long): String {
    val s = secs.coerceAtLeast(0)
    return "%02d:%02d".format(s / 60, s % 60)
}

internal fun formatCountdownLong(ms: Long): String {
    val secs = (ms / 1000).coerceAtLeast(0)
    val mins = secs / 60
    val hrs = mins / 60
    return if (hrs > 0) "%02d:%02d:%02d".format(hrs, mins % 60, secs % 60)
    else "%02d:%02d".format(mins, secs % 60)
}

internal fun formatStopwatch(ms: Long): String {
    val totalSecs = (ms / 1000).coerceAtLeast(0)
    val hrs = totalSecs / 3600
    val mins = (totalSecs % 3600) / 60
    val secs = totalSecs % 60
    val tenths = ((ms % 1000) / 100).coerceIn(0, 9)
    return if (hrs > 0) "%d:%02d:%02d.%d".format(hrs, mins, secs, tenths)
    else "%d:%02d.%d".format(mins, secs, tenths)
}

internal fun formatTimeAgo(timestampMs: Long, res: android.content.res.Resources): String {
    val diff = System.currentTimeMillis() - timestampMs
    if (diff < 0) return ""
    val secs = diff / 1000
    val mins = secs / 60
    val hrs = mins / 60
    val days = hrs / 24
    return when {
        secs < 60 -> res.getString(R.string.ax_dynamic_bar_just_now)
        mins < 60 -> res.getString(R.string.ax_dynamic_bar_mins_ago, mins.toInt())
        hrs < 24 -> res.getString(R.string.ax_dynamic_bar_hours_ago, hrs.toInt())
        days < 7 -> res.getString(R.string.ax_dynamic_bar_days_ago, days.toInt())
        else -> res.getString(R.string.ax_dynamic_bar_weeks_ago, (days / 7).toInt())
    }
}

@Composable
internal fun Drawable.toScaledBitmap(sizeDp: Dp): ImageBitmap {
    val px = with(LocalDensity.current) { sizeDp.roundToPx() }
    return remember(this, px) { toBitmap(px, px).asImageBitmap() }
}

internal fun chipProgressFor(event: IslandEvent, includeMediaProgress: Boolean = false): Float? =
    when (event) {
        is IslandEvent.Media ->
            if (!includeMediaProgress) null
            else if (event.duration > 0) (event.position.toFloat() / event.duration).coerceIn(0f, 1f)
            else event.progress.coerceIn(0f, 1f)
        is IslandEvent.PromotedOngoing ->
            if (event.progress >= 0f) event.progress.coerceIn(0f, 1f) else null
        is IslandEvent.Trip -> ((event.stage + 1).toFloat() / 4f).coerceIn(0.25f, 1f)
        is IslandEvent.Notification ->
            if (event.progress >= 0)
                (event.progress.toFloat() / event.progressMax).coerceIn(0f, 1f)
            else null
        else -> null
    }

internal fun iconKeyFor(event: IslandEvent): Any =
    when (event) {
        is IslandEvent.Media -> event.albumArt?.hashCode() ?: "media_default"
        is IslandEvent.Notification -> event.appIcon?.hashCode() ?: "notif_default"
        is IslandEvent.AppSwitch -> {
            val app = event.previousApp ?: event.recentApps.firstOrNull()
            app?.appIcon?.hashCode() ?: "app_default"
        }
        else -> event::class.simpleName ?: "default"
    }

internal fun textKeyFor(event: IslandEvent): Any =
    when (event) {
        is IslandEvent.Media -> "${event.track}|${event.artist}"
        is IslandEvent.Timer,
        is IslandEvent.Stopwatch,
        is IslandEvent.AudioRecording -> "tick_text"
        else -> event.id
    }

/**
 * Returns SF-style `@drawable/ax_accord_ic_nowplaying_*` for shuffle / repeat when the media
 * session’s custom-action label matches; otherwise null (use [resolveLabelIconVector]).
 */
internal fun resolveNowPlayingStyleActionDrawableRes(label: String): Int? {
    val lower = label.lowercase()
    return when {
        lower.contains("shuffle") -> R.drawable.ax_accord_ic_nowplaying_shuffle
        lower.contains("repeat one") ||
            lower.contains("repeat_one") ||
            lower.contains("repeat single") ||
            lower.contains("repeatsingle") ->
            R.drawable.ax_accord_ic_nowplaying_repeat_one
        lower.contains("repeat") -> R.drawable.ax_accord_ic_nowplaying_repeat
        else -> null
    }
}

internal fun resolveLabelIconVector(label: String): ImageVector {
    val lower = label.lowercase()
    return when {
        lower.contains("thumb") && lower.contains("up") -> Icons.Filled.ThumbUp
        lower.contains("thumb") && lower.contains("down") -> Icons.Filled.ThumbDown
        lower.contains("like") || lower.contains("love") || lower.contains("favorite") ->
            Icons.Filled.Favorite
        else -> Icons.Filled.Shuffle
    }
}

internal fun resolveLabelIcon(label: String): ImageVector = resolveLabelIconVector(label)

internal fun IslandEvent.MediaCustomAction.isShuffleAction(): Boolean {
    val labelLower = label.lowercase()
    val actionLower = action.lowercase()
    return labelLower.contains("shuffle")
        || actionLower.contains("shuffle")
        || actionLower.contains("set_shuffle_mode")
}

@Composable
internal fun CustomActionIcon(
    ca: IslandEvent.MediaCustomAction,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    if (ca.isShuffleAction()) {
        Icon(
            painter = painterResource(R.drawable.ax_accord_ic_nowplaying_shuffle),
            contentDescription = ca.label,
            tint = tint,
            modifier = modifier,
        )
        return
    }
    val appBitmap = ca.icon?.let { drawable ->
        remember(drawable) {
            try { drawable.toBitmap(48, 48).asImageBitmap() } catch (_: Exception) { null }
        }
    }
    if (appBitmap != null) {
        Icon(appBitmap, ca.label, tint = tint, modifier = modifier)
    } else {
        val vectorGlyphRes = resolveNowPlayingStyleActionDrawableRes(ca.label)
        if (vectorGlyphRes != null) {
            Icon(
                painter = painterResource(vectorGlyphRes),
                contentDescription = ca.label,
                tint = tint,
                modifier = modifier,
            )
        } else {
            Icon(resolveLabelIconVector(ca.label), ca.label, tint = tint, modifier = modifier)
        }
    }
}

internal fun PendingIntent.sendWithBal(context: Context, fillIntent: Intent? = null) {
    // The call card answers through here. A bare send is "BAL blocked", so mark the tap
    // interactive and allow the background activity start, the same way the shade does.
    val options =
        BroadcastOptions.makeBasic().apply {
            isInteractive = true
            pendingIntentBackgroundActivityStartMode =
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
        }
    send(context, 0, fillIntent, null, null, null, options.toBundle())
}

