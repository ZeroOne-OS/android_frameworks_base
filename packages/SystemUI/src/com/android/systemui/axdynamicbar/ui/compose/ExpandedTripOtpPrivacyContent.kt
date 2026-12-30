package com.android.systemui.axdynamicbar.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.shared.IslandActions
import com.android.systemui.axdynamicbar.shared.ObsidianEmerald
import com.android.systemui.axdynamicbar.shared.ObsidianOnCard
import com.android.systemui.axdynamicbar.shared.ObsidianPillBg
import com.android.systemui.res.R

/** What is in use, as a title: "Camera, microphone". */
@Composable
internal fun privacySensors(camera: Boolean, mic: Boolean): String =
    listOfNotNull(
            if (camera) stringResource(R.string.privacy_type_camera) else null,
            if (mic) stringResource(R.string.privacy_type_microphone) else null,
        )
        .joinToString()
        .replaceFirstChar { it.titlecase() }

@Composable
internal fun PrivacyExpanded(
    event: IslandEvent.Privacy,
    interactor: IslandActions,
) {
    val activeSensors = privacySensors(event.camera, event.mic)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ObsidianEmerald.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when {
                        event.camera -> Icons.Filled.Videocam
                        event.mic -> Icons.Filled.Mic
                        else -> Icons.Filled.Security
                    },
                    contentDescription = null,
                    tint = ObsidianEmerald,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeSensors,
                    color = ObsidianOnCard,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(ObsidianEmerald),
            )
        }

        event.apps.take(4).forEach { app ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianPillBg,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = app.label,
                        color = ObsidianOnCard,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (app.usesCamera) {
                        Icon(
                            imageVector = Icons.Filled.Videocam,
                            contentDescription = privacySensors(camera = true, mic = false),
                            tint = ObsidianEmerald,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (app.usesMic) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = privacySensors(camera = false, mic = true),
                            tint = ObsidianEmerald,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
