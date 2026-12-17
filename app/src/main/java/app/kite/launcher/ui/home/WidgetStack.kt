package app.kite.launcher.ui.home

import android.content.Context
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.kite.launcher.data.HomeEditor
import app.kite.launcher.data.HomeItem
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.StackChild
import app.kite.launcher.kite
import app.kite.launcher.ui.widgets.builtinLabel
import app.kite.launcher.widgets.widgetCornerRadius
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlin.math.abs

/** What a widget on the home screen is called ("Clock", "Gmail", "Clock stack"). */
fun homeWidgetLabel(context: Context, item: HomeItem): String = when (item.type) {
    ItemType.Stack -> item.stackChildren.getOrNull(item.stackIndex)?.let { "${stackChildLabel(context, it)} stack" } ?: "stack"
    else -> item.asStackChildren.firstOrNull()?.let { stackChildLabel(context, it) } ?: "widget"
}

fun stackChildLabel(context: Context, child: StackChild): String =
    if (child.type == ItemType.Widget) {
        context.kite.widgets.info(child.widgetId)?.loadLabel(context.packageManager) ?: "Widget"
    } else {
        builtinLabel(child.type)
    }

/**
 * Several widgets sharing one footprint: swipe up or down inside it to flip between them. The one you
 * land on is remembered; page dots show on the side while you swipe (and while it's being edited).
 */
@Composable
fun WidgetStack(item: HomeItem, editing: Boolean, content: @Composable (StackChild) -> Unit) {
    val context = LocalContext.current
    val children = item.stackChildren
    if (children.isEmpty()) return
    val count by rememberUpdatedState(children.size)
    val pager = rememberPagerState(initialPage = item.stackIndex) { count }
    val current by rememberUpdatedState(item)

    // Remember the page you settle on (after a beat, so flicking through doesn't write every page).
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collectLatest { page ->
            delay(350)
            if (page != current.stackIndex && page in current.stackChildren.indices) HomeEditor.setStackIndex(context.kite, current.id, page)
        }
    }
    // Shown index changed from outside (a widget was just added on top): glide to it.
    LaunchedEffect(item.stackIndex, children.size) {
        if (!pager.isScrollInProgress && pager.settledPage != item.stackIndex) pager.animateScrollToPage(item.stackIndex)
    }

    // Dots appear while swiping and fade a moment after.
    var awake by remember { mutableStateOf(false) }
    LaunchedEffect(pager.isScrollInProgress, editing) {
        if (pager.isScrollInProgress || editing) awake = true
        else {
            delay(1100)
            awake = false
        }
    }
    // At rest they stay faintly visible, so a stack can be told apart from a single widget.
    val dots = animateFloatAsState(if (awake) 1f else 0.4f, spring(stiffness = 300f), label = "stackDots")
    // While editing, the frame's right handle sits on the edge: the dots move in, clear of it.
    val dotsEnd by animateDpAsState(if (editing) 22.dp else 8.dp, label = "stackDotsEnd")

    // The stack is masked to the widgets' own rounded shape (they sit 4 dp in from the cell edges), so a widget
    // sliding in or out never shows the pager's hard, square edge.
    val density = LocalDensity.current
    val mask = remember(density) { InsetRoundedShape(with(density) { 4.dp.toPx() }, widgetCornerRadius(context)) }
    Box(Modifier.fillMaxSize()) {
        VerticalPager(
            state = pager,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    clip = true
                    shape = mask
                },
            // A short swipe is enough: the default wants half the widget's height, which felt stuck.
            flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = spring(stiffness = 600f), snapPositionalThreshold = 0.18f),
            // The neighbours stay composed, so a flip doesn't stall on its first frame attaching the next widget.
            beyondViewportPageCount = 1,
        ) { page ->
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // The widget leaving shrinks back a little and fades, like cards in a deck.
                        val off = abs(pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                        val s = 1f - 0.08f * off
                        scaleX = s
                        scaleY = s
                        alpha = 1f - 0.55f * off
                    },
            ) {
                // Keyed by the widget, not the page: taking one out (or moving it) otherwise left its old picture here.
                children.getOrNull(page)?.let { key(it) { content(it) } }
            }
        }
        StackDots({ pager.currentPage + pager.currentPageOffsetFraction }, children.size, { dots.value }, Modifier.align(Alignment.CenterEnd).padding(end = dotsEnd))
    }
}

/** A rounded rectangle [inset] px in from the bounds on every side. */
private class InsetRoundedShape(private val inset: Float, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = (size.width - inset * 2).coerceAtLeast(0f)
        val h = (size.height - inset * 2).coerceAtLeast(0f)
        val r = minOf(radius, w / 2f, h / 2f)
        return Outline.Rounded(RoundRect(Rect(inset, inset, inset + w, inset + h), CornerRadius(r)))
    }
}

/** A short column of dots; the current one is a longer pill that slides with the swipe. */
@Composable
private fun StackDots(position: () -> Float, count: Int, alpha: () -> Float, modifier: Modifier) {
    val color = Color.White
    Canvas(
        modifier
            .padding(top = 10.dp, bottom = 10.dp)
            .width(8.dp)
            .heightIn(max = (10 * count + 8).dp)
            .fillMaxHeight()
            .graphicsLayer { this.alpha = alpha() },
    ) {
        val dot = 5.dp.toPx()
        // Many widgets in a short stack: the dots close up so they all fit.
        val gap = if (count > 1) minOf(10.dp.toPx(), (size.height - dot * 2) / (count - 1)).coerceAtLeast(dot * 0.9f) else 0f
        val x = size.width / 2
        val top = (size.height - gap * (count - 1)) / 2
        for (i in 0 until count) drawCircle(color.copy(alpha = 0.45f), dot / 2, Offset(x, top + gap * i))
        val p = position().coerceIn(0f, (count - 1).toFloat())
        val frac = p - kotlin.math.floor(p)
        val stretch = 1f + 1.2f * (1f - abs(frac - 0.5f) * 2f).coerceIn(0f, 1f)
        val h = dot * 1.4f * stretch
        val w = dot * 1.2f
        drawRoundRect(
            Color.Black.copy(alpha = 0.25f),
            topLeft = Offset(x - w / 2 - 1f, top + gap * p - h / 2 - 1f),
            size = Size(w + 2f, h + 2f),
            cornerRadius = CornerRadius(w),
        )
        drawRoundRect(color, topLeft = Offset(x - w / 2, top + gap * p - h / 2), size = Size(w, h), cornerRadius = CornerRadius(w))
    }
}
