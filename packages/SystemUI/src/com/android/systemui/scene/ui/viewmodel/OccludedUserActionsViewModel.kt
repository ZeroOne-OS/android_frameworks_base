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

package com.android.systemui.scene.ui.viewmodel

import android.content.res.Resources
import com.android.compose.animation.scene.UserAction
import com.android.compose.animation.scene.UserActionResult
import com.android.systemui.deviceentry.domain.interactor.DeviceEntryInteractor
import com.android.systemui.res.R
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.scene.shared.model.Scenes
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.shade.domain.interactor.ShadeModeInteractor
import com.android.systemui.shade.shared.model.ShadeMode
import com.android.systemui.shade.ui.viewmodel.dualShadeActions
import com.android.systemui.shade.ui.viewmodel.singleShadeActions
import com.android.systemui.shade.ui.viewmodel.splitShadeActions
import com.android.systemui.shared.settings.data.repository.SystemSettingsRepository
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.combine

class OccludedUserActionsViewModel
@AssistedInject
constructor(
    private val shadeModeInteractor: ShadeModeInteractor,
    private val deviceEntryInteractor: DeviceEntryInteractor,
    private val systemSettingsRepository: SystemSettingsRepository,
    @ShadeDisplayAware private val resources: Resources,
) : UserActionsViewModel() {

    override suspend fun hydrateActions(setActions: (Map<UserAction, UserActionResult>) -> Unit) {
        val twoFingerSwipeEnabled =
            resources.getBoolean(R.bool.config_enableTwoFingerSwipeDownShade)
        combine(
                shadeModeInteractor.shadeModeFlow,
                deviceEntryInteractor.isUnlocked,
                systemSettingsRepository.boolSetting(
                    name = "secure_lockscreen_qs_disabled",
                    defaultValue = false,
                ),
            ) { shadeMode, isDeviceUnlocked, secureQsDisabled ->
                val blockQs = !isDeviceUnlocked && secureQsDisabled
                val shadeActions =
                    when (shadeMode) {
                        ShadeMode.Single ->
                            singleShadeActions(
                                requireTwoPointersForTopEdgeForQs = true,
                                isQuickPulldownEnabled = true,
                            )
                        ShadeMode.Split -> splitShadeActions()
                        ShadeMode.Dual ->
                            dualShadeActions(twoFingerSwipeEnabled = twoFingerSwipeEnabled)
                    }
                val filtered =
                    if (!blockQs) {
                        shadeActions.asList()
                    } else {
                        shadeActions.filterNot { (_, result) ->
                            val dest =
                                when (result) {
                                    is UserActionResult.ChangeScene -> result.toScene
                                    is UserActionResult.ShowOverlay -> result.overlay
                                    is UserActionResult.ReplaceByOverlay -> result.overlay
                                    else -> null
                                }
                            dest == Scenes.Shade ||
                                dest == Scenes.QuickSettings ||
                                dest == Overlays.QuickSettingsShade
                        }
                    }
                filtered.associate { it }
            }
            .collect { setActions(it) }
    }

    @AssistedFactory
    interface Factory {
        fun create(): OccludedUserActionsViewModel
    }
}
