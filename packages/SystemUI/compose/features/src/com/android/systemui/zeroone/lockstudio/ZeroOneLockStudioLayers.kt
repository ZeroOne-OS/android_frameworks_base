/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone.lockstudio

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.text.format.DateFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan
import kotlinx.coroutines.delay

/**
 * Shared runtime state between LockscreenContent, SmallClockRegionElement, and
 * ZeroOneLockStudioDepthForegroundLayer so depth foreground & backdrop stay 100%
 * synchronized with native lockscreen transitions without extra ViewModel plumbing.
 */
object ZeroOneLockStudioRuntimeState {
    val smallClockActive = mutableStateOf(false)
    val isDozing = mutableStateOf(false)
    val hasNotifications = mutableStateOf(false)
}

data class LockStudioClockPlacement(
    val anchorX: Float,
    val anchorY: Float,
    val effectiveScale: Float,
    val topScreenPx: Float,
    val bottomScreenPx: Float,
)

private fun estimateLocalClockExtents(
    config: ZeroOneLockStudioConfig,
    w: Float,
    density: Float,
    scale: Float,
): Pair<Float, Float> {
    val lineH = config.lineHeightScale
    var topY: Float
    var bottomY: Float

    when (config.layout) {
        LockStudioKeys.LAYOUT_HORIZONTAL -> {
            val ts = w * 0.25f * scale
            topY = -0.58f * ts
            bottomY = 0.58f * ts
        }
        LockStudioKeys.LAYOUT_MINIMAL_PILL -> {
            val ts = w * 0.19f * scale
            val padY = 14f * density
            topY = -0.58f * ts - padY
            bottomY = 0.58f * ts + padY
        }
        LockStudioKeys.LAYOUT_SPLIT_BAR -> {
            val ts = w * 0.24f * scale
            topY = -0.58f * ts
            bottomY = 0.58f * ts
        }
        LockStudioKeys.LAYOUT_ANALOG_HYBRID -> {
            val r = w * 0.24f * scale
            topY = -r - 4f * density
            bottomY = r + 4f * density
        }
        LockStudioKeys.LAYOUT_DOT_MATRIX -> {
            val cell = (w * 0.74f * scale) / 25.5f
            val totalH = cell * 7f
            topY = -totalH / 2f - 4f * density
            bottomY = totalH / 2f + 4f * density
        }
        LockStudioKeys.LAYOUT_WORD_CLOCK -> {
            val ts = w * 0.145f * scale
            val step = ts * 1.02f * lineH
            val totalH = step * 3f
            topY = -totalH / 2f
            bottomY = totalH / 2f + ts * 0.24f
        }
        LockStudioKeys.LAYOUT_MAGAZINE_FRAME -> {
            val ts = w * 0.24f * scale
            topY = -0.58f * ts - 26f * density
            bottomY = 0.58f * ts + 22f * density
        }
        LockStudioKeys.LAYOUT_ORBIT_RINGS -> {
            val r = w * 0.26f * scale
            topY = -r - 6f * density
            bottomY = r + 6f * density
        }
        LockStudioKeys.LAYOUT_DIAGONAL -> {
            val ts = w * 0.34f * scale
            val stepY = ts * 0.42f * lineH
            topY = -stepY - 0.92f * ts
            bottomY = stepY + 0.80f * ts
        }
        LockStudioKeys.LAYOUT_ASYMMETRIC -> {
            val ts = w * 0.34f * scale
            topY = -0.68f * ts
            bottomY = 0.68f * ts
        }
        LockStudioKeys.LAYOUT_VERTICAL -> {
            val ts = w * 0.28f * scale
            val lineStep = ts * 0.88f * lineH
            val totalH = lineStep * 4f
            val firstY = -totalH / 2f + lineStep * 0.82f
            topY = firstY - 0.92f * ts
            bottomY = firstY + lineStep * 3f + 0.24f * ts
        }
        else -> {
            val ts = when (config.layout) {
                LockStudioKeys.LAYOUT_GIANT_BLEED -> w * 0.54f * scale
                LockStudioKeys.LAYOUT_EDITORIAL -> w * 0.36f * scale
                else -> w * 0.38f * scale
            }
            val lineGap = ts * 0.84f * lineH
            topY = -lineGap * 0.10f - 0.92f * ts
            bottomY = lineGap * 0.90f + 0.24f * ts
        }
    }

    val metaSize = 15.5f * density * scale.coerceIn(0.75f, 1.35f)
    if (config.showDate) {
        when (config.datePosition) {
            LockStudioKeys.DATE_BELOW -> bottomY += 26f * density + metaSize * 0.35f
            LockStudioKeys.DATE_EDITORIAL_HEADER -> topY -= 12f * density + metaSize * 1.05f
            else -> topY -= 18f * density + metaSize * 1.05f
        }
    }
    if (config.tagline.isNotBlank()) {
        val tagExtra = if (config.showDate && config.datePosition == LockStudioKeys.DATE_BELOW) {
            28f * density
        } else {
            30f * density
        }
        bottomY += tagExtra
    }
    return topY to bottomY
}

fun computeLockStudioClockPlacement(
    config: ZeroOneLockStudioConfig,
    w: Float,
    h: Float,
    density: Float,
    statusBarPx: Float,
    compactProgress: Float,
): LockStudioClockPlacement {
    val (fullTop, fullBottom) = estimateLocalClockExtents(config, w, density, config.scale)
    val fullBlockH = (fullBottom - fullTop).coerceAtLeast(1f)

    val maxCompactH = when (config.layout) {
        LockStudioKeys.LAYOUT_HORIZONTAL,
        LockStudioKeys.LAYOUT_MINIMAL_PILL,
        LockStudioKeys.LAYOUT_ASYMMETRIC,
        LockStudioKeys.LAYOUT_SPLIT_BAR,
        LockStudioKeys.LAYOUT_DOT_MATRIX -> min(116f * density, h * 0.145f)
        LockStudioKeys.LAYOUT_ANALOG_HYBRID,
        LockStudioKeys.LAYOUT_ORBIT_RINGS -> min(140f * density, h * 0.175f)
        LockStudioKeys.LAYOUT_MAGAZINE_FRAME -> min(132f * density, h * 0.165f)
        else -> min(148f * density, h * 0.185f)
    }

    val compactScale = min(
        config.scale * 0.72f,
        config.scale * (maxCompactH / fullBlockH),
    ).coerceIn(0.28f, 0.95f)

    val (compactTop, compactBottom) = estimateLocalClockExtents(config, w, density, compactScale)
    val compactTopTargetPx = statusBarPx + 14f * density
    val compactAnchorY = compactTopTargetPx - compactTop

    val normalAnchorY = h * (0.5f + config.offsetY)
    val t = compactProgress.coerceIn(0f, 1f)
    val effectiveScale = config.scale + (compactScale - config.scale) * t
    val anchorX = w * (0.5f + config.offsetX * (1f - t * 0.85f))
    val anchorY = normalAnchorY + (compactAnchorY - normalAnchorY) * t

    val (curTop, curBottom) = estimateLocalClockExtents(config, w, density, effectiveScale)
    return LockStudioClockPlacement(
        anchorX = anchorX,
        anchorY = anchorY,
        effectiveScale = effectiveScale,
        topScreenPx = anchorY + curTop,
        bottomScreenPx = anchorY + curBottom,
    )
}

/**
 * Computes exact vertical space (below the status bar) to reserve above lockscreen
 * Smartspace, MediaCarousel, and Notifications so they never overlap the Lock Studio clock.
 */
fun computeLockStudioNotificationSpacerDp(
    config: ZeroOneLockStudioConfig,
    screenWidthPx: Float,
    screenHeightPx: Float,
    density: Float,
    statusBarPx: Float,
): Dp {
    val safeDensity = density.coerceAtLeast(1f)
    val isCompact = config.notifBehavior == LockStudioKeys.NOTIF_FADE_AND_COMPACT
    val placement = computeLockStudioClockPlacement(
        config = config,
        w = screenWidthPx.coerceAtLeast(1f),
        h = screenHeightPx.coerceAtLeast(1f),
        density = safeDensity,
        statusBarPx = statusBarPx,
        compactProgress = if (isCompact) 1f else 0f,
    )
    // If user disabled compacting and intentionally positioned clock in the lower half,
    // place notifications cleanly near the top above the clock.
    if (!isCompact && placement.topScreenPx >= screenHeightPx * 0.44f) {
        return 18.dp
    }
    val gapPx = 16f * safeDensity
    val minSpacerPx = 56f * safeDensity
    val maxSpacerPx = (screenHeightPx * 0.46f - statusBarPx).coerceAtLeast(minSpacerPx)
    val spacerPx = (placement.bottomScreenPx + gapPx - statusBarPx).coerceIn(minSpacerPx, maxSpacerPx)
    return (spacerPx / safeDensity).dp
}

/**
 * Backdrop Art + Live Atmospheric FX layer placed behind LockscreenElementKeys.Root.
 * Receives Modifier.nonAuthUI(viewModel) + effectiveLockAlpha from LockscreenContent so it
 * fades in exact lockstep with the native lockscreen on Bouncer, Shade, and Unlock.
 */
@Composable
fun ZeroOneLockStudioBackdropLayer(
    config: ZeroOneLockStudioConfig,
    isDozing: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!config.enabled) return
    val needsBackdropArt =
        config.bgBlur > 0.5f ||
            config.bgDim > 0.01f ||
            config.backdropStyle != LockStudioKeys.BACKDROP_ORIGINAL
    val needsAmbient = config.ambientEffect != LockStudioKeys.AMBIENT_NONE
    if (!needsBackdropArt && !needsAmbient) return

    val context = LocalContext.current
    val bitmaps = rememberZeroOneLockStudioBitmaps(
        enabled = config.enabled,
        depthEnabled = false,
        needsBackdrop = config.bgBlur > 0.5f || config.backdropStyle != LockStudioKeys.BACKDROP_ORIGINAL,
        depthWallpaperId = config.depthWallpaperId,
    )
    val needsGyro = !isDozing && (needsAmbient || config.parallaxStrength > 0.01f)
    val gyro = rememberGyroTilt(active = needsGyro)

    var animTimeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(!isDozing && needsAmbient) {
        if (isDozing || !needsAmbient) return@LaunchedEffect
        val startNs = System.nanoTime()
        while (true) {
            animTimeSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).toFloat()
            delay(32L)
        }
    }

    val dozeFactor by animateFloatAsState(
        targetValue = if (isDozing) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "lockstudio_bg_doze",
    )
    val (primaryArgb, secondaryArgb) = remember(config.colorMode, config.primaryColor, config.secondaryColor, context) {
        resolveClockColors(context, config)
    }
    val maxShiftPx = 38f * config.parallaxStrength * (1f - dozeFactor)

    Box(modifier = modifier.fillMaxSize()) {
        if (!isDozing && needsBackdropArt) {
            val backdropColorFilter = remember(config.backdropStyle, primaryArgb, secondaryArgb) {
                buildBackdropColorFilter(config.backdropStyle, primaryArgb, secondaryArgb)
            }
            val blurEffect = remember(config.bgBlur) {
                if (config.bgBlur > 0.5f) {
                    RenderEffect.createBlurEffect(
                        config.bgBlur * 1.6f,
                        config.bgBlur * 1.6f,
                        Shader.TileMode.CLAMP,
                    ).asComposeRenderEffect()
                } else {
                    null
                }
            }
            if (config.backdropStyle == LockStudioKeys.BACKDROP_MATTE_FRAME) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(primaryArgb).copy(alpha = 0.18f),
                                    Color(0xFF0E1118),
                                    Color(secondaryArgb).copy(alpha = 0.16f),
                                )
                            )
                        )
                        .graphicsLayer { alpha = 1f - dozeFactor },
                ) {
                    if (bitmaps.background != null) {
                        Image(
                            bitmap = bitmaps.background,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 22.dp, vertical = 72.dp)
                                .clip(RoundedCornerShape(30.dp))
                                .border(
                                    1.2.dp,
                                    Color(primaryArgb).copy(alpha = 0.42f),
                                    RoundedCornerShape(30.dp),
                                )
                                .graphicsLayer {
                                    renderEffect = blurEffect
                                    translationX = -gyro.x * maxShiftPx * 0.35f
                                    translationY = -gyro.y * maxShiftPx * 0.35f
                                },
                        )
                    }
                }
            } else if (bitmaps.background != null && (config.bgBlur > 0.5f || backdropColorFilter != null)) {
                Image(
                    bitmap = bitmaps.background,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = backdropColorFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            renderEffect = blurEffect
                            scaleX = 1.06f
                            scaleY = 1.06f
                            translationX = -gyro.x * maxShiftPx * 0.45f
                            translationY = -gyro.y * maxShiftPx * 0.45f
                            alpha = 1f - dozeFactor
                        },
                )
            }
            if (config.backdropStyle == LockStudioKeys.BACKDROP_CINEMA) {
                Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - dozeFactor }) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color(0x88080A10)),
                            center = Offset(size.width * 0.5f, size.height * 0.45f),
                            radius = size.maxDimension * 0.68f,
                        ),
                    )
                }
            }
            if (config.bgDim > 0.01f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = config.bgDim * (1f - dozeFactor))),
                )
            }
        }
        if (!isDozing && needsAmbient) {
            ZeroOneAmbientEffectCanvas(
                effect = config.ambientEffect,
                timeSec = animTimeSec,
                tiltX = gyro.x,
                tiltY = gyro.y,
                primaryArgb = primaryArgb,
                secondaryArgb = secondaryArgb,
                alpha = 1f - dozeFactor,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Depth Subject Foreground Cutout + Subject-Cast Ambient Shadow placed directly INSIDE
 * LockscreenElementKeys.Root between Region.Upper (native Clock.Large) and StatusBar/LockIcon/
 * Region.Lower. Strictly behind UDFPS, shortcuts, notifications, and Bouncer.
 */
@Composable
fun ZeroOneLockStudioDepthForegroundLayer(
    modifier: Modifier = Modifier,
) {
    val config by rememberZeroOneLockStudioConfig()
    val active = config.enabled && config.depthEnabled

    val isDozing = ZeroOneLockStudioRuntimeState.isDozing.value
    val notifOrMediaActive =
        ZeroOneLockStudioRuntimeState.hasNotifications.value ||
            ZeroOneLockStudioRuntimeState.smallClockActive.value
    val notifFadeDepth = notifOrMediaActive && config.notifBehavior != LockStudioKeys.NOTIF_KEEP_DEPTH

    val bitmaps = rememberZeroOneLockStudioBitmaps(
        enabled = config.enabled,
        depthEnabled = config.depthEnabled,
        needsBackdrop = false,
        depthWallpaperId = config.depthWallpaperId,
    )
    val subjectBitmap = if (active) bitmaps.subject else null

    val depthVisibility by animateFloatAsState(
        targetValue = if (!active || subjectBitmap == null || isDozing || notifFadeDepth) 0f else config.depthOpacity,
        animationSpec = tween(durationMillis = 260),
        label = "lockstudio_fg_depth_alpha",
    )

    // Always emit exactly one layout node so LockscreenSceneLayout's fixed child count never breaks.
    Box(modifier = modifier.fillMaxSize()) {
        if (subjectBitmap != null && depthVisibility > 0.01f) {
            val gyro = rememberGyroTilt(active = !isDozing && config.parallaxStrength > 0.01f)
            val maxShiftPx = 38f * config.parallaxStrength
            val fgTransX = gyro.x * maxShiftPx
            val fgTransY = gyro.y * maxShiftPx

            if (config.subjectCastShadow > 0.02f) {
                val shadowBlur = remember(config.subjectCastShadow) {
                    val r = (10f + config.subjectCastShadow * 18f).coerceAtLeast(2f)
                    RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP).asComposeRenderEffect()
                }
                val blackTint = remember { ColorFilter.tint(Color.Black) }
                Image(
                    bitmap = subjectBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = blackTint,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            renderEffect = shadowBlur
                            scaleX = config.depthScale * 1.015f
                            scaleY = config.depthScale * 1.015f
                            translationX = size.width * config.depthOffsetX + fgTransX + 6f
                            translationY = size.height * config.depthOffsetY + fgTransY + 14f
                            alpha = depthVisibility * config.subjectCastShadow * 0.58f
                        },
                )
            }
            val featherEffect = remember(config.depthFeatherPx) {
                if (config.depthFeatherPx >= 0.8f) {
                    RenderEffect.createBlurEffect(
                        config.depthFeatherPx * 0.45f,
                        config.depthFeatherPx * 0.45f,
                        Shader.TileMode.CLAMP,
                    ).asComposeRenderEffect()
                } else {
                    null
                }
            }
            Image(
                bitmap = subjectBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = featherEffect
                        scaleX = config.depthScale
                        scaleY = config.depthScale
                        translationX = size.width * config.depthOffsetX + fgTransX
                        translationY = size.height * config.depthOffsetY + fgTransY
                        alpha = depthVisibility
                    },
            )
        }
    }
}

/**
 * Full-screen SceneContainer lockscreen layer for ZeroOne Lock Studio:
 *   Layer 1: Optional Depth Background (blurred / dimmed / parallax -0.4x)
 *   Layer 2: Custom Clock Maker Clock (AGSL materials, 8 layouts, Date/Tagline, AOD morph)
 *   Layer 3: Subject-Cast Ambient Shadow (soft dark silhouette cast onto the clock behind it!)
 *   Layer 4: Depth Subject Foreground Cutout (parallax +1.0x, auto-fades on AOD / notifications)
 */
@Composable
fun ZeroOneLockStudioOverlay(
    config: ZeroOneLockStudioConfig,
    lockscreenAlpha: Float,
    isDozing: Boolean,
    hasNotifications: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!config.enabled) return

    val context = LocalContext.current
    val needsBackdropBitmap = config.bgBlur > 0.5f || config.backdropStyle != LockStudioKeys.BACKDROP_ORIGINAL
    val bitmaps = rememberZeroOneLockStudioBitmaps(
        enabled = config.enabled,
        depthEnabled = config.depthEnabled,
        needsBackdrop = needsBackdropBitmap,
        depthWallpaperId = config.depthWallpaperId,
    )
    val needsGyro = !isDozing && lockscreenAlpha > 0.05f && (
        (config.depthEnabled && config.parallaxStrength > 0.01f) ||
            config.ambientEffect != LockStudioKeys.AMBIENT_NONE ||
            config.material == LockStudioKeys.MATERIAL_LIQUID_GLASS ||
            config.material == LockStudioKeys.MATERIAL_GYRO_METALLIC ||
            config.material == LockStudioKeys.MATERIAL_IRIDESCENT ||
            config.material == LockStudioKeys.MATERIAL_LIQUID_CHROME ||
            config.material == LockStudioKeys.MATERIAL_AURORA_SILK ||
            config.material == LockStudioKeys.MATERIAL_FROSTED_GLASS
        )
    val gyro = rememberGyroTilt(active = needsGyro)

    // Smooth GPU animation clock strictly gated to awake lockscreen when live FX or Aurora Plasma is active
    val needsLiveAnim = !isDozing && lockscreenAlpha > 0.05f && (
        config.ambientEffect != LockStudioKeys.AMBIENT_NONE ||
            config.material == LockStudioKeys.MATERIAL_AURORA_SILK
        )
    var animTimeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(needsLiveAnim) {
        if (!needsLiveAnim) return@LaunchedEffect
        val startNs = System.nanoTime()
        while (true) {
            animTimeSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).toFloat()
            delay(32L)
        }
    }

    // Tick every second when seconds are shown, else every 15s (cheap, exact minute transitions)
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(config.showSeconds, isDozing) {
        while (true) {
            nowMs = System.currentTimeMillis()
            val step = if (config.showSeconds && !isDozing) 1000L else {
                val rem = 60_000L - (nowMs % 60_000L)
                rem.coerceIn(500L, 15_000L)
            }
            delay(step)
        }
    }

    val dozeFactor by animateFloatAsState(
        targetValue = if (isDozing) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "lockstudio_doze",
    )
    val notifOrMediaActive = hasNotifications || ZeroOneLockStudioRuntimeState.smallClockActive.value
    val notifFadeDepth = notifOrMediaActive && config.notifBehavior != LockStudioKeys.NOTIF_KEEP_DEPTH
    val notifCompactClock = notifOrMediaActive && config.notifBehavior == LockStudioKeys.NOTIF_FADE_AND_COMPACT

    val depthVisibility by animateFloatAsState(
        targetValue = if (!config.depthEnabled || isDozing || notifFadeDepth) 0f else config.depthOpacity,
        animationSpec = tween(durationMillis = 280),
        label = "lockstudio_depth_alpha",
    )
    val clockCompactProgress by animateFloatAsState(
        targetValue = if (notifCompactClock && !isDozing) 1f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "lockstudio_compact",
    )

    // Resolve Monet adaptive colors from system resources when COLOR_ADAPTIVE is selected
    val (primaryArgb, secondaryArgb) = remember(config.colorMode, config.primaryColor, config.secondaryColor, context) {
        resolveClockColors(context, config)
    }

    val maxShiftPx = 38f * config.parallaxStrength * (1f - dozeFactor)

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = lockscreenAlpha },
    ) {
        // Layer 1: Backdrop Art Filter (Color-Pop B&W, Cinema, Duotone Poster, Matte Frame) + Blur/Dim
        val showBackdropLayer = !isDozing && (
            config.bgBlur > 0.5f ||
                config.bgDim > 0.01f ||
                config.backdropStyle != LockStudioKeys.BACKDROP_ORIGINAL
            )
        if (showBackdropLayer) {
            val backdropColorFilter = remember(config.backdropStyle, primaryArgb, secondaryArgb) {
                buildBackdropColorFilter(config.backdropStyle, primaryArgb, secondaryArgb)
            }
            val blurEffect = remember(config.bgBlur) {
                if (config.bgBlur > 0.5f) {
                    RenderEffect.createBlurEffect(
                        config.bgBlur * 1.6f,
                        config.bgBlur * 1.6f,
                        Shader.TileMode.CLAMP,
                    ).asComposeRenderEffect()
                } else {
                    null
                }
            }
            if (config.backdropStyle == LockStudioKeys.BACKDROP_MATTE_FRAME) {
                // HyperOS Magazine-style museum gallery mat frame
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(primaryArgb).copy(alpha = 0.18f),
                                    Color(0xFF0E1118),
                                    Color(secondaryArgb).copy(alpha = 0.16f),
                                )
                            )
                        )
                        .graphicsLayer { alpha = 1f - dozeFactor },
                ) {
                    if (bitmaps.background != null) {
                        Image(
                            bitmap = bitmaps.background,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 22.dp, vertical = 72.dp)
                                .clip(RoundedCornerShape(30.dp))
                                .border(
                                    1.2.dp,
                                    Color(primaryArgb).copy(alpha = 0.42f),
                                    RoundedCornerShape(30.dp),
                                )
                                .graphicsLayer {
                                    renderEffect = blurEffect
                                    translationX = -gyro.x * maxShiftPx * 0.35f
                                    translationY = -gyro.y * maxShiftPx * 0.35f
                                },
                        )
                    }
                }
            } else if (bitmaps.background != null && (config.bgBlur > 0.5f || backdropColorFilter != null)) {
                Image(
                    bitmap = bitmaps.background,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = backdropColorFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            renderEffect = blurEffect
                            scaleX = 1.06f
                            scaleY = 1.06f
                            translationX = -gyro.x * maxShiftPx * 0.45f
                            translationY = -gyro.y * maxShiftPx * 0.45f
                            alpha = 1f - dozeFactor
                        },
                )
            }
            if (config.backdropStyle == LockStudioKeys.BACKDROP_CINEMA) {
                // Subtle cinematic radial vignette
                Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - dozeFactor }) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Transparent, Color(0x88080A10)),
                            center = Offset(size.width * 0.5f, size.height * 0.45f),
                            radius = size.maxDimension * 0.68f,
                        ),
                    )
                }
            }
            if (config.bgDim > 0.01f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = config.bgDim * (1f - dozeFactor))),
                )
            }
        }

        // Layer 1.5: Live Atmospheric Ambient Particles (behind clock & depth subject, auto-paused on AOD)
        if (!isDozing && config.ambientEffect != LockStudioKeys.AMBIENT_NONE) {
            ZeroOneAmbientEffectCanvas(
                effect = config.ambientEffect,
                timeSec = animTimeSec,
                tiltX = gyro.x,
                tiltY = gyro.y,
                primaryArgb = primaryArgb,
                secondaryArgb = secondaryArgb,
                alpha = 1f - dozeFactor,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Layer 2: Custom Clock Maker Clock (rendered with AGSL shaders & variable typography)
        val clockShiftX = gyro.x * maxShiftPx * 0.15f
        val clockShiftY = gyro.y * maxShiftPx * 0.15f
        ZeroOneLockStudioClockCanvas(
            config = config,
            nowMs = nowMs,
            primaryArgb = primaryArgb,
            secondaryArgb = secondaryArgb,
            tiltX = gyro.x,
            tiltY = gyro.y,
            dozeFactor = dozeFactor,
            compactProgress = clockCompactProgress,
            timeSec = animTimeSec,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = clockShiftX
                    translationY = clockShiftY
                },
        )

        // Layer 3 & 4: Subject-Cast Ambient Shadow + Depth Foreground Subject Cutout
        val subjectBitmap = bitmaps.subject
        if (subjectBitmap != null && depthVisibility > 0.01f) {
            val fgTransX = gyro.x * maxShiftPx
            val fgTransY = gyro.y * maxShiftPx

            // Layer 3: Subject-Cast Ambient Shadow onto the clock behind it
            if (config.subjectCastShadow > 0.02f) {
                val shadowBlur = remember(config.subjectCastShadow) {
                    val r = (10f + config.subjectCastShadow * 18f).coerceAtLeast(2f)
                    RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP).asComposeRenderEffect()
                }
                val blackTint = remember { ColorFilter.tint(Color.Black) }
                Image(
                    bitmap = subjectBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = blackTint,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            renderEffect = shadowBlur
                            scaleX = config.depthScale * 1.015f
                            scaleY = config.depthScale * 1.015f
                            translationX = size.width * config.depthOffsetX + fgTransX + 6f
                            translationY = size.height * config.depthOffsetY + fgTransY + 14f
                            alpha = depthVisibility * config.subjectCastShadow * 0.58f
                        },
                )
            }

            // Layer 4: Crisp Foreground Subject Cutout (with optional subtle edge feathering)
            val featherEffect = remember(config.depthFeatherPx) {
                if (config.depthFeatherPx >= 0.8f) {
                    RenderEffect.createBlurEffect(
                        config.depthFeatherPx * 0.45f,
                        config.depthFeatherPx * 0.45f,
                        Shader.TileMode.CLAMP,
                    ).asComposeRenderEffect()
                } else {
                    null
                }
            }
            Image(
                bitmap = subjectBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = featherEffect
                        scaleX = config.depthScale
                        scaleY = config.depthScale
                        translationX = size.width * config.depthOffsetX + fgTransX
                        translationY = size.height * config.depthOffsetY + fgTransY
                        alpha = depthVisibility
                    },
            )
        }
    }
}

private fun resolveClockColors(
    context: Context,
    config: ZeroOneLockStudioConfig,
): Pair<Int, Int> {
    return when (config.colorMode) {
        LockStudioKeys.COLOR_WHITE -> 0xFFFFFFFF.toInt() to 0xFFE2E8F0.toInt()
        LockStudioKeys.COLOR_CUSTOM -> config.primaryColor to config.secondaryColor
        else -> {
            val primary = runCatching {
                context.getColor(android.R.color.system_accent1_100)
            }.getOrDefault(0xFFFFFFFF.toInt())
            val secondary = runCatching {
                context.getColor(android.R.color.system_accent2_200)
            }.getOrDefault(0xFF7DD3FC.toInt())
            primary to secondary
        }
    }
}

@Composable
fun ZeroOneLockStudioClockCanvas(
    config: ZeroOneLockStudioConfig,
    nowMs: Long,
    primaryArgb: Int,
    secondaryArgb: Int,
    tiltX: Float,
    tiltY: Float,
    dozeFactor: Float,
    compactProgress: Float,
    timeSec: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val composeDensity = LocalDensity.current
    val statusBarInsetPx = WindowInsets.statusBars.getTop(composeDensity).toFloat()
    val statusBarPx = remember(statusBarInsetPx, context, composeDensity.density) {
        if (statusBarInsetPx > 1f) {
            statusBarInsetPx
        } else {
            val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resId > 0) context.resources.getDimensionPixelSize(resId).toFloat()
            else 44f * composeDensity.density
        }
    }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val is24 = when (config.use24h) {
            1 -> true
            2 -> false
            else -> DateFormat.is24HourFormat(context)
        }
        val hourInt = if (is24) cal.get(Calendar.HOUR_OF_DAY) else {
            val h12 = cal.get(Calendar.HOUR)
            if (h12 == 0) 12 else h12
        }
        val minInt = cal.get(Calendar.MINUTE)
        val secInt = cal.get(Calendar.SECOND)
        val hourStr = String.format(Locale.US, "%02d", hourInt)
        val minStr = String.format(Locale.US, "%02d", minInt)
        val secStr = String.format(Locale.US, "%02d", secInt)

        // Exact layout-aware placement that compacts cleanly right below the status bar
        val placement = computeLockStudioClockPlacement(
            config = config,
            w = w,
            h = h,
            density = density,
            statusBarPx = statusBarPx,
            compactProgress = compactProgress,
        )
        val effectiveScale = placement.effectiveScale
        val anchorX = placement.anchorX
        val anchorY = placement.anchorY

        val dateText = if (config.showDate) formatLockDate(Date(nowMs), config.dateFormat) else ""
        val taglineText = config.tagline.trim()

        // When dozing with aodOutlineMorph, smoothly morph to crisp anti-burn-in thin outline
        val aodMorphActive = config.aodOutlineMorph && dozeFactor > 0.5f
        val effectiveMaterial = if (aodMorphActive) LockStudioKeys.MATERIAL_HOLLOW else config.material
        val effectiveOpacity = if (dozeFactor > 0.5f) 0.82f else config.opacity
        val effectiveShadowAlpha = config.shadowOpacity * (1f - dozeFactor)

        drawIntoCanvas { composeCanvas ->
            val nc = composeCanvas.nativeCanvas
            nc.save()
            nc.translate(anchorX, anchorY)
            nc.rotate(config.rotationDeg * (1f - compactProgress))

            val baseTextSize = when (config.layout) {
                LockStudioKeys.LAYOUT_GIANT_BLEED -> w * 0.54f * effectiveScale
                LockStudioKeys.LAYOUT_STACKED -> w * 0.38f * effectiveScale
                LockStudioKeys.LAYOUT_VERTICAL -> w * 0.28f * effectiveScale
                LockStudioKeys.LAYOUT_DIAGONAL -> w * 0.34f * effectiveScale
                LockStudioKeys.LAYOUT_EDITORIAL -> w * 0.36f * effectiveScale
                LockStudioKeys.LAYOUT_ASYMMETRIC -> w * 0.34f * effectiveScale
                LockStudioKeys.LAYOUT_MINIMAL_PILL -> w * 0.19f * effectiveScale
                LockStudioKeys.LAYOUT_SPLIT_BAR -> w * 0.24f * effectiveScale
                LockStudioKeys.LAYOUT_ANALOG_HYBRID -> w * 0.24f * effectiveScale
                LockStudioKeys.LAYOUT_DOT_MATRIX -> w * 0.22f * effectiveScale
                LockStudioKeys.LAYOUT_WORD_CLOCK -> w * 0.145f * effectiveScale
                LockStudioKeys.LAYOUT_MAGAZINE_FRAME -> w * 0.24f * effectiveScale
                LockStudioKeys.LAYOUT_ORBIT_RINGS -> w * 0.26f * effectiveScale
                else -> w * 0.25f * effectiveScale // Horizontal
            }

            val hourWeight = if (config.hourWeight > 0) config.hourWeight else config.fontWeight
            val minWeight = config.fontWeight
            val skewX = -tan(Math.toRadians(config.slantDeg.toDouble())).toFloat()

            fun makePaint(weight: Int, isMinute: Boolean, sizePx: Float): Paint {
                val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    textSize = sizePx
                    typeface = ZeroOneLockStudioShaders.resolveTypeface(config.fontFamily, weight, config.slantDeg)
                    textScaleX = config.stretchX
                    textSkewX = skewX
                    letterSpacing = config.letterSpacing / 100f
                    textAlign = when (config.alignment) {
                        1 -> Paint.Align.LEFT
                        2 -> Paint.Align.RIGHT
                        else -> Paint.Align.CENTER
                    }
                }
                val mat = effectiveMaterial
                val color = if (isMinute && mat == LockStudioKeys.MATERIAL_DUOTONE) {
                    secondaryArgb
                } else {
                    primaryArgb
                }
                val finalArgb = ZeroOneLockStudioShaders.applyAlpha(color, effectiveOpacity)

                when (mat) {
                    LockStudioKeys.MATERIAL_HOLLOW -> {
                        p.style = Paint.Style.STROKE
                        p.strokeWidth = if (aodMorphActive) 2.2f * density else config.strokeWidth * density
                        p.strokeJoin = Paint.Join.ROUND
                        p.color = finalArgb
                    }
                    LockStudioKeys.MATERIAL_DUOTONE -> {
                        if (isMinute) {
                            p.style = Paint.Style.STROKE
                            p.strokeWidth = config.strokeWidth * density
                            p.strokeJoin = Paint.Join.ROUND
                            p.color = finalArgb
                        } else {
                            p.style = Paint.Style.FILL
                            p.color = finalArgb
                        }
                    }
                    LockStudioKeys.MATERIAL_NEON -> {
                        p.style = Paint.Style.FILL
                        p.color = ZeroOneLockStudioShaders.applyAlpha(0xFFFFFFFF.toInt(), effectiveOpacity)
                        val glowColor = ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, 0.92f * (1f - dozeFactor * 0.5f))
                        p.setShadowLayer((config.shadowRadius.coerceAtLeast(14f)) * density, 0f, 0f, glowColor)
                    }
                    LockStudioKeys.MATERIAL_LIQUID_GLASS,
                    LockStudioKeys.MATERIAL_GYRO_METALLIC,
                    LockStudioKeys.MATERIAL_IRIDESCENT,
                    LockStudioKeys.MATERIAL_LIQUID_CHROME,
                    LockStudioKeys.MATERIAL_AURORA_SILK,
                    LockStudioKeys.MATERIAL_FROSTED_GLASS,
                    LockStudioKeys.MATERIAL_GRADIENT -> {
                        p.style = Paint.Style.FILL
                        p.shader = ZeroOneLockStudioShaders.buildMaterialShader(
                            material = mat,
                            width = sizePx * 2.4f,
                            height = sizePx * 2.2f,
                            tiltX = tiltX,
                            tiltY = tiltY,
                            primaryArgb = primaryArgb,
                            secondaryArgb = secondaryArgb,
                            opacity = effectiveOpacity,
                            timeSec = timeSec,
                        )
                        p.color = finalArgb
                    }
                    LockStudioKeys.LAYOUT_MAGAZINE_FRAME -> {
                    // HyperOS Magazine Editorial Masthead with crisp framing rules & issue stamp
                    val timeText = if (config.showSeconds && dozeFactor < 0.5f) "$hourStr:$minStr:$secStr" else "$hourStr:$minStr"
                    val p = makePaint(hourWeight, false, baseTextSize)
                    val fm = p.fontMetrics
                    val baseline = -(fm.ascent + fm.descent) / 2f
                    val halfRuleW = w * 0.38f
                    val topRuleY = baseline + fm.ascent - 10f * density
                    val botRuleY = baseline + fm.descent + 12f * density
                    val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.55f * effectiveOpacity)
                        strokeWidth = 1.1f * density
                    }
                    nc.drawLine(alignX - halfRuleW, topRuleY, alignX + halfRuleW, topRuleY, rulePaint)
                    nc.drawLine(alignX - halfRuleW, botRuleY, alignX + halfRuleW, botRuleY, rulePaint)

                    val issueLabel = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
                        .format(Date(nowMs)).uppercase(Locale.getDefault())
                    val mastPaint = Paint(metaPaint).apply {
                        textSize = 11f * density * effectiveScale.coerceIn(0.8f, 1.25f)
                        letterSpacing = 0.28f
                        textAlign = Paint.Align.CENTER
                        color = ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, 0.92f * effectiveOpacity)
                    }
                    nc.drawText("EDITION · $issueLabel", alignX, topRuleY - 7f * density, mastPaint)
                    nc.drawText(timeText, alignX, baseline, p)
                    drawGlassSpecularRim(timeText, alignX, baseline, p)
                    topY = topRuleY - 20f * density
                    bottomY = botRuleY + 8f * density
                }

                LockStudioKeys.LAYOUT_ORBIT_RINGS -> {
                    // Spatial Orbital Chronograph: 3 concentric glowing live progress arcs + crisp digital core
                    val radius = baseTextSize
                    val cx = alignX
                    val cy = 0f
                    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 2.4f * density
                        color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.18f * effectiveOpacity)
                    }
                    val outerArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeWidth = (if (aodMorphActive) 2.2f else 3.6f) * density
                        color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.92f * effectiveOpacity)
                    }
                    val midArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeWidth = (if (aodMorphActive) 1.8f else 2.8f) * density
                        color = ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, 0.92f * effectiveOpacity)
                    }
                    val rOuter = radius * 0.96f
                    val rMid = radius * 0.80f
                    val rInner = radius * 0.66f
                    nc.drawCircle(cx, cy, rOuter, trackPaint)
                    nc.drawCircle(cx, cy, rMid, trackPaint)
                    val hourSweep = ((cal.get(Calendar.HOUR) + minInt / 60f) / 12f) * 360f
                    val minSweep = ((minInt + secInt / 60f) / 60f) * 360f
                    nc.drawArc(RectF(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter), -90f, hourSweep.coerceAtLeast(8f), false, outerArc)
                    nc.drawArc(RectF(cx - rMid, cy - rMid, cx + rMid, cy + rMid), -90f, minSweep.coerceAtLeast(6f), false, midArc)
                    if (config.showSeconds && dozeFactor < 0.5f) {
                        val secSweep = (secInt / 60f) * 360f
                        val innerArc = Paint(midArc).apply {
                            strokeWidth = 1.8f * density
                            color = ZeroOneLockStudioShaders.applyAlpha(0xFFFFFFFF.toInt(), 0.78f * effectiveOpacity)
                        }
                        nc.drawArc(RectF(cx - rInner, cy - rInner, cx + rInner, cy + rInner), -90f, secSweep.coerceAtLeast(4f), false, innerArc)
                    }
                    val corePaint = makePaint(hourWeight, false, radius * 0.44f).apply {
                        textAlign = Paint.Align.CENTER
                    }
                    val cfm = corePaint.fontMetrics
                    val cBase = -(cfm.ascent + cfm.descent) / 2f
                    val coreText = "$hourStr:$minStr"
                    nc.drawText(coreText, cx, cBase, corePaint)
                    drawGlassSpecularRim(coreText, cx, cBase, corePaint)
                    topY = -radius - 6f * density
                    bottomY = radius + 6f * density
                }

                else -> {
                        p.style = Paint.Style.FILL
                        p.color = finalArgb
                    }
                }

                if (mat != LockStudioKeys.MATERIAL_NEON && config.shadowRadius > 0.5f && effectiveShadowAlpha > 0.01f) {
                    val shadowColor = AndroidColor.argb(
                        (effectiveShadowAlpha * 255f).toInt().coerceIn(0, 255),
                        0, 0, 0,
                    )
                    p.setShadowLayer(config.shadowRadius * density, 0f, 3f * density, shadowColor)
                }
                return p
            }

            fun drawGlassSpecularRim(text: String, x: Float, y: Float, basePaint: Paint) {
                if ((effectiveMaterial != LockStudioKeys.MATERIAL_LIQUID_GLASS &&
                        effectiveMaterial != LockStudioKeys.MATERIAL_FROSTED_GLASS) || aodMorphActive
                ) return
                val rim = Paint(basePaint).apply {
                    shader = null
                    clearShadowLayer()
                    style = Paint.Style.STROKE
                    strokeWidth = (1.35f * density).coerceAtLeast(1.5f)
                    color = ZeroOneLockStudioShaders.applyAlpha(0xFFFFFFFF.toInt(), 0.72f * effectiveOpacity)
                }
                nc.drawText(text, x, y, rim)
            }

            val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                textSize = (15.5f * density * effectiveScale.coerceIn(0.75f, 1.35f))
                typeface = ZeroOneLockStudioShaders.resolveTypeface(
                    if (config.layout == LockStudioKeys.LAYOUT_EDITORIAL) LockStudioKeys.FONT_SERIF else config.fontFamily,
                    600,
                    0f,
                )
                letterSpacing = if (config.dateFormat == 1) 0.14f else 0.03f
                color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.88f * effectiveOpacity)
                textAlign = when (config.alignment) {
                    1 -> Paint.Align.LEFT
                    2 -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
                if (effectiveShadowAlpha > 0.01f) {
                    setShadowLayer(6f * density, 0f, 2f * density, AndroidColor.argb((effectiveShadowAlpha * 200f).toInt(), 0, 0, 0))
                }
            }

            val alignX = when (config.alignment) {
                1 -> -w * 0.36f
                2 -> w * 0.36f
                else -> 0f
            }

            var topY = 0f
            var bottomY = 0f

            when (config.layout) {
                LockStudioKeys.LAYOUT_HORIZONTAL,
                LockStudioKeys.LAYOUT_MINIMAL_PILL -> {
                    val timeText = if (config.showSeconds && dozeFactor < 0.5f) "$hourStr:$minStr:$secStr" else "$hourStr:$minStr"
                    val p = makePaint(hourWeight, false, baseTextSize)
                    val fm = p.fontMetrics
                    val baseline = -(fm.ascent + fm.descent) / 2f
                    val pillPadY = if (config.layout == LockStudioKeys.LAYOUT_MINIMAL_PILL) 14f * density else 0f
                    if (config.layout == LockStudioKeys.LAYOUT_MINIMAL_PILL && !aodMorphActive) {
                        val tw = p.measureText(timeText)
                        val padX = 28f * density
                        val left = alignX - when (config.alignment) { 1 -> padX; 2 -> tw + padX; else -> tw / 2f + padX }
                        val right = left + tw + padX * 2f
                        val top = baseline + fm.ascent - pillPadY
                        val bottom = baseline + fm.descent + pillPadY
                        val pillFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = AndroidColor.argb((64 * (1f - dozeFactor)).toInt(), 20, 22, 28)
                        }
                        val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeWidth = 1.2f * density
                            color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.38f * (1f - dozeFactor))
                        }
                        val corner = (bottom - top) / 2f
                        nc.drawRoundRect(left, top, right, bottom, corner, corner, pillFill)
                        nc.drawRoundRect(left, top, right, bottom, corner, corner, pillStroke)
                    }
                    nc.drawText(timeText, alignX, baseline, p)
                    drawGlassSpecularRim(timeText, alignX, baseline, p)
                    topY = baseline + fm.ascent - pillPadY
                    bottomY = baseline + fm.descent + pillPadY
                }

                LockStudioKeys.LAYOUT_SPLIT_BAR -> {
                    val hp = makePaint(hourWeight, false, baseTextSize)
                    val mp = makePaint(minWeight, true, baseTextSize)
                    hp.textAlign = Paint.Align.RIGHT
                    mp.textAlign = Paint.Align.LEFT
                    val gap = 14f * density
                    val fm = hp.fontMetrics
                    val base = -(fm.ascent + fm.descent) / 2f
                    val barH = baseTextSize * 0.72f
                    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, 0.90f * effectiveOpacity)
                        strokeWidth = 3f * density
                        strokeCap = Paint.Cap.ROUND
                        if (effectiveMaterial == LockStudioKeys.MATERIAL_NEON) {
                            setShadowLayer(12f * density, 0f, 0f, ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, 0.9f))
                        }
                    }
                    nc.drawLine(alignX, -barH / 2f, alignX, barH / 2f, barPaint)
                    nc.drawText(hourStr, alignX - gap, base, hp)
                    drawGlassSpecularRim(hourStr, alignX - gap, base, hp)
                    nc.drawText(minStr, alignX + gap, base, mp)
                    drawGlassSpecularRim(minStr, alignX + gap, base, mp)
                    if (config.showSeconds && dozeFactor < 0.5f) {
                        val sp = makePaint(500, true, baseTextSize * 0.28f)
                        sp.textAlign = Paint.Align.LEFT
                        val minW = mp.measureText(minStr)
                        nc.drawText(":$secStr", alignX + gap + minW + 4f * density, base, sp)
                    }
                    topY = base + fm.ascent
                    bottomY = base + fm.descent
                }

                LockStudioKeys.LAYOUT_ANALOG_HYBRID -> {
                    val radius = baseTextSize
                    val cx = alignX
                    val cy = 0f
                    if (!aodMorphActive) {
                        val dialFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = AndroidColor.argb((44 * (1f - dozeFactor)).toInt(), 14, 17, 24)
                        }
                        nc.drawCircle(cx, cy, radius, dialFill)
                    }
                    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = (if (aodMorphActive) 1.5f else 2.2f) * density
                        color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.55f * effectiveOpacity)
                        if (effectiveMaterial == LockStudioKeys.MATERIAL_LIQUID_GLASS ||
                            effectiveMaterial == LockStudioKeys.MATERIAL_GYRO_METALLIC ||
                            effectiveMaterial == LockStudioKeys.MATERIAL_IRIDESCENT ||
                            effectiveMaterial == LockStudioKeys.MATERIAL_GRADIENT
                        ) {
                            shader = ZeroOneLockStudioShaders.buildMaterialShader(
                                effectiveMaterial, radius * 2f, radius * 2f, tiltX, tiltY,
                                primaryArgb, secondaryArgb, effectiveOpacity,
                            )
                        }
                    }
                    nc.drawCircle(cx, cy, radius, ringPaint)

                    // 12 precision dial ticks (4 cardinal indices highlighted)
                    val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
                    for (i in 0 until 12) {
                        val angle = Math.toRadians((i * 30.0) - 90.0)
                        val isCardinal = i % 3 == 0
                        val outerR = radius * 0.90f
                        val innerR = radius * (if (isCardinal) 0.74f else 0.82f)
                        tickPaint.strokeWidth = (if (isCardinal) 2.6f else 1.4f) * density
                        tickPaint.color = ZeroOneLockStudioShaders.applyAlpha(
                            if (isCardinal) secondaryArgb else primaryArgb,
                            (if (isCardinal) 0.92f else 0.45f) * effectiveOpacity,
                        )
                        nc.drawLine(
                            cx + (cos(angle) * innerR).toFloat(),
                            cy + (sin(angle) * innerR).toFloat(),
                            cx + (cos(angle) * outerR).toFloat(),
                            cy + (sin(angle) * outerR).toFloat(),
                            tickPaint,
                        )
                    }

                    // Crisp digital sub-readout in lower dial
                    val subPaint = makePaint(600, false, radius * 0.25f).apply {
                        textAlign = Paint.Align.CENTER
                    }
                    nc.drawText("$hourStr:$minStr", cx, cy + radius * 0.48f, subPaint)

                    // Hour hand
                    val hourAngle = Math.toRadians(((cal.get(Calendar.HOUR) + minInt / 60.0) * 30.0) - 90.0)
                    val hourHandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        strokeCap = Paint.Cap.ROUND
                        strokeWidth = (if (aodMorphActive) 2.6f else 4.2f) * density
                        color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, effectiveOpacity)
                    }
                    nc.drawLine(
                        cx, cy,
                        cx + (cos(hourAngle) * radius * 0.46f).toFloat(),
                        cy + (sin(hourAngle) * radius * 0.46f).toFloat(),
                        hourHandPaint,
                    )

                    // Minute hand
                    val minAngle = Math.toRadians(((minInt + secInt / 60.0) * 6.0) - 90.0)
                    val minHandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        strokeCap = Paint.Cap.ROUND
                        strokeWidth = (if (aodMorphActive) 1.8f else 2.8f) * density
                        color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.92f * effectiveOpacity)
                    }
                    nc.drawLine(
                        cx, cy,
                        cx + (cos(minAngle) * radius * 0.68f).toFloat(),
                        cy + (sin(minAngle) * radius * 0.68f).toFloat(),
                        minHandPaint,
                    )

                    // Live second hand when enabled
                    if (config.showSeconds && dozeFactor < 0.5f) {
                        val secAngle = Math.toRadians((secInt * 6.0) - 90.0)
                        val secHandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            strokeCap = Paint.Cap.ROUND
                            strokeWidth = 1.6f * density
                            color = ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, 0.95f * effectiveOpacity)
                        }
                        nc.drawLine(
                            cx - (cos(secAngle) * radius * 0.14f).toFloat(),
                            cy - (sin(secAngle) * radius * 0.14f).toFloat(),
                            cx + (cos(secAngle) * radius * 0.74f).toFloat(),
                            cy + (sin(secAngle) * radius * 0.74f).toFloat(),
                            secHandPaint,
                        )
                    }
                    val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, effectiveOpacity)
                    }
                    nc.drawCircle(cx, cy, 4f * density, pinPaint)
                    topY = -radius - 4f * density
                    bottomY = radius + 4f * density
                }

                LockStudioKeys.LAYOUT_DOT_MATRIX -> {
                    val timeGlyphs = "$hourStr:$minStr"
                    val colsPerChar = intArrayOf(5, 5, 2, 5, 5)
                    val gapCols = 1.2f
                    val totalCols = 5 + 5 + 2 + 5 + 5 + gapCols * 4f
                    val cell = (w * 0.74f * effectiveScale) / totalCols
                    val totalW = totalCols * cell
                    val totalH = 7f * cell
                    val startX = alignX - when (config.alignment) {
                        1 -> 0f
                        2 -> totalW
                        else -> totalW / 2f
                    }
                    val startY = -totalH / 2f
                    val dotR = cell * 0.37f
                    val hourDotPaint = makePaint(hourWeight, false, totalH)
                    val minDotPaint = makePaint(minWeight, true, totalH)
                    val colonDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = if (effectiveMaterial == LockStudioKeys.MATERIAL_HOLLOW) Paint.Style.STROKE else Paint.Style.FILL
                        strokeWidth = 1.6f * density
                        color = ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, effectiveOpacity)
                        if (effectiveMaterial == LockStudioKeys.MATERIAL_NEON) {
                            setShadowLayer(12f * density, 0f, 0f, ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, 0.95f))
                        }
                    }
                    val dimDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.09f * (1f - dozeFactor))
                    }
                    var cursorX = startX
                    timeGlyphs.forEachIndexed { idx, ch ->
                        val bitmapRows = dotMatrixRows(ch)
                        val cols = colsPerChar[idx]
                        val activePaint = when {
                            ch == ':' -> colonDotPaint
                            idx >= 3 -> minDotPaint
                            else -> hourDotPaint
                        }
                        for (r in 0 until 7) {
                            val rowBits = bitmapRows[r]
                            for (c in 0 until cols) {
                                val bit = (rowBits shr (cols - 1 - c)) and 1
                                val px = cursorX + (c + 0.5f) * cell
                                val py = startY + (r + 0.5f) * cell
                                if (bit == 1) {
                                    nc.drawCircle(px, py, dotR, activePaint)
                                } else if (dozeFactor < 0.5f && ch != ':') {
                                    nc.drawCircle(px, py, dotR * 0.72f, dimDotPaint)
                                }
                            }
                        }
                        cursorX += (cols + gapCols) * cell
                    }
                    topY = startY - 4f * density
                    bottomY = startY + totalH + 4f * density
                }

                LockStudioKeys.LAYOUT_WORD_CLOCK -> {
                    val lines = buildWordClockLines(hourInt, minInt, is24)
                    val probeHp = makePaint(hourWeight, false, baseTextSize)
                    val maxLineW = lines.maxOf { probeHp.measureText(it) }.coerceAtLeast(1f)
                    val fitSize = if (maxLineW > w * 0.86f) baseTextSize * (w * 0.86f / maxLineW) else baseTextSize
                    val hp = makePaint(hourWeight, false, fitSize)
                    val mp = makePaint(minWeight, true, fitSize * 0.92f)
                    val lineStep = fitSize * 1.02f * config.lineHeightScale
                    val totalH = lineStep * lines.size
                    var y = -totalH / 2f + lineStep * 0.80f
                    topY = y + hp.fontMetrics.ascent
                    lines.forEachIndexed { idx, line ->
                        val p = if (idx == 0) hp else mp
                        nc.drawText(line, alignX, y, p)
                        drawGlassSpecularRim(line, alignX, y, p)
                        if (idx == lines.lastIndex) bottomY = y + p.fontMetrics.descent
                        y += lineStep
                    }
                }

                LockStudioKeys.LAYOUT_DIAGONAL -> {
                    val hp = makePaint(hourWeight, false, baseTextSize)
                    val mp = makePaint(minWeight, true, baseTextSize)
                    val shiftX = baseTextSize * 0.28f
                    val stepY = baseTextSize * 0.42f * config.lineHeightScale
                    val hBase = -stepY
                    val mBase = stepY + baseTextSize * 0.56f
                    nc.drawText(hourStr, alignX - shiftX, hBase, hp)
                    drawGlassSpecularRim(hourStr, alignX - shiftX, hBase, hp)
                    nc.drawText(minStr, alignX + shiftX, mBase, mp)
                    drawGlassSpecularRim(minStr, alignX + shiftX, mBase, mp)
                    topY = hBase + hp.fontMetrics.ascent
                    bottomY = mBase + mp.fontMetrics.descent
                }

                LockStudioKeys.LAYOUT_ASYMMETRIC -> {
                    val hp = makePaint(hourWeight, false, baseTextSize * 1.18f)
                    val mp = makePaint(minWeight, true, baseTextSize * 0.78f)
                    hp.textAlign = Paint.Align.RIGHT
                    mp.textAlign = Paint.Align.LEFT
                    val gap = 10f * density
                    val base = -(hp.fontMetrics.ascent + hp.fontMetrics.descent) / 2f
                    nc.drawText(hourStr, alignX - gap, base, hp)
                    drawGlassSpecularRim(hourStr, alignX - gap, base, hp)
                    nc.drawText(minStr, alignX + gap, base - baseTextSize * 0.16f, mp)
                    drawGlassSpecularRim(minStr, alignX + gap, base - baseTextSize * 0.16f, mp)
                    topY = base + hp.fontMetrics.ascent
                    bottomY = base + hp.fontMetrics.descent
                }

                LockStudioKeys.LAYOUT_VERTICAL -> {
                    val digits = "$hourStr$minStr"
                    val p = makePaint(hourWeight, false, baseTextSize)
                    val lineStep = baseTextSize * 0.88f * config.lineHeightScale
                    val totalH = lineStep * digits.length
                    var y = -totalH / 2f + lineStep * 0.82f
                    topY = y + p.fontMetrics.ascent
                    digits.forEachIndexed { idx, ch ->
                        val dp = if (idx >= 2) makePaint(minWeight, true, baseTextSize) else p
                        val s = ch.toString()
                        nc.drawText(s, alignX, y, dp)
                        drawGlassSpecularRim(s, alignX, y, dp)
                        if (idx == digits.lastIndex) bottomY = y + dp.fontMetrics.descent
                        y += lineStep
                    }
                }

                LockStudioKeys.LAYOUT_MAGAZINE_FRAME -> {
                    // HyperOS Magazine Editorial Masthead with crisp framing rules & issue stamp
                    val timeText = if (config.showSeconds && dozeFactor < 0.5f) "$hourStr:$minStr:$secStr" else "$hourStr:$minStr"
                    val p = makePaint(hourWeight, false, baseTextSize)
                    val fm = p.fontMetrics
                    val baseline = -(fm.ascent + fm.descent) / 2f
                    val halfRuleW = w * 0.38f
                    val topRuleY = baseline + fm.ascent - 10f * density
                    val botRuleY = baseline + fm.descent + 12f * density
                    val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.55f * effectiveOpacity)
                        strokeWidth = 1.1f * density
                    }
                    nc.drawLine(alignX - halfRuleW, topRuleY, alignX + halfRuleW, topRuleY, rulePaint)
                    nc.drawLine(alignX - halfRuleW, botRuleY, alignX + halfRuleW, botRuleY, rulePaint)

                    val issueLabel = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
                        .format(Date(nowMs)).uppercase(Locale.getDefault())
                    val mastPaint = Paint(metaPaint).apply {
                        textSize = 11f * density * effectiveScale.coerceIn(0.8f, 1.25f)
                        letterSpacing = 0.28f
                        textAlign = Paint.Align.CENTER
                        color = ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, 0.92f * effectiveOpacity)
                    }
                    nc.drawText("EDITION · $issueLabel", alignX, topRuleY - 7f * density, mastPaint)
                    nc.drawText(timeText, alignX, baseline, p)
                    drawGlassSpecularRim(timeText, alignX, baseline, p)
                    topY = topRuleY - 20f * density
                    bottomY = botRuleY + 8f * density
                }

                LockStudioKeys.LAYOUT_ORBIT_RINGS -> {
                    // Spatial Orbital Chronograph: 3 concentric glowing live progress arcs + crisp digital core
                    val radius = baseTextSize
                    val cx = alignX
                    val cy = 0f
                    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 2.4f * density
                        color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.18f * effectiveOpacity)
                    }
                    val outerArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeWidth = (if (aodMorphActive) 2.2f else 3.6f) * density
                        color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.92f * effectiveOpacity)
                    }
                    val midArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeWidth = (if (aodMorphActive) 1.8f else 2.8f) * density
                        color = ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, 0.92f * effectiveOpacity)
                    }
                    val rOuter = radius * 0.96f
                    val rMid = radius * 0.80f
                    val rInner = radius * 0.66f
                    nc.drawCircle(cx, cy, rOuter, trackPaint)
                    nc.drawCircle(cx, cy, rMid, trackPaint)
                    val hourSweep = ((cal.get(Calendar.HOUR) + minInt / 60f) / 12f) * 360f
                    val minSweep = ((minInt + secInt / 60f) / 60f) * 360f
                    nc.drawArc(RectF(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter), -90f, hourSweep.coerceAtLeast(8f), false, outerArc)
                    nc.drawArc(RectF(cx - rMid, cy - rMid, cx + rMid, cy + rMid), -90f, minSweep.coerceAtLeast(6f), false, midArc)
                    if (config.showSeconds && dozeFactor < 0.5f) {
                        val secSweep = (secInt / 60f) * 360f
                        val innerArc = Paint(midArc).apply {
                            strokeWidth = 1.8f * density
                            color = ZeroOneLockStudioShaders.applyAlpha(0xFFFFFFFF.toInt(), 0.78f * effectiveOpacity)
                        }
                        nc.drawArc(RectF(cx - rInner, cy - rInner, cx + rInner, cy + rInner), -90f, secSweep.coerceAtLeast(4f), false, innerArc)
                    }
                    val corePaint = makePaint(hourWeight, false, radius * 0.44f).apply {
                        textAlign = Paint.Align.CENTER
                    }
                    val cfm = corePaint.fontMetrics
                    val cBase = -(cfm.ascent + cfm.descent) / 2f
                    val coreText = "$hourStr:$minStr"
                    nc.drawText(coreText, cx, cBase, corePaint)
                    drawGlassSpecularRim(coreText, cx, cBase, corePaint)
                    topY = -radius - 6f * density
                    bottomY = radius + 6f * density
                }

                else -> {
                    // STACKED (0), GIANT_BLEED (2), EDITORIAL (4)
                    val hp = makePaint(hourWeight, false, baseTextSize)
                    val mp = makePaint(minWeight, true, baseTextSize)
                    val lineGap = baseTextSize * 0.84f * config.lineHeightScale
                    val hBase = -lineGap * 0.10f
                    val mBase = lineGap * 0.90f
                    nc.drawText(hourStr, alignX, hBase, hp)
                    drawGlassSpecularRim(hourStr, alignX, hBase, hp)
                    nc.drawText(minStr, alignX, mBase, mp)
                    drawGlassSpecularRim(minStr, alignX, mBase, mp)
                    if (config.showSeconds && dozeFactor < 0.5f) {
                        val sp = makePaint(500, true, baseTextSize * 0.24f)
                        nc.drawText(":$secStr", alignX + baseTextSize * 0.68f, mBase, sp)
                    }
                    topY = hBase + hp.fontMetrics.ascent
                    bottomY = mBase + mp.fontMetrics.descent
                }
            }

            // Draw Date / QuickLook Strip
            if (dateText.isNotEmpty()) {
                val dateY = when (config.datePosition) {
                    LockStudioKeys.DATE_BELOW -> bottomY + 26f * density
                    LockStudioKeys.DATE_EDITORIAL_HEADER -> topY - 12f * density
                    else -> topY - 18f * density
                }
                nc.drawText(dateText, alignX, dateY, metaPaint)
                if (config.datePosition == LockStudioKeys.DATE_EDITORIAL_HEADER) {
                    val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ZeroOneLockStudioShaders.applyAlpha(primaryArgb, 0.35f * effectiveOpacity)
                        strokeWidth = 1f * density
                    }
                    nc.drawLine(alignX - w * 0.22f, dateY + 7f * density, alignX + w * 0.22f, dateY + 7f * density, rulePaint)
                }
            }

            // Draw optional custom signature tagline
            if (taglineText.isNotEmpty()) {
                val tagPaint = Paint(metaPaint).apply {
                    textSize = 12.5f * density * effectiveScale.coerceIn(0.8f, 1.3f)
                    letterSpacing = 0.22f
                    color = ZeroOneLockStudioShaders.applyAlpha(secondaryArgb, 0.85f * effectiveOpacity)
                }
                val tagY = if (config.datePosition == LockStudioKeys.DATE_BELOW && dateText.isNotEmpty()) {
                    bottomY + 50f * density
                } else {
                    bottomY + 26f * density
                }
                nc.drawText(taglineText.uppercase(Locale.getDefault()), alignX, tagY, tagPaint)
            }

            nc.restore()
        }
    }
}

private fun formatLockDate(date: Date, formatId: Int): String {
    val pattern = when (formatId) {
        1 -> "EEEE · d MMM"
        2 -> "dd.MM.yyyy"
        3 -> "M/d (E)"
        else -> "EEE, MMM d"
    }
    val formatted = SimpleDateFormat(pattern, Locale.getDefault()).format(date)
    return if (formatId == 1) formatted.uppercase(Locale.getDefault()) else formatted
}

private fun dotMatrixRows(ch: Char): IntArray = when (ch) {
    '0' -> intArrayOf(0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110)
    '1' -> intArrayOf(0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110)
    '2' -> intArrayOf(0b01110, 0b10001, 0b00001, 0b00110, 0b01000, 0b10000, 0b11111)
    '3' -> intArrayOf(0b01110, 0b10001, 0b00001, 0b00110, 0b00001, 0b10001, 0b01110)
    '4' -> intArrayOf(0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010)
    '5' -> intArrayOf(0b11111, 0b10000, 0b11110, 0b00001, 0b00001, 0b10001, 0b01110)
    '6' -> intArrayOf(0b00110, 0b01000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110)
    '7' -> intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000)
    '8' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110)
    '9' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00010, 0b01100)
    ':' -> intArrayOf(0b00, 0b00, 0b11, 0b00, 0b11, 0b00, 0b00)
    else -> intArrayOf(0, 0, 0, 0, 0, 0, 0)
}

private fun buildWordClockLines(hour: Int, minute: Int, is24h: Boolean): List<String> {
    val ones = arrayOf(
        "ZERO", "ONE", "TWO", "THREE", "FOUR", "FIVE", "SIX", "SEVEN", "EIGHT", "NINE",
        "TEN", "ELEVEN", "TWELVE", "THIRTEEN", "FOURTEEN", "FIFTEEN", "SIXTEEN",
        "SEVENTEEN", "EIGHTEEN", "NINETEEN",
    )
    val tens = arrayOf("", "", "TWENTY", "THIRTY", "FORTY", "FIFTY")
    val hourWord = when {
        hour == 0 -> if (is24h) "ZERO" else "TWELVE"
        hour < 20 -> ones[hour]
        hour == 20 -> "TWENTY"
        else -> "TWENTY ${ones[hour - 20]}"
    }
    return when {
        minute == 0 -> listOf(hourWord, "O'CLOCK")
        minute < 10 -> listOf(hourWord, "OH ${ones[minute]}")
        minute < 20 -> listOf(hourWord, ones[minute])
        minute % 10 == 0 -> listOf(hourWord, tens[minute / 10])
        else -> listOf(hourWord, tens[minute / 10], ones[minute % 10])
    }
}

private fun buildBackdropColorFilter(style: Int, primaryArgb: Int, secondaryArgb: Int): ColorFilter? {
    return when (style) {
        LockStudioKeys.BACKDROP_COLOR_POP_BW -> {
            // High-contrast Leica monochrome background while foreground depth subject stays full color
            val m = ColorMatrix().apply { setToSaturation(0f) }
            val contrast = ColorMatrix(
                floatArrayOf(
                    1.18f, 0f, 0f, 0f, -18f,
                    0f, 1.18f, 0f, 0f, -18f,
                    0f, 0f, 1.18f, 0f, -18f,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
            m.timesAssign(contrast)
            ColorFilter.colorMatrix(m)
        }
        LockStudioKeys.BACKDROP_CINEMA -> {
            // Subtle warm film teal-and-amber cinematic color grade
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        1.08f, 0.04f, 0f, 0f, 6f,
                        0f, 1.02f, 0.03f, 0f, 0f,
                        -0.03f, 0.02f, 0.94f, 0f, 8f,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
            )
        }
        LockStudioKeys.BACKDROP_POSTER -> {
            // Monet / accent duotone poster tint
            val r = AndroidColor.red(secondaryArgb) / 255f
            val g = AndroidColor.green(secondaryArgb) / 255f
            val b = AndroidColor.blue(secondaryArgb) / 255f
            val pr = AndroidColor.red(primaryArgb) / 255f
            val pg = AndroidColor.green(primaryArgb) / 255f
            val pb = AndroidColor.blue(primaryArgb) / 255f
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.30f * (0.45f + pr * 0.55f), 0.59f * (0.45f + r * 0.55f), 0.11f, 0f, r * 28f,
                        0.30f * (0.45f + pg * 0.55f), 0.59f * (0.45f + g * 0.55f), 0.11f, 0f, g * 28f,
                        0.30f * (0.45f + pb * 0.55f), 0.59f * (0.45f + b * 0.55f), 0.11f, 0f, b * 28f,
                        0f, 0f, 0f, 1f, 0f,
                    )
                )
            )
        }
        else -> null
    }
}

@Composable
private fun ZeroOneAmbientEffectCanvas(
    effect: Int,
    timeSec: Float,
    tiltX: Float,
    tiltY: Float,
    primaryArgb: Int,
    secondaryArgb: Int,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f || alpha <= 0.01f) return@Canvas
        val primaryCol = Color(primaryArgb)
        val accentCol = Color(secondaryArgb)

        when (effect) {
            LockStudioKeys.AMBIENT_BOKEH -> {
                for (i in 0 until 14) {
                    val seed = i * 1.618033f
                    val baseX = ((seed * 3.7f) % 1f) * w
                    val speed = 0.025f + (i % 4) * 0.012f
                    val baseY = (1f - ((seed * 2.1f + timeSec * speed) % 1.15f)) * h
                    val driftX = sin(timeSec * 0.7f + seed * 6f) * (16f + (i % 3) * 10f) + tiltX * (18f + i * 2f)
                    val driftY = tiltY * (14f + i * 1.5f)
                    val radius = (18f + (i % 5) * 16f) * (w / 412f)
                    val col = if (i % 2 == 0) accentCol else primaryCol
                    val orbAlpha = (0.14f + 0.10f * sin(timeSec * 1.2f + seed * 4f)) * alpha
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(col.copy(alpha = orbAlpha), Color.Transparent),
                            center = Offset(baseX + driftX, baseY + driftY),
                            radius = radius,
                        ),
                        radius = radius,
                        center = Offset(baseX + driftX, baseY + driftY),
                    )
                }
            }
            LockStudioKeys.AMBIENT_STARLIGHT -> {
                for (i in 0 until 28) {
                    val seed = i * 2.39996f
                    val x = ((seed * 4.13f) % 1f) * w + tiltX * (8f + (i % 4) * 4f)
                    val y = (1f - ((seed * 1.73f + timeSec * (0.018f + (i % 3) * 0.008f)) % 1.05f)) * h + tiltY * 8f
                    val twinkle = (0.25f + 0.75f * (0.5f + 0.5f * sin(timeSec * (1.8f + i % 4) + seed * 7f))) * alpha
                    val r = (1.6f + (i % 3) * 1.2f) * (w / 412f)
                    drawCircle(
                        color = (if (i % 3 == 0) accentCol else Color.White).copy(alpha = twinkle * 0.78f),
                        radius = r,
                        center = Offset(x, y),
                    )
                }
            }
            LockStudioKeys.AMBIENT_AURORA -> {
                for (band in 0 until 3) {
                    val path = Path()
                    val baseY = h * (0.20f + band * 0.13f) + tiltY * 22f
                    val amp = h * (0.045f + band * 0.015f)
                    val step = w / 16f
                    path.moveTo(0f, baseY)
                    for (s in 0..16) {
                        val px = s * step
                        val phase = (px / w) * 2f * PI.toFloat() + timeSec * (0.45f + band * 0.18f) + band * 1.7f + tiltX * 1.4f
                        val py = baseY + sin(phase) * amp
                        path.lineTo(px, py)
                    }
                    val col = when (band) {
                        0 -> accentCol.copy(alpha = 0.24f * alpha)
                        1 -> primaryCol.copy(alpha = 0.18f * alpha)
                        else -> Color(0xFF38BDF8).copy(alpha = 0.16f * alpha)
                    }
                    drawPath(
                        path = path,
                        color = col,
                        style = Stroke(width = (56f + band * 24f) * (w / 412f), cap = StrokeCap.Round),
                    )
                }
            }
            LockStudioKeys.AMBIENT_RAIN -> {
                for (i in 0 until 24) {
                    val seed = i * 1.913f
                    val x = ((seed * 5.17f) % 1f) * w + tiltX * 14f
                    val y = ((seed * 3.11f + timeSec * (0.48f + (i % 4) * 0.14f)) % 1.2f - 0.1f) * h
                    val len = (24f + (i % 4) * 14f) * (w / 412f)
                    drawLine(
                        color = Color.White.copy(alpha = (0.16f + (i % 3) * 0.07f) * alpha),
                        start = Offset(x, y),
                        end = Offset(x - len * 0.14f, y + len),
                        strokeWidth = 1.4f * (w / 412f),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}
