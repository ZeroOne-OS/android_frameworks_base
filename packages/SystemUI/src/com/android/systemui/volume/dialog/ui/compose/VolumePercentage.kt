/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.volume.dialog.ui.compose

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.android.compose.settings.rememberSecureIntSetting
import java.text.NumberFormat

private const val ZEROONE_VOLUME_PERCENTAGE_KEY = "zeroone_volume_panel_percentage"

/** The panel is narrow: the text grows with the font size of the system, but only this far. */
private const val MAX_FONT_SCALE = 1.25f

@Composable
fun rememberVolumePercentageEnabled(): Boolean {
    return rememberSecureIntSetting(ZEROONE_VOLUME_PERCENTAGE_KEY, 0) != 0
}

/** How far [level] is between [min] and [max], the same as the slider shows it. */
@Composable
fun VolumePercentage(
    level: Int,
    min: Int,
    max: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val format = remember(locale) { NumberFormat.getPercentInstance(locale) }
    val range = (max - min).coerceAtLeast(1)
    val fraction = ((level - min).toDouble() / range).coerceIn(0.0, 1.0)
    val textSize = 12.dp * configuration.fontScale.coerceIn(1f, MAX_FONT_SCALE)
    Text(
        text = format.format(fraction),
        color = color,
        modifier = modifier,
        style =
            MaterialTheme.typography.labelMedium.copy(
                fontSize = with(LocalDensity.current) { textSize.toSp() },
                fontWeight = FontWeight.Medium,
                // Digits of one width, so that the text does not shake while the volume changes
                fontFeatureSettings = "tnum",
                textAlign = TextAlign.Center,
            ),
        maxLines = 1,
        softWrap = false,
    )
}
