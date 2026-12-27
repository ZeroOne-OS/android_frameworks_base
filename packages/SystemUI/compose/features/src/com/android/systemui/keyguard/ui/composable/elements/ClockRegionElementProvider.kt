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

package com.android.systemui.keyguard.ui.composable.elements

import android.content.Context
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.animation.scene.ElementContentScope
import com.android.compose.animation.scene.ElementKey
import com.android.systemui.Flags
import com.android.systemui.customization.clocks.R as clocksR
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.deviceentry.domain.interactor.DeviceEntryInteractor
import com.android.systemui.keyguard.ui.viewmodel.KeyguardClockViewModel
import com.android.systemui.keyguard.ui.viewmodel.KeyguardSmartspaceViewModel
import com.android.systemui.plugins.keyguard.VRectF
import com.android.systemui.plugins.keyguard.ui.composable.elements.BaseLockscreenElement.ElementSource
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElement
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys.Clock
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys.Smartspace
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementProvider
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenScope
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenScope.Companion.LockscreenElement
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.zeroone.lockinfo.LockInfoKeys
import com.android.systemui.zeroone.lockinfo.ZeroOneLockInfo
import com.android.systemui.zeroone.lockinfo.rememberLockInfoLook
import com.android.systemui.zeroone.lockstudio.ZeroOneLockStudioRuntimeState
import com.android.systemui.zeroone.lockstudio.rememberZeroOneLockStudioConfig
import dagger.Lazy
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow

@SysUISingleton
/** Provides default clock regions, if not overridden by the clock itself */
class ClockRegionElementProvider
@Inject
constructor(
    @param:ShadeDisplayAware private val context: Context,
    private val keyguardClockViewModel: KeyguardClockViewModel,
    private val keyguardSmartspaceViewModel: KeyguardSmartspaceViewModel,
    private val deviceEntryInteractor: Lazy<DeviceEntryInteractor>,
    private val ambientBounds: LockscreenAmbientBounds,
) : LockscreenElementProvider {
    override val elements: List<LockscreenElement> by lazy {
        listOf(SmallClockRegionElement(), LargeClockRegionElement())
    }

    private inner class SmallClockRegionElement : LockscreenElement {
        override val key = LockscreenElementKeys.Region.Clock.Small
        override val context = this@ClockRegionElementProvider.context
        override val source = ElementSource.STANDARD

        @Composable
        override fun LockscreenScope<ElementContentScope>.LockscreenElement() {
            val lockStudioConfig by rememberZeroOneLockStudioConfig()
            val shouldDateWeatherBeBelowSmallClock: Boolean by
                keyguardClockViewModel.shouldDateWeatherBeBelowSmallClock
                    .collectAsStateWithLifecycle()
            val clockBounds: VRectF by
                keyguardClockViewModel.clockEventController.smallClockBounds
                    .collectAsStateWithLifecycle()

            val clockXPadding = dimensionResource(clocksR.dimen.small_clock_horizontal_padding)
            val smartspaceXPadding = dimensionResource(R.dimen.smartspace_padding_horizontal)
            val clockTopPadding = dimensionResource(R.dimen.keyguard_clock_top_margin)

            if (lockStudioConfig.enabled) {
                DisposableEffect(Unit) {
                    ZeroOneLockStudioRuntimeState.smallClockActive.value = true
                    onDispose {
                        ZeroOneLockStudioRuntimeState.smallClockActive.value = false
                    }
                }
                Column {
                    with(LocalDensity.current) {
                        LockscreenElement(
                            Clock.Small,
                            Modifier.fillMaxWidth()
                                .padding(top = 8.dp)
                                .heightIn(
                                    min = clockBounds.height.toDp().coerceAtLeast(72.dp),
                                    max = 210.dp,
                                ),
                        )
                    }
                    if (!lockStudioConfig.showDate) {
                        LockscreenElement(
                            Smartspace.DWA.SmallClock.Row,
                            Modifier.padding(horizontal = smartspaceXPadding),
                        )
                    }
                    LockscreenElement(Smartspace.Cards)
                    LockInfo(
                        LockInfoKeys.Small,
                        ambientBounds.smallInfoBottom,
                        isCompact = true,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                return
            }

            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = clockTopPadding),
                ) {
                    with(LocalDensity.current) {
                        LockscreenElement(
                            Clock.Small,
                            Modifier.padding(horizontal = clockXPadding)
                                .widthIn(min = clockBounds.width.toDp())
                                .heightIn(
                                    min = clockBounds.height.toDp(),
                                    max = dimensionResource(clocksR.dimen.small_clock_height),
                                ),
                        )
                    }

                    if (!shouldDateWeatherBeBelowSmallClock) {
                        LockscreenElement(
                            Smartspace.DWA.SmallClock.Column,
                            Modifier.padding(horizontal = smartspaceXPadding),
                        )
                    }
                }

                if (shouldDateWeatherBeBelowSmallClock) {
                    LockscreenElement(
                        Smartspace.DWA.SmallClock.Row,
                        Modifier.padding(horizontal = smartspaceXPadding),
                    )
                }
                if (keyguardSmartspaceViewModel.isSmartspaceEnabled) {
                    LockscreenElement(Smartspace.Cards)
                } else if (Flags.flexiglassAospSliceView()) {
                    LockscreenElement(Smartspace.SliceView)
                }
                LockInfo(
                    LockInfoKeys.Small,
                    ambientBounds.smallInfoBottom,
                    isCompact = true,
                    isCentered = false,
                    modifier =
                        Modifier.padding(
                            start = clockXPadding,
                            end = clockXPadding,
                            top = 10.dp,
                            bottom = 8.dp,
                        ),
                )
            }
        }
    }

    private inner class LargeClockRegionElement : LockscreenElement {
        override val key = LockscreenElementKeys.Region.Clock.Large
        override val context = this@ClockRegionElementProvider.context
        override val source = ElementSource.STANDARD

        @Composable
        override fun LockscreenScope<ElementContentScope>.LockscreenElement() {
            val lockStudioConfig by rememberZeroOneLockStudioConfig()
            val shouldDateWeatherBeBelowLargeClock: Boolean by
                keyguardClockViewModel.shouldDateWeatherBeBelowLargeClock
                    .collectAsStateWithLifecycle()
            val clockBounds: VRectF by
                keyguardClockViewModel.clockEventController.largeClockBounds
                    .collectAsStateWithLifecycle()

            if (lockStudioConfig.enabled) {
                // Use full-bleed Box so Clock.Large never gets pushed down or clipped by
                // Smartspace when the user positions the clock near the top of the screen.
                Box(
                    modifier =
                        Modifier.fillMaxSize().onGloballyPositioned {
                            // For the info under the clock, which is laid over the depth effect
                            ZeroOneLockStudioRuntimeState.largeClockRegion.value =
                                Rect(it.positionInWindow(), it.size.toSize())
                        }
                ) {
                    LockscreenElement(
                        Clock.Large,
                        Modifier.fillMaxSize(),
                    )
                    Column(
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.Top,
                        modifier =
                            Modifier.fillMaxWidth()
                                .padding(top = dimensionResource(R.dimen.keyguard_clock_top_margin)),
                    ) {
                        if (!lockStudioConfig.showDate && !shouldDateWeatherBeBelowLargeClock) {
                            LockscreenElement(Smartspace.DWA.LargeClock.Above)
                        }
                        LockscreenElement(Smartspace.Cards)
                    }
                }
                return
            }

            Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.Top,
                modifier =
                    Modifier.fillMaxSize()
                        .padding(top = dimensionResource(R.dimen.keyguard_clock_top_margin)),
            ) {
                Column(
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.Top,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (!shouldDateWeatherBeBelowLargeClock) {
                        LockscreenElement(Smartspace.DWA.LargeClock.Above)
                    }

                    if (keyguardSmartspaceViewModel.isSmartspaceEnabled) {
                        LockscreenElement(
                            Smartspace.Cards,
                            // Always reserve space for smartspace cards, even if they're not
                            // visible. This keeps the clock position stable when smartspace
                            // enters/exits.
                            Modifier.heightIn(
                                min = dimensionResource(clocksR.dimen.enhanced_smartspace_height)
                            ),
                        )
                    } else if (Flags.flexiglassAospSliceView()) {
                        LockscreenElement(Smartspace.SliceView)
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    with(LocalDensity.current) {
                        LockscreenElement(
                            Clock.Large,
                            Modifier.widthIn(min = clockBounds.width.toDp())
                                .heightIn(min = clockBounds.height.toDp())
                                .pointerInput(deviceEntryInteractor) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                                        if (down.type == PointerType.Mouse) {
                                            val up =
                                                waitForUpOrCancellation(
                                                    pass = PointerEventPass.Initial
                                                )
                                            if (
                                                up != null &&
                                                    (up.position - down.position).getDistance() <
                                                        viewConfiguration.touchSlop
                                            ) {
                                                up.consume()
                                                deviceEntryInteractor
                                                    .get()
                                                    .attemptDeviceEntry("Clock clicked")
                                            }
                                        }
                                    }
                                },
                        )
                    }
                    if (shouldDateWeatherBeBelowLargeClock) {
                        LockscreenElement(Smartspace.DWA.LargeClock.Below)
                    }
                    LockInfo(
                        LockInfoKeys.Large,
                        ambientBounds.largeInfoBottom,
                        isCompact = false,
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 22.dp),
                    )
                }
            }
        }
    }

    /** Battery, volume and so on under the clock; nothing until it is turned on in ZeroOne Hub. */
    @Composable
    private fun LockscreenScope<ElementContentScope>.LockInfo(
        key: ElementKey,
        bottom: MutableStateFlow<Float>,
        isCompact: Boolean,
        modifier: Modifier,
        isCentered: Boolean = true,
    ) {
        val look by rememberLockInfoLook()
        if (!look.isShown) return
        DisposableEffect(bottom) { onDispose { bottom.value = -1f } }
        Element(
            key,
            modifier.burnInAware(isClock = false).onGloballyPositioned {
                bottom.value = it.boundsInWindow().bottom
            },
        ) {
            ZeroOneLockInfo(
                look = look,
                isCompact = isCompact,
                isDozing = ZeroOneLockStudioRuntimeState.isDozing.value,
                isCentered = isCentered,
            )
        }
    }
}
