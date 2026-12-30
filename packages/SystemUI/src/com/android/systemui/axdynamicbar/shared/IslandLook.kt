/*
 * Copyright (C) 2026 ZeroOne-OS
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

package com.android.systemui.axdynamicbar.shared

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * How the Dynamic Island is drawn, stored in Secure [KEY]. The look is the shape and the layout; the
 * [DynamicIslandTheme]s are the colors and the material of [TONAL]. [INK] is always black.
 */
internal enum class IslandLook(val id: Int) {
    TONAL(0),
    INK(1);

    companion object {
        const val KEY = "zeroone_island_look"

        fun fromId(id: Int): IslandLook = entries.firstOrNull { it.id == id } ?: TONAL

        /** The theme that draws [look] when [themeId] is the one chosen for Tonal. */
        fun themeFor(look: IslandLook, themeId: Int): DynamicIslandTheme =
            if (look == INK) DynamicIslandTheme.INK
            else DynamicIslandTheme.fromId(themeId).takeIf { it != DynamicIslandTheme.INK }
                ?: DynamicIslandTheme.OBSIDIAN
    }
}

/** What an activity is about. Ink shows it as the color of the icon, Tonal only sets [ALERT] apart. */
internal enum class IslandTone(val ink: Color) {
    /** Calls, charging and scores. */
    CALL(Color(0xFF5FE08A)),
    /** Music, timers, alarms, the flashlight and food. */
    WARM(Color(0xFFFFB74D)),
    /** Downloads, directions, rides, codes and devices. */
    INFO(Color(0xFF7CC4FF)),
    /** Recordings, a muted microphone and a battery that runs low. */
    ALERT(Color(0xFFFF7A70)),
}

/** Every color of one activity, for its pill, its bubble and its card. */
@Immutable
internal data class IslandLookColors(
    val ink: Boolean,
    val text: Color,
    val secondary: Color,
    /** Fills the badge, the progress and the main button. */
    val accent: Color,
    val onAccent: Color,
    val track: Color,
    val button: Color,
    val onButton: Color,
    val end: Color,
    val onEnd: Color,
    val answer: Color,
    val onAnswer: Color,
    val letter: Color,
    val onLetter: Color,
    val strip: Color,
    val onStrip: Color,
    val pill: Color,
    val onPill: Color,
    val pillBorder: Color,
    val badge: Color,
    val onBadge: Color,
    val bubble: Color,
    val onBubble: Color,
)

private val InkAnswer = Color(0xFF5FE08A)
private val InkEnd = Color(0xFFFF7A70)
private val InkButton = Color(0xFFE8EEF0)
private val InkSecondary = Color(0xFFA9B5B9)
private val InkTrack = Color(0xFF2B3134)
private val InkLetter = Color(0xFF262D30)

private val AnswerOnLight = Color(0xFF1B6B3A)
private val AnswerOnDark = Color(0xFF8BDB9F)
private val OnAnswerOnDark = Color(0xFF00391A)

/**
 * The colors of an activity with this [tone] in [theme]. With [warm] the pill takes the tertiary
 * color, which keeps a countdown apart from everything else at a glance.
 */
@Composable
internal fun islandLookColors(
    tone: IslandTone,
    warm: Boolean = false,
    theme: DynamicIslandTheme = LocalIslandTheme.current,
): IslandLookColors {
    if (theme == DynamicIslandTheme.INK) return inkColors(tone)
    val scheme = MaterialTheme.colorScheme
    val palette = currentIslandPalette(theme)
    val alert = tone == IslandTone.ALERT
    // The other themes have a fixed ground that need not follow the light or dark mode.
    val darkCard = palette.onCard.luminance() > 0.5f
    val sameGround = darkCard == (scheme.surface.luminance() < 0.5f)
    val main = if (sameGround) scheme.primary else scheme.inversePrimary
    val onMain = if (sameGround) scheme.onPrimary else chipContentColorOn(main)
    val end =
        when {
            sameGround -> scheme.error
            darkCard -> Color(0xFFFFB4AB)
            else -> Color(0xFFBA1A1A)
        }
    val onEnd =
        when {
            sameGround -> scheme.onError
            darkCard -> Color(0xFF690005)
            else -> Color.White
        }
    val materialYou = theme == DynamicIslandTheme.MATERIAL_YOU
    val button = if (materialYou) scheme.secondaryContainer else palette.pillBg
    val onButton = if (materialYou) scheme.onSecondaryContainer else palette.onCard
    val pill =
        when {
            !materialYou -> palette.bg
            warm -> scheme.tertiaryContainer
            else -> scheme.primaryContainer
        }
    val onPill =
        when {
            !materialYou -> palette.onCard
            warm -> scheme.onTertiaryContainer
            else -> scheme.onPrimaryContainer
        }
    return IslandLookColors(
        ink = false,
        text = palette.onCard,
        secondary = palette.secondary,
        accent = if (alert) end else main,
        onAccent = if (alert) onEnd else onMain,
        track = button,
        button = button,
        onButton = onButton,
        end = end,
        onEnd = onEnd,
        answer = if (darkCard) AnswerOnDark else AnswerOnLight,
        onAnswer = if (darkCard) OnAnswerOnDark else Color.White,
        letter = scheme.tertiaryContainer,
        onLetter = scheme.onTertiaryContainer,
        strip = button,
        onStrip = onButton,
        pill = pill,
        onPill = onPill,
        pillBorder =
            when {
                !palette.hasBorder -> Color.Transparent
                palette.accentBorder -> main.copy(alpha = 0.72f)
                else -> palette.border
            },
        badge =
            when {
                alert -> end
                materialYou && warm -> onPill
                else -> main
            },
        onBadge =
            when {
                alert -> onEnd
                materialYou && warm -> pill
                else -> onMain
            },
        bubble = if (materialYou) scheme.tertiaryContainer else palette.bg,
        onBubble = if (materialYou) scheme.onTertiaryContainer else palette.onCard,
    )
}

private fun inkColors(tone: IslandTone): IslandLookColors =
    IslandLookColors(
        ink = true,
        text = Color.White,
        secondary = InkSecondary,
        accent = tone.ink,
        onAccent = Color.Black,
        track = InkTrack,
        button = Color.Transparent,
        onButton = InkButton,
        end = Color.Transparent,
        onEnd = InkEnd,
        answer = Color.Transparent,
        onAnswer = InkAnswer,
        letter = InkLetter,
        onLetter = Color.White,
        strip = Color.Transparent,
        onStrip = InkAnswer,
        pill = Color.Black,
        onPill = Color.White,
        pillBorder = Color.Transparent,
        badge = Color.Transparent,
        onBadge = tone.ink,
        bubble = Color.Black,
        onBubble = tone.ink,
    )

/** A circle with [lobes] soft bumps, the badge of the Tonal look. */
@Immutable
internal data class LobedShape(private val lobes: Int) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val path = Path()
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        for (step in 0 until STEPS) {
            val angle = 2.0 * PI * step / STEPS
            // Between 86 % and 100 % of the way to the edge.
            val reach = 0.93f + 0.07f * cos(lobes * angle).toFloat()
            // Starts on a lobe at the top, so the shape looks the same on both sides.
            val x = centerX + centerX * reach * sin(angle).toFloat()
            val y = centerY - centerY * reach * cos(angle).toFloat()
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }

    private companion object {
        const val STEPS = 120
    }
}
