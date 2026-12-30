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
package com.android.systemui.statusbar.quickactions.island.ui.compose

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.android.systemui.axdynamicbar.shared.IslandActions
import com.android.systemui.axdynamicbar.shared.IslandTone
import com.android.systemui.axdynamicbar.ui.compose.IslandActivity
import com.android.systemui.axdynamicbar.ui.compose.IslandButton
import com.android.systemui.axdynamicbar.ui.compose.IslandButtonRole
import com.android.systemui.axdynamicbar.ui.compose.IslandExtra
import com.android.systemui.axdynamicbar.ui.compose.IslandLead
import com.android.systemui.axdynamicbar.ui.compose.islandActivityFor
import com.android.systemui.axdynamicbar.ui.compose.openButton
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.res.R
import com.android.systemui.statusbar.quickactions.island.alarm.shared.model.AlarmPopupModel
import com.android.systemui.statusbar.quickactions.island.flashlight.shared.model.FlashlightPopupModel
import com.android.systemui.statusbar.quickactions.island.livescore.shared.model.LiveScoreChipModel
import com.android.systemui.statusbar.quickactions.island.media.shared.model.MediaControlChipModel
import com.android.systemui.statusbar.quickactions.island.screenrecord.shared.model.ScreenRecordPopupModel
import com.android.systemui.statusbar.quickactions.island.shared.model.PopupActionModel
import com.android.systemui.statusbar.quickactions.island.stopwatch.shared.model.StopwatchPopupModel
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupChipModel
import com.android.systemui.statusbar.quickactions.island.ui.model.PopupContentModel
import kotlinx.coroutines.delay

/** What [chip] shows, for its pill, its bubble, its quick buttons and its card. */
@Composable
internal fun islandActivityForChip(
    chip: PopupChipModel.Shown,
    actions: IslandActions,
): IslandActivity =
    when (val content = chip.popupContent) {
        is PopupContentModel.Media -> musicActivity(content.model)
        is PopupContentModel.ScreenRecord -> screenRecordActivity(content.model, chip.hidePopup)
        is PopupContentModel.LiveScore -> scoreActivity(content.model, chip)
        is PopupContentModel.Flashlight -> flashlightActivity(content.model, chip.hidePopup)
        is PopupContentModel.Stopwatch -> stopwatchActivity(content.model, chip.hidePopup)
        is PopupContentModel.Alarm -> alarmActivity(content.model, chip.hidePopup)
        is PopupContentModel.PromotedOngoing -> islandActivityFor(content.event, actions)
        is PopupContentModel.OngoingCall ->
            islandActivityFor(content.event, actions, content.other)
        is PopupContentModel.Event -> islandActivityFor(content.event, actions)
        PopupContentModel.None -> null
    }
        ?: IslandActivity(
            tone = IslandTone.INFO,
            symbol = Icons.Filled.Notifications,
            value = chip.chipText.orEmpty(),
            title = chip.chipText.orEmpty(),
        )

@Composable
private fun musicActivity(model: MediaControlChipModel): IslandActivity {
    val name = model.songName?.toString().orEmpty()
    return IslandActivity(
        tone = IslandTone.WARM,
        symbol = Icons.Filled.MusicNote,
        picture = (model.artworkIcon as? Icon.Loaded)?.drawable,
        isPlaying = model.isPlaying,
        app = model.appName.orEmpty(),
        title = name,
        sub = model.artistName?.toString().orEmpty(),
        buttons =
            listOf(
                IslandButton(
                    stringResource(R.string.controls_media_button_prev),
                    Icons.Filled.SkipPrevious,
                    hasLabel = false,
                ) {
                    model.previousAction?.action?.run()
                },
                IslandButton(
                    stringResource(
                        if (model.isPlaying) R.string.controls_media_button_pause
                        else R.string.controls_media_button_play
                    ),
                    if (model.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    IslandButtonRole.MAIN,
                    hasLabel = false,
                ) {
                    model.playOrPause?.action?.run()
                },
                IslandButton(
                    stringResource(R.string.controls_media_button_next),
                    Icons.Filled.SkipNext,
                    hasLabel = false,
                ) {
                    model.nextAction?.action?.run()
                },
            ),
        onOpen = model.openApp,
    )
}

@Composable
private fun screenRecordActivity(
    model: ScreenRecordPopupModel,
    close: () -> Unit,
): IslandActivity {
    val stopLabel = stringResource(R.string.screenrecord_stop_label)
    val time: String
    val buttons: List<IslandButton>
    when (model) {
        is ScreenRecordPopupModel.Starting -> {
            time = model.secondsUntilStarted.toString()
            buttons = emptyList()
        }
        is ScreenRecordPopupModel.Recording -> {
            time = rememberElapsedDurationText(model.startElapsedRealtimeMs)
            buttons =
                listOf(
                    IslandButton(stopLabel, Icons.Filled.Stop, IslandButtonRole.MAIN) {
                        model.stopRecording()
                        close()
                    }
                )
        }
    }
    return IslandActivity(
        tone = IslandTone.ALERT,
        symbol = Icons.Filled.Videocam,
        lobes = 6,
        value = time,
        app = stringResource(R.string.screenrecord_title),
        side = stringResource(R.string.ax_dynamic_bar_recording),
        title = time,
        lead = IslandLead.Symbol(Icons.Filled.Videocam),
        buttons = buttons,
    )
}

@Composable
private fun scoreActivity(model: LiveScoreChipModel, chip: PopupChipModel.Shown): IslandActivity {
    val open = model.onOpen?.closingWith(chip.hidePopup)
    return IslandActivity(
        tone = IslandTone.CALL,
        symbol = Icons.Filled.EmojiEvents,
        picture = (model.icon as? Icon.Loaded)?.drawable,
        value = model.score,
        app = model.appName,
        side = model.subtitle.orEmpty(),
        title = model.score,
        sub = model.title.orEmpty(),
        lead =
            (model.icon as? Icon.Loaded)?.drawable?.let { IslandLead.Picture(it) }
                ?: IslandLead.Symbol(Icons.Filled.EmojiEvents),
        buttons =
            listOfNotNull(
                IslandButton(
                    stringResource(R.string.notification_inline_dismiss),
                    onClick = chip.hide,
                ),
                openButton(open),
            ),
        onOpen = open,
    )
}

@Composable
private fun flashlightActivity(model: FlashlightPopupModel, close: () -> Unit): IslandActivity {
    val on = stringResource(R.string.switch_bar_on)
    val percent = model.strengthPercent?.let { "$it%" }
    val level = model.level
    val maxLevel = model.maxLevel
    val slider =
        if (percent != null && level != null && maxLevel != null) {
            IslandExtra.Slider(level, maxLevel, model.setLevelTemporary, model.setLevel)
        } else {
            null
        }
    return IslandActivity(
        tone = IslandTone.WARM,
        symbol = Icons.Filled.FlashlightOn,
        value = percent ?: on,
        app = stringResource(R.string.quick_settings_flashlight_label),
        side = if (percent != null) on else "",
        title = percent ?: on,
        sub = if (slider != null) stringResource(R.string.zeroone_island_slide_to_dim) else "",
        lead = IslandLead.Symbol(Icons.Filled.FlashlightOn),
        extra = slider,
        buttons =
            listOf(
                IslandButton(
                    stringResource(R.string.inline_turn_off_notifications),
                    Icons.Filled.PowerSettingsNew,
                    IslandButtonRole.MAIN,
                ) {
                    model.turnOff()
                    close()
                }
            ),
    )
}

@Composable
private fun stopwatchActivity(model: StopwatchPopupModel, close: () -> Unit): IslandActivity {
    val time = model.elapsedTimeText ?: rememberElapsedDurationText(model.baseElapsedRealtimeMs)
    return IslandActivity(
        tone = IslandTone.WARM,
        symbol = Icons.Filled.Timer,
        lobes = 10,
        isWarm = true,
        value = time,
        app = model.title,
        side =
            if (model.isRunning) ""
            else stringResource(R.string.quick_settings_work_mode_paused_state),
        title = time,
        sub = model.subtitle?.takeIf { it != time }.orEmpty(),
        lead = IslandLead.Symbol(Icons.Filled.Timer),
        buttons = model.actions.map { it.toButton() },
        onOpen = model.onOpen?.closingWith(close),
    )
}

@Composable
private fun alarmActivity(model: AlarmPopupModel, close: () -> Unit): IslandActivity {
    val isRinging = model.triggerTimeMs <= 0L
    val open = model.onOpen?.closingWith(close)
    return IslandActivity(
        tone = IslandTone.WARM,
        symbol = Icons.Filled.Alarm,
        lobes = 10,
        value = model.chipTimeText,
        app = model.title,
        side = if (isRinging) "" else model.dayText,
        title = model.fullTimeText,
        sub =
            if (isRinging) model.dayText.takeIf { it != model.title }.orEmpty()
            else rememberAlarmCountdownText(model.triggerTimeMs).orEmpty(),
        lead = IslandLead.Symbol(Icons.Filled.Alarm),
        buttons =
            if (isRinging) {
                model.actions.map { action ->
                    action
                        .toButton()
                        .copy(
                            icon =
                                if (action.emphasized) Icons.Filled.Stop else Icons.Filled.Snooze
                        )
                }
            } else {
                listOfNotNull(openButton(open))
            },
        onOpen = open,
    )
}

private fun PopupActionModel.toButton() =
    IslandButton(
        label = label,
        role = if (emphasized) IslandButtonRole.MAIN else IslandButtonRole.NORMAL,
        onClick = onClick,
    )

private fun (() -> Unit).closingWith(close: () -> Unit): () -> Unit = {
    this()
    close()
}

/**
 * The time left until the alarm as short text such as `in 7h 5m`, kept current twice a minute. Null
 * when there is no upcoming alarm to count down to.
 */
@Composable
private fun rememberAlarmCountdownText(triggerTimeMs: Long): String? {
    val context = LocalContext.current
    val now by
        produceState(System.currentTimeMillis(), triggerTimeMs) {
            while (true) {
                delay(ALARM_COUNTDOWN_TICK_MS)
                value = System.currentTimeMillis()
            }
        }
    return alarmCountdownText(context, ((triggerTimeMs - now + 59_999L) / 60_000L).toInt())
}

private fun alarmCountdownText(context: Context, minutes: Int): String? {
    val hours = minutes / 60
    return when {
        minutes <= 0 -> null
        minutes < 60 -> context.getString(R.string.dynamic_island_alarm_in_minutes, minutes)
        minutes < 24 * 60 && minutes % 60 == 0 ->
            context.getString(R.string.dynamic_island_alarm_in_hours, hours)
        minutes < 24 * 60 ->
            context.getString(R.string.dynamic_island_alarm_in_hours_minutes, hours, minutes % 60)
        else -> context.getString(R.string.dynamic_island_alarm_in_days, minutes / (24 * 60))
    }
}

private const val ALARM_COUNTDOWN_TICK_MS = 30_000L
