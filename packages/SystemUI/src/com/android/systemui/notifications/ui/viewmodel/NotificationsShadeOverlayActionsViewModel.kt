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

package com.android.systemui.notifications.ui.viewmodel

import com.android.compose.animation.scene.Back
import com.android.compose.animation.scene.Swipe
import com.android.compose.animation.scene.UserAction
import com.android.compose.animation.scene.UserActionResult
import com.android.compose.animation.scene.UserActionResult.HideOverlay
import com.android.compose.animation.scene.UserActionResult.ReplaceByOverlay
import com.android.compose.animation.scene.UserActionResult.ShowOverlay
import com.android.compose.animation.scene.UserActionResult.ShowOverlay.HideCurrentOverlays
import com.android.systemui.deviceentry.domain.interactor.DeviceEntryInteractor
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.scene.shared.model.TransitionKeys
import com.android.systemui.scene.ui.viewmodel.SceneContainerArea.EndHalf
import com.android.systemui.scene.ui.viewmodel.SceneContainerArea.TopEdgeEndHalf
import com.android.systemui.scene.ui.viewmodel.UserActionsViewModel
import com.android.systemui.shade.domain.interactor.ShadeModeInteractor
import com.android.systemui.shade.shared.model.ShadeMode
import com.android.systemui.shared.settings.data.repository.SystemSettingsRepository
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.combine

/** Models the UI state for the user actions for navigating to other scenes or overlays. */
class NotificationsShadeOverlayActionsViewModel
@AssistedInject
constructor(
    private val shadeModeInteractor: ShadeModeInteractor,
    private val deviceEntryInteractor: DeviceEntryInteractor,
    private val systemSettingsRepository: SystemSettingsRepository,
) : UserActionsViewModel() {

    override suspend fun hydrateActions(setActions: (Map<UserAction, UserActionResult>) -> Unit) {
        combine(
            shadeModeInteractor.shadeModeFlow,
            deviceEntryInteractor.isUnlocked,
            systemSettingsRepository.boolSetting(
                name = "secure_lockscreen_qs_disabled",
                defaultValue = false,
            ),
        ) { shadeMode, isDeviceUnlocked, secureQsDisabled ->
            val blockQs = !isDeviceUnlocked && secureQsDisabled
            buildMap {
                put(Swipe.Up, HideOverlay(Overlays.NotificationsShade))
                put(Back, HideOverlay(Overlays.NotificationsShade))
                if (!blockQs) {
                    put(
                        Swipe.Down(fromSource = EndHalf),
                        ShowOverlay(
                            Overlays.QuickSettingsShade,
                            hideCurrentOverlays =
                                HideCurrentOverlays.Some(Overlays.NotificationsShade),
                        ),
                    )
                    put(
                        Swipe.Down(fromSource = TopEdgeEndHalf),
                        ShowOverlay(
                            Overlays.QuickSettingsShade,
                            hideCurrentOverlays =
                                HideCurrentOverlays.Some(Overlays.NotificationsShade),
                        ),
                    )
                    if (shadeMode is ShadeMode.Dual) {
                        // Distinct keys let the scene framework distinguish the two swipe results,
                        // even though both replace this overlay with the same target. These actions
                        // are only active while this overlay is shown, so a horizontal brightness
                        // swipe on the collapsed home status bar is not a shade-panel change.
                        put(
                            Swipe.Left,
                            ReplaceByOverlay(
                                Overlays.QuickSettingsShade,
                                TransitionKeys.ShadeSwipeLeft,
                            ),
                        )
                        put(
                            Swipe.Right,
                            ReplaceByOverlay(
                                Overlays.QuickSettingsShade,
                                TransitionKeys.ShadeSwipeRight,
                            ),
                        )
                    }
                }
            }
        }.collect { setActions(it) }
    }

    @AssistedFactory
    interface Factory {
        fun create(): NotificationsShadeOverlayActionsViewModel
    }
}
