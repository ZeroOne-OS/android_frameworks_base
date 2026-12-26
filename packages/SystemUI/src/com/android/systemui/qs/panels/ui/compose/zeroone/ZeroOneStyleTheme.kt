/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose.zeroone

import android.content.res.Configuration
import android.provider.Settings
import android.view.ContextThemeWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.android.compose.settings.rememberSystemIntSetting
import com.android.compose.theme.PlatformTheme
import com.android.systemui.res.R
import com.android.systemui.statusbar.SurfaceBlurSettings

/**
 * Whether the style is white text on glass over a dimmed wallpaper, with a light theme too. The
 * others stand on the panel color of the theme.
 */
val ZeroOneQsPreset.hasOwnBackdrop: Boolean
    get() =
        when (this) {
            ZeroOneQsPreset.HYPER_OS,
            ZeroOneQsPreset.HYPER_STACK,
            ZeroOneQsPreset.ORIGIN_OS,
            ZeroOneQsPreset.ONE_UI -> true
            else -> false
        }

/** Whether the footer draws the power button like the ones beside it instead of in the accent. */
val ZeroOneQsPreset.hasPlainPowerButton: Boolean
    get() =
        when (this) {
            ZeroOneQsPreset.OXYGEN_OS,
            ZeroOneQsPreset.COLOR_OS,
            ZeroOneQsPreset.IOS_GLASS,
            ZeroOneQsPreset.LIQUID_ACRYLIC,
            ZeroOneQsPreset.NOTHING_OS,
            ZeroOneQsPreset.NOTHING_STACK -> true
            else -> hasOwnBackdrop
        }

/** The space between the header and the footer, for a panel that fits its rows to it. */
val LocalQsContentHeight = compositionLocalOf<Dp?> { null }

private val LocalDeviceDarkTheme = compositionLocalOf<Boolean?> { null }

/** The theme the user chose, also inside [ZeroOneStyleTheme]. */
@Composable
@ReadOnlyComposable
internal fun isDeviceInDarkTheme(): Boolean = LocalDeviceDarkTheme.current ?: isSystemInDarkTheme()

/** Draws [content] with the dark theme for a style that [hasOwnBackdrop], whatever the device has. */
@Composable
fun ZeroOneStyleTheme(preset: ZeroOneQsPreset, content: @Composable () -> Unit) {
    if (!preset.hasOwnBackdrop) {
        content()
        return
    }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val deviceIsDark = isDeviceInDarkTheme()
    val darkConfiguration =
        remember(configuration) {
            Configuration(configuration).apply {
                uiMode =
                    (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                        Configuration.UI_MODE_NIGHT_YES
            }
        }
    // Built again with every configuration, as an overlay (accent colors, fonts) comes with one
    val darkContext =
        remember(context, configuration) {
            ContextThemeWrapper(context, R.style.Theme_SystemUI).apply {
                applyOverrideConfiguration(
                    Configuration().apply { uiMode = Configuration.UI_MODE_NIGHT_YES }
                )
            }
        }
    CompositionLocalProvider(
        LocalDeviceDarkTheme provides deviceIsDark,
        LocalConfiguration provides darkConfiguration,
        LocalContext provides darkContext,
    ) {
        PlatformTheme(isDarkTheme = true, content = content)
    }
}

/**
 * What the chosen style lays over the blurred screen behind the panel, or null when that is the
 * panel color of the theme. Dim enough for white text on a white wallpaper, and the wallpaper
 * keeps its colors.
 */
@Composable
fun rememberZeroOneQsBackdrop(isBlurred: Boolean): Color? {
    val preset = rememberZeroOneQsPreset()
    if (!preset.hasOwnBackdrop) return null
    val isDark = isDeviceInDarkTheme()
    val opacity =
        rememberSystemIntSetting(
            Settings.System.SHADE_BLUR_OPACITY,
            SurfaceBlurSettings.DEFAULT_OPACITY,
        )
    if (!isBlurred) {
        // Nothing to see through: a dark tone of the wallpaper's own colors
        LocalConfiguration.current
        return Color(LocalContext.current.getColor(android.R.color.system_accent2_800))
    }
    val dim =
        when (preset) {
            ZeroOneQsPreset.ONE_UI -> Color(0xFF17181C).copy(alpha = if (isDark) 0.56f else 0.44f)
            ZeroOneQsPreset.ORIGIN_OS ->
                Color(0xFF0E1626).copy(alpha = if (isDark) 0.60f else 0.50f)
            else -> Color(0xFF101114).copy(alpha = if (isDark) 0.60f else 0.50f)
        }
    return Color(SurfaceBlurSettings.applyOpacity(dim.toArgb(), opacity))
}
