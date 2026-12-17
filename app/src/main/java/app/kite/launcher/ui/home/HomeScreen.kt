package app.kite.launcher.ui.home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import app.kite.launcher.data.SearchBarStyle
import androidx.compose.ui.unit.Dp
import app.kite.launcher.ui.fluid.gooSupported
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.kite.launcher.DockSlot
import app.kite.launcher.PlacedItem
import app.kite.launcher.data.Settings
import app.kite.launcher.system.SystemActions
import app.kite.launcher.ui.components.AppTile
import app.kite.launcher.ui.drawer.DrawerController
import app.kite.launcher.ui.fluid.LocalFluid
import app.kite.launcher.ui.fluid.liquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Soft scrims that keep white text readable on bright wallpapers without hiding them. They're drawn full screen
 * under the home screen rather than inside it: the home screen shrinks as the drawer opens and slides in after
 * unlocking, and a scrim moving with it left a bright, unshaded strip of wallpaper along the screen's edges.
 */
@Composable
fun HomeScrim(darkText: Boolean, alpha: () -> Float, modifier: Modifier = Modifier) {
    if (darkText) return
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer {
                this.alpha = alpha()
                // One rectangle: fade it directly. Left to the default, every frame of a drawer or search swipe went
                // through a full-screen offscreen buffer, and allocating that buffer dropped the first frame.
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.2f),
                    0.25f to Color.Transparent,
                    0.7f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.28f),
                ),
            ),
    )
}

/** Under Quiet mode's text: the wallpaper's own deep (or pale) shade, a little stronger at the top and bottom where most words are. */
@Composable
fun QuietScrim(ink: app.kite.launcher.data.QuietInk, alpha: () -> Float) {
    val strong = ink.veil.copy(alpha = (ink.veilAlpha + 0.10f).coerceAtMost(0.86f))
    val brush = remember(ink) { Brush.verticalGradient(0f to strong, 0.5f to ink.veil.copy(alpha = ink.veilAlpha), 1f to strong) }
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val a = alpha()
        if (a > 0f) drawRect(brush, alpha = a)
    }
}

@Composable
fun HomeScreen(
    workspace: List<PlacedItem>,
    dock: List<DockSlot>,
    settings: Settings,
    darkText: Boolean,
    geometry: HomeGeometry,
    drag: DragState,
    resizingId: Long?,
    actions: HomeActions,
    pager: PagerState,
    modifier: Modifier = Modifier,
) {
    val fg = if (darkText) Color(0xE6000000) else Color.White
    val shadow = if (darkText) null else Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 10f)

    CompositionLocalProvider(LocalContentColor provides fg) {
        Box(modifier.fillMaxSize()) {
            // The text scrims are drawn by HomeScrim, outside this (scaled and sliding) layer.
            val window = app.kite.launcher.ui.adaptive.LocalWindowLayout.current
            val tabletop = window.tabletop
            val bookFold = window.bookFold
            val density = LocalDensity.current
            if (settings.quietMode) {
                QuietHome(workspace, dock, settings, actions)
            } else if (tabletop != null) {
                // Half-folded like a laptop: the grid stays on the upper half, dock and search bar on the lower half.
                val statusTop = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(density)
                val upper = with(density) { (tabletop.top - statusTop).coerceAtLeast(0f).toDp() } - 12.dp
                val foldGap = with(density) { (tabletop.bottom - tabletop.top).toDp() } + 24.dp
                Column(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    Workspace(
                        items = workspace,
                        settings = settings,
                        textColor = fg,
                        shadow = shadow,
                        geometry = geometry,
                        drag = drag,
                        resizingId = resizingId,
                        actions = actions,
                        pager = pager,
                        modifier = Modifier
                            .height(upper.coerceAtLeast(120.dp))
                            .padding(horizontal = 8.dp),
                    )
                    Spacer(Modifier.height(foldGap))
                    Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                        PageIndicator(pager, fg)
                        Dock(dock, settings, geometry, drag, actions)
                        if (settings.showSearchBar) HomeSearchBar(settings, actions, wide = window.wide)
                    }
                }
            } else if (window.compactHeight) {
                // A phone on its side: the dock moves to a column at the side so the grid keeps its height. The
                // search bar steps aside too (swipe down still opens search).
                Row(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    Column(Modifier.weight(1f).fillMaxSize()) {
                        Workspace(
                            items = workspace,
                            settings = settings.copy(homeLabels = settings.homeLabels && window.heightDp >= 400f),
                            textColor = fg,
                            shadow = shadow,
                            geometry = geometry,
                            drag = drag,
                            resizingId = resizingId,
                            actions = actions,
                            pager = pager,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                        )
                        PageIndicator(pager, fg)
                    }
                    Dock(dock, settings, geometry, drag, actions, vertical = true)
                }
            } else Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Workspace(
                    items = workspace,
                    settings = settings,
                    textColor = fg,
                    shadow = shadow,
                    geometry = geometry,
                    drag = drag,
                    resizingId = resizingId,
                    actions = actions,
                    pager = pager,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
                PageIndicator(pager, fg)
                // Unfolded like a book: the dock splits either side of the fold and the search bar keeps to one page.
                val foldGap = bookFold?.let { with(density) { (it.right - it.left).toDp() } + 32.dp }
                Dock(dock, settings, geometry, drag, actions, foldGap = foldGap)
                if (settings.showSearchBar) {
                    val endRoom = bookFold?.let { with(density) { window.widthDp.dp - it.left.toDp() } } ?: 0.dp
                    HomeSearchBar(settings, actions, Modifier.padding(end = endRoom), wide = window.wide && bookFold == null)
                } else {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

/** The home search bar with its long-press style menu. On big screens it keeps to a comfortable width. */
@Composable
private fun HomeSearchBar(settings: Settings, actions: HomeActions, modifier: Modifier = Modifier, wide: Boolean = false) {
    var barMenu by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        PixelSearchBar(
            onSearch = actions::openSearch,
            onVoice = actions::voiceSearch,
            onLens = if (actions.hasLens) actions::lens else null,
            style = settings.searchBarStyle,
            onLongPress = { barMenu = true },
            modifier = Modifier
                .then(if (wide) Modifier.widthIn(max = 640.dp) else Modifier)
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        )
        if (barMenu) {
            SearchBarMenu(
                current = settings.searchBarStyle,
                onStyle = { actions.setSearchBarStyle(it) },
                onRemove = {
                    barMenu = false
                    actions.hideSearchBar()
                },
                onDismiss = { barMenu = false },
            )
        }
    }
}

/**
 * Pinned apps plus, in empty slots, apps you're likely to open next (outlined, like on Pixel). A row under the
 * grid; a column at the side on a phone held sideways ([vertical]); split in two around a book fold ([foldGap]).
 */
@Composable
private fun Dock(
    slots: List<DockSlot>,
    settings: Settings,
    geometry: HomeGeometry,
    drag: DragState,
    actions: HomeActions,
    vertical: Boolean = false,
    foldGap: Dp? = null,
) {
    val iconSize = settings.iconSize.dp.dp
    SideEffect { geometry.dockSlots = slots.size }
    val liquid = LocalFluid.current && gooSupported && android.os.Build.VERSION.SDK_INT >= 31
    val glass = app.kite.launcher.ui.fluid.LocalGlass.current.on
    val platter = androidx.compose.foundation.shape.RoundedCornerShape(30.dp)
    // On a wide screen the dock keeps its icons together in the middle instead of spreading them edge to edge.
    val outer = when {
        vertical -> Modifier.fillMaxHeight()
        foldGap != null -> Modifier
        else -> Modifier
            .fillMaxWidth()
            .wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = (iconSize + 72.dp) * slots.size.coerceAtLeast(1) + 16.dp)
    }
    if (!vertical && foldGap == null) {
        PlatterDock(slots, settings, geometry, drag, actions, liquid, glass, outer)
        return
    }
    Box(outer) {
        // Liquid Glass: the dock sits on a glass platter (one each side of a fold).
        if (glass && foldGap == null) {
            Box(
                Modifier
                    .matchParentSize()
                    .padding(horizontal = if (vertical) 2.dp else 12.dp, vertical = if (vertical) 12.dp else 2.dp)
                    .liquidGlass(platter, fill = 0.2f, rim = 0.6f),
            )
        }
        if (liquid) DockLiquid(drag, geometry, iconSize, Modifier.matchParentSize())
        val report = Modifier.onGloballyPositioned { geometry.dock = it.boundsInRoot() }
        when {
            vertical -> Column(
                report
                    .fillMaxHeight()
                    .width(iconSize + 28.dp)
                    .padding(vertical = 8.dp),
            ) {
                slots.forEachIndexed { i, slot ->
                    DockCell(i, slot, settings, geometry, drag, actions, liquid, Modifier.weight(1f).fillMaxWidth())
                }
            }
            foldGap != null -> Row(report.fillMaxWidth().padding(horizontal = 8.dp)) {
                val half = (slots.size + 1) / 2
                listOf(0 until half, half until slots.size).forEachIndexed { side, range ->
                    if (side == 1) Spacer(Modifier.width(foldGap))
                    Row(
                        Modifier
                            .weight(1f)
                            .then(if (glass) Modifier.liquidGlass(platter, fill = 0.2f, rim = 0.6f) else Modifier),
                    ) {
                        for (i in range) {
                            DockCell(i, slots[i], settings, geometry, drag, actions, liquid, Modifier.weight(1f).height(iconSize + 24.dp))
                        }
                    }
                }
            }
            else -> Row(report.fillMaxWidth().padding(horizontal = 8.dp)) {
                slots.forEachIndexed { i, slot ->
                    DockCell(i, slot, settings, geometry, drag, actions, liquid, Modifier.weight(1f).height(iconSize + 24.dp))
                }
            }
        }
    }
}

/**
 * The phone dock, laid out like iOS: one glass platter inset from the screen edges, with the same breathing room
 * above, below and either side of the icons, and the icons evenly spread inside it. The icons shrink a little
 * when six large ones wouldn't otherwise fit, rather than running into the platter's rounded ends.
 */
@Composable
private fun PlatterDock(
    slots: List<DockSlot>,
    settings: Settings,
    geometry: HomeGeometry,
    drag: DragState,
    actions: HomeActions,
    liquid: Boolean,
    glass: Boolean,
    outer: Modifier,
) {
    val count = slots.size.coerceAtLeast(1)
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    androidx.compose.foundation.layout.BoxWithConstraints(outer.padding(horizontal = 10.dp)) {
        // As many slots as the grid has columns, on a dock that spans the screen: the icons sit exactly under the
        // grid's columns (the grid is inset 8 dp from the screen, the platter 10 dp). Spaced inside the platter
        // instead, they were ~9 dp off the icons above them.
        val alignToGrid = count == settings.homeColumns && maxWidth + 20.dp >= screenW - 1.dp
        val inner = if (alignToGrid) (-2).dp else 10.dp // platter edge to the first and last icon's cell
        val gap = 6.dp // least room between two icons
        val fit = (maxWidth - inner * 2) / count - gap
        val icon = minOf(settings.iconSize.dp.dp, fit).coerceAtLeast(36.dp)
        val padV = 8.dp // plus AppTile's own 8 dp: 16 dp of glass above and below each icon
        val height = icon + 16.dp + padV * 2
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(minOf(height / 2, 34.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(height)
                // Clear glass: what's behind bends at the rim, with only a breath of frost on top.
                .then(if (glass) Modifier.liquidGlass(shape, fill = 0.07f, rim = 0.75f) else Modifier),
        ) {
            if (liquid) DockLiquid(drag, geometry, icon, Modifier.matchParentSize())
            Row(
                Modifier
                    .onGloballyPositioned { geometry.dock = it.boundsInRoot() }
                    .fillMaxSize()
                    .then(
                        if (inner >= 0.dp) Modifier.padding(horizontal = inner)
                        else Modifier.layout { m, c ->
                            // Reach a little past the platter's sides (padding can't be negative).
                            val extra = (-inner).roundToPx()
                            val w = c.maxWidth + extra * 2
                            val p = m.measure(c.copy(minWidth = w, maxWidth = w))
                            layout(c.maxWidth, p.height) { p.place(-extra, 0) }
                        },
                    )
                    .padding(vertical = padV),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                slots.forEachIndexed { i, slot ->
                    DockCell(i, slot, settings, geometry, drag, actions, liquid, Modifier.weight(1f).fillMaxHeight(), iconOverride = icon)
                }
            }
        }
    }
}

@Composable
private fun DockCell(
    index: Int,
    slot: DockSlot,
    settings: Settings,
    geometry: HomeGeometry,
    drag: DragState,
    actions: HomeActions,
    liquid: Boolean,
    modifier: Modifier,
    iconOverride: Dp? = null,
) {
    val iconSize = iconOverride ?: settings.iconSize.dp.dp
    val draggedSlot = (drag.payload as? DragPayload.FromDock)?.slot
    androidx.compose.runtime.DisposableEffect(index) { onDispose { geometry.dockSlotRects.remove(index) } }
    Box(
        modifier.onGloballyPositioned { geometry.dockSlotRects[index] = it.boundsInRoot() },
        contentAlignment = Alignment.Center,
    ) {
        if (!liquid) DockHover(drag, geometry, index, iconSize.value)
        if (slot.folderName != null) {
            DockFolderTile(index, slot.folderName, slot.folderApps, settings, actions, iconOverride)
            return@Box
        }
        val app = slot.app ?: return@Box
        AppTile(
            app = app,
            iconSize = iconSize,
            themed = settings.themedIcons,
            showLabel = false,
            suggested = slot.suggested,
            onClick = { bounds -> actions.launch(app, bounds) },
            onLongClick = { actions.dockMenu(index, app, slot.suggested) },
            onDragStart = { root, size ->
                actions.beginDrag(DragPayload.FromDock(index, app, slot.suggested), root, Offset(size.width / 2, size.height / 2), size)
            },
            onDrag = actions::dragTo,
            onDragEnd = actions::endDrag,
            modifier = Modifier.graphicsLayer { alpha = if (draggedSlot == index) 0.2f else 1f },
        )
    }
}

@Composable
private fun DockHover(drag: DragState, geometry: HomeGeometry, slot: Int, iconDp: Float) {
    if (!drag.active || drag.target(geometry) != DropTarget.Dock(slot)) return
    Box(
        Modifier
            .size((iconDp + 16f).dp)
            .background(LocalContentColor.current.copy(alpha = 0.2f), CircleShape),
    )
}

/**
 * The home search bar, in the style you pick (long-press it): Glass, Solid, Outline, Rainbow (Google colours
 * flowing round the rim) or Compact (a small centred pill). Your search app's icon on the left, voice and
 * Lens on the right.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PixelSearchBar(
    onSearch: () -> Unit,
    onVoice: () -> Unit,
    onLens: (() -> Unit)?,
    modifier: Modifier = Modifier,
    style: SearchBarStyle = SearchBarStyle.Glass,
    onLongPress: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val iconPx = with(LocalDensity.current) { 28.dp.roundToPx() }
    val searchIcon by produceState<ImageBitmap?>(null) {
        value = withContext(Dispatchers.IO) { SystemActions.searchAppIcon(context, iconPx) }
    }
    val cs = MaterialTheme.colorScheme
    val onWallpaper = LocalContentColor.current
    val compact = style == SearchBarStyle.Compact
    val shape = CircleShape
    val tint = when (style) {
        SearchBarStyle.Solid -> cs.primary
        else -> onWallpaper
    }
    val look = when (style) {
        SearchBarStyle.Glass, SearchBarStyle.Compact -> Modifier.liquidGlass(shape, fill = 0.22f, rim = 0.6f)
        SearchBarStyle.Solid -> Modifier.shadow(6.dp, shape).clip(shape).background(cs.surfaceContainerHigh)
        SearchBarStyle.Outline -> Modifier.clip(shape).border(1.5.dp, onWallpaper.copy(alpha = 0.7f), shape)
        SearchBarStyle.Rainbow -> Modifier
            .liquidGlass(shape, fill = 0.16f, rim = 0f)
            .border(2.dp, Brush.sweepGradient(listOf(Color(0xFF4285F4), Color(0xFFEA4335), Color(0xFFFBBC05), Color(0xFF34A853), Color(0xFF4285F4))), shape)
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .then(if (compact) Modifier.fillMaxWidth(0.5f) else Modifier.fillMaxWidth())
                .height(if (compact) 46.dp else if (style == SearchBarStyle.Outline) 52.dp else 58.dp)
                .then(look)
                .combinedClickable(onClick = onSearch, onLongClick = onLongPress, onLongClickLabel = "Search bar style")
                .padding(start = if (compact) 12.dp else 16.dp, end = 6.dp),
        ) {
            val icon = searchIcon
            if (icon != null) {
                Image(icon, contentDescription = "Search", modifier = Modifier.size(if (compact) 24.dp else 28.dp))
            } else {
                Icon(Icons.Rounded.Search, contentDescription = "Search", tint = cs.primary, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.weight(1f))
            // No voice app (phones without Google): no mic, rather than a button that can't do anything.
            val hasVoice = remember { SystemActions.hasVoiceSearch(context) }
            if (hasVoice) {
                IconButton(onClick = onVoice) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Voice search", tint = tint)
                }
            }
            if (onLens != null && !compact) {
                IconButton(onClick = onLens) {
                    Icon(Icons.Outlined.CenterFocusWeak, contentDescription = "Search with your camera", tint = tint)
                }
            }
        }
    }
}

/** Long-press menu for the search bar: pick a style, or take the bar off the home screen. */
@Composable
private fun SearchBarMenu(current: SearchBarStyle, onStyle: (SearchBarStyle) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    androidx.compose.ui.window.Popup(
        alignment = Alignment.BottomCenter,
        offset = androidx.compose.ui.unit.IntOffset(0, with(LocalDensity.current) { (-84).dp.roundToPx() }),
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .shadow(16.dp, RoundedCornerShape(28.dp))
                .clip(RoundedCornerShape(28.dp))
                .background(cs.surfaceContainerHigh)
                .padding(16.dp),
        ) {
            Text("Search bar style", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
            Row(Modifier.padding(top = 10.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchBarStyle.entries.forEach { st ->
                    val selected = st == current
                    Text(
                        st.label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        color = if (selected) cs.onPrimary else cs.onSurface,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) cs.primary else cs.surfaceContainerHighest)
                            .clickable { onStyle(st) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(top = 12.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, tint = cs.error, modifier = Modifier.size(18.dp))
                Text("Remove from home screen", style = MaterialTheme.typography.bodyMedium, color = cs.error, modifier = Modifier.padding(start = 8.dp))
            }
            Text(
                "Bring it back in Settings → Home screen → Search bar",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/**
 * Home-screen gestures on empty space: swipe up opens the drawer (following your finger), swipe down runs
 * the configured action, tap ends editing, double-tap locks (optional), long-press opens the home menu.
 */
@Composable
fun Modifier.homeGestures(
    drawer: DrawerController,
    doubleTapEnabled: Boolean,
    onSwipeDown: () -> Unit,
    onTap: () -> Unit,
    onDoubleTap: () -> Unit,
    onLongPress: () -> Unit,
): Modifier {
    val swipeDown by rememberUpdatedState(onSwipeDown)
    val tap by rememberUpdatedState(onTap)
    val doubleTap by rememberUpdatedState(onDoubleTap)
    val longPress by rememberUpdatedState(onLongPress)
    return this
        .pointerInput(drawer) {
            val tracker = VelocityTracker()
            var direction = 0
            var travelled = 0f
            var began = 0L
            var last = 0L
            detectVerticalDragGestures(
                onDragStart = {
                    tracker.resetTracking()
                    direction = 0
                    travelled = 0f
                    began = 0L
                },
                onDragEnd = {
                    var velocity = tracker.calculateVelocity().y
                    // A quick flick while a frame is late leaves too few samples to measure, and the speed comes out as
                    // nothing. Then the whole swipe's own speed counts, or the drawer would fall shut again.
                    val took = last - began
                    if (kotlin.math.abs(velocity) < drawer.flingThreshold && took in 1..400 && kotlin.math.abs(travelled) > 48.dp.toPx()) velocity = travelled * 1000f / took
                    when (direction) {
                        1 -> drawer.settle(velocity, openFrom = 0.33f)
                        -1 -> if (velocity > 1200f) swipeDown()
                    }
                },
                onDragCancel = { if (direction == 1) drawer.settle(0f) },
            ) { change, dy ->
                change.consume()
                if (began == 0L) began = change.previousUptimeMillis
                last = change.uptimeMillis
                travelled += dy
                // Touches that arrived between two frames are folded into one event; they all count for the speed.
                change.historical.forEach { tracker.addPosition(it.uptimeMillis, Offset(0f, travelled - (change.position.y - it.position.y))) }
                tracker.addPosition(change.uptimeMillis, Offset(0f, travelled))
                if (direction == 0) direction = if (dy < 0f) 1 else -1
                if (direction == 1) drawer.dragBy(dy)
                // As soon as the swipe is clear, not when the finger lifts: waiting for that felt like a delay.
                if (direction == -1 && travelled > 40.dp.toPx()) {
                    direction = SWIPE_DONE
                    swipeDown()
                }
            }
        }
        .pointerInput(doubleTapEnabled) {
            detectTapGestures(
                onTap = { tap() },
                onDoubleTap = if (doubleTapEnabled) ({ _: Offset -> doubleTap() }) else null,
                onLongPress = {
                    app.kite.launcher.ui.fluid.HomePressPoint.last = it
                    longPress()
                },
            )
        }
}

/** This swipe has already done its job; the rest of it is ignored. */
private const val SWIPE_DONE = 2

/** Page dots: the current page stretches into a pill and slides with your finger. */
@Composable
private fun PageIndicator(pager: PagerState, color: Color) {
    val count = pager.pageCount
    if (count <= 1) {
        Spacer(Modifier.height(10.dp))
        return
    }
    if (LocalFluid.current && gooSupported && android.os.Build.VERSION.SDK_INT >= 31) {
        GooeyDots(pager, color)
        return
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp),
    ) {
        repeat(count) { i ->
            val position = pager.currentPage + pager.currentPageOffsetFraction
            val nearness = (1f - kotlin.math.abs(position - i)).coerceIn(0f, 1f)
            Box(
                Modifier
                    .height(6.dp)
                    .width(6.dp + 12.dp * nearness)
                    .background(color.copy(alpha = 0.45f + 0.5f * nearness), CircleShape),
            )
        }
    }
}

/**
 * Page dots that behave like liquid: the current-page drop slides between dots as you swipe, stretching
 * and melting into each one (metaball goo), instead of dots just changing size.
 */
@androidx.annotation.RequiresApi(31)
@Composable
private fun GooeyDots(pager: PagerState, color: Color) {
    val count = pager.pageCount
    val density = LocalDensity.current
    val dot = with(density) { 6.dp.toPx() }
    val gap = with(density) { 16.dp.toPx() }
    // One outline around the dots and the drop. This used to be real goo (blur, then sharpen), but at this size the
    // necks barely showed, and it ran a screen-wide blur on every frame of every page swipe.
    val blob = remember { androidx.compose.ui.graphics.Path() }
    androidx.compose.foundation.Canvas(
        Modifier
            .fillMaxWidth()
            .height(18.dp),
    ) {
        blob.rewind()
        val total = gap * (count - 1)
        val startX = size.width / 2 - total / 2
        val cy = size.height / 2
        for (i in 0 until count) blob.addOval(androidx.compose.ui.geometry.Rect(androidx.compose.ui.geometry.Offset(startX + gap * i, cy), dot / 2))
        val position = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, (count - 1).toFloat())
        val frac = position - kotlin.math.floor(position)
        // The drop stretches mid-swipe (a pill) and rounds up when it lands.
        val stretch = 1f + 1.6f * (1f - kotlin.math.abs(frac - 0.5f) * 2f).coerceIn(0f, 1f)
        val cx = startX + gap * position + app.kite.launcher.ui.fluid.FluidSensors.tilt.x * dot * 0.8f
        val w = dot * 1.5f * stretch
        val h = dot * 1.5f / kotlin.math.sqrt(stretch)
        blob.addRoundRect(
            androidx.compose.ui.geometry.RoundRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, androidx.compose.ui.geometry.CornerRadius(h / 2)),
        )
        drawPath(blob, color.copy(alpha = 0.85f))
    }
}

/**
 * Dragging over the dock: a drop of liquid follows your finger along the dock and melts into the slot
 * you'd drop into.
 */
@androidx.annotation.RequiresApi(31)
@Composable
private fun DockLiquid(drag: DragState, geometry: HomeGeometry, iconSize: Dp, modifier: Modifier) {
    val target = drag.target(geometry) as? DropTarget.Dock
    val over = drag.active && target != null
    val presence by androidx.compose.animation.core.animateFloatAsState(if (over) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 300f), label = "dockGoo")
    if (presence < 0.01f) return
    val color = Color.White
    val density = LocalDensity.current
    val blur = with(density) { 10.dp.toPx() }
    val r = with(density) { (iconSize / 2 + 8.dp).toPx() }
    val lastSlot = androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    if (target != null) lastSlot.intValue = target.slot
    androidx.compose.foundation.Canvas(modifier.graphicsLayer { renderEffect = app.kite.launcher.ui.fluid.gooEffect(blur, 0.32f) }) {
        val dock = geometry.dock
        val slotCenter = geometry.dockSlotCenter(lastSlot.intValue) - dock.topLeft
        // The drop runs along the dock: across a row, or down the side column.
        val finger = if (dock.height > dock.width) {
            androidx.compose.ui.geometry.Offset(size.width / 2, (drag.position.y - dock.top).coerceIn(0f, size.height))
        } else {
            androidx.compose.ui.geometry.Offset((drag.position.x - dock.left).coerceIn(0f, size.width), size.height / 2)
        }
        drawCircle(color, radius = r * presence, center = slotCenter)
        drawCircle(color, radius = r * 0.55f * presence, center = finger)
    }
}
