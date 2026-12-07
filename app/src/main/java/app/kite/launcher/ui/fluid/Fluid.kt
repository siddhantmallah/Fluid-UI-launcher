package app.kite.launcher.ui.fluid

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** True when the "Fluid design" style is on. */
val LocalFluid = compositionLocalOf { false }

/** Liquid-glass effects that need RenderEffect (Android 12+). */
val gooSupported: Boolean get() = Build.VERSION.SDK_INT >= 31

/** Where the last long-pressed icon was (root coordinates), so the liquid menu can grow out of it. */
object LongPressAnchor {
    @Volatile var last: Rect? = null
}

/** Where the home screen was last long-pressed (root px) — the home menu pours out from there. */
object HomePressPoint {
    @Volatile var last: Offset? = null
}

/** Liquid Glass setting: when [on], glass surfaces get clearer and brighter-rimmed as [amount] (0..1) rises. */
data class GlassLook(val on: Boolean = false, val amount: Float = 0.6f) {
    /** How much of a surface's own fill to keep: 1 = as designed, lower = clearer glass. */
    val fillScale: Float get() = if (on) 1.25f - 0.9f * amount else 1f
    val rimScale: Float get() = if (on) 0.8f + 0.9f * amount else 1f
    /** Opacity multiplier for big panels (drawer, settings) in glass mode. */
    val panelScale: Float get() = if (on) 1f - 0.62f * amount else 1f
}

val LocalGlass = androidx.compose.runtime.staticCompositionLocalOf { GlassLook() }

/**
 * Frosted "liquid glass": a translucent fill that's brighter at the top, a soft specular highlight in the
 * top-left corner, and a bright-to-faint rim — the look of the glass pills in the reference design.
 */
fun Modifier.liquidGlass(
    shape: Shape,
    tint: Color = Color.White,
    fill: Float = 0.2f,
    rim: Float = 0.55f,
    lens: Boolean = true,
    shadow: Boolean = true,
): Modifier =
    composed {
        val glass = LocalGlass.current
        val backdrop = LocalGlassBackdrop.current
        if (lens && backdrop != null && lensSupported) {
            // Real glass: what's behind, bent at the edges, blurred and lit.
            lensGlass(shape, tint, fill, rim, glass, backdrop, shadow)
        } else {
            glassLayers(shape, tint, (fill * glass.fillScale).coerceIn(0f, 1f), (rim * glass.rimScale).coerceIn(0f, 1f), glass.on)
        }
    }

/**
 * Glass where the backdrop can't be seen (another window, older Android): a clear body with Apple's lighting —
 * a hairline rim that catches the light on the top-left and bottom-right edges, an inner glow along the bevel
 * and a soft sheen — instead of a milky fill.
 */
private fun Modifier.glassLayers(shape: Shape, tint: Color, fill: Float, rim: Float, bevel: Boolean): Modifier =
    this
        .clip(shape)
        .background(Brush.verticalGradient(listOf(tint.copy(alpha = (fill * 1.15f).coerceAtMost(1f)), tint.copy(alpha = fill * 0.7f))), shape)
        .drawWithCache {
            // Shapes and brushes built once per size; only the tilt-driven sheen moves per frame.
            val o = shape.createOutline(size, layoutDirection, this)
            val c = Offset(size.width / 2f, size.height / 2f)
            val rimBrush = Brush.sweepGradient(
                0f to Color.White.copy(alpha = 0.25f * rim),
                0.125f to Color.White.copy(alpha = 0.95f * rim),
                0.25f to Color.White.copy(alpha = 0.25f * rim),
                0.375f to Color.White.copy(alpha = 0.08f * rim),
                0.5f to Color.White.copy(alpha = 0.3f * rim),
                0.625f to Color.White.copy(alpha = 1f * rim),
                0.75f to Color.White.copy(alpha = 0.3f * rim),
                0.875f to Color.White.copy(alpha = 0.08f * rim),
                1f to Color.White.copy(alpha = 0.25f * rim),
                center = c,
            )
            val rimStroke = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx())
            val glowWide = androidx.compose.ui.graphics.drawscope.Stroke(6.dp.toPx())
            val glowThin = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx())
            val glow = Color.White.copy(alpha = 0.10f * rim)
            val sheen = listOf(Color.White.copy(alpha = 0.18f * rim), Color.Transparent)
            onDrawBehind {
                drawRect(
                    Brush.radialGradient(
                        sheen,
                        center = Offset(
                            size.width * (0.2f + 0.3f * FluidSensors.tilt.x),
                            size.height * (0.0f + 0.35f * FluidSensors.tilt.y),
                        ),
                        radius = size.maxDimension * 0.6f,
                    ),
                )
                // Inner glow: light gathering inside the rounded edge.
                if (bevel) {
                    drawOutline(o, glow, style = glowWide)
                    drawOutline(o, glow, style = glowThin)
                }
                // The rim: brightest where the edge faces the light, again on the far edge, faint on the sides.
                drawOutline(o, rimBrush, style = rimStroke)
            }
        }

private fun androidx.compose.ui.graphics.drawscope.DrawScope.outline(shape: Shape) = shape.createOutline(size, layoutDirection, this)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOutlineStroke(o: androidx.compose.ui.graphics.Outline, color: Color, width: Float) {
    drawOutline(o, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width))
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOutlineStroke(o: androidx.compose.ui.graphics.Outline, brush: Brush, width: Float) {
    drawOutline(o, brush, style = androidx.compose.ui.graphics.drawscope.Stroke(width))
}

/**
 * The "gooey" metaball effect: blur the shapes, then snap alpha back to hard edges. Shapes that come close
 * melt together with a liquid neck, and pull apart like drops. [alpha] is the final translucency.
 */
@RequiresApi(31)
fun gooEffect(blurPx: Float, alpha: Float = 1f): RenderEffect {
    val blur = android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.DECAL)
    val gain = 36f
    val threshold = ColorMatrix(
        floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, gain, -gain * 128f,
        ),
    )
    val sharp = android.graphics.RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(threshold), blur)
    if (alpha >= 1f) return sharp.asComposeRenderEffect()
    val fade = ColorMatrix().apply { setScale(1f, 1f, 1f, alpha) }
    return android.graphics.RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(fade), sharp).asComposeRenderEffect()
}

/**
 * A canvas that covers only [bounds] (px, in its parent's coordinates) but is drawn in the parent's coordinates,
 * for goo layers: their blur runs over every pixel of the layer, so a full-screen goo canvas paid for a full-screen
 * blur on each frame of a menu opening (on a 1440 × 3120 phone, that's what kept the GPU past its frame budget).
 * Keep [bounds] fixed for the whole animation (start ∪ end, plus room for the blur), so the layer isn't
 * reallocated each frame.
 */
@Composable
fun BoundedCanvas(bounds: Rect, layer: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit, draw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val l = kotlin.math.floor(bounds.left)
    val t = kotlin.math.floor(bounds.top)
    val w = with(density) { (kotlin.math.ceil(bounds.right) - l).coerceAtLeast(1f).toDp() }
    val h = with(density) { (kotlin.math.ceil(bounds.bottom) - t).coerceAtLeast(1f).toDp() }
    Canvas(
        Modifier
            .offset { androidx.compose.ui.unit.IntOffset(l.toInt(), t.toInt()) }
            .size(w, h)
            .graphicsLayer(layer),
    ) {
        translate(-l, -t) { draw() }
    }
}

/** Slowly drifting colour wash from the Material You palette — the warm blurred gradients in the reference. */
@Composable
fun AuroraBackdrop(modifier: Modifier = Modifier, strength: Float = 0.45f) {
    val cs = MaterialTheme.colorScheme
    val colors = remember(cs.primary, cs.tertiary, cs.secondaryContainer) {
        listOf(cs.primary, cs.tertiary, cs.primaryContainer, cs.secondaryContainer)
    }
    // Drifts for a few seconds after it appears, then holds still. A wash that never stops redraws the whole
    // full-screen panel every frame (≈50% of a CPU core and a warm phone with the drawer just sitting open).
    val drift = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        drift.animateTo(0.9f, tween(6_000, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    Canvas(modifier.fillMaxSize()) {
        val t = drift.value
        val w = size.width
        val h = size.height
        val blobs = listOf(
            Triple(Offset(w * (0.15f + 0.1f * cos(t)), h * (0.18f + 0.06f * sin(t * 1.3f))), w * 0.75f, colors[0]),
            Triple(Offset(w * (0.9f + 0.08f * sin(t * 0.8f)), h * (0.45f + 0.08f * cos(t))), w * 0.7f, colors[1]),
            Triple(Offset(w * (0.3f + 0.12f * sin(t * 1.1f)), h * (0.85f + 0.05f * cos(t * 0.7f))), w * 0.8f, colors[2]),
            Triple(Offset(w * (0.75f + 0.1f * cos(t * 1.4f)), h * (0.05f + 0.05f * sin(t))), w * 0.5f, colors[3]),
        )
        blobs.forEach { (center, radius, color) ->
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = strength), Color.Transparent), center, radius), radius, center)
        }
    }
}

/** Springy "arrive" for staggered items: fades and settles in after [index] × 55 ms. */
@Composable
fun FluidEnter(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val fluid = LocalFluid.current
    val progress = remember { Animatable(if (fluid) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (fluid) {
            kotlinx.coroutines.delay(index * 55L)
            progress.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 320f))
        }
    }
    Box(
        modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            val s = 0.7f + 0.3f * p
            scaleX = s
            scaleY = s
            translationY = (1f - p) * -14.dp.toPx()
        },
    ) { content() }
}
