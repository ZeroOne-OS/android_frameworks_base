/*
 * SPDX-FileCopyrightText: DerpFest AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.pipeline.ims.data.repository

import android.content.Context
import android.database.ContentObserver
import android.os.UserHandle
import android.provider.Settings
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.statusbar.pipeline.ims.data.model.ImsIconDesign
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn

/** Reads the user's choice of integrated vs dedicated IMS status bar indicators. */
interface DedicatedImsStyleRepository {
    /**
     * `true` when dedicated VoLTE / VoNR / VoWiFi bindable icons are active; `false` for integrated
     * HD + Wi-Fi row VoWiFi.
     */
    val isDedicatedImsIconStyle: StateFlow<Boolean>

    /** How the dedicated icons are drawn. */
    val iconDesign: StateFlow<ImsIconDesign>
}

@SysUISingleton
class DedicatedImsStyleRepositoryImpl
@Inject
constructor(
    @Application private val context: Context,
    @Application private val scope: CoroutineScope,
) : DedicatedImsStyleRepository {

    override val isDedicatedImsIconStyle: StateFlow<Boolean> =
        observeSetting(KEY_STATUS_BAR_IMS_INDICATOR_STYLE) {
                getInt(KEY_STATUS_BAR_IMS_INDICATOR_STYLE, STYLE_INTEGRATED) == STYLE_DEDICATED
            }
            .stateIn(scope, SharingStarted.WhileSubscribed(), false)

    override val iconDesign: StateFlow<ImsIconDesign> =
        observeSetting(KEY_STATUS_BAR_IMS_ICON_DESIGN) {
                ImsIconDesign.fromSetting(
                    getInt(KEY_STATUS_BAR_IMS_ICON_DESIGN, ImsIconDesign.DEFAULT.value)
                )
            }
            .stateIn(scope, SharingStarted.WhileSubscribed(), ImsIconDesign.DEFAULT)

    private fun getInt(key: String, default: Int): Int =
        Settings.System.getIntForUser(
            context.contentResolver,
            key,
            default,
            UserHandle.USER_CURRENT,
        )

    private fun <T> observeSetting(key: String, read: () -> T): Flow<T> =
        callbackFlow<T> {
                val observer =
                    object : ContentObserver(null) {
                        override fun onChange(selfChange: Boolean) {
                            trySend(read())
                        }
                    }
                context.contentResolver.registerContentObserver(
                    Settings.System.getUriFor(key),
                    false,
                    observer,
                    UserHandle.USER_ALL,
                )
                trySend(read())
                awaitClose { context.contentResolver.unregisterContentObserver(observer) }
            }
            .distinctUntilChanged()

    companion object {
        // Keep in sync with Settings.System.STATUS_BAR_IMS_INDICATOR_STYLE in Settings.java.
        private const val KEY_STATUS_BAR_IMS_INDICATOR_STYLE = "status_bar_ims_indicator_style"

        /** Settings.System, one of the values of [ImsIconDesign]. */
        const val KEY_STATUS_BAR_IMS_ICON_DESIGN = "status_bar_ims_icon_design"

        const val STYLE_INTEGRATED = 0
        const val STYLE_DEDICATED = 1
    }
}
