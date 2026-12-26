/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.systemui.shade.ui.composable

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.compose.settings.rememberSystemIntSetting
import com.android.systemui.qs.panels.ui.compose.zeroone.rememberZeroOneQsBackdrop
import com.android.systemui.scene.shared.model.Scenes
import com.android.systemui.shade.ui.ShadeColors
import com.android.systemui.statusbar.SurfaceBlurSettings

/** Scrim for QS/Shade, this will fill the max size, so it should be inside a Box like layout. */
@Composable
fun ContentScope.ShadePanelScrim(isTransparencyEnabled: Boolean, modifier: Modifier = Modifier) {
    val panelColor = scrimColor(isTransparencyEnabled)
    val quickSettingsColor = rememberZeroOneQsBackdrop(isTransparencyEnabled)
    val state = layoutState
    // This is the background for the whole scene, as the elements don't necessarily provide
    // a background that extends to the edges.
    Spacer(
        modifier =
            modifier
                .element(Shade.Elements.BackgroundScrim)
                .fillMaxSize()
                .then(
                    if (quickSettingsColor == null) {
                        Modifier.background(color = panelColor)
                    } else {
                        // Either scene may draw this shared element, so both work out the same color
                        Modifier.drawBehind {
                            drawRect(
                                lerp(
                                    panelColor,
                                    quickSettingsColor,
                                    quickSettingsFraction(state.transitionState),
                                )
                            )
                        }
                    }
                )
    )
}

/** How much of the panel is quick settings: they fade into the shade, and open and close whole. */
private fun quickSettingsFraction(state: TransitionState): Float =
    when (state) {
        is TransitionState.Idle -> if (state.currentScene == Scenes.QuickSettings) 1f else 0f
        is TransitionState.Transition ->
            when {
                state.isTransitioning(from = Scenes.Shade, to = Scenes.QuickSettings) ->
                    state.progress.coerceIn(0f, 1f)
                state.isTransitioning(from = Scenes.QuickSettings, to = Scenes.Shade) ->
                    1f - state.progress.coerceIn(0f, 1f)
                state.isTransitioningFromOrTo(Scenes.QuickSettings) -> 1f
                else -> 0f
            }
    }

@Composable
private fun scrimColor(isTransparencyEnabled: Boolean): Color {
    // Read configuration and live shade opacity to invalidate on changes
    LocalConfiguration.current
    val shadeOpacity =
        rememberSystemIntSetting(
            Settings.System.SHADE_BLUR_OPACITY,
            SurfaceBlurSettings.DEFAULT_OPACITY,
        )
    return Color(
        ShadeColors.shadePanel(
            context = LocalContext.current,
            blurSupported = isTransparencyEnabled,
            withScrim = true,
            opacityPct = shadeOpacity,
        )
    )
}
