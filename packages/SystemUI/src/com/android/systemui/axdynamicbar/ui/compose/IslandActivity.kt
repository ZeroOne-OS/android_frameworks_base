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
package com.android.systemui.axdynamicbar.ui.compose

import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.android.systemui.axdynamicbar.shared.IslandTone

/** How much a button of an activity stands out. */
internal enum class IslandButtonRole {
    NORMAL,
    /** The one thing most people want to do here. */
    MAIN,
    /** Ends something for good, such as a call. */
    END,
    ANSWER,
}

@Immutable
internal data class IslandButton(
    val label: String,
    val icon: ImageVector? = null,
    val role: IslandButtonRole = IslandButtonRole.NORMAL,
    /** For a button that turns something on and off. */
    val isOn: Boolean = false,
    /** False for a button that everyone knows by its icon, such as play. */
    val hasLabel: Boolean = true,
    val onClick: () -> Unit,
)

/** The large mark beside the title of a card. */
internal sealed interface IslandLead {
    data class Symbol(val icon: ImageVector) : IslandLead

    data class Picture(val image: Drawable) : IslandLead

    data class Letter(val text: String) : IslandLead
}

/** What a card shows between its title and its buttons. */
internal sealed interface IslandExtra {
    /** [done] of [total] stages are behind. */
    data class Steps(val done: Int, val total: Int) : IslandExtra

    data class Meters(val items: List<Meter>) : IslandExtra

    data class Meter(val label: String, val percent: Int)

    data class Slider(
        val level: Int,
        val maxLevel: Int,
        val onChange: (Int) -> Unit,
        val onDone: (Int) -> Unit,
    ) : IslandExtra

    /** The moving bars of a recording. */
    data class Sound(val isLive: Boolean) : IslandExtra

    data class Content(val content: @Composable () -> Unit) : IslandExtra
}

/** Something else that goes on beside the activity, such as a call on hold. */
@Immutable
internal data class IslandStrip(val name: String, val side: String, val onClick: (() -> Unit)? = null)

/**
 * Everything the island shows about one activity. The looks draw the same activity in their own way:
 * as the pill, as the bubble beside it, as the row of quick buttons, and as the card.
 */
@Immutable
internal data class IslandActivity(
    val tone: IslandTone,
    /** Stands for the activity in the pill and the bubble. */
    val symbol: ImageVector,
    /** The number of bumps of the badge around the symbol. */
    val lobes: Int = 8,
    /** Gives the pill the color of a countdown. */
    val isWarm: Boolean = false,
    /** Takes the place of the symbol in the pill, such as album art. */
    val picture: Drawable? = null,
    /** The one thing worth reading in the pill. */
    val value: String = "",
    /** Moving bars in place of [value]; null for anything that is not music. */
    val isPlaying: Boolean? = null,
    val app: String = "",
    /** The end of the top row. */
    val side: String = "",
    val title: String = "",
    val isLongTitle: Boolean = false,
    val sub: String = "",
    val lead: IslandLead? = null,
    val progress: Float? = null,
    val extra: IslandExtra? = null,
    val strip: IslandStrip? = null,
    val buttons: List<IslandButton> = emptyList(),
    /** False when [extra] already has the buttons, which then only show in the quick row. */
    val hasButtonsInCard: Boolean = true,
    val onOpen: (() -> Unit)? = null,
)
