/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose.zeroone

import android.app.UiModeManager
import android.media.AudioManager
import android.view.HapticFeedbackConstants
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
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
import com.android.systemui.res.R
import com.android.systemui.shade.ui.composable.LocalDualShadeMotion
import com.android.systemui.shade.ui.composable.dualShadeControlGesture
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
    // OriginOS: next to the sliders, below the ringer
    val sideTiles =
        remember(afterHeroes, spec.preset, showRinger) {
            if (spec.preset == ZeroOneQsPreset.ORIGIN_OS) {
                afterHeroes.take(if (showRinger) 1 else 2)
            } else {
                emptyList()
            }
        }
    val gridTiles =
        remember(afterHeroes, wideTiles, sideTiles) {
            afterHeroes.drop(wideTiles.size + sideTiles.size)
        }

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

    val heroRow: @Composable (List<TileViewModel>, String) -> Unit = { tiles, key ->
        if (tiles.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().dualShadePart(rank = 0.6f, key = key),
                horizontalArrangement = Arrangement.spacedBy(Gap),
            ) {
                tiles.forEachIndexed { index, tile ->
                    ZeroOneHeroConnectivityPill(
                        tile = tile,
                        heroIndex = index,
                        spec = spec,
                        detailsViewModel = detailsViewModel,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (tiles.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    val pillColumn: @Composable (List<TileViewModel>, Modifier) -> Unit = { tiles, columnModifier ->
        ZeroOnePillColumn(tiles, spec, detailsViewModel, columnModifier)
    }
    val tileCard: @Composable (String) -> Unit = { key ->
        if (pages.isNotEmpty()) {
            val shape = RoundedCornerShape(spec.mediaCorner)
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .dualShadePart(rank = 1.2f, key = key)
                        .clip(shape)
                        .background(spec.mediaCardBg, shape)
                        .presetRim(spec.mediaCardBorder, shape)
                        .padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                tilePages(false, Modifier)
                if (pages.size > 1) ZeroOnePageDots(pagerState, pages.size, spec)
            }
        }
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

            // The connections beside the player, the ringer and a tile beside the sliders
            ZeroOneQsPreset.ORIGIN_OS -> {
                if (heroes.isNotEmpty() || showMedia) {
                    HalvesRow(spec.bentoHeight, rank = 0.6f, key = "zo_origin_top") {
                        if (heroes.isNotEmpty()) {
                            ZeroOneOriginConnections(
                                tiles = heroes,
                                spec = spec,
                                detailsViewModel = detailsViewModel,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        if (showMedia) media(Modifier.weight(1f).fillMaxHeight())
                    }
                }
                val side: @Composable RowScope.() -> Unit = {
                    if (showRinger) {
                        ZeroOneRingerButtons(spec, Modifier.weight(1f).fillMaxHeight())
                    }
                    sideTiles.forEach { tile ->
                        ZeroOneHeroConnectivityPill(
                            tile = tile,
                            spec = spec,
                            detailsViewModel = detailsViewModel,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
                if (showSliders) {
                    HalvesRow(spec.bentoHeight, rank = 1f, key = "zo_origin_sliders") {
                        if (showRinger || sideTiles.isNotEmpty()) {
                            Column(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(Gap),
                            ) {
                                if (showRinger) {
                                    ZeroOneRingerButtons(spec, Modifier.weight(1f).fillMaxWidth())
                                }
                                sideTiles.forEach { tile ->
                                    ZeroOneHeroConnectivityPill(
                                        tile = tile,
                                        spec = spec,
                                        detailsViewModel = detailsViewModel,
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                    )
                                }
                            }
                        }
                        sliders(true, Modifier.weight(1f).fillMaxHeight())
                    }
                } else if (showRinger || sideTiles.isNotEmpty()) {
                    HalvesRow(StripHeight, rank = 1f, key = "zo_origin_side", content = side)
                }
                if (showDevices) {
                    ZeroOneDevicesPill(
                        spec,
                        onVolumeSettingsClicked,
                        Modifier.fillMaxWidth()
                            .dualShadePart(rank = 1.9f, key = "zo_origin_devices"),
                    )
                }
                tilePages(false, Modifier.dualShadePart(rank = 2.4f, key = "zo_origin_tiles"))
            }

            // Pills, the tile card, sliders with a button beside each, one line of media
            ZeroOneQsPreset.ONE_UI -> {
                heroRow(heroes, "zo_oneui_pills")
                wideRow()
                tileCard("zo_oneui_tiles")
                if (showSliders) {
                    ZeroOneSlidersWithButtons(
                        containerViewModel = containerViewModel,
                        volumeSliderViewModel = volumeSliderViewModel,
                        spec = spec,
                        onVolumeSettingsClicked = onVolumeSettingsClicked,
                        modifier = Modifier.dualShadePart(rank = 1.6f, key = "zo_oneui_sliders"),
                    )
                }
                devicesAndRinger()
                if (showMedia) {
                    media(
                        Modifier.fillMaxWidth()
                            .height(StripHeight)
                            .dualShadePart(rank = 2.6f, key = "zo_oneui_media")
                    )
                }
            }

            ZeroOneQsPreset.NOTHING_STACK -> {
                if (showMedia) {
                    // As in the Nothing layout: 137dp of content, and more for a larger font
                    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                    media(
                        Modifier.fillMaxWidth()
                            .height(162.dp + 36.dp * (fontScale - 1f))
                            .dualShadePart(rank = 0.5f, key = "zo_nstack_media")
                    )
                }
                ZeroOneNothingStack(
                    allTiles = allTiles,
                    spec = spec,
                    columns = columns,
                    showLabels = showLabels,
                    showSliders = showSliders,
                    showRinger = showRinger,
                    showDevices = showDevices,
                    sliders = { sliders(true, it) },
                    onDevicesClick = onVolumeSettingsClicked,
                    pagerState = pagerState,
                    detailsViewModel = detailsViewModel,
                )
            }

            // The player beside two pills, two more beside the sliders, then the tile card
            ZeroOneQsPreset.HYPER_STACK -> {
                val upper = heroes.take(2)
                val lower = heroes.drop(2)
                if (showMedia) {
                    HalvesRow(spec.bentoHeight, rank = 0.6f, key = "zo_hstack_media") {
                        media(Modifier.weight(1f).fillMaxHeight())
                        if (upper.isNotEmpty()) {
                            pillColumn(upper, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                } else {
                    heroRow(upper, "zo_hstack_upper")
                }
                if (showSliders) {
                    HalvesRow(spec.bentoHeight, rank = 1f, key = "zo_hstack_sliders") {
                        if (lower.isNotEmpty()) {
                            pillColumn(lower, Modifier.weight(1f).fillMaxHeight())
                        }
                        sliders(false, Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    heroRow(lower, "zo_hstack_lower")
                }
                devicesAndRinger()
                tileCard("zo_hstack_tiles")
            }

            // Drawn by layouts of their own
            else -> {}
        }

        val dots = if (spec.usesTileCard || spec.useVerticalTileGrid) 1 else pages.size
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

/** The first tile as a row with its name, the next two as discs below a line, in one card. */
@Composable
private fun ZeroOneOriginConnections(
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
                heroInactiveBg = Color.Transparent,
                heroActiveBorder = null,
                heroInactiveBorder = null,
            )
        }
    Column(
        modifier =
            modifier
                .clip(shape)
                .background(spec.heroInactiveBg, shape)
                .presetRim(spec.heroInactiveBorder, shape)
    ) {
        ZeroOneHeroConnectivityPill(
            tile = tiles.first(),
            heroIndex = 0,
            spec = rowSpec,
            detailsViewModel = detailsViewModel,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        val discs = tiles.drop(1)
        if (discs.isNotEmpty()) {
            Box(
                Modifier.padding(horizontal = 18.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.22f))
            )
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                discs.forEach { tile ->
                    val discSpec =
                        remember(spec, tile.spec) {
                            val name = tile.spec.spec.lowercase()
                            spec.copy(
                                tileShape = CircleShape,
                                tileActiveCorner = null,
                                tileInactiveCorner = null,
                                tileActiveBg =
                                    if ("cell" in name || "mobiledata" in name) OriginGreen
                                    else OriginBlue,
                                tileActiveIcon = Color.White,
                                tileActiveBorder = null,
                                tileInactiveBorder = null,
                            )
                        }
                    ZeroOneControlCenterTile(
                        tile = tile,
                        spec = discSpec,
                        tileSize = 50.dp,
                        showLabel = false,
                        detailsViewModel = detailsViewModel,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Vibrate and silent, side by side. Tapping the one that is on brings the sound back. */
@Composable
private fun ZeroOneRingerButtons(spec: ZeroOneCcStyleSpec, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val view = LocalView.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    var ringerMode by rememberRingerMode(audioManager)
    val shape = RoundedCornerShape(spec.heroPillCorner)

    @Composable
    fun RowScope.Choice(mode: Int, @DrawableRes iconRes: Int, description: String) {
        val selected = ringerMode == mode
        val background by
            animateColorAsState(
                if (selected) spec.tileActiveBg else spec.heroIconDiscInactiveBg,
                tween(180),
                label = "RingerButtonBg",
            )
        Box(
            modifier =
                Modifier.weight(1f)
                    .fillMaxHeight()
                    .clickable {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        val next = if (selected) AudioManager.RINGER_MODE_NORMAL else mode
                        runCatching {
                            audioManager?.ringerMode = next
                            ringerMode = next
                        }
                    }
                    .semantics {
                        contentDescription = description
                        role = Role.Switch
                        toggleableState = ToggleableState(selected)
                    },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.size(46.dp).background(background, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = safePainterResource(iconRes),
                    contentDescription = null,
                    tint = if (selected) OriginOrange else spec.heroIconInactiveTint,
                    modifier = Modifier.size(23.dp),
                )
            }
        }
    }

    Row(
        modifier =
            modifier
                .dualShadeControlGesture()
                .clip(shape)
                .background(spec.heroInactiveBg, shape)
                .presetRim(spec.heroInactiveBorder, shape)
                .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Choice(
            AudioManager.RINGER_MODE_VIBRATE,
            R.drawable.ic_volume_ringer_vibrate,
            stringResource(R.string.accessibility_ringer_vibrate),
        )
        Box(Modifier.size(width = 1.dp, height = 26.dp).background(Color.White.copy(alpha = 0.22f)))
        Choice(
            AudioManager.RINGER_MODE_SILENT,
            R.drawable.ic_volume_ringer_mute,
            stringResource(R.string.accessibility_ringer_silent),
        )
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
            if (!containerViewModel.isVolumeSliderHidden) {
                ZeroOneVerticalVolumeSlider(
                    viewModel = volumeSliderViewModel,
                    spec = spec,
                    onSettingsClicked = onVolumeSettingsClicked,
                    modifier = it,
                )
            }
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
 * Pills and circles in one long page: two pills beside the Bluetooth card, a pill beside two
 * circles, the sliders beside four, the ringer beside two, then the rest of the tiles.
 */
@Composable
private fun ZeroOneNothingStack(
    allTiles: List<TileViewModel>,
    spec: ZeroOneCcStyleSpec,
    columns: Int,
    showLabels: Boolean,
    showSliders: Boolean,
    showRinger: Boolean,
    showDevices: Boolean,
    sliders: @Composable (Modifier) -> Unit,
    onDevicesClick: () -> Unit,
    pagerState: PagerState,
    detailsViewModel: DetailsViewModel?,
) {
    val bluetooth =
        remember(allTiles) {
            allTiles.firstOrNull {
                val name = it.spec.spec.lowercase()
                name == "bt" || "bluetooth" in name
            }
        }
    val others =
        remember(allTiles, bluetooth) {
            if (bluetooth == null) allTiles else allTiles.filterNot { it.spec == bluetooth.spec }
        }
    val pills = others.take(2)
    val single = others.drop(2).take(1)
    val besideSingle = others.drop(3).take(2)
    val besideSliders = if (showSliders) others.drop(5).take(4) else emptyList()
    val ringerOnly = showRinger && !showDevices
    val besideRinger =
        if (ringerOnly) others.drop(5 + besideSliders.size).take(2) else emptyList()
    val rest =
        remember(others, besideSliders.size, besideRinger.size) {
            others.drop(5 + besideSliders.size + besideRinger.size)
        }
    val cardSpec =
        remember(spec) {
            spec.copy(heroPillCorner = spec.mediaCorner, heroActiveCorner = spec.mediaCorner)
        }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val circle = ((maxWidth - Gap * 3) / 4).coerceIn(54.dp, 74.dp)
        val twoRows = circle * 2 + Gap
        val circles: @Composable (List<TileViewModel>, Modifier) -> Unit = { tiles, modifier ->
            ZeroOneCircleRow(tiles, circle, spec, detailsViewModel, modifier)
        }
        Column(verticalArrangement = Arrangement.spacedBy(Gap)) {
            if (pills.isNotEmpty() || bluetooth != null) {
                HalvesRow(twoRows, rank = 0.8f, key = "zo_nstack_connections") {
                    if (pills.isNotEmpty()) {
                        ZeroOnePillColumn(
                            tiles = pills,
                            spec = spec,
                            detailsViewModel = detailsViewModel,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                    if (bluetooth != null) {
                        ZeroOneHeroConnectivityPill(
                            tile = bluetooth,
                            spec = cardSpec,
                            detailsViewModel = detailsViewModel,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            square = true,
                        )
                    }
                }
            }
            single.firstOrNull()?.let { tile ->
                HalvesRow(circle, rank = 1.2f, key = "zo_nstack_single") {
                    ZeroOneHeroConnectivityPill(
                        tile = tile,
                        spec = spec,
                        detailsViewModel = detailsViewModel,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    circles(besideSingle, Modifier.weight(1f))
                }
            }
            if (showSliders) {
                HalvesRow(twoRows, rank = 1.6f, key = "zo_nstack_sliders") {
                    sliders(Modifier.weight(1f).fillMaxHeight())
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(Gap),
                    ) {
                        circles(besideSliders.take(2), Modifier.fillMaxWidth())
                        circles(besideSliders.drop(2), Modifier.fillMaxWidth())
                    }
                }
            }
            if (showRinger || showDevices) {
                HalvesRow(circle, rank = 2f, key = "zo_nstack_ringer") {
                    if (showRinger) {
                        ZeroOneRingerModePill(
                            spec = spec,
                            modifier = Modifier.weight(1f),
                            height = circle,
                        )
                    }
                    if (showDevices) {
                        ZeroOneDevicesPill(spec, onDevicesClick, Modifier.weight(1f), circle)
                    } else {
                        circles(besideRinger, Modifier.weight(1f))
                    }
                }
            }
            if (rest.isNotEmpty()) {
                ZeroOneTilePages(
                    pages = listOf(rest),
                    columns = columns,
                    rows = Int.MAX_VALUE,
                    spec = spec,
                    showLabels = showLabels,
                    labelInside = false,
                    pagerState = pagerState,
                    detailsViewModel = detailsViewModel,
                    modifier = Modifier.dualShadePart(rank = 2.4f, key = "zo_nstack_tiles"),
                )
            }
        }
    }
}

/** Pills on top of each other, sharing the height. */
@Composable
private fun ZeroOnePillColumn(
    tiles: List<TileViewModel>,
    spec: ZeroOneCcStyleSpec,
    detailsViewModel: DetailsViewModel?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Gap)) {
        tiles.forEachIndexed { index, tile ->
            ZeroOneHeroConnectivityPill(
                tile = tile,
                heroIndex = index,
                spec = spec,
                detailsViewModel = detailsViewModel,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun HalvesRow(
    height: Dp,
    rank: Float,
    key: String,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(height).dualShadePart(rank = rank, key = key),
        horizontalArrangement = Arrangement.spacedBy(Gap),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Up to two round tiles, each in the middle of its quarter of the panel. */
@Composable
private fun ZeroOneCircleRow(
    tiles: List<TileViewModel>,
    size: Dp,
    spec: ZeroOneCcStyleSpec,
    detailsViewModel: DetailsViewModel?,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.height(size), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        tiles.forEach { tile ->
            ZeroOneControlCenterTile(
                tile = tile,
                spec = spec,
                tileSize = size,
                showLabel = false,
                detailsViewModel = detailsViewModel,
                modifier = Modifier.weight(1f),
            )
        }
        repeat((2 - tiles.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
    }
}

private val WideSliderHeight = 66.dp

/** Brightness with the dark theme beside it, volume with the ringer mode beside it. */
@Composable
private fun ZeroOneSlidersWithButtons(
    containerViewModel: QuickSettingsContainerViewModel,
    volumeSliderViewModel: AudioStreamSliderViewModel?,
    spec: ZeroOneCcStyleSpec,
    onVolumeSettingsClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isDark = isDeviceInDarkTheme()
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    var ringerMode by rememberRingerMode(audioManager)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Gap)) {
        if (containerViewModel.isBrightnessSliderVisible) {
            Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                ZeroOneHorizontalBrightnessSlider(
                    viewModel = containerViewModel.brightnessSliderViewModel,
                    spec = spec,
                    modifier = Modifier.weight(1f).height(WideSliderHeight * spec.sliderScale),
                )
                ZeroOneRoundToggle(
                    iconRes = R.drawable.moon,
                    active = isDark,
                    description = stringResource(R.string.quick_settings_ui_mode_night_label),
                    spec = spec,
                    onClick = {
                        context
                            .getSystemService(UiModeManager::class.java)
                            ?.setNightModeActivated(!isDark)
                    },
                )
            }
        }
        if (!containerViewModel.isVolumeSliderHidden) {
            Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                ZeroOneHorizontalVolumeSlider(
                    viewModel = volumeSliderViewModel,
                    spec = spec,
                    onSettingsClicked = onVolumeSettingsClicked,
                    modifier = Modifier.weight(1f).height(WideSliderHeight * spec.sliderScale),
                )
                ZeroOneRoundToggle(
                    iconRes =
                        when (ringerMode) {
                            AudioManager.RINGER_MODE_VIBRATE -> R.drawable.ic_volume_ringer_vibrate
                            AudioManager.RINGER_MODE_SILENT -> R.drawable.ic_volume_ringer_mute
                            else -> R.drawable.ic_volume_ringer
                        },
                    active = ringerMode != AudioManager.RINGER_MODE_NORMAL,
                    // Every mode is one that is on
                    highlighted = true,
                    description = stringResource(R.string.zeroone_qs_module_ringer),
                    spec = spec,
                    onClick = {
                        val next =
                            when (ringerMode) {
                                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                                AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                                else -> AudioManager.RINGER_MODE_NORMAL
                            }
                        runCatching {
                            audioManager?.ringerMode = next
                            ringerMode = next
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ZeroOneRoundToggle(
    @DrawableRes iconRes: Int,
    active: Boolean,
    description: String,
    spec: ZeroOneCcStyleSpec,
    onClick: () -> Unit,
    highlighted: Boolean = active,
) {
    val view = LocalView.current
    val background by
        animateColorAsState(
            if (highlighted) spec.tileActiveBg else spec.heroInactiveBg,
            tween(180),
            label = "RoundToggleBg",
        )
    val rim = if (highlighted) spec.tileActiveBorder else spec.heroInactiveBorder
    Box(
        modifier =
            Modifier.size(WideSliderHeight * spec.sliderScale)
                .dualShadeControlGesture()
                .clip(CircleShape)
                .background(background, CircleShape)
                .presetRim(rim, CircleShape)
                .clickable {
                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    onClick()
                }
                .semantics {
                    contentDescription = description
                    role = Role.Switch
                    toggleableState = ToggleableState(active)
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = safePainterResource(iconRes),
            contentDescription = null,
            tint = if (highlighted) spec.tileActiveIcon else spec.heroIconInactiveTint,
            modifier = Modifier.size(23.dp),
        )
    }
}

@Composable
private fun ZeroOnePageDots(pagerState: PagerState, count: Int, spec: ZeroOneCcStyleSpec) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val selected = index == pagerState.currentPage
            val width by animateDpAsState(if (selected) 12.dp else 5.dp, label = "PageDotWidth")
            Box(
                Modifier.size(width = width, height = 5.dp)
                    .clip(CircleShape)
                    .background(if (selected) spec.footerDotActive else spec.footerDotInactive)
            )
        }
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

private fun Modifier.presetRim(rim: ZeroOneBorderSpec?, shape: Shape): Modifier =
    if (rim == null) this else border(rim.width, rim.brush, shape)
