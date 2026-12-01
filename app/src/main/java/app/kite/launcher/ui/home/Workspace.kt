package app.kite.launcher.ui.home

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.pager.HorizontalPager
import app.kite.launcher.ui.fluid.LocalUnfurl
import app.kite.launcher.ui.fluid.rememberGlide
import app.kite.launcher.ui.fluid.round
import app.kite.launcher.ui.fluid.LocalFluid
import kotlin.math.abs
import kotlin.math.hypot
import androidx.compose.foundation.pager.PagerState
import app.kite.launcher.AppItem
import app.kite.launcher.PlacedItem
import app.kite.launcher.data.HomeItem
import app.kite.launcher.data.HomeLayout
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.Settings
import app.kite.launcher.kite
import app.kite.launcher.ui.components.AppTile
import app.kite.launcher.ui.components.CoordsHolder
import app.kite.launcher.ui.components.ItemGestureCallbacks
import app.kite.launcher.ui.components.itemGestures
import app.kite.launcher.widgets.KiteWidgetHostView
import app.kite.launcher.widgets.ResizeSpec
import kotlin.math.roundToInt

/** Everything the home screen can ask the launcher to do. */
interface HomeActions {
    fun launch(app: AppItem, bounds: Rect?)
    fun appMenu(app: AppItem, item: HomeItem)
    fun openFolder(item: HomeItem, bounds: Rect?)
    fun openDockFolder(slot: Int, bounds: Rect?)
    fun setSearchBarStyle(style: app.kite.launcher.data.SearchBarStyle)
    fun hideSearchBar()
    fun launchShortcut(item: HomeItem, bounds: Rect?)
    fun dockMenu(slot: Int, app: AppItem, suggested: Boolean)
    fun startResize(item: HomeItem)
    fun finishResize()
    fun resize(item: HomeItem, x: Int, y: Int, w: Int, h: Int)
    fun remove(item: HomeItem)
    fun beginDrag(payload: DragPayload, root: Offset, grab: Offset, size: Size)
    fun dragTo(root: Offset)
    fun endDrag()
    fun openSearch()
    fun voiceSearch()
    fun lens()
    val hasLens: Boolean
}

private fun HomeItem.clampTo(cols: Int, rows: Int): HomeItem {
    val cw = w.coerceIn(1, cols)
    val ch = h.coerceIn(1, rows)
    return copy(x = x.coerceIn(0, cols - cw), y = y.coerceIn(0, rows - ch), w = cw, h = ch)
}

/** The home grid: apps, widgets, clock and At a Glance — each movable, widgets and clocks resizable. */
@Composable
fun Workspace(
    items: List<PlacedItem>,
    settings: Settings,
    textColor: Color,
    shadow: Shadow?,
    geometry: HomeGeometry,
    drag: DragState,
    resizingId: Long?,
    actions: HomeActions,
    pager: PagerState,
    modifier: Modifier = Modifier,
) {
    val cols = settings.homeColumns
    val rows = settings.homeRows
    val density = LocalDensity.current
    SideEffect {
        geometry.cols = cols
        geometry.rows = rows
    }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { geometry.workspace = it.boundsInRoot() },
    ) {
        val cellW = maxWidth / cols
        val cellH = maxHeight / rows
        val draggedId = (drag.payload as? DragPayload.FromWorkspace)?.item?.id
        val cellWpx = with(density) { cellW.toPx() }
        val cellHpx = with(density) { cellH.toPx() }
        val unfurl = LocalUnfurl.current

        // Uninstalled apps dissolve into droplets instead of just vanishing.
        val context = LocalContext.current
        val vanishing = remember { mutableStateListOf<Vanish>() }
        val previous = remember { mutableStateOf(items) }
        LaunchedEffect(items) {
            val now = items.map { it.item.id }.toSet()
            previous.value.filter { it.item.id !in now && it.item.type == ItemType.App }.forEach { gone ->
                val pkg = gone.app?.entry?.packageName ?: return@forEach
                val installed = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
                if (!installed) {
                    val it = gone.item
                    vanishing += Vanish(it.page, Offset((it.x + it.w / 2f) * cellWpx, (it.y + it.h / 2f) * cellHpx - with(density) { 10.dp.toPx() }))
                }
            }
            previous.value = items
        }

        // Swipe between pages (dragging flips pages from the screen edges instead).
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            userScrollEnabled = !drag.active && resizingId == null,
        ) { page ->
          Box(Modifier.fillMaxSize()) {
            val pageItems = items.filter { it.item.page == page }
            pageItems.forEach { placed ->
            val item = placed.item.clampTo(cols, rows)
            key(item.id) {
                val coords = remember { CoordsHolder() }
                val sizePx = with(density) { Size((cellW * item.w).toPx(), (cellH * item.h).toPx()) }
                // Live reflow: while you drag, occupants slide to the cells the preview found for them
                // (and stay there while the drop settles, until the saved layout catches up).
                val hover = drag.hover
                val settle = drag.settle
                val moved = when {
                    drag.active && hover != null && hover.cell.page == page -> hover.displaced[item.id]
                    settle != null && settle.page == page -> settle.displaced[item.id]
                    else -> null
                }
                val settlingThis = settle != null && (
                    (settle.payload as? DragPayload.FromWorkspace)?.item?.id == item.id ||
                        (moved == null && settle.hideCell?.let { c -> c.page == page && item.overlaps(c.x, c.y, 1, 1) } == true)
                    )
                val hidden = draggedId == item.id || settlingThis
                val glide = rememberGlide(
                    Offset((moved?.first ?: item.x) * cellWpx, (moved?.second ?: item.y) * cellHpx),
                    snap = hidden,
                )
                // Distance from the middle of the grid (0…1) staggers the unfurl into a ripple.
                val fromCenter = hypot((item.x + item.w / 2f) / cols - 0.5f, (item.y + item.h / 2f) / rows - 0.5f) / 0.7071f
                val relX = ((item.x + item.w / 2f) / cols - 0.5f) * 2f
                val pageWidthPx = cellWpx * cols
                Box(
                    Modifier
                        .offset { glide.value.round() }
                        .size(cellW * item.w, cellH * item.h)
                        .onGloballyPositioned { coords.value = it }
                        .graphicsLayer {
                            // Elastic pages: while swiping, the grid stretches like an accordion and settles flat.
                            val off = page - (pager.currentPage + pager.currentPageOffsetFraction)
                            translationX = off * pageWidthPx * 0.1f * relX
                            // Outer items start later; at rest (unfurl = 1) every item is exactly 1 — never oversized.
                            val lag = fromCenter * 0.45f
                            val unfold = ((unfurl() - lag) / (1f - lag)).coerceAtLeast(0f)
                            val sc = (1f - 0.05f * abs(off).coerceAtMost(1f)) * (0.8f + 0.2f * unfold)
                            scaleX = sc
                            scaleY = sc
                            // Items also drift in from the edges towards their cells as they unfold.
                            translationY = (1f - unfold.coerceAtMost(1f)) * (item.y + item.h / 2f - rows / 2f) * cellHpx * 0.12f
                            alpha = if (hidden) 0f else (0.15f + 0.85f * unfold).coerceAtMost(1f)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    when (item.type) {
                        ItemType.App -> placed.app?.let { app ->
                            AppTile(
                                app = app,
                                iconSize = settings.iconSize.dp.dp,
                                themed = settings.themedIcons,
                                showLabel = settings.homeLabels,
                                onClick = { bounds -> actions.launch(app, bounds) },
                                onLongClick = { actions.appMenu(app, placed.item) },
                                labelShadow = shadow,
                                onDragStart = { root, size ->
                                    actions.beginDrag(DragPayload.FromWorkspace(placed.item, app), root, Offset(size.width / 2, size.height / 2), size)
                                },
                                onDrag = actions::dragTo,
                                onDragEnd = actions::endDrag,
                            )
                        }
                        ItemType.Widget -> WidgetCell(placed.item, cellW * item.w, cellH * item.h, coords, actions)
                        ItemType.Folder -> FolderTile(placed.item, placed.folderApps, settings, shadow, actions)
                        ItemType.Shortcut -> ShortcutTile(placed.item, settings, shadow, actions)
                        ItemType.Clock, ItemType.Glance, ItemType.Today -> {
                            val callbacks = ItemGestureCallbacks(
                                onTap = null,
                                onLongRelease = { actions.startResize(placed.item) },
                                onDragStart = { root, local -> actions.beginDrag(DragPayload.FromWorkspace(placed.item, null), root, local, sizePx) },
                                onDrag = actions::dragTo,
                                onDragEnd = actions::endDrag,
                            )
                            Box(Modifier.fillMaxSize().itemGestures(callbacks)) {
                                when (item.type) {
                                    ItemType.Clock -> ClockWidget(textColor, shadow)
                                    ItemType.Today -> TodayCard(settings)
                                    else -> GlanceWidget(settings, textColor, shadow)
                                }
                            }
                        }
                    }
                }
            }
        }

            if (page == pager.currentPage) DropPreview(drag, geometry, cellW, cellH, textColor, settings.iconSize.dp.dp)
            vanishing.filter { it.page == page }.forEach { v ->
                key(v.id) {
                    val burst = remember { androidx.compose.animation.core.Animatable(0f) }
                    LaunchedEffect(Unit) {
                        burst.animateTo(1f, androidx.compose.animation.core.tween(700))
                        vanishing.remove(v)
                    }
                    DropletBurst(v.center, MaterialTheme.colorScheme.error, { burst.value }, Modifier.fillMaxSize())
                }
            }

            resizingId?.let { id ->
            val placed = pageItems.firstOrNull { it.item.id == id } ?: return@let
            val item = placed.item.clampTo(cols, rows)
            val cellWpx = with(density) { cellW.toPx() }
            val cellHpx = with(density) { cellH.toPx() }
            val widgets = LocalContext.current.kite.widgets
            val spec = when (item.type) {
                ItemType.Widget -> widgets.resizeSpec(widgets.info(item.widgetId), item.w, item.h, cellWpx, cellHpx, cols, rows)
                ItemType.Clock -> ResizeSpec(minOf(2, item.w), 1, cols, rows)
                ItemType.Glance -> ResizeSpec(minOf(3, item.w), 1, cols, 2)
                ItemType.Today -> ResizeSpec(minOf(3, item.w), minOf(2, item.h), cols, rows)
                // Folders can grow into a panel whose apps open with one tap.
                ItemType.Folder -> ResizeSpec(1, 1, minOf(4, cols), minOf(4, rows))
                ItemType.App, ItemType.Shortcut -> ResizeSpec(1, 1, 1, 1)
            }
            val layout = HomeLayout(pageItems.map { it.item })
            ResizeFrame(
                item = item,
                spec = spec,
                cellW = cellW,
                cellH = cellH,
                cols = cols,
                rows = rows,
                fits = { x, y, w, h -> layout.fits(x, y, w, h, cols, rows, except = item.id, page = page) },
                onCommit = { x, y, w, h -> actions.resize(placed.item, x, y, w, h) },
                onRemove = {
                    actions.remove(placed.item)
                    actions.finishResize()
                },
                onDone = actions::finishResize,
            )
            }
          }
        }
    }
}

class Vanish(val page: Int, val center: Offset, val id: Long = System.nanoTime())

/** A little splash of droplets that flies out and fades — for removed and uninstalled icons. */
@Composable
fun DropletBurst(center: Offset, color: Color, progress: () -> Float, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val reach = with(density) { 64.dp.toPx() }
    val fall = with(density) { 40.dp.toPx() }
    val size = with(density) { 11.dp.toPx() }
    androidx.compose.foundation.Canvas(modifier) {
        val p = progress().coerceIn(0f, 1f)
        if (p <= 0f || p >= 1f) return@Canvas
        val ease = 1f - (1f - p) * (1f - p)
        for (i in 0 until 18) {
            val a = (i / 18f) * 6.2832f + (i % 3) * 0.21f
            val r = reach * (0.55f + 0.45f * ((i * 37) % 10) / 10f)
            val pos = Offset(center.x + kotlin.math.cos(a) * r * ease, center.y + kotlin.math.sin(a) * r * ease + fall * p * p)
            val rad = size * (0.5f + 0.5f * ((i * 53) % 7) / 7f) * (1f - p)
            drawCircle(color.copy(alpha = (1f - p) * 0.95f), radius = rad, center = pos)
            drawCircle(Color.White.copy(alpha = (1f - p) * 0.5f), radius = rad * 0.4f, center = pos - Offset(rad * 0.3f, rad * 0.3f))
        }
    }
}

@Composable
private fun DropPreview(drag: DragState, geometry: HomeGeometry, cellW: Dp, cellH: Dp, color: Color, iconSize: Dp) {
    val payload = drag.payload ?: return
    val target = drag.target(geometry) as? DropTarget.Cell ?: return
    val density = LocalDensity.current
    val w = payload.spanW.coerceIn(1, geometry.cols)
    val h = payload.spanH.coerceIn(1, geometry.rows)
    val hover = drag.hover?.takeIf { it.cell == target }
    if (hover?.mergeWith != null) {
        // Fluid design draws the liquid merge on the drag layer; otherwise show a folder ring.
        if (LocalFluid.current) return
        Box(Modifier.offset(cellW * target.x, cellH * target.y).size(cellW, cellH), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .offset(y = (-10).dp)
                    .size(iconSize + 22.dp)
                    .background(color.copy(alpha = 0.18f), RoundedCornerShape((iconSize + 22.dp) * 0.32f))
                    .border(2.dp, color.copy(alpha = 0.8f), RoundedCornerShape((iconSize + 22.dp) * 0.32f)),
            )
        }
        return
    }
    // The landing outline slides from cell to cell with the finger.
    val glide = rememberGlide(
        with(density) { Offset((cellW * target.x).toPx(), (cellH * target.y).toPx()) },
        snap = false,
    )
    if (payload.isApp) {
        // Apps: a soft icon-sized squircle where the icon will land (not a box the size of the whole cell).
        val spot = iconSize + 10.dp
        val squircle = RoundedCornerShape(spot * 0.32f)
        Box(Modifier.offset { glide.value.round() }.size(cellW, cellH), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .offset(y = (-10).dp)
                    .size(spot)
                    .background(color.copy(alpha = 0.16f), squircle)
                    .border(1.5.dp, color.copy(alpha = 0.55f), squircle),
            )
        }
        return
    }
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier
            .offset { glide.value.round() }
            .size(cellW * w, cellH * h)
            .padding(4.dp)
            .background(color.copy(alpha = 0.12f), shape)
            .border(1.5.dp, color.copy(alpha = 0.5f), shape),
    )
}

@Composable
private fun WidgetCell(item: HomeItem, width: Dp, height: Dp, coords: CoordsHolder, actions: HomeActions) {
    val context = LocalContext.current
    val widgets = context.kite.widgets
    val rootView = LocalView.current
    val view = remember(item.widgetId) { widgets.view(context, item.widgetId) }
    LaunchedEffect(item.widgetId, width, height) { widgets.updateSize(item.widgetId, width.value, height.value) }

    if (view == null) {
        // The widget's app was uninstalled or disabled.
        val callbacks = ItemGestureCallbacks(onTap = null, onLongRelease = { actions.startResize(item) })
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
            modifier = Modifier.fillMaxSize().padding(6.dp).itemGestures(callbacks),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("Widget unavailable", style = MaterialTheme.typography.bodyMedium)
            }
        }
        return
    }

    val currentItem by rememberUpdatedState(item)
    val listener = remember(view) {
        object : KiteWidgetHostView.Listener {
            private fun toRoot(rawX: Float, rawY: Float): Offset {
                val loc = IntArray(2)
                rootView.getLocationOnScreen(loc)
                return Offset(rawX - loc[0], rawY - loc[1])
            }

            override fun onLongPress() = Unit
            override fun onLongRelease() = actions.startResize(currentItem)
            override fun onDragStart(rawX: Float, rawY: Float) {
                val root = toRoot(rawX, rawY)
                val bounds = coords.boundsInRoot() ?: return
                actions.beginDrag(DragPayload.FromWorkspace(currentItem, null), root, root - bounds.topLeft, bounds.size)
            }
            override fun onDrag(rawX: Float, rawY: Float) = actions.dragTo(toRoot(rawX, rawY))
            override fun onDragEnd() = actions.endDrag()
        }
    }
    AndroidView(
        factory = {
            (view.parent as? ViewGroup)?.removeView(view)
            view
        },
        update = { it.listener = listener },
        modifier = Modifier.fillMaxSize().padding(4.dp),
    )
}

@Composable
private fun ResizeFrame(
    item: HomeItem,
    spec: ResizeSpec,
    cellW: Dp,
    cellH: Dp,
    cols: Int,
    rows: Int,
    fits: (Int, Int, Int, Int) -> Boolean,
    onCommit: (Int, Int, Int, Int) -> Unit,
    onRemove: () -> Unit,
    onDone: () -> Unit,
) {
    val density = LocalDensity.current
    val cellWpx = with(density) { cellW.toPx() }
    val cellHpx = with(density) { cellH.toPx() }
    val haptics = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme

    var x by remember(item) { mutableIntStateOf(item.x) }
    var y by remember(item) { mutableIntStateOf(item.y) }
    var w by remember(item) { mutableIntStateOf(item.w) }
    var h by remember(item) { mutableIntStateOf(item.h) }
    val start = remember(item) { IntArray(4) }

    fun begin() {
        start[0] = x; start[1] = y; start[2] = w; start[3] = h
    }

    fun propose(nx: Int, ny: Int, nw: Int, nh: Int) {
        if ((nx != x || ny != y || nw != w || nh != h) && fits(nx, ny, nw, nh)) {
            x = nx; y = ny; w = nw; h = nh
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun commit() = onCommit(x, y, w, h)

    Box(
        Modifier
            .offset(cellW * x, cellH * y)
            .size(cellW * w, cellH * h),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(2.dp)
                .border(2.dp, cs.primary, RoundedCornerShape(20.dp)),
        )
        if (spec.horizontal) {
            Handle(Alignment.CenterStart, Offset(-1f, 0f), ::begin, { d ->
                val (sx, _, sw) = Triple(start[0], start[1], start[2])
                val nx = (sx + (d / cellWpx).roundToInt()).coerceIn(maxOf(0, sx + sw - spec.maxW), sx + sw - spec.minW)
                propose(nx, y, sx + sw - nx, h)
            }, ::commit)
            Handle(Alignment.CenterEnd, Offset(1f, 0f), ::begin, { d ->
                val nw = (start[2] + (d / cellWpx).roundToInt()).coerceIn(spec.minW, minOf(spec.maxW, cols - start[0]))
                propose(x, y, nw, h)
            }, ::commit)
        }
        if (spec.vertical) {
            Handle(Alignment.TopCenter, Offset(0f, -1f), ::begin, { d ->
                val sy = start[1]
                val sh = start[3]
                val ny = (sy + (d / cellHpx).roundToInt()).coerceIn(maxOf(0, sy + sh - spec.maxH), sy + sh - spec.minH)
                propose(x, ny, w, sy + sh - ny)
            }, ::commit)
            Handle(Alignment.BottomCenter, Offset(0f, 1f), ::begin, { d ->
                val nh = (start[3] + (d / cellHpx).roundToInt()).coerceIn(spec.minH, minOf(spec.maxH, rows - start[1]))
                propose(x, y, w, nh)
            }, ::commit)
        }
    }

    // Toolbar above the frame (or below it when the item sits on the top row).
    val toolbarY = if (y > 0) cellH * y - 52.dp else cellH * (y + h) + 4.dp
    Surface(
        shape = CircleShape,
        color = cs.surfaceContainerHigh,
        shadowElevation = 6.dp,
        modifier = Modifier.offset(cellW * x + 8.dp, toolbarY),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onRemove) {
                Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Remove", modifier = Modifier.padding(start = 6.dp))
            }
            TextButton(onClick = onDone) {
                Icon(Icons.Outlined.Done, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Done", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun BoxScope.Handle(
    alignment: Alignment,
    direction: Offset,
    onStart: () -> Unit,
    onMove: (Float) -> Unit,
    onEnd: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val start by rememberUpdatedState(onStart)
    val move by rememberUpdatedState(onMove)
    val end by rememberUpdatedState(onEnd)
    val horizontal = direction.x != 0f
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .align(alignment)
            .offset(x = 18.dp * direction.x, y = 18.dp * direction.y)
            .size(40.dp)
            .pointerInput(Unit) {
                var total = 0f
                detectDragGestures(
                    onDragStart = {
                        total = 0f
                        start()
                    },
                    onDragEnd = { end() },
                    onDragCancel = { end() },
                ) { change, amount ->
                    change.consume()
                    total += if (horizontal) amount.x else amount.y
                    move(total)
                }
            },
    ) {
        Box(
            Modifier
                .size(18.dp)
                .background(cs.primary, CircleShape)
                .border(2.dp, cs.onPrimary, CircleShape),
        )
    }
}
