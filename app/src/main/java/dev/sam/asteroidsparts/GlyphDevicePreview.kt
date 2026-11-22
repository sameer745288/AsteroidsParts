package dev.sam.asteroidsparts

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt

/**
 * Inflates Clover's original Phone (3a) preview at its native
 * dimensions, aligns the Glyph layers, and scales the assembled
 * artwork uniformly without changing the original resources.
 */
private class ScaledGlyphPreview(context: Context) : FrameLayout(context) {

    private val density = resources.displayMetrics.density

    private val preview: View = LayoutInflater.from(context).inflate(
        R.layout.glyph_settings_preview_device,
        this,
        false
    )

    // Original Clover layout: 163 x 343.99 dp.
    private val sourceWidth =
        preview.layoutParams.width.takeIf { it > 0 }
            ?: (163f * density).roundToInt()

    private val sourceHeight =
        preview.layoutParams.height.takeIf { it > 0 }
            ?: (343.99f * density).roundToInt()

    init {
        clipChildren = false
        clipToPadding = false

        // Keep translated LED paths from clipping at the original padding.
        (preview as? FrameLayout)?.apply {
            clipChildren = false
            clipToPadding = false
        }

        addView(preview, LayoutParams(sourceWidth, sourceHeight))

        preview.pivotX = 0f
        preview.pivotY = 0f
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int
    ) {
        preview.measure(
            View.MeasureSpec.makeMeasureSpec(
                sourceWidth,
                View.MeasureSpec.EXACTLY
            ),
            View.MeasureSpec.makeMeasureSpec(
                sourceHeight,
                View.MeasureSpec.EXACTLY
            )
        )

        setMeasuredDimension(
            View.resolveSize(sourceWidth, widthMeasureSpec),
            View.resolveSize(sourceHeight, heightMeasureSpec)
        )
    }

    override fun onLayout(
        changed: Boolean,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ) {
        // Lay out every layer at Clover's original dimensions.
        preview.layout(0, 0, sourceWidth, sourceHeight)

        // Align the LED geometry before scaling the complete phone.
        alignGlyphAroundCamera()

        val scale = minOf(
            width.toFloat() / sourceWidth,
            height.toFloat() / sourceHeight
        )

        preview.scaleX = scale
        preview.scaleY = scale
        preview.translationX = (width - sourceWidth * scale) / 2f
        preview.translationY = (height - sourceHeight * scale) / 2f
    }

    /**
     * Keep the corrected concentric geometry, with a slightly smaller
     * shared radius to restore the original visual spacing.
     */
    private fun alignGlyphAroundCamera() {
        // Circle center in bg_device_background.xml (120 x 254 viewport).
        val centerX = sourceWidth * (59.87f / 120f)
        val centerY = sourceHeight * (53.71f / 254f)

        // Uniform radial scaling around the camera center.
        // 1f = previous alignment, 0.94f = closer to the circle.
        val ringScale = 0.94f

        // A1: upper-left curved LED.
        preview.findViewById<ImageView>(R.id.preview_device_left_1)?.apply {
            rotation = 0f

            val curveCenterX = width * (70.82f / 37f)
            val curveCenterY = height * (64.78f / 45f)

            pivotX = curveCenterX
            pivotY = curveCenterY
            scaleX = ringScale
            scaleY = ringScale

            translationX = centerX - left - curveCenterX
            translationY = centerY - top - curveCenterY
        }

        // B1: right curved LED.
        preview.findViewById<ImageView>(R.id.preview_device_right)?.apply {
            rotation = 0f

            val curveCenterX = width * (-58.16f / 17f)
            val curveCenterY = height * (20.75f / 61f)

            pivotX = curveCenterX
            pivotY = curveCenterY
            scaleX = ringScale
            scaleY = ringScale

            translationX = centerX - left - curveCenterX
            translationY = centerY - top - curveCenterY
        }

        // A2: lower-left straight LED, aligned tangentially.
        preview.findViewById<ImageView>(R.id.preview_device_left_2)?.apply {
            scaleX = ringScale
            scaleY = ringScale

            pivotX = width * (10.59f / 21f)
            pivotY = height * (12.89f / 25f)
            rotation = -3.53f

            val alignedX = sourceWidth * (27.59f / 163f)
            val alignedY = sourceHeight * (118.70f / 343.99f)

            val targetX = centerX + (alignedX - centerX) * ringScale
            val targetY = centerY + (alignedY - centerY) * ringScale

            translationX = targetX - left - pivotX
            translationY = targetY - top - pivotY
        }
    }

    fun setGlyphColor(color: Int) {
        val glyphIds = intArrayOf(
            R.id.preview_device_left_1,
            R.id.preview_device_left_2,
            R.id.preview_device_right
        )

        glyphIds.forEach { id ->
            preview.findViewById<ImageView>(id)?.setColorFilter(color)
        }
    }

    fun setGlyphColors(upperLeft: Int, right: Int, lowerLeft: Int) {
        // Color only. Do not touch the validated view positions or transforms.
        preview.findViewById<ImageView>(R.id.preview_device_left_1)
            ?.setColorFilter(upperLeft)
        preview.findViewById<ImageView>(R.id.preview_device_right)
            ?.setColorFilter(right)
        preview.findViewById<ImageView>(R.id.preview_device_left_2)
            ?.setColorFilter(lowerLeft)
    }
}

/** Three independent UI brightness values, unrelated to hardware brightness. */
data class GlyphPreviewLevels(
    val upperLeft: Float,
    val right: Float,
    val lowerLeft: Float
)

@Composable
fun GlyphDevicePreview(
    enabled: Boolean,
    brightness: Float,
    modifier: Modifier = Modifier,
    previewHeight: Dp = 344.dp,
    levels: GlyphPreviewLevels? = null
) {
    val darkTheme = isSystemInDarkTheme()

    val lightIntensity by animateFloatAsState(
        targetValue = if (enabled) {
            0.25f + brightness.coerceIn(0f, 1f) * 0.75f
        } else {
            0f
        },
        animationSpec = tween(250),
        label = "Glyph brightness"
    )

    val inactiveColor = if (darkTheme) {
        Color(0xFF454548)
    } else {
        Color(0xFF929296)
    }

    val glyphColor = lerp(
        inactiveColor,
        Color.White,
        lightIntensity
    ).toArgb()

    fun tint(level: Float) = lerp(
        inactiveColor,
        Color.White,
        level.coerceIn(0f, 1f)
    ).toArgb()

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier.size(
                width = previewHeight * (163f / 343.99f),
                height = previewHeight
            ),
            factory = { context -> ScaledGlyphPreview(context) },
            update = { view ->
                if (levels == null) {
                    view.setGlyphColor(glyphColor)
                } else {
                    view.setGlyphColors(
                        tint(levels.upperLeft),
                        tint(levels.right),
                        tint(levels.lowerLeft)
                    )
                }
            }
        )
    }
}
