/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalFoundationApi::class)

package com.android.systemui.qs.panels.ui.compose.zeroone

import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.animation.Expandable
import com.android.compose.animation.rememberExpandableController
import com.android.systemui.common.ui.compose.Icon as SysUiComposeIcon
import com.android.systemui.media.remedia.ui.viewmodel.MediaCardViewModel
import com.android.systemui.media.remedia.ui.viewmodel.MediaSecondaryActionViewModel
import com.android.systemui.res.R

/** The current player as one line: output, "title · artist", then its buttons. */
@Composable
internal fun ZeroOneLiveMediaStrip(
    card: MediaCardViewModel,
    spec: ZeroOneCcStyleSpec,
    isPlaying: Boolean,
    onMediaKey: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val background = card.colorScheme?.background.takeUnless { spec.hideMediaArtwork }
    val ink = if (background != null) Color.White else spec.mediaContentPrimary
    // The buttons of the app itself, like seek or stop; there is room for two
    val extras =
        card.additionalActions.filterIsInstance<MediaSecondaryActionViewModel.Action>().take(2)
    val controller = rememberExpandableController(color = { Color.Transparent }, shape = CircleShape)

    Expandable(controller = controller, modifier = modifier, useModifierBasedImplementation = true) {
        expandable ->
        ZeroOneMediaStripRow(
            text = card.subtitle?.takeIf { it.isNotBlank() }?.let { "${card.title} · $it" } ?: card.title,
            ink = ink,
            modifier =
                Modifier.fillMaxSize()
                    .background(background?.copy(alpha = 0.85f) ?: Color.Transparent)
                    .combinedClickable(
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            card.onClick(expandable)
                        },
                        onLongClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            card.onLongClick()
                        },
                    )
                    .semantics { contentDescription = card.contentDescription },
            leading = {
                val chip = card.outputSwitcherChip
                val chipController =
                    rememberExpandableController(color = { Color.Transparent }, shape = CircleShape)
                Expandable(controller = chipController, useModifierBasedImplementation = true) {
                    chipExpandable ->
                    Box(
                        modifier =
                            Modifier.size(36.dp).clip(CircleShape).clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                chip.onClick?.invoke(chipExpandable)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        SysUiComposeIcon(
                            icon = chip.icon,
                            tint = ink,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            },
        ) {
            extras.getOrNull(0)?.let { ExtraAction(it, ink) }
            TransportButtons(
                ink = ink,
                isPlaying = isPlaying,
                onPrevious = {
                    (card.navigation.left as? MediaSecondaryActionViewModel.Action)?.onClick?.invoke()
                        ?: onMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                },
                onPlayPause = {
                    card.playPauseAction?.onClick?.invoke()
                        ?: onMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                },
                onNext = {
                    (card.navigation.right as? MediaSecondaryActionViewModel.Action)
                        ?.onClick
                        ?.invoke() ?: onMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                },
            )
            extras.getOrNull(1)?.let { ExtraAction(it, ink) }
        }
    }
}

/** The strip without a media card: the old media pipeline, or nothing playing. */
@Composable
internal fun ZeroOneMediaStrip(
    text: String,
    spec: ZeroOneCcStyleSpec,
    ink: Color,
    isPlaying: Boolean,
    onOutputClick: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ZeroOneMediaStripRow(
        text = text,
        ink = ink,
        modifier = modifier,
        leading = {
            MediaTransportIconButton(
                iconRes = R.drawable.ic_media_home_devices,
                tint = spec.mediaContentPrimary,
                onClick = onOutputClick,
            )
        },
    ) {
        TransportButtons(ink, isPlaying, onPrevious, onPlayPause, onNext)
    }
}

@Composable
private fun ZeroOneMediaStripRow(
    text: String,
    ink: Color,
    modifier: Modifier,
    leading: @Composable () -> Unit,
    buttons: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        leading()
        BasicText(
            text = text.ifBlank { "Now Playing" },
            style =
                TextStyle(
                    color = ink,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 17.sp,
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        buttons()
    }
}

@Composable
private fun TransportButtons(
    ink: Color,
    isPlaying: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    val view = LocalView.current
    MediaTransportIconButton(
        iconRes = R.drawable.ic_media_prev,
        tint = ink,
        onClick = {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            onPrevious()
        },
    )
    Box(
        modifier =
            Modifier.size(38.dp).clip(CircleShape).clickable {
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onPlayPause()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter =
                safePainterResource(
                    if (isPlaying) R.drawable.ic_qs_media_pause else R.drawable.ic_qs_media_play
                ),
            contentDescription = if (isPlaying) "Pause" else "Play",
            tint = ink,
            modifier = Modifier.size(23.dp),
        )
    }
    MediaTransportIconButton(
        iconRes = R.drawable.ic_media_next,
        tint = ink,
        onClick = {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            onNext()
        },
    )
}

@Composable
private fun ExtraAction(action: MediaSecondaryActionViewModel.Action, ink: Color) {
    val view = LocalView.current
    val onClick = action.onClick ?: return
    Box(
        modifier =
            Modifier.size(32.dp).clip(CircleShape).clickable {
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        SysUiComposeIcon(icon = action.icon, tint = ink, modifier = Modifier.size(20.dp))
    }
}
