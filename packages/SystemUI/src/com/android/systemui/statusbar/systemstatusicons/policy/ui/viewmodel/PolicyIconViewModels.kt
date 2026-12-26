/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.systemstatusicons.policy.ui.viewmodel

import android.content.Context
import androidx.compose.runtime.getValue
import com.android.systemui.common.shared.model.ContentDescription
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.lifecycle.HydratedActivatable
import com.android.systemui.res.R
import com.android.systemui.statusbar.pipeline.ims.ui.viewmodel.ImsStatusBarIconViewModel
import com.android.systemui.statusbar.pipeline.ims.ui.viewmodel.VoLteStatusBarIconViewModel
import com.android.systemui.statusbar.pipeline.ims.ui.viewmodel.VoNrStatusBarIconViewModel
import com.android.systemui.statusbar.pipeline.ims.ui.viewmodel.VoWifiStatusBarIconViewModel
import com.android.systemui.statusbar.systemstatusicons.policy.data.repository.PolicyIconsRepository
import com.android.systemui.statusbar.systemstatusicons.ui.viewmodel.SystemStatusIconViewModel
import javax.inject.Inject

/** Shown while NFC is on. */
@SysUISingleton
class NfcIconViewModel
@Inject
constructor(@Application context: Context, repository: PolicyIconsRepository) :
    SystemStatusIconViewModel.Default, HydratedActivatable() {
    override val slotName = context.getString(com.android.internal.R.string.status_bar_nfc)

    override val visible: Boolean by repository.isNfcEnabled.hydratedStateOf()

    override val icon: Icon? =
        Icon.Resource(R.drawable.stat_sys_nfc, ContentDescription.Resource(R.string.status_bar_nfc))
}

/** Shown while the app in front is kept off the network. */
@SysUISingleton
class FirewallIconViewModel
@Inject
constructor(@Application context: Context, repository: PolicyIconsRepository) :
    SystemStatusIconViewModel.Default, HydratedActivatable() {
    override val slotName = context.getString(R.string.status_bar_firewall_slot)

    override val visible: Boolean by repository.isFirewallActive.hydratedStateOf()

    override val icon: Icon? = Icon.Resource(R.drawable.stat_sys_firewall, null)
}

/** Shown while rotation is locked. Hidden unless the user turns it on in the status bar settings. */
@SysUISingleton
class RotationLockIconViewModel
@Inject
constructor(@Application context: Context, repository: PolicyIconsRepository) :
    SystemStatusIconViewModel.Default, HydratedActivatable() {
    override val slotName = context.getString(com.android.internal.R.string.status_bar_rotate)

    private val isPortrait: Boolean? by repository.rotationLockedToPortrait.hydratedStateOf()

    override val visible: Boolean
        get() = isPortrait != null

    override val icon: Icon?
        get() =
            when (isPortrait) {
                true ->
                    Icon.Resource(
                        R.drawable.stat_sys_rotate_portrait,
                        ContentDescription.Resource(
                            R.string.accessibility_rotation_lock_on_portrait
                        ),
                    )
                false ->
                    Icon.Resource(
                        R.drawable.stat_sys_rotate_landscape,
                        ContentDescription.Resource(
                            R.string.accessibility_rotation_lock_on_landscape
                        ),
                    )
                null -> null
            }
}

/** The dedicated VoLTE, VoWiFi and VoNR icons, each in its own slot. */
abstract class ImsIconViewModel(override val slotName: String, source: ImsStatusBarIconViewModel) :
    SystemStatusIconViewModel.Default, HydratedActivatable() {
    override val icon: Icon? by source.icon.hydratedStateOf()

    override val visible: Boolean
        get() = icon != null
}

@SysUISingleton
class VoLteIconViewModel
@Inject
constructor(@Application context: Context, source: VoLteStatusBarIconViewModel) :
    ImsIconViewModel(context.getString(com.android.internal.R.string.status_bar_volte), source)

@SysUISingleton
class VoWifiIconViewModel
@Inject
constructor(@Application context: Context, source: VoWifiStatusBarIconViewModel) :
    ImsIconViewModel(context.getString(com.android.internal.R.string.status_bar_vowifi), source)

@SysUISingleton
class VoNrIconViewModel
@Inject
constructor(@Application context: Context, source: VoNrStatusBarIconViewModel) :
    ImsIconViewModel(context.getString(com.android.internal.R.string.status_bar_vonr), source)
