package com.android.systemui.axdynamicbar.ui.compose

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.shared.IslandActions
import com.android.systemui.axdynamicbar.shared.ObsidianAccent
import com.android.systemui.axdynamicbar.shared.ObsidianAmber
import com.android.systemui.axdynamicbar.shared.ObsidianEmerald
import com.android.systemui.axdynamicbar.shared.ObsidianOnAccent
import com.android.systemui.axdynamicbar.shared.ObsidianOnCard
import com.android.systemui.axdynamicbar.shared.ObsidianPillBg
import com.android.systemui.axdynamicbar.shared.ObsidianSecondary
import com.android.systemui.axdynamicbar.shared.ObsidianSky
import com.android.systemui.axdynamicbar.shared.ShapeChip
import com.android.systemui.axdynamicbar.shared.sendWithBal
import com.android.systemui.axdynamicbar.shared.toScaledBitmap

@Composable
internal fun TripExpanded(
    event: IslandEvent.Trip,
    interactor: IslandActions,
) {
    val context = LocalContext.current
    val accent = when (event.type) {
        IslandEvent.TripType.RIDE -> ObsidianEmerald
        IslandEvent.TripType.FOOD -> ObsidianAmber
        IslandEvent.TripType.PACKAGE -> ObsidianSky
    }
    val typeIcon = when (event.type) {
        IslandEvent.TripType.RIDE -> Icons.Filled.DirectionsCar
        IslandEvent.TripType.FOOD -> Icons.Filled.Fastfood
        IslandEvent.TripType.PACKAGE -> Icons.Filled.LocalShipping
    }
    val stages = when (event.type) {
        IslandEvent.TripType.RIDE -> listOf("Finding", "Arriving", "On trip", "Arrived")
        IslandEvent.TripType.FOOD -> listOf("Confirmed", "Preparing", "On the way", "Delivered")
        IslandEvent.TripType.PACKAGE -> listOf("Ordered", "Shipped", "Delivering", "Delivered")
    }
    val currentStage = event.stage.coerceIn(0, 3)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                event.sbn.notification?.contentIntent?.sendWithBal(context)
                interactor.collapseIsland()
            },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                if (event.appIcon != null) {
                    Image(
                        bitmap = event.appIcon.toScaledBitmap(28.dp),
                        contentDescription = null,
                        modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(typeIcon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = event.title,
                    color = ObsidianOnCard,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = event.text.ifBlank { "${event.appName} · ${stages[currentStage]}" }
                Text(
                    text = subtitle,
                    color = ObsidianSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!event.eta.isNullOrBlank()) {
                Surface(
                    shape = ShapeChip,
                    color = accent.copy(alpha = 0.20f),
                ) {
                    Text(
                        text = event.eta,
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }

        // 4-stage route progress stepper
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (i in 0..3) {
                    val active = i <= currentStage
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(ShapeChip)
                            .background(if (active) accent else ObsidianPillBg),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                stages.forEachIndexed { idx, label ->
                    Text(
                        text = label,
                        color = if (idx == currentStage) accent else ObsidianSecondary.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = if (idx == currentStage) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        // Driver / Plate chips when parsed
        if (!event.driver.isNullOrBlank() || !event.plate.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!event.driver.isNullOrBlank()) {
                    Surface(shape = ShapeChip, color = ObsidianPillBg) {
                        Text(
                            text = event.driver,
                            color = ObsidianOnCard,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                if (!event.plate.isNullOrBlank()) {
                    Surface(shape = ShapeChip, color = accent.copy(alpha = 0.16f)) {
                        Text(
                            text = event.plate,
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun OtpExpanded(
    event: IslandEvent.Otp,
    interactor: IslandActions,
) {
    val context = LocalContext.current
    var copied by remember(event.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianAccent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Password,
                    contentDescription = null,
                    tint = ObsidianAccent,
                    modifier = Modifier.size(21.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.code,
                    color = ObsidianOnCard,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp,
                    maxLines = 1,
                )
                Text(
                    text = "${event.sender} · ${event.appName}".trim(' ', '·'),
                    color = ObsidianSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                onClick = {
                    interactor.copySensitiveToClipboard(event.code)
                    copied = true
                    Toast.makeText(context, "Copied OTP: ${event.code}", Toast.LENGTH_SHORT).show()
                    interactor.dismissEvent(event)
                    interactor.collapseIsland()
                },
                shape = ShapeChip,
                color = ObsidianAccent,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = null,
                        tint = ObsidianOnAccent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (copied) "Copied" else "Copy",
                        color = ObsidianOnAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PrivacyExpanded(
    event: IslandEvent.Privacy,
    interactor: IslandActions,
) {
    val activeSensors = buildList {
        if (event.camera) add("Camera")
        if (event.mic) add("Microphone")
    }.joinToString(" & ")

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
                    text = "$activeSensors active",
                    color = ObsidianOnCard,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    text = if (event.apps.isEmpty()) "Sensor in use" else "${event.apps.size} active app(s)",
                    color = ObsidianSecondary,
                    fontSize = 12.sp,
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
                            contentDescription = "Camera",
                            tint = ObsidianEmerald,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (app.usesMic) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = "Microphone",
                            tint = ObsidianEmerald,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
