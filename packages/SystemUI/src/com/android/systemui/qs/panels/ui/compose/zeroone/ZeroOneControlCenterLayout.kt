/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalFoundationApi::class)

package com.android.systemui.qs.panels.ui.compose.zeroone

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.AlarmManager
import android.app.BroadcastOptions
import android.app.StatusBarManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.service.quicksettings.Tile.STATE_ACTIVE
import android.service.quicksettings.Tile.STATE_INACTIVE
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.android.compose.ui.graphics.painter.rememberDrawablePainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import androidx.core.graphics.drawable.toBitmap
import com.android.compose.animation.Expandable
import com.android.compose.animation.rememberExpandableController
import com.android.compose.animation.scene.ContentScope
import com.android.compose.modifiers.thenIf
import com.android.compose.settings.rememberSecureIntSetting
import com.android.systemui.common.shared.model.Icon as SysUiIcon
import com.android.systemui.common.shared.model.asImageBitmap
import com.android.systemui.common.ui.compose.Icon as SysUiComposeIcon
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.controls.ui.ControlsActivity
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.media.controls.ui.view.MediaHost
import com.android.systemui.media.remedia.shared.flag.MediaControlsInComposeFlag
import com.android.systemui.media.remedia.shared.model.AppIconType
import com.android.systemui.media.remedia.shared.model.MediaSessionState
import com.android.systemui.media.remedia.ui.compose.Media
import com.android.systemui.media.remedia.ui.compose.MediaUiBehavior
import com.android.systemui.media.remedia.ui.viewmodel.MediaCardViewModel
import com.android.systemui.media.remedia.ui.viewmodel.MediaNavigationViewModel
import com.android.systemui.media.remedia.ui.viewmodel.MediaSecondaryActionViewModel
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.qs.composefragment.ui.GridAnchor
import com.android.systemui.qs.flags.QsDetailedView
import com.android.systemui.qs.panels.ui.compose.TileListener
import com.android.systemui.qs.panels.ui.compose.infinitegrid.SmallTileContent
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.IconProvider
import com.android.systemui.qs.panels.ui.viewmodel.TileUiState
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.panels.ui.viewmodel.toIconProvider
import com.android.systemui.qs.panels.ui.viewmodel.toUiState
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.shared.ui.QuickSettings.Elements
import com.android.systemui.qs.shared.ui.QuickSettings.Elements.toElementKey
import com.android.systemui.qs.tileimpl.QSTileImpl
import com.android.systemui.qs.ui.compose.rememberQsSystemBoolSetting
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import com.android.systemui.res.R
import com.android.systemui.shade.ui.composable.LocalDualShadeMotion
import com.android.systemui.shade.ui.composable.dualShadeControlGesture
import com.android.systemui.shade.ui.composable.dualShadePart
import com.android.systemui.shade.ui.composable.dualShadePress
import com.android.systemui.statusbar.util.MediaSessionTrackHelper
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class CcTileSlotMetrics(
    val gap: Dp,
    val rowGap: Dp,
    val slotWidth: Dp,
    val slotHeight: Dp,
    val inPillLabels: Boolean,
)

internal fun resolveCcTileSlotMetrics(
    maxWidth: Dp,
    cols: Int,
    spec: ZeroOneCcStyleSpec,
    showLabels: Boolean,
): CcTileSlotMetrics {
    val safeCols = cols.coerceAtLeast(1)
    val gap = when (spec.tileSpacingMode) {
        1 -> if (safeCols >= 5) 6.dp else 8.dp
        2 -> if (safeCols >= 5) 10.dp else 14.dp
        else -> if (safeCols >= 5) 8.dp else 11.dp
    }
    val maxPerTile = ((maxWidth - (gap * (safeCols - 1))) / safeCols).coerceAtLeast(44.dp)
    val effectiveTileSize = spec.tileSize.coerceAtMost(maxPerTile)
    // Put icon + label INSIDE the pill whenever Pill shape is active on 2–3 columns with labels,
    // or whenever a 2-column wide tile layout is selected (avoids awkward wide icon-only bars).
    val inPillLabels = showLabels && ((spec.usePillTileAspect && safeCols <= 3) || safeCols <= 2)
    val rowGap = when (spec.tileSpacingMode) {
        1 -> 8.dp
        2 -> if (showLabels && !inPillLabels) 16.dp else 14.dp
        else -> if (showLabels && !inPillLabels) 12.dp else 11.dp
    }
    val slotHeight = when {
        inPillLabels -> (spec.tileSize * 0.86f).coerceIn(50.dp, 60.dp)
        spec.usePillTileAspect -> (effectiveTileSize * 0.82f).coerceIn(44.dp, 54.dp)
        safeCols <= 2 -> (spec.tileSize * 0.86f).coerceIn(50.dp, 60.dp)
        else -> effectiveTileSize
    }
    val slotWidth = when {
        inPillLabels || safeCols <= 2 -> maxPerTile
        spec.usePillTileAspect -> minOf(maxPerTile, slotHeight * 1.42f)
        else -> effectiveTileSize
    }
    return CcTileSlotMetrics(
        gap = gap,
        rowGap = rowGap,
        slotWidth = slotWidth,
        slotHeight = slotHeight,
        inPillLabels = inPillLabels,
    )
}

/**
 * Preset-matched collapsed Quick Quick Settings (QQS) layout for ZeroOne Control Center presets.
 *
 * Uses the exact same [ZeroOneHeroConnectivityPill] (Row 1, shared-element anchored to expanded QS)
 * and [ZeroOneControlCenterTile] (Row 2, fading cleanly via QqsTileElementMatcher before the QS
 * Bento Media+Sliders appear) so every preset keeps 100% identical shapes/colors and zero
 * mid-swipe overlapping collisions across QQS <-> QS transitions.
 */
@Composable
fun ContentScope.ZeroOneQuickControlCenterLayout(
    preset: ZeroOneQsPreset,
    tiles: List<TileViewModel>,
    detailsViewModel: DetailsViewModel?,
    modifier: Modifier = Modifier,
    listening: () -> Boolean = { true },
    squishiness: () -> Float = { 1f },
) {
    val styleSpec = rememberZeroOneCcStyleSpec(preset)
    val spec = if (isDeviceInDarkTheme()) styleSpec else remember(styleSpec) { styleSpec.onLightPanel() }

    // Authentic Nothing OS 3.0 QQS (first pull-down): Left 2x2 circles + Right 2x2 Bluetooth/Device card
    if (spec.isNothingLayout) {
        val btTile =
            remember(tiles) {
                tiles.firstOrNull {
                    val s = it.spec.spec.lowercase()
                    s == "bt" || "bluetooth" in s
                }
            }
        val topQuad =
            remember(tiles, btTile) {
                (if (btTile != null) tiles.filterNot { it.spec == btTile.spec } else tiles).take(4)
            }
        val visibleTiles = remember(topQuad, btTile) { if (btTile != null) topQuad + btTile else topQuad }
        TileListener(visibleTiles, listening)

        BoxWithConstraints(
            modifier =
                modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val s = squishiness().coerceIn(0f, 1f)
                        val height = (placeable.height * s).toInt()
                        layout(placeable.width, height) { placeable.placeRelative(0, 0) }
                    }
        ) {
            GridAnchor()
            val circleSize = ((maxWidth - 36.dp) / 4f).coerceIn(56.dp, 74.dp)
            val blockHeight = (circleSize * 2) + 12.dp
            Row(
                modifier = Modifier.fillMaxWidth().height(blockHeight),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        topQuad.take(2).forEach { tile ->
                            Element(tile.spec.toElementKey(enableRevealEffect = false), Modifier.width(circleSize)) {
                                ZeroOneControlCenterTile(
                                    tile = tile,
                                    spec = spec,
                                    tileSize = circleSize,
                                    showLabel = false,
                                    detailsViewModel = detailsViewModel,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        repeat((2 - topQuad.take(2).size).coerceAtLeast(0)) {
                            Spacer(Modifier.width(circleSize))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        topQuad.drop(2).take(2).forEach { tile ->
                            Element(tile.spec.toElementKey(enableRevealEffect = false), Modifier.width(circleSize)) {
                                ZeroOneControlCenterTile(
                                    tile = tile,
                                    spec = spec,
                                    tileSize = circleSize,
                                    showLabel = false,
                                    detailsViewModel = detailsViewModel,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        repeat((2 - topQuad.drop(2).take(2).size).coerceAtLeast(0)) {
                            Spacer(Modifier.width(circleSize))
                        }
                    }
                }

                // A tile element like the circles beside it: anything here that is not one stays
                // drawn on top of the expanded panel, which has its own copy of this card.
                Element(
                    btTile?.spec?.toElementKey(enableRevealEffect = false) ?: NothingDeviceCardKey,
                    Modifier.weight(1f).fillMaxHeight(),
                ) {
                    ZeroOneNothingDeviceWidgetCard(
                        btTile = btTile,
                        spec = spec,
                        detailsViewModel = detailsViewModel,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        return
    }

    val gridColumns = rememberZeroOneCcGridColumns(spec.gridColumns)
    val heroTiles = remember(tiles) { tiles.take(2) }
    val rowTiles = remember(tiles, gridColumns) {
        tiles.drop(2).take(gridColumns)
    }
    val visibleTiles = remember(heroTiles, rowTiles) { heroTiles + rowTiles }

    TileListener(visibleTiles, listening)

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val s = squishiness().coerceIn(0f, 1f)
                    val height = (placeable.height * s).toInt()
                    layout(placeable.width, height) { placeable.placeRelative(0, 0) }
                },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GridAnchor()

        // 1. Top Row: 2 Hero Connectivity Pills — shared-element locked 1:1 with expanded QS.
        if (heroTiles.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                heroTiles.forEachIndexed { idx, tile ->
                    Element(tile.spec.toElementKey(enableRevealEffect = false), Modifier.weight(1f)) {
                        ZeroOneHeroConnectivityPill(
                            tile = tile,
                            heroIndex = idx,
                            spec = spec,
                            detailsViewModel = detailsViewModel,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (heroTiles.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        // 2. Compact tile row matching the active preset's exact tile shape, pill aspect & palette.
        // Tagged as QQS tile elements (not shared in expanded QS grid) so they fade out cleanly
        // before the expanded Bento Media + Sliders fade in, avoiding any overlap mid-swipe.
        if (rowTiles.isNotEmpty()) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cols = gridColumns.coerceAtLeast(1)
                val qqsInlineLabels = cols <= 2
                val metrics = resolveCcTileSlotMetrics(maxWidth, cols, spec, showLabels = qqsInlineLabels)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(metrics.gap),
                ) {
                    rowTiles.forEach { tile ->
                        Element(tile.spec.toElementKey(enableRevealEffect = false), Modifier.weight(1f)) {
                            ZeroOneControlCenterTile(
                                tile = tile,
                                spec = spec,
                                tileSize = metrics.slotHeight,
                                tileWidth = metrics.slotWidth,
                                showLabel = qqsInlineLabels,
                                inlinePillLabel = metrics.inPillLabels,
                                detailsViewModel = detailsViewModel,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    repeat((cols - rowTiles.size).coerceAtLeast(0)) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * How many rows of tiles fit between the header and the footer, so that the page dots and the edit
 * button are not pushed out of sight. Works with what was measured: the panel without its rows is
 * the part that stays the same.
 */
@Stable
private class TileRowFit {
    var panelHeight by mutableStateOf(0.dp)
    var gridHeight by mutableStateOf(0.dp)
    var rowHeight by mutableStateOf(0.dp)
    var rowGap by mutableStateOf(0.dp)

    fun rows(available: Dp?, most: Int): Int {
        if (available == null || panelHeight <= gridHeight || rowHeight <= 0.dp) return most
        if (gridHeight <= 0.dp) return most
        val forRows = available - (panelHeight - gridHeight)
        val fitting = ((forRows + rowGap) / (rowHeight + rowGap)).toInt()
        // A panel that is full without any tiles scrolls anyway
        return if (fitting < 1) most else minOf(fitting, most)
    }
}

private enum class ControlCenterSection {
    CONNECTIVITY, CONTROLS, RINGER, WIDE_TILES, DEVICES, TILE_GRID,
}

private fun ZeroOneQsPreset.sectionOrder(): List<ControlCenterSection> {
    val connectivity = ControlCenterSection.CONNECTIVITY
    val controls = ControlCenterSection.CONTROLS
    val ringer = ControlCenterSection.RINGER
    val wideTiles = ControlCenterSection.WIDE_TILES
    val devices = ControlCenterSection.DEVICES
    val grid = ControlCenterSection.TILE_GRID
    return when (this) {
        ZeroOneQsPreset.OXYGEN_OS -> listOf(connectivity, controls, wideTiles, ringer, grid, devices)
        ZeroOneQsPreset.COLOR_OS -> listOf(connectivity, controls, ringer, wideTiles, grid, devices)
        ZeroOneQsPreset.HYPER_OS -> listOf(connectivity, controls, wideTiles, ringer, devices, grid)
        ZeroOneQsPreset.IOS_GLASS -> listOf(connectivity, controls, wideTiles, ringer, devices, grid)
        ZeroOneQsPreset.ZEROONE_PRISM -> listOf(connectivity, controls, wideTiles, devices, ringer, grid)
        ZeroOneQsPreset.M3_EXPRESSIVE -> listOf(connectivity, wideTiles, controls, ringer, devices, grid)
        ZeroOneQsPreset.SOFT_DEPTH -> listOf(connectivity, ringer, controls, wideTiles, devices, grid)
        ZeroOneQsPreset.ZEROONE_GLASS -> listOf(connectivity, controls, wideTiles, ringer, devices, grid)
        ZeroOneQsPreset.LIQUID_ACRYLIC -> listOf(connectivity, controls, wideTiles, ringer, devices, grid)
        // These have a layout of their own
        ZeroOneQsPreset.DEFAULT,
        ZeroOneQsPreset.ORIGIN_OS,
        ZeroOneQsPreset.NOTHING_OS,
        ZeroOneQsPreset.BLOCKS,
        ZeroOneQsPreset.ONE_UI,
        ZeroOneQsPreset.NOTHING_STACK,
        ZeroOneQsPreset.HYPER_STACK -> ControlCenterSection.entries
    }
}

@Composable
fun ContentScope.ZeroOneControlCenterLayout(
    preset: ZeroOneQsPreset,
    containerViewModel: QuickSettingsContainerViewModel,
    volumeSliderViewModel: AudioStreamSliderViewModel?,
    mediaViewModelFactory: MediaViewModel.Factory,
    mediaUiBehavior: MediaUiBehavior,
    onVolumeSettingsClicked: () -> Unit,
    modifier: Modifier = Modifier,
    qsMediaHost: MediaHost? = null,
    qsMediaVisible: Boolean = false,
    qsExpansion: () -> Float = { 1f },
    onEditClick: () -> Unit = { containerViewModel.editModeViewModel.startEditing() },
    isEditButtonAllowed: Boolean = true,
    listening: () -> Boolean = { true },
    useSharedElements: Boolean = false,
) {
    val spec = rememberZeroOneCcStyleSpec(preset)
    val showLabels = rememberZeroOneCcShowLabels(preset)
    val allTiles = containerViewModel.tileGridViewModel.tileViewModels
    val detailsViewModel = containerViewModel.detailsViewModel
    val showEditButton =
        isEditButtonAllowed && rememberQsSystemBoolSetting(Settings.System.QS_SHOW_EDIT_BUTTON, true)

    val showMediaModule =
        rememberZeroOneCcModuleEnabled(preset, ZEROONE_QS_CC_SHOW_MEDIA_KEY, !spec.useHorizontalGlassDeck)
    val showSlidersModule =
        rememberZeroOneCcModuleEnabled(preset, ZEROONE_QS_CC_SHOW_SLIDERS_KEY, true) &&
            (containerViewModel.isBrightnessSliderVisible || !containerViewModel.isVolumeSliderHidden)
    val showRingerModule =
        rememberZeroOneCcModuleEnabled(preset, ZEROONE_QS_CC_SHOW_RINGER_KEY, spec.defaultRingerModule)
    val showWideRowModule =
        rememberZeroOneCcModuleEnabled(preset, ZEROONE_QS_CC_SHOW_WIDE_ROW_KEY, spec.defaultSecondaryWideRow)
    val showSmartHubModule =
        rememberZeroOneCcModuleEnabled(preset, ZEROONE_QS_CC_SHOW_SMARTHUB_KEY, spec.showHyperOsSmartHub)
    val infoWidgetMode =
        rememberSecureIntSetting(ZEROONE_QS_CC_SHOW_WIDGET_KEY, 0).coerceIn(0, 3)
    val footerTelemetryMode =
        rememberSecureIntSetting(ZEROONE_QS_CC_FOOTER_TELEMETRY_KEY, 0)

    // Keep all tiles subscribed to live QSTile callbacks while QS is visible.
    TileListener(allTiles, listening)

    if (spec.isNothingLayout) {
        ZeroOneNothingControlCenterLayout(
            spec = spec,
            allTiles = allTiles,
            showLabels = showLabels,
            showMediaModule = showMediaModule,
            showSlidersModule = showSlidersModule,
            showRingerModule = showRingerModule,
            infoWidgetMode = infoWidgetMode,
            footerTelemetryMode = footerTelemetryMode,
            showEditButton = showEditButton,
            onEditClick = onEditClick,
            containerViewModel = containerViewModel,
            mediaViewModelFactory = mediaViewModelFactory,
            mediaUiBehavior = mediaUiBehavior,
            onVolumeSettingsClicked = onVolumeSettingsClicked,
            qsMediaHost = qsMediaHost,
            qsMediaVisible = qsMediaVisible,
            qsExpansion = qsExpansion,
            listening = listening,
            useSharedElements = useSharedElements,
            modifier = modifier,
        )
        return
    }

    if (spec.isStackedLayout) {
        ZeroOneStackedControlCenterLayout(
            spec = spec,
            allTiles = allTiles,
            showLabels = showLabels,
            showMedia = showMediaModule,
            showSliders = showSlidersModule,
            showRinger = showRingerModule,
            showWideRow = showWideRowModule && spec.hasWideRow,
            showDevices = showSmartHubModule,
            infoWidgetMode = infoWidgetMode,
            footerTelemetryMode = footerTelemetryMode,
            showEditButton = showEditButton,
            onEditClick = onEditClick,
            containerViewModel = containerViewModel,
            volumeSliderViewModel = volumeSliderViewModel,
            mediaViewModelFactory = mediaViewModelFactory,
            mediaUiBehavior = mediaUiBehavior,
            onVolumeSettingsClicked = onVolumeSettingsClicked,
            qsMediaHost = qsMediaHost,
            qsMediaVisible = qsMediaVisible,
            qsExpansion = qsExpansion,
            listening = listening,
            useSharedElements = useSharedElements,
            modifier = modifier,
        )
        return
    }

    val heroTiles = remember(allTiles) { allTiles.take(2) }
    val secondaryWideTiles =
        remember(allTiles, showWideRowModule) {
            if (showWideRowModule && allTiles.size > 2) allTiles.drop(2).take(2) else emptyList()
        }
    val gridTiles =
        remember(allTiles, secondaryWideTiles.size) {
            val dropCount = 2 + secondaryWideTiles.size
            if (allTiles.size > dropCount) allTiles.drop(dropCount) else emptyList()
        }

    val sections = remember(preset) { preset.sectionOrder() }
    val gridColumns = rememberZeroOneCcGridColumns(spec.gridColumns)
    val rowFit = remember { TileRowFit() }
    val rowsPerPage =
        rowFit.rows(
            available = LocalQsContentHeight.current,
            most = if (showLabels) spec.gridRowsWithLabels else spec.gridRowsIconOnly,
        )
    val pageSize = (gridColumns * rowsPerPage).coerceAtLeast(4)
    val pages =
        remember(gridTiles, pageSize, spec.useVerticalTileGrid) {
            if (spec.useVerticalTileGrid) listOf(gridTiles) else gridTiles.chunked(pageSize)
        }
    val pagerState = rememberPagerState(initialPage = 0) { pages.size.coerceAtLeast(1) }

    val density = LocalDensity.current
    Column(
        modifier =
            modifier.fillMaxWidth().onSizeChanged {
                rowFit.panelHeight = with(density) { it.height.toDp() }
            },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GridAnchor()

        val connectivity: @Composable () -> Unit = {
            if (heroTiles.isNotEmpty()) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth().dualShadePart(rank = 0.5f, key = "zo_cc_hero_row"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    heroTiles.forEachIndexed { idx, tile ->
                        val cellMod = Modifier.weight(1f)
                        if (useSharedElements) {
                            Element(tile.spec.toElementKey(enableRevealEffect = false), cellMod) {
                                ZeroOneHeroConnectivityPill(
                                    tile = tile,
                                    heroIndex = idx,
                                    spec = spec,
                                    detailsViewModel = detailsViewModel,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            ZeroOneHeroConnectivityPill(
                                tile = tile,
                                heroIndex = idx,
                                spec = spec,
                                detailsViewModel = detailsViewModel,
                                modifier = cellMod,
                            )
                        }
                    }
                    if (heroTiles.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        val controls: @Composable () -> Unit = {
            val showBrightness = containerViewModel.isBrightnessSliderVisible
            val showVolume = !containerViewModel.isVolumeSliderHidden
            val screenWidthDp = LocalConfiguration.current.screenWidthDp
            val effectiveSliderWidth =
                if (screenWidthDp < 360) {
                    (spec.sliderWidth - 6.dp).coerceAtLeast(50.dp * spec.sliderScale)
                } else {
                    spec.sliderWidth
                }
            val attachLegacyMediaHost =
                !MediaControlsInComposeFlag.isEnabled && qsMediaHost != null && qsMediaVisible

            if (spec.useHorizontalGlassDeck) {
                if (showSlidersModule) {
                    ZeroOneHorizontalGlassSliderDeck(
                        brightnessViewModel = containerViewModel.brightnessSliderViewModel,
                        volumeViewModel = volumeSliderViewModel,
                        showBrightness = showBrightness,
                        showVolume = showVolume,
                        spec = spec,
                        onVolumeSettingsClicked = onVolumeSettingsClicked,
                        modifier = Modifier.dualShadePart(rank = 1.15f, key = "zo_cc_glass_sliders"),
                    )
                }
                if (showMediaModule) {
                    Box(
                        modifier =
                            Modifier.fillMaxWidth()
                                .height(132.dp)
                                .dualShadePart(rank = 1.25f, key = "zo_cc_glass_media")
                    ) {
                        ZeroOneBentoMediaCard(
                            spec = spec,
                            mediaViewModelFactory = mediaViewModelFactory,
                            mediaUiBehavior = mediaUiBehavior,
                            listening = listening,
                            onVolumeSettingsClicked = onVolumeSettingsClicked,
                            qsMediaHost = qsMediaHost,
                            qsMediaVisible = qsMediaVisible,
                            qsExpansion = qsExpansion,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            } else if (showMediaModule || showSlidersModule) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(spec.bentoHeight),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val media: @Composable () -> Unit = {
                        if (showMediaModule) {
                            val mediaSlotMod =
                                if (!attachLegacyMediaHost) {
                                    Modifier.weight(1f)
                                        .fillMaxHeight()
                                        .dualShadePart(rank = 1.1f, key = "zo_cc_media_card")
                                } else {
                                    Modifier.weight(1f).fillMaxHeight()
                                }
                            if (useSharedElements && MediaControlsInComposeFlag.isEnabled) {
                                Element(Media.Elements.MediaCarousel, mediaSlotMod) {
                                    ZeroOneBentoMediaCard(
                                        spec = spec,
                                        mediaViewModelFactory = mediaViewModelFactory,
                                        mediaUiBehavior = mediaUiBehavior,
                                        listening = listening,
                                        onVolumeSettingsClicked = onVolumeSettingsClicked,
                                        qsMediaHost = qsMediaHost,
                                        qsMediaVisible = qsMediaVisible,
                                        qsExpansion = qsExpansion,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            } else {
                                ZeroOneBentoMediaCard(
                                    spec = spec,
                                    mediaViewModelFactory = mediaViewModelFactory,
                                    mediaUiBehavior = mediaUiBehavior,
                                    listening = listening,
                                    onVolumeSettingsClicked = onVolumeSettingsClicked,
                                    qsMediaHost = qsMediaHost,
                                    qsMediaVisible = qsMediaVisible,
                                    qsExpansion = qsExpansion,
                                    modifier = mediaSlotMod,
                                )
                            }
                        }
                    }
                    val sliders: @Composable () -> Unit = {
                        if (showSlidersModule) {
                            Row(
                                modifier =
                                    Modifier.thenIf(spec.useColumnAlignedSliders || !showMediaModule) {
                                            Modifier.weight(1f)
                                        }
                                        .fillMaxHeight()
                                        .dualShadePart(rank = 1.2f, key = "zo_cc_sliders_col"),
                                horizontalArrangement =
                                    Arrangement.spacedBy(
                                        if (spec.useColumnAlignedSliders || !showMediaModule) 12.dp else 10.dp
                                    ),
                            ) {
                                if (showBrightness) {
                                    val brightMod =
                                        if (spec.useColumnAlignedSliders || !showMediaModule) {
                                            Modifier.weight(1f).fillMaxHeight()
                                        } else {
                                            Modifier.width(effectiveSliderWidth).fillMaxHeight()
                                        }
                                    ZeroOneVerticalBrightnessSlider(
                                        viewModel = containerViewModel.brightnessSliderViewModel,
                                        spec = spec,
                                        modifier = brightMod,
                                    )
                                }

                                if (showVolume) {
                                    val volMod =
                                        if (spec.useColumnAlignedSliders || !showMediaModule) {
                                            Modifier.weight(1f).fillMaxHeight()
                                        } else {
                                            Modifier.width(effectiveSliderWidth).fillMaxHeight()
                                        }
                                    ZeroOneVerticalVolumeSlider(
                                        viewModel = volumeSliderViewModel,
                                        spec = spec,
                                        onSettingsClicked = onVolumeSettingsClicked,
                                        modifier = volMod,
                                    )
                                }
                            }
                        }
                    }
                    if (
                        preset == ZeroOneQsPreset.IOS_GLASS ||
                            preset == ZeroOneQsPreset.COLOR_OS
                    ) {
                        sliders()
                        media()
                    } else {
                        media()
                        sliders()
                    }
                }
            }
        }

        val ringer: @Composable () -> Unit = {
            if (spec.pairsDevicesWithRinger) {
                ZeroOneDevicesAndRingerRow(
                    showDevices = showSmartHubModule,
                    showRinger = showRingerModule,
                    spec = spec,
                    onDevicesClick = onVolumeSettingsClicked,
                    modifier = Modifier.dualShadePart(rank = 1.5f, key = "zo_cc_devices_ringer"),
                )
            } else if (showRingerModule) {
                ZeroOneRingerModePill(
                    spec = spec,
                    modifier =
                        Modifier.fillMaxWidth()
                            .dualShadePart(rank = 1.5f, key = "zo_cc_ringer_pill"),
                )
            }
        }

        val wideTiles: @Composable () -> Unit = {
            if (secondaryWideTiles.isNotEmpty()) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .dualShadePart(rank = 1.65f, key = "zo_cc_secondary_wide_row"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    secondaryWideTiles.forEach { tile ->
                        ZeroOneSecondaryWidePill(
                            tile = tile,
                            spec = spec,
                            detailsViewModel = detailsViewModel,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (secondaryWideTiles.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        val devices: @Composable () -> Unit = {
            if (showSmartHubModule && !spec.pairsDevicesWithRinger) {
                ZeroOneHyperOsSmartHubStrip(
                    spec = spec,
                    allTiles = allTiles,
                    detailsViewModel = detailsViewModel,
                    onMediaOutputClick = onVolumeSettingsClicked,
                    modifier =
                        Modifier.fillMaxWidth()
                            .dualShadePart(rank = 1.8f, key = "zo_cc_hyper_smart_hub"),
                )
            }
        }

        val tiles: @Composable () -> Unit = {
            val dualShadeMotion = LocalDualShadeMotion.current

            if (gridTiles.isNotEmpty()) {
                BoxWithConstraints(
                    modifier =
                        Modifier.fillMaxWidth()
                            .onSizeChanged {
                                rowFit.gridHeight = with(density) { it.height.toDp() }
                            }
                            .dualShadePart(rank = 2.4f, key = "zo_cc_tile_pager")
                ) {
                    val cols = gridColumns.coerceAtLeast(1)
                    val metrics = resolveCcTileSlotMetrics(maxWidth, cols, spec, showLabels)
                    val gap = metrics.gap
                    val slotWidth = metrics.slotWidth
                    val slotHeight = metrics.slotHeight
                    val rowGap = metrics.rowGap

                    if (spec.useVerticalTileGrid) {
                        val tileRows = remember(gridTiles, cols) { gridTiles.chunked(cols) }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(rowGap),
                        ) {
                            tileRows.forEach { rowTiles ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(gap),
                                ) {
                                    rowTiles.forEach { tile ->
                                        ZeroOneControlCenterTile(
                                            tile = tile,
                                            spec = spec,
                                            tileSize = slotHeight,
                                            tileWidth = slotWidth,
                                            showLabel = showLabels,
                                            inlinePillLabel = metrics.inPillLabels,
                                            detailsViewModel = detailsViewModel,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(cols - rowTiles.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    } else {
                        LaunchedEffect(listening, pagerState) {
                            snapshotFlow { listening() }
                                .collect { active ->
                                    if (active && dualShadeMotion == null && pagerState.currentPage != 0) {
                                        pagerState.scrollToPage(0)
                                    }
                                }
                        }

                        val fullRows = minOf(rowsPerPage, (gridTiles.size + cols - 1) / cols)
                        val labelHeight = with(LocalDensity.current) {
                            (if (spec.twoLineTileLabels) 28.sp else 14.sp).toDp()
                        }
                        val rowHeight =
                            slotHeight + if (showLabels && !metrics.inPillLabels) labelHeight + 5.dp else 0.dp
                        SideEffect {
                            rowFit.rowHeight = rowHeight
                            rowFit.rowGap = rowGap
                        }
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxWidth(),
                            pageSpacing = 12.dp,
                            userScrollEnabled = pages.size > 1,
                            verticalAlignment = Alignment.Top,
                        ) { pageIndex ->
                            val pageTiles = pages.getOrElse(pageIndex) { emptyList() }
                            val tileRows = remember(pageTiles, cols) { pageTiles.chunked(cols) }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(rowGap),
                            ) {
                                repeat(fullRows) { rowIndex ->
                                    val rowTiles = tileRows.getOrNull(rowIndex)
                                    if (rowTiles == null) {
                                        Spacer(Modifier.height(rowHeight))
                                        return@repeat
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().heightIn(min = rowHeight),
                                        horizontalArrangement = Arrangement.spacedBy(gap),
                                    ) {
                                        rowTiles.forEach { tile ->
                                            ZeroOneControlCenterTile(
                                                tile = tile,
                                                spec = spec,
                                                tileSize = slotHeight,
                                                tileWidth = slotWidth,
                                                showLabel = showLabels,
                                                inlinePillLabel = metrics.inPillLabels,
                                                detailsViewModel = detailsViewModel,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        repeat(cols - rowTiles.size) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (infoWidgetMode > 0) {
            ZeroOneDateAlarmWidgetCard(
                mode = infoWidgetMode,
                spec = spec,
                listening = listening,
                modifier = Modifier.fillMaxWidth().dualShadePart(rank = 0.8f, key = "zo_cc_info_widget"),
            )
        }

        for (section in sections) {
            key(section) {
                when (section) {
                    ControlCenterSection.CONNECTIVITY -> connectivity()
                    ControlCenterSection.CONTROLS -> controls()
                    ControlCenterSection.RINGER -> ringer()
                    ControlCenterSection.WIDE_TILES -> wideTiles()
                    ControlCenterSection.DEVICES -> devices()
                    ControlCenterSection.TILE_GRID -> tiles()
                }
            }
        }

        // Preset-Styled Pager Footer (Live Telemetry Pill + Page Dots + Edit Shortcut)
        // Always anchored at the bottom after all sections.
        if (pages.size > 1 || showEditButton || footerTelemetryMode > 0) {
            ZeroOneControlCenterFooter(
                spec = spec,
                pagerState = pagerState,
                pageCount = pages.size,
                showEditButton = showEditButton,
                onEditClick = onEditClick,
                telemetryMode = footerTelemetryMode,
                listening = listening,
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(top = 2.dp, bottom = 8.dp)
                        .dualShadePart(rank = 6f, key = "zo_cc_footer"),
            )
        }
    }
}

@Composable
internal fun ZeroOneHeroConnectivityPill(
    tile: TileViewModel,
    spec: ZeroOneCcStyleSpec,
    detailsViewModel: DetailsViewModel?,
    modifier: Modifier = Modifier,
    heroIndex: Int = -1,
    /** A card with the icon at the top and the name at the bottom. */
    square: Boolean = false,
) {
    LocalConfiguration.current
    val resources = LocalResources.current
    val view = LocalView.current
    val uiState by
        produceState(tile.currentState.toUiState(resources), tile, resources) {
            tile.state.collect { value = it.toUiState(resources) }
        }
    val icon by
        produceState(tile.currentState.toIconProvider(), tile) {
            tile.state.collect { value = it.toIconProvider() }
        }

    val isActive = uiState.visualState == STATE_ACTIVE
    val isDualTarget = uiState.handlesToggleClick
    val isClickable = uiState.handlesMainClick
    val heroCorner by
        animateDpAsState(
            targetValue = if (isActive) spec.heroActiveCorner else spec.heroPillCorner,
            animationSpec = spring(dampingRatio = 0.70f, stiffness = 420f),
            label = "HeroPillCorner",
        )
    val heroIconCorner by
        animateDpAsState(
            targetValue = if (isActive) spec.heroIconActiveCorner else 22.dp,
            animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
            label = "HeroIconCorner",
        )
    val shape = RoundedCornerShape(heroCorner)
    val interactionSource = remember { MutableInteractionSource() }

    val targetBg = if (isActive) spec.heroActiveBg else spec.heroInactiveBg
    val animatedBg by animateColorAsState(targetBg, tween(180), label = "HeroPillBg")
    val bgBrush = if (isActive) spec.heroActiveBrush else spec.heroInactiveBrush
    val borderSpec = if (isActive) spec.heroActiveBorder else spec.heroInactiveBorder
    val discBg by
        animateColorAsState(
            if (isActive) spec.heroIconDiscActiveBg else spec.heroIconDiscInactiveBg,
            tween(180),
            label = "HeroPillDiscBg",
        )
    val activeHeroIconColor =
        if (spec.useSemanticHyperOsAccents) {
            resolveHyperOsSemanticAccent(tile.spec.spec, heroIndex = heroIndex, fallback = spec.heroIconActiveTint)
        } else {
            spec.heroIconActiveTint
        }
    val iconTint by
        animateColorAsState(
            if (isActive) activeHeroIconColor else spec.heroIconInactiveTint,
            tween(180),
            label = "HeroPillIconTint",
        )
    val titleColor = if (isActive) spec.heroTitleActive else spec.heroTitleInactive
    val subtitleColor = if (isActive) spec.heroSubtitleActive else spec.heroSubtitleInactive
    val subtitle =
        uiState.secondaryLabel?.takeIf { it.isNotBlank() }
            ?: if (isActive) "On" else "Off"

    // Dedicated local ExpandableController so dialog/activity launches always originate from this
    // hero pill's exact on-screen bounds instead of colliding with always-composed QQS tiles.
    val expandableController = rememberExpandableController(color = { animatedBg }, shape = shape)

    Expandable(
        controller = expandableController,
        modifier =
            modifier
                .height(68.dp)
                .thenIf(spec.cardShadowElevation > 0.dp) {
                    Modifier.shadow(
                        elevation = spec.cardShadowElevation,
                        shape = shape,
                        ambientColor = spec.cardAmbientShadowColor,
                        spotColor = spec.cardAmbientShadowColor,
                    )
                }
                .dualShadePress(interactionSource)
                .dualShadeControlGesture()
                .clip(shape)
                .then(
                    if (bgBrush != null) Modifier.background(bgBrush, shape)
                    else Modifier.background(animatedBg, shape)
                )
                .thenIf(borderSpec != null) {
                    Modifier.border(borderSpec!!.width, borderSpec.brush, shape)
                },
        useModifierBasedImplementation = true,
    ) { exp ->
        val openDetailsOrClick = {
            if (isClickable) {
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                val openedDetails =
                    QsDetailedView.isEnabled && detailsViewModel?.onTileClicked(tile.spec) == true
                if (!openedDetails) {
                    tile.mainClick(exp)
                }
            }
        }
        val onLongClick: (() -> Unit)? =
            if (uiState.handlesSettingsClick) {
                {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    tile.settingsClick(exp)
                }
            } else {
                null
            }

        val badge: @Composable () -> Unit = {
            // Left icon / toggle disc (morphs circle -> squircle when preset requests it).
            // In HyperOS 3 mode, tapping the left icon zone toggles ON/OFF directly while tapping
            // the right label/status zone opens the in-shade network/device panel.
            val iconBadgeShape = RoundedCornerShape(heroIconCorner)
            val useHyperSplitTap = spec.useSemanticHyperOsAccents && isClickable
            val iconInteractionSource = remember { MutableInteractionSource() }
            val iconModifier =
                if (spec.heroUsesIconDisc || isDualTarget || useHyperSplitTap) {
                    Modifier.size(44.dp)
                        .clip(iconBadgeShape)
                        .background(discBg)
                        .thenIf(isDualTarget || useHyperSplitTap) {
                            Modifier.combinedClickable(
                                interactionSource = iconInteractionSource,
                                indication = null,
                                onClick = {
                                    view.performHapticFeedback(
                                        if (isActive) HapticFeedbackConstants.TOGGLE_OFF
                                        else HapticFeedbackConstants.TOGGLE_ON
                                    )
                                    if (isDualTarget) {
                                        tile.toggleClick()
                                    } else {
                                        tile.mainClick(exp)
                                    }
                                },
                                onLongClick = onLongClick,
                            )
                        }
                } else {
                    Modifier.size(34.dp)
                }

            Box(modifier = iconModifier, contentAlignment = Alignment.Center) {
                SmallTileContent(
                    iconProvider = { resolveTileIcon(icon, tile, uiState, spec) },
                    color = iconTint,
                    size = { if (spec.useSemanticHyperOsAccents) 24.dp else 21.dp },
                )
            }
        }

        // Title + status subtitle
        val texts: @Composable (Modifier) -> Unit = { textsModifier ->
            Column(modifier = textsModifier, verticalArrangement = Arrangement.Center) {
                BasicText(
                    text = uiState.label,
                    style =
                        TextStyle(
                            color = titleColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 17.sp,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = subtitle,
                    style =
                        TextStyle(
                            color = subtitleColor,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Normal,
                            lineHeight = 14.sp,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val contentModifier =
            Modifier.fillMaxSize()
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = openDetailsOrClick,
                    onLongClick = onLongClick,
                )
                .semantics {
                    contentDescription = uiState.accessibilityUiState.contentDescription
                    stateDescription = uiState.accessibilityUiState.stateDescription
                    role = Role.Button
                }
        if (square) {
            Column(
                modifier = contentModifier.padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                badge()
                texts(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                modifier = contentModifier.padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                badge()
                texts(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun ZeroOneBentoMediaCard(
    spec: ZeroOneCcStyleSpec,
    mediaViewModelFactory: MediaViewModel.Factory,
    mediaUiBehavior: MediaUiBehavior,
    listening: () -> Boolean,
    onVolumeSettingsClicked: () -> Unit,
    qsMediaHost: MediaHost?,
    qsMediaVisible: Boolean,
    qsExpansion: () -> Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(spec.mediaCorner)
    // The old player does not fit in a strip
    val attachLegacyHost =
        !MediaControlsInComposeFlag.isEnabled &&
            qsMediaHost != null &&
            qsMediaVisible &&
            !spec.useMediaStrip

    Box(
        modifier =
            modifier
                .thenIf(spec.cardShadowElevation > 0.dp) {
                    Modifier.shadow(
                        elevation = spec.cardShadowElevation,
                        shape = shape,
                        ambientColor = spec.cardAmbientShadowColor,
                        spotColor = spec.cardAmbientShadowColor,
                    )
                }
                .dualShadeControlGesture()
                .clip(shape)
                .then(
                    if (spec.mediaCardBrush != null) Modifier.background(spec.mediaCardBrush, shape)
                    else Modifier.background(spec.mediaCardBg, shape)
                )
    ) {
        if (attachLegacyHost && qsMediaHost != null) {
            // Attach qsMediaHost.hostView at exact Bento slot bounds so MediaHierarchyManager
            // smoothly animates Notification Shade <-> QS media player and tracks swipe-up 1:1.
            DisposableEffect(qsMediaHost) {
                qsMediaHost.expandedMatchesParentHeight = true
                onDispose { qsMediaHost.expandedMatchesParentHeight = false }
            }
            AndroidView(
                modifier =
                    Modifier.fillMaxSize().graphicsLayer {
                        val t = ((qsExpansion() - 0.80f) / 0.16f).coerceIn(0f, 1f)
                        val smooth = t * t * (3f - 2f * t)
                        alpha = 1f - smooth
                    },
                factory = {
                    qsMediaHost.hostView.apply {
                        (parent as? ViewGroup)?.removeView(this)
                        layoutParams =
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT,
                            )
                    }
                },
                onReset = {},
            )
        }

        if (MediaControlsInComposeFlag.isEnabled) {
            val mediaViewModel: MediaViewModel =
                rememberViewModel("ZeroOneBentoMedia.vm") {
                    mediaViewModelFactory.create(
                        context = context,
                        carouselVisibility = mediaUiBehavior.carouselVisibility,
                    )
                }
            LaunchedEffect(listening) { mediaViewModel.setVisibility(listening) }

            val cards = mediaViewModel.cards
            if (cards.isNotEmpty()) {
                val pagerState = rememberPagerState(initialPage = 0) { cards.size }
                LaunchedEffect(mediaViewModel.currentIndex, cards.size) {
                    val idx = mediaViewModel.currentIndex.coerceIn(0, (cards.size - 1).coerceAtLeast(0))
                    if (!pagerState.isScrollInProgress && pagerState.currentPage != idx) {
                        pagerState.scrollToPage(idx)
                    }
                }
                LaunchedEffect(pagerState.settledPage, cards.size) {
                    val settled = pagerState.settledPage
                    if (settled < cards.size && settled != mediaViewModel.currentIndex) {
                        mediaViewModel.onCardSelected(settled)
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = cards.size > 1,
                ) { pageIndex ->
                    val card = cards.getOrNull(pageIndex) ?: return@HorizontalPager
                    ZeroOneLiveMediaCardPage(
                        card = card,
                        spec = spec,
                        pageCount = cards.size,
                        currentPage = pageIndex,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                ZeroOneLegacyOrIdleMediaCard(
                    spec = spec,
                    listening = listening,
                    onVolumeSettingsClicked = onVolumeSettingsClicked,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            // When legacy MediaHierarchyManager is guiding a transition (0f < qsExpansion < 1f),
            // let the hardware overlay player glide cleanly into/out of this slot and smoothstep
            // cross-fade our crisp Bento media card in once docked (0.80..0.98) while pausing
            // mid-drag progress ticks so frame delivery stays locked at 120fps.
            ZeroOneLegacyOrIdleMediaCard(
                spec = spec,
                listening = { listening() && (!attachLegacyHost || qsExpansion() >= 0.98f) },
                onVolumeSettingsClicked = onVolumeSettingsClicked,
                modifier =
                    Modifier.fillMaxSize().graphicsLayer {
                        alpha =
                            if (attachLegacyHost) {
                                val t = ((qsExpansion() - 0.80f) / 0.18f).coerceIn(0f, 1f)
                                t * t * (3f - 2f * t)
                            } else {
                                1f
                            }
                    },
            )
        }

        // Specular rim overlaid cleanly over both active & idle media cards
        spec.mediaCardBorder?.let { rim ->
            Box(modifier = Modifier.fillMaxSize().border(rim.width, rim.brush, shape))
        }
    }
}

@Composable
private fun ZeroOneLiveMediaCardPage(
    card: MediaCardViewModel,
    spec: ZeroOneCcStyleSpec,
    pageCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }

    fun dispatchFallbackKey(keyCode: Int) {
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    val artBitmap = remember(card.background) {
        (card.background as? SysUiIcon.Loaded)?.asImageBitmap()
    }
    val showsBackdropArt = !spec.hideMediaArtwork && !spec.useThumbnailMediaCard && artBitmap != null
    val showsSchemeTint = !spec.hideMediaArtwork && !spec.useThumbnailMediaCard && card.colorScheme != null
    val hasDarkBackdrop = showsBackdropArt || showsSchemeTint
    val schemeBg = card.colorScheme?.background ?: Color(0xFF14161D)
    val playBtnColor =
        if (hasDarkBackdrop) Color.White.copy(alpha = 0.94f)
        else spec.mediaAccentTint
    val playIconTint =
        if (hasDarkBackdrop) Color(0xFF101216)
        else contrastInkFor(playBtnColor)
    val primaryInk = if (hasDarkBackdrop) Color.White else spec.mediaContentPrimary
    val secondaryInk = if (hasDarkBackdrop) Color.White.copy(alpha = 0.80f) else spec.mediaContentSecondary
    val badgeBg = if (hasDarkBackdrop) Color.Black.copy(alpha = 0.48f) else spec.mediaContentPrimary.copy(alpha = 0.14f)

    val isPlaying = card.playPauseAction?.state == MediaSessionState.Playing

    if (spec.useMediaStrip) {
        ZeroOneLiveMediaStrip(
            card = card,
            spec = spec,
            isPlaying = isPlaying,
            onMediaKey = { dispatchFallbackKey(it) },
            modifier = modifier,
        )
        return
    }

    val playCorner by animateDpAsState(
        targetValue = if (isPlaying) 14.dp else 21.dp,
        animationSpec = tween(200),
        label = "BentoMediaPlayCorner",
    )

    val cardExpandableController =
        rememberExpandableController(color = { Color.Transparent }, shape = RoundedCornerShape(spec.mediaCorner))

    Expandable(
        controller = cardExpandableController,
        modifier = modifier,
        useModifierBasedImplementation = true,
    ) { cardExp ->
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .combinedClickable(
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            card.onClick(cardExp)
                        },
                        onLongClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            card.onLongClick()
                        },
                    )
                    .semantics { contentDescription = card.contentDescription }
        ) {
            // HyperOS uses a clean rounded-square album thumbnail over smoky glass;
            // other presets use 100% edge-to-edge album artwork + readability scrim
            // (skipped when user selected Clean Minimal in Custom QS Studio).
            if (!spec.hideMediaArtwork && !spec.useThumbnailMediaCard && artBitmap != null) {
                Image(
                    bitmap = artBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier =
                        Modifier.fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.44f),
                                    0.46f to Color.Black.copy(alpha = 0.64f),
                                    1.0f to Color.Black.copy(alpha = 0.92f),
                                )
                            )
                )
                if (spec.useContourGlow) {
                    val glowTint = card.colorScheme?.primary ?: spec.mediaAccentTint
                    Box(
                        modifier =
                            Modifier.fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to Color.Transparent,
                                        0.55f to Color.Transparent,
                                        1.0f to glowTint.copy(alpha = 0.42f),
                                    )
                                )
                    )
                }
            } else if (!spec.hideMediaArtwork && !spec.useThumbnailMediaCard && card.colorScheme != null) {
                Box(
                    modifier =
                        Modifier.fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        schemeBg.copy(alpha = 0.55f),
                                        schemeBg.copy(alpha = 0.85f),
                                    )
                                )
                            )
                )
            }

            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 13.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top Row: App icon badge (+ tiny pager dots) + Tappable Output Switcher pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (!spec.hideMediaArtwork && spec.useThumbnailMediaCard && artBitmap != null) {
                            Image(
                                bitmap = artBitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(11.dp)),
                            )
                        } else {
                            Box(
                                modifier =
                                    Modifier.size(if (spec.useThumbnailMediaCard) 42.dp else 28.dp)
                                        .clip(
                                            if (spec.useThumbnailMediaCard) RoundedCornerShape(11.dp)
                                            else CircleShape
                                        )
                                        .background(badgeBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                SysUiComposeIcon(
                                    icon = card.appIconModel.appIcon,
                                    // A tint turns an icon with its own colors into a plain disc
                                    tint =
                                        if (card.appIconModel.type == AppIconType.COLORIZED) {
                                            primaryInk
                                        } else {
                                            Color.Unspecified
                                        },
                                    modifier = Modifier.size(if (spec.useThumbnailMediaCard) 20.dp else 16.dp),
                                )
                            }
                        }
                        if (pageCount > 1) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                for (i in 0 until pageCount) {
                                    Box(
                                        modifier =
                                            Modifier.size(
                                                width = if (i == currentPage) 10.dp else 4.dp,
                                                height = 4.dp,
                                            )
                                                .clip(CircleShape)
                                                .background(
                                                    if (i == currentPage) primaryInk
                                                    else primaryInk.copy(alpha = 0.35f)
                                                )
                                    )
                                }
                            }
                        }
                    }

                    val outputController =
                        rememberExpandableController(color = { Color.Transparent }, shape = CircleShape)
                    Expandable(
                        controller = outputController,
                        useModifierBasedImplementation = true,
                    ) { outputExp ->
                        val chip = card.outputSwitcherChip
                        Row(
                            modifier =
                                Modifier.height(28.dp)
                                    .widthIn(max = 112.dp)
                                    .clip(CircleShape)
                                    .background(badgeBg)
                                    .clickable {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                        chip.onClick?.invoke(outputExp)
                                    }
                                    .padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            SysUiComposeIcon(
                                icon = chip.icon,
                                tint = primaryInk,
                                modifier = Modifier.size(14.dp),
                            )
                            val label = chip.text?.toString()?.takeIf { it.isNotBlank() }
                            if (label != null) {
                                BasicText(
                                    text = label,
                                    style =
                                        TextStyle(
                                            color = primaryInk,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Middle: Track title + artist
                Crossfade(
                    targetState = card.title to card.subtitle,
                    label = "BentoMediaMeta",
                ) { (title, subtitle) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(
                            text = title.ifBlank { "Now Playing" },
                            style =
                                TextStyle(
                                    color = primaryInk,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 17.sp,
                                ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            BasicText(
                                text = subtitle,
                                style =
                                    TextStyle(
                                        color = secondaryInk,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 14.sp,
                                    ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Bottom: Slim progress bar + balanced transport row
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val nav = card.navigation
                    if (!spec.useThumbnailMediaCard && nav is MediaNavigationViewModel.Showing) {
                        ZeroOneMediaProgressBar(
                            progress = nav.progress.coerceIn(0f, 1f),
                            activeColor =
                                when {
                                    spec.useCometMediaProgress ->
                                        card.colorScheme?.primary ?: Color(0xFF7EC8FF)
                                    spec.useWavyMediaProgress -> Color(0xFFEADDFF)
                                    else -> primaryInk.copy(alpha = 0.92f)
                                },
                            trackColor = primaryInk.copy(alpha = 0.24f),
                            wavy = spec.useWavyMediaProgress,
                            comet = spec.useCometMediaProgress,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val leftAction = nav.left as? MediaSecondaryActionViewModel.Action
                        MediaTransportIconButton(
                            iconRes = R.drawable.ic_media_prev,
                            tint = primaryInk.copy(alpha = 0.92f),
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                leftAction?.onClick?.invoke()
                                    ?: dispatchFallbackKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                            },
                        )

                        Box(
                            modifier =
                                Modifier.size(
                                        width = if (spec.useThumbnailMediaCard) 38.dp else 48.dp,
                                        height = 38.dp,
                                    )
                                    .clip(RoundedCornerShape(playCorner))
                                    .then(
                                        if (spec.useThumbnailMediaCard) Modifier
                                        else Modifier.background(playBtnColor)
                                    )
                                    .clickable {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                        card.playPauseAction?.onClick?.invoke()
                                            ?: dispatchFallbackKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                                    },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter =
                                    safePainterResource(
                                        if (isPlaying) R.drawable.ic_qs_media_pause
                                        else R.drawable.ic_qs_media_play
                                    ),
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = if (spec.useThumbnailMediaCard) primaryInk else playIconTint,
                                modifier = Modifier.size(if (spec.useThumbnailMediaCard) 24.dp else 20.dp),
                            )
                        }

                        val rightAction = nav.right as? MediaSecondaryActionViewModel.Action
                        MediaTransportIconButton(
                            iconRes = R.drawable.ic_media_next,
                            tint = primaryInk.copy(alpha = 0.88f),
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                rightAction?.onClick?.invoke()
                                    ?: dispatchFallbackKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Fallback live media card backed directly by [MediaSessionTrackHelper] for legacy media pipeline
 * mode (or when ReMedia carousel has no cards), seamlessly dropping to idle state when silent.
 */
@Composable
private fun ZeroOneLegacyOrIdleMediaCard(
    spec: ZeroOneCcStyleSpec,
    listening: () -> Boolean,
    onVolumeSettingsClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val helper = remember(context) { MediaSessionTrackHelper.getInstance(context) }
    var revision by remember { mutableIntStateOf(0) }
    var progressTick by remember { mutableIntStateOf(0) }

    DisposableEffect(helper) {
        val listener =
            object : MediaSessionTrackHelper.MediaMetadataListener {
                override fun onMediaMetadataChanged() {
                    view.post { revision++ }
                }

                override fun onPlaybackStateChanged() {
                    view.post { revision++ }
                }
            }
        helper.addMediaMetadataListener(listener)
        onDispose { helper.removeMediaMetadataListener(listener) }
    }

    val controller = remember(revision) { helper.getCurrentMediaController() }
    val metadata = remember(revision) { helper.getCurrentMediaMetadata() }
    val playbackState = remember(revision) { helper.getMediaControllerPlaybackState() }
    val title = remember(metadata) {
        metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
    }
    val artist = remember(metadata) {
        metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
    }
    val artBitmap: Bitmap? = remember(metadata) { helper.getMediaBitmap() }

    if (controller == null || (title.isBlank() && artBitmap == null)) {
        ZeroOneIdleMediaCardContent(
            spec = spec,
            onOutputClick = onVolumeSettingsClicked,
            modifier = modifier,
        )
        return
    }

    val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
    val durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    LaunchedEffect(isPlaying, durationMs, listening) {
        if (!isPlaying || durationMs <= 0L) return@LaunchedEffect
        while (true) {
            delay(1000L)
            if (listening()) {
                progressTick++
            }
        }
    }
    val progress =
        remember(playbackState, durationMs, isPlaying, progressTick) {
            if (durationMs > 0L && playbackState != null) {
                val basePos = playbackState.position.coerceAtLeast(0L)
                val livePos =
                    if (isPlaying && playbackState.lastPositionUpdateTime > 0L) {
                        val delta =
                            (SystemClock.elapsedRealtime() - playbackState.lastPositionUpdateTime)
                                .coerceAtLeast(0L)
                        basePos + (delta * playbackState.playbackSpeed).toLong()
                    } else {
                        basePos
                    }
                (livePos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                -1f
            }
        }

    val appIconBitmap = remember(controller.packageName) {
        runCatching {
            context.packageManager.getApplicationIcon(controller.packageName).toBitmap(48, 48).asImageBitmap()
        }.getOrNull()
    }

    if (spec.useMediaStrip) {
        ZeroOneMediaStrip(
            text = if (artist.isBlank()) title else "$title · $artist",
            spec = spec,
            ink = spec.mediaContentPrimary,
            isPlaying = isPlaying,
            onOutputClick = onVolumeSettingsClicked,
            onPrevious = { controller.transportControls.skipToPrevious() },
            onPlayPause = {
                if (isPlaying) controller.transportControls.pause()
                else controller.transportControls.play()
            },
            onNext = { controller.transportControls.skipToNext() },
            modifier = modifier,
        )
        return
    }

    val showsBackdropArt = !spec.hideMediaArtwork && !spec.useThumbnailMediaCard && artBitmap != null
    val primaryInk = if (showsBackdropArt) Color.White else spec.mediaContentPrimary
    val secondaryInk = if (showsBackdropArt) Color.White.copy(alpha = 0.80f) else spec.mediaContentSecondary
    val badgeBg = if (showsBackdropArt) Color.Black.copy(alpha = 0.48f) else spec.mediaContentPrimary.copy(alpha = 0.14f)
    val playBtnColor = if (showsBackdropArt) Color.White.copy(alpha = 0.94f) else spec.mediaAccentTint
    val playIconTint = if (showsBackdropArt) Color(0xFF101216) else contrastInkFor(playBtnColor)
    val playCorner by animateDpAsState(
        targetValue = if (isPlaying) 14.dp else 21.dp,
        animationSpec = tween(200),
        label = "LegacyMediaPlayCorner",
    )

    Box(
        modifier =
            modifier
                .thenIf(showsBackdropArt) { Modifier.background(Color(0xFF12141B)) }
                .clickable {
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                runCatching {
                    val opts =
                        BroadcastOptions.makeBasic().apply {
                            isInteractive = true
                            pendingIntentBackgroundActivityStartMode =
                                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                        }
                    controller.sessionActivity?.send(context, 0, null, null, null, null, opts.toBundle())
                }
            }
    ) {
        if (!spec.hideMediaArtwork && !spec.useThumbnailMediaCard && artBitmap != null) {
            Image(
                bitmap = remember(artBitmap) { artBitmap.asImageBitmap() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.44f),
                                0.46f to Color.Black.copy(alpha = 0.64f),
                                1.0f to Color.Black.copy(alpha = 0.92f),
                            )
                        )
            )
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!spec.hideMediaArtwork && spec.useThumbnailMediaCard && artBitmap != null) {
                    Image(
                        bitmap = remember(artBitmap) { artBitmap.asImageBitmap() },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(11.dp)),
                    )
                } else {
                    Box(
                        modifier =
                            Modifier.size(if (spec.useThumbnailMediaCard && !spec.hideMediaArtwork) 42.dp else 28.dp)
                                .clip(
                                    if (spec.useThumbnailMediaCard && !spec.hideMediaArtwork)
                                        RoundedCornerShape(11.dp)
                                    else CircleShape
                                )
                                .background(badgeBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (appIconBitmap != null) {
                            Image(
                                bitmap = appIconBitmap,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp).clip(CircleShape),
                            )
                        } else {
                            Icon(
                                painter = safePainterResource(R.drawable.ic_music_note),
                                contentDescription = null,
                                tint = primaryInk,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }

                Box(
                    modifier =
                        Modifier.size(28.dp)
                            .clip(CircleShape)
                            .background(badgeBg)
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onVolumeSettingsClicked()
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = safePainterResource(R.drawable.ic_media_home_devices),
                        contentDescription = "Audio output",
                        tint = primaryInk,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(
                    text = title.ifBlank { "Now Playing" },
                    style =
                        TextStyle(
                            color = primaryInk,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 17.sp,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (artist.isNotBlank()) {
                    BasicText(
                        text = artist,
                        style =
                            TextStyle(
                                color = secondaryInk,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 14.sp,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (progress >= 0f) {
                    ZeroOneMediaProgressBar(
                        progress = progress,
                        activeColor =
                            when {
                                spec.useCometMediaProgress -> spec.mediaAccentTint
                                spec.useWavyMediaProgress -> Color(0xFFEADDFF)
                                else -> primaryInk.copy(alpha = 0.92f)
                            },
                        trackColor = primaryInk.copy(alpha = 0.24f),
                        wavy = spec.useWavyMediaProgress,
                        comet = spec.useCometMediaProgress,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MediaTransportIconButton(
                        iconRes = R.drawable.ic_media_prev,
                        tint = primaryInk.copy(alpha = 0.88f),
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            controller.transportControls.skipToPrevious()
                        },
                    )
                    Box(
                        modifier =
                            Modifier.size(width = 48.dp, height = 38.dp)
                                .clip(RoundedCornerShape(playCorner))
                                .background(playBtnColor)
                                .clickable {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    if (isPlaying) controller.transportControls.pause()
                                    else controller.transportControls.play()
                                },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter =
                                safePainterResource(
                                    if (isPlaying) R.drawable.ic_qs_media_pause
                                    else R.drawable.ic_qs_media_play
                                ),
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = playIconTint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    MediaTransportIconButton(
                        iconRes = R.drawable.ic_media_next,
                        tint = primaryInk.copy(alpha = 0.88f),
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            controller.transportControls.skipToNext()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ZeroOneIdleMediaCardContent(
    spec: ZeroOneCcStyleSpec,
    onOutputClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }

    fun sendMediaKey(keyCode: Int) {
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    if (spec.useMediaStrip) {
        ZeroOneMediaStrip(
            text = "Not playing",
            spec = spec,
            ink = spec.mediaContentSecondary,
            isPlaying = false,
            onOutputClick = onOutputClick,
            onPrevious = { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) },
            onPlayPause = { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) },
            onNext = { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) },
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Top row: album art placeholder + audio output icon
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier.size(if (spec.useContourGlow) 38.dp else 34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(spec.mediaContentPrimary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = safePainterResource(R.drawable.ic_music_note),
                    contentDescription = null,
                    tint = spec.mediaContentSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(
                modifier =
                    Modifier.size(28.dp)
                        .clip(CircleShape)
                        .background(spec.mediaContentPrimary.copy(alpha = 0.10f))
                        .clickable {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            onOutputClick()
                        },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = safePainterResource(R.drawable.ic_media_home_devices),
                    contentDescription = "Audio output",
                    tint = spec.mediaContentPrimary.copy(alpha = 0.85f),
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        val cleanIdleCard = spec.useContourGlow || spec.useThumbnailMediaCard
        // Middle: idle label
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                text = "Not playing",
                style =
                    TextStyle(
                        color = if (cleanIdleCard) spec.mediaContentSecondary else spec.mediaContentPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = if (cleanIdleCard) FontWeight.Medium else FontWeight.SemiBold,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!cleanIdleCard) {
                BasicText(
                    text = "Tap play to resume",
                    style =
                        TextStyle(
                            color = spec.mediaContentSecondary,
                            fontSize = 11.5.sp,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Bottom: prev / play pill / next controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MediaTransportIconButton(
                iconRes = R.drawable.ic_media_prev,
                tint = spec.mediaContentSecondary,
                onClick = { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) },
            )
            Box(
                modifier =
                    Modifier.size(width = if (cleanIdleCard) 36.dp else 48.dp, height = 36.dp)
                        .clip(CircleShape)
                        .then(
                            if (cleanIdleCard) Modifier
                            else Modifier.background(spec.mediaContentPrimary.copy(alpha = 0.14f))
                        )
                        .clickable { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = safePainterResource(R.drawable.ic_qs_media_play),
                    contentDescription = "Play",
                    tint = if (cleanIdleCard) spec.mediaContentSecondary else spec.mediaContentPrimary,
                    modifier = Modifier.size(if (spec.useThumbnailMediaCard) 23.dp else 20.dp),
                )
            }
            MediaTransportIconButton(
                iconRes = R.drawable.ic_media_next,
                tint = spec.mediaContentSecondary,
                onClick = { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) },
            )
        }
    }
}

@Composable
internal fun MediaTransportIconButton(
    iconRes: Int,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = safePainterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun ZeroOneMediaProgressBar(
    progress: Float,
    activeColor: Color,
    trackColor: Color,
    wavy: Boolean,
    comet: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val clamped = progress.coerceIn(0f, 1f)
    if (comet) {
        // ColorOS 17 Living Flow comet-tail luminous progress bar
        Canvas(modifier = modifier.fillMaxWidth().height(10.dp)) {
            val midY = size.height / 2f
            val trackH = 3.dp.toPx()
            val endX = (size.width * clamped).coerceIn(0f, size.width)

            // Frosted background rail
            drawLine(
                color = trackColor,
                start = Offset(trackH / 2f, midY),
                end = Offset(size.width - trackH / 2f, midY),
                strokeWidth = trackH,
                cap = StrokeCap.Round,
            )

            if (endX > trackH) {
                val glowRadius = 9.dp.toPx()
                // Soft comet wake aura behind the tip
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.65f),
                            activeColor.copy(alpha = 0.42f),
                            Color.Transparent,
                        ),
                        center = Offset(endX, midY),
                        radius = glowRadius,
                    ),
                    radius = glowRadius,
                    center = Offset(endX, midY),
                )
                // Luminous gradient comet beam tapering toward the hot white tip
                drawLine(
                    brush = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to activeColor.copy(alpha = 0.55f),
                            0.65f to activeColor.copy(alpha = 0.95f),
                            1.0f to Color.White,
                        ),
                        startX = 0f,
                        endX = endX,
                    ),
                    start = Offset(trackH / 2f, midY),
                    end = Offset(endX, midY),
                    strokeWidth = 3.6.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                // Crisp luminous comet core head
                drawCircle(
                    color = Color.White,
                    radius = 2.4.dp.toPx(),
                    center = Offset(endX, midY),
                )
            }
        }
        return
    }
    if (!wavy) {
        Box(
            modifier =
                modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(trackColor)
        ) {
            Box(
                modifier =
                    Modifier.fillMaxWidth(clamped)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(activeColor)
            )
        }
        return
    }

    // M3 Expressive wavy squiggle progress bar + vertical pill playhead
    Canvas(modifier = modifier.fillMaxWidth().height(12.dp)) {
        val midY = size.height / 2f
        val strokePx = 2.6.dp.toPx()
        val ampPx = 2.6.dp.toPx()
        val waveLenPx = 14.dp.toPx()
        val endX = (size.width * clamped).coerceIn(0f, size.width)

        if (endX > strokePx) {
            val path = Path().apply {
                moveTo(0f, midY)
                var x = 0f
                val step = 2f
                while (x <= endX) {
                    val phase = (x / waveLenPx) * (2.0 * PI)
                    val y = midY + (sin(phase).toFloat() * ampPx)
                    lineTo(x, y)
                    x += step
                }
            }
            drawPath(
                path = path,
                color = activeColor,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }

        val trackStart = (endX + 5.dp.toPx()).coerceAtMost(size.width)
        if (trackStart < size.width) {
            drawLine(
                color = trackColor,
                start = Offset(trackStart, midY),
                end = Offset(size.width, midY),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
        }

        val headW = 3.2.dp.toPx()
        val headH = size.height * 0.85f
        drawRoundRect(
            color = Color.White,
            topLeft = Offset((endX - headW / 2f).coerceIn(0f, size.width - headW), (size.height - headH) / 2f),
            size = Size(headW, headH),
            cornerRadius = CornerRadius(headW / 2f, headW / 2f),
        )
    }
}

@Composable
internal fun ZeroOneControlCenterTile(
    tile: TileViewModel,
    spec: ZeroOneCcStyleSpec,
    tileSize: Dp,
    showLabel: Boolean,
    detailsViewModel: DetailsViewModel?,
    modifier: Modifier = Modifier,
    tileWidth: Dp = tileSize,
    inlinePillLabel: Boolean = false,
    labelInside: Boolean = false,
) {
    LocalConfiguration.current
    val resources = LocalResources.current
    val view = LocalView.current
    val uiState by
        produceState(tile.currentState.toUiState(resources), tile, resources) {
            tile.state.collect { value = it.toUiState(resources) }
        }
    val icon by
        produceState(tile.currentState.toIconProvider(), tile) {
            tile.state.collect { value = it.toIconProvider() }
        }

    val isActive = uiState.visualState == STATE_ACTIVE
    val isInactive = uiState.visualState == STATE_INACTIVE
    val isDualTarget = uiState.handlesToggleClick
    val isClickable = uiState.handlesMainClick
    val interactionSource = remember { MutableInteractionSource() }

    // Authentic HyperOS 3 elastic micro-pop when toggling circular tiles
    val hyperPopScale = remember { Animatable(1f) }
    var lastActiveState by remember { mutableIntStateOf(uiState.visualState) }
    LaunchedEffect(uiState.visualState, spec.useSemanticHyperOsAccents) {
        if (spec.useSemanticHyperOsAccents && uiState.visualState != lastActiveState) {
            lastActiveState = uiState.visualState
            hyperPopScale.snapTo(0.90f)
            hyperPopScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.48f, stiffness = 520f),
            )
        } else {
            lastActiveState = uiState.visualState
        }
    }

    val isNothingRedActive = spec.isNothingLayout && isActive && isNothingRedSpotlightTile(tile.spec.spec)
    val targetBg =
        when {
            isNothingRedActive -> Color(0xFFD71920)
            isActive -> spec.tileActiveBg
            isInactive -> spec.tileInactiveBg
            else -> spec.tileUnavailableBg
        }
    val animatedBg by animateColorAsState(targetBg, tween(180), label = "CcTileBg")
    val bgBrush =
        when {
            isNothingRedActive -> null
            isActive -> spec.tileActiveBrush
            isInactive -> spec.tileInactiveBrush
            else -> null
        }
    val borderSpec =
        when {
            isNothingRedActive -> null
            isActive -> spec.tileActiveBorder
            isInactive -> spec.tileInactiveBorder
            else -> null
        }
    val resolvedActiveTileIcon =
        when {
            isNothingRedActive -> Color.White
            spec.useSemanticHyperOsAccents ->
                resolveHyperOsSemanticAccent(tile.spec.spec, fallback = spec.tileActiveIcon)
            else -> spec.tileActiveIcon
        }
    val iconTint by
        animateColorAsState(
            when {
                isActive -> resolvedActiveTileIcon
                isInactive -> spec.tileInactiveIcon
                else -> spec.tileUnavailableIcon
            },
            tween(180),
            label = "CcTileIconTint",
        )

    val resolvedShape =
        if (spec.tileActiveCorner != null && spec.tileInactiveCorner != null) {
            val maxCorner = tileSize / 2f
            val animatedCorner by
                animateDpAsState(
                    targetValue =
                        if (isActive) spec.tileActiveCorner.coerceAtMost(maxCorner)
                        else spec.tileInactiveCorner.coerceAtMost(maxCorner),
                    animationSpec = spring(dampingRatio = 0.66f, stiffness = 420f),
                    label = "CcTileCornerMorph",
                )
            RoundedCornerShape(animatedCorner)
        } else {
            spec.tileShape
        }

    val shadowColor =
        if (isActive && spec.activeTileShadowColor != Color.Transparent) {
            spec.activeTileShadowColor
        } else {
            spec.cardAmbientShadowColor
        }

    // Dedicated local ExpandableController so activity/dialog transitions expand directly from
    // this tile's exact bounds rather than a stale always-composed QQS tile.
    val expandableController =
        rememberExpandableController(color = { animatedBg }, shape = resolvedShape)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Expandable(
            controller = expandableController,
            modifier =
                Modifier.width(tileWidth).height(tileSize)
                    .thenIf(spec.useSemanticHyperOsAccents) {
                        Modifier.graphicsLayer {
                            scaleX = hyperPopScale.value
                            scaleY = hyperPopScale.value
                        }
                    }
                    .thenIf(spec.cardShadowElevation > 0.dp) {
                        Modifier.shadow(
                            elevation = spec.cardShadowElevation,
                            shape = resolvedShape,
                            ambientColor = shadowColor,
                            spotColor = shadowColor,
                        )
                    }
                    .dualShadePress(interactionSource)
                    .dualShadeControlGesture()
                    .clip(resolvedShape)
                    .then(
                        if (bgBrush != null) Modifier.background(bgBrush, resolvedShape)
                        else Modifier.background(animatedBg, resolvedShape)
                    )
                    .thenIf(borderSpec != null) {
                        Modifier.border(borderSpec!!.width, borderSpec.brush, resolvedShape)
                    },
            useModifierBasedImplementation = true,
        ) { exp ->
            val onClick = {
                if (isClickable) {
                    view.performHapticFeedback(
                        if (isActive) HapticFeedbackConstants.TOGGLE_OFF
                        else HapticFeedbackConstants.TOGGLE_ON
                    )
                    if (isDualTarget) {
                        tile.toggleClick()
                    } else {
                        val hasDetails =
                            QsDetailedView.isEnabled &&
                                detailsViewModel?.onTileClicked(tile.spec) == true
                        if (!hasDetails) {
                            tile.mainClick(exp)
                        }
                    }
                }
            }
            val onLongClick: (() -> Unit)? =
                when {
                    isDualTarget && isClickable -> {
                        {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            val hasDetails =
                                QsDetailedView.isEnabled &&
                                    detailsViewModel?.onTileClicked(tile.spec) == true
                            if (!hasDetails) {
                                tile.mainClick(exp)
                            }
                        }
                    }
                    uiState.handlesSettingsClick -> {
                        {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            tile.settingsClick(exp)
                        }
                    }
                    else -> null
                }

            if (inlinePillLabel) {
                val inlineLabelColor =
                    when {
                        isNothingRedActive -> Color.White
                        isActive -> contrastInkFor(targetBg)
                        isInactive -> spec.tileInactiveIcon
                        else -> spec.tileUnavailableIcon
                    }
                Row(
                    modifier =
                        Modifier.fillMaxSize()
                            .combinedClickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = onClick,
                                onLongClick = onLongClick,
                            )
                            .semantics {
                                contentDescription = uiState.accessibilityUiState.contentDescription
                                stateDescription = uiState.accessibilityUiState.stateDescription
                                role = Role.Switch
                            }
                            .padding(horizontal = if (tileWidth >= 140.dp) 14.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (tileWidth >= 140.dp) 10.dp else 7.dp),
                ) {
                    SmallTileContent(
                        iconProvider = { resolveTileIcon(icon, tile, uiState, spec) },
                        color = iconTint,
                        size = { if (tileWidth >= 140.dp) 22.dp else 19.dp },
                    )
                    BasicText(
                        text = uiState.label,
                        style =
                            TextStyle(
                                color = inlineLabelColor,
                                fontSize = if (tileWidth >= 140.dp) 13.sp else 11.sp,
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                lineHeight = if (tileWidth >= 140.dp) 15.sp else 12.5.sp,
                            ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Box(
                    modifier =
                        Modifier.fillMaxSize()
                            .combinedClickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = onClick,
                                onLongClick = onLongClick,
                            )
                            .semantics {
                                contentDescription = uiState.accessibilityUiState.contentDescription
                                stateDescription = uiState.accessibilityUiState.stateDescription
                                role = Role.Switch
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    if (labelInside) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SmallTileContent(
                                iconProvider = { resolveTileIcon(icon, tile, uiState, spec) },
                                color = iconTint,
                                size = { 25.dp },
                            )
                            BasicText(
                                text = uiState.label,
                                style =
                                    TextStyle(
                                        color = iconTint,
                                        fontSize = 11.5.sp,
                                        fontWeight =
                                            if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 14.sp,
                                    ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        SmallTileContent(
                            iconProvider = { resolveTileIcon(icon, tile, uiState, spec) },
                            color = iconTint,
                            size = { 25.dp },
                        )
                    }
                }
            }
        }

        if (showLabel && !inlinePillLabel && !labelInside) {
            BasicText(
                text = uiState.label,
                style =
                    TextStyle(
                        color = spec.tileLabelColor,
                        fontSize = 11.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        lineHeight = 13.sp,
                    ),
                maxLines = if (spec.twoLineTileLabels) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 1.dp),
            )
        }
    }
}

@Composable
internal fun ZeroOneControlCenterFooter(
    spec: ZeroOneCcStyleSpec,
    pagerState: PagerState,
    pageCount: Int,
    showEditButton: Boolean,
    onEditClick: () -> Unit,
    telemetryMode: Int = 0,
    listening: () -> Boolean = { true },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val editLabel = stringResource(R.string.qs_edit_edit_tab)
    val editShape = RoundedCornerShape(spec.footerEditCorner)

    val telemetryText by produceState(initialValue = "", telemetryMode, listening()) {
        if (telemetryMode <= 0 || !listening()) {
            value = ""
            return@produceState
        }
        val parts = mutableListOf<String>()
        if (telemetryMode == 1 || telemetryMode == 3) {
            val batt = runCatching {
                context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }.getOrNull()
            val tempC = (batt?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
            if (tempC > 0f) parts.add(String.format(Locale.US, "%.1f°C", tempC))
        }
        if (telemetryMode == 2 || telemetryMode == 3) {
            val am = context.getSystemService(ActivityManager::class.java)
            val mi = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(mi)
            val freeGb = mi.availMem / (1024f * 1024f * 1024f)
            if (freeGb > 0f) parts.add(String.format(Locale.US, "%.1f GB", freeGb))
        }
        value = parts.joinToString(" · ")
    }

    val centerEdit = spec.centerEditFooter && pageCount <= 1 && telemetryText.isEmpty()

    Row(
        modifier = modifier.defaultMinSize(minHeight = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (centerEdit) Arrangement.Center else Arrangement.SpaceBetween,
    ) {
        // Left: Optional Live Telemetry Pill (Battery Temp / Free RAM) or balance spacer
        if (!centerEdit) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (telemetryText.isNotEmpty()) {
                    Box(
                        modifier =
                            Modifier.height(34.dp)
                                .clip(CircleShape)
                                .background(spec.footerPillBg, CircleShape)
                                .thenIf(spec.footerPillBorder != null) {
                                    Modifier.border(
                                        spec.footerPillBorder!!.width,
                                        spec.footerPillBorder.brush,
                                        CircleShape,
                                    )
                                }
                                .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = telemetryText,
                            style =
                                TextStyle(
                                    color = spec.footerIconTint,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Center: Animated capsule page dots pill
        if (pageCount > 1) {
            Row(
                modifier =
                    Modifier.dualShadeControlGesture()
                        .clip(CircleShape)
                        .background(spec.footerPillBg)
                        .thenIf(spec.footerPillBorder != null) {
                            Modifier.border(
                                spec.footerPillBorder!!.width,
                                spec.footerPillBorder.brush,
                                CircleShape,
                            )
                        }
                        .clickable {
                            val next = (pagerState.currentPage + 1) % pageCount
                            scope.launch { pagerState.animateScrollToPage(next) }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (i in 0 until pageCount) {
                    val selected = pagerState.currentPage == i
                    val dotWidth by
                        animateDpAsState(
                            targetValue = if (selected) 14.dp else 6.dp,
                            label = "CcPagerDotWidth",
                        )
                    val dotColor by
                        animateColorAsState(
                            targetValue =
                                if (selected) spec.footerDotActive else spec.footerDotInactive,
                            label = "CcPagerDotColor",
                        )
                    Box(
                        modifier =
                            Modifier.height(6.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(dotColor)
                    )
                }
            }
        }

        // Right (or dead-center when preset uses HyperOS 3 centered Edit pill)
        Box(
            modifier = if (centerEdit) Modifier else Modifier.weight(1f),
            contentAlignment = if (centerEdit) Alignment.Center else Alignment.CenterEnd,
        ) {
            if (showEditButton) {
                Box(
                    modifier =
                        Modifier.defaultMinSize(minWidth = 64.dp, minHeight = 44.dp)
                            .dualShadeControlGesture()
                            .sysuiResTag("qs_edit_mode_button")
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onEditClick()
                            }
                            .semantics {
                                contentDescription = editLabel
                                role = Role.Button
                            },
                    contentAlignment = if (centerEdit) Alignment.Center else Alignment.CenterEnd,
                ) {
                    Box(
                        modifier =
                            Modifier.height(34.dp)
                                .thenIf(spec.cardShadowElevation > 0.dp) {
                                    Modifier.shadow(
                                        elevation = spec.cardShadowElevation * 0.7f,
                                        shape = editShape,
                                        ambientColor = spec.cardAmbientShadowColor,
                                        spotColor = spec.cardAmbientShadowColor,
                                    )
                                }
                                .clip(editShape)
                                .background(spec.footerPillBg, editShape)
                                .thenIf(spec.footerPillBorder != null) {
                                    Modifier.border(
                                        spec.footerPillBorder!!.width,
                                        spec.footerPillBorder.brush,
                                        editShape,
                                    )
                                }
                                .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText(
                            text = editLabel,
                            style =
                                TextStyle(
                                    color = spec.footerIconTint,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.2.sp,
                                ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact native ZeroOne QS Widget card styled with the active [ZeroOneCcStyleSpec].
 * Never duplicates AOSP's QS header date or battery percentage; instead provides genuinely
 * additive system glance info in 3 user-selectable modes:
 *   1 = Live Power & Thermal (Watts/Voltage · Uptime · Temp · Free RAM)
 *   2 = Agenda & Next Alarm (Upcoming Calendar event within 48h + Next Alarm pill)
 *   3 = Network & Storage (Wi-Fi link speed / band / RSSI + Free Storage)
 * Refreshes only while QS is visible (zero idle drain).
 */
@Composable
internal fun ZeroOneDateAlarmWidgetCard(
    mode: Int,
    spec: ZeroOneCcStyleSpec,
    listening: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(spec.mediaCorner)
    val info by produceState(initialValue = Triple("", "", ""), mode, listening()) {
        if (!listening()) return@produceState
        while (true) {
            value = when (mode) {
                2 -> readAgendaAndAlarmWidget(context)
                3 -> readNetworkAndStorageWidget(context)
                else -> readPowerAndThermalWidget(context)
            }
            // Power/thermal refreshes every 2s while QS is open; agenda/network every 10s
            delay(if (mode == 1) 2000L else 10_000L)
        }
    }

    Row(
        modifier =
            modifier
                .dualShadeControlGesture()
                .clip(shape)
                .then(
                    if (spec.mediaCardBrush != null) Modifier.background(spec.mediaCardBrush, shape)
                    else Modifier.background(spec.mediaCardBg, shape)
                )
                .thenIf(spec.mediaCardBorder != null) {
                    Modifier.border(spec.mediaCardBorder!!.width, spec.mediaCardBorder.brush, shape)
                }
                .clickable {
                    runCatching {
                        context.getSystemService(StatusBarManager::class.java)?.collapsePanels()
                    }
                    when (mode) {
                        2 -> {
                            runCatching {
                                val intent = Intent(Intent.ACTION_MAIN)
                                    .addCategory(Intent.CATEGORY_APP_CALENDAR)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            }.onFailure {
                                runCatching {
                                    context.startActivity(
                                        Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        }
                        3 -> {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                        else -> {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    }
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BasicText(
                text = info.first.ifEmpty { "ZeroOne" },
                style =
                    TextStyle(
                        color = spec.mediaContentPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (info.second.isNotEmpty()) {
                BasicText(
                    text = info.second,
                    style =
                        TextStyle(
                            color = spec.mediaContentSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (info.third.isNotEmpty()) {
            Box(
                modifier =
                    Modifier.clip(CircleShape)
                        .background(spec.mediaAccentTint.copy(alpha = 0.22f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                BasicText(
                    text = info.third,
                    style =
                        TextStyle(
                            color = spec.mediaContentPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    maxLines = 1,
                )
            }
        }
    }
}

private fun readPowerAndThermalWidget(context: Context): Triple<String, String, String> {
    val battIntent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val bm = context.getSystemService(BatteryManager::class.java)
    val status = battIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val voltageMv = battIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
    val voltageV = if (voltageMv > 100) voltageMv / 1000.0 else 0.0
    val tempC = (battIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
    val rawCurrentUa = runCatching {
        bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
    }.getOrDefault(Int.MIN_VALUE)
    val currentMa = if (rawCurrentUa != Int.MIN_VALUE && rawCurrentUa != 0) {
        val absVal = abs(rawCurrentUa)
        // Guard against kernels reporting mA instead of uA
        if (absVal > 20_000) absVal / 1000.0 else absVal.toDouble()
    } else {
        0.0
    }
    val watts = if (currentMa > 0.0 && voltageV > 0.0) (currentMa / 1000.0) * voltageV else 0.0

    val title = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> {
            if (watts >= 0.5) String.format(Locale.US, "⚡ Charging · +%.1fW", watts)
            else "⚡ Charging"
        }
        BatteryManager.BATTERY_STATUS_FULL -> "⚡ Fully Charged"
        else -> {
            if (watts >= 0.2) String.format(Locale.US, "Power · -%.1fW", watts)
            else "Power & Thermal"
        }
    }

    val uptimeSec = SystemClock.elapsedRealtime() / 1000L
    val upDays = uptimeSec / 86400
    val upHours = (uptimeSec % 86400) / 3600
    val upMins = (uptimeSec % 3600) / 60
    val upStr = when {
        upDays > 0 -> "${upDays}d ${upHours}h"
        upHours > 0 -> "${upHours}h ${upMins}m"
        else -> "${upMins}m"
    }
    val subtitle = buildString {
        if (voltageV > 0.0) append(String.format(Locale.US, "%.2fV", voltageV))
        if (currentMa > 1.0) {
            if (isNotEmpty()) append(" · ")
            append(String.format(Locale.US, "%.0f mA", currentMa))
        }
        if (isNotEmpty()) append(" · ")
        append("Up $upStr")
    }

    val am = context.getSystemService(ActivityManager::class.java)
    val memInfo = ActivityManager.MemoryInfo()
    val freeGb = runCatching {
        am?.getMemoryInfo(memInfo)
        memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
    }.getOrDefault(0.0)

    val pill = buildString {
        if (tempC > 0f) append(String.format(Locale.US, "%.1f°C", tempC))
        if (freeGb > 0.1) {
            if (isNotEmpty()) append(" · ")
            append(String.format(Locale.US, "%.1f GB", freeGb))
        }
    }
    return Triple(title, subtitle, pill)
}

private fun readAgendaAndAlarmWidget(context: Context): Triple<String, String, String> {
    val nowMs = System.currentTimeMillis()
    val horizonMs = nowMs + 48L * 3600L * 1000L

    var eventTitle = ""
    var eventTime = ""
    runCatching {
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        android.content.ContentUris.appendId(builder, nowMs)
        android.content.ContentUris.appendId(builder, horizonMs)
        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.ALL_DAY,
        )
        context.contentResolver.query(
            builder.build(),
            projection,
            "${CalendarContract.Instances.BEGIN} >= ?",
            arrayOf(nowMs.toString()),
            "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                eventTitle = cursor.getString(0).orEmpty().trim()
                val beginMs = cursor.getLong(1)
                val allDay = cursor.getInt(2) == 1
                eventTime = if (allDay) {
                    SimpleDateFormat("EEE, d MMM · All day", Locale.getDefault()).format(Date(beginMs))
                } else {
                    SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(beginMs))
                }
            }
        }
    }

    val am = context.getSystemService(AlarmManager::class.java)
    val nextAlarm = runCatching { am?.nextAlarmClock }.getOrNull()
    val alarmPill = if (nextAlarm != null && nextAlarm.triggerTime > 0L) {
        "⏰ " + SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(nextAlarm.triggerTime))
    } else {
        "No alarm"
    }

    val title = eventTitle.ifEmpty {
        if (nextAlarm != null && nextAlarm.triggerTime > 0L) "No upcoming events"
        else "Agenda & Alarms"
    }
    val sub = eventTime.ifEmpty { "Tap to open Calendar" }
    return Triple(title, sub, alarmPill)
}

private fun readNetworkAndStorageWidget(context: Context): Triple<String, String, String> {
    val wm = context.getSystemService(WifiManager::class.java)
    @Suppress("DEPRECATION")
    val wifiInfo = runCatching { wm?.connectionInfo }.getOrNull()
    val rawSsid = wifiInfo?.ssid?.trim('"').orEmpty()
    val connected = wifiInfo != null && wifiInfo.networkId != -1 && rawSsid.isNotEmpty() && rawSsid != "<unknown ssid>"

    val title = if (connected) "Wi-Fi · $rawSsid" else "Wi-Fi Disconnected"
    val sub = if (connected && wifiInfo != null) {
        val speed = wifiInfo.linkSpeed
        val freq = wifiInfo.frequency
        val band = when {
            freq >= 5925 -> "6 GHz"
            freq >= 4900 -> "5 GHz"
            freq >= 2400 -> "2.4 GHz"
            else -> ""
        }
        val rssi = wifiInfo.rssi
        buildString {
            if (speed > 0) append("$speed Mbps")
            if (band.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append(band)
            }
            if (rssi in -120..-1) {
                if (isNotEmpty()) append(" · ")
                append("$rssi dBm")
            }
        }.ifEmpty { "Connected" }
    } else {
        "Tap for Internet settings"
    }

    val freeStorageGb = runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
    }.getOrDefault(0.0)
    val pill = if (freeStorageGb > 0.1) {
        String.format(Locale.US, "%.0f GB free", freeStorageGb)
    } else {
        ""
    }
    return Triple(title, sub, pill)
}

/**
 * Authentic HyperOS 3 Smart Hub / Connected Devices quick strip positioned between the Bento row
 * and the 4-column tile grid. Every slot is wired to real live Android system controls:
 * 1. Audio Output / Active Bluetooth audio device (live AudioManager check -> Output Switcher)
 * 2. Smart Home / Device Controls (live `controls` tile or native SystemUI ControlsActivity)
 * 3. Screen Cast / Wireless Display (live `cast` tile or Settings.ACTION_CAST_SETTINGS)
 * 4. More Connected Devices `•••` (live `bt` tile detail dialog or Bluetooth Settings)
 */
@Composable
private fun ZeroOneHyperOsSmartHubStrip(
    spec: ZeroOneCcStyleSpec,
    allTiles: List<TileViewModel>,
    detailsViewModel: DetailsViewModel?,
    onMediaOutputClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }

    val btAudioConnected = remember(audioManager, allTiles) {
        runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.any { dev ->
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
            } == true
        }.getOrDefault(false)
    }

    val controlsTile = remember(allTiles) {
        allTiles.firstOrNull { it.spec.spec.equals("controls", ignoreCase = true) }
    }
    val castTile = remember(allTiles) {
        allTiles.firstOrNull { it.spec.spec.equals("cast", ignoreCase = true) }
    }

    val stripShape = RoundedCornerShape(spec.heroPillCorner)
    val bubbleBg = spec.mediaContentPrimary.copy(alpha = 0.13f)
    val bubbleActiveBg = spec.tileActiveBg
    val hyperBlue = spec.tileActiveIcon

    val openControls: (com.android.systemui.animation.Expandable?) -> Unit = { exp ->
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        val opened =
            controlsTile != null &&
                QsDetailedView.isEnabled &&
                detailsViewModel?.onTileClicked(controlsTile.spec) == true
        if (!opened) {
            if (controlsTile != null && exp != null) {
                controlsTile.mainClick(exp)
            } else {
                runCatching {
                    context.startActivity(
                        Intent(context, ControlsActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
    }

    val openCast: (com.android.systemui.animation.Expandable?) -> Unit = { exp ->
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        val opened =
            castTile != null &&
                QsDetailedView.isEnabled &&
                detailsViewModel?.onTileClicked(castTile.spec) == true
        if (!opened) {
            if (castTile != null && exp != null) {
                castTile.mainClick(exp)
            } else {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_CAST_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
    }

    if (spec.preset == ZeroOneQsPreset.HYPER_OS) {
        ZeroOneCenteredSmartHub(
            spec = spec,
            shape = stripShape,
            onClick = {
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onMediaOutputClick()
            },
            onLongClick = { openControls(null) },
            modifier = modifier,
        )
        return
    }

    // Title on the left + clustered floating trio of device bubbles on the right
    Row(
        modifier =
            modifier
                .height(70.dp)
                .dualShadeControlGesture()
                .clip(stripShape)
                .then(
                    if (spec.mediaCardBrush != null) Modifier.background(spec.mediaCardBrush, stripShape)
                    else Modifier.background(spec.mediaCardBg, stripShape)
                )
                .thenIf(spec.mediaCardBorder != null) {
                    Modifier.border(spec.mediaCardBorder!!.width, spec.mediaCardBorder.brush, stripShape)
                }
                .clickable {
                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    onMediaOutputClick()
                }
                .padding(start = 18.dp, end = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = "ZeroOne Smart Hub",
            style =
                TextStyle(
                    color = spec.mediaContentPrimary.copy(alpha = 0.92f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.1.sp,
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        // Clustered 3-bubble device constellation (Audio / Controls / TV Cast)
        Box(modifier = Modifier.size(width = 76.dp, height = 56.dp)) {
            // Top-left bubble: Earbuds / Audio Output
            Box(
                modifier =
                    Modifier.align(Alignment.TopStart)
                        .padding(top = 4.dp, start = 2.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (btAudioConnected) bubbleActiveBg else bubbleBg)
                        .clickable {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            onMediaOutputClick()
                        }
                        .semantics {
                            contentDescription = "Audio output"
                            role = Role.Button
                        },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter =
                        safePainterResource(
                            if (btAudioConnected) R.drawable.ic_bluetooth_connected
                            else R.drawable.ic_headset
                        ),
                    contentDescription = null,
                    tint = if (btAudioConnected) hyperBlue else spec.mediaContentPrimary.copy(alpha = 0.88f),
                    modifier = Modifier.size(15.dp),
                )
            }

            // Top-right bubble: Smart Home / Connected Devices
            val controlsExp = rememberExpandableController(color = { bubbleBg }, shape = CircleShape)
            Expandable(
                controller = controlsExp,
                modifier =
                    Modifier.align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = 2.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(bubbleBg),
                useModifierBasedImplementation = true,
            ) { exp ->
                Box(
                    modifier = Modifier.fillMaxSize().clickable { openControls(exp) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = safePainterResource(R.drawable.controls_icon),
                        contentDescription = "Device controls",
                        tint = spec.mediaContentPrimary.copy(alpha = 0.85f),
                        modifier = Modifier.size(13.dp),
                    )
                }
            }

            // Bottom-center bubble: TV / Wireless Cast
            val castExp = rememberExpandableController(color = { bubbleBg }, shape = CircleShape)
            Expandable(
                controller = castExp,
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = 2.dp)
                        .size(25.dp)
                        .clip(CircleShape)
                        .background(bubbleBg),
                useModifierBasedImplementation = true,
            ) { exp ->
                Box(
                    modifier = Modifier.fillMaxSize().clickable { openCast(exp) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = safePainterResource(R.drawable.ic_device_tv),
                        contentDescription = "Cast",
                        tint = spec.mediaContentPrimary.copy(alpha = 0.82f),
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

/** Three colored bubbles and the title, in the middle of the strip. */
@Composable
private fun ZeroOneCenteredSmartHub(
    spec: ZeroOneCcStyleSpec,
    shape: Shape,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .height(70.dp)
                .dualShadeControlGesture()
                .clip(shape)
                .background(spec.mediaCardBg, shape)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(width = 34.dp, height = 30.dp)) {
            fun bubble(x: Float, y: Float, radius: Float, from: Color, to: Color) {
                val center = Offset(size.width * x, size.height * y)
                val r = size.height * radius
                drawCircle(
                    brush =
                        Brush.linearGradient(
                            listOf(from, to),
                            start = center - Offset(r, r),
                            end = center + Offset(r, r),
                        ),
                    radius = r,
                    center = center,
                )
            }
            bubble(0.27f, 0.36f, 0.31f, Color(0xFF6C8CFF), Color(0xFFB07BFF))
            bubble(0.80f, 0.40f, 0.21f, Color(0xFF8BE39A), Color(0xFF4FC3A1))
            bubble(0.56f, 0.82f, 0.17f, Color(0xFFFF9A8B), Color(0xFFFF6F7D))
        }
        BasicText(
            text = "ZeroOne Smart Hub",
            style =
                TextStyle(
                    color = spec.mediaContentPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun Context.resolveTileIcon(
    icon: IconProvider,
    tile: TileViewModel,
    uiState: TileUiState,
    spec: ZeroOneCcStyleSpec,
): SysUiIcon {
    spec.iconSet?.iconFor(tile.spec.spec, icon.icon, uiState.visualState)?.let {
        return SysUiIcon.Resource(it, null)
    }
    return icon.icon?.let {
        if (it is QSTileImpl.ResourceIcon) {
            SysUiIcon.Resource(it.resId, null)
        } else {
            SysUiIcon.Loaded(it.getDrawable(this), null)
        }
    } ?: SysUiIcon.Resource(R.drawable.ic_error_outline, null)
}

/** The ringer mode, kept up to date while shown. Writing it only changes what is drawn. */
@Composable
internal fun rememberRingerMode(audioManager: AudioManager?): MutableIntState {
    val context = LocalContext.current
    val mode = remember {
        mutableIntStateOf(audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL)
    }
    DisposableEffect(context, audioManager) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    mode.intValue = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
                }
            }
        runCatching {
            context.registerReceiver(
                receiver,
                IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION),
                Context.RECEIVER_NOT_EXPORTED,
            )
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return mode
}

/**
 * Live 3-way Ringer Mode segmented pill (Ring / Vibrate / Silent) used by OxygenOS 16 modular
 * layouts and Nothing OS Control Center. Syncs live with [AudioManager.RINGER_MODE_CHANGED_ACTION].
 */
@Composable
internal fun ZeroOneRingerModePill(
    spec: ZeroOneCcStyleSpec,
    modifier: Modifier = Modifier,
    height: Dp = 58.dp,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    var ringerMode by rememberRingerMode(audioManager)

    val pillShape = RoundedCornerShape(height / 2)
    val items =
        listOf(
            Triple(AudioManager.RINGER_MODE_NORMAL, R.drawable.ic_volume_ringer, "Ring"),
            Triple(AudioManager.RINGER_MODE_VIBRATE, R.drawable.ic_volume_ringer_vibrate, "Vibrate"),
            Triple(AudioManager.RINGER_MODE_SILENT, R.drawable.ic_volume_ringer_mute, "Silent"),
        )
            // Nothing puts the sound at the far end, after the quiet modes
            .let { if (spec.usesPlainRinger) it.reversed() else it }

    Row(
        modifier =
            modifier
                .height(height)
                .dualShadeControlGesture()
                .clip(pillShape)
                .background(spec.tileInactiveBg, pillShape)
                .thenIf(spec.tileInactiveBorder != null) {
                    Modifier.border(spec.tileInactiveBorder!!.width, spec.tileInactiveBorder.brush, pillShape)
                }
                .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { (mode, iconRes, label) ->
            val selected = ringerMode == mode
            val bg by
                animateColorAsState(
                    targetValue =
                        if (selected) {
                            if (spec.usesPlainRinger) spec.tileActiveBg else Color(0xF7FFFFFF)
                        } else {
                            Color.Transparent
                        },
                    animationSpec = tween(160),
                    label = "RingerPillBg",
                )
            val tint by
                animateColorAsState(
                    targetValue =
                        if (selected) {
                            when {
                                spec.usesPlainRinger -> spec.tileActiveIcon
                                mode == AudioManager.RINGER_MODE_NORMAL -> Color(0xFF2979FF)
                                else -> Color(0xFFEF4444)
                            }
                        } else {
                            spec.tileInactiveIcon.copy(alpha = 0.72f)
                        },
                    animationSpec = tween(160),
                    label = "RingerPillTint",
                )
            Box(
                modifier =
                    Modifier.weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .thenIf(!spec.usesPlainRinger) { Modifier.background(bg) }
                        .clickable {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            runCatching {
                                audioManager?.ringerMode = mode
                                ringerMode = mode
                            }
                        }
                        .semantics {
                            contentDescription = label
                            role = Role.RadioButton
                        },
                contentAlignment = Alignment.Center,
            ) {
                if (spec.usesPlainRinger) {
                    // A round disc, whichever way the third of the pill is longer
                    Box(
                        Modifier.fillMaxSize().drawBehind {
                            drawCircle(bg, radius = size.minDimension / 2f)
                        }
                    )
                }
                if (spec.usesPlainRinger && !selected) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(tint))
                } else {
                    Icon(
                        painter = safePainterResource(iconRes),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * Compact 2-wide capsule pill tile (OxygenOS 16 Row 3 e.g. Mobile data + Flashlight, and Nothing
 * OS Row 4 wide pill). Tapping toggles or opens tile details.
 */
@Composable
internal fun ZeroOneSecondaryWidePill(
    tile: TileViewModel,
    spec: ZeroOneCcStyleSpec,
    detailsViewModel: DetailsViewModel?,
    modifier: Modifier = Modifier,
    height: Dp = 58.dp,
) {
    LocalConfiguration.current
    val resources = LocalResources.current
    val view = LocalView.current
    val uiState by
        produceState(tile.currentState.toUiState(resources), tile, resources) {
            tile.state.collect { value = it.toUiState(resources) }
        }
    val icon by
        produceState(tile.currentState.toIconProvider(), tile) {
            tile.state.collect { value = it.toIconProvider() }
        }

    val isActive = uiState.visualState == STATE_ACTIVE
    val isDualTarget = uiState.handlesToggleClick
    val isClickable = uiState.handlesMainClick
    val shape = RoundedCornerShape(spec.heroPillCorner.coerceAtMost(height / 2))
    val interactionSource = remember { MutableInteractionSource() }

    val activeSemantic =
        if (spec.useSemanticHyperOsAccents) {
            resolveHyperOsSemanticAccent(tile.spec.spec, fallback = spec.tileActiveIcon)
        } else {
            spec.tileActiveIcon
        }
    val targetBg =
        if (isActive) {
            spec.tileActiveBg
        } else {
            spec.tileInactiveBg
        }
    val animatedBg by animateColorAsState(targetBg, tween(180), label = "SecWideBg")
    val bgBrush =
        when {
            spec.isNothingLayout -> null
            isActive -> spec.tileActiveBrush
            else -> spec.tileInactiveBrush
        }
    val borderSpec = if (isActive) spec.tileActiveBorder else spec.tileInactiveBorder
    val iconColor by
        animateColorAsState(
            if (isActive) {
                activeSemantic
            } else {
                spec.tileInactiveIcon
            },
            tween(180),
            label = "SecWideIcon",
        )
    val textColor =
        if (isActive) {
            contrastInkFor(targetBg)
        } else {
            spec.tileLabelColor
        }
    val subtitle = uiState.secondaryLabel?.takeIf { it.isNotBlank() }

    val expandableController = rememberExpandableController(color = { animatedBg }, shape = shape)
    Expandable(
        controller = expandableController,
        modifier =
            modifier
                .height(height)
                .dualShadePress(interactionSource)
                .dualShadeControlGesture()
                .clip(shape)
                .then(
                    if (bgBrush != null) Modifier.background(bgBrush, shape)
                    else Modifier.background(animatedBg, shape)
                )
                .thenIf(borderSpec != null) {
                    Modifier.border(borderSpec!!.width, borderSpec.brush, shape)
                },
        useModifierBasedImplementation = true,
    ) { exp ->
        val onClick = {
            if (isClickable) {
                view.performHapticFeedback(
                    if (isActive) HapticFeedbackConstants.TOGGLE_OFF
                    else HapticFeedbackConstants.TOGGLE_ON
                )
                if (isDualTarget) {
                    tile.toggleClick()
                } else {
                    val hasDetails =
                        QsDetailedView.isEnabled && detailsViewModel?.onTileClicked(tile.spec) == true
                    if (!hasDetails) {
                        tile.mainClick(exp)
                    }
                }
            }
        }
        val onLongClick: (() -> Unit)? =
            if (uiState.handlesSettingsClick) {
                {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    tile.settingsClick(exp)
                }
            } else null

        Row(
            modifier =
                Modifier.fillMaxSize()
                    .combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                    .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SmallTileContent(
                iconProvider = { resolveTileIcon(icon, tile, uiState, spec) },
                color = iconColor,
                size = { 21.dp },
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                BasicText(
                    text = uiState.label,
                    style =
                        TextStyle(
                            color = textColor,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 16.sp,
                        ),
                    maxLines = if (subtitle != null) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    BasicText(
                        text = subtitle,
                        style =
                            TextStyle(
                                color = textColor.copy(alpha = 0.65f),
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Used for the compact panel's device card when there is no Bluetooth tile. */
private val NothingDeviceCardKey = TileSpec.create("bt").toElementKey(enableRevealEffect = false)

/**
 * Authentic Nothing OS 3.0 Control Center layout (Dark & Light):
 * - Paginated HorizontalPager (fixed 4-row height above dots + Edit pencil icon):
 *   - Page 0: Top 2x2 Left circles + 2x2 Right Bluetooth/Device Card, Row 3 Ringer pill + 2 circles,
 *     Row 4 Wide pill + 2 circles (selective Nothing Red #D71920 ONLY on Torch/Record/DND/Mute).
 *   - Page 1..N: Remaining tiles in clean 4x4 matte monochrome circular grid pages.
 * - Centered pager dots + Edit pencil icon row.
 * - Full-width Horizontal Brightness capsule slider.
 * - Full-width Media Player card at the bottom.
 */
private fun isNothingRedSpotlightTile(tileSpec: String): Boolean {
    val s = tileSpec.lowercase()
    return "flashlight" in s || "torch" in s || "record" in s || "dnd" in s || "mute" in s
}

@Composable
private fun ContentScope.ZeroOneNothingControlCenterLayout(
    spec: ZeroOneCcStyleSpec,
    allTiles: List<TileViewModel>,
    showLabels: Boolean,
    showMediaModule: Boolean,
    showSlidersModule: Boolean,
    showRingerModule: Boolean,
    infoWidgetMode: Int,
    footerTelemetryMode: Int,
    showEditButton: Boolean,
    onEditClick: () -> Unit,
    containerViewModel: QuickSettingsContainerViewModel,
    mediaViewModelFactory: MediaViewModel.Factory,
    mediaUiBehavior: MediaUiBehavior,
    onVolumeSettingsClicked: () -> Unit,
    qsMediaHost: MediaHost?,
    qsMediaVisible: Boolean,
    qsExpansion: () -> Float,
    listening: () -> Boolean,
    useSharedElements: Boolean,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val detailsViewModel = containerViewModel.detailsViewModel
    val btTile =
        remember(allTiles) {
            allTiles.firstOrNull {
                val s = it.spec.spec.lowercase()
                s == "bt" || "bluetooth" in s
            }
        }
    val nonBtTiles =
        remember(allTiles, btTile) {
            if (btTile != null) allTiles.filterNot { it.spec == btTile.spec } else allTiles
        }
    val topQuad = remember(nonBtTiles) { nonBtTiles.take(4) }
    val row3Right = remember(nonBtTiles) { nonBtTiles.drop(4).take(2) }
    val row4Wide = remember(nonBtTiles) { nonBtTiles.drop(6).firstOrNull() }
    val row4Right = remember(nonBtTiles) { nonBtTiles.drop(7).take(2) }
    val extraCols = rememberZeroOneCcGridColumns(spec.gridColumns)
    val extraPages = remember(nonBtTiles, extraCols) { nonBtTiles.drop(9).chunked(extraCols * 4) }
    val pageCount = 1 + extraPages.size
    val pagerState = rememberPagerState(initialPage = 0) { pageCount }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GridAnchor()

        if (infoWidgetMode > 0) {
            ZeroOneDateAlarmWidgetCard(
                mode = infoWidgetMode,
                spec = spec,
                listening = listening,
                modifier = Modifier.fillMaxWidth().dualShadePart(rank = 0.6f, key = "zo_nothing_info_widget"),
            )
        }

        // 1. Paginated 4-Row Nothing OS Bento + Extra Tile Pages
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().dualShadePart(rank = 0.8f, key = "zo_nothing_pager")
        ) {
            val circleSize = ((maxWidth - 36.dp) / 4f).coerceIn(54.dp, 70.dp)
            val topBlockHeight = (circleSize * 2) + 12.dp
            val pageHeight = (circleSize * 4) + 36.dp

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth().height(pageHeight),
                pageSpacing = 12.dp,
                userScrollEnabled = pageCount > 1,
                verticalAlignment = Alignment.Top,
            ) { pageIndex ->
                if (pageIndex == 0) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Rows 1-2: Left 2x2 circles + Right 2x2 Device Widget
                        Row(
                            modifier = Modifier.fillMaxWidth().height(topBlockHeight),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    topQuad.take(2).forEach { tile ->
                                        ZeroOneControlCenterTile(
                                            tile = tile,
                                            spec = spec,
                                            tileSize = circleSize,
                                            showLabel = false,
                                            detailsViewModel = detailsViewModel,
                                            modifier = Modifier.width(circleSize),
                                        )
                                    }
                                    repeat((2 - topQuad.take(2).size).coerceAtLeast(0)) {
                                        Spacer(Modifier.width(circleSize))
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    topQuad.drop(2).take(2).forEach { tile ->
                                        ZeroOneControlCenterTile(
                                            tile = tile,
                                            spec = spec,
                                            tileSize = circleSize,
                                            showLabel = false,
                                            detailsViewModel = detailsViewModel,
                                            modifier = Modifier.width(circleSize),
                                        )
                                    }
                                    repeat((2 - topQuad.drop(2).take(2).size).coerceAtLeast(0)) {
                                        Spacer(Modifier.width(circleSize))
                                    }
                                }
                            }

                            ZeroOneNothingDeviceWidgetCard(
                                btTile = btTile,
                                spec = spec,
                                detailsViewModel = detailsViewModel,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }

                        // Row 3: 2-wide 3-Way Ringer Pill + 2 circular tiles
                        if (showRingerModule || row3Right.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().height(circleSize),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (showRingerModule) {
                                    ZeroOneRingerModePill(
                                        spec = spec,
                                        height = circleSize,
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    row3Right.forEach { tile ->
                                        ZeroOneControlCenterTile(
                                            tile = tile,
                                            spec = spec,
                                            tileSize = circleSize,
                                            showLabel = false,
                                            detailsViewModel = detailsViewModel,
                                            modifier = Modifier.width(circleSize),
                                        )
                                    }
                                    repeat((2 - row3Right.size).coerceAtLeast(0)) {
                                        Spacer(Modifier.width(circleSize))
                                    }
                                }
                            }
                        }

                        // Row 4: 2-wide Pill Tile + 2 circular tiles
                        if (row4Wide != null || row4Right.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().height(circleSize),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (row4Wide != null) {
                                    ZeroOneSecondaryWidePill(
                                        tile = row4Wide,
                                        spec = spec,
                                        detailsViewModel = detailsViewModel,
                                        height = circleSize,
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    row4Right.forEach { tile ->
                                        ZeroOneControlCenterTile(
                                            tile = tile,
                                            spec = spec,
                                            tileSize = circleSize,
                                            showLabel = false,
                                            detailsViewModel = detailsViewModel,
                                            modifier = Modifier.width(circleSize),
                                        )
                                    }
                                    repeat((2 - row4Right.size).coerceAtLeast(0)) {
                                        Spacer(Modifier.width(circleSize))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val pageTiles = extraPages.getOrElse(pageIndex - 1) { emptyList() }
                    val extraInlineLabels = extraCols <= 2
                    val extraMetrics =
                        resolveCcTileSlotMetrics(maxWidth, extraCols, spec, showLabels = extraInlineLabels)
                    val extraSlotHeight = extraMetrics.slotHeight.coerceAtMost(circleSize)
                    val extraSlotWidth = extraMetrics.slotWidth
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pageTiles.chunked(extraCols).forEach { rowTiles ->
                            Row(
                                modifier = Modifier.fillMaxWidth().height(circleSize),
                                horizontalArrangement = Arrangement.spacedBy(extraMetrics.gap),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                rowTiles.forEach { tile ->
                                    ZeroOneControlCenterTile(
                                        tile = tile,
                                        spec = spec,
                                        tileSize = extraSlotHeight,
                                        tileWidth = extraSlotWidth,
                                        showLabel = extraInlineLabels,
                                        inlinePillLabel = extraMetrics.inPillLabels,
                                        detailsViewModel = detailsViewModel,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat((extraCols - rowTiles.size).coerceAtLeast(0)) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Nothing OS Compact Pager Dots (centered) + Optional Telemetry (left) + Edit Pencil (right)
        val nothingCtx = LocalContext.current
        val nothingTelemetry by produceState(initialValue = "", footerTelemetryMode, listening()) {
            if (footerTelemetryMode <= 0 || !listening()) {
                value = ""
                return@produceState
            }
            val parts = mutableListOf<String>()
            if (footerTelemetryMode == 1 || footerTelemetryMode == 3) {
                val batt = runCatching {
                    nothingCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                }.getOrNull()
                val tempC = (batt?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
                if (tempC > 0f) parts.add(String.format(Locale.US, "%.1f°C", tempC))
            }
            if (footerTelemetryMode == 2 || footerTelemetryMode == 3) {
                val am = nothingCtx.getSystemService(ActivityManager::class.java)
                val mi = ActivityManager.MemoryInfo()
                am?.getMemoryInfo(mi)
                val freeGb = mi.availMem / (1024f * 1024f * 1024f)
                if (freeGb > 0f) parts.add(String.format(Locale.US, "%.1f GB", freeGb))
            }
            value = parts.joinToString(" · ")
        }
        if (pageCount > 1 || showEditButton || nothingTelemetry.isNotEmpty()) {
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(24.dp)
                        .dualShadePart(rank = 2.0f, key = "zo_nothing_dots"),
            ) {
                if (nothingTelemetry.isNotEmpty()) {
                    BasicText(
                        text = nothingTelemetry,
                        style =
                            TextStyle(
                                color = spec.footerIconTint.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        maxLines = 1,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                }
                if (pageCount > 1) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (i in 0 until pageCount) {
                            val selected = i == pagerState.currentPage
                            Box(
                                modifier =
                                    Modifier.size(if (selected) 6.dp else 4.5.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) spec.footerDotActive
                                            else spec.footerDotInactive
                                        )
                                        .clickable {
                                            scope.launch { pagerState.animateScrollToPage(i) }
                                        }
                            )
                        }
                    }
                }
                if (showEditButton) {
                    Box(
                        modifier =
                            Modifier.align(Alignment.CenterEnd)
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable {
                                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    onEditClick()
                                }
                                .semantics {
                                    contentDescription = "Edit tiles"
                                    role = Role.Button
                                },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = null,
                            tint = spec.footerIconTint.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        // 3. Horizontal Brightness Capsule Slider (Nothing OS signature)
        if (showSlidersModule && containerViewModel.isBrightnessSliderVisible) {
            ZeroOneHorizontalBrightnessSlider(
                viewModel = containerViewModel.brightnessSliderViewModel,
                spec = spec,
                modifier = Modifier.dualShadePart(rank = 2.6f, key = "zo_nothing_brightness"),
            )
        }

        // 4. Full-Width Media Player Card at the Bottom (Nothing OS 3.0)
        if (showMediaModule) {
            // Badge row, title, artist, progress and transport need 137dp at the default font size.
            // The rest is the space between them; larger fonts get more height, not less space.
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val mediaSlot =
                Modifier.fillMaxWidth()
                    .height(162.dp + 36.dp * (fontScale - 1f))
                    .dualShadePart(rank = 3.2f, key = "zo_nothing_media")
            val media: @Composable (Modifier) -> Unit = { mod ->
                ZeroOneBentoMediaCard(
                    spec = spec,
                    mediaViewModelFactory = mediaViewModelFactory,
                    mediaUiBehavior = mediaUiBehavior,
                    listening = listening,
                    onVolumeSettingsClicked = onVolumeSettingsClicked,
                    qsMediaHost = qsMediaHost,
                    qsMediaVisible = qsMediaVisible,
                    qsExpansion = qsExpansion,
                    modifier = mod,
                )
            }
            if (useSharedElements && MediaControlsInComposeFlag.isEnabled) {
                Element(Media.Elements.MediaCarousel, mediaSlot) { media(Modifier.fillMaxSize()) }
            } else {
                media(mediaSlot)
            }
        }
    }
}

/**
 * Nothing OS 2x2 square Bluetooth / Connected Audio Device card (top-right bento in Image 6).
 */
@Composable
private fun ZeroOneNothingDeviceWidgetCard(
    btTile: TileViewModel?,
    spec: ZeroOneCcStyleSpec,
    detailsViewModel: DetailsViewModel?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val view = LocalView.current
    val shape = RoundedCornerShape(spec.mediaCorner)
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }

    val btUiState =
        if (btTile != null) {
            produceState(btTile.currentState.toUiState(resources), btTile, resources) {
                btTile.state.collect { value = it.toUiState(resources) }
            }.value
        } else null

    val connectedDeviceName =
        remember(audioManager, btUiState) {
            runCatching {
                audioManager
                    ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                    ?.firstOrNull { dev ->
                        dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                            dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    }
                    ?.productName
                    ?.toString()
                    ?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }

    val isActive = btUiState?.visualState == STATE_ACTIVE
    val title =
        connectedDeviceName
            ?: btUiState?.secondaryLabel?.takeIf { it.isNotBlank() }
            ?: btUiState?.label
            ?: "Bluetooth"
    val subtitle =
        when {
            connectedDeviceName != null -> "Connected"
            isActive -> "On · Tap for devices"
            else -> "Off"
        }

    val cardBg by animateColorAsState(
        if (isActive) spec.tileActiveBg else spec.tileInactiveBg,
        tween(180),
        label = "NothingDeviceCardBg",
    )
    val cardInk = if (isActive) spec.tileActiveIcon else spec.tileInactiveIcon
    val expandableController = rememberExpandableController(color = { cardBg }, shape = shape)
    Expandable(
        controller = expandableController,
        modifier =
            modifier
                .dualShadeControlGesture()
                .clip(shape)
                .background(cardBg, shape)
                .thenIf(spec.mediaCardBorder != null) {
                    Modifier.border(spec.mediaCardBorder!!.width, spec.mediaCardBorder.brush, shape)
                },
        useModifierBasedImplementation = true,
    ) { exp ->
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .combinedClickable(
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            if (btTile != null) {
                                val opened =
                                    QsDetailedView.isEnabled &&
                                        detailsViewModel?.onTileClicked(btTile.spec) == true
                                if (!opened) {
                                    btTile.mainClick(exp)
                                }
                            } else {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        },
                        onLongClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            if (btTile != null && btUiState?.handlesToggleClick == true) {
                                btTile.toggleClick()
                            } else {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        },
                    )
                    .padding(14.dp),
        ) {
            // Subtle Nothing OS 3-dot vertical carousel cue on right edge
            Column(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(3.5.dp).clip(CircleShape).background(cardInk.copy(alpha = 0.85f)))
                Box(Modifier.size(3.dp).clip(CircleShape).background(cardInk.copy(alpha = 0.30f)))
                Box(Modifier.size(3.dp).clip(CircleShape).background(cardInk.copy(alpha = 0.30f)))
            }

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier =
                        Modifier.size(42.dp).background(cardInk.copy(alpha = 0.08f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter =
                            safePainterResource(
                                when {
                                    connectedDeviceName != null -> R.drawable.ic_headset
                                    else ->
                                        spec.iconSet?.iconFor("bt")
                                            ?: R.drawable.ic_bluetooth_connected
                                }
                            ),
                        contentDescription = null,
                        tint = if (isActive) cardInk else cardInk.copy(alpha = 0.56f),
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(
                    modifier = Modifier.padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    BasicText(
                        text = title,
                        style =
                            TextStyle(
                                color = cardInk,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        text = subtitle,
                        style = TextStyle(color = cardInk.copy(alpha = 0.66f), fontSize = 11.5.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Loads any Android drawable resource via [ContextCompat.getDrawable] + [rememberDrawablePainter],
 * safely supporting non-vector XML overlays (`<inset>`, `<selector>`, `<layer-list>`,
 * `<animated-vector>`) from system icon packs where Compose's `painterResource()` throws
 * [IllegalArgumentException].
 */
@Composable
internal fun safePainterResource(@DrawableRes resId: Int): Painter {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val drawable =
        remember(resId, config) {
            runCatching { ContextCompat.getDrawable(context, resId)?.mutate() }.getOrNull()
        }
    return rememberDrawablePainter(drawable)
}
