package app.kite.launcher.ui.home

import android.appwidget.AppWidgetProviderInfo
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.kite.launcher.data.HomeItem
import app.kite.launcher.data.HomeLayout
import app.kite.launcher.data.HomeEditor
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.Spot
import app.kite.launcher.data.StackChild
import app.kite.launcher.data.isWidgetLike
import app.kite.launcher.kite
import app.kite.launcher.system.SystemActions
import app.kite.launcher.ui.widgets.WidgetBinder
import app.kite.launcher.ui.widgets.builtinLabel
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Layers
import kotlinx.coroutines.launch
import app.kite.launcher.ui.fluid.liquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** A widget you picked, waiting for you to choose where it goes. */
data class WidgetPlacementRequest(
    val label: String,
    val w: Int,
    val h: Int,
    val info: AppWidgetProviderInfo? = null,
    val builtin: app.kite.launcher.data.ItemType? = null,
)

/**
 * Pick-a-spot mode: the widget floats over the home screen as a frame you drag anywhere (swipe the
 * home screen to change page). The frame snaps to the grid, turns red where it won't fit, and
 * "Add here" drops it in exactly that spot.
 */
@Composable
fun WidgetPlacement(
    request: WidgetPlacementRequest,
    geometry: HomeGeometry,
    items: List<HomeItem>,
    onPlace: (Spot) -> Unit,
    onCancel: () -> Unit,
    onShowPage: (Int) -> Unit = {},
) {
    BackHandler(onBack = onCancel)
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val cols = geometry.cols
    val rows = geometry.rows
    val w = request.w.coerceIn(1, cols)
    val h = request.h.coerceIn(1, rows)
    val page = geometry.currentPage
    val layout = remember(items) { HomeLayout(items) }

    // Start on the first free spot of the page you're looking at.
    var cell by remember(request) {
        mutableStateOf(layout.firstSpot(w, h, cols, rows, page)?.let { it.first to it.second } ?: (0 to 0))
    }
    // No room on this page? Go to the first page that has room (the spare page at worst).
    LaunchedEffect(request) {
        if (layout.firstSpot(w, h, cols, rows, page) == null) {
            layout.firstSpotAnyPage(w, h, cols, rows)?.let { if (it.page != page) onShowPage(it.page) }
        }
    }
    // On a new page, move the frame to a free spot there if it doesn't fit where it is.
    LaunchedEffect(request, page) {
        if (!layout.fits(cell.first, cell.second, w, h, cols, rows, page = page)) {
            layout.firstSpot(w, h, cols, rows, page)?.let { cell = it.first to it.second }
        }
    }
    var dragOffset by remember(request) { mutableStateOf<Offset?>(null) }
    val fits = layout.fits(cell.first, cell.second, w, h, cols, rows, page = page)
    // The pet is called Buddy now (older callers may still pass its old name).
    val label = if (request.builtin == ItemType.Pet) builtinLabel(ItemType.Pet) else request.label

    // Widgets on this page it could join as a stack instead of taking new room (same size first: those are the ones
    // the suggestion names). Joining a stack of another size shows the widget at the stack's size.
    val stackable = remember(items, page, w, h) {
        items.filter { it.page == page && it.type.isWidgetLike }.sortedBy { if (it.w == w && it.h == h) 0 else 1 }
    }
    // Held with its middle over one (and not fitting there on its own), the frame offers to stack there.
    val stackHere = if (fits) null else {
        val cx = cell.first + w / 2f
        val cy = cell.second + h / 2f
        stackable.firstOrNull { cx > it.x && cx < it.x + it.w && cy > it.y && cy < it.y + it.h }
    }
    var hintDismissed by remember(request) { mutableStateOf(false) }
    fun stackWith(target: HomeItem) {
        val kite = context.kite
        val builtin = request.builtin
        val info = request.info
        when {
            builtin != null -> HomeEditor.scope.launch { HomeEditor.addToStack(kite, target.id, StackChild(builtin)) }
            info != null -> {
                val binder = WidgetBinder.current
                if (binder == null) {
                    SystemActions.toast(context, "Couldn't stack that widget here")
                    return
                }
                binder.bind(info) { id -> HomeEditor.scope.launch { HomeEditor.addToStack(kite, target.id, StackChild(ItemType.Widget, id)) } }
            }
        }
        onCancel()
    }

    val preview by produceState<ImageBitmap?>(null, request.info) {
        val info = request.info ?: return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val d = info.loadPreviewImage(context, context.resources.displayMetrics.densityDpi) ?: info.loadIcon(context, context.resources.displayMetrics.densityDpi)
                val iw = d.intrinsicWidth.coerceAtLeast(1)
                val ih = d.intrinsicHeight.coerceAtLeast(1)
                val scale = minOf(1f, 720f / maxOf(iw, ih))
                d.toBitmap((iw * scale).toInt().coerceAtLeast(1), (ih * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).asImageBitmap()
            }.getOrNull()
        }
    }

    val ws = geometry.workspace
    // With two pages showing (unfolded foldable), the frame goes on the page it's being placed on.
    val pl = geometry.pageLeft(page)
    val cw = geometry.cellWidth
    val ch = geometry.cellHeight
    val frameW = with(density) { (cw * w).toDp() }
    val frameH = with(density) { (ch * h).toDp() }
    val snapped = Offset(pl + cw * cell.first, ws.top + ch * cell.second)
    val lift by animateFloatAsState(if (dragOffset != null) 1f else 0f, label = "placementLift")

    Box(Modifier.fillMaxSize()) {
        if (cw > 0f && ch > 0f) {
            // Where it will land.
            val ok = fits || stackHere != null
            Box(
                Modifier
                    .offset { IntOffset(snapped.x.roundToInt(), snapped.y.roundToInt()) }
                    .size(frameW, frameH)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background((if (ok) Color.White else cs.error).copy(alpha = 0.16f))
                    .border(2.dp, (if (ok) Color.White else cs.error).copy(alpha = 0.85f), RoundedCornerShape(22.dp)),
            )
            // The widget itself — drag it around.
            val at = dragOffset ?: snapped
            Box(
                Modifier
                    .offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }
                    .size(frameW, frameH)
                    .graphicsLayer {
                        val s = 1f + 0.04f * lift
                        scaleX = s
                        scaleY = s
                        alpha = 0.92f
                    }
                    .padding(6.dp)
                    .pointerInput(request, cw, ch, page, ws, pl) {
                        fun current() = Offset(pl + cw * cell.first, ws.top + ch * cell.second)
                        detectDragGestures(
                            onDragStart = { dragOffset = current() },
                            onDragEnd = { dragOffset = null },
                            onDragCancel = { dragOffset = null },
                        ) { change, amount ->
                            change.consume()
                            val next = (dragOffset ?: current()) + amount
                            dragOffset = next
                            val nx = ((next.x - pl) / cw).roundToInt().coerceIn(0, cols - w)
                            val ny = ((next.y - ws.top) / ch).roundToInt().coerceIn(0, rows - h)
                            if (nx to ny != cell) {
                                cell = nx to ny
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
                    .clip(RoundedCornerShape(20.dp))
                    .liquidGlass(RoundedCornerShape(20.dp), fill = 0.3f, rim = 0.7f),
                contentAlignment = Alignment.Center,
            ) {
                val image = preview
                if (image != null) {
                    Image(image, contentDescription = label, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(6.dp))
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Widgets, contentDescription = null, tint = Color.White)
                        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // A soft ring around the widgets it could stack with, while that suggestion is up.
        val sameSize = stackable.filter { it.w == w && it.h == h }
        val showHint = sameSize.isNotEmpty() && !hintDismissed
        val ring by animateFloatAsState(if (showHint || stackHere != null) 1f else 0f, label = "stackRing")
        if (ring > 0.01f && cw > 0f && ch > 0f) {
            stackable.filter { it == stackHere || (showHint && it in sameSize) }.forEach { t ->
                val strong = t == stackHere
                Box(
                    Modifier
                        .offset { IntOffset((pl + cw * t.x).roundToInt(), (ws.top + ch * t.y).roundToInt()) }
                        .size(with(density) { (cw * t.w).toDp() }, with(density) { (ch * t.h).toDp() })
                        .graphicsLayer { alpha = ring * if (strong || stackHere == null) 1f else 0.4f }
                        .padding(4.dp)
                        .border(if (strong) 2.5.dp else 1.5.dp, Color.White.copy(alpha = if (strong) 0.95f else 0.6f), RoundedCornerShape(22.dp)),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp),
        ) {
            // Light suggestion: stack with a same-size widget here instead (dismissible, never in the way).
            AnimatedVisibility(showHint && stackHere == null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 10.dp),
                ) {
                    sameSize.take(2).forEach { t ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(cs.secondaryContainer.copy(alpha = 0.95f))
                                .clickable { stackWith(t) }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) {
                            Icon(Icons.Outlined.Layers, contentDescription = null, tint = cs.onSecondaryContainer, modifier = Modifier.size(16.dp))
                            Text(
                                "Stack with ${remember(t) { homeWidgetLabel(context, t) }}",
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 6.dp).widthIn(max = 180.dp),
                            )
                        }
                    }
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(cs.surfaceContainerHigh.copy(alpha = 0.9f))
                            .clickable { hintDismissed = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "No thanks", tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
            }
            // What to do, plus the two choices.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(cs.surfaceContainerHigh.copy(alpha = 0.94f))
                    .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            ) {
                Column(Modifier.weight(1f, fill = false)) {
                    Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            fits -> "Drag it anywhere"
                            stackHere != null -> "Stack with ${homeWidgetLabel(context, stackHere)}"
                            else -> "Doesn't fit here"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (fits || stackHere != null) cs.onSurfaceVariant else cs.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(onClick = onCancel) { Text("Cancel") }
                if (stackHere != null) {
                    Button(onClick = { stackWith(stackHere) }) { Text("Stack") }
                } else {
                    Button(onClick = { onPlace(Spot(page, cell.first, cell.second)) }, enabled = fits) { Text("Add here") }
                }
            }
        }
    }
}
