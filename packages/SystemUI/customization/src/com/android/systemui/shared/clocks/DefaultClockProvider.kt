/*
 * Copyright (C) 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the specific language governing
 * permissions and limitations under the License.
 */
package com.android.systemui.shared.clocks

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import android.os.Vibrator
import android.view.LayoutInflater
import androidx.annotation.StringRes
import com.android.systemui.customization.R
import com.android.systemui.customization.clocks.ClockContextImpl
import com.android.systemui.customization.clocks.ClockLogger
import com.android.systemui.customization.clocks.TimeKeeper
import com.android.systemui.customization.clocks.TimeKeeperImpl
import com.android.systemui.customization.clocks.TypefaceCache
import com.android.systemui.plugins.keyguard.ui.clocks.AxisPresetConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAssets
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAxisStyle
import com.android.systemui.plugins.keyguard.ui.clocks.ClockController
import com.android.systemui.plugins.keyguard.ui.clocks.ClockFontAxis.Companion.merge
import com.android.systemui.plugins.keyguard.ui.clocks.ClockMessageBuffers
import com.android.systemui.plugins.keyguard.ui.clocks.ClockMetadata
import com.android.systemui.plugins.keyguard.ui.clocks.ClockPickerConfig
import com.android.systemui.plugins.keyguard.ui.clocks.ClockProvider
import com.android.systemui.plugins.keyguard.ui.clocks.ClockProviderEventListener
import com.android.systemui.plugins.keyguard.ui.clocks.ClockSettings
import com.android.systemui.shared.clocks.controller.FlexClockController
import com.android.systemui.shared.clocks.controller.FlexClockController.Companion.buildPresetGroup
import com.android.systemui.shared.clocks.controller.FlexClockController.Companion.getDefaultAxes
import com.android.systemui.shared.clocks.controller.ZeroOneLockStudioClockController
import java.io.File
import java.util.concurrent.Executor

private val TAG = DefaultClockProvider::class.simpleName
const val DEFAULT_CLOCK_ID = "DEFAULT"
const val FLEX_CLOCK_ID = "DIGITAL_CLOCK_FLEX"
const val ZEROONE_CLOCK_SF_PRO_ID = "ZEROONE_SF_PRO"
const val ZEROONE_CLOCK_EDITORIAL_ID = "ZEROONE_EDITORIAL"
const val ZEROONE_CLOCK_CONDENSED_ID = "ZEROONE_CONDENSED"
const val ZEROONE_CLOCK_MONO_ID = "ZEROONE_MONO"
const val ZEROONE_CLOCK_GEOMETRIC_ID = "ZEROONE_GEOMETRIC"
const val ZEROONE_CLOCK_CYBER_ID = "ZEROONE_CYBER"
const val ZEROONE_LOCK_STUDIO_CLOCK_ID = "ZEROONE_LOCK_STUDIO"

private data class ZeroOneClockStyle(
    val clockId: String,
    @StringRes val nameRes: Int,
    @StringRes val descRes: Int,
    val fontFilePath: String?,
    val fallbackFamily: String,
    val fallbackStyle: Int = Typeface.BOLD,
)

/** Provides the default system clock and built-in ZeroOne lockscreen clock styles */
class DefaultClockProvider
@JvmOverloads
constructor(
    val layoutInflater: LayoutInflater,
    val resources: Resources,
    private val vibrator: Vibrator?,
    private val timeKeeperFactory: () -> TimeKeeper = { TimeKeeperImpl() },
) : ClockProvider {
    private var messageBuffers: ClockMessageBuffers? = null
    private lateinit var bgExecutor: Executor

    override fun initialize(
        bgExecutor: Executor,
        buffers: ClockMessageBuffers?,
        eventListener: ClockProviderEventListener,
    ) {
        messageBuffers = buffers
        this.bgExecutor = bgExecutor
    }

    override fun getClocks(): List<ClockMetadata> {
        return buildList {
            add(ClockMetadata(DEFAULT_CLOCK_ID))
            add(
                ClockMetadata(
                    FLEX_CLOCK_ID,
                    isDeprecated = true,
                    replacementTarget = DEFAULT_CLOCK_ID,
                )
            )
            ZEROONE_CLOCK_STYLES.forEach { style -> add(ClockMetadata(style.clockId)) }
            add(ClockMetadata(ZEROONE_LOCK_STUDIO_CLOCK_ID))
        }
    }

    override fun createClock(
        ctx: Context,
        settings: ClockSettings,
        assets: ClockAssets?,
    ): ClockController {
        val targetId = settings.clockId ?: DEFAULT_CLOCK_ID
        if (targetId == ZEROONE_LOCK_STUDIO_CLOCK_ID) {
            return ZeroOneLockStudioClockController(ctx, resources, settings)
        }
        val customStyle = ZEROONE_CLOCK_STYLES.firstOrNull { it.clockId == targetId }
        if (customStyle == null && targetId != DEFAULT_CLOCK_ID && targetId != FLEX_CLOCK_ID) {
            throw IllegalArgumentException("${settings.clockId} is unsupported by $TAG")
        }

        val buffers = messageBuffers ?: ClockMessageBuffers(ClockLogger.DEFAULT_MESSAGE_BUFFER)
        val fontAxes = getDefaultAxes(settings).merge(settings.axes)
        val clockSettings = settings.copy(axes = ClockAxisStyle(fontAxes))
        val typeface = customStyle?.let { resolveCustomTypeface(it) } ?: FLEX_TYPEFACE
        val typefaceCache =
            TypefaceCache<Unit>(buffers.infraMessageBuffer, NUM_CLOCK_FONT_ANIMATION_STEPS) {
                typeface
            }
        return FlexClockController(
            FlexClockContext(
                typefaceCache,
                ClockContextImpl(
                    ctx,
                    resources,
                    clockSettings,
                    buffers.infraMessageBuffer,
                    vibrator,
                    timeKeeperFactory(),
                    ctx.mainExecutor,
                    bgExecutor,
                    isAnimationEnabled = true,
                ),
            ),
            buffers,
            customClockId = customStyle?.clockId ?: DEFAULT_CLOCK_ID,
            customName = customStyle?.let { resources.getString(it.nameRes) },
            customDescription = customStyle?.let { resources.getString(it.descRes) },
        )
    }

    override fun getClockPickerConfig(settings: ClockSettings): ClockPickerConfig {
        val targetId = settings.clockId ?: DEFAULT_CLOCK_ID
        if (targetId == ZEROONE_LOCK_STUDIO_CLOCK_ID) {
            return ClockPickerConfig(
                id = ZEROONE_LOCK_STUDIO_CLOCK_ID,
                name = resources.getString(R.string.clock_zeroone_lock_studio_name),
                description = resources.getString(R.string.clock_zeroone_lock_studio_description),
                thumbnail = resources.getDrawable(R.drawable.clock_default_thumbnail, null),
                isReactiveToTone = true,
                axes = emptyList(),
                presetConfig = null,
            )
        }
        val customStyle = ZEROONE_CLOCK_STYLES.firstOrNull { it.clockId == targetId }
        if (customStyle != null) {
            return ClockPickerConfig(
                id = customStyle.clockId,
                name = resources.getString(customStyle.nameRes),
                description = resources.getString(customStyle.descRes),
                thumbnail = resources.getDrawable(R.drawable.clock_default_thumbnail, null),
                isReactiveToTone = true,
                axes = emptyList(),
                presetConfig = null,
            )
        }
        if (targetId != DEFAULT_CLOCK_ID && targetId != FLEX_CLOCK_ID) {
            throw IllegalArgumentException("${settings.clockId} is unsupported by $TAG")
        }

        val fontAxes = getDefaultAxes(settings).merge(settings.axes)
        return ClockPickerConfig(
            targetId,
            resources.getString(R.string.clock_default_name),
            resources.getString(R.string.clock_default_description),
            resources.getDrawable(R.drawable.clock_default_thumbnail, null),
            isReactiveToTone = true,
            axes = fontAxes,
            presetConfig =
                AxisPresetConfig(
                        listOf(
                            buildPresetGroup(resources, isRound = true),
                            buildPresetGroup(resources, isRound = false),
                        )
                    )
                    .let { cfg -> cfg.copy(current = cfg.findStyle(ClockAxisStyle(fontAxes))) },
        )
    }

    companion object {
        // 750ms @ 120hz -> 90 frames of animation
        // In practice, 30 looks good enough and limits our memory usage
        const val NUM_CLOCK_FONT_ANIMATION_STEPS = 30

        val FLEX_TYPEFACE: Typeface by lazy {
            // TODO(b/364680873): Move constant to config_clockFontFamily when shipping
            Typeface.create("google-sans-flex-clock", Typeface.NORMAL)
        }

        private val ZEROONE_CLOCK_STYLES =
            listOf(
                ZeroOneClockStyle(
                    clockId = ZEROONE_CLOCK_SF_PRO_ID,
                    nameRes = R.string.clock_zeroone_sf_pro_name,
                    descRes = R.string.clock_zeroone_sf_pro_description,
                    fontFilePath = "/product/fonts/SanFranciscoDisplayPro.ttf",
                    fallbackFamily = "sans-serif",
                    fallbackStyle = Typeface.BOLD,
                ),
                ZeroOneClockStyle(
                    clockId = ZEROONE_CLOCK_EDITORIAL_ID,
                    nameRes = R.string.clock_zeroone_editorial_name,
                    descRes = R.string.clock_zeroone_editorial_description,
                    fontFilePath = null,
                    fallbackFamily = "serif",
                    fallbackStyle = Typeface.BOLD,
                ),
                ZeroOneClockStyle(
                    clockId = ZEROONE_CLOCK_CONDENSED_ID,
                    nameRes = R.string.clock_zeroone_condensed_name,
                    descRes = R.string.clock_zeroone_condensed_description,
                    fontFilePath = "/product/fonts/RobotoCondensed-Bold.ttf",
                    fallbackFamily = "sans-serif-condensed",
                    fallbackStyle = Typeface.BOLD,
                ),
                ZeroOneClockStyle(
                    clockId = ZEROONE_CLOCK_MONO_ID,
                    nameRes = R.string.clock_zeroone_mono_name,
                    descRes = R.string.clock_zeroone_mono_description,
                    fontFilePath = "/product/fonts/JetBrainsMono-Bold.ttf",
                    fallbackFamily = "monospace",
                    fallbackStyle = Typeface.BOLD,
                ),
                ZeroOneClockStyle(
                    clockId = ZEROONE_CLOCK_GEOMETRIC_ID,
                    nameRes = R.string.clock_zeroone_geometric_name,
                    descRes = R.string.clock_zeroone_geometric_description,
                    fontFilePath = "/product/fonts/MADE_Evolve_Sans_Bold.ttf",
                    fallbackFamily = "sans-serif-medium",
                    fallbackStyle = Typeface.BOLD,
                ),
                ZeroOneClockStyle(
                    clockId = ZEROONE_CLOCK_CYBER_ID,
                    nameRes = R.string.clock_zeroone_cyber_name,
                    descRes = R.string.clock_zeroone_cyber_description,
                    fontFilePath = "/product/fonts/Play-Bold.ttf",
                    fallbackFamily = "sans-serif",
                    fallbackStyle = Typeface.BOLD,
                ),
            )

        private val customTypefaceCache = mutableMapOf<String, Typeface>()

        private fun resolveCustomTypeface(style: ZeroOneClockStyle): Typeface {
            synchronized(customTypefaceCache) {
                customTypefaceCache[style.clockId]?.let { return it }
                val loaded =
                    style.fontFilePath
                        ?.let { path ->
                            val file = File(path)
                            if (file.isFile && file.canRead()) {
                                runCatching { Typeface.createFromFile(file) }.getOrNull()
                            } else {
                                null
                            }
                        }
                        ?: Typeface.create(style.fallbackFamily, style.fallbackStyle)
                customTypefaceCache[style.clockId] = loaded
                return loaded
            }
        }
    }
}
