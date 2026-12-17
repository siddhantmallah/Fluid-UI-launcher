package app.kite.launcher.ui.home

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.AppItem
import app.kite.launcher.PlacedItem
import app.kite.launcher.data.HomeEditor
import app.kite.launcher.data.HomeItem
import app.kite.launcher.data.HomeLayout
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.Settings
import app.kite.launcher.data.StackChild
import app.kite.launcher.data.isWidgetLike
import app.kite.launcher.kite
import app.kite.launcher.ui.components.AppTile
import app.kite.launcher.ui.components.CoordsHolder
import app.kite.launcher.ui.components.ItemGestureCallbacks
import app.kite.launcher.ui.components.LocalCellTone
import app.kite.launcher.ui.components.itemGestures
import app.kite.launcher.ui.fluid.LocalFluid
import app.kite.launcher.ui.fluid.LocalUnfurl
import app.kite.launcher.ui.fluid.rememberGlide
import app.kite.launcher.ui.fluid.round
import app.kite.launcher.ui.widgets.AddToStackSheet
import app.kite.launcher.ui.widgets.EditStackSheet
import app.kite.launcher.ui.widgets.WidgetBinder
import app.kite.launcher.ui.widgets.rememberWidgetBinder
import app.kite.launcher.widgets.KiteWidgetHostView
import app.kite.launcher.widgets.ResizeSpec
import app.kite.launcher.widgets.Widgets
import app.kite.launcher.widgets.builtinSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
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
    // Contrast-aware icons: the wallpaper's brightness under each cell (null when the wallpaper can't be read).
    val lumaMap by app.kite.launcher.data.WallpaperLuma.map.collectAsStateWithLifecycle()
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    var origin by remember { mutableStateOf(Offset.Zero) }
    var restLeft by remember { mutableFloatStateOf(0f) }
    val homeAtRest = app.kite.launcher.ui.fluid.LocalHomeAtRest.current
    val homePages = (items.maxOfOrNull { it.item.page } ?: 0) + 1
    val lightText = textColor.luminance() > 0.5f
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .onGloballyPositioned {
                geometry.workspace = it.boundsInRoot()
                // Where the grid sits when the home isn't zoomed (drawer/search scale it): the fold split uses this.
                val b = it.boundsInRoot()
                if (abs(b.width - it.size.width) < 1f && restLeft != b.left) restLeft = b.left
                // Read while composing the grid, so only its resting place is kept: following the home screen as it
                // slides under the drawer or springs back in recomposed every icon on every frame.
                if (homeAtRest() && origin != b.topLeft) origin = b.topLeft
            },
    ) {
        // Unfolded foldable held like a book: two pages side by side, one each side of the fold, so nothing
        // on the home screen sits across it (like Pixel Fold). Everywhere else one page fills the width.
        val windowLayout = app.kite.launcher.ui.adaptive.LocalWindowLayout.current
        val areaPx = with(density) { maxWidth.toPx() }
        val split = remember(windowLayout, restLeft, areaPx) {
            windowLayout.splitAround(restLeft, areaPx, with(density) { 24.dp.toPx() })
        }
        val pageW = split?.let { with(density) { it.paneWidth.toDp() } } ?: maxWidth
        SideEffect { geometry.pageWidth = split?.paneWidth ?: 0f }
        val cellW = pageW / cols
        val cellH = maxHeight / rows
        val draggedId = (drag.payload as? DragPayload.FromWorkspace)?.item?.id
        val cellWpx = with(density) { cellW.toPx() }
        val cellHpx = with(density) { cellH.toPx() }
        val unfurl = LocalUnfurl.current
        val homeHidden = app.kite.launcher.ui.fluid.LocalHomeHidden.current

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

        // Resizing: one live session for the item being resized (its frame's pixels and the cells it snaps to).
        val resizing = resizingId?.let { id -> items.firstOrNull { it.item.id == id }?.item?.clampTo(cols, rows) }
        val session = remember(resizingId, cellWpx, cellHpx) { resizing?.let { ResizeSession(it, cellWpx, cellHpx) } }

        // Stacks: the "Add to stack" / "Edit stack" sheets, and binding an app widget picked there.
        val binder = rememberWidgetBinder()
        var stackSheet by remember { mutableStateOf<StackSheetRequest?>(null) }
        // Editing ended some other way (Home pressed, tapped away): the sheet goes with it.
        LaunchedEffect(resizingId) { if (resizingId == null) stackSheet = null }
        stackSheet?.let { req ->
            StackSheets(req, items.map { it.item }, cellWpx, cellHpx, cols, rows, binder, onClose = { stackSheet = it }, onFinish = actions::finishResize)
        }

        // The pager cuts off whatever it draws at its own edges. Inset 8dp from the screen, that cut showed as faint
        // vertical seams where the outer icons' shadows and glass reach past it (beside the last column). So on a
        // single-page layout the pager reaches out to the screen edges; the pages keep their exact place and size
        // (content padding), and the gap between pages grows by the same amount so a neighbour never peeks in.
        // Only small side gaps are bridged: never over a side dock or a navigation bar.
        val bridgeMax = with(density) { 24.dp.toPx() }
        val edgeL = if (split == null && restLeft in 0f..bridgeMax) restLeft else 0f
        val edgeR = (window.width - restLeft - areaPx).let { if (split == null && window.width > 0 && it in 0f..bridgeMax) it else 0f }
        // Swipe between pages (dragging flips pages from the screen edges instead).
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .layout { measurable, constraints ->
                    val l = edgeL.roundToInt()
                    val r = edgeR.roundToInt()
                    val w = constraints.maxWidth + l + r
                    val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                    layout(constraints.maxWidth, placeable.height) { placeable.place(-l, 0) }
                }
                .fillMaxSize(),
            beyondViewportPageCount = 1,
            // Lands quicker than the default, and a third of a page is enough to turn it.
            flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                state = pager,
                snapAnimationSpec = spring(dampingRatio = 1f, stiffness = 750f, visibilityThreshold = 1f),
                snapPositionalThreshold = 0.33f,
            ),
            userScrollEnabled = !drag.active && resizingId == null,
            pageSize = if (split != null) androidx.compose.foundation.pager.PageSize.Fixed(pageW) else androidx.compose.foundation.pager.PageSize.Fill,
            pageSpacing = split?.let { with(density) { it.gap.toDp() } } ?: with(density) { (edgeL + edgeR).roundToInt().toDp() },
            contentPadding = split?.let {
                with(density) {
                    androidx.compose.foundation.layout.PaddingValues(
                        start = it.start.toDp(),
                        end = (areaPx - it.secondStart - it.paneWidth).coerceAtLeast(0f).toDp(),
                    )
                }
            } ?: with(density) {
                androidx.compose.foundation.layout.PaddingValues(start = edgeL.roundToInt().toDp(), end = edgeR.roundToInt().toDp())
            },
        ) { page ->
          androidx.compose.runtime.DisposableEffect(page) { onDispose { geometry.pageLefts.remove(page) } }
          // The page's real left edge, even scrolled off screen: boundsInRoot() is cut to the screen, so a page
          // fully off to the left read as starting at 0 like the one in view, and a drop after flipping pages
          // landed back on the first page.
          Box(Modifier.fillMaxSize().onGloballyPositioned { geometry.pageLefts[page] = it.positionInRoot().x }) {
            val pageItems = items.filter { it.item.page == page }
            // Live widgets (otter, system health) only animate and sample while their page is (partly) on screen,
            // and not while the drawer or search covers the whole home screen.
            val pageShown by remember(page, homeHidden) {
                derivedStateOf { kotlin.math.abs(pager.currentPage + pager.currentPageOffsetFraction - page) < 0.999f && !homeHidden() }
            }
            pageItems.forEach { placed ->
            val item = placed.item.clampTo(cols, rows)
            key(item.id) {
                val coords = remember { CoordsHolder() }
                // Being resized: the frame follows the finger in pixels and the widget re-lays out live.
                val live = session?.takeIf { it.id == item.id }
                val spanW = live?.snapW ?: item.w
                val spanH = live?.snapH ?: item.h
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
                        .then(if (live != null) Modifier.liveFrame(live) else Modifier.offset { glide.value.round() }.size(cellW * item.w, cellH * item.h))
                        .onGloballyPositioned { coords.value = it }
                        .graphicsLayer {
                            // Elastic pages: while swiping, the grid stretches like an accordion and settles flat.
                            val off = page - (pager.currentPage + pager.currentPageOffsetFraction)
                            // The stretch fades out as a page leaves the screen, so a neighbouring page at rest
                            // keeps its icons inside its own bounds instead of peeking in at the edge.
                            val stretch = off * (2f * (1f - abs(off))).coerceIn(0f, 1f)
                            translationX = stretch * pageWidthPx * 0.1f * relX
                            // Outer items start later; at rest (unfurl = 1) every item is exactly 1 — never oversized.
                            val lag = fromCenter * 0.45f
                            val unfold = ((unfurl() - lag) / (1f - lag)).coerceAtLeast(0f)
                            // (Page swipes only move things: scaling them re-rasterised every label on every frame.)
                            val sc = 0.8f + 0.2f * unfold
                            scaleX = sc
                            scaleY = sc
                            // Items also drift in from the edges towards their cells as they unfold.
                            translationY = (1f - unfold.coerceAtMost(1f)) * (item.y + item.h / 2f - rows / 2f) * cellHpx * 0.12f
                            alpha = if (hidden) 0f else (0.15f + 0.85f * unfold).coerceAtMost(1f)
                            // Fade each draw: one offscreen buffer per icon, per frame, adds up on a full page.
                            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val map = lumaMap
                    val tone = if (settings.contrastIcons && item.type == ItemType.App && map != null && window.height > 0) {
                        remember(map, item.x, item.y, page, homePages, origin, window, lightText) {
                            val sw = window.width.toFloat()
                            val sh = window.height.toFloat()
                            app.kite.launcher.data.WallpaperLuma.tone(
                                map, sw / sh, if (homePages <= 1) 0.5f else page / (homePages - 1f),
                                (origin.x + item.x * cellWpx) / sw, (origin.y + item.y * cellHpx) / sh,
                                (origin.x + (item.x + 1) * cellWpx) / sw, (origin.y + (item.y + 1) * cellHpx) / sh,
                                lightText,
                            )
                        }
                    } else null
                    val look = WidgetLook(settings, textColor, shadow, pageShown, sizePx)
                    when (item.type) {
                        ItemType.App -> placed.app?.let { app ->
                            CompositionLocalProvider(LocalCellTone provides tone) {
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
                        }
                        ItemType.Widget -> WidgetCell(item.widgetId, placed.item, cellW * spanW, cellH * spanH, coords, actions)
                        ItemType.Folder -> FolderTile(placed.item, placed.folderApps, settings, shadow, actions)
                        ItemType.Shortcut -> ShortcutTile(placed.item, settings, shadow, actions)
                        ItemType.Stack -> WidgetStack(placed.item, editing = live != null) { child ->
                            if (child.type == ItemType.Widget) WidgetCell(child.widgetId, placed.item, cellW * spanW, cellH * spanH, coords, actions)
                            else BuiltinCell(child.type, placed.item, spanW, spanH, look, actions)
                        }
                        ItemType.Clock, ItemType.Glance, ItemType.Today, ItemType.Health, ItemType.Pet ->
                            BuiltinCell(item.type, placed.item, spanW, spanH, look, actions)
                    }
                }
            }
        }

            if (drag.active) DropPreview(drag, geometry, page, cellW, cellH, textColor, settings.iconSize.dp.dp)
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

            if (session != null && pageItems.any { it.item.id == session.id }) {
                val placed = pageItems.first { it.item.id == session.id }
                val item = placed.item.clampTo(cols, rows)
                val spec = remember(item, cellWpx, cellHpx, cols, rows) { resizeSpecFor(item, context.kite.widgets, cellWpx, cellHpx, cols, rows) }
                val layout = HomeLayout(pageItems.map { it.item })
                // "Fit": a widget with a fixed shape redraws narrower once it's shorter, so it's measured again after
                // each step (when the widget has redrawn) until there's nothing left to trim.
                var tight by remember(item.id) { mutableStateOf<IntArray?>(null) }
                var fitting by remember(item.id) { mutableStateOf(false) }
                LaunchedEffect(item, fitting, cellWpx, cellHpx) {
                    if (item.type != ItemType.Widget) return@LaunchedEffect
                    val known = tight
                    tight = null
                    val next = if (fitting && known != null) known else {
                        kotlinx.coroutines.delay(350)
                        context.kite.widgets.tightSpot(item.widgetId, item.w, item.h, cellWpx, cellHpx)
                    }
                    if (fitting && next != null) actions.resize(placed.item, item.x + next[0], item.y + next[1], next[2], next[3])
                    else {
                        tight = next
                        fitting = false
                    }
                }
                ResizeFrame(
                    item = item,
                    session = session,
                    spec = spec,
                    cols = cols,
                    rows = rows,
                    fits = { x, y, w, h -> layout.fits(x, y, w, h, cols, rows, except = item.id, page = page) },
                    onCommit = { x, y, w, h -> actions.resize(placed.item, x, y, w, h) },
                    onRemove = {
                        actions.remove(placed.item)
                        actions.finishResize()
                    },
                    stack = if (item.type.isWidgetLike) StackMenu(
                        isStack = item.type == ItemType.Stack,
                        shownLabel = remember(item.ref) { item.stackChildren.getOrNull(item.stackIndex)?.let { stackChildLabel(context, it) } ?: "widget" },
                        onAdd = { stackSheet = StackSheetRequest(item.id, edit = false) },
                        onEdit = { stackSheet = StackSheetRequest(item.id, edit = true) },
                        onRemoveShown = { HomeEditor.scope.launch { HomeEditor.removeFromStack(context.kite, item.id, item.stackIndex) } },
                        onUnstack = {
                            HomeEditor.scope.launch { HomeEditor.unstack(context.kite, item.id) }
                            actions.finishResize()
                        },
                    ) else null,
                    onFit = tight?.let { { fitting = true } },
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
private fun DropPreview(drag: DragState, geometry: HomeGeometry, page: Int, cellW: Dp, cellH: Dp, color: Color, iconSize: Dp) {
    val payload = drag.payload ?: return
    val target = drag.target(geometry) as? DropTarget.Cell ?: return
    if (target.page != page) return
    val density = LocalDensity.current
    val w = payload.spanW.coerceIn(1, geometry.cols)
    val h = payload.spanH.coerceIn(1, geometry.rows)
    val hover = drag.hover?.takeIf { it.cell == target }
    if (hover?.stackWith != null) {
        // Over the middle of another widget: let go to stack them (outlined where the stack will be).
        val haptics = LocalHapticFeedback.current
        LaunchedEffect(hover.stackWith.id) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
        val under = hover.stackWith
        val shape = RoundedCornerShape(22.dp)
        Box(
            Modifier
                .offset(cellW * under.x, cellH * under.y)
                .size(cellW * under.w, cellH * under.h)
                .padding(2.dp)
                .background(color.copy(alpha = 0.14f), shape)
                .border(2.5.dp, color.copy(alpha = 0.9f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "Stack",
                style = MaterialTheme.typography.labelLarge,
                color = Color.Black.copy(alpha = 0.85f),
                modifier = Modifier.background(Color.White.copy(alpha = 0.9f), CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        return
    }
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

/** What Fluid AI's own widgets need to draw. */
private class WidgetLook(val settings: Settings, val textColor: Color, val shadow: Shadow?, val visible: Boolean, val sizePx: Size)

/** One of Fluid AI's own widgets on the grid (or inside the stack [owner]): long-press to edit, drag to move. */
@Composable
private fun BuiltinCell(type: ItemType, owner: HomeItem, w: Int, h: Int, look: WidgetLook, actions: HomeActions) {
    val callbacks = ItemGestureCallbacks(
        onTap = if (type == ItemType.Pet) ({ OtterPoke.poke() }) else null,
        onLongRelease = { actions.startResize(owner) },
        onDragStart = { root, local -> actions.beginDrag(DragPayload.FromWorkspace(owner, null), root, local, look.sizePx) },
        onDrag = actions::dragTo,
        onDragEnd = actions::endDrag,
    )
    Box(Modifier.fillMaxSize().itemGestures(callbacks)) {
        when (type) {
            ItemType.Clock -> ClockWidget(look.textColor, look.shadow, look.settings.clockStyle)
            ItemType.Today -> TodayCard(look.settings)
            ItemType.Health -> SystemHealthWidget(w, h, visible = look.visible)
            ItemType.Pet -> OtterPet(w, h, look.textColor, look.shadow, visible = look.visible)
            else -> GlanceWidget(look.settings, look.textColor, look.shadow)
        }
    }
}

/** An app widget — on its own, or inside the stack [owner] (long-press and drag then act on the stack). */
@Composable
private fun WidgetCell(widgetId: Int, owner: HomeItem, width: Dp, height: Dp, coords: CoordsHolder, actions: HomeActions) {
    val context = LocalContext.current
    val widgets = context.kite.widgets
    val rootView = LocalView.current
    val view = remember(widgetId) { widgets.view(context, widgetId) }
    LaunchedEffect(widgetId, width, height) { 
        // The size it's really drawn at: the cells less the 4 dp gap on each side.
        widgets.updateSize(widgetId, (width.value - 8f).coerceAtLeast(1f), (height.value - 8f).coerceAtLeast(1f))
    }

    if (view == null) {
        // The widget's app was uninstalled or disabled, or it is waiting to be re-added after a restore.
        val waiting by app.kite.launcher.backup.WidgetRestore.pending.collectAsStateWithLifecycle()
        val restoreLabel = waiting.firstOrNull { it.id == widgetId }?.label
        val callbacks = ItemGestureCallbacks(
            onTap = restoreLabel?.let { { app.kite.launcher.backup.WidgetRestore.request(widgetId) } },
            onLongRelease = { actions.startResize(owner) },
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxSize().padding(4.dp).itemGestures(callbacks),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(if (restoreLabel != null) "Tap to restore $restoreLabel" else "Widget unavailable", style = MaterialTheme.typography.bodyMedium, maxLines = 2, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
            }
        }
        return
    }

    val currentItem by rememberUpdatedState(owner)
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
        update = {
            it.listener = listener
            it.stacked = owner.type == ItemType.Stack
        },
        modifier = Modifier.fillMaxSize().padding(4.dp),
    )
}

// ---------------------------------------------------------------- resizing

private enum class Edge { Left, Top, Right, Bottom }

/**
 * A resize in progress. The frame's edges ([left]…[bottom], px in page coordinates) follow the finger
 * exactly; [snapX]…[snapH] are the cells it will settle on when you let go.
 */
@Stable
private class ResizeSession(item: HomeItem, val cellW: Float, val cellH: Float) {
    val id = item.id
    var left by mutableFloatStateOf(item.x * cellW)
    var top by mutableFloatStateOf(item.y * cellH)
    var right by mutableFloatStateOf((item.x + item.w) * cellW)
    var bottom by mutableFloatStateOf((item.y + item.h) * cellH)
    var snapX by mutableIntStateOf(item.x)
    var snapY by mutableIntStateOf(item.y)
    var snapW by mutableIntStateOf(item.w)
    var snapH by mutableIntStateOf(item.h)

    /** The edge under your finger (the settle spring leaves it alone). */
    var held by mutableStateOf<Edge?>(null)
    val dragging: Boolean get() = held != null
    private var settling: Job? = null

    fun snapTo(x: Int, y: Int, w: Int, h: Int) {
        snapX = x
        snapY = y
        snapW = w
        snapH = h
    }

    /** Springs the frame onto its snapped cells. */
    fun settle(scope: CoroutineScope) {
        settling?.cancel()
        val from = floatArrayOf(left, top, right, bottom)
        val to = floatArrayOf(snapX * cellW, snapY * cellH, (snapX + snapW) * cellW, (snapY + snapH) * cellH)
        settling = scope.launch {
            Animatable(0f).animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 380f)) {
                val t = value
                if (held != Edge.Left) left = from[0] + (to[0] - from[0]) * t
                if (held != Edge.Top) top = from[1] + (to[1] - from[1]) * t
                if (held != Edge.Right) right = from[2] + (to[2] - from[2]) * t
                if (held != Edge.Bottom) bottom = from[3] + (to[3] - from[3]) * t
            }
        }
    }
}

/** Sizes and places the item from the session's live pixels (read at layout time, so dragging never recomposes it). */
private fun Modifier.liveFrame(s: ResizeSession) = layout { measurable, _ ->
    val w = (s.right - s.left).roundToInt().coerceAtLeast(1)
    val h = (s.bottom - s.top).roundToInt().coerceAtLeast(1)
    val p = measurable.measure(Constraints.fixed(w, h))
    layout(w, h) { p.place(s.left.roundToInt(), s.top.roundToInt()) }
}

/** Past a limit the edge still gives a little, with growing resistance (at most [limit] px). */
private fun rubber(v: Float, lo: Float, hi: Float, limit: Float): Float = when {
    v > hi -> hi + limit * (1f - 1f / (1f + (v - hi) / limit))
    v < lo -> lo - limit * (1f - 1f / (1f + (lo - v) / limit))
    else -> v
}

private fun resizeSpecFor(item: HomeItem, widgets: Widgets, cellWpx: Float, cellHpx: Float, cols: Int, rows: Int): ResizeSpec {
    fun childSpec(c: StackChild) =
        if (c.type == ItemType.Widget) widgets.resizeSpec(widgets.info(c.widgetId), item.w, item.h, cellWpx, cellHpx, cols, rows)
        else builtinSpec(c.type, item.w, item.h, cols, rows)
    return when (item.type) {
        // Folders can grow into a panel whose apps open with one tap.
        ItemType.Folder -> ResizeSpec(1, 1, minOf(4, cols), minOf(4, rows))
        ItemType.App, ItemType.Shortcut -> ResizeSpec(1, 1, 1, 1)
        // A stack can only take sizes every widget in it allows.
        else -> item.asStackChildren.map(::childSpec).reduceOrNull { a, b -> a.and(b, item.w, item.h) } ?: ResizeSpec(item.w, item.h, item.w, item.h)
    }
}

/** Stack actions in the long-press toolbar. */
private class StackMenu(
    val isStack: Boolean,
    /** What the stack shows now ("Calendar"), for "Remove Calendar". */
    val shownLabel: String,
    val onAdd: () -> Unit,
    val onEdit: () -> Unit,
    val onRemoveShown: () -> Unit,
    val onUnstack: () -> Unit,
)

@Composable
private fun ResizeFrame(
    item: HomeItem,
    session: ResizeSession,
    spec: ResizeSpec,
    cols: Int,
    rows: Int,
    fits: (Int, Int, Int, Int) -> Boolean,
    onCommit: (Int, Int, Int, Int) -> Unit,
    onRemove: () -> Unit,
    stack: StackMenu?,
    /** Trims the empty space a widget leaves around what it draws (null when there is none). */
    onFit: (() -> Unit)?,
    onDone: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val cw = session.cellW
    val ch = session.cellH
    val pageW = cw * cols
    val pageH = ch * rows
    val fitsNow by rememberUpdatedState(fits)
    val commit by rememberUpdatedState(onCommit)
    val current by rememberUpdatedState(item)
    val specNow by rememberUpdatedState(spec)

    // A handle near the screen edge must never turn into "back" (which would end the resize mid-drag).
    BackHandler(enabled = session.dragging) {}

    // The saved layout changed under us (or caught up differently): settle onto it.
    LaunchedEffect(item.x, item.y, item.w, item.h) {
        if (!session.dragging && (session.snapX != item.x || session.snapY != item.y || session.snapW != item.w || session.snapH != item.h)) {
            session.snapTo(item.x, item.y, item.w, item.h)
            session.settle(scope)
        }
    }

    // Per drag: the cell range the dragged edge may snap to (nothing pushes neighbours), and where it started.
    val range = remember { IntArray(2) }
    val base = remember { IntArray(4) }
    val startEdge = remember { FloatArray(1) }

    fun begin(edge: Edge) {
        val sp = specNow
        val x = session.snapX
        val y = session.snapY
        val w = session.snapW
        val h = session.snapH
        base[0] = x
        base[1] = y
        base[2] = w
        base[3] = h
        when (edge) {
            Edge.Right -> {
                var maxW = w
                while (maxW + 1 <= minOf(sp.maxW, cols - x) && fitsNow(x, y, maxW + 1, h)) maxW++
                range[0] = x + minOf(sp.minW, w)
                range[1] = x + maxW
                startEdge[0] = session.right
            }
            Edge.Left -> {
                val r = x + w
                var minX = x
                while (minX - 1 >= maxOf(0, r - sp.maxW) && fitsNow(minX - 1, y, r - minX + 1, h)) minX--
                range[0] = minX
                range[1] = r - minOf(sp.minW, w)
                startEdge[0] = session.left
            }
            Edge.Bottom -> {
                var maxH = h
                while (maxH + 1 <= minOf(sp.maxH, rows - y) && fitsNow(x, y, w, maxH + 1)) maxH++
                range[0] = y + minOf(sp.minH, h)
                range[1] = y + maxH
                startEdge[0] = session.bottom
            }
            Edge.Top -> {
                val b = y + h
                var minY = y
                while (minY - 1 >= maxOf(0, b - sp.maxH) && fitsNow(x, minY - 1, w, b - minY + 1)) minY--
                range[0] = minY
                range[1] = b - minOf(sp.minH, h)
                startEdge[0] = session.top
            }
        }
        session.held = edge
    }

    fun move(edge: Edge, delta: Offset) {
        if (session.held != edge) return
        val horizontal = edge == Edge.Left || edge == Edge.Right
        val cell = if (horizontal) cw else ch
        val raw = startEdge[0] + if (horizontal) delta.x else delta.y
        val e = rubber(raw, range[0] * cell, range[1] * cell, cell * 0.28f)
        val snapped = (e / cell).roundToInt().coerceIn(range[0], range[1])
        val x = base[0]
        val y = base[1]
        val w = base[2]
        val h = base[3]
        when (edge) {
            Edge.Left -> session.left = e
            Edge.Right -> session.right = e
            Edge.Top -> session.top = e
            Edge.Bottom -> session.bottom = e
        }
        val next = when (edge) {
            Edge.Left -> intArrayOf(snapped, y, x + w - snapped, h)
            Edge.Right -> intArrayOf(x, y, snapped - x, h)
            Edge.Top -> intArrayOf(x, snapped, w, y + h - snapped)
            Edge.Bottom -> intArrayOf(x, y, w, snapped - y)
        }
        if (next[0] != session.snapX || next[1] != session.snapY || next[2] != session.snapW || next[3] != session.snapH) {
            session.snapTo(next[0], next[1], next[2], next[3])
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
    }

    fun end(edge: Edge) {
        if (session.held != edge) return
        session.held = null
        val it = current
        if (session.snapX != it.x || session.snapY != it.y || session.snapW != it.w || session.snapH != it.h) {
            commit(session.snapX, session.snapY, session.snapW, session.snapH)
        }
        session.settle(scope)
    }

    // Where it will snap to: a dashed outline that glides from cell to cell while you drag.
    val snapSpring = spring<Float>(dampingRatio = 0.8f, stiffness = 520f)
    val sl = animateFloatAsState(session.snapX * cw, snapSpring, label = "snapL")
    val st = animateFloatAsState(session.snapY * ch, snapSpring, label = "snapT")
    val sr = animateFloatAsState((session.snapX + session.snapW) * cw, snapSpring, label = "snapR")
    val sb = animateFloatAsState((session.snapY + session.snapH) * ch, snapSpring, label = "snapB")
    val outline = animateFloatAsState(if (session.dragging) 1f else 0f, spring(stiffness = 400f), label = "snapOutline")
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val a = outline.value
                if (a < 0.01f) return@drawBehind
                val inset = 4.dp.toPx()
                val tl = Offset(sl.value + inset, st.value + inset)
                val box = Size(sr.value - sl.value - inset * 2, sb.value - st.value - inset * 2)
                if (box.width <= 0f || box.height <= 0f) return@drawBehind
                val r = CornerRadius(20.dp.toPx())
                drawRoundRect(Color.White.copy(alpha = 0.10f * a), tl, box, r)
                drawRoundRect(
                    Color.White.copy(alpha = 0.75f * a), tl, box, r,
                    style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))),
                )
            },
    )
    // The frame itself, hugging the live edges.
    Box(
        Modifier
            .liveFrame(session)
            .padding(2.dp)
            .border(2.dp, cs.primary, RoundedCornerShape(20.dp)),
    )
    if (spec.horizontal) {
        ResizeHandle(Edge.Left, session, pageW, pageH, ::begin, ::move, ::end)
        ResizeHandle(Edge.Right, session, pageW, pageH, ::begin, ::move, ::end)
    }
    if (spec.vertical) {
        ResizeHandle(Edge.Top, session, pageW, pageH, ::begin, ::move, ::end)
        ResizeHandle(Edge.Bottom, session, pageW, pageH, ::begin, ::move, ::end)
    }

    // Toolbar above the frame (or below it near the top), clear of the handles.
    var bar by remember { mutableStateOf(IntSize.Zero) }
    Surface(
        shape = CircleShape,
        color = cs.surfaceContainerHigh,
        shadowElevation = 6.dp,
        modifier = Modifier
            .offset {
                val gap = 30.dp.toPx()
                val x = ((session.left + session.right) / 2f - bar.width / 2f).coerceIn(0f, (pageW - bar.width).coerceAtLeast(0f))
                val above = session.top - gap - bar.height
                val y = (if (above >= 0f) above else session.bottom + gap).coerceIn(0f, (pageH - bar.height).coerceAtLeast(0f))
                IntOffset(x.roundToInt(), y.roundToInt())
            }
            .onSizeChanged { bar = it },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (stack?.isStack == true) {
                // On a stack, "Remove" asks which: the widget showing now, or the whole stack. (It used to remove
                // the whole stack at once, and taking out one widget was hidden two taps deep under "Stack".)
                var ask by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { ask = true }) {
                        Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Remove", modifier = Modifier.padding(start = 6.dp))
                    }
                    DropdownMenu(expanded = ask, onDismissRequest = { ask = false }) {
                        DropdownMenuItem(
                            text = { Text("Remove ${stack.shownLabel}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = null) },
                            onClick = {
                                ask = false
                                stack.onRemoveShown()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Remove whole stack", color = cs.error) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = cs.error) },
                            onClick = {
                                ask = false
                                onRemove()
                            },
                        )
                    }
                }
            } else {
                TextButton(onClick = onRemove) {
                    Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Remove", modifier = Modifier.padding(start = 6.dp))
                }
            }
            if (stack != null) StackButton(stack)
            if (onFit != null) {
                TextButton(onClick = onFit) {
                    Icon(Icons.Outlined.FitScreen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Fit", modifier = Modifier.padding(start = 6.dp))
                }
            }
            TextButton(onClick = onDone) {
                Icon(Icons.Outlined.Done, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Done", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun StackButton(menu: StackMenu) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { if (menu.isStack) open = true else menu.onAdd() }) {
            Icon(Icons.Outlined.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(if (menu.isStack) "Stack" else "Stack widgets", modifier = Modifier.padding(start = 6.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Add to stack") },
                leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                onClick = {
                    open = false
                    menu.onAdd()
                },
            )
            DropdownMenuItem(
                text = { Text("Edit stack") },
                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                onClick = {
                    open = false
                    menu.onEdit()
                },
            )
            DropdownMenuItem(
                text = { Text("Unstack") },
                leadingIcon = { Icon(Icons.Outlined.ViewAgenda, contentDescription = null) },
                onClick = {
                    open = false
                    menu.onUnstack()
                },
            )
        }
    }
}

/**
 * One resize handle: a 48 dp touch target on the frame's edge, kept inside the page and excluded from the
 * system back gesture. The finger is tracked in root coordinates, so the edge follows it pixel for pixel.
 */
@Composable
private fun ResizeHandle(
    edge: Edge,
    session: ResizeSession,
    pageW: Float,
    pageH: Float,
    onStart: (Edge) -> Unit,
    onMove: (Edge, Offset) -> Unit,
    onEnd: (Edge) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val start by rememberUpdatedState(onStart)
    val move by rememberUpdatedState(onMove)
    val end by rememberUpdatedState(onEnd)
    val coords = remember { CoordsHolder() }
    val touch = 48.dp
    fun centre(): Offset = when (edge) {
        Edge.Left -> Offset(session.left, (session.top + session.bottom) / 2f)
        Edge.Right -> Offset(session.right, (session.top + session.bottom) / 2f)
        Edge.Top -> Offset((session.left + session.right) / 2f, session.top)
        Edge.Bottom -> Offset((session.left + session.right) / 2f, session.bottom)
    }
    fun Density.box(): Offset {
        val half = touch.toPx() / 2f
        val inset = 2.dp.toPx()
        val c = centre()
        return Offset(
            c.x.coerceIn(half + inset, (pageW - half - inset).coerceAtLeast(half + inset)),
            c.y.coerceIn(half + inset, (pageH - half - inset).coerceAtLeast(half + inset)),
        )
    }
    Box(
        Modifier
            .offset {
                val b = box()
                IntOffset((b.x - touch.toPx() / 2f).roundToInt(), (b.y - touch.toPx() / 2f).roundToInt())
            }
            .size(touch)
            .onGloballyPositioned { coords.value = it }
            .systemGestureExclusion()
            .pointerInput(edge) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val origin = coords.toRoot(down.position)
                    start(edge)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            move(edge, coords.toRoot(change.position) - origin)
                        }
                    } finally {
                        end(edge)
                    }
                }
            }
            .drawBehind {
                // The dot sits on the frame's edge, even when the touch target is pushed inwards.
                val half = size.width / 2f
                val r = (if (session.held == edge) 11.dp else 9.dp).toPx()
                val c = centre() - box() + Offset(half, half)
                val dot = Offset(c.x.coerceIn(r, size.width - r), c.y.coerceIn(r, size.height - r))
                drawCircle(Color.Black.copy(alpha = 0.18f), r + 2.dp.toPx(), dot)
                drawCircle(cs.primary, r, dot)
                drawCircle(cs.onPrimary, r, dot, style = Stroke(2.dp.toPx()))
            },
    )
}

// ---------------------------------------------------------------- stacks

/** Which stack sheet is open, for which home item. */
private data class StackSheetRequest(val id: Long, val edit: Boolean)

@Composable
private fun StackSheets(
    req: StackSheetRequest,
    items: List<HomeItem>,
    cellWpx: Float,
    cellHpx: Float,
    cols: Int,
    rows: Int,
    binder: WidgetBinder,
    onClose: (StackSheetRequest?) -> Unit,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val item = items.firstOrNull { it.id == req.id }?.takeIf { it.type.isWidgetLike }
    if (item == null) {
        LaunchedEffect(Unit) { onClose(null) }
        return
    }
    fun added(child: StackChild) {
        HomeEditor.scope.launch { HomeEditor.addToStack(context.kite, item.id, child) }
    }
    if (req.edit && item.type == ItemType.Stack) {
        EditStackSheet(
            children = item.stackChildren,
            shown = item.stackIndex,
            onChange = { list, index -> HomeEditor.scope.launch { HomeEditor.editStack(context.kite, item.id, list, index) } },
            onAdd = { onClose(req.copy(edit = false)) },
            onDismiss = { onClose(null) },
        )
    } else {
        AddToStackSheet(
            w = item.w,
            h = item.h,
            have = item.asStackChildren,
            cellWidthPx = cellWpx,
            cellHeightPx = cellHpx,
            cols = cols,
            rows = rows,
            onPickBuiltin = { type ->
                onClose(null)
                onFinish()
                added(StackChild(type))
            },
            onPick = { info ->
                onClose(null)
                onFinish()
                binder.bind(info) { id -> added(StackChild(ItemType.Widget, id)) }
            },
            onDismiss = { onClose(null) },
        )
    }
}
