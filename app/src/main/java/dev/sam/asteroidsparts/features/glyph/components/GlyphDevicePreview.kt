package dev.sam.asteroidsparts.features.glyph.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.cos
import kotlin.math.sin
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.features.glyph.hardware.Phone3aGlyphProfile

/**
 * Draws the original Clover body and a true circular camera-ring boundary
 * with three independent Glyphs in one uniformly scaled coordinate system.
 */
internal class ScaledGlyphPreview(
    context: Context,
    isPro: Boolean = isPhone3aPro(Build.MODEL)
) : View(context) {

    companion object {
        private const val VIEWPORT_WIDTH = 120f
        private const val VIEWPORT_HEIGHT = 254f

        // One common geometric centre for the ring and all Glyphs.
        private const val CENTER_X = 59.87f
        private const val CENTER_Y = 53.71f
        private const val RING_RADIUS = 43.74f

        // Equal radial edge-to-edge gap for A1 and B1.
        private const val LED_WIDTH = 3.93f
        private const val LED_GAP = 3.875f
        private const val LED_HALF_WIDTH = LED_WIDTH / 2f
        private const val LED_INNER_RADIUS = RING_RADIUS + LED_GAP
        private const val LED_RADIUS = LED_INNER_RADIUS + LED_HALF_WIDTH

        // Preserve the original angular placement and lengths.
        private const val A1_START = -161.50f
        private const val A1_SWEEP = 40.10f
        private const val B1_START = -13.76f
        private const val B1_SWEEP = 44.54f
        private const val A2_ANGLE = 139.46f
        private const val A2_LENGTH = 15.87f

        // Change to true temporarily to inspect actual radial clearance.
        private const val SHOW_GEOMETRY_GUIDES = false

        // Only the narrow ring boundary is replaced. These margins lie
        // entirely in the solid-color ring/body region of the Clover vector.
        private const val RIM_CLEAR_MARGIN = 1.5f
        private const val RIM_RESTORE_MARGIN = 2f

        // The camera of the Pro has a circle of its own, with a slightly
        // different centre, and its details reach the edge of that circle.
        private const val PRO_CENTER_X = 60.5f
        private const val PRO_CENTER_Y = 53.47f
        private const val PRO_CAMERA_RADIUS = 43.23f
    }

    private val phoneBody = requireNotNull(
        context.getDrawable(
            if (isPro) R.drawable.bg_device_background_pro
            else R.drawable.bg_device_background
        )
    ).mutate().apply {
        setBounds(0, 0, VIEWPORT_WIDTH.toInt(), VIEWPORT_HEIGHT.toInt())
    }

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.getColor(R.color.preview_color_3a_1)
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.getColor(R.color.preview_color_3a_3)
    }

    private val ledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = LED_WIDTH
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    // Soft concentric strokes provide a cheap visual-only Torch halo. No
    // shaders, blur layers or per-frame allocations are needed for this effect.
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = android.graphics.Color.WHITE
    }
    private var torchGlow = 0f

    fun setTorchGlow(intensity: Float) {
        val value = intensity.coerceIn(0f, 1f)
        if (torchGlow == value) return
        torchGlow = value
        invalidate()
    }

    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(114, 233, 170)
        style = Paint.Style.STROKE
        strokeWidth = 0.35f
        strokeCap = Paint.Cap.ROUND
    }

    // Centres the camera of the Pro in the ring that both phones share.
    private val cameraOffsetX = if (isPro) CENTER_X - PRO_CENTER_X else 0f
    private val cameraOffsetY = if (isPro) CENTER_Y - PRO_CENTER_Y else 0f

    // Restore every original camera detail inside the new exact ring.
    private val originalRingInterior = Path().apply {
        addCircle(
            CENTER_X,
            CENTER_Y,
            if (isPro) PRO_CAMERA_RADIUS else RING_RADIUS - RIM_RESTORE_MARGIN,
            Path.Direction.CW
        )
    }

    // Both curved LEDs use this very same circle and stroke width.
    private val ledCircle = RectF(
        CENTER_X - LED_RADIUS,
        CENTER_Y - LED_RADIUS,
        CENTER_X + LED_RADIUS,
        CENTER_Y + LED_RADIUS
    )

    // A2 stays straight. Its midpoint is tangent to the shared circle.
    // Its minimum gap equals LED_GAP; its ends necessarily sit farther out.
    private val a2Angle = Math.toRadians(A2_ANGLE.toDouble())
    private val radialX = cos(a2Angle).toFloat()
    private val radialY = sin(a2Angle).toFloat()
    private val a2MiddleX = CENTER_X + LED_RADIUS * radialX
    private val a2MiddleY = CENTER_Y + LED_RADIUS * radialY
    private val a2HalfX = -radialY * A2_LENGTH / 2f
    private val a2HalfY = radialX * A2_LENGTH / 2f

    private var upperLeftColor = 0
    private var rightColor = 0
    private var lowerLeftColor = 0
    private var channelColors: IntArray? = null
    private var upperShader: Shader? = null
    private var rightShader: Shader? = null
    private var lowerShader: Shader? = null

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val scale = minOf(width / VIEWPORT_WIDTH, height / VIEWPORT_HEIGHT)
        val offsetX = (width - VIEWPORT_WIDTH * scale) / 2f
        val offsetY = (height - VIEWPORT_HEIGHT * scale) / 2f

        val checkpoint = canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(scale, scale)

        drawPhoneBody(canvas)
        if (torchGlow > 0f) drawTorchGlow(canvas)
        drawGlyphs(canvas)

        if (SHOW_GEOMETRY_GUIDES) {
            drawGapGuides(canvas, A1_START, A1_SWEEP)
            drawGapGuides(canvas, B1_START, B1_SWEEP)
        }

        canvas.restoreToCount(checkpoint)
    }

    private fun drawPhoneBody(canvas: Canvas) {
        // Preserve the complete original body, silhouette and lower details.
        phoneBody.draw(canvas)

        // Cover the original Bezier rim, then draw a true mathematical circle.
        // The entire cleared disk is within the uniform upper body panel.
        canvas.drawCircle(
            CENTER_X, CENTER_Y, RING_RADIUS + RIM_CLEAR_MARGIN, bodyPaint
        )
        canvas.drawCircle(CENTER_X, CENTER_Y, RING_RADIUS, ringPaint)

        // Keep the original flash, camera housing and lenses pixel geometry.
        // The clip is inside the solid ring, so it cannot change its new edge.
        val checkpoint = canvas.save()
        canvas.clipPath(originalRingInterior)
        canvas.translate(cameraOffsetX, cameraOffsetY)
        phoneBody.draw(canvas)
        canvas.restoreToCount(checkpoint)
    }

    private fun drawTorchGlow(canvas: Canvas) {
        // Draw the same three strip paths with two wider translucent strokes.
        drawGlowStroke(canvas, LED_WIDTH + 5f, (32 * torchGlow).toInt())
        drawGlowStroke(canvas, LED_WIDTH + 2.5f, (64 * torchGlow).toInt())
    }

    private fun drawGlowStroke(canvas: Canvas, width: Float, opacity: Int) {
        glowPaint.strokeWidth = width
        glowPaint.alpha = opacity
        canvas.drawArc(ledCircle, A1_START, A1_SWEEP, false, glowPaint)
        canvas.drawArc(ledCircle, B1_START, B1_SWEEP, false, glowPaint)
        canvas.drawLine(
            a2MiddleX - a2HalfX, a2MiddleY - a2HalfY,
            a2MiddleX + a2HalfX, a2MiddleY + a2HalfY, glowPaint
        )
    }

    private fun drawGlyphs(canvas: Canvas) {
        ledPaint.color = upperLeftColor
        ledPaint.shader = upperShader
        canvas.drawArc(ledCircle, A1_START, A1_SWEEP, false, ledPaint)

        ledPaint.color = rightColor
        ledPaint.shader = rightShader
        canvas.drawArc(ledCircle, B1_START, B1_SWEEP, false, ledPaint)

        ledPaint.color = lowerLeftColor
        ledPaint.shader = lowerShader
        canvas.drawLine(
            a2MiddleX - a2HalfX,
            a2MiddleY - a2HalfY,
            a2MiddleX + a2HalfX,
            a2MiddleY + a2HalfY,
            ledPaint
        )
        ledPaint.shader = null
    }

    /** Duplicate stops give each channel its own constant-color segment. */
    private fun channelStops(colors: IntArray, start: Float, span: Float): Pair<IntArray, FloatArray> {
        val stops = IntArray(colors.size * 2)
        val positions = FloatArray(stops.size)
        for (i in colors.indices) {
            stops[2 * i] = colors[i]
            stops[2 * i + 1] = colors[i]
            positions[2 * i] = if (i == 0) 0f else start + span * i / colors.size
            positions[2 * i + 1] = if (i == colors.lastIndex) 1f else start + span * (i + 1) / colors.size
        }
        return stops to positions
    }

    private fun arcShader(colors: IntArray, start: Float, sweep: Float): Shader? {
        if (colors.all { it == colors[0] }) return null
        // Keep the gradient seam well outside the visible arc, including its round caps.
        val (stops, positions) = channelStops(colors, 0.25f, sweep / 360f)
        return SweepGradient(CENTER_X, CENTER_Y, stops, positions).apply {
            setLocalMatrix(Matrix().apply { setRotate(start - 90f, CENTER_X, CENTER_Y) })
        }
    }

    private fun lineShader(colors: IntArray): Shader? {
        if (colors.all { it == colors[0] }) return null
        val (stops, positions) = channelStops(colors, 0f, 1f)
        return LinearGradient(a2MiddleX - a2HalfX, a2MiddleY - a2HalfY,
            a2MiddleX + a2HalfX, a2MiddleY + a2HalfY, stops, positions, Shader.TileMode.CLAMP)
    }

    fun setChannelColors(colors: IntArray) {
        require(colors.size == Phone3aGlyphProfile.CHANNEL_COUNT)
        if (channelColors?.contentEquals(colors) == true) return
        channelColors = colors.copyOf()
        fun zone(strip: GlyphStrip): IntArray = colors.copyOfRange(strip.channels.first, strip.channels.last + 1)
        val upper = zone(GlyphStrip.UPPER_LEFT)
        val right = zone(GlyphStrip.RIGHT)
        val lower = zone(GlyphStrip.LOWER_LEFT)
        upperLeftColor = upper[0]
        rightColor = right[0]
        lowerLeftColor = lower[0]
        upperShader = arcShader(upper, A1_START, A1_SWEEP)
        rightShader = arcShader(right, B1_START, B1_SWEEP)
        lowerShader = lineShader(lower)
        invalidate()
    }

    private fun drawGapGuides(canvas: Canvas, start: Float, sweep: Float) {
        // Six actual radial measurements per curved strip, including ends.
        // Both sets span exactly LED_GAP viewport units.
        for (index in 0..5) {
            val angle = Math.toRadians((start + sweep * index / 5f).toDouble())
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            val x1 = CENTER_X + RING_RADIUS * dx
            val y1 = CENTER_Y + RING_RADIUS * dy
            val x2 = CENTER_X + LED_INNER_RADIUS * dx
            val y2 = CENTER_Y + LED_INNER_RADIUS * dy

            guidePaint.style = Paint.Style.STROKE
            canvas.drawLine(x1, y1, x2, y2, guidePaint)
            guidePaint.style = Paint.Style.FILL
            canvas.drawCircle(x1, y1, 0.36f, guidePaint)
            canvas.drawCircle(x2, y2, 0.36f, guidePaint)
        }
    }

    fun setGlyphColor(color: Int) {
        setGlyphColors(color, color, color)
    }

    fun setGlyphColors(upperLeft: Int, right: Int, lowerLeft: Int) {
        if (channelColors == null && upperLeftColor == upperLeft && rightColor == right &&
            lowerLeftColor == lowerLeft
        ) return

        channelColors = null
        upperShader = null
        rightShader = null
        lowerShader = null
        upperLeftColor = upperLeft
        rightColor = right
        lowerLeftColor = lowerLeft
        invalidate()
    }
}

/** The lights of both phones are the same, only the back of the phone differs. */
internal fun isPhone3aPro(model: String): Boolean = model == "A059P"

/** Visual-only brightness target shared by the overview and option previews. */
internal fun glyphPreviewIntensity(enabled: Boolean, brightness: Float): Float {
    if (!enabled) return 0f
    // Both themes use the original night-mode brightness response.
    return .25f + brightness.coerceIn(0f, 1f) * .75f
}

/** Whole-strip levels for idle UI; real playback also carries all 36 channels. */
data class GlyphPreviewLevels(
    val upperLeft: Float,
    val right: Float,
    val lowerLeft: Float,
    val channels: List<Float>? = null
)

@Composable
fun GlyphDevicePreview(
    enabled: Boolean,
    brightness: Float,
    modifier: Modifier = Modifier,
    previewHeight: Dp = 344.dp,
    levels: GlyphPreviewLevels? = null,
    torchGlow: Float = 0f,
    levelsProvider: (() -> GlyphPreviewLevels?)? = null,
) {
    val darkTheme = isSystemInDarkTheme()

    val lightIntensity by animateFloatAsState(
        targetValue = glyphPreviewIntensity(enabled, brightness),
        animationSpec = tween(250),
        label = "Glyph brightness"
    )

    // Resolve the same system tonal resources as the vector and ring paints.
    val bodyColor = colorResource(R.color.preview_color_3a_1)
    val cameraHousingColor = colorResource(R.color.preview_color_3a_2)
    val ringColor = colorResource(R.color.preview_color_3a_3)
    val inactiveColor = colorResource(R.color.preview_glyph_inactive)
    val activeColor = colorResource(R.color.preview_glyph_active)

    // Keep the unlit diffuser visible against the body without a dark outline.
    // The light-mode resource is accent1_100; retain most of its contrast.
    // Night mode already has a suitable inactive tone (accent1_600).
    val offColor = if (darkTheme) inactiveColor else lerp(bodyColor, inactiveColor, .75f)

    // Interpolate once from the unlit diffuser to white, including animated levels.
    fun tint(level: Float): Int {
        val intensity = level.coerceIn(0f, 1f)
        return lerp(offColor, activeColor, intensity).toArgb()
    }

    val glyphColor = tint(lightIntensity)

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        // Recreate the vector and paints when the resolved Monet palette changes.
        key(darkTheme, bodyColor, cameraHousingColor, ringColor) {
            AndroidView(
                modifier = Modifier.size(
                    width = previewHeight * (120f / 254f),
                    height = previewHeight
                ),
                factory = { context -> ScaledGlyphPreview(context) },
                update = { view ->
                    view.setTorchGlow(torchGlow)
                    // Read dynamic frame state in the View update, outside composition.
                    val currentLevels = levelsProvider?.invoke() ?: levels
                    if (currentLevels == null) {
                        view.setGlyphColor(glyphColor)
                    } else if (currentLevels.channels != null) {
                        val channels = currentLevels.channels
                        view.setChannelColors(IntArray(channels.size) { tint(channels[it]) })
                    } else {
                        view.setGlyphColors(
                            tint(currentLevels.upperLeft),
                            tint(currentLevels.right),
                            tint(currentLevels.lowerLeft)
                        )
                    }
                }
            )
        }
    }
}
