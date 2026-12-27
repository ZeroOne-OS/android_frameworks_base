/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.statusbar.pipeline.wifi.ui.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.ui.graphics.painter.rememberDrawablePainter
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.common.ui.compose.load
import com.android.systemui.res.R
import com.android.systemui.statusbar.connectivity.ThemeIconController
import com.android.systemui.statusbar.pipeline.shared.ui.composable.ActivityIndicators
import com.android.systemui.statusbar.shared.ui.compose.StatusBarIcon
import com.android.systemui.statusbar.systemstatusicons.ui.viewmodel.SystemStatusIconViewModel

/** Composable for displaying a wifi icon. */
@Composable
fun WifiIcon(viewModel: SystemStatusIconViewModel.Wifi, modifier: Modifier = Modifier) {
    val icon = viewModel.icon ?: return
    val standardIcon = viewModel.wifiStandardIcon
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (viewModel.isActivityContainerVisible) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column {
                    ActivityIndicators(
                        isActivityInVisible = viewModel.isActivityInVisible,
                        isActivityOutVisible = viewModel.isActivityOutVisible,
                        color = LocalContentColor.current,
                    )
                }
                WifiSignalWithStandard(
                    icon = icon,
                    standardIcon = standardIcon,
                    iconHeightDp = dimensionResource(viewModel.iconSpecs.heightRes),
                )
            }
        } else {
            WifiSignalWithStandard(
                icon = icon,
                standardIcon = standardIcon,
                iconHeightDp = dimensionResource(viewModel.iconSpecs.heightRes),
            )
        }
        viewModel.voWifiIcon?.let {
            StatusBarIcon(
                icon = it,
                // These icons have padding of their own.
                iconHeightDp =
                    dimensionResource(
                        R.dimen.status_bar_composable_icon_height_with_embedded_padding
                    ),
                modifier = Modifier.padding(start = 4.dp),
                trimSides = true,
            )
        }
    }
}

@Composable
private fun WifiSignalWithStandard(
    icon: Icon,
    standardIcon: Icon?,
    iconHeightDp: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val themeVersion by ThemeIconController.themeVersion.collectAsStateWithLifecycle()
    val resId = (icon as? Icon.Resource)?.resId
    val themedDrawable =
        remember(context, resId, themeVersion) {
            resId?.let { ThemeIconController.getThemedWifiIcon(context, it) }
        }
    Box(modifier = modifier) {
        if (themedDrawable != null) {
            Image(
                painter = rememberDrawablePainter(themedDrawable),
                contentDescription = icon.contentDescription?.load(),
                modifier = Modifier.height(iconHeightDp),
                colorFilter = ColorFilter.tint(LocalContentColor.current, BlendMode.SrcIn),
                contentScale = ContentScale.FillHeight,
            )
        } else {
            StatusBarIcon(icon = icon, iconHeightDp = iconHeightDp)
        }
        standardIcon?.let {
            StatusBarIcon(
                icon = it,
                iconHeightDp = iconHeightDp,
                modifier = Modifier.align(Alignment.BottomStart).offset(y = 1.5.dp),
            )
        }
    }
}
