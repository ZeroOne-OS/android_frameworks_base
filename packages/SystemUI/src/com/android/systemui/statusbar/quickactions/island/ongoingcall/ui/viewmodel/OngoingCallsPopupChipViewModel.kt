/*
 * SPDX-FileCopyrightText: DerpFest AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.island.ongoingcall.ui.viewmodel

import android.content.Context
import androidx.compose.runtime.getValue
import com.android.systemui.axdynamicbar.domain.AxDynamicBarInteractor
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.common.shared.model.ContentDescription
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.lifecycle.ExclusiveActivatable
import com.android.systemui.lifecycle.Hydrator
import com.android.systemui.res.R
import com.android.systemui.statusbar.quickactions.island.ui.model.ChipIcon
import com.android.systemui.statusbar.quickactions.island.ui.model.ColorsModel
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupChipId
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupChipModel
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupContentModel
import com.android.systemui.statusbar.quickactions.island.ui.viewmodel.IslandChipViewModel
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * The calls of the island. One that rings comes first, and a second call shows beside the first as
 * its own chip.
 */
class OngoingCallsPopupChipViewModel
@AssistedInject
constructor(
    @Application private val context: Context,
    private val axDynamicBarInteractor: AxDynamicBarInteractor,
) : IslandChipViewModel, ExclusiveActivatable() {
    private val hydrator = Hydrator("OngoingCallsPopupChipViewModel.hydrator")

    val chips: List<PopupChipModel.Shown> by
        hydrator.hydratedStateOf(
            traceName = "chips",
            initialValue = emptyList(),
            source =
                axDynamicBarInteractor.settings.isDynamicIslandCallsActive.flatMapLatest { enabled ->
                    if (!enabled) {
                        flowOf(emptyList())
                    } else {
                        axDynamicBarInteractor.uiState
                            .map { uiState ->
                                uiState.events
                                    .filterIsInstance<IslandEvent.Call>()
                                    .sortedByDescending { it.isRinging }
                                    .take(MAX_CALLS)
                            }
                            .distinctUntilChanged()
                            .map(::toPopupChipModels)
                    }
                },
        )

    override val chip: PopupChipModel
        get() = chips.firstOrNull() ?: PopupChipModel.Hidden(PopupChipId.OngoingCall)

    /** The call that waits, or null when there is only one. */
    val secondChip: PopupChipModel.Shown?
        get() = chips.getOrNull(1)

    override suspend fun onActivated(): Nothing {
        hydrator.activate()
    }

    private fun toPopupChipModels(calls: List<IslandEvent.Call>): List<PopupChipModel.Shown> =
        calls.mapIndexed { index, event ->
            val name =
                event.callerName?.takeIf { it.isNotBlank() }
                    ?: event.number?.takeIf { it.isNotBlank() }
                    ?: context.getString(
                        if (event.isRinging) R.string.ax_dynamic_bar_incoming_call
                        else R.string.ax_dynamic_bar_call
                    )
            PopupChipModel.Shown(
                chipId = if (index == 0) PopupChipId.OngoingCall else PopupChipId.SecondCall,
                icons =
                    listOf(
                        ChipIcon(
                            icon =
                                Icon.Resource(
                                    resId = R.drawable.ic_call,
                                    contentDescription = ContentDescription.Loaded(name),
                                )
                        )
                    ),
                chipText = name,
                colors = ColorsModel.DynamicIsland,
                contentDescription = name,
                popupContent =
                    PopupContentModel.OngoingCall(
                        event = event,
                        other = calls.getOrNull(1 - index),
                    ),
            )
        }

    @AssistedFactory
    interface Factory {
        fun create(): OngoingCallsPopupChipViewModel
    }
}

private const val MAX_CALLS = 2
