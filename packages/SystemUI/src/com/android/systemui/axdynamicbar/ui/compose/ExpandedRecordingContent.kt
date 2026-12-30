package com.android.systemui.axdynamicbar.ui.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.model.RecordingState
import com.android.systemui.res.R
import com.android.systemui.axdynamicbar.shared.*
import kotlinx.coroutines.delay

@Composable
internal fun RowScope.CompactAudioRecordingRow(event: IslandEvent.AudioRecording) {
    val style = eventStyleFor(event)
    var elapsedMs by remember(event.startTimeMs, event.pausedDurationMs) {
        mutableLongStateOf(
            (System.currentTimeMillis() - event.startTimeMs - event.pausedDurationMs).coerceAtLeast(0L)
        )
    }
    LaunchedEffect(event.startTimeMs, event.state, event.pausedDurationMs) {
        if (event.state == RecordingState.RECORDING) {
            while (true) {
                delay(1000)
                elapsedMs =
                    (System.currentTimeMillis() - event.startTimeMs - event.pausedDurationMs)
                        .coerceAtLeast(0L)
            }
        }
    }
    Box(
        modifier =
            Modifier.size(SizeCompactIcon).clip(ShapeCompact).background(style.accent.copy(alpha = AlphaIconBg)),
        contentAlignment = Alignment.Center,
    ) {
        when (event.state) {
            RecordingState.RECORDING -> PulsingDot(color = style.accent, size = 10.dp, durationMs = 550, minAlpha = AlphaTrack)
            RecordingState.PAUSED ->
                style.icon?.let { Icon(it, null, tint = style.accent, modifier = Modifier.size(16.dp)) }
            RecordingState.SAVED ->
                style.icon?.let { Icon(it, null, tint = style.accent, modifier = Modifier.size(16.dp)) }
        }
    }
    Spacer(Modifier.width(SpaceLg))
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpaceXxs)) {
        Text(
            when (event.state) {
                RecordingState.RECORDING -> stringResource(R.string.ax_dynamic_bar_recording)
                RecordingState.PAUSED -> stringResource(R.string.ax_dynamic_bar_paused)
                RecordingState.SAVED -> stringResource(R.string.ax_dynamic_bar_saved)
            },
            color = OnCardText,
            style = MaterialTheme.typography.bodySmall,
        )
        when (event.state) {
            RecordingState.RECORDING, RecordingState.PAUSED ->
                Text(formatElapsedTime(elapsedMs), color = SubtleGray, style = MaterialTheme.typography.labelSmall)
            RecordingState.SAVED -> if (event.appName.isNotEmpty()) {
                Text(
                    event.appName,
                    color = SubtleGray,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
