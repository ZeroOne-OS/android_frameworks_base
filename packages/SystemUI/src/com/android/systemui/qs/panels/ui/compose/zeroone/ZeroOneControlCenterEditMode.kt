/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose.zeroone

import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.common.shared.model.Text
import com.android.systemui.common.shared.model.Icon as SysUiIcon
import com.android.systemui.common.ui.compose.Icon as SysUiComposeIcon
import com.android.systemui.qs.panels.ui.viewmodel.EditTileViewModel
import com.android.systemui.qs.pipeline.shared.TileSpec
import com.android.systemui.qs.shared.model.TileCategory
import com.android.systemui.res.R

/**
 * Preset-native Control Center Edit Mode that mirrors the active [ZeroOneQsPreset]'s exact visual
 * language (Liquid Acrylic Contour Glow, HyperOS smoky squircles, ZeroOne Glass, M3 Expressive,
 * OxygenOS, Nothing OS, etc.) instead of falling back to stock AOSP's generic edit grid.
 */
@Composable
internal fun ZeroOneControlCenterEditMode(
    preset: ZeroOneQsPreset,
    tiles: List<EditTileViewModel>,
    onAddTile: (TileSpec, Int) -> Unit,
    onRemoveTile: (TileSpec) -> Unit,
    onSetTiles: (List<TileSpec>) -> Unit,
    onStopEditing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spec = rememberZeroOneCcStyleSpec(preset)
    val context = LocalContext.current
    val view = LocalView.current

    val currentTiles = remember(tiles) { tiles.filter { it.isCurrent } }
    val availableTiles = remember(tiles) { tiles.filter { !it.isCurrent } }
    val groupedAvailable =
        remember(availableTiles) {
            availableTiles
                .groupBy { it.category }
                .entries
                .sortedBy { it.key.ordinal }
        }

    var selectedSpec by remember { mutableStateOf<TileSpec?>(null) }
    val selectedIndex =
        remember(selectedSpec, currentTiles) {
            selectedSpec?.let { sel -> currentTiles.indexOfFirst { it.tileSpec == sel } } ?: -1
        }
    if (selectedSpec != null && selectedIndex == -1) {
        selectedSpec = null
    }

    val supportsWideRow =
        !spec.isNothingLayout && preset != ZeroOneQsPreset.HYPER_OS && spec.hasWideRow
    val showWideRowModule =
        supportsWideRow &&
            rememberZeroOneCcModuleEnabled(
                preset,
                ZEROONE_QS_CC_SHOW_WIDE_ROW_KEY,
                spec.defaultSecondaryWideRow,
            )

    val heroCount = if (spec.isNothingLayout) 0 else minOf(spec.heroTileCount, currentTiles.size)
    val heroTiles = remember(currentTiles, heroCount) { currentTiles.take(heroCount) }
    val wideTiles =
        remember(currentTiles, heroCount, showWideRowModule) {
            if (showWideRowModule && currentTiles.size > heroCount) {
                currentTiles.drop(heroCount).take(2)
            } else {
                emptyList()
            }
        }
    val gridStartIndex = heroTiles.size + wideTiles.size
    val gridTiles =
        remember(currentTiles, gridStartIndex) {
            if (currentTiles.size > gridStartIndex) currentTiles.drop(gridStartIndex) else emptyList()
        }

    fun moveTileTo(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in currentTiles.indices || toIndex !in currentTiles.indices || fromIndex == toIndex) {
            return
        }
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        val updated = currentTiles.map { it.tileSpec }.toMutableList()
        val moved = updated.removeAt(fromIndex)
        updated.add(toIndex, moved)
        onSetTiles(updated)
    }

    fun onActiveTileTap(index: Int, tile: EditTileViewModel) {
        val currentSel = selectedIndex
        if (currentSel == -1) {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            selectedSpec = tile.tileSpec
        } else if (currentSel == index) {
            selectedSpec = null
        } else {
            moveTileTo(currentSel, index)
            selectedSpec = null
        }
    }

    val primaryInk = spec.tileLabelColor
    val secondaryInk = primaryInk.copy(alpha = 0.64f)
    val accentColor = spec.mediaAccentTint

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Preset-styled Edit Mode Header (Back + Title/Preset Tag + Done pill)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier =
                        Modifier.size(38.dp)
                            .clip(CircleShape)
                            .background(spec.footerPillBg)
                            .applyPresetBorder(spec.footerPillBorder, CircleShape)
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onStopEditing()
                            }
                            .semantics {
                                contentDescription = "Back"
                                role = Role.Button
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = spec.footerIconTint,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicText(
                            text = stringResource(R.string.qs_edit_tiles),
                            style =
                                TextStyle(
                                    color = primaryInk,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            maxLines = 1,
                        )
                        Box(
                            modifier =
                                Modifier.clip(CircleShape)
                                    .background(spec.footerPillBg)
                                    .applyPresetBorder(spec.footerPillBorder, CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            BasicText(
                                text = presetDisplayName(preset),
                                style =
                                    TextStyle(
                                        color = secondaryInk,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                maxLines = 1,
                            )
                        }
                    }
                    BasicText(
                        text =
                            if (selectedIndex in currentTiles.indices) {
                                "Tap any slot to move \"${currentTiles[selectedIndex].label.text}\""
                            } else {
                                "Tap a tile to reorder · tap − / + to remove or add"
                            },
                        style = TextStyle(color = secondaryInk, fontSize = 11.5.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Done pill styled with active tile tokens
            Row(
                modifier =
                    Modifier.height(36.dp)
                        .clip(CircleShape)
                        .background(spec.tileActiveBg)
                        .applyPresetBorder(spec.tileActiveBorder, CircleShape)
                        .clickable {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            onStopEditing()
                        }
                        .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = spec.tileActiveIcon,
                    modifier = Modifier.size(16.dp),
                )
                BasicText(
                    text = "Done",
                    style =
                        TextStyle(
                            color = spec.tileActiveIcon,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    maxLines = 1,
                )
            }
        }

        // 2. Preset-Styled Module Toggles (only modules supported by the active preset)
        PresetStyledModuleRow(preset = preset, spec = spec)

        // 3. Contextual Reorder Bar when a tile is selected
        AnimatedVisibility(
            visible = selectedIndex in currentTiles.indices,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            if (selectedIndex in currentTiles.indices) {
                val selTile = currentTiles[selectedIndex]
                val barShape = RoundedCornerShape(18.dp)
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(barShape)
                            .background(spec.footerPillBg, barShape)
                            .border(1.2.dp, accentColor.copy(alpha = 0.72f), barShape)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        text = selTile.label.text,
                        style =
                            TextStyle(
                                color = primaryInk,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EditNudgeIconButton(
                            enabled = selectedIndex > 0,
                            bg = spec.tileInactiveBg,
                            fg = primaryInk,
                            contentDescription = "Move earlier",
                            onClick = { moveTileTo(selectedIndex, selectedIndex - 1) },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                tint = primaryInk.copy(alpha = if (selectedIndex > 0) 0.95f else 0.30f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        EditNudgeIconButton(
                            enabled = selectedIndex < currentTiles.lastIndex,
                            bg = spec.tileInactiveBg,
                            fg = primaryInk,
                            contentDescription = "Move later",
                            onClick = { moveTileTo(selectedIndex, selectedIndex + 1) },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint =
                                    primaryInk.copy(
                                        alpha = if (selectedIndex < currentTiles.lastIndex) 0.95f else 0.30f
                                    ),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        EditNudgeIconButton(
                            enabled = true,
                            bg = spec.tileInactiveBg,
                            fg = primaryInk,
                            contentDescription = "Cancel selection",
                            onClick = { selectedSpec = null },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = null,
                                tint = primaryInk.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // 4. Scrollable Active Preset Layout + Categorized Add Tiles Shelf
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 4a. Top 2 Connectivity Hero Slots
            if (heroTiles.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditSectionLabel(text = "Top quick controls", color = secondaryInk)
                    heroTiles.chunked(2).forEachIndexed { row, rowTiles ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowTiles.forEachIndexed { column, tile ->
                                val idx = row * 2 + column
                                EditHeroTileSlot(
                                    tile = tile,
                                    spec = spec,
                                    selected = selectedIndex == idx,
                                    accentColor = accentColor,
                                    onSelect = { onActiveTileTap(idx, tile) },
                                    onRemove =
                                        if (tile.isRemovable && currentTiles.size > 1) {
                                            {
                                                view.performHapticFeedback(
                                                    HapticFeedbackConstants.CONTEXT_CLICK
                                                )
                                                if (selectedIndex == idx) selectedSpec = null
                                                onRemoveTile(tile.tileSpec)
                                            }
                                        } else null,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (rowTiles.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // 4b. Secondary Wide Pills (only if enabled on presets that support wide tiles)
            if (wideTiles.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditSectionLabel(text = "Wide tiles", color = secondaryInk)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        wideTiles.forEachIndexed { offset, tile ->
                            val globalIdx = heroTiles.size + offset
                            EditHeroTileSlot(
                                tile = tile,
                                spec = spec,
                                selected = selectedIndex == globalIdx,
                                accentColor = accentColor,
                                onSelect = { onActiveTileTap(globalIdx, tile) },
                                onRemove =
                                    if (tile.isRemovable) {
                                        {
                                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                            if (selectedIndex == globalIdx) selectedSpec = null
                                            onRemoveTile(tile.tileSpec)
                                        }
                                    } else null,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (wideTiles.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // 4c. Active Tile Grid (styled 1:1 with the preset's tile shape, glass, rim & labels)
            if (gridTiles.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EditSectionLabel(
                        text = "Active tiles (${currentTiles.size})",
                        color = secondaryInk,
                    )
                    EditPresetTileGrid(
                        tiles = gridTiles,
                        spec = spec,
                        isAvailableShelf = false,
                        selectedSpec = selectedSpec,
                        accentColor = accentColor,
                        onTileClick = { localIdx, tile ->
                            onActiveTileTap(gridStartIndex + localIdx, tile)
                        },
                        onActionClick = { localIdx, tile ->
                            if (tile.isRemovable) {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                if (selectedIndex == gridStartIndex + localIdx) selectedSpec = null
                                onRemoveTile(tile.tileSpec)
                            }
                        },
                    )
                }
            }

            // 4d. Divider + Categorized Available Tiles Shelf (matching preset style)
            if (groupedAvailable.isNotEmpty()) {
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .height(1.dp)
                            .background(primaryInk.copy(alpha = 0.14f))
                )

                EditSectionLabel(
                    text = "Available tiles — tap to add",
                    color = primaryInk.copy(alpha = 0.85f),
                )

                groupedAvailable.forEach { (category, catTiles) ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(
                                painter = painterResource(category.iconId),
                                contentDescription = null,
                                tint = secondaryInk,
                                modifier = Modifier.size(16.dp),
                            )
                            BasicText(
                                text = categoryLabelText(context, category),
                                style =
                                    TextStyle(
                                        color = secondaryInk,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                maxLines = 1,
                            )
                        }
                        EditPresetTileGrid(
                            tiles = catTiles,
                            spec = spec,
                            isAvailableShelf = true,
                            selectedSpec = null,
                            accentColor = accentColor,
                            onTileClick = { _, tile ->
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onAddTile(tile.tileSpec, currentTiles.size)
                            },
                            onActionClick = { _, tile ->
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                onAddTile(tile.tileSpec, currentTiles.size)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.navigationBarsPadding().height(28.dp))
        }
    }
}

@Composable
private fun PresetStyledModuleRow(
    preset: ZeroOneQsPreset,
    spec: ZeroOneCcStyleSpec,
) {
    val resolver = LocalContext.current.contentResolver
    val view = LocalView.current

    data class ModuleItem(val labelRes: Int, val key: String, val defaultEnabled: Boolean)

    val items =
        remember(preset, spec) {
            buildList {
                add(ModuleItem(R.string.zeroone_qs_module_media, ZEROONE_QS_CC_SHOW_MEDIA_KEY, !spec.useHorizontalGlassDeck))
                add(ModuleItem(R.string.zeroone_qs_module_sliders, ZEROONE_QS_CC_SHOW_SLIDERS_KEY, true))
                if (preset != ZeroOneQsPreset.HYPER_OS) {
                    add(ModuleItem(R.string.zeroone_qs_module_ringer, ZEROONE_QS_CC_SHOW_RINGER_KEY, spec.defaultRingerModule))
                }
                if (!spec.isNothingLayout && preset != ZeroOneQsPreset.HYPER_OS && spec.hasWideRow) {
                    add(ModuleItem(R.string.zeroone_qs_module_wide_tiles, ZEROONE_QS_CC_SHOW_WIDE_ROW_KEY, spec.defaultSecondaryWideRow))
                }
                if (preset == ZeroOneQsPreset.HYPER_OS || spec.showHyperOsSmartHub) {
                    add(ModuleItem(R.string.zeroone_qs_module_connected_devices, ZEROONE_QS_CC_SHOW_SMARTHUB_KEY, spec.showHyperOsSmartHub))
                }
            }
        }

    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { item ->
            val enabled = rememberZeroOneCcModuleEnabled(preset, item.key, item.defaultEnabled)
            val chipShape = RoundedCornerShape(spec.heroPillCorner.coerceAtMost(20.dp))
            val bg = if (enabled) spec.tileActiveBg else spec.footerPillBg
            val fg = if (enabled) spec.tileActiveIcon else spec.tileLabelColor.copy(alpha = 0.78f)
            val border = if (enabled) spec.tileActiveBorder else spec.footerPillBorder

            Row(
                modifier =
                    Modifier.height(34.dp)
                        .clip(chipShape)
                        .background(bg, chipShape)
                        .applyPresetBorder(border, chipShape)
                        .clickable {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            Settings.Secure.putInt(
                                resolver,
                                preset.moduleKey(item.key),
                                if (enabled) 0 else 1,
                            )
                        }
                        .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (enabled) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(14.dp),
                    )
                }
                BasicText(
                    text = stringResource(item.labelRes),
                    style =
                        TextStyle(
                            color = fg,
                            fontSize = 12.sp,
                            fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun EditHeroTileSlot(
    tile: EditTileViewModel,
    spec: ZeroOneCcStyleSpec,
    selected: Boolean,
    accentColor: Color,
    onSelect: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(spec.heroPillCorner)
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "EditHeroScale",
    )

    Box(modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale }) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .height(66.dp)
                    .clip(shape)
                    .then(
                        if (spec.heroInactiveBrush != null) {
                            Modifier.background(spec.heroInactiveBrush, shape)
                        } else {
                            Modifier.background(spec.heroInactiveBg, shape)
                        }
                    )
                    .then(
                        if (selected) {
                            Modifier.border(2.dp, accentColor, shape)
                        } else {
                            Modifier.applyPresetBorder(spec.heroInactiveBorder, shape)
                        }
                    )
                    .clickable(onClick = onSelect)
                    .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier =
                    if (spec.heroUsesIconDisc) {
                        Modifier.size(40.dp)
                            .clip(CircleShape)
                            .background(spec.heroIconDiscActiveBg)
                    } else {
                        Modifier.size(32.dp)
                    },
                contentAlignment = Alignment.Center,
            ) {
                SysUiComposeIcon(
                    icon = spec.iconOf(tile),
                    tint = if (spec.heroUsesIconDisc) spec.heroIconActiveTint else spec.heroIconInactiveTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            BasicText(
                text = tile.label.text,
                style =
                    TextStyle(
                        color = spec.heroTitleInactive,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        if (onRemove != null) {
            TileCornerActionBadge(
                isAdd = false,
                onClick = onRemove,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp),
            )
        }
    }
}

@Composable
private fun EditPresetTileGrid(
    tiles: List<EditTileViewModel>,
    spec: ZeroOneCcStyleSpec,
    isAvailableShelf: Boolean,
    selectedSpec: TileSpec?,
    accentColor: Color,
    onTileClick: (Int, EditTileViewModel) -> Unit,
    onActionClick: (Int, EditTileViewModel) -> Unit,
) {
    val cols = rememberZeroOneCcGridColumns(spec.gridColumns).coerceAtLeast(1)
    val tileShape = spec.tileInactiveCorner?.let { RoundedCornerShape(it) } ?: spec.tileShape
    val rows = remember(tiles, cols) { tiles.chunked(cols) }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val gap = if (cols >= 5) 8.dp else 12.dp
        val maxTileW = ((maxWidth - (gap * (cols - 1))) / cols).coerceAtLeast(44.dp)
        val effectiveTileSize = spec.tileSize.coerceAtMost(maxTileW)

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            rows.forEachIndexed { rowIdx, rowTiles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    rowTiles.forEachIndexed { colIdx, tile ->
                        val localIdx = rowIdx * cols + colIdx
                        val isSelected = selectedSpec != null && selectedSpec == tile.tileSpec
                        val scale by animateFloatAsState(
                            targetValue = if (isSelected) 1.07f else 1f,
                            animationSpec = spring(dampingRatio = 0.70f, stiffness = 460f),
                            label = "EditTileScale",
                        )

                        Column(
                            modifier =
                                Modifier.width(effectiveTileSize)
                                    .graphicsLayer { scaleX = scale; scaleY = scale },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(modifier = Modifier.size(effectiveTileSize)) {
                                Box(
                                    modifier =
                                        Modifier.fillMaxSize()
                                            .clip(tileShape)
                                            .then(
                                                if (spec.tileInactiveBrush != null) {
                                                    Modifier.background(spec.tileInactiveBrush, tileShape)
                                                } else {
                                                    Modifier.background(spec.tileInactiveBg, tileShape)
                                                }
                                            )
                                            .then(
                                                if (isSelected) {
                                                    Modifier.border(2.2.dp, accentColor, tileShape)
                                                } else {
                                                    Modifier.applyPresetBorder(spec.tileInactiveBorder, tileShape)
                                                }
                                            )
                                            .clickable { onTileClick(localIdx, tile) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SysUiComposeIcon(
                                        icon = spec.iconOf(tile),
                                        tint = spec.tileInactiveIcon,
                                        modifier = Modifier.size(23.dp),
                                    )
                                }

                                if (isAvailableShelf || tile.isRemovable) {
                                    TileCornerActionBadge(
                                        isAdd = isAvailableShelf,
                                        onClick = { onActionClick(localIdx, tile) },
                                        modifier =
                                            Modifier.align(Alignment.TopEnd)
                                                .offset(x = 3.dp, y = (-3).dp),
                                    )
                                }
                            }

                            BasicText(
                                text = tile.label.text,
                                style =
                                    TextStyle(
                                        color = spec.tileLabelColor,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 13.sp,
                                    ),
                                maxLines = if (spec.twoLineTileLabels) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    repeat(cols - rowTiles.size) {
                        Spacer(Modifier.width(effectiveTileSize))
                    }
                }
            }
        }
    }
}

@Composable
private fun TileCornerActionBadge(
    isAdd: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (isAdd) Color(0xFF0A84FF) else Color(0xFFE53935)
    Box(
        modifier =
            modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(bg)
                .border(1.2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                .clickable(onClick = onClick)
                .semantics {
                    contentDescription = if (isAdd) "Add tile" else "Remove tile"
                    role = Role.Button
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isAdd) Icons.Filled.Add else Icons.Filled.Remove,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(13.dp),
        )
    }
}

@Composable
private fun EditNudgeIconButton(
    enabled: Boolean,
    bg: Color,
    fg: Color,
    contentDescription: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier =
            Modifier.size(30.dp)
                .clip(CircleShape)
                .background(bg)
                .clickable(enabled = enabled, onClick = onClick)
                .semantics {
                    this.contentDescription = contentDescription
                    role = Role.Button
                },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun EditSectionLabel(text: String, color: Color) {
    BasicText(
        text = text,
        style =
            TextStyle(
                color = color,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp,
            ),
        maxLines = 1,
    )
}

private fun Modifier.applyPresetBorder(
    borderSpec: ZeroOneBorderSpec?,
    shape: androidx.compose.ui.graphics.Shape,
): Modifier =
    if (borderSpec != null) {
        this.border(borderSpec.width, borderSpec.brush, shape)
    } else {
        this
    }

private fun categoryLabelText(
    context: android.content.Context,
    category: TileCategory,
): String =
    when (val t = category.label) {
        is Text.Resource -> context.getString(t.res)
        is Text.Loaded -> t.text.orEmpty()
        is Text.Resolvable<*> -> t.resolve(context)
    }

private fun presetDisplayName(preset: ZeroOneQsPreset): String =
    when (preset) {
        ZeroOneQsPreset.DEFAULT -> "ZeroOne"
        ZeroOneQsPreset.OXYGEN_OS -> "OxygenOS 16"
        ZeroOneQsPreset.COLOR_OS -> "ColorOS 16"
        ZeroOneQsPreset.HYPER_OS -> "HyperOS 3"
        ZeroOneQsPreset.IOS_GLASS -> "iOS 26"
        ZeroOneQsPreset.ORIGIN_OS -> "OriginOS 6"
        ZeroOneQsPreset.ZEROONE_PRISM -> "Prism"
        ZeroOneQsPreset.M3_EXPRESSIVE -> "M3 Expressive"
        ZeroOneQsPreset.SOFT_DEPTH -> "Soft Depth"
        ZeroOneQsPreset.NOTHING_OS -> "Nothing OS"
        ZeroOneQsPreset.ZEROONE_GLASS -> "ZeroOne Glass"
        ZeroOneQsPreset.LIQUID_ACRYLIC -> "Liquid Acrylic"
        ZeroOneQsPreset.BLOCKS -> "Blocks"
        ZeroOneQsPreset.ONE_UI -> "One UI"
        ZeroOneQsPreset.NOTHING_STACK -> "Nothing Stack"
        ZeroOneQsPreset.HYPER_STACK -> "HyperOS Stack"
    }

private fun ZeroOneCcStyleSpec.iconOf(tile: EditTileViewModel): SysUiIcon =
    iconSet?.iconFor(tile.tileSpec.spec)?.let { SysUiIcon.Resource(it, null) } ?: tile.icon
