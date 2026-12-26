/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.qs.panels.ui.compose.zeroone

import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.systemui.res.R

@Composable
internal fun ZeroOneModuleControls(preset: ZeroOneQsPreset) {
    val spec = rememberZeroOneCcStyleSpec(preset)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ModuleChip(preset, R.string.zeroone_qs_module_media, ZEROONE_QS_CC_SHOW_MEDIA_KEY, true)
        ModuleChip(preset, R.string.zeroone_qs_module_sliders, ZEROONE_QS_CC_SHOW_SLIDERS_KEY, true)
        ModuleChip(
            preset, R.string.zeroone_qs_module_ringer, ZEROONE_QS_CC_SHOW_RINGER_KEY,
            spec.defaultRingerModule,
        )
        if (!spec.isNothingLayout) {
            if (spec.hasWideRow) {
                ModuleChip(
                    preset, R.string.zeroone_qs_module_wide_tiles, ZEROONE_QS_CC_SHOW_WIDE_ROW_KEY,
                    spec.defaultSecondaryWideRow,
                )
            }
            ModuleChip(
                preset, R.string.zeroone_qs_module_connected_devices, ZEROONE_QS_CC_SHOW_SMARTHUB_KEY,
                spec.showHyperOsSmartHub,
            )
        }
    }
}

@Composable
private fun ModuleChip(
    preset: ZeroOneQsPreset,
    label: Int,
    key: String,
    defaultEnabled: Boolean,
) {
    val resolver = LocalContext.current.contentResolver
    val enabled = rememberZeroOneCcModuleEnabled(preset, key, defaultEnabled)
    FilterChip(
        selected = enabled,
        onClick = { Settings.Secure.putInt(resolver, preset.moduleKey(key), if (enabled) 0 else 1) },
        label = { Text(stringResource(label)) },
    )
}
