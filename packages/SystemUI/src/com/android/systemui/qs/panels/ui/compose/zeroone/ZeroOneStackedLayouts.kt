/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose.zeroone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.animation.scene.ContentScope
import com.android.systemui.media.controls.ui.view.MediaHost
import com.android.systemui.media.remedia.shared.flag.MediaControlsInComposeFlag
import com.android.systemui.media.remedia.ui.compose.Media
import com.android.systemui.media.remedia.ui.compose.MediaUiBehavior
import com.android.systemui.media.remedia.ui.viewmodel.MediaViewModel
import com.android.systemui.qs.composefragment.ui.GridAnchor
import com.android.systemui.qs.panels.ui.viewmodel.DetailsViewModel
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel
import com.android.systemui.qs.ui.viewmodel.QuickSettingsContainerViewModel
import com.android.systemui.shade.ui.composable.LocalDualShadeMotion
import com.android.systemui.shade.ui.composable.dualShadePart
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.AudioStreamSliderViewModel

private val Gap = 12.dp
private val StripHeight = 68.dp

/**
 * The styles that put the same parts together in their own order. Every part is the one the other
 * styles use, colored by [spec]; the tiles are given out in the user's order, large ones first.
 */
@Composable
internal fun ContentScope.ZeroOneStackedControlCenterLayout(
    spec: ZeroOneCcStyleSpec,
    allTiles: List<TileViewModel>,
    showLabels: Boolean,
    showMedia: Boolean,
    showSliders: Boolean,
    showRinger: Boolean,
    showWideRow: Boolean,
    showDevices: Boolean,
    infoWidgetMode: Int,
    footerTelemetryMode: Int,
    showEditButton: Boolean,
    onEditClick: () -> Unit,
    containerViewModel: QuickSettingsContainerViewModel,
    volumeSliderViewModel: AudioStreamSliderViewModel?,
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
    val detailsViewModel = containerViewModel.detailsViewModel
    val heroes = remember(allTiles, spec.heroTileCount) { allTiles.take(spec.heroTileCount) }
    val afterHeroes = remember(allTiles, spec.heroTileCount) { allTiles.drop(spec.heroTileCount) }
    val wideTiles =
        remember(afterHeroes, showWideRow) {
            if (showWideRow) afterHeroes.take(2) else emptyList()
        }
    val gridTiles = remember(afterHeroes, wideTiles) { afterHeroes.drop(wideTiles.size) }

    val columns = rememberZeroOneCcGridColumns(spec.gridColumns)
    val rows = if (showLabels) spec.gridRowsWithLabels else spec.gridRowsIconOnly
    val pages = remember(gridTiles, columns, rows) { gridTiles.chunked(columns * rows) }
    val pagerState = rememberPagerState(initialPage = 0) { pages.size.coerceAtLeast(1) }
    ResetPageWhenShown(pagerState, listening)

    val media: @Composable (Modifier) -> Unit = { mediaModifier ->
        val card: @Composable (Modifier) -> Unit = { cardModifier ->
            ZeroOneBentoMediaCard(
                spec = spec,
                mediaViewModelFactory = mediaViewModelFactory,
                mediaUiBehavior = mediaUiBehavior,
                listening = listening,
                onVolumeSettingsClicked = onVolumeSettingsClicked,
                qsMediaHost = qsMediaHost,
                qsMediaVisible = qsMediaVisible,
                qsExpansion = qsExpansion,
                modifier = cardModifier,
            )
        }
        if (useSharedElements && MediaControlsInComposeFlag.isEnabled) {
            Element(Media.Elements.MediaCarousel, mediaModifier) { card(Modifier.fillMaxSize()) }
        } else {
            card(mediaModifier)
        }
    }
    val sliders: @Composable (Boolean, Modifier) -> Unit = { volumeFirst, slidersModifier ->
        ZeroOneVerticalSliderPair(
            containerViewModel = containerViewModel,
            volumeSliderViewModel = volumeSliderViewModel,
            spec = spec,
            volumeFirst = volumeFirst,
            onVolumeSettingsClicked = onVolumeSettingsClicked,
            modifier = slidersModifier,
        )
    }
    val devicesAndRinger: @Composable () -> Unit = {
        ZeroOneDevicesAndRingerRow(
            showDevices = showDevices,
            showRinger = showRinger,
            spec = spec,
            onDevicesClick = onVolumeSettingsClicked,
            modifier = Modifier.dualShadePart(rank = 1.9f, key = "zo_stack_devices_ringer"),
        )
    }
    val wideRow: @Composable () -> Unit = {
        if (wideTiles.isNotEmpty()) {
            Row(
                modifier =
                    Modifier.fillMaxWidth().dualShadePart(rank = 2f, key = "zo_stack_wide_row"),
                horizontalArrangement = Arrangement.spacedBy(Gap),
            ) {
                wideTiles.forEach { tile ->
                    ZeroOneSecondaryWidePill(
                        tile = tile,
                        spec = spec,
                        detailsViewModel = detailsViewModel,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (wideTiles.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    val tilePages: @Composable (Boolean, Modifier) -> Unit = { labelInside, pagesModifier ->
        ZeroOneTilePages(
            pages = pages,
            columns = columns,
            rows = rows,
            spec = spec,
            showLabels = showLabels,
            labelInside = labelInside,
            pagerState = pagerState,
            detailsViewModel = detailsViewModel,
            modifier = pagesModifier,
        )
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Gap)) {
        GridAnchor()
        if (infoWidgetMode > 0) {
            ZeroOneDateAlarmWidgetCard(
                mode = infoWidgetMode,
                spec = spec,
                listening = listening,
                modifier =
                    Modifier.fillMaxWidth().dualShadePart(rank = 0.4f, key = "zo_stack_info"),
            )
        }

        when (spec.preset) {
            // Connections beside the sliders, one line of media, square tiles
            ZeroOneQsPreset.BLOCKS -> {
                if (heroes.isNotEmpty() || showSliders) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .height(spec.bentoHeight)
                                .dualShadePart(rank = 0.6f, key = "zo_blocks_top"),
                        horizontalArrangement = Arrangement.spacedBy(Gap),
                    ) {
                        if (heroes.isNotEmpty()) {
                            ZeroOneConnectionsCard(
                                tiles = heroes,
                                spec = spec,
                                detailsViewModel = detailsViewModel,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        if (showSliders) sliders(true, Modifier.weight(1f).fillMaxHeight())
                    }
                }
                if (showMedia) {
                    media(
                        Modifier.fillMaxWidth()
                            .height(StripHeight)
                            .dualShadePart(rank = 1.3f, key = "zo_blocks_media")
                    )
                }
                devicesAndRinger()
                wideRow()
                tilePages(true, Modifier.dualShadePart(rank = 2.4f, key = "zo_blocks_tiles"))
            }

            else -> {}
        }

        val dots = pages.size
        if (dots > 1 || showEditButton || footerTelemetryMode > 0) {
            ZeroOneControlCenterFooter(
                spec = spec,
                pagerState = pagerState,
                pageCount = dots,
                showEditButton = showEditButton,
                onEditClick = onEditClick,
                telemetryMode = footerTelemetryMode,
                listening = listening,
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(top = 2.dp, bottom = 8.dp)
                        .dualShadePart(rank = 6f, key = "zo_stack_footer"),
            )
        }
    }
}

/** With one shade for everything the first page is back each time it is opened. */
@Composable
private fun ResetPageWhenShown(pagerState: PagerState, listening: () -> Boolean) {
    val dualShadeMotion = LocalDualShadeMotion.current
    LaunchedEffect(listening, pagerState) {
        snapshotFlow { listening() }
            .collect { active ->
                if (active && dualShadeMotion == null && pagerState.currentPage != 0) {
                    pagerState.scrollToPage(0)
                }
            }
    }
}

/** The large tiles as rows of one card; each keeps the touches of a connection pill. */
@Composable
private fun ZeroOneConnectionsCard(
    tiles: List<TileViewModel>,
    spec: ZeroOneCcStyleSpec,
    detailsViewModel: DetailsViewModel?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(spec.mediaCorner)
    val rowSpec =
        remember(spec) {
            spec.copy(
                heroActiveBg = Color.Transparent,
                heroActiveBrush = null,
                heroInactiveBg = Color.Transparent,
                heroInactiveBrush = null,
                heroActiveBorder = null,
                heroInactiveBorder = null,
                heroUsesIconDisc = true,
                heroIconDiscActiveBg = spec.tileActiveBg,
                heroIconActiveTint = spec.tileActiveIcon,
                heroTitleActive = spec.heroTitleInactive,
                heroSubtitleActive = spec.heroSubtitleInactive,
                cardShadowElevation = 0.dp,
            )
        }
    Column(
        modifier =
            modifier
                .clip(shape)
                .background(spec.heroInactiveBg, shape)
                .presetRim(spec.heroInactiveBorder, shape)
                .padding(vertical = 6.dp)
    ) {
        tiles.forEachIndexed { index, tile ->
            ZeroOneHeroConnectivityPill(
                tile = tile,
                heroIndex = index,
                spec = rowSpec,
                detailsViewModel = detailsViewModel,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ZeroOneVerticalSliderPair(
    containerViewModel: QuickSettingsContainerViewModel,
    volumeSliderViewModel: AudioStreamSliderViewModel?,
    spec: ZeroOneCcStyleSpec,
    volumeFirst: Boolean,
    onVolumeSettingsClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(Gap)) {
        val volume: @Composable (Modifier) -> Unit = {
            ZeroOneVerticalVolumeSlider(
                viewModel = volumeSliderViewModel,
                spec = spec,
                onSettingsClicked = onVolumeSettingsClicked,
                modifier = it,
            )
        }
        val slot = Modifier.weight(1f).fillMaxHeight()
        if (volumeFirst) volume(slot)
        if (containerViewModel.isBrightnessSliderVisible) {
            ZeroOneVerticalBrightnessSlider(
                viewModel = containerViewModel.brightnessSliderViewModel,
                spec = spec,
                modifier = slot,
            )
        }
        if (!volumeFirst) volume(slot)
    }
}

/**
 * The tiles that are left, in pages of [rows] rows. With [labelInside] and labels on, a tile fills
 * its column and carries its name; tiles that are round or a pill keep the name outside.
 */
@Composable
private fun ZeroOneTilePages(
    pages: List<List<TileViewModel>>,
    columns: Int,
    rows: Int,
    spec: ZeroOneCcStyleSpec,
    showLabels: Boolean,
    labelInside: Boolean,
    pagerState: PagerState,
    detailsViewModel: DetailsViewModel?,
    modifier: Modifier = Modifier,
) {
    if (pages.isEmpty()) return
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val metrics = resolveCcTileSlotMetrics(maxWidth, columns, spec, showLabels)
        val inside =
            labelInside &&
                showLabels &&
                !metrics.inPillLabels &&
                (spec.tileInactiveCorner ?: 0.dp) <= 32.dp
        val density = LocalDensity.current
        val columnWidth = (maxWidth - metrics.gap * (columns - 1)) / columns
        val tileWidth = if (inside) columnWidth else metrics.slotWidth
        val tileHeight =
            if (inside) {
                // Icon, gap and one line of text need 45dp at the default font size
                (columnWidth * 1.08f).coerceIn(68.dp, 90.dp) +
                    14.dp * (density.fontScale - 1f).coerceAtLeast(0f)
            } else {
                metrics.slotHeight
            }
        val labelHeight =
            if (showLabels && !inside && !metrics.inPillLabels) {
                with(density) { (if (spec.twoLineTileLabels) 28.sp else 14.sp).toDp() } + 5.dp
            } else {
                0.dp
            }
        val page: @Composable (List<TileViewModel>) -> Unit = { tiles ->
            // Every page is as high as the fullest one, which is the first
            val shownRows = minOf(rows, (pages.first().size + columns - 1) / columns)
            val tileRows = remember(tiles, columns) { tiles.chunked(columns) }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(metrics.rowGap),
            ) {
                repeat(shownRows) { index ->
                    ZeroOneTileRow(
                        tiles = tileRows.getOrElse(index) { emptyList() },
                        columns = columns,
                        gap = metrics.gap,
                        minHeight = tileHeight + labelHeight,
                    ) { tile, tileModifier ->
                        ZeroOneControlCenterTile(
                            tile = tile,
                            spec = spec,
                            tileSize = tileHeight,
                            tileWidth = tileWidth,
                            showLabel = showLabels,
                            inlinePillLabel = metrics.inPillLabels,
                            labelInside = inside,
                            detailsViewModel = detailsViewModel,
                            modifier = tileModifier,
                        )
                    }
                }
            }
        }
        if (pages.size == 1) {
            page(pages.first())
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth(),
                pageSpacing = Gap,
                verticalAlignment = Alignment.Top,
            ) { index ->
                page(pages.getOrElse(index) { emptyList() })
            }
        }
    }
}

@Composable
private fun ZeroOneTileRow(
    tiles: List<TileViewModel>,
    columns: Int,
    gap: Dp,
    minHeight: Dp,
    tile: @Composable (TileViewModel, Modifier) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = minHeight),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        tiles.forEach { tile(it, Modifier.weight(1f)) }
        repeat((columns - tiles.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
    }
}

private fun Modifier.presetRim(rim: ZeroOneBorderSpec?, shape: RoundedCornerShape): Modifier =
    if (rim == null) this else border(rim.width, rim.brush, shape)
