package com.android.systemui.navigationbar.gestural

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.MathUtils.min
import android.view.View
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.android.internal.util.LatencyTracker
import com.android.systemui.navigationbar.gestural.BackPanelController.DelayedOnAnimationEndListener
import kotlin.math.max

private const val TAG = "BackPanel"
private const val DEBUG = false

class BackPanel(context: Context, private val latencyTracker: LatencyTracker) : View(context) {

    companion object {
        const val KEY_STYLE = "zeroone_back_arrow_style"
        const val KEY_COLOR_MODE = "zeroone_back_arrow_color_mode"
        const val KEY_CUSTOM_COLOR = "zeroone_back_arrow_custom_color"

        // Stock OEM ROM styles
        const val STYLE_STOCK = 0
        const val STYLE_HYPEROS = 1
        const val STYLE_ONEUI = 2
        const val STYLE_COLOROS = 3
        const val STYLE_NOTHING = 4
        const val STYLE_IOS_GLASS = 5

        // Minimalist styles
        const val STYLE_CLASSIC = 6
        const val STYLE_HAIRLINE = 7
        const val STYLE_WEDGE = 8
        const val STYLE_DOT_TRAIL = 9
        const val STYLE_NONE = 10

        // Expressive & flagship styles
        const val STYLE_RING = 11
        const val STYLE_NEON = 12
        const val STYLE_ARROW = 13
        const val STYLE_PULSE = 14
        const val STYLE_BLADE = 15

        const val STYLE_MAX = STYLE_BLADE

        const val COLOR_AUTO = 0
        const val COLOR_WALLPAPER = 1
        const val COLOR_MONOCHROME = 2
        const val COLOR_CUSTOM = 3

        const val DEFAULT_CUSTOM_COLOR = 0xFF3959D6.toInt()
    }

    var arrowStyle: Int = STYLE_STOCK
        set(value) {
            val clamped = value.coerceIn(STYLE_STOCK, STYLE_MAX)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    var colorMode: Int = COLOR_AUTO
        set(value) {
            val clamped = value.coerceIn(COLOR_AUTO, COLOR_CUSTOM)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    var customColor: Int = DEFAULT_CUSTOM_COLOR
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var pullProgress: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    var isGestureActive: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    // Resolved palette updated in updateArrowPaint()
    private var resolvedAccentColor: Int = Color.WHITE
    private var resolvedOnAccentColor: Int = Color.BLACK
    private var resolvedContainerColor: Int = Color.DKGRAY
    private var resolvedOnContainerColor: Int = Color.WHITE
    private var isNightTheme: Boolean = true

    // Reusable paints & paths for custom styles (zero allocation in onDraw)
    private val customFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val customStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val customGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val customPath = Path()
    private val customRect = RectF()
    private val density: Float = context.resources.displayMetrics.density

    var arrowsPointLeft = false
        set(value) {
            if (field != value) {
                invalidate()
                field = value
            }
        }

    // Arrow color and shape
    private val arrowPath = Path()
    private val arrowPaint = Paint()

    // Arrow background color and shape
    private var arrowBackgroundRect = RectF()
    private var arrowBackgroundPaint = Paint()

    // True if the panel is currently on the left of the screen
    var isLeftPanel = false

    /** Used to track back arrow latency from [android.view.MotionEvent.ACTION_DOWN] to [onDraw] */
    private var trackingBackArrowLatency = false

    /** The length of the arrow measured horizontally. Used for animating [arrowPath] */
    private var arrowLength =
        AnimatedFloat(
            name = "arrowLength",
            minimumVisibleChange = SpringAnimation.MIN_VISIBLE_CHANGE_PIXELS,
        )

    /**
     * The height of the arrow measured vertically from its center to its top (i.e. half the total
     * height). Used for animating [arrowPath]
     */
    var arrowHeight =
        AnimatedFloat(
            name = "arrowHeight",
            minimumVisibleChange = SpringAnimation.MIN_VISIBLE_CHANGE_ROTATION_DEGREES,
        )

    val backgroundWidth =
        AnimatedFloat(
            name = "backgroundWidth",
            minimumVisibleChange = SpringAnimation.MIN_VISIBLE_CHANGE_PIXELS,
            minimumValue = 0f,
        )

    val backgroundHeight =
        AnimatedFloat(
            name = "backgroundHeight",
            minimumVisibleChange = SpringAnimation.MIN_VISIBLE_CHANGE_PIXELS,
            minimumValue = 0f,
        )

    /**
     * Corners of the background closer to the edge of the screen (where the arrow appeared from).
     * Used for animating [arrowBackgroundRect]
     */
    val backgroundEdgeCornerRadius = AnimatedFloat("backgroundEdgeCornerRadius")

    /**
     * Corners of the background further from the edge of the screens (toward the direction the
     * arrow is being dragged). Used for animating [arrowBackgroundRect]
     */
    val backgroundFarCornerRadius = AnimatedFloat("backgroundFarCornerRadius")

    var scale =
        AnimatedFloat(
            name = "scale",
            minimumVisibleChange = SpringAnimation.MIN_VISIBLE_CHANGE_SCALE,
            minimumValue = 0f,
        )

    val scalePivotX =
        AnimatedFloat(
            name = "scalePivotX",
            minimumVisibleChange = SpringAnimation.MIN_VISIBLE_CHANGE_PIXELS,
            minimumValue = backgroundWidth.pos / 2,
        )

    /**
     * Left/right position of the background relative to the canvas. Also corresponds with the
     * background's margin relative to the screen edge. The arrow will be centered within the
     * background.
     */
    var horizontalTranslation = AnimatedFloat(name = "horizontalTranslation")

    var arrowAlpha =
        AnimatedFloat(
            name = "arrowAlpha",
            minimumVisibleChange = SpringAnimation.MIN_VISIBLE_CHANGE_ALPHA,
            minimumValue = 0f,
            maximumValue = 1f,
        )

    val backgroundAlpha =
        AnimatedFloat(
            name = "backgroundAlpha",
            minimumVisibleChange = SpringAnimation.MIN_VISIBLE_CHANGE_ALPHA,
            minimumValue = 0f,
            maximumValue = 1f,
        )

    var triggerLongSwipe = false

    private val allAnimatedFloat =
        setOf(
            arrowLength,
            arrowHeight,
            backgroundWidth,
            backgroundEdgeCornerRadius,
            backgroundFarCornerRadius,
            scalePivotX,
            scale,
            horizontalTranslation,
            arrowAlpha,
            backgroundAlpha,
        )

    /**
     * Canvas vertical translation. How far up/down the arrow and background appear relative to the
     * canvas.
     */
    var verticalTranslation = AnimatedFloat("verticalTranslation")

    /** Use for drawing debug info. Can only be set if [DEBUG]=true */
    var drawDebugInfo: ((canvas: Canvas) -> Unit)? = null
        set(value) {
            if (DEBUG) field = value
        }

    internal fun updateArrowPaint(arrowThickness: Float) {
        arrowPaint.strokeWidth = arrowThickness

        isNightTheme =
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES

        val stockArrow =
            context.getColor(
                if (isNightTheme) {
                    com.android.internal.R.color.materialColorOnSecondaryContainer
                } else {
                    com.android.internal.R.color.materialColorOnSecondaryFixed
                }
            )
        val stockBg =
            context.getColor(
                if (isNightTheme) {
                    com.android.internal.R.color.materialColorSecondaryContainer
                } else {
                    com.android.internal.R.color.materialColorSecondaryFixedDim
                }
            )
        val primary = context.getColor(com.android.internal.R.color.materialColorPrimary)
        val onPrimary = context.getColor(com.android.internal.R.color.materialColorOnPrimary)
        val primaryContainer =
            context.getColor(com.android.internal.R.color.materialColorPrimaryContainer)
        val onPrimaryContainer =
            context.getColor(com.android.internal.R.color.materialColorOnPrimaryContainer)

        when (colorMode) {
            COLOR_WALLPAPER -> {
                resolvedAccentColor = primary
                resolvedOnAccentColor = onPrimary
                resolvedContainerColor = primaryContainer
                resolvedOnContainerColor = onPrimaryContainer
            }
            COLOR_MONOCHROME -> {
                if (isNightTheme) {
                    resolvedAccentColor = Color.WHITE
                    resolvedOnAccentColor = 0xFF121214.toInt()
                    resolvedContainerColor = 0xFF1C1C1E.toInt()
                    resolvedOnContainerColor = Color.WHITE
                } else {
                    resolvedAccentColor = 0xFF141416.toInt()
                    resolvedOnAccentColor = Color.WHITE
                    resolvedContainerColor = 0xFFF2F2F7.toInt()
                    resolvedOnContainerColor = 0xFF141416.toInt()
                }
            }
            COLOR_CUSTOM -> {
                val c = customColor or (0xFF shl 24)
                val ink = contrastInk(c)
                resolvedAccentColor = c
                resolvedOnAccentColor = ink
                resolvedContainerColor = c
                resolvedOnContainerColor = ink
            }
            else -> {
                resolvedAccentColor = primary
                resolvedOnAccentColor = onPrimary
                resolvedContainerColor = stockBg
                resolvedOnContainerColor = stockArrow
            }
        }

        arrowPaint.color = resolvedOnContainerColor
        arrowBackgroundPaint.color = resolvedContainerColor
    }

    private fun contrastInk(color: Int): Int {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val luma = 0.299f * r + 0.587f * g + 0.114f * b
        return if (luma > 165f) 0xFF121214.toInt() else Color.WHITE
    }

    private fun withAlpha(color: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    private fun dp(value: Float): Float = value * density

    inner class AnimatedFloat(
        name: String,
        private val minimumVisibleChange: Float? = null,
        private val minimumValue: Float? = null,
        private val maximumValue: Float? = null,
    ) {

        // The resting position when not stretched by a touch drag
        private var restingPosition = 0f

        // The current position as updated by the SpringAnimation
        var pos = 0f
            private set(v) {
                if (field != v) {
                    field = v
                    invalidate()
                }
            }

        private val animation: SpringAnimation
        var spring: SpringForce
            get() = animation.spring
            set(value) {
                animation.cancel()
                animation.spring = value
            }

        val isRunning: Boolean
            get() = animation.isRunning

        fun addEndListener(listener: DelayedOnAnimationEndListener) {
            animation.addEndListener(listener)
        }

        init {
            val floatProp =
                object : FloatPropertyCompat<AnimatedFloat>(name) {
                    override fun setValue(animatedFloat: AnimatedFloat, value: Float) {
                        animatedFloat.pos = value
                    }

                    override fun getValue(animatedFloat: AnimatedFloat): Float = animatedFloat.pos
                }
            animation =
                SpringAnimation(this, floatProp).apply {
                    spring = SpringForce()
                    this@AnimatedFloat.minimumValue?.let { setMinValue(it) }
                    this@AnimatedFloat.maximumValue?.let { setMaxValue(it) }
                    this@AnimatedFloat.minimumVisibleChange?.let { minimumVisibleChange = it }
                }
        }

        fun snapTo(newPosition: Float) {
            animation.cancel()
            restingPosition = newPosition
            animation.spring.finalPosition = newPosition
            pos = newPosition
        }

        fun snapToRestingPosition() {
            snapTo(restingPosition)
        }

        fun stretchTo(
            stretchAmount: Float,
            startingVelocity: Float? = null,
            springForce: SpringForce? = null,
        ) {
            animation.apply {
                startingVelocity?.let {
                    cancel()
                    setStartVelocity(it)
                }
                springForce?.let { spring = springForce }
                animateToFinalPosition(restingPosition + stretchAmount)
            }
        }

        /**
         * Animates to a new position ([finalPosition]) that is the given fraction ([amount])
         * between the existing [restingPosition] and the new [finalPosition].
         *
         * The [restingPosition] will remain unchanged. Only the animation is updated.
         */
        fun stretchBy(finalPosition: Float?, amount: Float) {
            val stretchedAmount = amount * ((finalPosition ?: 0f) - restingPosition)
            animation.animateToFinalPosition(restingPosition + stretchedAmount)
        }

        fun updateRestingPosition(pos: Float?, animated: Boolean = true) {
            if (pos == null) return

            restingPosition = pos
            if (animated) {
                animation.animateToFinalPosition(restingPosition)
            } else {
                snapTo(restingPosition)
            }
        }

        fun cancel() = animation.cancel()
    }

    init {
        visibility = GONE
        arrowPaint.apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.SQUARE
        }
        arrowBackgroundPaint.apply {
            style = Paint.Style.FILL
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
    }

    private fun calculateArrowPath(dx: Float, dy: Float): Path {
        arrowPath.reset()
        arrowPath.moveTo(dx, -dy)
        arrowPath.lineTo(0f, 0f)
        arrowPath.lineTo(dx, dy)
        arrowPath.moveTo(dx, -dy)
        if (triggerLongSwipe) {
            arrowPath.addPath(arrowPath, arrowPaint.strokeWidth * 2.0f * -1, 0.0f)
        }
        return arrowPath
    }

    fun addAnimationEndListener(
        animatedFloat: AnimatedFloat,
        endListener: DelayedOnAnimationEndListener,
    ): Boolean {
        return if (animatedFloat.isRunning) {
            animatedFloat.addEndListener(endListener)
            true
        } else {
            endListener.run()
            false
        }
    }

    fun cancelAnimations() {
        allAnimatedFloat.forEach { it.cancel() }
    }

    fun setStretch(
        horizontalTranslationStretchAmount: Float,
        arrowStretchAmount: Float,
        arrowAlphaStretchAmount: Float,
        backgroundAlphaStretchAmount: Float,
        backgroundWidthStretchAmount: Float,
        backgroundHeightStretchAmount: Float,
        edgeCornerStretchAmount: Float,
        farCornerStretchAmount: Float,
        fullyStretchedDimens: EdgePanelParams.BackIndicatorDimens,
    ) {
        horizontalTranslation.stretchBy(
            finalPosition = fullyStretchedDimens.horizontalTranslation,
            amount = horizontalTranslationStretchAmount,
        )
        arrowLength.stretchBy(
            finalPosition = fullyStretchedDimens.arrowDimens.length,
            amount = arrowStretchAmount,
        )
        arrowHeight.stretchBy(
            finalPosition = fullyStretchedDimens.arrowDimens.height,
            amount = arrowStretchAmount,
        )
        arrowAlpha.stretchBy(
            finalPosition = fullyStretchedDimens.arrowDimens.alpha,
            amount = arrowAlphaStretchAmount,
        )
        backgroundAlpha.stretchBy(
            finalPosition = fullyStretchedDimens.backgroundDimens.alpha,
            amount = backgroundAlphaStretchAmount,
        )
        backgroundWidth.stretchBy(
            finalPosition = fullyStretchedDimens.backgroundDimens.width,
            amount = backgroundWidthStretchAmount,
        )
        backgroundHeight.stretchBy(
            finalPosition = fullyStretchedDimens.backgroundDimens.height,
            amount = backgroundHeightStretchAmount,
        )
        backgroundEdgeCornerRadius.stretchBy(
            finalPosition = fullyStretchedDimens.backgroundDimens.edgeCornerRadius,
            amount = edgeCornerStretchAmount,
        )
        backgroundFarCornerRadius.stretchBy(
            finalPosition = fullyStretchedDimens.backgroundDimens.farCornerRadius,
            amount = farCornerStretchAmount,
        )
    }

    fun popOffEdge(startingVelocity: Float) {
        scale.stretchTo(stretchAmount = 0f, startingVelocity = startingVelocity * -.8f)
        horizontalTranslation.stretchTo(stretchAmount = 0f, startingVelocity * 200f)
    }

    fun popScale(startingVelocity: Float) {
        scalePivotX.snapTo(backgroundWidth.pos / 2)
        scale.stretchTo(stretchAmount = 0f, startingVelocity = startingVelocity)
    }

    fun popArrowAlpha(startingVelocity: Float, springForce: SpringForce? = null) {
        arrowAlpha.stretchTo(
            stretchAmount = 0f,
            startingVelocity = startingVelocity,
            springForce = springForce,
        )
    }

    fun resetStretch() {
        backgroundAlpha.snapTo(1f)
        verticalTranslation.snapTo(0f)
        scale.snapTo(1f)

        horizontalTranslation.snapToRestingPosition()
        arrowLength.snapToRestingPosition()
        arrowHeight.snapToRestingPosition()
        arrowAlpha.snapToRestingPosition()
        backgroundWidth.snapToRestingPosition()
        backgroundHeight.snapToRestingPosition()
        backgroundEdgeCornerRadius.snapToRestingPosition()
        backgroundFarCornerRadius.snapToRestingPosition()
    }

    /** Updates resting arrow and background size not accounting for stretch */
    internal fun setRestingDimens(
        restingParams: EdgePanelParams.BackIndicatorDimens,
        animate: Boolean = true,
    ) {
        horizontalTranslation.updateRestingPosition(restingParams.horizontalTranslation)
        scale.updateRestingPosition(restingParams.scale)
        backgroundAlpha.updateRestingPosition(restingParams.backgroundDimens.alpha)

        arrowAlpha.updateRestingPosition(restingParams.arrowDimens.alpha, animate)
        arrowLength.updateRestingPosition(restingParams.arrowDimens.length, animate)
        arrowHeight.updateRestingPosition(restingParams.arrowDimens.height, animate)
        scalePivotX.updateRestingPosition(restingParams.scalePivotX, animate)
        backgroundWidth.updateRestingPosition(restingParams.backgroundDimens.width, animate)
        backgroundHeight.updateRestingPosition(restingParams.backgroundDimens.height, animate)
        backgroundEdgeCornerRadius.updateRestingPosition(
            restingParams.backgroundDimens.edgeCornerRadius,
            animate,
        )
        backgroundFarCornerRadius.updateRestingPosition(
            restingParams.backgroundDimens.farCornerRadius,
            animate,
        )
    }

    fun animateVertically(yPos: Float) = verticalTranslation.stretchTo(yPos)

    fun setSpring(
        horizontalTranslation: SpringForce? = null,
        verticalTranslation: SpringForce? = null,
        scale: SpringForce? = null,
        arrowLength: SpringForce? = null,
        arrowHeight: SpringForce? = null,
        arrowAlpha: SpringForce? = null,
        backgroundAlpha: SpringForce? = null,
        backgroundFarCornerRadius: SpringForce? = null,
        backgroundEdgeCornerRadius: SpringForce? = null,
        backgroundWidth: SpringForce? = null,
        backgroundHeight: SpringForce? = null,
    ) {
        arrowLength?.let { this.arrowLength.spring = it }
        arrowHeight?.let { this.arrowHeight.spring = it }
        arrowAlpha?.let { this.arrowAlpha.spring = it }
        backgroundAlpha?.let { this.backgroundAlpha.spring = it }
        backgroundFarCornerRadius?.let { this.backgroundFarCornerRadius.spring = it }
        backgroundEdgeCornerRadius?.let { this.backgroundEdgeCornerRadius.spring = it }
        scale?.let { this.scale.spring = it }
        backgroundWidth?.let { this.backgroundWidth.spring = it }
        backgroundHeight?.let { this.backgroundHeight.spring = it }
        horizontalTranslation?.let { this.horizontalTranslation.spring = it }
        verticalTranslation?.let { this.verticalTranslation.spring = it }
    }

    override fun hasOverlappingRendering() = false

    override fun onDraw(canvas: Canvas) {
        if (arrowStyle == STYLE_NONE) {
            if (trackingBackArrowLatency) {
                latencyTracker.onActionEnd(LatencyTracker.ACTION_SHOW_BACK_ARROW)
                trackingBackArrowLatency = false
            }
            return
        }

        if (arrowStyle != STYLE_STOCK) {
            val handled =
                try {
                    drawCustomStyle(canvas)
                    true
                } catch (_: Throwable) {
                    false
                }
            if (handled) {
                if (trackingBackArrowLatency) {
                    latencyTracker.onActionEnd(LatencyTracker.ACTION_SHOW_BACK_ARROW)
                    trackingBackArrowLatency = false
                }
                if (DEBUG) drawDebugInfo?.invoke(canvas)
                return
            }
        }

        drawStockStyle(canvas)

        if (trackingBackArrowLatency) {
            latencyTracker.onActionEnd(LatencyTracker.ACTION_SHOW_BACK_ARROW)
            trackingBackArrowLatency = false
        }

        if (DEBUG) drawDebugInfo?.invoke(canvas)
    }

    private fun drawStockStyle(canvas: Canvas) {
        val edgeCorner = backgroundEdgeCornerRadius.pos
        val farCorner = backgroundFarCornerRadius.pos
        val halfHeight = backgroundHeight.pos / 2
        val canvasWidth = width
        val backgroundWidth = backgroundWidth.pos
        val scalePivotX = scalePivotX.pos

        canvas.save()

        if (!isLeftPanel) canvas.scale(-1f, 1f, canvasWidth / 2.0f, 0f)

        canvas.translate(horizontalTranslation.pos, height * 0.5f + verticalTranslation.pos)

        canvas.scale(scale.pos, scale.pos, scalePivotX, 0f)

        val arrowBackground =
            arrowBackgroundRect
                .apply {
                    left = 0f
                    top = -halfHeight
                    right = backgroundWidth
                    bottom = halfHeight
                }
                .toPathWithRoundCorners(
                    topLeft = edgeCorner,
                    bottomLeft = edgeCorner,
                    topRight = farCorner,
                    bottomRight = farCorner,
                )
        canvas.drawPath(
            arrowBackground,
            arrowBackgroundPaint.apply { alpha = (255 * backgroundAlpha.pos).toInt() },
        )

        val dx = arrowLength.pos
        val dy = arrowHeight.pos

        // How far the arrow bounding box should be from the edge of the screen. Measured from
        // either the tip or the back of the arrow, whichever is closer
        val arrowOffset = (backgroundWidth - dx) / 2
        canvas.translate(
            /* dx= */ arrowOffset,
            /* dy= */ 0f, /* pass 0 for the y position since the canvas was already translated */
        )

        val arrowPointsAwayFromEdge = !arrowsPointLeft.xor(isLeftPanel)
        if (arrowPointsAwayFromEdge) {
            canvas.apply {
                scale(-1f, 1f, 0f, 0f)
                translate(-dx, 0f)
            }
        }

        val arrowPath = calculateArrowPath(dx = dx, dy = dy)
        val arrowPaint =
            arrowPaint.apply { alpha = (255 * min(arrowAlpha.pos, backgroundAlpha.pos)).toInt() }
        if (isLeftPanel) {
            canvas.scale(-1f, 1f, dx / 2f, dy / 2f)
        }
        canvas.drawPath(arrowPath, arrowPaint)
        canvas.restore()
    }

    /**
     * Draws a chevron pointing inward (+x in mirrored canvas space) centered at (cx, cy).
     * Flips automatically for RTL layouts when [arrowsPointLeft] is set.
     */
    private fun drawCenteredChevron(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        paint: Paint,
    ) {
        val dir = if (arrowsPointLeft) -1f else 1f
        customPath.reset()
        customPath.moveTo(cx - dir * halfW, cy - halfH)
        customPath.lineTo(cx + dir * halfW, cy)
        customPath.lineTo(cx - dir * halfW, cy + halfH)
        canvas.drawPath(customPath, paint)
        if (triggerLongSwipe) {
            val shift = dir * (paint.strokeWidth * 2.1f)
            customPath.offset(shift, 0f)
            canvas.drawPath(customPath, paint)
        }
    }

    private fun drawCustomStyle(canvas: Canvas) {
        val bgAlpha = backgroundAlpha.pos.coerceIn(0f, 1f)
        val arAlpha = min(arrowAlpha.pos, backgroundAlpha.pos).coerceIn(0f, 1f)
        if (bgAlpha <= 0.005f && arAlpha <= 0.005f) return

        val bgW = backgroundWidth.pos.coerceAtLeast(dp(1f))
        val bgH = backgroundHeight.pos.coerceAtLeast(dp(1f))
        val halfH = bgH * 0.5f
        val sc = scale.pos.coerceAtLeast(0.01f)
        val progress =
            if (isGestureActive) 1f else pullProgress.coerceIn(0f, 1f)

        canvas.save()
        if (!isLeftPanel) canvas.scale(-1f, 1f, width * 0.5f, 0f)

        // Edge-glued styles stay anchored to x = 0 before horizontalTranslation
        if (arrowStyle == STYLE_HYPEROS || arrowStyle == STYLE_HAIRLINE) {
            canvas.translate(0f, height * 0.5f + verticalTranslation.pos)
            when (arrowStyle) {
                STYLE_HYPEROS -> drawHyperOsWave(canvas, bgW, bgH, bgAlpha, arAlpha, progress)
                STYLE_HAIRLINE -> drawHairlineBow(canvas, bgW, bgH, bgAlpha, arAlpha, progress)
            }
            canvas.restore()
            return
        }

        // Floating / badge styles use stock spring translation & scale
        canvas.translate(horizontalTranslation.pos, height * 0.5f + verticalTranslation.pos)
        canvas.scale(sc, sc, scalePivotX.pos, 0f)

        val cx = bgW * 0.5f
        val radius = max(bgW, bgH) * 0.48f
        val chevW = (arrowLength.pos * 0.52f).coerceIn(dp(2.5f), dp(8f))
        val chevH = (arrowHeight.pos * 0.92f).coerceIn(dp(5f), dp(11f))

        when (arrowStyle) {
            STYLE_ONEUI -> drawOneUi(canvas, cx, radius, chevW, chevH, bgAlpha, arAlpha)
            STYLE_COLOROS -> drawColorOs(canvas, bgW, halfH, chevW, chevH, bgAlpha, arAlpha)
            STYLE_NOTHING -> drawNothingOs(canvas, cx, radius, chevW, chevH, bgAlpha, arAlpha, progress)
            STYLE_IOS_GLASS -> drawIosGlass(canvas, cx, radius, chevW, chevH, bgAlpha, arAlpha)
            STYLE_CLASSIC -> drawClassic(canvas, cx, chevW, chevH, arAlpha)
            STYLE_WEDGE -> drawWedge(canvas, cx, chevW, chevH, bgAlpha, arAlpha)
            STYLE_DOT_TRAIL -> drawDotTrail(canvas, cx, chevW, chevH, arAlpha, progress)
            STYLE_RING -> drawRing(canvas, cx, radius, chevW, chevH, bgAlpha, arAlpha, progress)
            STYLE_NEON -> drawNeon(canvas, cx, chevW, chevH, arAlpha, progress)
            STYLE_ARROW -> drawStretchingArrow(canvas, bgW, halfH, chevW, chevH, bgAlpha, arAlpha, progress)
            STYLE_PULSE -> drawPulse(canvas, cx, radius, chevW, chevH, bgAlpha, arAlpha, progress)
            STYLE_BLADE -> drawBlade(canvas, cx, chevW, chevH, bgAlpha, arAlpha, progress)
            else -> {
                canvas.restore()
                drawStockStyle(canvas)
                return
            }
        }

        canvas.restore()
    }

    /** 1. HyperOS / MIUI: elastic black/tinted Bezier edge swell with smooth inner chevron */
    private fun drawHyperOsWave(
        canvas: Canvas,
        bgW: Float,
        bgH: Float,
        bgAlpha: Float,
        arAlpha: Float,
        progress: Float,
    ) {
        val peakX = (horizontalTranslation.pos * 0.85f + bgW * 0.62f).coerceIn(dp(4f), dp(34f))
        val halfSpan = max(bgH * 1.65f, dp(64f))
        customPath.reset()
        customPath.moveTo(0f, -halfSpan)
        customPath.cubicTo(
            0f, -halfSpan * 0.42f,
            peakX, -halfSpan * 0.32f,
            peakX, 0f,
        )
        customPath.cubicTo(
            peakX, halfSpan * 0.32f,
            0f, halfSpan * 0.42f,
            0f, halfSpan,
        )
        customPath.close()

        val fillColor = when (colorMode) {
            COLOR_CUSTOM -> resolvedAccentColor
            COLOR_WALLPAPER -> resolvedContainerColor
            COLOR_MONOCHROME -> if (isNightTheme) 0xFF141416.toInt() else 0xFFF4F4F6.toInt()
            else -> 0xFF0E0E10.toInt()
        }
        val arrowColor = when (colorMode) {
            COLOR_CUSTOM -> resolvedOnAccentColor
            COLOR_WALLPAPER -> resolvedOnContainerColor
            COLOR_MONOCHROME -> resolvedAccentColor
            else -> Color.WHITE
        }

        customFillPaint.color = withAlpha(fillColor, bgAlpha * 0.88f)
        canvas.drawPath(customPath, customFillPaint)

        // Subtle rim highlight along the wave crest
        customStrokePaint.strokeWidth = dp(1f)
        customStrokePaint.color = withAlpha(arrowColor, bgAlpha * 0.22f)
        canvas.drawPath(customPath, customStrokePaint)

        if (peakX > dp(10f)) {
            val cx = peakX * 0.46f
            val chevW = dp(3.4f) + dp(2.0f) * progress
            val chevH = dp(6.2f) + dp(1.5f) * progress
            customStrokePaint.strokeWidth = dp(2.3f)
            customStrokePaint.color = withAlpha(arrowColor, max(arAlpha, bgAlpha * progress))
            drawCenteredChevron(canvas, cx, 0f, chevW, chevH, customStrokePaint)
        }
    }

    /** 2. One UI: soft translucent floating circle with subtle halo border and clean chevron */
    private fun drawOneUi(
        canvas: Canvas,
        cx: Float,
        radius: Float,
        chevW: Float,
        chevH: Float,
        bgAlpha: Float,
        arAlpha: Float,
    ) {
        val r = radius.coerceIn(dp(14f), dp(24f))
        val fill = when (colorMode) {
            COLOR_CUSTOM -> withAlpha(resolvedAccentColor, bgAlpha * 0.86f)
            COLOR_WALLPAPER -> withAlpha(resolvedContainerColor, bgAlpha * 0.90f)
            COLOR_MONOCHROME -> withAlpha(resolvedContainerColor, bgAlpha * 0.88f)
            else -> withAlpha(if (isNightTheme) 0xFF2B2B2E.toInt() else 0xFFEDEDEF.toInt(), bgAlpha * 0.88f)
        }
        val ink = when (colorMode) {
            COLOR_CUSTOM -> resolvedOnAccentColor
            COLOR_WALLPAPER -> resolvedOnContainerColor
            COLOR_MONOCHROME -> resolvedAccentColor
            else -> if (isNightTheme) Color.WHITE else 0xFF18181A.toInt()
        }

        customFillPaint.color = fill
        canvas.drawCircle(cx, 0f, r, customFillPaint)

        customStrokePaint.strokeWidth = dp(1.1f)
        customStrokePaint.color = withAlpha(ink, bgAlpha * (if (isGestureActive) 0.45f else 0.18f))
        canvas.drawCircle(cx, 0f, r - dp(0.6f), customStrokePaint)

        customStrokePaint.strokeWidth = dp(2.3f)
        customStrokePaint.color = withAlpha(ink, arAlpha)
        drawCenteredChevron(canvas, cx, 0f, chevW * 0.95f, chevH * 0.95f, customStrokePaint)
    }

    /** 3. ColorOS / OxygenOS: vertical sleek frosted capsule with sharp rounded chevron */
    private fun drawColorOs(
        canvas: Canvas,
        bgW: Float,
        halfH: Float,
        chevW: Float,
        chevH: Float,
        bgAlpha: Float,
        arAlpha: Float,
    ) {
        val capW = (bgW * 0.72f).coerceIn(dp(22f), dp(34f))
        val capHalfH = max(halfH * 1.18f, dp(22f))
        val left = (bgW - capW) * 0.5f
        customRect.set(left, -capHalfH, left + capW, capHalfH)
        val corner = capW * 0.5f

        val fill = when (colorMode) {
            COLOR_CUSTOM -> resolvedAccentColor
            COLOR_WALLPAPER -> resolvedContainerColor
            else -> if (isNightTheme) 0xFF23252A.toInt() else 0xFFF7F7FA.toInt()
        }
        val ink = when (colorMode) {
            COLOR_CUSTOM -> resolvedOnAccentColor
            COLOR_WALLPAPER -> resolvedOnContainerColor
            else -> if (isNightTheme) Color.WHITE else 0xFF141518.toInt()
        }

        customFillPaint.color = withAlpha(fill, bgAlpha * 0.92f)
        canvas.drawRoundRect(customRect, corner, corner, customFillPaint)

        customStrokePaint.strokeWidth = dp(1.0f)
        customStrokePaint.color = withAlpha(
            if (isGestureActive) resolvedAccentColor else ink,
            bgAlpha * (if (isGestureActive) 0.75f else 0.20f),
        )
        canvas.drawRoundRect(customRect, corner, corner, customStrokePaint)

        customStrokePaint.strokeWidth = dp(2.5f)
        customStrokePaint.color = withAlpha(ink, arAlpha)
        drawCenteredChevron(canvas, bgW * 0.5f, 0f, chevW * 0.9f, chevH * 0.9f, customStrokePaint)
    }

    /** 4. Nothing OS: dot-matrix LED chevron inside a matte dark circular badge */
    private fun drawNothingOs(
        canvas: Canvas,
        cx: Float,
        radius: Float,
        chevW: Float,
        chevH: Float,
        bgAlpha: Float,
        arAlpha: Float,
        progress: Float,
    ) {
        val r = radius.coerceIn(dp(15f), dp(24f))
        val badgeColor = if (isNightTheme) 0xFF101012.toInt() else 0xFF1B1B1E.toInt()
        customFillPaint.color = withAlpha(badgeColor, bgAlpha * 0.92f)
        canvas.drawCircle(cx, 0f, r, customFillPaint)

        // Subtle dotted / thin outer ring
        val dotColor = when (colorMode) {
            COLOR_CUSTOM -> resolvedAccentColor
            COLOR_WALLPAPER -> resolvedAccentColor
            COLOR_MONOCHROME -> Color.WHITE
            else -> if (isGestureActive) 0xFFD71921.toInt() else Color.WHITE // Signature Nothing red on active
        }
        customStrokePaint.strokeWidth = dp(1.1f)
        customStrokePaint.color = withAlpha(dotColor, bgAlpha * (if (isGestureActive) 0.75f else 0.28f))
        canvas.drawCircle(cx, 0f, r - dp(0.7f), customStrokePaint)

        drawSevenDotChevron(
            canvas = canvas,
            cx = cx,
            chevW = chevW * 0.95f,
            chevH = chevH * 0.95f,
            dotRadius = dp(1.65f),
            color = dotColor,
            alpha = arAlpha,
            progress = progress,
        )
    }

    /** 5. iOS / Liquid Glass: frosted translucent bubble with specular glass rim */
    private fun drawIosGlass(
        canvas: Canvas,
        cx: Float,
        radius: Float,
        chevW: Float,
        chevH: Float,
        bgAlpha: Float,
        arAlpha: Float,
    ) {
        val r = radius.coerceIn(dp(15f), dp(24f))
        val tint = when (colorMode) {
            COLOR_CUSTOM -> resolvedAccentColor
            COLOR_WALLPAPER -> resolvedAccentColor
            else -> if (isNightTheme) Color.WHITE else 0xFF1A1C20.toInt()
        }

        // Translucent frosted glass core
        customFillPaint.color = withAlpha(tint, bgAlpha * (if (colorMode == COLOR_CUSTOM) 0.30f else 0.22f))
        canvas.drawCircle(cx, 0f, r, customFillPaint)

        // Inner top sheen arc
        customFillPaint.color = withAlpha(Color.WHITE, bgAlpha * 0.16f)
        canvas.drawCircle(cx - r * 0.12f, -r * 0.18f, r * 0.68f, customFillPaint)

        // Specular rim: subtle full glass edge + bright top-left highlight arc (zero alloc)
        customRect.set(cx - r + dp(0.7f), -r + dp(0.7f), cx + r - dp(0.7f), r - dp(0.7f))
        customStrokePaint.strokeWidth = dp(1.2f)
        customStrokePaint.color = withAlpha(tint, bgAlpha * 0.30f)
        canvas.drawCircle(cx, 0f, r - dp(0.7f), customStrokePaint)

        customStrokePaint.strokeWidth = dp(1.5f)
        customStrokePaint.color = withAlpha(Color.WHITE, bgAlpha * 0.78f)
        canvas.drawArc(customRect, -155f, 125f, false, customStrokePaint)

        val ink = if (colorMode == COLOR_MONOCHROME && !isNightTheme) 0xFF141416.toInt() else Color.WHITE
        customStrokePaint.strokeWidth = dp(2.4f)
        customStrokePaint.color = withAlpha(ink, arAlpha)
        drawCenteredChevron(canvas, cx, 0f, chevW, chevH, customStrokePaint)
    }

    /** 6. Classic: bare bending chevron, zero background */
    private fun drawClassic(
        canvas: Canvas,
        cx: Float,
        chevW: Float,
        chevH: Float,
        arAlpha: Float,
    ) {
        val color = when (colorMode) {
            COLOR_CUSTOM, COLOR_WALLPAPER -> resolvedAccentColor
            COLOR_MONOCHROME -> resolvedAccentColor
            else -> if (isNightTheme) Color.WHITE else 0xFF1A1A1E.toInt()
        }
        // Subtle dark drop-shadow stroke for readability over any wallpaper
        customStrokePaint.strokeWidth = dp(4.2f)
        customStrokePaint.color = withAlpha(Color.BLACK, arAlpha * 0.22f)
        drawCenteredChevron(canvas, cx, 0f, chevW * 1.25f, chevH * 1.15f, customStrokePaint)

        customStrokePaint.strokeWidth = dp(2.7f)
        customStrokePaint.color = withAlpha(color, arAlpha)
        drawCenteredChevron(canvas, cx, 0f, chevW * 1.25f, chevH * 1.15f, customStrokePaint)
    }

    /** 7. Hairline: ultra-thin architectural edge line that bends into a crisp bow */
    private fun drawHairlineBow(
        canvas: Canvas,
        bgW: Float,
        bgH: Float,
        bgAlpha: Float,
        arAlpha: Float,
        progress: Float,
    ) {
        val pull = (horizontalTranslation.pos * 0.55f + bgW * 0.35f).coerceIn(dp(3f), dp(22f))
        val halfSpan = max(bgH * 0.85f, dp(30f))
        val color = when (colorMode) {
            COLOR_CUSTOM, COLOR_WALLPAPER, COLOR_MONOCHROME -> resolvedAccentColor
            else -> if (isNightTheme) Color.WHITE else 0xFF18181A.toInt()
        }
        val a = max(bgAlpha, arAlpha)

        customPath.reset()
        customPath.moveTo(dp(3f), -halfSpan)
        customPath.quadTo(pull * 1.35f, 0f, dp(3f), halfSpan)

        // Soft backing halo
        customStrokePaint.strokeWidth = dp(4.5f)
        customStrokePaint.color = withAlpha(color, a * (0.18f + 0.16f * progress))
        canvas.drawPath(customPath, customStrokePaint)

        // Crisp hairline arc
        customStrokePaint.strokeWidth = dp(2.2f)
        customStrokePaint.color = withAlpha(color, a)
        canvas.drawPath(customPath, customStrokePaint)

        // Small glowing vertex dot when activated
        if (isGestureActive) {
            customFillPaint.color = withAlpha(color, a)
            canvas.drawCircle(dp(3f) * 0.5f + pull * 0.675f, 0f, dp(3.0f), customFillPaint)
        }
    }

    /** 8. Wedge: crisp geometric solid triangle */
    private fun drawWedge(
        canvas: Canvas,
        cx: Float,
        chevW: Float,
        chevH: Float,
        bgAlpha: Float,
        arAlpha: Float,
    ) {
        val dir = if (arrowsPointLeft) -1f else 1f
        val w = chevW * 1.45f
        val h = chevH * 1.15f
        customPath.reset()
        customPath.moveTo(cx + dir * w, 0f)
        customPath.lineTo(cx - dir * w, -h)
        customPath.lineTo(cx - dir * w * 0.65f, 0f)
        customPath.lineTo(cx - dir * w, h)
        customPath.close()

        val color = resolvedAccentColor
        customFillPaint.color = withAlpha(color, max(bgAlpha, arAlpha))
        canvas.drawPath(customPath, customFillPaint)
    }

    /** 9. Dot Trail: 7 cascading dots arranged as a chevron (no background) */
    private fun drawDotTrail(
        canvas: Canvas,
        cx: Float,
        chevW: Float,
        chevH: Float,
        arAlpha: Float,
        progress: Float,
    ) {
        val color = when (colorMode) {
            COLOR_CUSTOM, COLOR_WALLPAPER, COLOR_MONOCHROME -> resolvedAccentColor
            else -> if (isNightTheme) Color.WHITE else 0xFF18181A.toInt()
        }
        drawSevenDotChevron(
            canvas = canvas,
            cx = cx,
            chevW = chevW * 1.2f,
            chevH = chevH * 1.15f,
            dotRadius = dp(2.0f),
            color = color,
            alpha = arAlpha,
            progress = progress,
        )
    }

    private fun drawSevenDotChevron(
        canvas: Canvas,
        cx: Float,
        chevW: Float,
        chevH: Float,
        dotRadius: Float,
        color: Int,
        alpha: Float,
        progress: Float,
    ) {
        val dir = if (arrowsPointLeft) -1f else 1f
        // 7 dots: tip (0) + 3 upper arm + 3 lower arm
        for (i in 0..3) {
            val t = i / 3f
            val x = cx + dir * (chevW * (1f - 2f * t))
            val y = chevH * t
            val stepReveal = ((progress * 1.35f) - t * 0.35f).coerceIn(0.35f, 1f)
            val r = dotRadius * (0.75f + 0.35f * stepReveal)
            customFillPaint.color = withAlpha(color, alpha * stepReveal)
            canvas.drawCircle(x, -y, r, customFillPaint)
            if (i > 0) {
                canvas.drawCircle(x, y, r, customFillPaint)
            }
        }
    }

    /** 11. Ring: progress ring that sweeps as you pull and fills solid when active */
    private fun drawRing(
        canvas: Canvas,
        cx: Float,
        radius: Float,
        chevW: Float,
        chevH: Float,
        bgAlpha: Float,
        arAlpha: Float,
        progress: Float,
    ) {
        val r = radius.coerceIn(dp(15f), dp(24f))
        val accent = resolvedAccentColor
        val ink = if (isGestureActive) resolvedOnAccentColor else accent

        // Dark backdrop inside ring
        customFillPaint.color = withAlpha(
            if (isGestureActive) accent else (if (isNightTheme) 0xFF18181C.toInt() else 0xFFF4F4F8.toInt()),
            bgAlpha * (if (isGestureActive) 0.96f else 0.78f),
        )
        canvas.drawCircle(cx, 0f, r, customFillPaint)

        // Track ring
        customStrokePaint.strokeWidth = dp(2.4f)
        customStrokePaint.color = withAlpha(accent, bgAlpha * 0.28f)
        canvas.drawCircle(cx, 0f, r - dp(1.2f), customStrokePaint)

        // Sweeping progress arc
        customRect.set(cx - r + dp(1.2f), -r + dp(1.2f), cx + r - dp(1.2f), r - dp(1.2f))
        customStrokePaint.color = withAlpha(accent, bgAlpha)
        val sweep = if (isGestureActive) 360f else (progress * 360f).coerceIn(25f, 355f)
        canvas.drawArc(customRect, -90f, sweep, false, customStrokePaint)

        // Inner chevron
        customStrokePaint.strokeWidth = dp(2.4f)
        customStrokePaint.color = withAlpha(ink, arAlpha)
        drawCenteredChevron(canvas, cx, 0f, chevW * 0.9f, chevH * 0.9f, customStrokePaint)
    }

    /** 12. Neon: multi-layer GPU-safe additive neon bloom chevron */
    private fun drawNeon(
        canvas: Canvas,
        cx: Float,
        chevW: Float,
        chevH: Float,
        arAlpha: Float,
        progress: Float,
    ) {
        val glowColor = resolvedAccentColor
        val w = chevW * 1.25f
        val h = chevH * 1.15f
        val boost = if (isGestureActive) 1.25f else (0.75f + 0.35f * progress)

        // 3 concentric soft bloom strokes (hardware-accelerated safe, zero software blur cost)
        customGlowPaint.strokeWidth = dp(12f)
        customGlowPaint.color = withAlpha(glowColor, arAlpha * 0.16f * boost)
        drawCenteredChevron(canvas, cx, 0f, w, h, customGlowPaint)

        customGlowPaint.strokeWidth = dp(7.5f)
        customGlowPaint.color = withAlpha(glowColor, arAlpha * 0.32f * boost)
        drawCenteredChevron(canvas, cx, 0f, w, h, customGlowPaint)

        customGlowPaint.strokeWidth = dp(4.2f)
        customGlowPaint.color = withAlpha(glowColor, arAlpha * 0.72f)
        drawCenteredChevron(canvas, cx, 0f, w, h, customGlowPaint)

        // Bright white-hot inner filament
        customStrokePaint.strokeWidth = dp(2.0f)
        customStrokePaint.color = withAlpha(Color.WHITE, arAlpha)
        drawCenteredChevron(canvas, cx, 0f, w, h, customStrokePaint)
    }

    /** 13. Arrow: horizontal pill with a full arrow whose shaft stretches dynamically */
    private fun drawStretchingArrow(
        canvas: Canvas,
        bgW: Float,
        halfH: Float,
        chevW: Float,
        chevH: Float,
        bgAlpha: Float,
        arAlpha: Float,
        progress: Float,
    ) {
        val pillH = max(halfH * 1.75f, dp(32f))
        val pillW = max(bgW * 1.05f, dp(42f)) + dp(10f) * progress
        val top = -pillH * 0.5f
        customRect.set(0f, top, pillW, -top)
        val corner = pillH * 0.5f

        customFillPaint.color = withAlpha(resolvedContainerColor, bgAlpha)
        canvas.drawRoundRect(customRect, corner, corner, customFillPaint)

        val dir = if (arrowsPointLeft) -1f else 1f
        val cx = pillW * 0.5f
        val shaftHalf = dp(5f) + dp(5.5f) * progress
        val headW = chevW * 0.85f
        val headH = chevH * 0.80f

        customStrokePaint.strokeWidth = dp(2.3f)
        customStrokePaint.color = withAlpha(resolvedOnContainerColor, arAlpha)

        // Horizontal shaft
        canvas.drawLine(cx - dir * shaftHalf, 0f, cx + dir * shaftHalf, 0f, customStrokePaint)
        // Arrowhead at the leading tip
        val tipX = cx + dir * shaftHalf
        customPath.reset()
        customPath.moveTo(tipX - dir * headW, -headH)
        customPath.lineTo(tipX, 0f)
        customPath.lineTo(tipX - dir * headW, headH)
        canvas.drawPath(customPath, customStrokePaint)
    }

    /** 14. Pulse: expanding sonic ripple rings around an active accent core */
    private fun drawPulse(
        canvas: Canvas,
        cx: Float,
        radius: Float,
        chevW: Float,
        chevH: Float,
        bgAlpha: Float,
        arAlpha: Float,
        progress: Float,
    ) {
        val coreR = (radius * 0.72f).coerceIn(dp(12f), dp(18f))
        val accent = resolvedAccentColor

        // Outer ripple ring 1
        val ripple1R = coreR + dp(5f) + dp(7f) * progress
        customStrokePaint.strokeWidth = dp(1.5f)
        customStrokePaint.color = withAlpha(accent, bgAlpha * (0.45f - 0.15f * progress))
        canvas.drawCircle(cx, 0f, ripple1R, customStrokePaint)

        // Outer ripple ring 2 (appears as you near/pass active threshold)
        if (progress > 0.35f || isGestureActive) {
            val ripple2R = coreR + dp(10f) + dp(9f) * progress
            customStrokePaint.strokeWidth = dp(1.1f)
            customStrokePaint.color = withAlpha(accent, bgAlpha * 0.24f)
            canvas.drawCircle(cx, 0f, ripple2R, customStrokePaint)
        }

        // Solid core badge
        customFillPaint.color = withAlpha(accent, bgAlpha)
        canvas.drawCircle(cx, 0f, coreR, customFillPaint)

        customStrokePaint.strokeWidth = dp(2.3f)
        customStrokePaint.color = withAlpha(resolvedOnAccentColor, arAlpha)
        drawCenteredChevron(canvas, cx, 0f, chevW * 0.85f, chevH * 0.85f, customStrokePaint)
    }

    /** 15. Blade: dual-layer futuristic double-chevron with trailing ghost wing */
    private fun drawBlade(
        canvas: Canvas,
        cx: Float,
        chevW: Float,
        chevH: Float,
        bgAlpha: Float,
        arAlpha: Float,
        progress: Float,
    ) {
        val dir = if (arrowsPointLeft) -1f else 1f
        val accent = resolvedAccentColor
        val primaryInk = when (colorMode) {
            COLOR_CUSTOM, COLOR_WALLPAPER -> accent
            COLOR_MONOCHROME -> resolvedAccentColor
            else -> accent
        }
        val gap = dp(5.5f) + dp(3.0f) * progress
        val w = chevW * 1.1f
        val h = chevH * 1.15f

        // Trailing ghost chevron
        customStrokePaint.strokeWidth = dp(2.2f)
        customStrokePaint.color = withAlpha(primaryInk, max(bgAlpha, arAlpha) * (0.38f + 0.22f * progress))
        drawCenteredChevron(canvas, cx - dir * gap, 0f, w * 0.88f, h * 0.85f, customStrokePaint)

        // Leading blade glow
        customGlowPaint.strokeWidth = dp(6.0f)
        customGlowPaint.color = withAlpha(primaryInk, arAlpha * 0.25f)
        drawCenteredChevron(canvas, cx + dir * (gap * 0.3f), 0f, w, h, customGlowPaint)

        // Leading sharp blade chevron
        customStrokePaint.strokeWidth = dp(2.8f)
        customStrokePaint.color = withAlpha(primaryInk, arAlpha)
        drawCenteredChevron(canvas, cx + dir * (gap * 0.3f), 0f, w, h, customStrokePaint)
    }

    fun startTrackingShowBackArrowLatency() {
        latencyTracker.onActionStart(LatencyTracker.ACTION_SHOW_BACK_ARROW)
        trackingBackArrowLatency = true
    }

    private fun RectF.toPathWithRoundCorners(
        topLeft: Float = 0f,
        topRight: Float = 0f,
        bottomRight: Float = 0f,
        bottomLeft: Float = 0f,
    ): Path =
        Path().apply {
            val corners =
                floatArrayOf(
                    topLeft,
                    topLeft,
                    topRight,
                    topRight,
                    bottomRight,
                    bottomRight,
                    bottomLeft,
                    bottomLeft,
                )
            addRoundRect(this@toPathWithRoundCorners, corners, Path.Direction.CW)
        }
}
