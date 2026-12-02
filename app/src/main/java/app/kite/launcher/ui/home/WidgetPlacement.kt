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
import app.kite.launcher.data.Spot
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
    val cw = geometry.cellWidth
    val ch = geometry.cellHeight
    val frameW = with(density) { (cw * w).toDp() }
    val frameH = with(density) { (ch * h).toDp() }
    val snapped = Offset(ws.left + cw * cell.first, ws.top + ch * cell.second)
    val lift by animateFloatAsState(if (dragOffset != null) 1f else 0f, label = "placementLift")

    Box(Modifier.fillMaxSize()) {
        if (cw > 0f && ch > 0f) {
            // Where it will land.
            Box(
                Modifier
                    .offset { IntOffset(snapped.x.roundToInt(), snapped.y.roundToInt()) }
                    .size(frameW, frameH)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background((if (fits) Color.White else cs.error).copy(alpha = 0.16f))
                    .border(2.dp, (if (fits) Color.White else cs.error).copy(alpha = 0.85f), RoundedCornerShape(22.dp)),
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
                    .pointerInput(request, cw, ch, page, ws) {
                        fun current() = Offset(ws.left + cw * cell.first, ws.top + ch * cell.second)
                        detectDragGestures(
                            onDragStart = { dragOffset = current() },
                            onDragEnd = { dragOffset = null },
                            onDragCancel = { dragOffset = null },
                        ) { change, amount ->
                            change.consume()
                            val next = (dragOffset ?: current()) + amount
                            dragOffset = next
                            val nx = ((next.x - ws.left) / cw).roundToInt().coerceIn(0, cols - w)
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
                    Image(image, contentDescription = request.label, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(6.dp))
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Widgets, contentDescription = null, tint = Color.White)
                        Text(request.label, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // What to do, plus the two choices.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
                .clip(CircleShape)
                .background(cs.surfaceContainerHigh.copy(alpha = 0.94f))
                .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Column(Modifier.weight(1f, fill = false)) {
                Text(request.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (fits) "Drag it anywhere" else "Doesn't fit here",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (fits) cs.onSurfaceVariant else cs.error,
                    maxLines = 1,
                )
            }
            TextButton(onClick = onCancel) { Text("Cancel") }
            Button(onClick = { onPlace(Spot(page, cell.first, cell.second)) }, enabled = fits) { Text("Add here") }
        }
    }
}
