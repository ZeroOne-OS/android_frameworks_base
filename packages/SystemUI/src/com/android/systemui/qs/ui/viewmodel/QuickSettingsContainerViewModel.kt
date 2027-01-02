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

package com.android.systemui.qs.ui.viewmodel

import android.media.AudioManager
import android.view.Display
import com.android.settingslib.volume.shared.model.AudioStream
import com.android.systemui.brightness.ui.viewmodel.BrightnessSliderViewModel
import com.android.systemui.desktop.domain.interactor.DesktopInteractor
import com.android.systemui.display.data.repository.DisplayTypeRepository
import com.android.systemui.lifecycle.HydratedActivatable
import com.android.systemui.media.controls.domain.pipeline.interactor.MediaCarouselInteractor
import com.android.systemui.media.controls.ui.controller.MediaHierarchyManager.Companion.LOCATION_QS
import com.android.systemui.media.remedia.ui.compose.MediaUiBehavior
import com.android.systemui.media.remedia.ui.viewmodel.MediaCarouselVisibility
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.notifications.ui.viewmodel.NotificationScrimViewModel
import com.android.systemui.qs.flags.QsDetailedView
import com.android.systemui.qs.panels.domain.interactor.QsBrightnessSliderVisibilityInteractor
import com.android.systemui.qs.panels.domain.interactor.QsVolumeSliderVisibilityInteractor
import com.android.systemui.qs.panels.ui.model.QsSliderVisibility
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.EditModeViewModel
import com.android.systemui.qs.panels.ui.viewmodel.MediaInRowInLandscapeViewModel
import com.android.systemui.qs.panels.ui.viewmodel.QsShadeComponentsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TileGridViewModel
import com.android.systemui.qs.tiles.dialog.AudioDetailsViewModel
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.shade.ui.viewmodel.ShadeHeaderViewModel
import com.android.systemui.volume.dialog.domain.interactor.ExpandedAudioTileDetailsFeatureInteractor
import com.android.systemui.volume.panel.component.volume.domain.model.SliderType
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel
import com.android.systemui.volume.panel.domain.interactor.VolumePanelGlobalStateInteractor
import com.android.systemui.volume.panel.shared.model.VolumePanelGlobalStateChangedSource
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class QuickSettingsContainerViewModel
@AssistedInject
constructor(
    brightnessSliderViewModelFactory: BrightnessSliderViewModel.Factory,
    shadeHeaderViewModelFactory: ShadeHeaderViewModel.Factory,
    tileGridViewModelFactory: TileGridViewModel.Factory,
    @Assisted private val supportsBrightnessMirroring: Boolean,
    val editModeViewModel: EditModeViewModel,
    val detailsViewModel: DetailsViewModel,
    private val mediaCarouselInteractor: MediaCarouselInteractor,
    val mediaViewModelFactory: MediaViewModel.Factory,
    mediaInRowInLandscapeViewModelFactory: MediaInRowInLandscapeViewModel.Factory,
    @ShadeDisplayAware shadeDisplayTypeRepository: DisplayTypeRepository,
    val shadeComponentsViewModelFactory: QsShadeComponentsViewModel.Factory,
    val scrimViewModel: NotificationScrimViewModel,
    private val desktopInteractor: DesktopInteractor,
    private val brightnessSliderVisibilityInteractor: QsBrightnessSliderVisibilityInteractor,
    private val volumeSliderVisibilityInteractor: QsVolumeSliderVisibilityInteractor,
    private val audioStreamSliderViewModelFactory: AudioStreamSliderViewModel.Factory,
    val audioDetailsViewModelFactory: AudioDetailsViewModel.Factory,
    expandedAudioTileDetailsFeatureInteractor: ExpandedAudioTileDetailsFeatureInteractor,
    private val volumePanelGlobalStateInteractor: VolumePanelGlobalStateInteractor,
) : HydratedActivatable() {

    val isBrightnessSliderAvailable by
        shadeDisplayTypeRepository.displayType
            // The shade could be on an external display: in that case the slider shouldn't be
            // visible.
            .map { it == Display.TYPE_INTERNAL }
            .hydratedStateOf(
                initialValue = shadeDisplayTypeRepository.displayType.value == Display.TYPE_INTERNAL
            )

    val brightnessSliderVisibility: QsSliderVisibility by
        brightnessSliderVisibilityInteractor.visibility.hydratedStateOf(
            initialValue = QsSliderVisibility.EXPANDED
        )

    val isBrightnessSliderVisible: Boolean
        get() =
            isBrightnessSliderAvailable && brightnessSliderVisibility != QsSliderVisibility.HIDDEN

    val isBrightnessSliderVisibleInQqs: Boolean
        get() =
            isBrightnessSliderAvailable && brightnessSliderVisibility == QsSliderVisibility.ALWAYS

    val volumeSliderVisibility: QsSliderVisibility by
        volumeSliderVisibilityInteractor.visibility.hydratedStateOf(
            initialValue = QsSliderVisibility.EXPANDED
        )

    val isVolumeSliderVisible: Boolean
        get() = showVolumeSlider && volumeSliderVisibility != QsSliderVisibility.HIDDEN

    /** The ZeroOne styles always have a volume slider to show, so only the choice counts there. */
    val isVolumeSliderHidden: Boolean
        get() = volumeSliderVisibility == QsSliderVisibility.HIDDEN

    val isVolumeSliderVisibleInQqs: Boolean
        get() = showVolumeSlider && volumeSliderVisibility == QsSliderVisibility.ALWAYS

    val isEditing: Boolean
        get() = editModeViewModel.isEditing

    val brightnessSliderViewModel =
        brightnessSliderViewModelFactory.create(supportsBrightnessMirroring)

    val shadeHeaderViewModel = shadeHeaderViewModelFactory.create()

    val tileGridViewModel = tileGridViewModelFactory.create()

    private val isMediaVisible by mediaCarouselInteractor.hasAnyMedia.hydratedStateOf()
    private val desktopStatusBar by desktopInteractor.useDesktopStatusBar.hydratedStateOf()

    // Gated by useDesktopStatusBar: on desktop builds, we remove the media UMO from Quick Settings.
    // By placing !desktopStatusBar first, we short-circuit the evaluation on desktop builds,
    // preventing Compose from registering a read dependency on isMediaVisible when media is hidden.
    val showMedia: Boolean
        get() = !desktopStatusBar && isMediaVisible

    val showMediaInRow: Boolean
        get() = showMedia && qsMediaInRowViewModel.shouldMediaShowInRow

    val showVolumeSlider: Boolean = true

    fun createVolumeSliderViewModel(coroutineScope: CoroutineScope): AudioStreamSliderViewModel? {
        if (!showVolumeSlider) {
            return null
        }
        return audioStreamSliderViewModelFactory.create(
            AudioStreamSliderViewModel.FactoryAudioStreamWrapper(
                SliderType.Stream(AudioStream(AudioManager.STREAM_MUSIC)).stream
            ),
            coroutineScope,
        )
    }

    fun onVolumeSettingsClicked() {
        if (QsDetailedView.isEnabled) {
            detailsViewModel.onVolumeSettingsButtonClicked(audioDetailsViewModelFactory.create())
        } else {
            volumePanelGlobalStateInteractor.setVisible(
                true,
                VolumePanelGlobalStateChangedSource.SETTINGS_BUTTON,
            )
        }
    }

    fun onMediaSwipeToDismiss() = mediaCarouselInteractor.onSwipeToDismiss()

    private val qsMediaInRowViewModel =
        mediaInRowInLandscapeViewModelFactory.create(LOCATION_QS, mediaUiBehavior)

    override suspend fun onActivated() {
        coroutineScope {
            launch { brightnessSliderViewModel.activate() }
            launch { shadeHeaderViewModel.activate() }
            launch { tileGridViewModel.activate() }
            launch { qsMediaInRowViewModel.activate() }
        }
    }

    companion object {

        /** Behavior of the media carousel in quick settings */
        val mediaUiBehavior =
            MediaUiBehavior(
                isCarouselDismissible = false,
                carouselVisibility = MediaCarouselVisibility.WhenNotEmpty,
            )
    }

    @AssistedFactory
    interface Factory {
        fun create(supportsBrightnessMirroring: Boolean): QuickSettingsContainerViewModel
    }
}
