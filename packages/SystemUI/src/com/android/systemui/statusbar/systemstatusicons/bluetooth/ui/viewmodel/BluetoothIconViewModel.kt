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

package com.android.systemui.statusbar.systemstatusicons.bluetooth.ui.viewmodel

import android.content.Context
import androidx.compose.runtime.getValue
import com.android.systemui.common.shared.model.ContentDescription
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.lifecycle.HydratedActivatable
import com.android.systemui.res.R
import com.android.systemui.statusbar.policy.bluetooth.domain.interactor.BluetoothConnectionStatusInteractor
import com.android.systemui.statusbar.systemstatusicons.SystemStatusIconsInCompose
import com.android.systemui.statusbar.systemstatusicons.policy.data.repository.PolicyIconsRepository
import com.android.systemui.statusbar.systemstatusicons.ui.viewmodel.SystemStatusIconViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * View model for the bluetooth connected system status icon. Emits a bluetooth connected icon when
 * a bluetooth device is connected. Null icon otherwise.
 */
@SysUISingleton
class BluetoothIconViewModel
@Inject
constructor(
    @Application context: Context,
    interactor: BluetoothConnectionStatusInteractor,
    policyIconsRepository: PolicyIconsRepository,
) :
    SystemStatusIconViewModel.Bluetooth, HydratedActivatable() {
    init {
        SystemStatusIconsInCompose.expectInNewMode()
    }

    override val slotName = context.getString(com.android.internal.R.string.status_bar_bluetooth)

    private val isBluetoothIconVisible: Flow<Boolean> =
        combine(
            interactor.isBluetoothConnected,
            interactor.isBluetoothEnabled,
            interactor.isBluetoothAudioActive,
            interactor.isBluetoothAudioProfileOnly,
        ) { connected, enabled, audioActive, audioProfileOnly ->
            connected && enabled && (audioActive || !audioProfileOnly)
        }

    override val visible: Boolean by
        isBluetoothIconVisible.hydratedStateOf(traceName = null, initialValue = false)

    override val icon: Icon?
        get() = visible.toUiState()

    private val batteryLevel: Int by policyIconsRepository.bluetoothBatteryLevel.hydratedStateOf()

    override val batteryIcon: Icon?
        get() =
            BATTERY_ICONS.getOrNull((batteryLevel + 9).floorDiv(10))
                ?.takeIf { batteryLevel >= 0 }
                ?.let { Icon.Resource(it, contentDescription = null) }

    override val isBatteryLow: Boolean
        get() = batteryLevel <= 20

    private fun Boolean.toUiState(): Icon? =
        if (this) {
            Icon.Resource(
                resId = R.drawable.stat_sys_data_bluetooth_connected,
                contentDescription =
                    ContentDescription.Resource(R.string.accessibility_bluetooth_connected),
            )
        } else {
            null
        }

    private companion object {
        /** Empty, then one more for every 10 %, like ic_bluetooth_battery. */
        val BATTERY_ICONS =
            listOf(
                R.drawable.ic_bluetooth_battery_0,
                R.drawable.ic_bluetooth_battery_1,
                R.drawable.ic_bluetooth_battery_2,
                R.drawable.ic_bluetooth_battery_3,
                R.drawable.ic_bluetooth_battery_4,
                R.drawable.ic_bluetooth_battery_5,
                R.drawable.ic_bluetooth_battery_6,
                R.drawable.ic_bluetooth_battery_7,
                R.drawable.ic_bluetooth_battery_8,
                R.drawable.ic_bluetooth_battery_9,
                R.drawable.ic_bluetooth_battery_10,
            )
    }
}
