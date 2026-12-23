/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.qs.composefragment.ui

import com.android.compose.animation.scene.TransitionBuilder
import com.android.systemui.media.remedia.ui.compose.Media
import com.android.systemui.qs.composefragment.SceneKeys
import com.android.systemui.qs.shared.ui.QuickSettings.Elements

fun TransitionBuilder.quickQuickSettingsToQuickSettings(
    animateTilesExpansion: () -> Boolean = { true }
) {

    fractionRange(start = 0.46f) { fade(Elements.QuickSettingsContent) }

    fractionRange(start = 0.9f) { fade(Elements.FooterActions) }

    anchoredTranslate(Elements.QuickSettingsContent, Elements.GridAnchor)

    sharedElement(Elements.TileElementMatcher, enabled = animateTilesExpansion())
    sharedElement(Elements.BrightnessSlider)
    sharedElement(Elements.VolumeSlider)
    // See shadeToQuickSettingsTransition: some panel styles have no counterpart for these
    fractionRange(end = 0.3f) {
        fade(Elements.BrightnessSlider)
        fade(Elements.VolumeSlider)
    }
    // Keep the player interpolating into its QS slot so tiles/footer do not lay out on top of
    // it while the host is still measuring.
    sharedElement(Media.Elements.MediaCarousel)

    // Fade non-shared QQS tiles cleanly out before QuickSettingsContent fades in at 0.46f,
    // eliminating any mid-drag collision over the Control Center Media Card & Sliders.
    fractionRange(end = 0.44f) { fade(SceneKeys.QqsTileElementMatcher) }
    anchoredTranslate(SceneKeys.QqsTileElementMatcher, Elements.GridAnchor)
}
