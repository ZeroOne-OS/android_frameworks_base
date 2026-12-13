package com.android.systemui.axdynamicbar.ui.compose

import android.media.AudioManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.axdynamicbar.shared.IslandActions
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.shared.*
import com.android.systemui.res.R

@Composable
internal fun ChargingExpanded(event: IslandEvent.Charging) {
    if (LocalObsidianIsland.current) {
        val emerald = if (event.isPowerSave) ObsidianAmber else ObsidianEmerald
        val fraction = (event.level / 100f).coerceIn(0f, 1f)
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
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(emerald.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = emerald,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text =
                            if (event.isWireless) stringResource(R.string.ax_dynamic_bar_wireless_charging)
                            else stringResource(R.string.ax_dynamic_bar_charging),
                        color = ObsidianOnCard,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = buildString {
                        if (!event.timeRemaining.isNullOrEmpty()) {
                            append("${event.timeRemaining} ${stringResource(R.string.ax_dynamic_bar_until_full)}")
                        }
                        if (event.isPowerSave) {
                            if (isNotEmpty()) append(" · ")
                            append(stringResource(R.string.ax_dynamic_bar_battery_saver))
                        }
                    }
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            color = ObsidianSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = "${event.level}%",
                    color = emerald,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
            }

            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(ShapeChip)
                        .background(ObsidianPillBg),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(ShapeChip)
                            .background(
                                Brush.horizontalGradient(
                                    if (event.isPowerSave) {
                                        listOf(Color(0xFFF59E0B), ObsidianAmber)
                                    } else {
                                        listOf(Color(0xFF22C55E), Color(0xFF86EFAC))
                                    }
                                )
                            ),
                )
            }

            if (event.wattage > 0f || event.temperatureC > 0f || event.speedLabel.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (event.speedLabel.isNotEmpty()) {
                        Surface(
                            shape = ShapeChip,
                            color = emerald.copy(alpha = 0.16f),
                        ) {
                            Text(
                                text = event.speedLabel,
                                color = emerald,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (event.wattage > 0f) {
                        Surface(
                            shape = ShapeChip,
                            color = ObsidianPillBg,
                        ) {
                            Text(
                                text = String.format(java.util.Locale.US, "%.1f W", event.wattage),
                                color = ObsidianOnCard,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (event.temperatureC > 0f) {
                        val tempColor = if (event.temperatureC >= 40f) ObsidianAmber else ObsidianSecondary
                        Surface(
                            shape = ShapeChip,
                            color = ObsidianPillBg,
                        ) {
                            Text(
                                text = String.format(java.util.Locale.US, "%.1f°C", event.temperatureC),
                                color = tempColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
        return
    }

    ExpandedCardLayout(
        accentColor = GreenAccent,
        icon = {
            Icon(Icons.Filled.BatteryChargingFull, null, tint = GreenAccent, modifier = Modifier.size(30.dp))
        },
        title = {
            Text(
                if (event.isWireless) stringResource(R.string.ax_dynamic_bar_wireless_charging)
                else stringResource(R.string.ax_dynamic_bar_charging),
                color = OnCardText,
                style = MaterialTheme.typography.titleMedium,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SpaceMd),
            ) {
                StatusChip("${event.level}%", GreenAccent)
                if (event.isPowerSave) {
                    StatusChip(stringResource(R.string.ax_dynamic_bar_battery_saver), OrangeAccent)
                }
            }
        },
        trailing = if (!event.timeRemaining.isNullOrEmpty()) {
            {
                Text(
                    "${event.timeRemaining} ${stringResource(R.string.ax_dynamic_bar_until_full)}",
                    color = SubtleGray,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        } else null,
    )
}

@Composable
private fun ObsidianBudPill(
    label: String,
    level: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .clip(RoundedCornerShape(14.dp))
                .background(ObsidianPillBg)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            color = ObsidianSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Text(
            text = "$level%",
            color = color,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
    }
}

@Composable
internal fun BluetoothExpanded(event: IslandEvent.Bluetooth, interactor: IslandActions) {
    val artwork = event.deviceImage
    val earbuds =
        listOfNotNull(
            event.leftBatteryLevel?.let {
                BudBattery(
                    R.string.ax_dynamic_bar_left_earbud,
                    it,
                    mirror = false,
                    charging = event.leftCharging,
                )
            },
            event.rightBatteryLevel?.let {
                BudBattery(
                    R.string.ax_dynamic_bar_right_earbud,
                    it,
                    mirror = true,
                    charging = event.rightCharging,
                )
            },
        )
    val showSingleBattery = earbuds.isEmpty() && event.caseBatteryLevel == null
    if (LocalObsidianIsland.current) {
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
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(ObsidianAccent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    val image = artwork ?: event.deviceIcon
                    if (image != null) {
                        Image(
                            bitmap = image.toScaledBitmap(28.dp),
                            contentDescription =
                                event.deviceTypeLabel.ifEmpty {
                                    stringResource(R.string.ax_dynamic_bar_bluetooth_device)
                                },
                            modifier = Modifier.size(28.dp),
                        )
                    } else {
                        Icon(
                            Icons.Filled.Bluetooth,
                            contentDescription = null,
                            tint = Color(0xFF93C5FD),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = event.deviceName,
                        color = ObsidianOnCard,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = event.deviceTypeLabel.ifEmpty { stringResource(R.string.ax_dynamic_bar_connected) },
                        color = ObsidianSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showSingleBattery && event.batteryLevel >= 0) {
                    val battColor = if (event.batteryLevel > 20) ObsidianEmerald else ObsidianCrimson
                    Box(
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(ObsidianPillBg)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "${event.batteryLevel}%",
                            color = battColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }

            if (earbuds.isNotEmpty() || event.caseBatteryLevel != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    event.leftBatteryLevel?.let { lvl ->
                        ObsidianBudPill(
                            label = "L",
                            level = lvl,
                            color = if (lvl > 20) ObsidianEmerald else ObsidianCrimson,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    event.rightBatteryLevel?.let { lvl ->
                        ObsidianBudPill(
                            label = "R",
                            level = lvl,
                            color = if (lvl > 20) ObsidianEmerald else ObsidianCrimson,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    event.caseBatteryLevel?.let { lvl ->
                        ObsidianBudPill(
                            label = stringResource(R.string.ax_dynamic_bar_earbuds_case),
                            level = lvl,
                            color = if (lvl > 20) Color(0xFF93C5FD) else ObsidianCrimson,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        return
    }
    ExpandedCardLayout(
        accentColor = BlueAccent,
        iconSize = if (artwork != null) 56.dp else 44.dp,
        iconBackground = artwork == null,
        icon = {
            val image = artwork ?: event.deviceIcon
            if (image != null) {
                val size = if (artwork != null) 56.dp else 30.dp
                Image(
                    bitmap = image.toScaledBitmap(size),
                    contentDescription =
                        event.deviceTypeLabel.ifEmpty {
                            stringResource(R.string.ax_dynamic_bar_bluetooth_device)
                        },
                    modifier = Modifier.size(size),
                )
            } else {
                Icon(Icons.Filled.Bluetooth, null, tint = BlueAccent, modifier = Modifier.size(28.dp))
            }
        },
        title = {
            Text(
                event.deviceName,
                color = OnCardText,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SpaceMd),
            ) {
                StatusChip(
                    event.deviceTypeLabel.ifEmpty { stringResource(R.string.ax_dynamic_bar_connected) },
                    BlueAccent,
                )
                if (showSingleBattery && event.batteryLevel >= 0) {
                    val batteryColor = if (event.batteryLevel > 20) GreenAccent else RedAccent
                    StatusChip("${event.batteryLevel}%", batteryColor)
                }
            }
            event.caseBatteryLevel?.let { level ->
                Row(
                    modifier = Modifier.semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.dynamic_island_earbuds_case),
                        contentDescription = null,
                        tint = SubtleGray,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        stringResource(R.string.ax_dynamic_bar_earbuds_case),
                        color = SubtleGray,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                    if (event.caseCharging) ChargingBolt(GreenAccent, size = 12.dp)
                    Text(
                        "$level%",
                        color = if (level > 20) GreenAccent else RedAccent,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
        trailing = { PulsingDot(color = BlueAccent, size = SpaceMd) },
        actions = {
            if (earbuds.isNotEmpty()) BluetoothEarbudBatteries(earbuds)
            ActionChip(
                label = stringResource(R.string.ax_dynamic_bar_disconnect),
                icon = Icons.Filled.BluetoothDisabled,
                color = OnDestructiveText,
                bg = DestructiveBg,
                modifier = Modifier.fillMaxWidth(),
                onClick = { interactor.disconnectBluetooth(event.address) },
            )
        },
    )
}

private data class BudBattery(
    val labelRes: Int,
    val level: Int,
    val mirror: Boolean,
    val charging: Boolean,
)

@Composable
private fun ChargingBolt(tint: Color, size: Dp) {
    Icon(
        imageVector = Icons.Filled.Bolt,
        contentDescription = stringResource(R.string.ax_dynamic_bar_charging),
        tint = tint,
        modifier = Modifier.size(size),
    )
}

@Composable
private fun BluetoothEarbudBatteries(batteries: List<BudBattery>) {
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        batteries.forEach { battery ->
            Row(
                modifier =
                    Modifier.weight(1f)
                        .heightIn(min = 56.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BlueAccent.copy(alpha = 0.08f))
                        .semantics(mergeDescendants = true) {}
                        .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.dynamic_island_earbud),
                    contentDescription = null,
                    tint = OnCardText.copy(alpha = 0.85f),
                    modifier =
                        Modifier.size(24.dp).graphicsLayer { scaleX = if (battery.mirror) -1f else 1f },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(battery.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = SubtleGray,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (battery.charging) ChargingBolt(GreenAccent, size = 16.dp)
                        Text(
                            text = "${battery.level}%",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (battery.level > 20) GreenAccent else RedAccent,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HotspotExpanded(event: IslandEvent.Hotspot) {
    ExpandedCardLayout(
        accentColor = OrangeAccent,
        icon = { Icon(Icons.Filled.Wifi, null, tint = OrangeAccent, modifier = Modifier.size(SizeIconMd)) },
        title = {
            Text(stringResource(R.string.ax_dynamic_bar_hotspot_active), color = OnCardText, style = MaterialTheme.typography.titleMedium)
            StatusChip(
                when (event.numDevices) {
                    0 -> stringResource(R.string.ax_dynamic_bar_no_devices)
                    1 -> stringResource(R.string.ax_dynamic_bar_one_device_connected)
                    else -> stringResource(R.string.ax_dynamic_bar_devices_connected, event.numDevices)
                },
                OrangeAccent,
            )
        },
        trailing = { PulsingDot(color = OrangeAccent, size = SpaceMd) },
    )
}

@Composable
internal fun RingerModeExpanded(event: IslandEvent.RingerMode, interactor: IslandActions) {
    val style = eventStyleFor(event)
    ExpandedCardLayout(
        accentColor = style.accent,
        icon = { style.icon?.let { Icon(it, null, tint = style.accent, modifier = Modifier.size(22.dp)) } },
        title = {
            Text(stringResource(R.string.ax_dynamic_bar_sound_mode), color = OnCardText, style = MaterialTheme.typography.titleMedium)
            StatusChip(stringResource(style.labelRes), style.accent)
        },
        actions = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SpaceLg),
            ) {
                RingerCard(
                    isSelected = event.mode == AudioManager.RINGER_MODE_NORMAL,
                    icon = Icons.Filled.VolumeUp,
                    label = stringResource(R.string.ax_dynamic_bar_ring),
                    accent = BlueAccent,
                    onClick = { interactor.setRingerMode(AudioManager.RINGER_MODE_NORMAL) },
                    modifier = Modifier.weight(1f),
                )
                RingerCard(
                    isSelected = event.mode == AudioManager.RINGER_MODE_VIBRATE,
                    icon = Icons.Filled.Vibration,
                    label = stringResource(R.string.ax_dynamic_bar_vibrate),
                    accent = OrangeAccent,
                    onClick = { interactor.setRingerMode(AudioManager.RINGER_MODE_VIBRATE) },
                    modifier = Modifier.weight(1f),
                )
                RingerCard(
                    isSelected = event.mode == AudioManager.RINGER_MODE_SILENT,
                    icon = Icons.Filled.VolumeOff,
                    label = stringResource(R.string.ax_dynamic_bar_silent),
                    accent = RedAccent,
                    onClick = { interactor.setRingerMode(AudioManager.RINGER_MODE_SILENT) },
                    modifier = Modifier.weight(1f),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RingerCard(
    isSelected: Boolean,
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val obsidian = LocalObsidianIsland.current
    val bg by
        animateColorAsState(
            targetValue = if (isSelected) accent.copy(alpha = if (obsidian) 0.22f else AlphaIconBg) else OnCardText.copy(alpha = if (obsidian) 0.08f else AlphaFaint),
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "ringer_bg",
        )
    val tint by
        animateColorAsState(
            targetValue = if (isSelected) accent else SubtleGray,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "ringer_tint",
        )

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = if (obsidian) RoundedCornerShape(16.dp) else ShapeLg,
        color = bg,
    ) {
        Column(
            modifier = Modifier.padding(vertical = if (obsidian) 10.dp else SpaceSection),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (obsidian) 4.dp else SpaceMd),
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(if (obsidian) 20.dp else 28.dp))
            Text(label, color = tint, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun VpnExpanded(event: IslandEvent.Vpn) {
    val style = eventStyleFor(event)
    ExpandedCardLayout(
        accentColor = style.accent,
        icon = { style.icon?.let { Icon(it, null, tint = style.accent, modifier = Modifier.size(28.dp)) } },
        title = {
            Text(
                stringResource(style.labelRes),
                color = OnCardText,
                style = MaterialTheme.typography.titleMedium,
            )
            StatusChip(
                if (event.isValidated) stringResource(R.string.ax_dynamic_bar_secured)
                else stringResource(R.string.ax_dynamic_bar_connecting),
                if (event.isValidated) GreenAccent else OrangeAccent,
            )
        },
        trailing = {
            PulsingDot(color = if (event.isValidated) GreenAccent else OrangeAccent, size = SpaceMd)
        },
    )
}

@Composable
internal fun RowScope.CompactBluetoothRow(event: IslandEvent.Bluetooth) {
    Box(
        modifier =
            Modifier.size(SizeCompactIcon).clip(ShapeCompact).background(BlueAccent.copy(alpha = AlphaIconBg)),
        contentAlignment = Alignment.Center,
    ) {
        val image = event.deviceImage ?: event.deviceIcon
        if (image != null) {
            Image(bitmap = image.toScaledBitmap(SizeIconSm), null, modifier = Modifier.size(SizeIconSm))
        } else {
            Icon(Icons.Filled.Bluetooth, null, tint = BlueAccent, modifier = Modifier.size(18.dp))
        }
    }
    Spacer(Modifier.width(SpaceLg))
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpaceXxs)) {
        Text(
            event.deviceName,
            color = OnCardText,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            event.deviceTypeLabel.ifEmpty { stringResource(R.string.ax_dynamic_bar_connected) },
            color = SubtleGray,
            style = MaterialTheme.typography.labelSmall,
        )
    }
    event.batterySummary()?.let { summary ->
        Spacer(Modifier.width(SpaceMd))
        val level = event.leftBatteryLevel ?: event.rightBatteryLevel ?: event.batteryLevel
        Text(
            summary,
            color = if (level > 20) GreenAccent else RedAccent,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
internal fun RowScope.CompactHotspotRow(event: IslandEvent.Hotspot) {
    Box(
        modifier =
            Modifier.size(SizeCompactIcon).clip(ShapeCompact).background(OrangeAccent.copy(alpha = AlphaIconBg)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Wifi, null, tint = OrangeAccent, modifier = Modifier.size(18.dp))
    }
    Spacer(Modifier.width(SpaceLg))
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpaceXxs)) {
        Text(stringResource(R.string.ax_dynamic_bar_hotspot), color = OnCardText, style = MaterialTheme.typography.bodySmall)
        Text(
            when (event.numDevices) {
                0 -> stringResource(R.string.ax_dynamic_bar_no_devices)
                1 -> stringResource(R.string.ax_dynamic_bar_one_device)
                else -> stringResource(R.string.ax_dynamic_bar_hotspot_devices, event.numDevices)
            },
            color = SubtleGray,
            style = MaterialTheme.typography.labelSmall,
        )
    }
    PulsingDot(color = OrangeAccent, size = 7.dp)
}

@Composable
internal fun RowScope.CompactChargingRow(event: IslandEvent.Charging) {
    Box(
        modifier =
            Modifier.size(SizeCompactIcon).clip(ShapeCompact).background(GreenAccent.copy(alpha = AlphaIconBg)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.BatteryChargingFull,
            null,
            tint = GreenAccent,
            modifier = Modifier.size(18.dp),
        )
    }
    Spacer(Modifier.width(SpaceLg))
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpaceXxs)) {
        Text(
            if (event.isWireless) stringResource(R.string.ax_dynamic_bar_wireless_charging)
            else stringResource(R.string.ax_dynamic_bar_charging),
            color = OnCardText,
            style = MaterialTheme.typography.bodySmall,
        )
        val saverLabel = if (event.isPowerSave) stringResource(R.string.ax_dynamic_bar_saver) else null
        Text(
            buildString {
                append("${event.level}%")
                saverLabel?.let { append(" · $it") }
            },
            color = if (event.isPowerSave) OrangeAccent else GreenAccent,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
internal fun RowScope.CompactRingerRow(event: IslandEvent.RingerMode) {
    val style = eventStyleFor(event)
    Box(
        modifier = Modifier.size(SizeCompactIcon).clip(ShapeCompact).background(style.accent.copy(alpha = AlphaStatusChip)),
        contentAlignment = Alignment.Center,
    ) {
        style.icon?.let { Icon(it, null, tint = style.accent, modifier = Modifier.size(18.dp)) }
    }
    Spacer(Modifier.width(SpaceLg))
    Text(event.label, color = OnCardText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
}

@Composable
internal fun RowScope.CompactVpnRow() {
    Box(
        modifier =
            Modifier.size(SizeCompactIcon).clip(ShapeCompact).background(IndigoAccent.copy(alpha = AlphaIconBg)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.VpnKey, null, tint = IndigoAccent, modifier = Modifier.size(18.dp))
    }
    Spacer(Modifier.width(SpaceLg))
    Text(stringResource(R.string.ax_dynamic_bar_vpn_active), color = OnCardText, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    PulsingDot(color = GreenAccent, size = 7.dp)
}
