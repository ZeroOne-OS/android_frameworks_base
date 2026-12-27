/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone.lockinfo

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.android.compose.animation.scene.ElementKey
import com.android.systemui.res.R
import com.android.systemui.zeroone.lockstudio.ZeroOneLockStudioRuntimeState
import com.android.systemui.zeroone.lockstudio.computeLockStudioInfoTop
import com.android.systemui.zeroone.lockstudio.rememberZeroOneLockStudioConfig
import kotlin.math.roundToInt
import org.zeroone.support.lockinfo.LockInfoArt
import org.zeroone.support.lockinfo.LockInfoColors
import org.zeroone.support.lockinfo.LockInfoItem
import org.zeroone.support.lockinfo.LockInfoLook
import org.zeroone.support.lockinfo.LockInfoValue
import org.zeroone.support.lockinfo.usesFahrenheit

/** The info under the large and under the small clock; they fade together with their clock. */
object LockInfoKeys {
    val Large = ElementKey("ZeroOneLockInfoLarge")
    val Small = ElementKey("ZeroOneLockInfoSmall")
}

private const val FADE_MS = 300

/** What was chosen in ZeroOne Hub. */
@Composable
fun rememberLockInfoLook(): State<LockInfoLook> {
    val context = LocalContext.current
    val state = remember(context) { mutableStateOf(readLook(context)) }
    DisposableEffect(context) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    state.value = readLook(context)
                }
            }
        runCatching {
            LockInfoLook.KEYS.forEach { key ->
                context.contentResolver.registerContentObserver(
                    Settings.Secure.getUriFor(key),
                    false,
                    observer,
                    UserHandle.USER_ALL,
                )
            }
        }
        // It may have changed between the first read and the registration.
        state.value = readLook(context)
        onDispose { runCatching { context.contentResolver.unregisterContentObserver(observer) } }
    }
    return state
}

private fun readLook(context: Context): LockInfoLook =
    LockInfoLook.read { key ->
        runCatching {
                Settings.Secure.getStringForUser(
                    context.contentResolver,
                    key,
                    UserHandle.USER_CURRENT,
                )
            }
            .getOrNull()
    }

/** How high the info is in pixels, 0 while there is none. */
fun LockInfoLook.heightPx(isCompact: Boolean, density: Float): Float =
    if (isShown) LockInfoArt.height(style, isCompact) * density else 0f

/**
 * Battery, volume, processor and so on in the look chosen in ZeroOne Hub.
 *
 * @param isCompact the thin line of values, which leaves the room to the notifications
 * @param isDozing only what [LockInfoLook.calmItems] says is left then. The room is kept, so the
 *   clock does not jump when the screen goes off.
 */
@Composable
fun ZeroOneLockInfo(
    look: LockInfoLook,
    isCompact: Boolean,
    isDozing: Boolean,
    modifier: Modifier = Modifier,
    isCentered: Boolean = true,
) {
    if (!look.isShown) return
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val readings = rememberLockInfoReadings(look.items, isDozing)
    val fahrenheit = remember(configuration) { usesFahrenheit(configuration.locales[0]) }
    val values =
        look.items
            .mapNotNull { readings.value(it, fahrenheit) }
            .let { if (isRtl) it.asReversed() else it }
    val calmValues = values.filter { it.item in look.calmItems }

    val darkInk by rememberDarkInk()
    val colors = remember(context, configuration, darkInk) { LockInfoColors.of(context, darkInk) }
    val art = remember { LockInfoArt() }
    val awake by
        animateFloatAsState(if (isDozing) 0f else 1f, tween(FADE_MS), label = "lock_info_awake")

    val description =
        (if (isDozing) calmValues else values).joinToString { describe(context, it, readings) }
    Box(
        modifier
            .fillMaxWidth()
            .height(LockInfoArt.height(look.style, isCompact).dp)
            .semantics { contentDescription = description }
    ) {
        Canvas(Modifier.matchParentSize().graphicsLayer { alpha = awake }) {
            drawIntoCanvas {
                art.draw(
                    canvas = it.nativeCanvas,
                    width = size.width,
                    unit = density,
                    style = look.style,
                    values = values,
                    colors = colors,
                    compact = isCompact,
                    centered = isCentered,
                )
            }
        }
        if (calmValues.isNotEmpty()) {
            Canvas(Modifier.matchParentSize().graphicsLayer { alpha = 1f - awake }) {
                drawIntoCanvas {
                    art.draw(
                        canvas = it.nativeCanvas,
                        width = size.width,
                        unit = density,
                        style = look.style,
                        values = calmValues,
                        colors = LockInfoColors.AlwaysOn,
                        compact = true,
                        centered = isCentered,
                    )
                }
            }
        }
    }
}

private fun describe(context: Context, value: LockInfoValue, readings: LockInfoReadings): String =
    when (value.item) {
        LockInfoItem.BATTERY ->
            context.getString(
                if (value.isCharging) R.string.accessibility_battery_level_charging
                else R.string.accessibility_battery_level,
                readings.percent,
            )
        LockInfoItem.VOLUME -> "${context.getString(R.string.stream_music)} ${value.text}"
        LockInfoItem.CPU -> "CPU ${value.text}"
        LockInfoItem.GPU -> "GPU ${value.text}"
        LockInfoItem.TEMPERATURE -> value.text
    }

/**
 * The info under the large clock of Lock Studio. That clock can stand anywhere and a cutout can
 * cover what is under it, so the info is laid over both, where the clock leaves room for it.
 */
@Composable
fun ZeroOneLockInfoOverStudio(modifier: Modifier = Modifier) {
    val look by rememberLockInfoLook()
    val studio by rememberZeroOneLockStudioConfig()
    if (!look.isShown || !studio.enabled) return

    val isLarge = !ZeroOneLockStudioRuntimeState.smallClockActive.value
    val visibility by
        animateFloatAsState(if (isLarge) 1f else 0f, tween(FADE_MS / 2), label = "lock_info_large")
    // Nothing is measured while nobody sees it.
    if (!isLarge && visibility == 0f) return

    val region = ZeroOneLockStudioRuntimeState.largeClockRegion.value ?: return
    val density = LocalDensity.current
    val isCompact =
        ZeroOneLockStudioRuntimeState.hasNotifications.value &&
            !ZeroOneLockStudioRuntimeState.onlyNotificationShelf.value
    val screenHeight = LocalResources.current.displayMetrics.heightPixels.toFloat()
    val top =
        remember(studio, look, isCompact, region, screenHeight, density) {
            computeLockStudioInfoTop(
                config = studio,
                regionWidthPx = region.width,
                regionHeightPx = region.height,
                regionTopPx = region.top,
                screenHeightPx = screenHeight,
                density = density.density,
                infoHeightPx = look.heightPx(isCompact, density.density),
            )
        }
    Box(modifier.fillMaxSize().graphicsLayer { alpha = visibility }) {
        ZeroOneLockInfo(
            look = look,
            isCompact = isCompact,
            isDozing = ZeroOneLockStudioRuntimeState.isDozing.value,
            modifier =
                Modifier.absoluteOffset {
                        IntOffset(region.left.roundToInt(), (region.top + top).roundToInt())
                    }
                    .width(with(density) { region.width.toDp() })
                    .padding(horizontal = 8.dp),
        )
    }
}
