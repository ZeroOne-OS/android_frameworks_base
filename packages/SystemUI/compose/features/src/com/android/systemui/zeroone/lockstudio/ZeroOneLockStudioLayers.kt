/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone.lockstudio

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.text.format.DateFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.tan
import kotlinx.coroutines.delay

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
    val bitmaps = rememberZeroOneLockStudioBitmaps(config.enabled, config.depthEnabled)
    val needsGyro = !isDozing && lockscreenAlpha > 0.05f && (
        (config.depthEnabled && config.parallaxStrength > 0.01f) ||
            config.material == LockStudioKeys.MATERIAL_LIQUID_GLASS ||
            config.material == LockStudioKeys.MATERIAL_GYRO_METALLIC ||
            config.material == LockStudioKeys.MATERIAL_IRIDESCENT
        )
    val gyro = rememberGyroTilt(active = needsGyro)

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
    val notifFadeDepth = hasNotifications && config.notifBehavior != LockStudioKeys.NOTIF_KEEP_DEPTH
    val notifCompactClock = hasNotifications && config.notifBehavior == LockStudioKeys.NOTIF_FADE_AND_COMPACT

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
        // Layer 1: Optional blurred/dimmed backdrop (only when user set bgBlur or bgDim)
        if (!isDozing && (config.bgBlur > 0.5f || config.bgDim > 0.01f)) {
            if (bitmaps.background != null && config.bgBlur > 0.5f) {
                val blurEffect = remember(config.bgBlur) {
                    RenderEffect.createBlurEffect(
                        config.bgBlur * 1.6f,
                        config.bgBlur * 1.6f,
                        Shader.TileMode.CLAMP,
                    ).asComposeRenderEffect()
                }
                Image(
                    bitmap = bitmaps.background,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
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
            if (config.bgDim > 0.01f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = config.bgDim * (1f - dozeFactor))),
                )
            }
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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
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
        val hourStr = String.format(Locale.US, "%02d", hourInt)
        val minStr = String.format(Locale.US, "%02d", cal.get(Calendar.MINUTE))
        val secStr = String.format(Locale.US, "%02d", cal.get(Calendar.SECOND))

        // Smoothly shrink & lift clock when notifications arrive (if compact mode is enabled)
        val effectiveScale = config.scale * (1f - 0.34f * compactProgress)
        val anchorX = w * (0.5f + config.offsetX * (1f - compactProgress * 0.7f))
        val anchorY = h * (0.5f + config.offsetY * (1f - compactProgress) - 0.28f * compactProgress)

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
                        )
                        p.color = finalArgb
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
                if (effectiveMaterial != LockStudioKeys.MATERIAL_LIQUID_GLASS || aodMorphActive) return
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
                    if (config.layout == LockStudioKeys.LAYOUT_MINIMAL_PILL && !aodMorphActive) {
                        val tw = p.measureText(timeText)
                        val padX = 28f * density
                        val padY = 14f * density
                        val left = alignX - when (config.alignment) { 1 -> padX; 2 -> tw + padX; else -> tw / 2f + padX }
                        val right = left + tw + padX * 2f
                        val top = baseline + fm.ascent - padY
                        val bottom = baseline + fm.descent + padY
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
                    topY = baseline + fm.ascent
                    bottomY = baseline + fm.descent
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
