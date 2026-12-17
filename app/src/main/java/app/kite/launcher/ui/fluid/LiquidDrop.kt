package app.kite.launcher.ui.fluid

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.max

/** Centre and radius of the front camera hole (or a point under the status bar on phones without one). */
data class CameraDrop(val center: Offset, val radius: Float)

@Composable
fun rememberCameraDrop(): CameraDrop {
    val view = LocalView.current
    val density = LocalDensity.current
    return remember(view) {
        val fallback = CameraDrop(Offset(view.width / 2f, with(density) { 20.dp.toPx() }), with(density) { 12.dp.toPx() })
        if (Build.VERSION.SDK_INT < 29) return@remember fallback
        val rect = runCatching { view.rootWindowInsets?.displayCutout?.boundingRectTop }.getOrNull()
        if (rect == null || rect.isEmpty) fallback
        else CameraDrop(Offset(rect.exactCenterX(), rect.exactCenterY() * 0.9f), max(rect.width(), rect.height()) * 0.42f)
    }
}

private const val DROP_SHRINK = 2f

private fun smooth(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/**
 * Search opening as a drop of liquid from the camera hole: a bead forms at the camera, stretches down on a
 * gooey neck, then spreads into the full panel — the opening move of the reference design.
 */
@RequiresApi(31)
@Composable
fun LiquidDrop(progress: () -> Float, color: Color, drop: CameraDrop, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val blur = with(density) { 16.dp.toPx() }
    val over = with(density) { 80.dp.toPx() }
    val corner = with(density) { 44.dp.toPx() }
    val goo = remember(blur, color.alpha) { gooEffect(blur / DROP_SHRINK, color.alpha) }
    // The goo blurs every pixel of its layer, and this one ends up covering the screen: it's drawn at half size and
    // scaled back up, a quarter of the pixels for an edge that's blurred and re-sharpened anyway.
    Canvas(
        modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(
                    androidx.compose.ui.unit.Constraints.fixed(
                        kotlin.math.ceil(constraints.maxWidth / DROP_SHRINK).toInt(),
                        kotlin.math.ceil(constraints.maxHeight / DROP_SHRINK).toInt(),
                    ),
                )
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.placeWithLayer(0, 0) {
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                        scaleX = DROP_SHRINK
                        scaleY = DROP_SHRINK
                    }
                }
            }
            .graphicsLayer { renderEffect = goo },
    ) {
        scale(1f / DROP_SHRINK, pivot = Offset.Zero) {
        val p = progress().coerceIn(0f, 1f)
        val w = size.width * DROP_SHRINK
        val h = size.height * DROP_SHRINK
        val solid = color.copy(alpha = 1f)
        val r = drop.radius
        val c = drop.center
        // The bead at the camera, which the panel stays attached to until it has spread out.
        drawCircle(solid, radius = r * (1.2f + 0.6f * smooth(0f, 0.25f, p)) * (1f - smooth(0.85f, 1f, p)), center = c)
        val width = lerp(r * 2.4f, w + over * 2, smooth(0.18f, 0.8f, p))
        val top = lerp(c.y + r * 1.6f, -over, smooth(0.4f, 1f, p))
        val bottom = lerp(c.y + r * 2.2f, h + over, smooth(0.05f, 0.75f, p))
        val left = c.x - width / 2
        drawRoundRect(
            solid,
            topLeft = Offset(left, top),
            size = Size(width, (bottom - top).coerceAtLeast(1f)),
            cornerRadius = CornerRadius(lerp(width / 2, corner, smooth(0.2f, 0.7f, p))),
        )
        }
    }
}
