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

package com.android.systemui.qs.panels.ui.viewmodel

import android.view.Display
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.display.data.repository.DisplayTypeRepository
import com.android.systemui.haptics.msdl.qs.TileHapticsViewModel
import com.android.systemui.lifecycle.HydratedActivatable
import com.android.systemui.media.controls.ui.controller.MediaHierarchyManager.Companion.LOCATION_QQS
import com.android.systemui.media.remedia.ui.compose.MediaUiBehavior
import com.android.systemui.media.remedia.ui.viewmodel.MediaCarouselVisibility
import com.android.systemui.qs.panels.data.repository.QSBrightnessSliderSettingsRepository
import com.android.systemui.qs.panels.data.repository.QSColumnsRepository
import com.android.systemui.qs.panels.domain.interactor.QuickQuickSettingsRowInteractor
import com.android.systemui.qs.panels.shared.model.BrightnessSliderPosition
import com.android.systemui.qs.panels.shared.model.BrightnessSliderVisibility
import com.android.systemui.qs.panels.shared.model.SizedTile
import com.android.systemui.qs.panels.shared.model.SizedTileImpl
import com.android.systemui.qs.panels.shared.model.splitInRowsSequence
import com.android.systemui.qs.pipeline.domain.interactor.CurrentTilesInteractor
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.shade.ShadeDisplayAware
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class QuickQuickSettingsViewModel
@AssistedInject
constructor(
    tilesInteractor: CurrentTilesInteractor,
    qsColumnsViewModelFactory: QSColumnsViewModel.Factory,
    quickQuickSettingsRowInteractor: QuickQuickSettingsRowInteractor,
    mediaInRowInLandscapeViewModelFactory: MediaInRowInLandscapeViewModel.Factory,
    val squishinessViewModel: TileSquishinessViewModel,
    iconTilesViewModel: IconTilesViewModel,
    val tileHapticsViewModelFactory: TileHapticsViewModel.Factory,
    brightnessSliderViewModelFactory: BrightnessSliderViewModel.Factory,
    brightnessSliderSettingsRepository: QSBrightnessSliderSettingsRepository,
    @ShadeDisplayAware shadeDisplayTypeRepository: DisplayTypeRepository,
    qsColumnsRepository: QSColumnsRepository,
) : HydratedActivatable() {

    private val qsColumnsViewModel = qsColumnsViewModelFactory.create(LOCATION_QQS, mediaUiBehavior)
    private val mediaInRowViewModel =
        mediaInRowInLandscapeViewModelFactory.create(LOCATION_QQS, mediaUiBehavior)

    val columns: Int
        get() = qsColumnsViewModel.columns

    private val largeTiles by iconTilesViewModel.largeTiles.hydratedStateOf()

    private val rows: Int
        get() =
            if (mediaInRowViewModel.shouldMediaShowInRow) {
                rowsWithoutMedia * 2
            } else {
                rowsWithoutMedia
            }

    private val rowsWithoutMedia by
        quickQuickSettingsRowInteractor.rows.hydratedStateOf(
            initialValue = quickQuickSettingsRowInteractor.defaultRows
        )

    private val largeTilesSpan: Int
        get() = qsColumnsViewModel.largeSpan

    private val currentTiles by tilesInteractor.currentTiles.hydratedStateOf()

    private val classicQqsColumnsValue by
        qsColumnsRepository.classicQqsColumns.hydratedStateOf(
            initialValue = qsColumnsRepository.defaultClassicColumns
        )

    /** Columns for QQS when classic circular style is active (independent from card QQS columns). */
    val classicQqsColumns: Int
        get() = classicQqsColumnsValue

    private val classicQqsRowsWithoutMedia by
        quickQuickSettingsRowInteractor.classicQqsRows.hydratedStateOf(
            initialValue = quickQuickSettingsRowInteractor.defaultClassicQqsRows
        )

    private val classicQqsRowsCount: Int
        get() =
            if (mediaInRowViewModel.shouldMediaShowInRow) {
                classicQqsRowsWithoutMedia * 2
            } else {
                classicQqsRowsWithoutMedia
            }

    /** Max tiles in QQS for classic: classic columns × classic row count (including media doubling). */
    val classicQqsMaxTiles by derivedStateOf { classicQqsColumnsValue * classicQqsRowsCount }

    val allTileViewModels by derivedStateOf {
        currentTiles.map { TileViewModel(it.tile, it.spec, it.expandable) }
    }

    val tileViewModels by derivedStateOf {
        val cols = columns.coerceAtLeast(1)
        val sized =
            currentTiles.map {
                SizedTileImpl(
                    TileViewModel(it.tile, it.spec, it.expandable),
                    it.spec.width().coerceAtMost(cols),
                )
            }
        packQqsRows(sized, cols, rows)
    }

    /**
     * Packs QQS tiles into at most [maxRows] rows of width [cols].
     *
     * For even column counts (4, 6) this matches [splitInRowsSequence] identically. For odd column
     * counts (3, 5) where adjacent 2-span tiles would otherwise leave an orphan empty gap at the
     * end of a row (or cap QQS at 2 tiles on 3 columns), it backfills remaining slots with the
     * earliest fitting 1-span tile so every QQS row stays balanced and full.
     */
    private fun packQqsRows(
        tiles: List<SizedTile<TileViewModel>>,
        cols: Int,
        maxRows: Int,
    ): List<SizedTile<TileViewModel>> {
        if (tiles.isEmpty() || maxRows <= 0) return emptyList()
        if (cols % 2 == 0) {
            return splitInRowsSequence(tiles, cols).take(maxRows).toList().flatten()
        }
        val remaining = tiles.toMutableList()
        val result = mutableListOf<SizedTile<TileViewModel>>()
        var builtRows = 0
        while (builtRows < maxRows && remaining.isNotEmpty()) {
            var space = cols
            while (space > 0 && remaining.isNotEmpty()) {
                val idx = remaining.indexOfFirst { it.width <= space }
                if (idx < 0) break
                val picked = remaining.removeAt(idx)
                result.add(picked)
                space -= picked.width
            }
            builtRows++
        }
        return result
    }

    val brightnessSliderViewModel =
        brightnessSliderViewModelFactory.create(supportsMirroring = false)

    val isBrightnessSliderVisible by
        combine(
                shadeDisplayTypeRepository.displayType,
                brightnessSliderSettingsRepository.visibility,
            ) { displayType, visibility ->
                displayType == Display.TYPE_INTERNAL &&
                    visibility == BrightnessSliderVisibility.QS_AND_QQS
            }
            .hydratedStateOf(initialValue = false)

    val isBrightnessSliderAtBottom by
        brightnessSliderSettingsRepository.position
            .map { it == BrightnessSliderPosition.BOTTOM }
            .hydratedStateOf(initialValue = false)

    override suspend fun onActivated() {
        coroutineScope {
            launch { qsColumnsViewModel.activate() }
            launch { mediaInRowViewModel.activate() }
            launch { brightnessSliderViewModel.activate() }
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(): QuickQuickSettingsViewModel
    }

    private fun TileSpec.width(): Int = if (largeTiles.contains(this)) largeTilesSpan else 1

    companion object {
        /** Behavior of the media carousel in quick quick settings */
        @VisibleForTesting
        val mediaUiBehavior: MediaUiBehavior
            get() =
                MediaUiBehavior(
                    isCarouselDismissible = true,
                    carouselVisibility = MediaCarouselVisibility.WhenAnyCardIsActive,
                )
    }
}
