package app.kite.launcher.ui.fluid

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.max

/**
 * 0 → 1 as the home screen comes back after you leave an app (or unlock). Items read it to spring
 * back in, rippling out from the middle, instead of the home screen just cutting in.
 */
val LocalUnfurl = staticCompositionLocalOf<() -> Float> { { 1f } }

/**
 * True while something fully covers the home screen (the drawer or search all the way open). The home screen is
 * drawn at alpha 0 then, so live widgets (the buddy, system health) can stop animating and sampling: every
 * frame they asked for would be a whole frame spent on pixels nobody sees. Read inside derivedStateOf/draw.
 */
val LocalHomeHidden = staticCompositionLocalOf<() -> Boolean> { { false } }

/** Spring-driven grid position: an item glides to its new cell instead of teleporting. */
@Composable
fun rememberGlide(target: Offset, snap: Boolean): Animatable<Offset, AnimationVector2D> {
    val anim = remember { Animatable(target, Offset.VectorConverter) }
    LaunchedEffect(target, snap) {
        if (snap || anim.value == target) anim.snapTo(target)
        else anim.animateTo(target, spring(dampingRatio = 0.74f, stiffness = 420f))
    }
    return anim
}

fun Offset.round() = IntOffset(x.toInt(), y.toInt())

/**
 * The wallpaper, drawn by Kite. [pan] is 0 (first page) … 1 (last page); [zoom] ≥ 1 pushes it closer;
 * [blur] 0…1 fades in a pre-softened copy. All three are read at draw time, so swiping and dragging never
 * recompose, and nothing is re-uploaded or re-blurred per frame — only layer transforms change.
 */
@Composable
fun KiteWallpaper(image: app.kite.launcher.data.WallpaperStore.Image, pan: () -> Float, zoom: () -> Float, blur: () -> Float, modifier: Modifier = Modifier, tilt: () -> Offset = { Offset.Zero }) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val screenW = constraints.maxWidth.toFloat()
        val screenH = constraints.maxHeight.toFloat()
        val sharp = image.sharp
        // Cover the screen with 30% spare width for the pan.
        val scale = max(screenW * 1.3f / sharp.width, screenH / sharp.height)
        val drawW = sharp.width * scale
        val drawH = sharp.height * scale
        val spare = drawW - screenW
        val wDp = with(density) { drawW.toDp() }
        val hDp = with(density) { drawH.toDp() }
        val transform: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
            val p = pan().coerceIn(0f, 1f)
            val tl = tilt()
            // A little extra zoom gives the tilt room to move without showing an edge.
            val z = zoom() * (if (tl != Offset.Zero) 1.05f else 1f)
            translationX = -spare * p - tl.x * screenW * 0.025f
            translationY = (screenH - drawH) / 2f - tl.y * screenH * 0.02f
            transformOrigin = TransformOrigin(((spare * p) + screenW / 2f) / drawW, 0.5f)
            scaleX = z
            scaleY = z
        }
        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(wDp, hDp).graphicsLayer(transform)) {
            Canvas(Modifier.fillMaxSize()) {
                drawImage(sharp, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low)
            }
        }
        Box(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredSize(wDp, hDp)
                .graphicsLayer {
                    transform()
                    alpha = blur().coerceIn(0f, 1f)
                    // One bitmap: fade each draw, instead of painting a 1.3-screen-wide offscreen buffer every
                    // frame of every drawer, search, folder and menu animation (the GPU was the bottleneck).
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawImage(image.soft, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium)
            }
        }
    }
}
