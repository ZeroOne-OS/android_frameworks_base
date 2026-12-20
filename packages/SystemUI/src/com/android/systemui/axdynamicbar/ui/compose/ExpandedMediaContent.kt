package com.android.systemui.axdynamicbar.ui.compose

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.SystemClock
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.TypedValue
import android.widget.SeekBar
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.systemui.axdynamicbar.shared.IslandActions
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.axdynamicbar.ui.widget.MediaBlendBackdropView
import com.android.systemui.axdynamicbar.shared.*
import com.android.systemui.media.controls.ui.drawable.SquigglyProgress
import com.android.systemui.res.R
import com.android.systemui.statusbar.quickactions.island.media.shared.model.LyricLine
import com.android.systemui.statusbar.quickactions.island.media.shared.model.MediaControlChipModel
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private val AlbumArtSize = 50.dp
private val PlayPauseSize = 42.dp
private val ControlButtonSize = 36.dp
private val ControlIconSize = 18.dp
private val SeekBarHeight = 24.dp

/** Compact scrub hit-area + sleek linear bar for obsidian capsule media. */
private val CinematicSeekGestureHeightDp = 26.dp

private val CinematicSeekTrackThicknessDp = 5.dp

/** Accord full-player `OverlaySlider` `app:resizeFactor` — track thickens while touched (tuned down vs stock 2.5). */
private const val AccordOverlaySeekResizeFactor = 1.55f

/** Elapsed/duration labels: light emphasis on scrub (track grows more than text). */
private const val CinematicSeekTimeScaleFactor = 1.08f

/**
 * Softer than [Spring.StiffnessMedium] so seek emphasize (track height / alphas) eases like Accord’s
 * OverlaySlider resize instead of snapping. Use [SpringSpec] so [Dp] resolves on all Compose snapshots.
 */
private val AccordSeekEmphasizeSpringFloat =
    SpringSpec<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessLow,
    )

private val AccordSeekEmphasizeSpringDp =
    SpringSpec<Dp>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessLow,
    )

private val MediaPopupCardShape = RoundedCornerShape(28.dp)
private val CinematicArtBoxSize = 64.dp
private val CinematicArtInnerRadius = RoundedCornerShape(11.dp)

private val CinematicTimeSlotWidth = 50.dp

/**
 * Accord `BottomNavigation.BottomSheet.ActionButton.Preview`: 54 dp pads, icon 28 dp — slightly tighter
 * for the Dynamic Bar card width. `@drawable/ax_accord_ic_prop_*` vectors: 123Duo3
 * (@@Duo3_123), 123duo3@gmail.com. Shuffle/repeat: `@drawable/ax_accord_ic_nowplaying_*`
 * (123Duo3 / @@Duo3_123).
 */
private val AccordPreviewTransportTouchDp = 48.dp

private val AccordPreviewSideIconDp = 26.dp
private val AccordPreviewMainIconDp = 24.dp

/**
 * M3 Expressive wavy seekbar: draws an animated sine wave along the elapsed portion while
 * playing, flattening cleanly into a crisp line when paused, with a pill-shaped scrub thumb.
 */
@Composable
private fun ExpressiveWavySeekBarView(
    displayFraction: Float,
    accent: Color,
    isPlaying: Boolean,
    isScrubbing: Boolean,
    modifier: Modifier = Modifier,
) {
    val amplitude by animateFloatAsState(
        targetValue = if (isPlaying && !isScrubbing) 1f else 0f,
        animationSpec = tween(260),
        label = "wavy_amp",
    )
    val infinite = rememberInfiniteTransition(label = "wavy_phase")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * kotlin.math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wavy_phase_val",
    )
    val strokeHeight by animateDpAsState(
        targetValue = if (isScrubbing) 4.dp else 3.dp,
        animationSpec = AccordSeekEmphasizeSpringDp,
        label = "wavy_stroke",
    )
    Canvas(modifier = modifier.height(CinematicSeekGestureHeightDp)) {
        val midY = size.height / 2f
        val thumbX = (size.width * displayFraction.coerceIn(0f, 1f))
        val strokePx = strokeHeight.toPx()
        val maxAmpPx = 3.2.dp.toPx() * amplitude
        val wavelengthPx = 22.dp.toPx()

        // Remaining flat track
        if (thumbX < size.width) {
            drawLine(
                color = Color.White.copy(alpha = 0.24f),
                start = Offset(thumbX, midY),
                end = Offset(size.width, midY),
                strokeWidth = strokePx,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }

        // Elapsed wavy track
        if (thumbX > 1f) {
            val path = androidx.compose.ui.graphics.Path()
            val stepPx = 3f
            var x = 0f
            while (x <= thumbX) {
                val edgeTaper = ((thumbX - x) / (10.dp.toPx())).coerceIn(0f, 1f)
                val y = midY + kotlin.math.sin((x / wavelengthPx) * 2.0 * kotlin.math.PI - phase).toFloat() * maxAmpPx * edgeTaper
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += stepPx
            }
            path.lineTo(thumbX, midY)
            drawPath(
                path = path,
                color = accent.copy(alpha = if (isPlaying || isScrubbing) 0.96f else 0.65f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = strokePx,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                ),
            )
        }

        // Expressive vertical pill thumb
        val thumbW = (if (isScrubbing) 4.5.dp else 3.5.dp).toPx()
        val thumbH = (if (isScrubbing) 16.dp else 13.dp).toPx()
        drawRoundRect(
            color = Color.White,
            topLeft = Offset((thumbX - thumbW / 2f).coerceIn(0f, size.width - thumbW), midY - thumbH / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(thumbW / 2f, thumbW / 2f),
        )
    }
}

/**
 * Thin progress line echoing Accord full-player `OverlaySlider` (without vendoring Cupertino):
 * spring-thickened track ([AccordOverlaySeekResizeFactor]) and brighter fill while the pointer
 * is down, matching `resizeFactor` + emphasize styling; progress still follows [displayFraction].
 */
@Composable
private fun AccordCinematicLinearSeekVisual(
    displayFraction: Float,
    isPlaying: Boolean,
    isScrubbing: Boolean,
    seekPointerDown: Boolean,
    modifier: Modifier = Modifier,
) {
    val interaction = seekPointerDown || isScrubbing
    val trackHeight by animateDpAsState(
        targetValue =
            CinematicSeekTrackThicknessDp *
                if (interaction) AccordOverlaySeekResizeFactor else 1f,
        animationSpec = AccordSeekEmphasizeSpringDp,
        label = "accordSeekTrackH",
    )
    val trackAlphaRest = if (isPlaying || isScrubbing) 0.30f else 0.20f
    val fillAlphaRest = if (isPlaying || isScrubbing) 0.92f else 0.50f
    val trackAlpha by animateFloatAsState(
        targetValue = if (interaction) (trackAlphaRest + 0.10f).coerceAtMost(0.45f) else trackAlphaRest,
        animationSpec = AccordSeekEmphasizeSpringFloat,
        label = "accordSeekTrackA",
    )
    val fillAlpha by animateFloatAsState(
        targetValue = if (interaction) 1f else fillAlphaRest,
        animationSpec = AccordSeekEmphasizeSpringFloat,
        label = "accordSeekFillA",
    )
    val radius = trackHeight / 2
    val fillBrush = remember {
        Brush.horizontalGradient(
            colors = listOf(Color(0xFF8EA8FF), Color(0xFFC084FC))
        )
    }
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(radius))
                .background(Color.White.copy(alpha = if (interaction) 0.24f else 0.14f)),
    ) {
        val frac = displayFraction.coerceIn(0f, 1f)
        Box(
            Modifier
                .width(maxWidth * frac)
                .fillMaxHeight()
                .clip(RoundedCornerShape(radius))
                .background(fillBrush)
                .graphicsLayer { alpha = fillAlpha },
        )
    }
}

/**
 * Inspired by Accord `BlendView`: saturate art, blur, then translucent scrims — see
 * `uk.akane.cupertino.widget.special.BlendView` (blur radius, `enhanceBitmap` saturation).
 * Softer “mesh” when the source is downscaled and blur is strong (Compose Image fallback path).
 */
private const val MEDIA_BACKDROP_BLUR_RADIUS_PX = 120f

/** Max side for album-art bitmap before blur (fallback when [MediaBlendBackdropView] is unused). */
private val MediaBackdropAlbumArtMaxDp = 196.dp

/**
 * Accord uses 2× saturation on the source bitmap; dial down slightly for compact SystemUI chrome.
 */
private const val MEDIA_BACKDROP_SATURATION = 1.55f

/** Cupertino's veil for the pre-blur fallback. The live backdrop deepens this per album. */
private val AccordFrontShadeColor = Color(0x59000000)

/** Keeps the title readable where it sits on the sharp photo, which the backdrop veil cannot darken. */
private val MediaReadabilityShadow =
    Shadow(
        color = Color.Black.copy(alpha = 0.72f),
        offset = Offset(0f, 0.6f),
        blurRadius = 8f,
    )

private fun readableShadeFor(art: ImageBitmap): Int {
    val width = art.width
    val height = art.height
    if (width < 1 || height < 1) return AccordFrontShadeColor.toArgb()
    val stepX = maxOf(1, width / 12)
    val stepY = maxOf(1, height / 12)
    val row = IntArray(width)
    var sum = 0.0
    var count = 0
    var y = 0
    while (y < height) {
        art.readPixels(buffer = row, startY = y, width = width, height = 1)
        var x = 0
        while (x < width) {
            val pixel = row[x]
            sum +=
                MediaBlendBackdropView.pixelRelativeLuminance(
                    (pixel shr 16) and 0xFF,
                    (pixel shr 8) and 0xFF,
                    pixel and 0xFF,
                )
            count++
            x += stepX
        }
        y += stepY
    }
    val luminance = if (count == 0) 0f else (sum / count).toFloat()
    return MediaBlendBackdropView.readableMediaShadeArgb(luminance)
}

/** Opaque floor under album blur; the bar overlay is [android.graphics.PixelFormat.TRANSLUCENT]. */
private val CinematicCardBase = Color(0xFF161616)

private fun createMediaBackdropRenderEffect(): RenderEffect {
    val saturation =
        RenderEffect.createColorFilterEffect(
            ColorMatrixColorFilter(
                ColorMatrix().apply {
                    setSaturation(MEDIA_BACKDROP_SATURATION)
                },
            ),
        )
    val blur =
        RenderEffect.createBlurEffect(
            MEDIA_BACKDROP_BLUR_RADIUS_PX,
            MEDIA_BACKDROP_BLUR_RADIUS_PX,
            Shader.TileMode.MIRROR,
        )

    return RenderEffect.createChainEffect(
        blur,
        saturation,
    )
}

@Composable
private fun rememberMediaBackdropRenderEffect(): androidx.compose.ui.graphics.RenderEffect? =
    remember {
        if (Build.VERSION.SDK_INT < 31) {
            null
        } else {
            createMediaBackdropRenderEffect().asComposeRenderEffect()
        }
    }

private data class MediaGlassBrushes(
    val albumWash: Brush,
    val vignette: Brush,
    val vignetteSides: Brush,
    val frostSheen: Brush,
)

/**
 * iOS-like frosted stack: blurred art + dynamic accent wash + soft vignette + top light edge.
 */
@Composable
private fun rememberMediaGlassBackgroundLayers(accent: Color, hasArt: Boolean): MediaGlassBrushes {
    val warmTint = remember(accent) { lerp(accent, Color(0xFFFFB74D), 0.42f) }
    // Fixed cool wash. The shared accents follow Monet; this glass tint stays with the art.
    val coolTint = remember(accent) { lerp(accent, Color(0xFF5856D6), 0.38f) }
    val albumWash =
        remember(accent, warmTint, coolTint, hasArt) {
            Brush.linearGradient(
                0f to coolTint.copy(alpha = if (hasArt) 0.22f else 0.28f),
                0.45f to accent.copy(alpha = if (hasArt) 0.14f else 0.20f),
                1f to warmTint.copy(alpha = if (hasArt) 0.20f else 0.24f),
            )
        }
    val vignette =
        remember(hasArt) {
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0f),
                0.55f to Color.Transparent,
                1f to Color.Black.copy(alpha = if (hasArt) 0.28f else 0.14f),
            )
        }
    val vignetteSides =
        remember(hasArt) {
            Brush.horizontalGradient(
                0f to Color.Black.copy(alpha = if (hasArt) 0.12f else 0.06f),
                0.14f to Color.Transparent,
                0.86f to Color.Transparent,
                1f to Color.Black.copy(alpha = if (hasArt) 0.12f else 0.06f),
            )
        }
    val frostSheen =
        remember {
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.14f),
                0.18f to Color.White.copy(alpha = 0.04f),
                0.42f to Color.Transparent,
                1f to Color.Transparent,
            )
        }
    return MediaGlassBrushes(albumWash, vignette, vignetteSides, frostSheen)
}

@Composable
internal fun AccordMediaSurface(
    event: IslandEvent.Media,
    modifier: Modifier = Modifier,
    underGlass: @Composable BoxScope.() -> Unit = {},
    animateAlbumArt: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = rememberMediaColors(event)
    val accent = colors.accent
    val hasArt = event.albumArt != null
    val opaqueCardBase =
        remember(accent) { lerp(CinematicCardBase, darkenColor(accent, 0.18f), 0.40f) }
    val glassBrushes = rememberMediaGlassBackgroundLayers(accent, hasArt)
    val useAlbumBlendBackdrop =
        hasArt && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val composeBackdropEffect = rememberMediaBackdropRenderEffect()

    Box(
        modifier =
            modifier
                .shadow(20.dp, MediaPopupCardShape)
                .clip(MediaPopupCardShape)
                .background(opaqueCardBase),
    ) {
        when {
            useAlbumBlendBackdrop -> {
                AndroidView(
                    factory = { MediaBlendBackdropView(it) },
                    modifier = Modifier.matchParentSize(),
                    update = { view -> view.bindAlbumArt(event.albumArt, animateAlbumArt) },
                    onRelease = { view -> view.releaseBackdrop() },
                )
            }
            hasArt -> {
                Image(
                    bitmap = event.albumArt!!.toScaledBitmap(MediaBackdropAlbumArtMaxDp),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier.matchParentSize().graphicsLayer {
                            if (composeBackdropEffect != null) {
                                renderEffect = composeBackdropEffect
                            }
                            scaleX = 1.08f
                            scaleY = 1.08f
                        },
                )
                Box(Modifier.matchParentSize().background(AccordFrontShadeColor))
            }
        }

        underGlass()
        Box(Modifier.matchParentSize().background(glassBrushes.albumWash))
        Box(Modifier.matchParentSize().background(glassBrushes.vignette))
        Box(Modifier.matchParentSize().background(glassBrushes.vignetteSides))
        Box(Modifier.matchParentSize().background(glassBrushes.frostSheen))
        content()
    }
}

private val inlineLrcTimestampRegex = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\]")

@Composable
internal fun MediaCard(
    event: IslandEvent.Media,
    interactor: IslandActions,
    lyricsModel: MediaControlChipModel? = null,
    showShadow: Boolean = true,
) {
    val colors = rememberMediaColors(event)
    val accent = colors.accent
    val art = rememberStableAlbumArt(event.albumArt)
    val openApp = {
        interactor.openMediaApp()
        interactor.collapseIsland()
    }

    val hasLyrics =
        lyricsModel != null &&
            (!lyricsModel.syncedLyrics.isNullOrBlank() ||
                !lyricsModel.lyrics.isNullOrBlank() ||
                lyricsModel.timedLyrics.isNotEmpty())
    var showInlineLyrics by remember(event.track, hasLyrics) { mutableStateOf(hasLyrics) }

    ObsidianCapsuleContainer(
        accent = accent,
        showShadow = showShadow,
        modifier =
            Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .animateContentSize(
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 460f),
                ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Row 1: Compact 50dp album art + Track/Artist + output pill tag
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(AlbumArtSize)
                            .clip(RoundedCornerShape(15.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF6366F1), Color(0xFFEC4899), Color(0xFFF59E0B))
                                )
                            )
                            .clickable(onClick = openApp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (art != null) {
                        Image(
                            bitmap = art,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        val fallback = event.appIcon
                        if (fallback != null) {
                            Image(
                                bitmap = fallback.toScaledBitmap(32.dp),
                                contentDescription = null,
                                modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Icon(
                                Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = openApp,
                            ),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val title = event.track.ifEmpty { stringResource(R.string.ax_dynamic_bar_now_playing) }
                    AnimatedContent(
                        targetState = title to event.artist,
                        transitionSpec = {
                            (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 6 }) togetherWith
                                (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 6 })
                        },
                        label = "obsidian_media_meta",
                    ) { (trackLine, artistLine) ->
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = trackLine,
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (artistLine.isNotEmpty()) {
                                Text(
                                    text = artistLine,
                                    color = ObsidianSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(ObsidianPillBg)
                            .clickable {
                                interactor.openMediaOutputSwitcher()
                                interactor.collapseIsland()
                            }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (event.isPlaying) {
                        WaveformAnimation(
                            color = Color(0xFF8EA8FF),
                            modifier = Modifier.size(width = 13.dp, height = 11.dp),
                            isAnimating = true,
                            barCount = 3,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.VolumeUp,
                            contentDescription = stringResource(R.string.ax_dynamic_bar_media_output),
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.ax_dynamic_bar_media_output),
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }

            // Optional compact inline synced lyrics strip inside the same capsule
            AnimatedVisibility(
                visible = hasLyrics && showInlineLyrics,
                enter = fadeIn(tween(180)) + expandVertically(spring(dampingRatio = 0.82f, stiffness = 460f)),
                exit = fadeOut(tween(140)) + shrinkVertically(spring(dampingRatio = 0.85f, stiffness = 500f)),
            ) {
                lyricsModel?.let { model ->
                    CompactInlineLyricsStrip(model = model, accent = accent)
                }
            }

            // Row 2: Slim interactive scrubber with timestamps
            if (event.duration > 0L) {
                MediaSeekBar(
                    event = event,
                    interactor = interactor,
                    accent = accent,
                    cinematic = true,
                )
            }

            // Row 3: Crisp transport controls
            CompactObsidianMediaControls(
                event = event,
                interactor = interactor,
                accent = accent,
                hasLyrics = hasLyrics,
                showInlineLyrics = showInlineLyrics,
                onToggleLyrics = { showInlineLyrics = !showInlineLyrics },
            )
        }
    }
}

@Composable
private fun CompactObsidianMediaControls(
    event: IslandEvent.Media,
    interactor: IslandActions,
    accent: Color,
    hasLyrics: Boolean,
    showInlineLyrics: Boolean,
    onToggleLyrics: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left slot: Custom action 0 or subtle shuffle in 36dp circle
        val leftAction = event.customActions.firstOrNull()
        if (leftAction != null) {
            Box(
                modifier =
                    Modifier
                        .size(ControlButtonSize)
                        .clip(CircleShape)
                        .background(ObsidianIconBtnBg)
                        .clickable { leftAction.perform(interactor) },
                contentAlignment = Alignment.Center,
            ) {
                CustomActionIcon(
                    ca = leftAction,
                    tint = Color.White.copy(alpha = 0.90f),
                    modifier = Modifier.size(ControlIconSize),
                )
            }
        } else {
            Box(
                modifier =
                    Modifier
                        .size(ControlButtonSize)
                        .clip(CircleShape)
                        .background(ObsidianIconBtnBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ax_accord_ic_nowplaying_shuffle),
                    contentDescription = stringResource(R.string.ax_dynamic_bar_shuffle),
                    tint = Color.White.copy(alpha = 0.42f),
                    modifier = Modifier.size(ControlIconSize),
                )
            }
        }

        // Center transport cluster (Prev · White Play/Pause · Next, 12dp gap)
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(ControlButtonSize)
                        .clip(CircleShape)
                        .background(ObsidianIconBtnBg)
                        .clickable { interactor.skipPrev() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.SkipPrevious,
                    contentDescription = stringResource(R.string.ax_dynamic_bar_previous),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }

            // Play / Pause focal anchor (42dp solid white circle, dark #090B10 glyph)
            Box(
                modifier =
                    Modifier
                        .size(PlayPauseSize)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable { interactor.togglePlayPause() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (event.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription =
                        if (event.isPlaying) stringResource(R.string.ax_dynamic_bar_pause)
                        else stringResource(R.string.ax_dynamic_bar_play),
                    tint = Color(0xFF090B10),
                    modifier = Modifier.size(22.dp),
                )
            }

            Box(
                modifier =
                    Modifier
                        .size(ControlButtonSize)
                        .clip(CircleShape)
                        .background(ObsidianIconBtnBg)
                        .clickable { interactor.skipNext() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.SkipNext,
                    contentDescription = stringResource(R.string.ax_dynamic_bar_next),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Right slot: Lyrics toggle if available, else Custom action 1, else Output
        when {
            hasLyrics -> {
                Box(
                    modifier =
                        Modifier
                            .size(ControlButtonSize)
                            .clip(CircleShape)
                            .background(
                                if (showInlineLyrics) ObsidianActiveTintBg
                                else ObsidianIconBtnBg,
                            )
                            .clickable(onClick = onToggleLyrics),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = if (showInlineLyrics) ObsidianActiveTintFg else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            event.customActions.size > 1 -> {
                val ca = event.customActions[1]
                Box(
                    modifier =
                        Modifier
                            .size(ControlButtonSize)
                            .clip(CircleShape)
                            .background(ObsidianIconBtnBg)
                            .clickable { ca.perform(interactor) },
                    contentAlignment = Alignment.Center,
                ) {
                    CustomActionIcon(
                        ca = ca,
                        tint = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier.size(ControlIconSize),
                    )
                }
            }
            else -> {
                Box(
                    modifier =
                        Modifier
                            .size(ControlButtonSize)
                            .clip(CircleShape)
                            .background(ObsidianIconBtnBg)
                            .clickable {
                                interactor.openMediaOutputSwitcher()
                                interactor.collapseIsland()
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.VolumeUp,
                        contentDescription = stringResource(R.string.ax_dynamic_bar_media_output),
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactInlineLyricsStrip(
    model: MediaControlChipModel,
    accent: Color,
) {
    val lyricLines = remember(model.timedLyrics, model.syncedLyrics) {
        when {
            model.timedLyrics.isNotEmpty() -> model.timedLyrics
            !model.syncedLyrics.isNullOrBlank() -> parseInlineLrc(model.syncedLyrics)
            else -> emptyList()
        }
    }

    var currentPosMs by remember(model.positionMs, model.isPlaying) {
        mutableLongStateOf(model.positionMs)
    }
    LaunchedEffect(model.positionMs, model.isPlaying, lyricLines.isNotEmpty()) {
        if (model.isPlaying && lyricLines.isNotEmpty()) {
            val baseReal = SystemClock.elapsedRealtime()
            val basePos = model.positionMs
            while (isActive) {
                currentPosMs = basePos + (SystemClock.elapsedRealtime() - baseReal)
                delay(200L)
            }
        } else {
            currentPosMs = model.positionMs
        }
    }

    val activeText = remember(lyricLines, currentPosMs, model.lyrics) {
        if (lyricLines.isNotEmpty()) {
            val idx = lyricLines.indexOfLast { currentPosMs >= it.timestampMs }.coerceAtLeast(0)
            lyricLines.getOrNull(idx)?.text?.takeIf { it.isNotBlank() }
                ?: lyricLines.firstOrNull { it.text.isNotBlank() }?.text
                ?: ""
        } else {
            model.lyrics?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        }
    }

    if (activeText.isBlank()) return

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = activeText,
            transitionSpec = {
                (fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 3 }) togetherWith
                    (fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 3 })
            },
            label = "inline_lyric_line",
        ) { line ->
            Text(
                text = line,
                color = lerp(ObsidianOnCard, accent, 0.25f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun parseInlineLrc(lrcText: String): List<LyricLine> {
    val lines = mutableListOf<LyricLine>()
    lrcText.lineSequence().forEach { raw ->
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return@forEach
        val timestamps = mutableListOf<Long>()
        var idx = 0
        while (idx < trimmed.length) {
            val match = inlineLrcTimestampRegex.find(trimmed, idx)
            if (match == null || match.range.first != idx) break
            val min = match.groupValues[1].toLongOrNull() ?: 0L
            val sec = match.groupValues[2].toLongOrNull() ?: 0L
            val frac = match.groupValues[3]
            val fracMs = when (frac.length) {
                1 -> (frac.toLongOrNull() ?: 0L) * 100L
                2 -> (frac.toLongOrNull() ?: 0L) * 10L
                3 -> frac.toLongOrNull() ?: 0L
                else -> 0L
            }
            timestamps.add((min * 60 + sec) * 1000L + fracMs)
            idx = match.range.last + 1
        }
        val text = trimmed.substring(idx).trim()
        if (text.isNotEmpty()) {
            timestamps.forEach { ts -> lines.add(LyricLine(ts, text)) }
        }
    }
    return lines.sortedBy { it.timestampMs }
}

/**
 * One decode per picture. Progress ticks rebuild [IslandEvent.Media] with a new drawable around
 * the same bitmap; keying on that bitmap keeps the card from allocating again while audio plays.
 */
@Composable
private fun rememberStableAlbumArt(art: android.graphics.drawable.Drawable?): ImageBitmap? {
    val key: Any? =
        when (art) {
            null -> null
            is BitmapDrawable -> art.bitmap
            else -> art.constantState ?: art
        }
    return remember(key) {
        if (art == null || key == null) {
            null
        } else {
            runCatching { art.toBitmap(256, 256).asImageBitmap() }.getOrNull()
        }
    }
}

private class TrackSpread(
    val settled: ImageBitmap?,
    val incoming: ImageBitmap?,
    val holding: Boolean,
    val fill: Float,
)

/**
 * The full-bleed picture stays up while the new cover settles, then the spread run starts. Starting
 * on the first bitmap Spotify sends cuts the hero to a square and swaps that square a frame later.
 */
@Composable
private fun rememberTrackSpread(trackKey: Pair<String, String>, art: ImageBitmap?): TrackSpread {
    var settled by remember { mutableStateOf(art) }
    var incoming by remember { mutableStateOf(art) }
    var latchedTrack by remember { mutableStateOf(trackKey) }
    var holding by remember { mutableStateOf(false) }
    var runToken by remember { mutableStateOf(0) }
    var settleOnly by remember { mutableStateOf(false) }
    val currentArt by rememberUpdatedState(art)
    val currentSettled by rememberUpdatedState(settled)
    if (latchedTrack != trackKey) {
        // A skip during a running spread should freeze the cover already on screen.
        if (!holding && incoming != null && incoming !== settled) settled = incoming
        holding = true
    }
    val fill = rememberMediaCoverFill(runToken, settleOnly)
    val currentFill by rememberUpdatedState(fill)
    LaunchedEffect(trackKey) {
        if (latchedTrack == trackKey && !holding) return@LaunchedEffect
        var seen = currentArt
        var quiet = 0
        var sample = 0
        while (sample < 8) {
            sample++
            delay(40)
            val now = currentArt
            if (now != null && now === seen) {
                quiet++
                if (quiet >= 2 && now !== currentSettled) break
            } else {
                quiet = 0
                seen = now
            }
        }
        val next = currentArt ?: currentSettled
        val changed = next != null && next !== currentSettled
        incoming = next
        latchedTrack = trackKey
        holding = false
        if (changed || currentFill < 0.999f) {
            settleOnly = !changed
            runToken += 1
        }
    }
    if (!holding && fill >= 0.999f && incoming != null && settled !== incoming) {
        settled = incoming
    }
    // Cover that showed up after the card opened, before any track change.
    if (!holding && art != null && settled == null) {
        settled = art
        incoming = art
    }
    return TrackSpread(settled, incoming, holding, fill)
}

/**
 * Settled until [trigger] changes, then runs from empty to covered. The value is reset in
 * composition so the first drawn frame is already the start of the spread, not a flash of the end.
 * [settle] snaps back to covered instead, used when a skip lands on the cover already showing.
 */
@Composable
private fun rememberMediaCoverFill(trigger: Any, settle: Boolean): Float {
    var fill by remember { mutableStateOf(1f) }
    var currentKey by remember { mutableStateOf(trigger) }
    if (currentKey != trigger) {
        currentKey = trigger
        fill = if (settle) 1f else 0f
    }
    LaunchedEffect(trigger) {
        if (fill >= 0.999f) return@LaunchedEffect
        val anim = Animatable(0f)
        anim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 2000, easing = LinearEasing),
        ) {
            fill = value
        }
    }
    return fill
}

/**
 * Previous backdrop, held over the new one. The lobes erase it, so the card's own blurred art
 * shows through in the same uneven spread and is all that remains once the fill finishes.
 */
@Composable
private fun MediaBackdropSpread(art: ImageBitmap, fill: Float, modifier: Modifier = Modifier) {
    val blur =
        remember {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                RenderEffect.createBlurEffect(128f, 128f, Shader.TileMode.CLAMP)
                    .asComposeRenderEffect()
            } else {
                null
            }
        }
    Box(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        Image(
            bitmap = art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier.matchParentSize().graphicsLayer {
                    if (blur != null) renderEffect = blur
                    scaleX = 1.12f
                    scaleY = 1.12f
                },
        )
        val shade = remember(art) { Color(readableShadeFor(art)) }
        Box(Modifier.matchParentSize().background(shade))
        Canvas(Modifier.matchParentSize()) { drawSpreadMask(fill, BlendMode.DstOut) }
    }
}

/**
 * The picture itself, drawn only inside the hero. The canvas is the hero, so the photo cannot
 * reach the controls. It softens at the bottom of that band.
 */
@Composable
private fun MediaSharpSpread(art: ImageBitmap, fill: Float, modifier: Modifier = Modifier) {
    val layer =
        remember { Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } }
    Canvas(modifier.then(layer)) {
        drawSpreadMask(fill)
        drawCroppedAlbum(art, BlendMode.SrcIn)
        drawRect(brush = heroEdgeFade(), blendMode = BlendMode.DstIn)
    }
}

private fun DrawScope.drawSpreadMask(fill: Float, blendMode: BlendMode = BlendMode.SrcOver) {
    val solid = mix(0.40f, 0.97f, fill.coerceIn(0f, 1f))
    fun lobe(cx: Float, cy: Float, maxR: Float, delay: Float, stretchY: Float) {
        val radius = maxR * maxOf(size.width, size.height) * spreadGrow(fill, delay)
        if (radius <= 1f) return
        val center = Offset(size.width * cx, size.height * cy)
        val rx = radius
        val ry = radius * stretchY
        drawOval(
            brush =
                Brush.radialGradient(
                    0f to Color.Black,
                    solid to Color.Black,
                    1f to Color.Transparent,
                    center = center,
                    radius = maxOf(rx, ry),
                ),
            topLeft = Offset(center.x - rx, center.y - ry),
            size = Size(rx * 2f, ry * 2f),
            blendMode = blendMode,
        )
    }
    lobe(0.50f, 0.16f, 0.36f, 0.00f, 1.05f)
    lobe(0.76f, 0.08f, 0.30f, 0.00f, 0.95f)
    lobe(0.22f, 0.22f, 0.28f, 0.08f, 1.10f)
    lobe(0.88f, 0.38f, 0.30f, 0.16f, 1.20f)
    lobe(0.12f, 0.44f, 0.28f, 0.24f, 1.15f)
    lobe(0.52f, 0.60f, 0.34f, 0.32f, 1.25f)
    lobe(0.84f, 0.78f, 0.32f, 0.45f, 1.10f)
    lobe(0.16f, 0.86f, 0.34f, 0.52f, 1.20f)
}

@Composable
private fun MediaCardTitle(
    track: String,
    artist: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onCard = Color.White
    val onCardSub = onCard.copy(alpha = 0.72f)
    val title = track.ifEmpty { stringResource(R.string.ax_dynamic_bar_now_playing) }
    AnimatedContent(
        targetState = title to artist,
        modifier =
            modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                onOpen()
            },
        transitionSpec = {
            (
                fadeIn(animationSpec = tween(240, easing = FastOutSlowInEasing)) +
                    slideInVertically(
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        initialOffsetY = { fullHeight -> fullHeight / 10 },
                    )
                ) togetherWith (
                fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                    slideOutVertically(
                        animationSpec = tween(200, easing = FastOutSlowInEasing),
                        targetOffsetY = { fullHeight -> -fullHeight / 10 },
                    )
                )
        },
        label = "cinematic_media_metadata",
    ) { (trackLine, artistLine) ->
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = trackLine,
                style =
                    TextStyle(
                        color = onCard,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                        shadow = MediaReadabilityShadow,
                    ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (artistLine.isNotEmpty()) {
                Text(
                    text = artistLine,
                    style =
                        TextStyle(
                            color = onCardSub,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            shadow = MediaReadabilityShadow,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun mix(start: Float, end: Float, fraction: Float): Float =
    start + (end - start) * fraction

private fun spreadGrow(fill: Float, delay: Float): Float {
    if (fill <= delay) return 0f
    return ((fill - delay) / (1f - delay)).coerceIn(0f, 1f)
}

/**
 * Sharp through the upper hero, then a long falloff. The title sits in that falloff and the picture
 * is gone at the bottom edge, so the controls meet a color instead of a cropped photo.
 */
private fun heroEdgeFade(): Brush =
    Brush.verticalGradient(
        0.00f to Color.Black,
        0.42f to Color.Black,
        0.58f to Color.Black.copy(alpha = 0.86f),
        0.72f to Color.Black.copy(alpha = 0.46f),
        0.84f to Color.Black.copy(alpha = 0.16f),
        0.94f to Color.Black.copy(alpha = 0.03f),
        1.00f to Color.Transparent,
    )

/** The full-bleed picture leaves as the square arrives, then the square is swallowed by the spread. */
private fun outgoingHero(fill: Float): Float = (1f - fill / 0.16f).coerceIn(0f, 1f)

/**
 * The small cover fades in with the handoff, then leaves once the early lobes have grown over it.
 * The rest of the fill continues with no square.
 */
private fun squarePresence(fill: Float): Float {
    val enter = (fill / 0.16f).coerceIn(0f, 1f)
    val exit = if (fill <= 0.32f) 1f else (1f - (fill - 0.32f) / 0.20f).coerceIn(0f, 1f)
    return enter * exit
}

/**
 * The previous backdrop stays opaque while the new color is still spreading, then eases away so
 * the card is left on the live blurred art.
 */
private fun colorOverlayAlpha(fill: Float): Float {
    if (fill <= 0.90f) return 1f
    return (1f - (fill - 0.90f) / 0.10f).coerceIn(0f, 1f)
}

/** The sharp spread gives way to the settled hero art, in the same band. */
private fun sharpSpreadAlpha(fill: Float): Float = 1f - settledArtPresence(fill)

/** Hero art fades in over the spread, in the same band it occupies once the card is settled. */
private fun settledArtPresence(fill: Float): Float {
    if (fill <= 0.72f) return 0f
    return ((fill - 0.72f) / 0.28f).coerceIn(0f, 1f)
}

@Composable
private fun MediaSettledArt(art: ImageBitmap, alpha: Float, modifier: Modifier = Modifier) {
    if (alpha <= 0.01f) return
    Image(
        bitmap = art,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier =
            modifier
                .graphicsLayer {
                    this.alpha = alpha
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    drawRect(brush = heroEdgeFade(), blendMode = BlendMode.DstIn)
                },
    )
}

private fun DrawScope.drawCroppedAlbum(art: ImageBitmap, blendMode: BlendMode = BlendMode.SrcOver) {
    val dstW = size.width
    val dstH = size.height
    if (dstW < 1f || dstH < 1f || art.width < 1 || art.height < 1) return
    val srcW = art.width.toFloat()
    val srcH = art.height.toFloat()
    val scale = maxOf(dstW / srcW, dstH / srcH)
    val cropW = (dstW / scale).coerceAtMost(srcW)
    val cropH = (dstH / scale).coerceAtMost(srcH)
    val srcLeft = ((srcW - cropW) / 2f).toInt().coerceAtLeast(0)
    val srcTop = ((srcH - cropH) / 2f).toInt().coerceAtLeast(0)
    val srcWidth = cropW.toInt().coerceAtLeast(1).coerceAtMost(art.width - srcLeft)
    val srcHeight = cropH.toInt().coerceAtLeast(1).coerceAtMost(art.height - srcTop)
    drawImage(
        image = art,
        srcOffset = IntOffset(srcLeft, srcTop),
        srcSize = IntSize(srcWidth, srcHeight),
        dstSize = IntSize(dstW.toInt().coerceAtLeast(1), dstH.toInt().coerceAtLeast(1)),
        blendMode = blendMode,
    )
}

private val MediaFluidHeroHeight = 196.dp
private val MediaFluidSquare = 112.dp
private val MediaFluidSquareTop = 16.dp
private val MediaFluidSquareRadius = 18.dp

@Composable
internal fun MediaExpanded(
    event: IslandEvent.Media,
    interactor: IslandActions,
    modifier: Modifier = Modifier,
) {
    val colors = rememberMediaColors(event)
    val accent = colors.accent

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpaceXxl)) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable {
                interactor.openMediaApp()
                interactor.collapseIsland()
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SpaceXxl),
        ) {
            event.albumArt?.let { art ->
                Image(
                    bitmap = art.toScaledBitmap(SizeAlbumSm),
                    contentDescription = null,
                    modifier = Modifier.size(SizeAlbumSm).clip(ShapeLg),
                    contentScale = ContentScale.Crop,
                )
            } ?: Surface(
                modifier = Modifier.size(SizeAlbumSm),
                shape = ShapeLg,
                color = accent.copy(alpha = AlphaSubtle),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        Icons.Filled.MusicNote, null,
                        tint = accent,
                        modifier = Modifier.size(SpacePanel),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(SpaceXs),
            ) {
                Text(
                    event.track.ifEmpty { stringResource(R.string.ax_dynamic_bar_now_playing) },
                    color = OnCardText,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (event.artist.isNotEmpty()) {
                    Text(
                        event.artist,
                        color = accent,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            event.appIcon?.let { icon ->
                Image(
                    bitmap = icon.toScaledBitmap(SizeIconSm),
                    contentDescription = null,
                    modifier = Modifier.size(SizeIconSm).clip(ShapeXs),
                    colorFilter = ColorFilter.tint(OnCardText),
                )
            }
        }

        MediaControls(event, interactor, accent)
        if (event.duration > 0L) {
            MediaSeekBar(event, interactor, accent)
        }
    }
}

@Composable
private fun MediaControls(
    event: IslandEvent.Media,
    interactor: IslandActions,
    accent: Color,
    cinematic: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (cinematic) {
        /** Accord preview player: Material 54 dp `@drawable/ic_prop_*`; prev = next @ 180° in full UI. */
        val onCard = Color.White
        val iconTint = ColorFilter.tint(onCard)
        val sideTargets = AccordPreviewTransportTouchDp
        val sideIcon = AccordPreviewSideIconDp
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (event.customActions.isNotEmpty()) {
                val ca = event.customActions.first()
                Box(
                    modifier =
                        Modifier.size(sideTargets)
                            .clip(CircleShape)
                            .clickable { ca.perform(interactor) },
                    contentAlignment = Alignment.Center,
                ) {
                    CustomActionIcon(
                        ca = ca,
                        tint = onCard,
                        modifier = Modifier.size(sideIcon),
                    )
                }
            } else {
                Box(
                    modifier = Modifier.size(sideTargets),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ax_accord_ic_nowplaying_shuffle),
                        contentDescription =
                            stringResource(R.string.ax_dynamic_bar_shuffle),
                        tint = onCard.copy(alpha = 0.35f),
                        modifier = Modifier.size(sideIcon),
                    )
                }
            }
            Box(
                modifier =
                    Modifier.size(sideTargets)
                        .clip(CircleShape)
                        .clickable { interactor.skipPrev() },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ax_accord_ic_prop_next),
                    contentDescription = stringResource(R.string.ax_dynamic_bar_previous),
                    colorFilter = iconTint,
                    contentScale = ContentScale.Fit,
                    modifier =
                        Modifier.size(sideIcon).graphicsLayer { rotationZ = 180f },
                )
            }
            Box(
                modifier =
                    Modifier.size(AccordPreviewTransportTouchDp)
                        .clip(CircleShape)
                        .background(onCard.copy(alpha = 0.15f))
                        .clickable { interactor.togglePlayPause() },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter =
                        painterResource(
                            if (event.isPlaying) R.drawable.ax_accord_ic_prop_pause
                            else R.drawable.ax_accord_ic_prop_play,
                        ),
                    contentDescription =
                        if (event.isPlaying) stringResource(R.string.ax_dynamic_bar_pause)
                        else stringResource(R.string.ax_dynamic_bar_play),
                    colorFilter = iconTint,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(AccordPreviewMainIconDp),
                )
            }
            Box(
                modifier =
                    Modifier.size(sideTargets)
                        .clip(CircleShape)
                        .clickable { interactor.skipNext() },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ax_accord_ic_prop_next),
                    contentDescription = stringResource(R.string.ax_dynamic_bar_next),
                    colorFilter = iconTint,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(sideIcon),
                )
            }
            if (event.customActions.size > 1) {
                val ca = event.customActions[1]
                Box(
                    modifier =
                        Modifier.size(sideTargets)
                            .clip(CircleShape)
                            .clickable { ca.perform(interactor) },
                    contentAlignment = Alignment.Center,
                ) {
                    CustomActionIcon(
                        ca = ca,
                        tint = onCard,
                        modifier = Modifier.size(sideIcon),
                    )
                }
            } else {
                Box(
                    modifier =
                        Modifier.size(sideTargets)
                            .clip(CircleShape)
                            .clickable {
                                interactor.openMediaOutputSwitcher()
                                interactor.collapseIsland()
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.VolumeUp,
                        stringResource(R.string.ax_dynamic_bar_media_output),
                        tint = onCard,
                        modifier = Modifier.size(sideIcon),
                    )
                }
            }
        }
        return
    }

    val onAccent = chipContentColorOn(accent)
    val tonalBg = accent.copy(alpha = AlphaSubtle)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MediaCustomActionButton(event, interactor, accent, tonalBg)

        Surface(
            onClick = { interactor.skipPrev() },
            shape = CircleShape,
            color = tonalBg,
            modifier = Modifier.size(ControlButtonSize),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    Icons.Filled.SkipPrevious, null,
                    tint = accent,
                    modifier = Modifier.size(ControlIconSize),
                )
            }
        }

        Surface(
            onClick = { interactor.togglePlayPause() },
            shape = CircleShape,
            color = accent,
            modifier = Modifier.size(PlayPauseSize),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    if (event.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    if (event.isPlaying)
                        stringResource(R.string.ax_dynamic_bar_pause)
                    else
                        stringResource(R.string.ax_dynamic_bar_play),
                    tint = onAccent,
                    modifier = Modifier.size(26.dp),
                )
            }
        }

        Surface(
            onClick = { interactor.skipNext() },
            shape = CircleShape,
            color = tonalBg,
            modifier = Modifier.size(ControlButtonSize),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    Icons.Filled.SkipNext, null,
                    tint = accent,
                    modifier = Modifier.size(ControlIconSize),
                )
            }
        }

        MediaEndActionButton(event, interactor, accent, tonalBg)
    }
}

@Composable
private fun MediaSquiggleSeekBarView(
    displayFraction: Float,
    isPlaying: Boolean,
    isScrubbing: Boolean,
    accentArgb: Int,
    trackAlphaArgb: Int,
    secondaryProgressArgb: Int,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { context ->
            SeekBar(context).apply {
                max = 10_000
                splitTrack = false
                setPadding(0, 0, 0, 0)
                isEnabled = false
                thumb = createSeekBarThumb(context, accentArgb)
                thumbOffset = thumb.intrinsicWidth / 2
                val layer = (progressDrawable?.mutate() as? LayerDrawable)
                if (layer != null) {
                    layer.findDrawableByLayerId(android.R.id.background)
                        ?.mutate()?.setTint(trackAlphaArgb)
                    layer.findDrawableByLayerId(android.R.id.secondaryProgress)
                        ?.mutate()?.setTint(secondaryProgressArgb)
                    val squiggle = SquigglyProgress().apply {
                        waveLength = context.resources.getDimensionPixelSize(
                            R.dimen.qs_media_seekbar_progress_wavelength
                        ).toFloat()
                        lineAmplitude = context.resources.getDimensionPixelSize(
                            R.dimen.qs_media_seekbar_progress_amplitude
                        ).toFloat()
                        phaseSpeed = context.resources.getDimensionPixelSize(
                            R.dimen.qs_media_seekbar_progress_phase
                        ).toFloat()
                        strokeWidth = context.resources.getDimensionPixelSize(
                            R.dimen.qs_media_seekbar_progress_stroke_width
                        ).toFloat()
                        setTint(accentArgb)
                        transitionEnabled = false
                        animate = false
                    }
                    layer.setDrawableByLayerId(android.R.id.progress, squiggle)
                    progressDrawable = layer
                }
            }
        },
        update = { bar ->
            val target = (displayFraction * 10_000f).toInt().coerceIn(0, 10_000)
            bar.progress = target
            (bar.thumb as? GradientDrawable)?.setColor(accentArgb)
            val alpha = if (isPlaying) 255 else (255 * 0.55f).toInt()
            bar.thumb?.alpha = alpha
            val layer = bar.progressDrawable as? LayerDrawable
            layer?.findDrawableByLayerId(android.R.id.background)?.setTint(trackAlphaArgb)
            layer?.findDrawableByLayerId(android.R.id.secondaryProgress)
                ?.setTint(secondaryProgressArgb)
            val squiggle = layer?.findDrawableByLayerId(android.R.id.progress) as? SquigglyProgress
            squiggle?.apply {
                setTint(accentArgb)
                setAlpha(alpha)
                animate = isPlaying && !isScrubbing
            }
            layer?.alpha = alpha
        },
        modifier = modifier.fillMaxWidth().height(SeekBarHeight),
    )
}

@Composable
private fun MediaSeekBar(
    event: IslandEvent.Media,
    interactor: IslandActions,
    accent: Color,
    cinematic: Boolean = false,
) {
    val mediaProgress = rememberMediaProgress(event)
    val isPlaying = event.isPlaying
    val durationMs = event.duration
    val positionMs = mediaProgress.positionMs
    val serverFraction = mediaProgress.progress

    var isScrubbing by remember { mutableStateOf(false) }
    var displayFraction by remember { mutableStateOf(serverFraction) }
    var seekPointerDown by remember { mutableStateOf(false) }
    var cinematicOverscrollPx by remember { mutableStateOf(0f) }

    val cinematicOverscrollAnimatedPx by animateFloatAsState(
        targetValue = cinematicOverscrollPx,
        animationSpec =
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
        label = "accordSeekEdgeOverscroll",
    )

    val cinematicSeekEmphasized = cinematic && (seekPointerDown || isScrubbing)
    val cinematicTimeScale by animateFloatAsState(
        targetValue =
            if (cinematicSeekEmphasized) CinematicSeekTimeScaleFactor else 1f,
        animationSpec = AccordSeekEmphasizeSpringFloat,
        label = "accordSeekTimeScale",
    )

    val interactorRef = rememberUpdatedState(interactor)

    // Read the dismiss swipe lock provided by MagneticSwipeToDismiss
    val swipeLock = LocalDismissSwipeLock.current

    // Smooth frame-interpolated progress when playing, snaps when paused or scrubbing
    LaunchedEffect(positionMs, durationMs, isPlaying) {
        if (isScrubbing) return@LaunchedEffect

        displayFraction = serverFraction

        if (!isPlaying || durationMs <= 0L) return@LaunchedEffect

        val startWallMs = System.currentTimeMillis()
        val startProgressMs = positionMs
        while (true) {
            delay(16L) // ~60 fps
            if (isScrubbing) break
            val elapsed = System.currentTimeMillis() - startWallMs
            val interpolated = ((startProgressMs + elapsed).toFloat() / durationMs).coerceIn(0f, 1f)
            displayFraction = interpolated
            if (interpolated >= 1f) break
        }
    }

    val displayMs = (displayFraction * durationMs).toLong()
    val whiteArgb = android.graphics.Color.WHITE
    val accentArgb = if (cinematic) whiteArgb else accent.toArgb()
    val trackAlphaArgb =
        if (cinematic) {
            com.android.internal.graphics.ColorUtils.setAlphaComponent(whiteArgb, 90)
        } else {
            accent.copy(alpha = AlphaSubtle).toArgb()
        }
    val secondaryProgressArgb =
        if (cinematic) {
            com.android.internal.graphics.ColorUtils.setAlphaComponent(whiteArgb, 60)
        } else {
            com.android.internal.graphics.ColorUtils.setAlphaComponent(accent.toArgb(), 60)
        }

    val labelColor = if (cinematic) Color.White.copy(alpha = 0.55f) else SubtleGray
    val timeStyle =
        if (cinematic) {
            TextStyle(
                color = labelColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                shadow = MediaReadabilityShadow,
            )
        } else {
            MaterialTheme.typography.labelSmall.copy(color = labelColor)
        }

    fun Modifier.mediaSeekBarGestures(): Modifier =
        this.pointerInput(swipeLock) {
                awaitEachGesture {
                    awaitPointerEvent() // DOWN
                    swipeLock.value = true
                    try {
                        do {
                            val event = awaitPointerEvent()
                        } while (event.changes.any { it.pressed })
                    } finally {
                        swipeLock.value = false
                    }
                }
            }
            .pointerInput("tap") {
                detectTapGestures { offset ->
                    val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    displayFraction = fraction
                    interactorRef.value.seekTo((fraction * durationMs).toLong())
                }
            }
            .pointerInput("drag") {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isScrubbing = true
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val rawFraction = offset.x / width
                        displayFraction = rawFraction.coerceIn(0f, 1f)
                        cinematicOverscrollPx =
                            if (cinematic) {
                                val overshootFraction =
                                    when {
                                        rawFraction < 0f -> rawFraction
                                        rawFraction > 1f -> rawFraction - 1f
                                        else -> 0f
                                    }
                                // Match Accord edge-pull feel: damp motion at 0%/100%.
                                (overshootFraction * width * 0.18f).coerceIn(-28f, 28f)
                            } else {
                                0f
                            }
                    },
                    onDragEnd = {
                        interactorRef.value.seekTo((displayFraction * durationMs).toLong())
                        isScrubbing = false
                        cinematicOverscrollPx = 0f
                    },
                    onDragCancel = {
                        isScrubbing = false
                        cinematicOverscrollPx = 0f
                    },
                    onHorizontalDrag = { change, _ ->
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val rawFraction = change.position.x / width
                        displayFraction = rawFraction.coerceIn(0f, 1f)
                        cinematicOverscrollPx =
                            if (cinematic) {
                                val overshootFraction =
                                    when {
                                        rawFraction < 0f -> rawFraction
                                        rawFraction > 1f -> rawFraction - 1f
                                        else -> 0f
                                    }
                                (overshootFraction * width * 0.18f).coerceIn(-28f, 28f)
                            } else {
                                0f
                            }
                        change.consume()
                    },
                )
            }

    val timeRow: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (cinematic) 4.dp else 0.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                formatElapsedTime(displayMs),
                color = labelColor,
                style = timeStyle,
            )
            Text(
                text = formatElapsedTime(durationMs),
                color = labelColor,
                style = timeStyle,
            )
        }
    }

    fun Modifier.seekAreaBase(): Modifier =
        this.fillMaxWidth()
            .height(if (cinematic) CinematicSeekGestureHeightDp else SeekBarHeight)

    val isLiquidAcrylic = LocalIslandTheme.current == DynamicIslandTheme.LIQUID_ACRYLIC

    val seekBox: @Composable () -> Unit = {
        Box(
            modifier = Modifier.seekAreaBase().mediaSeekBarGestures(),
            contentAlignment = Alignment.Center,
        ) {
            if (isLiquidAcrylic) {
                MediaCometSeekBarView(
                    displayFraction = displayFraction,
                    accent = accent,
                    isScrubbing = isScrubbing,
                )
            } else {
                MediaSquiggleSeekBarView(
                    displayFraction = displayFraction,
                    isPlaying = isPlaying,
                    isScrubbing = isScrubbing,
                    accentArgb = accentArgb,
                    trackAlphaArgb = trackAlphaArgb,
                    secondaryProgressArgb = secondaryProgressArgb,
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(SpaceXs)) {
        if (cinematic) {
            Row(
                modifier =
                    Modifier.fillMaxWidth().graphicsLayer {
                        translationX = cinematicOverscrollAnimatedPx
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(
                    modifier =
                        Modifier.width(CinematicTimeSlotWidth).seekAreaBase(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = formatElapsedTime(displayMs),
                        color = labelColor,
                        style = timeStyle,
                        textAlign = TextAlign.Start,
                        maxLines = 1,
                        modifier =
                            Modifier.graphicsLayer {
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                scaleX = cinematicTimeScale
                                scaleY = cinematicTimeScale
                            },
                    )
                }
                Box(
                    modifier =
                        Modifier.weight(1f, fill = true)
                            .seekAreaBase()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    seekPointerDown = true
                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            if (event.changes.all { !it.pressed }) break
                                        }
                                    } finally {
                                        seekPointerDown = false
                                    }
                                }
                            }
                            .mediaSeekBarGestures(),
                    contentAlignment = Alignment.Center,
                ) {
                    val expressiveMedia = LocalExpressiveMedia.current
                    if (isLiquidAcrylic) {
                        MediaCometSeekBarView(
                            displayFraction = displayFraction,
                            accent = accent,
                            isScrubbing = isScrubbing || seekPointerDown,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else if (expressiveMedia) {
                        ExpressiveWavySeekBarView(
                            displayFraction = displayFraction,
                            accent = Color.White,
                            isPlaying = isPlaying,
                            isScrubbing = isScrubbing || seekPointerDown,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        AccordCinematicLinearSeekVisual(
                            displayFraction = displayFraction,
                            isPlaying = isPlaying,
                            isScrubbing = isScrubbing,
                            seekPointerDown = seekPointerDown,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Box(
                    modifier =
                        Modifier.width(CinematicTimeSlotWidth).seekAreaBase(),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        text = formatElapsedTime(durationMs),
                        color = labelColor,
                        style = timeStyle,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier =
                            Modifier.graphicsLayer {
                                transformOrigin = TransformOrigin(1f, 0.5f)
                                scaleX = cinematicTimeScale
                                scaleY = cinematicTimeScale
                            },
                    )
                }
            }
        } else {
            timeRow()
            seekBox()
        }
    }
}

/**
 * ColorOS 17 Living Flow comet-tail luminous media progress bar with soft radial glow
 * around the active playhead tip.
 */
@Composable
private fun MediaCometSeekBarView(
    displayFraction: Float,
    accent: Color,
    isScrubbing: Boolean,
    modifier: Modifier = Modifier,
) {
    val clamped = displayFraction.coerceIn(0f, 1f)
    Canvas(modifier = modifier.fillMaxWidth().height(SeekBarHeight)) {
        val midY = size.height / 2f
        val railH = (if (isScrubbing) 4.2.dp else 3.2.dp).toPx()
        val endX = (size.width * clamped).coerceIn(0f, size.width)

        // Translucent acrylic background rail
        drawLine(
            color = Color.White.copy(alpha = 0.22f),
            start = Offset(railH / 2f, midY),
            end = Offset(size.width - railH / 2f, midY),
            strokeWidth = railH,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )

        if (endX > railH) {
            val haloR = (if (isScrubbing) 14.dp else 11.dp).toPx()
            // Warm/accent comet glow halo behind the luminous tip
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.72f),
                        accent.copy(alpha = 0.46f),
                        Color.Transparent,
                    ),
                    center = Offset(endX, midY),
                    radius = haloR,
                ),
                radius = haloR,
                center = Offset(endX, midY),
            )
            // Tapered luminous comet tail beam
            drawLine(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to accent.copy(alpha = 0.62f),
                        0.68f to lerp(accent, Color.White, 0.35f),
                        1.0f to Color.White,
                    ),
                    startX = 0f,
                    endX = endX,
                ),
                start = Offset(railH / 2f, midY),
                end = Offset(endX, midY),
                strokeWidth = (if (isScrubbing) 5.2.dp else 4.0.dp).toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            // Bright luminous comet head core
            drawCircle(
                color = Color.White,
                radius = (if (isScrubbing) 3.8.dp else 2.8.dp).toPx(),
                center = Offset(endX, midY),
            )
        }
    }
}

/**
 * Creates a pill-shaped thumb drawable for the seekbar.
 */
private fun createSeekBarThumb(context: android.content.Context, tintColor: Int): GradientDrawable {
    val wPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, 4f, context.resources.displayMetrics
    ).toInt().coerceAtLeast(1)
    val hPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, 16f, context.resources.displayMetrics
    ).toInt().coerceAtLeast(1)
    val radiusPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, 16f, context.resources.displayMetrics
    )
    return GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setSize(wPx, hPx)
        cornerRadius = radiusPx
        setColor(tintColor)
    }
}

@Composable
private fun MediaCustomActionButton(
    event: IslandEvent.Media,
    interactor: IslandActions,
    accent: Color,
    tonalBg: Color,
) {
    if (event.customActions.isNotEmpty()) {
        val ca = event.customActions.first()
        Surface(
            onClick = { ca.perform(interactor) },
            shape = CircleShape,
            color = tonalBg,
            modifier = Modifier.size(ControlButtonSize),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                CustomActionIcon(ca, tint = accent, modifier = Modifier.size(ControlIconSize))
            }
        }
    } else {
        Surface(
            onClick = { },
            shape = CircleShape,
            color = tonalBg.copy(alpha = AlphaSubtle),
            modifier = Modifier.size(ControlButtonSize),
            enabled = false,
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    painter = painterResource(R.drawable.ax_accord_ic_nowplaying_shuffle),
                    contentDescription = stringResource(R.string.ax_dynamic_bar_shuffle),
                    tint = accent.copy(alpha = AlphaDisabled),
                    modifier = Modifier.size(ControlIconSize),
                )
            }
        }
    }
}

@Composable
private fun MediaEndActionButton(
    event: IslandEvent.Media,
    interactor: IslandActions,
    accent: Color,
    tonalBg: Color,
) {
    if (event.customActions.size > 1) {
        val ca = event.customActions[1]
        Surface(
            onClick = { ca.perform(interactor) },
            shape = CircleShape,
            color = tonalBg,
            modifier = Modifier.size(ControlButtonSize),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                CustomActionIcon(ca, tint = accent, modifier = Modifier.size(ControlIconSize))
            }
        }
    } else {
        Surface(
            onClick = {
                interactor.openMediaOutputSwitcher()
                interactor.collapseIsland()
            },
            shape = CircleShape,
            color = tonalBg,
            modifier = Modifier.size(ControlButtonSize),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    Icons.Filled.VolumeUp, null,
                    tint = accent,
                    modifier = Modifier.size(ControlIconSize),
                )
            }
        }
    }
}

@Composable
internal fun RowScope.CompactMediaRow(
    event: IslandEvent.Media,
    interactor: IslandActions,
) {
    event.albumArt?.let {
        Image(
            bitmap = it.toScaledBitmap(SizeCompactIcon),
            null,
            modifier = Modifier.size(SizeCompactIcon).clip(ShapeCompact),
            contentScale = ContentScale.Crop,
        )
    } ?: run {
        val accent = rememberMediaColors(event).accent
        Box(
            modifier = Modifier.size(SizeCompactIcon)
                .clip(ShapeCompact)
                .background(accent.copy(alpha = AlphaIconBg)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.MusicNote, null, tint = accent, modifier = Modifier.size(20.dp))
        }
    }
    Spacer(Modifier.width(SpaceLg))
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpaceXxs)) {
        Text(
            event.track.ifEmpty { stringResource(R.string.ax_dynamic_bar_music) },
            color = OnCardText,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (event.artist.isNotEmpty())
            Text(
                event.artist,
                color = SubtleGray,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
    }
    Spacer(Modifier.width(SpaceMd))
    Surface(
        onClick = { interactor.togglePlayPause() },
        shape = CircleShape,
        color = ActionBg,
        modifier = Modifier.size(36.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                if (event.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                null,
                tint = OnActionText,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun IslandEvent.MediaCustomAction.perform(interactor: IslandActions) {
    onClick?.invoke() ?: interactor.sendCustomAction(action)
}
