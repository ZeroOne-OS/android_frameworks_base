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

package com.android.systemui.statusbar.pipeline.ims.ui.viewmodel

import android.content.Context
import android.telephony.SubscriptionManager.INVALID_SIM_SLOT_INDEX
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.android.systemui.common.shared.model.ContentDescription
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.res.R
import com.android.systemui.statusbar.pipeline.ims.data.model.DedicatedImsSlotAvailability
import com.android.systemui.statusbar.pipeline.ims.data.model.ImsIconDesign
import com.android.systemui.statusbar.pipeline.ims.data.repository.CommonImsRepository
import com.android.systemui.statusbar.pipeline.ims.data.repository.DedicatedImsStyleRepository
import com.android.systemui.statusbar.pipeline.mobile.data.model.SubscriptionModel
import com.android.systemui.statusbar.pipeline.mobile.domain.interactor.MobileIconsInteractor
import com.android.systemui.statusbar.pipeline.shared.data.model.ConnectivitySlot
import com.android.systemui.statusbar.pipeline.shared.data.repository.ConnectivityRepository
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

interface ImsStatusBarIconViewModel {
    val icon: StateFlow<Icon?>
}

@SysUISingleton
class VoLteStatusBarIconViewModel
@Inject
constructor(
    interactor: MobileIconsInteractor,
    commonImsRepository: CommonImsRepository,
    dedicatedImsStyleRepository: DedicatedImsStyleRepository,
    connectivityRepository: ConnectivityRepository,
    @Application scope: CoroutineScope,
) :
    BaseImsStatusBarIconViewModel(
        interactor = interactor,
        commonImsRepository = commonImsRepository,
        dedicatedImsStyleRepository = dedicatedImsStyleRepository,
        connectivityRepository = connectivityRepository,
        scope = scope,
        iconSets =
            mapOf(
                ImsIconDesign.TWO_LINES to ImsIconSets.LINES_VOLTE,
                ImsIconDesign.HANDSET to ImsIconSets.HANDSET_4G,
            ),
        contentDescriptionRes = R.string.accessibility_status_bar_volte,
        forceHiddenSlot = ConnectivitySlot.VOLTE,
        slotPredicate = { it.voLte },
    )

@SysUISingleton
class VoWifiStatusBarIconViewModel
@Inject
constructor(
    interactor: MobileIconsInteractor,
    commonImsRepository: CommonImsRepository,
    dedicatedImsStyleRepository: DedicatedImsStyleRepository,
    connectivityRepository: ConnectivityRepository,
    @Application scope: CoroutineScope,
) :
    BaseImsStatusBarIconViewModel(
        interactor = interactor,
        commonImsRepository = commonImsRepository,
        dedicatedImsStyleRepository = dedicatedImsStyleRepository,
        connectivityRepository = connectivityRepository,
        scope = scope,
        iconSets =
            mapOf(
                ImsIconDesign.TWO_LINES to ImsIconSets.LINES_VOWIFI,
                ImsIconDesign.HANDSET to ImsIconSets.HANDSET_WIFI,
            ),
        contentDescriptionRes = R.string.accessibility_status_bar_vowifi_dedicated,
        forceHiddenSlot = ConnectivitySlot.VOWIFI,
        slotPredicate = { it.voWifi },
    )

@SysUISingleton
class VoNrStatusBarIconViewModel
@Inject
constructor(
    context: Context,
    interactor: MobileIconsInteractor,
    commonImsRepository: CommonImsRepository,
    dedicatedImsStyleRepository: DedicatedImsStyleRepository,
    connectivityRepository: ConnectivityRepository,
    @Application scope: CoroutineScope,
) :
    BaseImsStatusBarIconViewModel(
        interactor = interactor,
        commonImsRepository = commonImsRepository,
        dedicatedImsStyleRepository = dedicatedImsStyleRepository,
        connectivityRepository = connectivityRepository,
        scope = scope,
        iconSets =
            mapOf(
                ImsIconDesign.TWO_LINES to
                    if (context.resources.getBoolean(R.bool.config_useVo5gIcon)) {
                        ImsIconSets.LINES_VO5G
                    } else {
                        ImsIconSets.LINES_VONR
                    },
                ImsIconDesign.HANDSET to ImsIconSets.HANDSET_5G,
            ),
        contentDescriptionRes =
            if (context.resources.getBoolean(R.bool.config_useVo5gIcon)) R.string.status_bar_vo5g
            else R.string.accessibility_status_bar_vonr,
        forceHiddenSlot = ConnectivitySlot.VONR,
        slotPredicate = { it.voNr },
    )

abstract class BaseImsStatusBarIconViewModel(
    interactor: MobileIconsInteractor,
    private val commonImsRepository: CommonImsRepository,
    private val dedicatedImsStyleRepository: DedicatedImsStyleRepository,
    connectivityRepository: ConnectivityRepository,
    scope: CoroutineScope,
    private val iconSets: Map<ImsIconDesign, ImsIconSet>,
    @StringRes private val contentDescriptionRes: Int,
    private val forceHiddenSlot: ConnectivitySlot,
    private val slotPredicate: (DedicatedImsSlotAvailability) -> Boolean,
) : ImsStatusBarIconViewModel {

    private val isForceHidden =
        connectivityRepository.forceHiddenSlots.map { it.contains(forceHiddenSlot) }

    override val icon: StateFlow<Icon?> =
        combine(
                interactor.filteredSubscriptions
                    .flatMapLatest { subscriptions ->
                        if (subscriptions.isEmpty()) {
                            flowOf(ActiveSubscriptions())
                        } else {
                            combine(
                                subscriptions.map { subscription ->
                                    commonImsRepository
                                        .getRepoForSubId(subscription.subscriptionId)
                                        .imsState
                                        .map { state ->
                                            subscription.subscriptionId to
                                                slotPredicate(state.dedicatedImsSlotAvailability())
                                        }
                                }
                            ) { availability ->
                                ActiveSubscriptions(
                                    subscriptions = subscriptions,
                                    activeSubIds =
                                        availability
                                            .filter { it.second }
                                            .map { it.first }
                                            .toSet(),
                                )
                            }
                        }
                    },
                dedicatedImsStyleRepository.isDedicatedImsIconStyle,
                dedicatedImsStyleRepository.iconDesign,
                isForceHidden,
            ) { active, dedicated, design, forceHidden ->
                if (!dedicated || forceHidden) return@combine null
                ImsStatusBarIconSelector.selectIcon(
                        iconSet = iconSets.getValue(design),
                        subscriptions = active.subscriptions,
                        activeSubIds = active.activeSubIds,
                    )
                    ?.let { resId ->
                        Icon.Resource(
                            resId = resId,
                            contentDescription = ContentDescription.Resource(contentDescriptionRes),
                        )
                    }
            }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.WhileSubscribed(), null)

    /** The shown subscriptions, and those of them that offer the service of this icon. */
    private data class ActiveSubscriptions(
        val subscriptions: List<SubscriptionModel> = emptyList(),
        val activeSubIds: Set<Int> = emptySet(),
    )
}

data class ImsIconSet(
    @DrawableRes val single: Int,
    @DrawableRes val sim1: Int,
    @DrawableRes val sim2: Int,
    @DrawableRes val dual: Int,
)

private object ImsIconSets {
    val LINES_VOLTE =
        ImsIconSet(
            single = R.drawable.ic_ims_lines_volte,
            sim1 = R.drawable.ic_ims_lines_volte_sim1,
            sim2 = R.drawable.ic_ims_lines_volte_sim2,
            dual = R.drawable.ic_ims_lines_volte_both,
        )
    val LINES_VONR =
        ImsIconSet(
            single = R.drawable.ic_ims_lines_vonr,
            sim1 = R.drawable.ic_ims_lines_vonr_sim1,
            sim2 = R.drawable.ic_ims_lines_vonr_sim2,
            dual = R.drawable.ic_ims_lines_vonr_both,
        )
    val LINES_VO5G =
        ImsIconSet(
            single = R.drawable.ic_ims_lines_vo5g,
            sim1 = R.drawable.ic_ims_lines_vo5g_sim1,
            sim2 = R.drawable.ic_ims_lines_vo5g_sim2,
            dual = R.drawable.ic_ims_lines_vo5g_both,
        )
    val LINES_VOWIFI =
        ImsIconSet(
            single = R.drawable.ic_ims_lines_vowifi,
            sim1 = R.drawable.ic_ims_lines_vowifi_sim1,
            sim2 = R.drawable.ic_ims_lines_vowifi_sim2,
            dual = R.drawable.ic_ims_lines_vowifi_both,
        )
    val HANDSET_4G =
        ImsIconSet(
            single = R.drawable.ic_ims_handset_4g,
            sim1 = R.drawable.ic_ims_handset_4g_sim1,
            sim2 = R.drawable.ic_ims_handset_4g_sim2,
            dual = R.drawable.ic_ims_handset_4g_both,
        )
    val HANDSET_5G =
        ImsIconSet(
            single = R.drawable.ic_ims_handset_5g,
            sim1 = R.drawable.ic_ims_handset_5g_sim1,
            sim2 = R.drawable.ic_ims_handset_5g_sim2,
            dual = R.drawable.ic_ims_handset_5g_both,
        )
    val HANDSET_WIFI =
        ImsIconSet(
            single = R.drawable.ic_ims_handset_wifi,
            sim1 = R.drawable.ic_ims_handset_wifi_sim1,
            sim2 = R.drawable.ic_ims_handset_wifi_sim2,
            dual = R.drawable.ic_ims_handset_wifi_both,
        )
}

object ImsStatusBarIconSelector {
    @DrawableRes
    fun selectIcon(
        iconSet: ImsIconSet,
        subscriptions: List<SubscriptionModel>,
        activeSubIds: Set<Int>,
    ): Int? {
        if (activeSubIds.isEmpty()) {
            return null
        }

        if (subscriptions.size <= 1) {
            return iconSet.single
        }

        val activeSlots =
            subscriptions
                .filter { activeSubIds.contains(it.subscriptionId) }
                .mapNotNull { it.normalizedSimSlotIndex() }
                .toSet()

        return when {
            activeSlots.contains(SIM_SLOT_1) && activeSlots.contains(SIM_SLOT_2) -> iconSet.dual
            activeSlots == setOf(SIM_SLOT_1) -> iconSet.sim1
            activeSlots == setOf(SIM_SLOT_2) -> iconSet.sim2
            else -> iconSet.single
        }
    }

    private fun SubscriptionModel.normalizedSimSlotIndex(): Int? =
        when (simSlotIndex) {
            SIM_SLOT_1,
            SIM_SLOT_2 -> simSlotIndex
            INVALID_SIM_SLOT_INDEX -> null
            else -> null
        }

    private const val SIM_SLOT_1 = 0
    private const val SIM_SLOT_2 = 1
}
