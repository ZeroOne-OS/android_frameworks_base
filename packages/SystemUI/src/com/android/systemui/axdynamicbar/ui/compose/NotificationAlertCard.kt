package com.android.systemui.axdynamicbar.ui.compose

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.Log
import androidx.compose.animation.core.spring
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.ElementKey
import com.android.compose.animation.scene.SceneKey
import com.android.compose.animation.scene.SceneTransitionLayout
import com.android.compose.animation.scene.rememberMutableSceneTransitionLayoutState
import com.android.compose.animation.scene.transitions
import com.android.systemui.axdynamicbar.shared.IslandActions
import com.android.systemui.axdynamicbar.shared.IslandNotifStyle
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.shared.AlphaIconBg
import com.android.systemui.axdynamicbar.shared.AlphaSubtle
import com.android.systemui.axdynamicbar.shared.CardCorner
import com.android.systemui.axdynamicbar.shared.DarkCard
import com.android.systemui.axdynamicbar.shared.DynamicIslandTheme
import com.android.systemui.axdynamicbar.shared.LocalCardInk
import com.android.systemui.axdynamicbar.shared.LocalIslandTheme
import com.android.systemui.axdynamicbar.shared.currentIslandPalette
import com.android.systemui.axdynamicbar.shared.headsUpSurfaceBlur
import com.android.systemui.axdynamicbar.shared.rememberCardInk
import com.android.systemui.axdynamicbar.shared.rememberHeadsUpBlurConfig
import com.android.systemui.axdynamicbar.shared.rememberSurfaceBlurActive
import com.android.systemui.axdynamicbar.shared.GreenAccent
import com.android.systemui.axdynamicbar.shared.LocalObsidianIsland
import com.android.systemui.axdynamicbar.shared.ObsidianAccent
import com.android.systemui.axdynamicbar.shared.ObsidianOnAccent
import com.android.systemui.axdynamicbar.shared.ObsidianOnCard
import com.android.systemui.axdynamicbar.shared.ObsidianPillBg
import com.android.systemui.axdynamicbar.shared.ObsidianSecondary
import com.android.systemui.axdynamicbar.shared.ObsidianSky
import com.android.systemui.axdynamicbar.shared.OnCardText
import com.android.systemui.axdynamicbar.shared.dynamicIslandSurface
import com.android.systemui.axdynamicbar.shared.RedAccent
import com.android.systemui.axdynamicbar.shared.ShapeCard
import com.android.systemui.axdynamicbar.shared.ShapeChip
import com.android.systemui.axdynamicbar.shared.ShapeIconMedium
import com.android.systemui.axdynamicbar.shared.ShapeSm
import com.android.systemui.axdynamicbar.shared.SizeActionHeight
import com.android.systemui.axdynamicbar.shared.SizeCompactIcon
import com.android.systemui.axdynamicbar.shared.SizeIconSm
import com.android.systemui.axdynamicbar.shared.SpaceLg
import com.android.systemui.axdynamicbar.shared.SpaceMd
import com.android.systemui.axdynamicbar.shared.SpaceSm
import com.android.systemui.axdynamicbar.shared.SpaceXs
import com.android.systemui.axdynamicbar.shared.SpaceXxl
import com.android.systemui.axdynamicbar.shared.SubtleGray
import com.android.systemui.axdynamicbar.shared.chipAccentColorFor
import com.android.systemui.axdynamicbar.shared.chipContentColorOn
import com.android.systemui.axdynamicbar.shared.sendWithBal
import com.android.systemui.axdynamicbar.shared.toScaledBitmap
import com.android.systemui.res.R
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val MAX_COLLAPSED_ACTIONS = 2
internal const val REPLY_WINDOW_FOCUS_TIMEOUT_MS = 500L
private const val MAX_EXPANDED_ACTIONS = 3
private val ThumbnailSize = 44.dp

private object AlertCardScenes {
    val Compact = SceneKey("AlertCompact")
    val Collapsed = SceneKey("AlertCollapsed")
    val Expanded = SceneKey("AlertExpanded")
}

private object AlertCardElements {
    val AppIcon = ElementKey("AlertAppIcon")
    val CompactLabel = ElementKey("AlertCompactLabel")
    val CompactExpand = ElementKey("AlertCompactExpand")
    val Avatar = ElementKey("AlertAvatar")
    val SenderName = ElementKey("AlertSenderName")
    val CardContent = ElementKey("AlertCardContent")
    val CardExpand = ElementKey("AlertCardExpand")
}

private const val SPRING_STIFFNESS = 500f
private const val SPRING_DAMPING = 0.9f

private val alertCardTransitions = transitions {
    from(AlertCardScenes.Compact, to = AlertCardScenes.Expanded) {
        spec = spring(stiffness = SPRING_STIFFNESS, dampingRatio = SPRING_DAMPING)
        sharedElement(AlertCardElements.AppIcon)
        fade(AlertCardElements.CompactLabel)
        fade(AlertCardElements.CompactExpand)
        fade(AlertCardElements.CardContent)
        fade(AlertCardElements.CardExpand)
    }
    from(AlertCardScenes.Compact, to = AlertCardScenes.Collapsed) {
        spec = spring(stiffness = SPRING_STIFFNESS, dampingRatio = SPRING_DAMPING)
        sharedElement(AlertCardElements.AppIcon)
        fade(AlertCardElements.CompactLabel)
        fade(AlertCardElements.CompactExpand)
        fade(AlertCardElements.CardContent)
        fade(AlertCardElements.CardExpand)
    }
    from(AlertCardScenes.Collapsed, to = AlertCardScenes.Expanded) {
        spec = spring(stiffness = SPRING_STIFFNESS, dampingRatio = SPRING_DAMPING)
        sharedElement(AlertCardElements.AppIcon)
        sharedElement(AlertCardElements.Avatar)
        sharedElement(AlertCardElements.SenderName)
        sharedElement(AlertCardElements.CardExpand)
    }
}

private suspend fun PointerInputScope.detectInteractionGesture(
    onStart: () -> Unit,
    onEnd: () -> Unit,
) {
    awaitEachGesture {
        var ev: PointerEvent
        do {
            ev = awaitPointerEvent(PointerEventPass.Final)
        } while (!ev.changes.any { it.changedToDownIgnoreConsumed() })
        onStart()
        do {
            ev = awaitPointerEvent(PointerEventPass.Final)
        } while (ev.changes.any { it.pressed })
        onEnd()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NotificationAlertCard(
    notification: IslandEvent.Notification,
    interactor: IslandActions,
    onDismiss: () -> Unit,
    initiallyCompact: Boolean = false,
    notifStyle: IslandNotifStyle = IslandNotifStyle.CLASSIC,
    customCornerDp: Int = -1,
    showActions: Boolean = true,
    showAppName: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val extras = notification.sbn.notification?.extras
    val isCall = extras?.let {
        it.containsKey(Notification.EXTRA_ANSWER_INTENT) ||
            it.containsKey(Notification.EXTRA_DECLINE_INTENT) ||
            it.containsKey(Notification.EXTRA_HANG_UP_INTENT)
    } ?: false
    val title = notification.title
    val body = notification.text
    val groupTitle = resolveGroupTitle(notification)
    val redundantGroupTitle =
        (groupTitle != null && (
            title == groupTitle ||
                (notification.senderName != null && (
                    title == notification.senderName ||
                        title == "$groupTitle: ${notification.senderName}" ||
                        title == "$groupTitle · ${notification.senderName}"
                    ))
            )) ||
            (notification.senderName != null && title == notification.senderName)
    val hasTitleAndBody = title != null && !redundantGroupTitle && !body.isNullOrEmpty()
    val buttonCount = notification.actions.size + if (notification.replyAction != null) 1 else 0
    val hasExtraActions = buttonCount > MAX_COLLAPSED_ACTIONS
    val hasExpandableContent = !isCall && (hasTitleAndBody || hasExtraActions)
    val accent = chipAccentColorFor(notification)
    var showReply by remember(notification.sbn.key) { mutableStateOf(false) }
    var gesturePressed by remember { mutableStateOf(false) }
    var replyFocused by remember(notification.sbn.key) { mutableStateOf(false) }
    val currentInteractor by rememberUpdatedState(interactor)

    // Card is held while a finger is down OR the reply field has focus.
    val holding = gesturePressed || replyFocused
    val lastHolding = remember { booleanArrayOf(false) }
    LaunchedEffect(holding) {
        if (holding == lastHolding[0]) return@LaunchedEffect
        lastHolding[0] = holding
        if (holding) currentInteractor.onNotificationAlertInteractionStart()
        else currentInteractor.onNotificationAlertInteractionEnd()
    }
    val scope = rememberCoroutineScope()

    val effectiveCompact =
        !isCall && (initiallyCompact || notifStyle == IslandNotifStyle.MINIMAL_TICKER)
    val initialScene = if (effectiveCompact) AlertCardScenes.Compact
        else AlertCardScenes.Expanded
    val stlState = rememberMutableSceneTransitionLayoutState(
        initialScene = initialScene,
        transitions = alertCardTransitions,
    )

    DisposableEffect(Unit) {
        onDispose { interactor.onNotificationAlertInteractionEnd() }
    }

    val isDark = isSystemInDarkTheme()
    val blurConfig = rememberHeadsUpBlurConfig()
    val activeIslandTheme = LocalIslandTheme.current
    val activePalette = currentIslandPalette(activeIslandTheme)
    val effectiveContentTheme = when (notifStyle) {
        IslandNotifStyle.EXPRESSIVE_CARD -> DynamicIslandTheme.MATERIAL_YOU
        IslandNotifStyle.LIQUID_GLASS -> DynamicIslandTheme.LIQUID_GLASS
        else -> activeIslandTheme
    }
    val resolvedCornerDp =
        if (customCornerDp >= 0) customCornerDp.dp
        else if (notifStyle == IslandNotifStyle.MINIMAL_TICKER) 26.dp
        else 28.dp
    val resolvedShape =
        if (customCornerDp >= 0 || notifStyle == IslandNotifStyle.MINIMAL_TICKER)
            RoundedCornerShape(resolvedCornerDp)
        else ShapeCard

    val defaultFill = when (notifStyle) {
        IslandNotifStyle.EXPRESSIVE_CARD ->
            MaterialTheme.colorScheme.surfaceContainerHigh
                .copy(alpha = if (isDark) 0.78f else 0.84f)
        IslandNotifStyle.LIQUID_GLASS -> if (isDark) Color(0xA6141722) else Color(0xCCF2F6FF)
        else ->
            if (activePalette.blurBg.alpha < 0.99f) activePalette.blurBg
            else activePalette.bg.copy(alpha = 0.78f)
    }
    var cardBounds by remember { mutableStateOf<Rect?>(null) }
    val seeThrough = rememberSurfaceBlurActive() && blurConfig.shouldBlur
    val cardInk = rememberCardInk(
        fill = if (seeThrough) blurConfig.tint(defaultFill) else null,
        own = currentIslandPalette(effectiveContentTheme).onCard,
        bounds = { cardBounds },
    )

    val cardSurfaceModifier: Modifier = Modifier.onGloballyPositioned { coordinates ->
        val at = coordinates.positionOnScreen()
        val left = at.x.roundToInt().coerceAtLeast(0)
        val top = at.y.roundToInt().coerceAtLeast(0)
        cardBounds = Rect(left, top, left + coordinates.size.width, top + coordinates.size.height)
    }.then(when (notifStyle) {
        IslandNotifStyle.EXPRESSIVE_CARD -> {
            val baseBg = MaterialTheme.colorScheme.surfaceContainerHigh
            val tintOverlay = accent.copy(alpha = if (isDark) 0.16f else 0.10f)
            Modifier
                .headsUpSurfaceBlur(
                    shape = resolvedShape,
                    cornerRadius = resolvedCornerDp,
                    config = blurConfig,
                    defaultBlurFillColor = defaultFill,
                    fallbackFillColor = baseBg,
                )
                .background(
                    Brush.linearGradient(
                        listOf(tintOverlay, Color.Transparent),
                    ),
                )
                .border(1.25.dp, accent.copy(alpha = if (isDark) 0.42f else 0.30f), resolvedShape)
        }
        IslandNotifStyle.LIQUID_GLASS -> {
            val glassFallback = if (isDark) Color(0xE6141722) else Color(0xF0F2F6FF)
            val rimBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = if (isDark) 0.48f else 0.78f),
                    0.35f to accent.copy(alpha = 0.28f),
                    1.0f to Color.White.copy(alpha = if (isDark) 0.12f else 0.26f),
                ),
            )
            Modifier
                .headsUpSurfaceBlur(
                    shape = resolvedShape,
                    cornerRadius = resolvedCornerDp,
                    config = blurConfig,
                    defaultBlurFillColor = defaultFill,
                    fallbackFillColor = glassFallback,
                )
                .border(1.dp, rimBrush, resolvedShape)
        }
        else -> {
            if (blurConfig.shouldBlur) {
                val themeFallback = activePalette.bg
                val borderColor =
                    if (activePalette.hasBorder) activePalette.border
                    else Color.Transparent
                Modifier
                    .headsUpSurfaceBlur(
                        shape = resolvedShape,
                        cornerRadius = resolvedCornerDp,
                        config = blurConfig,
                        defaultBlurFillColor = defaultFill,
                        fallbackFillColor = themeFallback,
                    )
                    .then(
                        if (activePalette.hasBorder) {
                            Modifier.border(
                                width = activePalette.borderWidth.coerceAtLeast(0.75.dp),
                                color = borderColor,
                                shape = resolvedShape,
                            )
                        } else {
                            Modifier
                        }
                    )
            } else if (customCornerDp >= 0) {
                Modifier
                    .clip(resolvedShape)
                    .dynamicIslandSurface(accent, showShadow = isDark)
                    .clip(resolvedShape)
            } else {
                Modifier.dynamicIslandSurface(accent, showShadow = isDark)
            }
        }
    })

    MagneticSwipeToDismiss(
        onDismiss = {
            if (showReply) interactor.onFocusableRequested?.invoke(false)
            onDismiss()
        },
        modifier = modifier,
        allowUpDismiss = true,
    ) {
        CompositionLocalProvider(
            LocalObsidianIsland provides true,
            LocalIslandTheme provides effectiveContentTheme,
            LocalCardInk provides cardInk,
        ) {
        if (notifStyle == IslandNotifStyle.SPLIT_BUBBLE && !isCall) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .pointerInput(Unit) {
                        detectInteractionGesture(
                            onStart = { gesturePressed = true },
                            onEnd = { gesturePressed = false },
                        )
                    },
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .let { base ->
                            if (blurConfig.shouldBlur) {
                                val bubbleBlurFill =
                                    if (activePalette.blurBg.alpha < 0.99f) activePalette.blurBg
                                    else activePalette.bg.copy(alpha = 0.78f)
                                base.headsUpSurfaceBlur(
                                    shape = CircleShape,
                                    cornerRadius = 24.dp,
                                    config = blurConfig,
                                    defaultBlurFillColor = bubbleBlurFill,
                                    fallbackFillColor = activePalette.bg,
                                )
                            } else {
                                base.clip(CircleShape)
                                    .dynamicIslandSurface(accent, showShadow = isDark)
                            }
                        }
                        .border(1.5.dp, accent.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    NotifAvatar(
                        notification = notification,
                        accent = accent,
                        size = 38.dp,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f).then(cardSurfaceModifier),
                ) {
                    SceneTransitionLayout(state = stlState) {
                        scene(AlertCardScenes.Compact) {
                            CompactScene(
                                notification = notification,
                                accent = accent,
                                isTicker = false,
                                hideAvatar = true,
                                onExpand = {
                                    stlState.setTargetScene(AlertCardScenes.Expanded, scope)
                                },
                            )
                        }
                        scene(AlertCardScenes.Collapsed) {
                            CardScene(
                                notification = notification,
                                accent = accent,
                                expanded = false,
                                isCall = false,
                                initiallyCompact = effectiveCompact,
                                hasExpandableContent = hasExpandableContent,
                                hasTitleAndBody = hasTitleAndBody,
                                showReply = showReply,
                                showActions = showActions,
                                showAppName = showAppName,
                                hideAvatar = true,
                                avatarSize = 40.dp,
                                interactor = interactor,
                                onDismiss = onDismiss,
                                onExpandToggle = {
                                    stlState.setTargetScene(AlertCardScenes.Expanded, scope)
                                },
                                onCollapseToCompact = {
                                    stlState.setTargetScene(AlertCardScenes.Compact, scope)
                                },
                                onShowReply = { showReply = true },
                                onSentReply = { showReply = false; onDismiss() },
                                onReplyFocusChange = { replyFocused = it },
                            )
                        }
                        scene(AlertCardScenes.Expanded) {
                            CardScene(
                                notification = notification,
                                accent = accent,
                                expanded = true,
                                isCall = false,
                                initiallyCompact = effectiveCompact,
                                hasExpandableContent = hasExpandableContent,
                                hasTitleAndBody = hasTitleAndBody,
                                showReply = showReply,
                                showActions = showActions,
                                showAppName = showAppName,
                                hideAvatar = true,
                                avatarSize = 40.dp,
                                interactor = interactor,
                                onDismiss = onDismiss,
                                onExpandToggle = {
                                    val target = if (effectiveCompact) AlertCardScenes.Compact
                                        else AlertCardScenes.Collapsed
                                    stlState.setTargetScene(target, scope)
                                },
                                onCollapseToCompact = {
                                    stlState.setTargetScene(AlertCardScenes.Compact, scope)
                                },
                                onShowReply = { showReply = true },
                                onSentReply = { showReply = false; onDismiss() },
                                onReplyFocusChange = { replyFocused = it },
                            )
                        }
                    }
                }
            }
        } else {
        Column(
            modifier = Modifier.fillMaxWidth()
                .pointerInput(Unit) {
                    detectInteractionGesture(
                        onStart = { gesturePressed = true },
                        onEnd = { gesturePressed = false },
                    )
                }
                .then(cardSurfaceModifier),
        ) {
            val expressiveAvatarSize =
                if (notifStyle == IslandNotifStyle.EXPRESSIVE_CARD) 46.dp else 40.dp
            SceneTransitionLayout(state = stlState) {
                scene(AlertCardScenes.Compact) {
                    CompactScene(
                        notification = notification,
                        accent = accent,
                        isTicker = notifStyle == IslandNotifStyle.MINIMAL_TICKER,
                        hideAvatar = false,
                        onExpand = {
                            stlState.setTargetScene(AlertCardScenes.Expanded, scope)
                        },
                    )
                }
                scene(AlertCardScenes.Collapsed) {
                    CardScene(
                        notification = notification,
                        accent = accent,
                        expanded = false,
                        isCall = isCall,
                        initiallyCompact = effectiveCompact,
                        hasExpandableContent = hasExpandableContent,
                        hasTitleAndBody = hasTitleAndBody,
                        showReply = showReply,
                        showActions = showActions,
                        showAppName = showAppName,
                        hideAvatar = false,
                        avatarSize = expressiveAvatarSize,
                        interactor = interactor,
                        onDismiss = onDismiss,
                        onExpandToggle = {
                            stlState.setTargetScene(AlertCardScenes.Expanded, scope)
                        },
                        onCollapseToCompact = {
                            stlState.setTargetScene(AlertCardScenes.Compact, scope)
                        },
                        onShowReply = { showReply = true },
                        onSentReply = { showReply = false; onDismiss() },
                        onReplyFocusChange = { replyFocused = it },
                    )
                }
                scene(AlertCardScenes.Expanded) {
                    CardScene(
                        notification = notification,
                        accent = accent,
                        expanded = true,
                        isCall = isCall,
                        initiallyCompact = effectiveCompact,
                        hasExpandableContent = hasExpandableContent,
                        hasTitleAndBody = hasTitleAndBody,
                        showReply = showReply,
                        showActions = showActions,
                        showAppName = showAppName,
                        hideAvatar = false,
                        avatarSize = expressiveAvatarSize,
                        interactor = interactor,
                        onDismiss = onDismiss,
                        onExpandToggle = {
                            val target = if (effectiveCompact) AlertCardScenes.Compact
                                else AlertCardScenes.Collapsed
                            stlState.setTargetScene(target, scope)
                        },
                        onCollapseToCompact = {
                            stlState.setTargetScene(AlertCardScenes.Compact, scope)
                        },
                        onShowReply = { showReply = true },
                        onSentReply = { showReply = false; onDismiss() },
                        onReplyFocusChange = { replyFocused = it },
                    )
                }
            }
        }
        }
        }
    }
}

@Composable
private fun ContentScope.CompactScene(
    notification: IslandEvent.Notification,
    accent: Color,
    isTicker: Boolean = false,
    hideAvatar: Boolean = false,
    onExpand: () -> Unit,
) {
    Surface(
        onClick = onExpand,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(
                    horizontal = if (isTicker) 12.dp else 14.dp,
                    vertical = if (isTicker) 7.dp else 10.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isTicker) 8.dp else 10.dp),
        ) {
            if (!hideAvatar) {
                NotifAvatar(
                    notification = notification,
                    accent = accent,
                    size = if (isTicker) 26.dp else 34.dp,
                    modifier = Modifier.element(AlertCardElements.AppIcon),
                )
            }
            val groupTitle = resolveGroupTitle(notification)
            val senderName = notification.senderName?.takeIf { it.isNotBlank() }
            if (isTicker) {
                val label = groupTitle
                    ?: senderName
                    ?: notification.title
                    ?: notification.appName
                val rawPreview =
                    if (groupTitle != null) notification.text ?: ""
                    else notification.text ?: notification.title ?: ""
                val preview =
                    if (groupTitle != null && senderName != null) {
                        formatGroupPreviewText(senderName, rawPreview)
                    } else {
                        rawPreview
                    }
                Row(
                    modifier = Modifier
                        .element(AlertCardElements.CompactLabel)
                        .weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        label,
                        color = ObsidianOnCard,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (preview.isNotEmpty() && preview != label) {
                        Text(
                            preview,
                            color = ObsidianSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .element(AlertCardElements.CompactLabel)
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    val label = groupTitle
                        ?: senderName
                        ?: notification.title
                        ?: notification.appName
                    Text(
                        label,
                        color = OnCardText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val rawPreview =
                        if (groupTitle != null) notification.text ?: ""
                        else notification.text ?: notification.title ?: ""
                    if (groupTitle != null && senderName != null) {
                        val styledPreview =
                            buildGroupMessageLine(
                                senderName = senderName,
                                body = rawPreview,
                                senderColor = OnCardText.copy(alpha = 0.92f),
                                bodyColor = SubtleGray,
                            )
                        if (styledPreview.isNotEmpty()) {
                            Text(
                                styledPreview,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else if (rawPreview.isNotEmpty() && rawPreview != label) {
                        Text(
                            rawPreview,
                            color = SubtleGray,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            ExpandChip(
                Icons.Filled.ExpandMore,
                accent,
                onExpand,
                Modifier.element(AlertCardElements.CompactExpand),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContentScope.CardScene(
    notification: IslandEvent.Notification,
    accent: Color,
    expanded: Boolean,
    isCall: Boolean,
    initiallyCompact: Boolean,
    hasExpandableContent: Boolean,
    hasTitleAndBody: Boolean,
    showReply: Boolean,
    showActions: Boolean = true,
    showAppName: Boolean = true,
    hideAvatar: Boolean = false,
    avatarSize: Dp = 40.dp,
    interactor: IslandActions,
    onDismiss: () -> Unit,
    onExpandToggle: () -> Unit,
    onCollapseToCompact: () -> Unit,
    onShowReply: () -> Unit,
    onSentReply: () -> Unit,
    onReplyFocusChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val title = notification.title
    val body = notification.text

    Column(modifier = Modifier.element(AlertCardElements.CardContent).fillMaxWidth()) {
        Surface(
            onClick = {
                try { notification.sbn.notification?.contentIntent?.sendWithBal(context) }
                catch (_: PendingIntent.CanceledException) {}
                if (showReply) interactor.onFocusableRequested?.invoke(false)
                if (!isCall) onDismiss()
            },
            color = Color.Transparent,
            modifier = Modifier.fillMaxWidth(),
        ) {
            val groupTitle = resolveGroupTitle(notification)
            val senderName = notification.senderName?.takeIf { it.isNotBlank() }
            val headerTitle = groupTitle ?: senderName ?: notification.title ?: notification.appName
            val appTag = notification.appName
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!hideAvatar) {
                    Box(modifier = Modifier.element(AlertCardElements.AppIcon)) {
                        NotifAvatar(
                            notification = notification,
                            accent = accent,
                            size = avatarSize,
                            modifier = Modifier.element(AlertCardElements.Avatar),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            headerTitle,
                            color = ObsidianOnCard,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).element(AlertCardElements.SenderName),
                        )
                        if (showAppName && appTag.isNotEmpty() && appTag != headerTitle) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                appTag,
                                color = ObsidianSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    val bodyMaxLines = if (expanded) 5 else 2
                    if (groupTitle != null && senderName != null) {
                        val styledMessage =
                            buildGroupMessageLine(
                                senderName = senderName,
                                body = body ?: "",
                                senderColor = ObsidianOnCard.copy(alpha = 0.96f),
                                bodyColor = ObsidianOnCard.copy(alpha = 0.84f),
                            )
                        if (styledMessage.isNotEmpty()) {
                            Text(
                                styledMessage,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = bodyMaxLines,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else if (expanded && hasTitleAndBody) {
                        Text(
                            title!!,
                            color = ObsidianOnCard.copy(alpha = 0.92f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            body!!,
                            color = ObsidianOnCard.copy(alpha = 0.84f),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = bodyMaxLines,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        val preview = body ?: title ?: ""
                        if (preview.isNotEmpty() && preview != headerTitle) {
                            Text(
                                preview,
                                color = ObsidianOnCard.copy(alpha = 0.84f),
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = bodyMaxLines,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (isCall) {
                    CallActions(notification, interactor, onDismiss)
                } else {
                    notification.notificationImage?.let { img ->
                        Image(
                            bitmap = img.toScaledBitmap(ThumbnailSize),
                            contentDescription = null,
                            modifier = Modifier.size(ThumbnailSize).clip(ShapeSm),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
            }
        }

        val hasReply = notification.replyAction != null
        val hasActions = showActions && (notification.actions.isNotEmpty() || hasReply)
        if (!isCall && !showReply && hasActions) {
            Box(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 14.dp),
            ) {
                AlertActions(
                    notification = notification,
                    accent = accent,
                    maxButtons = if (expanded) MAX_EXPANDED_ACTIONS else MAX_COLLAPSED_ACTIONS,
                    onDismiss = onDismiss,
                    onReplyClick = onShowReply,
                )
            }
        }

        if (showReply && notification.replyAction != null) {
            ReplyField(
                reply = notification.replyAction!!,
                accent = accent,
                interactor = interactor,
                onSent = onSentReply,
                onFocusChange = onReplyFocusChange,
            )
        }
    }
}

@Composable
private fun NotifAvatar(
    notification: IslandEvent.Notification,
    accent: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val icon = notification.senderIcon ?: notification.appIcon

    if (notification.isConversation && notification.senderIcon != null && notification.appIcon != null) {
        Box(modifier = modifier) {
            BadgedContactIcon(icon!!, notification.appIcon!!, size, (size.value * 0.42f).dp, true)
        }
    } else if (icon != null) {
        Box(
            modifier = modifier.size(size).clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = icon.toScaledBitmap(size),
                contentDescription = null,
                modifier = Modifier.size(size),
                contentScale = ContentScale.Crop,
            )
        }
    } else {
        Box(
            modifier = modifier.size(size).clip(CircleShape).background(
                Brush.linearGradient(listOf(ObsidianSky, ObsidianAccent))
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Notifications, null, tint = Color.White, modifier = Modifier.size(SizeIconSm))
        }
    }
}

@Composable
private fun AlertActions(
    notification: IslandEvent.Notification,
    accent: Color,
    maxButtons: Int,
    onDismiss: () -> Unit,
    onReplyClick: () -> Unit,
) {
    val context = LocalContext.current
    val reply = notification.replyAction
    val appActions = notification.actions.take(maxButtons - if (reply != null) 1 else 0)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        appActions.forEach { action ->
            AlertActionPill(
                label = action.label.toString(),
                contentColor = ObsidianOnCard,
                backgroundColor = ObsidianPillBg,
                onClick = {
                    try { action.action.actionIntent?.sendWithBal(context) }
                    catch (_: PendingIntent.CanceledException) {}
                    onDismiss()
                },
            )
        }
        if (reply != null) {
            AlertActionPill(
                label = reply.label.toString(),
                contentColor = ObsidianOnAccent,
                backgroundColor = ObsidianAccent,
                onClick = onReplyClick,
            )
        }
    }
}

@Composable
private fun AlertActionPill(
    label: String,
    contentColor: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, shape = ShapeChip, color = backgroundColor, modifier = modifier) {
        Row(
            modifier = Modifier.height(32.dp).padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            if (icon != null) {
                Icon(icon, null, tint = contentColor, modifier = Modifier.size(14.dp))
            }
            Text(
                label,
                color = contentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CallActions(
    notification: IslandEvent.Notification,
    interactor: IslandActions,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val extras = notification.sbn.notification?.extras
    val isIncoming = extras?.containsKey(Notification.EXTRA_ANSWER_INTENT) == true
    val answerPi = extras?.getParcelable(Notification.EXTRA_ANSWER_INTENT, PendingIntent::class.java)
    val declinePi = extras?.getParcelable(Notification.EXTRA_DECLINE_INTENT, PendingIntent::class.java)
    val hangUpPi = extras?.getParcelable(Notification.EXTRA_HANG_UP_INTENT, PendingIntent::class.java)

    Row(horizontalArrangement = Arrangement.spacedBy(SpaceMd)) {
        if (isIncoming) {
            val answerAction = notification.actions.firstOrNull { a ->
                answerPi != null && a.action.actionIntent == answerPi
            }
            val declineAction = notification.actions.firstOrNull { a ->
                val pi = a.action.actionIntent
                (declinePi != null && pi == declinePi) || (hangUpPi != null && pi == hangUpPi)
            }
            declineAction?.let { action ->
                ActionCircle(Icons.Filled.CallEnd, RedAccent, chipContentColorOn(RedAccent)) {
                    try { action.action.actionIntent?.sendWithBal(context) }
                    catch (_: PendingIntent.CanceledException) {}
                    onDismiss()
                }
            }
            answerAction?.let { action ->
                ActionCircle(Icons.Filled.Call, GreenAccent, chipContentColorOn(GreenAccent)) {
                    try { action.action.actionIntent?.sendWithBal(context) }
                    catch (_: PendingIntent.CanceledException) {}
                    onDismiss()
                }
            }
        } else {
            val endAction = if (hangUpPi != null) {
                notification.actions.firstOrNull { it.action.actionIntent == hangUpPi }
            } else {
                notification.actions.firstOrNull { a ->
                    val semantic = a.action.semanticAction
                    semantic != Notification.Action.SEMANTIC_ACTION_MUTE &&
                        semantic != Notification.Action.SEMANTIC_ACTION_UNMUTE
                }
            }
            endAction?.let { action ->
                val drawable = action.action.getIcon()?.loadDrawable(context)
                if (drawable != null) {
                    DrawableActionCircle(drawable, RedAccent, chipContentColorOn(RedAccent)) {
                        try { action.action.actionIntent?.sendWithBal(context) }
                        catch (_: PendingIntent.CanceledException) {}
                        onDismiss()
                    }
                } else {
                    ActionCircle(Icons.Filled.CallEnd, RedAccent, chipContentColorOn(RedAccent)) {
                        try { action.action.actionIntent?.sendWithBal(context) }
                        catch (_: PendingIntent.CanceledException) {}
                        onDismiss()
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionCircle(
    icon: ImageVector,
    bg: Color,
    tint: Color,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, shape = CircleShape, color = bg, modifier = Modifier.size(36.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(36.dp)) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun ExpandChip(
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The color of the app can get lost on a see-through card
    val ink = LocalCardInk.current
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = ink?.overlay ?: accent.copy(alpha = AlphaIconBg),
        modifier = modifier.size(36.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(36.dp)) {
            Icon(
                icon,
                contentDescription = null,
                tint = ink?.text ?: accent,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun DrawableActionCircle(
    drawable: Drawable,
    bg: Color,
    tint: Color,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, shape = CircleShape, color = bg, modifier = Modifier.size(36.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(36.dp)) {
            Image(
                bitmap = drawable.toScaledBitmap(18.dp),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                colorFilter = ColorFilter.tint(tint),
            )
        }
    }
}

@Composable
private fun ReplyField(
    reply: IslandEvent.ReplyAction,
    accent: Color,
    interactor: IslandActions,
    onSent: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
) {
    var replyText by remember { mutableStateOf("") }
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    val currentOnFocusChange by rememberUpdatedState(onFocusChange)
    val currentInteractor by rememberUpdatedState(interactor)
    val windowInfo = LocalWindowInfo.current

    LaunchedEffect(Unit) {
        interactor.onAlertReplyActiveChanged(true)
        interactor.onFocusableRequested?.invoke(true)
        // updateViewLayout has not given this window focus yet. Requesting it
        // in the same frame is rejected, so the keyboard never opens.
        withTimeoutOrNull(REPLY_WINDOW_FOCUS_TIMEOUT_MS) {
            snapshotFlow { windowInfo.isWindowFocused }.first { it }
        }
        focusRequester.requestFocus()
    }

    DisposableEffect(Unit) {
        onDispose {
            currentOnFocusChange(false)
            currentInteractor.onAlertReplyActiveChanged(false)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.weight(1f)
                .height(34.dp)
                .clip(ShapeChip)
                .background(ObsidianPillBg)
                .border(1.dp, ObsidianOnCard.copy(alpha = 0.18f), ShapeChip)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = replyText,
                onValueChange = { replyText = it },
                modifier = Modifier.fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged {
                        interactor.onFocusableRequested?.invoke(it.isFocused)
                        onFocusChange(it.isFocused)
                    },
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    color = ObsidianOnCard,
                    fontSize = 12.5.sp,
                ),
                singleLine = true,
                cursorBrush = SolidColor(ObsidianAccent),
                decorationBox = { inner ->
                    if (replyText.isEmpty()) {
                        Text(
                            reply.label.toString(),
                            color = ObsidianSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                        )
                    }
                    inner()
                },
            )
        }
        Surface(
            onClick = {
                if (replyText.isNotEmpty()) {
                    val intent = Intent().apply {
                        val results = Bundle().apply {
                            putCharSequence(reply.remoteInput.resultKey, replyText)
                        }
                        RemoteInput.addResultsToIntent(arrayOf(reply.remoteInput), this, results)
                    }
                    try { reply.action.actionIntent?.sendWithBal(context, intent) }
                    catch (e: Exception) { Log.w("NotificationReply", "Failed to send reply", e) }
                    replyText = ""
                    interactor.onFocusableRequested?.invoke(false)
                    onSent()
                }
            },
            shape = ShapeChip,
            color = ObsidianAccent.copy(alpha = if (replyText.isNotEmpty()) 1f else 0.45f),
            modifier = Modifier.height(34.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 13.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = null,
                    tint = ObsidianOnAccent,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

internal fun resolveGroupTitle(notification: IslandEvent.Notification): String? {
    val convTitle = notification.conversationTitle?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val sender = notification.senderName?.trim()?.takeIf { it.isNotEmpty() }
    if (sender != null && convTitle.equals(sender, ignoreCase = true)) {
        return null
    }
    return if (notification.isGroupConversation || sender != null) convTitle else null
}

private fun formatGroupPreviewText(senderName: String, body: String): String {
    val cleanBody = body.trim()
    if (cleanBody.isEmpty()) return senderName
    if (cleanBody.startsWith("$senderName:", ignoreCase = true)) return cleanBody
    return "$senderName: $cleanBody"
}

private fun buildGroupMessageLine(
    senderName: String,
    body: String,
    senderColor: Color,
    bodyColor: Color,
): AnnotatedString {
    val cleanBody = body.trim()
    val hasSenderPrefix = cleanBody.startsWith("$senderName:", ignoreCase = true)
    val strippedBody =
        if (hasSenderPrefix) cleanBody.substring(senderName.length + 1).trimStart()
        else cleanBody
    return buildAnnotatedString {
        withStyle(SpanStyle(color = senderColor, fontWeight = FontWeight.SemiBold)) {
            append(senderName)
            if (strippedBody.isNotEmpty()) append(": ")
        }
        if (strippedBody.isNotEmpty()) {
            withStyle(SpanStyle(color = bodyColor)) {
                append(strippedBody)
            }
        }
    }
}
