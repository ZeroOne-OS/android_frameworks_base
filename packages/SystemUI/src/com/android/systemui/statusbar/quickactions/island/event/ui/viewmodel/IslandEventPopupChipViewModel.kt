/*
 * Copyright (C) 2026 ZeroOne-OS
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
package com.android.systemui.statusbar.quickactions.island.event.ui.viewmodel

import androidx.compose.runtime.getValue
import com.android.systemui.axdynamicbar.domain.AxDynamicBarInteractor
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.lifecycle.ExclusiveActivatable
import com.android.systemui.lifecycle.Hydrator
import com.android.systemui.statusbar.quickactions.island.ui.model.ColorsModel
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupChipId
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupChipModel
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupContentModel
import com.android.systemui.statusbar.quickactions.island.ui.viewmodel.IslandChipViewModel
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.map

/**
 * One chip per event the centered island takes straight from the interactor, such as directions, a
 * code or a charger that was plugged in. See [IslandEvent.isForCenter].
 */
class IslandEventPopupChipViewModel
@AssistedInject
constructor(private val axDynamicBarInteractor: AxDynamicBarInteractor) :
    IslandChipViewModel, ExclusiveActivatable() {
    private val hydrator = Hydrator("IslandEventPopupChipViewModel.hydrator")

    val chips: List<PopupChipModel.Shown> by
        hydrator.hydratedStateOf(
            traceName = "chips",
            initialValue = emptyList(),
            source =
                axDynamicBarInteractor.uiState.map { uiState ->
                    // The most important one comes last, where the island looks for what is new.
                    uiState.events.filter { it.isForCenter }.asReversed().map { event ->
                        PopupChipModel.Shown(
                            chipId = PopupChipId.Event(event.id),
                            icons = emptyList(),
                            chipText = null,
                            colors = ColorsModel.DynamicIsland,
                            popupContent = PopupContentModel.Event(event),
                        )
                    }
                },
        )

    /** The island lists [chips]. This stays hidden so the same event is not added twice. */
    override val chip: PopupChipModel
        get() = PopupChipModel.Hidden(PopupChipId.Event(""))

    override suspend fun onActivated(): Nothing {
        hydrator.activate()
    }

    fun dismiss(event: IslandEvent) {
        axDynamicBarInteractor.dismissEvent(event)
    }

    @AssistedFactory
    interface Factory {
        fun create(): IslandEventPopupChipViewModel
    }
}
