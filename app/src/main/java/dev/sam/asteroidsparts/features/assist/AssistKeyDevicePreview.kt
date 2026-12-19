package dev.sam.asteroidsparts.features.assist

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.features.actions.ActionSpec
import kotlin.math.atan2
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val ART_WIDTH = 340f
private const val ART_HEIGHT = 200f

// Side profile traced in the units of the supplied 708 x 36 blueprint.
// The 36:708 aspect ratio approximates the specified 8.35:163.52 mm frame.
// Button and camera dimensions are estimates from the drawing, not CAD dimensions.
private const val RAIL_HEIGHT = 708f
private const val RAIL_WIDTH = 36f
private const val POWER_TOP = 270f
private const val POWER_BOTTOM = 336f
private const val ASSIST_TOP = 357f
private const val ASSIST_BOTTOM = 401f

private data class RailGeometry(val left: Float, val top: Float, val unit: Float) {
    fun point(x: Float, y: Float) = Offset(left + x * unit, top + y * unit)
    fun rect(l: Float, t: Float, r: Float, b: Float) = Rect(point(l, t), point(r, b))
    val frame get() = rect(0f, 0f, RAIL_WIDTH, RAIL_HEIGHT)
    val power get() = rect(12f, POWER_TOP, 24f, POWER_BOTTOM)
    val assist get() = rect(10f, ASSIST_TOP, 26f, ASSIST_BOTTOM)
}

private data class AssistArtPalette(
    val backdrop: Color,
    val decorative: Color,
    val connector: Color,
    val shadow: Color,
    val rail: Color,
    val edge: Color,
    val outline: Color,
    val power: Color,
    val screen: Color,
    val screenWave: Color,
    val screenWaveDeep: Color,
    val lens: Color,
    val lensEdge: Color,
    val key: Color,
    val keyInk: Color,
    val accent: Color,
    val ripple: Color,
    val iconSurface: Color,
    val iconInk: Color
)

private val overviewZoomRail = RailGeometry(220f, -170f, .78f)
private val gestureRail = RailGeometry(216f, -52f, .55f)

/** Where the Assist Key is drawn, so a touch target can follow it at any size. Canvas art is never mirrored. */
internal object AssistKeyArt {
    const val ASPECT_RATIO = ART_WIDTH / ART_HEIGHT
    /** Outer ring around the key, as a fraction of the width. */
    const val KEY_RING = 60f / ART_WIDTH
    /** Key center in the gesture artwork, as fractions of its width and height. */
    val keyCenter = gestureRail.assist.center.let { Offset(it.x / ART_WIDTH, it.y / ART_HEIGHT) }
}

/** Press and ripple of one illustrated key. */
@Stable
internal class AssistPressMotion {
    val press = Animatable(0f)
    val ripple = Animatable(0f)

    suspend fun reset() {
        press.snapTo(0f)
        ripple.snapTo(0f)
    }

    suspend fun play(gesture: AssistGesture) {
        val longPress = gesture == AssistGesture.LONG
        repeat(if (gesture == AssistGesture.DOUBLE) 2 else 1) { index ->
            ripple.snapTo(0f)
            coroutineScope {
                launch {
                    press.animateTo(1f, tween(95, easing = FastOutSlowInEasing))
                    delay(if (longPress) 620L else 45L)
                    press.animateTo(0f, tween(130, easing = FastOutSlowInEasing))
                }
                launch {
                    ripple.animateTo(1f, tween(if (longPress) 850 else 270, easing = FastOutSlowInEasing))
                }
            }
            if (gesture == AssistGesture.DOUBLE && index == 0) delay(65)
        }
        ripple.snapTo(0f)
    }
}

/** False when the system animation scale is off. */
@Composable
internal fun rememberMotionEnabled(): Boolean =
    rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f

@Composable
internal fun assistActionPainter(action: ActionSpec, appIcon: Bitmap?): Painter = when (action) {
    ActionSpec.None -> painterResource(noAssistAction.icon)
    is ActionSpec.Function -> painterResource(action.function.display().icon)
    is ActionSpec.LaunchApp -> if (appIcon != null) {
        remember(appIcon) { BitmapPainter(appIcon.asImageBitmap(), filterQuality = FilterQuality.Medium) }
    } else painterResource(R.drawable.ic_assist_apps)
}

/** Neutral hardware overview when action == null; gesture tutorial otherwise.
 * The existing call sites remain compatible. All artwork is scalable Canvas geometry.
 */
@Composable
internal fun AssistKeyDevicePreview(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    gesture: AssistGesture = AssistGesture.SINGLE,
    action: ActionSpec? = null,
    actionLabel: String? = null,
    appIcon: Bitmap? = null,
) {
    val overview = action == null
    val motionEnabled = rememberMotionEnabled()
    val motion = remember { AssistPressMotion() }
    var replay by remember { mutableIntStateOf(0) }

    // No action animation on the overview. Each detail page demonstrates its gesture.
    LaunchedEffect(enabled, overview, gesture, action, replay, motionEnabled) {
        motion.reset()
        if (overview || !enabled || !motionEnabled) return@LaunchedEffect
        delay(180)
        motion.play(gesture)
    }
    val replayModifier = if (!overview && enabled && motionEnabled) {
        Modifier.clickable(role = Role.Button, onClickLabel = "Replay Assist Key gesture") { replay++ }
    } else Modifier

    AssistKeyArtwork(
        enabled = enabled,
        description = if (overview) {
            "Phone right edge. Magnified Assist Key below the power button."
        } else {
            "Assist Key gesture preview: ${gesture.label}, ${actionLabel.orEmpty()}."
        },
        modifier = modifier,
        interaction = replayModifier,
        icon = action?.let { assistActionPainter(it, appIcon) },
        fullColorIcon = action is ActionSpec.LaunchApp && appIcon != null,
        press = { motion.press.value },
        ripple = { motion.ripple.value },
    )
}

/**
 * The drawing alone, for callers that own its state. The overview is drawn when [icon] is null.
 * [press], [ripple] and [highlight] run from 0 to 1 and are read only while drawing.
 * [highlight] is an expanding ring around the magnified key in the overview.
 */
@Composable
internal fun AssistKeyArtwork(
    enabled: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    interaction: Modifier = Modifier,
    icon: Painter? = null,
    fullColorIcon: Boolean = false,
    press: () -> Float = { 0f },
    ripple: () -> Float = { 0f },
    highlight: () -> Float = { 0f },
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val overview = icon == null

    // Keep the illustration's pastel hardware and accent tones in both themes.
    // Only the canvas and its supporting layers adapt to the surrounding page.
    val art = if (dark) dynamicLightColorScheme(context) else colors
    val backdrop = if (dark) {
        // A lighter slate canvas, distinct from the dark Settings page.
        lerp(colors.surfaceContainer, art.primaryContainer, .28f)
    } else {
        // A visible periwinkle tint without competing with the magnifier.
        lerp(art.surface, art.primaryContainer, .36f)
    }
    val palette = AssistArtPalette(
        backdrop = backdrop,
        decorative = lerp(art.surfaceContainer, art.tertiaryContainer, .72f),
        connector = if (dark) lerp(backdrop, art.primaryContainer, .43f)
            else lerp(backdrop, art.primary, .27f),
        shadow = if (dark) art.onSurface.copy(alpha = .42f)
            else art.onSurfaceVariant.copy(alpha = .24f),
        rail = lerp(art.outline, art.surfaceVariant, .15f),
        edge = art.outlineVariant,
        outline = art.onSurfaceVariant,
        power = lerp(art.outline, art.surfaceVariant, .42f),
        screen = lerp(art.surfaceBright, art.primaryContainer, .27f),
        screenWave = art.primaryContainer,
        screenWaveDeep = lerp(art.primaryContainer, art.primary, .30f),
        lens = if (dark) lerp(art.surfaceContainer, art.primaryContainer, .62f)
            else lerp(art.surfaceContainer, art.primaryContainer, .94f),
        lensEdge = art.surfaceBright,
        key = if (enabled) lerp(art.primaryContainer, art.primary, .32f) else art.surfaceVariant,
        keyInk = if (enabled) art.primary else art.onSurfaceVariant,
        // Overview rays sit inside the light lens; detail rays sit on the canvas.
        accent = if (enabled) {
            if (dark && !overview) colors.primary else art.primary
        } else art.outline,
        ripple = if (dark) colors.primary else art.primary,
        iconSurface = art.tertiaryContainer,
        iconInk = art.onTertiaryContainer
    )

    Canvas(
        modifier.fillMaxWidth().aspectRatio(ART_WIDTH / ART_HEIGHT)
            .clip(RoundedCornerShape(24.dp))
            .then(interaction)
            .semantics { contentDescription = description }
    ) {
        val artScale = size.width / ART_WIDTH
        scale(artScale, artScale, pivot = Offset.Zero) {
            drawRect(palette.backdrop, Offset.Zero, Size(ART_WIDTH, ART_HEIGHT))
            if (overview) {
                drawOverviewArtwork(palette, enabled, highlight())
            } else {
                drawGestureArtwork(palette, enabled, icon, fullColorIcon, press(), ripple())
            }
        }
    }
}

private fun DrawScope.drawOverviewArtwork(p: AssistArtPalette, enabled: Boolean, highlight: Float) {
    // Soft organic shapes, drawn behind the hardware rather than over it.
    drawPath(Path().apply {
        moveTo(0f, 165f); cubicTo(26f, 119f, 67f, 105f, 95f, 112f)
        cubicTo(105f, 145f, 71f, 171f, 73f, 200f); lineTo(0f, 200f); close()
    }, p.decorative.copy(alpha = .72f))
    drawPath(Path().apply {
        moveTo(306f, 0f); cubicTo(255f, 24f, 230f, 62f, 217f, 104f)
        cubicTo(207f, 145f, 199f, 174f, 184f, 200f)
        lineTo(340f, 200f); lineTo(340f, 0f); close()
    }, p.decorative)

    // Straight side-face boundaries are sampled from the same outline as
    // the phone artwork. Extend the edges to the virtual top/bottom so the
    // physical button positions remain proportional to the full frame.
    val rail = ProjectedAssistRail(
        overviewPhonePoint(245.745f, 34f), overviewPhonePoint(185.247f, 454f),
        overviewPhonePoint(264.934f, 34f), overviewPhonePoint(205.926f, 454f)
    )
    val source = rail.centerAt((ASSIST_TOP + ASSIST_BOTTOM) / 2f)
    val lensCenter = Offset(244f, 100f)
    val lensRadius = 70f

    // Connector widens toward the magnified detail, behind the phone and lens.
    drawPath(Path().apply {
        moveTo(source.x, source.y - 5f)
        lineTo(lensCenter.x - 48f, lensCenter.y - 50f)
        lineTo(lensCenter.x - 48f, lensCenter.y + 50f)
        lineTo(source.x, source.y + 5f); close()
    }, p.connector)
    drawOval(p.shadow, Offset(33f, 181f), Size(128f, 12f))

    drawOverviewPhone(p)
    drawProjectedKey(rail, POWER_TOP, POWER_BOTTOM, 12f, p.power, p.outline)
    drawProjectedKey(rail, ASSIST_TOP, ASSIST_BOTTOM, 16f, p.key, p.keyInk)
    drawCircle(p.lensEdge, 14f, source, style = Stroke(2.4f))

    // Magnification is clipped to a real circle, with the hardware still separate.
    drawCircle(p.lensEdge, lensRadius + 2.6f, lensCenter)
    val lensPath = Path().apply { addOval(Rect(lensCenter - Offset(lensRadius, lensRadius), Size(lensRadius * 2f, lensRadius * 2f))) }
    clipPath(lensPath) {
        drawCircle(p.lens, lensRadius, lensCenter)
        val zoomRail = overviewZoomRail
        drawRail(zoomRail, p, includeCamera = false)
        drawPill(zoomRail.power, p.power, p.outline, 1.4f)
        drawPill(zoomRail.assist, p.key, p.keyInk, 1.4f)
        if (highlight > 0f && highlight < 1f) {
            drawCircle(p.outline.copy(alpha = .8f * (1f - highlight)),
                21f + 17f * highlight, zoomRail.assist.center, style = Stroke(2.6f))
        }
        if (enabled) {
            val c = zoomRail.assist.center
            // Neutral emphasis rays, not a particular gesture or assigned action.
            drawLine(p.accent, c + Offset(25f, -11f), c + Offset(34f, -17f), 4f, StrokeCap.Round)
            drawLine(p.accent, c + Offset(29f, 0f), c + Offset(41f, 0f), 4f, StrokeCap.Round)
            drawLine(p.accent, c + Offset(25f, 11f), c + Offset(34f, 17f), 4f, StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawGestureArtwork(
    p: AssistArtPalette,
    enabled: Boolean,
    icon: Painter,
    fullColorIcon: Boolean,
    press: Float,
    ripple: Float,
) {
    drawPath(Path().apply {
        moveTo(305f, 0f); cubicTo(223f, 23f, 146f, 111f, 144f, 200f)
        lineTo(340f, 200f); lineTo(340f, 0f); close()
    }, p.decorative)

    val rail = gestureRail
    val key = rail.assist
    val center = key.center
    if (enabled) {
        // A single source of truth for all three rings, including during key depression.
        drawCircle(p.ripple.copy(alpha = .14f), 30f, center)
        drawCircle(p.ripple.copy(alpha = .20f), 20f, center)
        if (ripple > 0f && ripple < 1f) {
            drawCircle(p.ripple.copy(alpha = .28f * (1f - ripple)),
                22f + 20f * ripple, center, style = Stroke(3f))
        }
    }
    drawRail(rail, p, includeCamera = true)
    drawPill(rail.power, p.power, p.outline, .9f)
    // In a true side-on view a press appears as a slight inset, not lateral drift.
    val inset = if (enabled) press.coerceIn(0f, 1f) else 0f
    val pressedBounds = Rect(key.left + inset * .6f, key.top + inset * .7f,
        key.right - inset * .6f, key.bottom - inset * .7f)
    drawPill(pressedBounds, lerp(p.key, p.keyInk, inset * .22f), p.keyInk, .9f)

    val iconCenter = Offset(96f, 103f)
    scale(1f + inset * .06f, 1f + inset * .06f, pivot = iconCenter) {
        drawRoundRect(p.iconSurface, iconCenter - Offset(39f, 39f), Size(78f, 78f), CornerRadius(23f))
        // VectorPainter caches at its draw size. Cancel only the artwork scale for the
        // icon and rasterize in display pixels, keeping the chip and press transform intact.
        val pixelsPerUnit = size.width / ART_WIDTH
        val side = (if (fullColorIcon) 48f else 44f) * pixelsPerUnit
        val intrinsic = icon.intrinsicSize
        val fitted = intrinsic * (side / intrinsic.maxDimension)
        translate(iconCenter.x, iconCenter.y) {
            scale(1f / pixelsPerUnit, pivot = Offset.Zero) {
                translate(-fitted.width / 2f, -fitted.height / 2f) {
                    with(icon) {
                        draw(
                            size = fitted,
                            alpha = if (enabled) 1f else .6f,
                            colorFilter = if (fullColorIcon) null else ColorFilter.tint(p.iconInk),
                        )
                    }
                }
            }
        }
    }
    if (enabled) {
        val rayAlpha = .65f + .35f * inset
        val ink = p.accent.copy(alpha = rayAlpha)
        drawLine(ink, Offset(130f, 57f), Offset(134f, 47f), 3.5f, StrokeCap.Round)
        drawLine(ink, Offset(140f, 64f), Offset(148f, 57f), 3.5f, StrokeCap.Round)
        drawLine(ink, Offset(145f, 73f), Offset(155f, 72f), 3.5f, StrokeCap.Round)
    }
}

private fun DrawScope.drawRail(g: RailGeometry, p: AssistArtPalette, includeCamera: Boolean) {
    if (includeCamera) {
        // Camera visor and thin lens rim, projected from the supplied profile.
        drawPath(Path().apply {
            val a = g.point(36f, 105f); moveTo(a.x, a.y)
            for (v in listOf(g.point(39f, 105f), g.point(48f, 129f), g.point(48f, 191f),
                g.point(39f, 215f), g.point(36f, 215f))) lineTo(v.x, v.y)
            close()
        }, p.outline)
        val rim = g.rect(48f, 129f, 50f, 191f)
        drawRoundRect(p.edge, rim.topLeft, rim.size, CornerRadius(g.unit))
    }
    drawRoundRect(p.rail, g.frame.topLeft, g.frame.size, CornerRadius(3.5f * g.unit))
    drawRoundRect(p.outline, g.frame.topLeft, g.frame.size, CornerRadius(3.5f * g.unit), style = Stroke(.8f))
}

private fun DrawScope.drawPill(bounds: Rect, fill: Color, border: Color, stroke: Float) {
    val radius = CornerRadius(bounds.width / 2f)
    drawRoundRect(fill, bounds.topLeft, bounds.size, radius)
    drawRoundRect(border, bounds.topLeft, bounds.size, radius, style = Stroke(stroke))
}

/** The midpoint between the two visible edges is the rail centreline. */
private data class ProjectedAssistRail(
    val frontTop: Offset,
    val frontBottom: Offset,
    val backTop: Offset,
    val backBottom: Offset
) {
    private fun along(top: Offset, bottom: Offset, y: Float): Offset =
        top + (bottom - top) * (y / RAIL_HEIGHT)

    fun centerAt(y: Float): Offset =
        (along(frontTop, frontBottom, y) + along(backTop, backBottom, y)) * .5f

    fun widthAt(y: Float): Float {
        val axis = centerAt(RAIL_HEIGHT) - centerAt(0f)
        val across = along(backTop, backBottom, y) - along(frontTop, frontBottom, y)
        // Project the rail's width onto the perpendicular to its long axis.
        return kotlin.math.abs(across.x * axis.y - across.y * axis.x) / axis.getDistance()
    }
}

private fun DrawScope.drawProjectedKey(
    rail: ProjectedAssistRail, top: Float, bottom: Float, physicalWidth: Float,
    fill: Color, border: Color
) {
    val middle = (top + bottom) / 2f
    val center = rail.centerAt(middle)
    val axis = rail.centerAt(bottom) - rail.centerAt(top)
    val height = axis.getDistance()
    val width = rail.widthAt(middle) * physicalWidth / RAIL_WIDTH
    val angle = Math.toDegrees(atan2(-axis.x, axis.y).toDouble()).toFloat()
    rotate(angle, center) {
        drawPill(Rect(center - Offset(width / 2f, height / 2f), Size(width, height)),
            fill, border, .45f)
    }
}

// Reference-space artwork uses one uniform transform. The front glass,
// continuous side frame and camera are drawn from a common silhouette.
private const val OVERVIEW_PHONE_SCALE = .42f
private const val OVERVIEW_PHONE_X = 27f
private fun overviewPhonePoint(x: Float, y: Float) =
    Offset(OVERVIEW_PHONE_X + x * OVERVIEW_PHONE_SCALE, y * OVERVIEW_PHONE_SCALE)

private fun DrawScope.drawOverviewPhone(p: AssistArtPalette) {
    translate(left = OVERVIEW_PHONE_X, top = 0f) {
        scale(OVERVIEW_PHONE_SCALE, OVERVIEW_PHONE_SCALE, pivot = Offset.Zero) {
            // Rounded three-quarter silhouette, with a continuous right rail.
            // The straight rail boundaries below are also used for the keys.
            val outer = Path().apply {
                moveTo(100f, 55f)
                lineTo(220f, 35f)
                cubicTo(240f, 31f, 264f, 41f, 261f, 62f)
                lineTo(210f, 425f)
                cubicTo(207f, 445f, 196f, 456f, 176f, 454f)
                lineTo(44f, 441f)
                cubicTo(25f, 440f, 19f, 425f, 23f, 406f)
                lineTo(76f, 83f)
                cubicTo(79f, 67f, 87f, 58f, 100f, 55f)
                close()
            }
            drawPath(outer, p.rail)

            // A narrow, restrained highlight follows the rear edge. It is
            // clipped to the silhouette, so it never creates a second slab.
            clipPath(outer) {
                drawPath(Path().apply {
                    moveTo(232f, 35f)
                    cubicTo(249f, 35f, 263f, 46f, 261f, 62f)
                    lineTo(210f, 425f)
                    cubicTo(207f, 445f, 196f, 454f, 183f, 454f)
                }, lerp(p.rail, p.edge, .50f), style = Stroke(2.2f, cap = StrokeCap.Round))
                // A softly darker lower rail gives the curved end some depth.
                drawPath(Path().apply {
                    moveTo(190f, 421f)
                    lineTo(210f, 425f)
                    cubicTo(207f, 445f, 196f, 456f, 176f, 454f)
                    lineTo(152f, 451f)
                    cubicTo(176f, 449f, 187f, 439f, 190f, 421f)
                    close()
                }, lerp(p.rail, p.outline, .24f))
            }

            // The bezel and screen use corresponding smooth contours, so
            // the corner radii and visible bezel stay consistent.
            val front = Path().apply {
                moveTo(100f, 55f)
                lineTo(220f, 35f)
                cubicTo(235f, 32f, 245f, 43f, 242f, 60f)
                lineTo(190f, 421f)
                cubicTo(187f, 440f, 177f, 452f, 157f, 450f)
                lineTo(44f, 441f)
                cubicTo(25f, 440f, 19f, 425f, 23f, 406f)
                lineTo(76f, 83f)
                cubicTo(79f, 67f, 87f, 58f, 100f, 55f)
                close()
            }
            drawPath(front, p.outline)
            val glass = Path().apply {
                moveTo(102f, 64f)
                lineTo(220f, 44f)
                cubicTo(230f, 42f, 237f, 50f, 234f, 61f)
                lineTo(182f, 420f)
                cubicTo(180f, 434f, 172f, 442f, 158f, 441f)
                lineTo(45f, 432f)
                cubicTo(34f, 431f, 28f, 421f, 31f, 407f)
                lineTo(84f, 85f)
                cubicTo(86f, 74f, 93f, 66f, 102f, 64f)
                close()
            }
            clipPath(glass) {
                drawRect(p.screen, Offset(20f, 30f), Size(230f, 430f))
                drawPath(Path().apply {
                    moveTo(45f, 221f)
                    cubicTo(86f, 220f, 110f, 160f, 158f, 149f)
                    cubicTo(188f, 141f, 217f, 150f, 235f, 173f)
                    lineTo(195f, 455f); lineTo(20f, 455f); close()
                }, p.screenWave)
                drawPath(Path().apply {
                    moveTo(29f, 366f)
                    cubicTo(72f, 315f, 108f, 307f, 139f, 345f)
                    cubicTo(159f, 371f, 174f, 386f, 195f, 383f)
                    lineTo(195f, 455f); lineTo(20f, 455f); close()
                }, p.screenWaveDeep)
                // Subtle inner glass edge, matching the flat tutorial style.
                drawPath(glass, p.edge.copy(alpha = .30f), style = Stroke(1.4f))
            }
            // Punch-hole camera follows the projected screen centreline.
            drawOval(p.outline, Offset(156f, 62f), Size(11f, 12f))

        }
    }
}
