/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose.zeroone

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.modifiers.thenIf
import com.android.systemui.res.R
import com.android.systemui.shade.ui.composable.dualShadeControlGesture

private val BLUETOOTH_AUDIO_TYPES =
    setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
    )

/** The name of the connected Bluetooth audio device, or null while there is none. */
@Composable
internal fun rememberBluetoothAudioName(): String? {
    val context = LocalContext.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    var name by remember { mutableStateOf<String?>(null) }

    DisposableEffect(audioManager) {
        fun update() {
            name =
                audioManager
                    ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                    ?.firstOrNull { it.type in BLUETOOTH_AUDIO_TYPES }
                    ?.productName
                    ?.toString()
                    ?.takeIf { it.isNotBlank() }
        }
        // Called once with the devices of now when it is registered
        val callback =
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = update()

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) =
                    update()
            }
        audioManager?.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onDispose { audioManager?.unregisterAudioDeviceCallback(callback) }
    }
    return name
}

/** "My devices" with the connected headset; opens the audio outputs. */
@Composable
internal fun ZeroOneDevicesPill(
    spec: ZeroOneCcStyleSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 58.dp,
) {
    val view = LocalView.current
    val device = rememberBluetoothAudioName()
    val shape = RoundedCornerShape(spec.heroPillCorner.coerceAtMost(height / 2))
    val connected = device != null

    Row(
        modifier =
            modifier
                .height(height)
                .dualShadeControlGesture()
                .clip(shape)
                .then(
                    if (spec.heroInactiveBrush != null) {
                        Modifier.background(spec.heroInactiveBrush, shape)
                    } else {
                        Modifier.background(spec.heroInactiveBg, shape)
                    }
                )
                .thenIf(spec.heroInactiveBorder != null) {
                    Modifier.border(
                        spec.heroInactiveBorder!!.width,
                        spec.heroInactiveBorder.brush,
                        shape,
                    )
                }
                .clickable {
                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    onClick()
                }
                .semantics(mergeDescendants = true) { role = Role.Button }
                .padding(start = 9.dp, end = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier.size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (connected) spec.heroIconDiscActiveBg else spec.heroIconDiscInactiveBg
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter =
                    safePainterResource(
                        if (connected) R.drawable.ic_headset else R.drawable.ic_media_home_devices
                    ),
                contentDescription = null,
                tint = if (connected) spec.heroIconActiveTint else spec.heroIconInactiveTint,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = stringResource(R.string.zeroone_qs_my_devices),
                style =
                    TextStyle(
                        color = spec.heroTitleInactive,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 16.sp,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (device != null) {
                BasicText(
                    text = device,
                    style =
                        TextStyle(
                            color = spec.heroSubtitleInactive,
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The devices pill and the ringer side by side; one alone takes the whole row. */
@Composable
internal fun ZeroOneDevicesAndRingerRow(
    showDevices: Boolean,
    showRinger: Boolean,
    spec: ZeroOneCcStyleSpec,
    onDevicesClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!showDevices && !showRinger) return
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showDevices) {
            ZeroOneDevicesPill(spec, onDevicesClick, Modifier.weight(1f))
        }
        if (showRinger) {
            ZeroOneRingerModePill(spec = spec, modifier = Modifier.weight(1f))
        }
    }
}
