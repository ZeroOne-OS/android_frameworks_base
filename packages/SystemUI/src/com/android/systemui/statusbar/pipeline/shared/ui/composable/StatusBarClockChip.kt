/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.pipeline.shared.ui.composable

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import com.android.compose.settings.rememberSystemIntSetting
import com.android.systemui.res.R
import com.android.systemui.statusbar.pipeline.battery.shared.ui.BatteryColors
import com.android.systemui.statusbar.pipeline.shared.ui.binder.ClockChipAppearance
import com.android.systemui.statusbar.pipeline.shared.ui.binder.ClockChipWallpaperThumbnailHelper
import com.android.systemui.statusbar.pipeline.shared.ui.binder.ClockChipWallpaperThumbnailHelper.ChipBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Draws the chip the user chose behind the status bar clock.
 *
 * @param content the clock; its parameter is the text color that is readable on the chip, or null to
 *   keep the color of the status bar icons.
 */
@Composable
fun StatusBarClockChip(modifier: Modifier = Modifier, content: @Composable (Color?) -> Unit) {
    val style = rememberSystemIntSetting(Settings.System.STATUSBAR_CLOCK_CHIP, 0)
    val chip =
        if (style == ClockChipAppearance.STYLE_WALLPAPER_THUMBNAIL) {
            rememberWallpaperChip()
        } else {
            rememberStyledChip(style)
        }
    if (chip == null) {
        Box(modifier) { content(null) }
        return
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .clip(RoundedCornerShape(dimensionResource(R.dimen.chip_corner_radius)))
                .drawBehind {
                    drawIntoCanvas { canvas ->
                        chip.drawable.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                        chip.drawable.draw(canvas.nativeCanvas)
                    }
                }
                .padding(
                    horizontal = dimensionResource(R.dimen.status_bar_clock_chip_lr_padding),
                    vertical = dimensionResource(R.dimen.status_bar_clock_chip_tb_padding),
                ),
    ) {
        content(chip.textColor)
    }
}

private class Chip(val drawable: Drawable, val textColor: Color?)

@Composable
private fun rememberStyledChip(style: Int): Chip? {
    val context = LocalContext.current
    // Theme and night mode changes come as a new configuration
    val configuration = LocalConfiguration.current
    return remember(context, configuration, style) {
        val drawable =
            ClockChipAppearance.background(style)?.let { context.getDrawable(it) }
                ?: return@remember null
        val textColor =
            if (ClockChipAppearance.isOutline(style)) {
                null
            } else {
                context.readableOn(ClockChipAppearance.contrastBackground(context, style))
            }
        Chip(drawable.mutate(), textColor)
    }
}

@Composable
private fun rememberWallpaperChip(): Chip {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    var wallpaperChanges by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val appContext = context.applicationContext
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    wallpaperChanges++
                }
            }
        appContext.registerReceiver(
            receiver,
            IntentFilter(Intent.ACTION_WALLPAPER_CHANGED),
            Context.RECEIVER_NOT_EXPORTED,
        )
        onDispose { appContext.unregisterReceiver(receiver) }
    }
    // Black until the wallpaper is read
    val black = android.graphics.Color.BLACK
    val background by
        produceState(
            ChipBackground(ColorDrawable(black), black),
            context,
            configuration,
            wallpaperChanges,
        ) {
            value =
                withContext(Dispatchers.IO) {
                    ClockChipWallpaperThumbnailHelper.loadChipBackground(context)
                }
        }
    return remember(background) {
        Chip(background.drawable, context.readableOn(background.contrastSampleArgb))
    }
}

private fun Context.readableOn(background: Int) =
    Color(BatteryColors.textColorOnBackground(this, background))
