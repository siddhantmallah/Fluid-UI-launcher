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
import androidx.compose.foundation.layout.fillMaxSize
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
            if (!darkText) {
                // Soft scrims keep text readable on bright wallpapers without hiding them.
                Box(
                    Modifier
                        .fillMaxSize()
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
            if (settings.quietMode) {
                QuietHome(workspace, dock, actions, shadow)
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
                Dock(dock, settings, geometry, drag, actions)
                if (settings.showSearchBar) {
                    var barMenu by remember { mutableStateOf(false) }
                    Box {
                        PixelSearchBar(
                            onSearch = actions::openSearch,
                            onVoice = actions::voiceSearch,
                            onLens = if (actions.hasLens) actions::lens else null,
                            style = settings.searchBarStyle,
                            onLongPress = { barMenu = true },
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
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
                } else {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

/** Pinned apps plus, in empty slots, apps you're likely to open next (outlined, like on Pixel). */
@Composable
private fun Dock(slots: List<DockSlot>, settings: Settings, geometry: HomeGeometry, drag: DragState, actions: HomeActions) {
    val iconSize = settings.iconSize.dp.dp
    val draggedSlot = (drag.payload as? DragPayload.FromDock)?.slot
    SideEffect { geometry.dockSlots = slots.size }
    val liquid = LocalFluid.current && gooSupported && android.os.Build.VERSION.SDK_INT >= 31
    Box {
    // Liquid Glass: the dock sits on a glass platter.
    if (app.kite.launcher.ui.fluid.LocalGlass.current.on) {
        Box(
            Modifier
                .matchParentSize()
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .liquidGlass(androidx.compose.foundation.shape.RoundedCornerShape(30.dp), fill = 0.2f, rim = 0.6f),
        )
    }
    if (liquid) DockLiquid(drag, geometry, slots.size, iconSize, Modifier.matchParentSize())
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .onGloballyPositioned { geometry.dock = it.boundsInRoot() },
    ) {
        slots.forEachIndexed { index, slot ->
            Box(
                Modifier
                    .weight(1f)
                    .height(iconSize + 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (!liquid) DockHover(drag, geometry, index, iconSize.value)
                if (slot.folderName != null) {
                    DockFolderTile(index, slot.folderName, slot.folderApps, settings, actions)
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
    }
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
            IconButton(onClick = onVoice) {
                Icon(Icons.Rounded.Mic, contentDescription = "Voice search", tint = tint)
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
            detectVerticalDragGestures(
                onDragStart = {
                    tracker.resetTracking()
                    direction = 0
                    travelled = 0f
                },
                onDragEnd = {
                    val velocity = tracker.calculateVelocity().y
                    when (direction) {
                        1 -> drawer.settle(velocity)
                        -1 -> if (travelled > 56.dp.toPx() || velocity > 1200f) swipeDown()
                    }
                },
                onDragCancel = { if (direction == 1) drawer.settle(0f) },
            ) { change, dy ->
                change.consume()
                travelled += dy
                tracker.addPosition(change.uptimeMillis, Offset(0f, travelled))
                if (direction == 0) direction = if (dy < 0f) 1 else -1
                if (direction == 1) drawer.dragBy(dy)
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
    // Goo needs opaque shapes and a blur smaller than the dots; translucency goes on the whole layer.
    val blur = with(density) { 2.5.dp.toPx() }
    androidx.compose.foundation.Canvas(
        Modifier
            .fillMaxWidth()
            .height(18.dp)
            .graphicsLayer { renderEffect = app.kite.launcher.ui.fluid.gooEffect(blur, 0.85f) },
    ) {
        val total = gap * (count - 1)
        val startX = size.width / 2 - total / 2
        val cy = size.height / 2
        for (i in 0 until count) drawCircle(color.copy(alpha = 1f), radius = dot / 2, center = androidx.compose.ui.geometry.Offset(startX + gap * i, cy))
        val position = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, (count - 1).toFloat())
        val frac = position - kotlin.math.floor(position)
        // The drop stretches mid-swipe (a pill) and rounds up when it lands.
        val stretch = 1f + 1.6f * (1f - kotlin.math.abs(frac - 0.5f) * 2f).coerceIn(0f, 1f)
        val cx = startX + gap * position + app.kite.launcher.ui.fluid.FluidSensors.tilt.x * dot * 0.8f
        val w = dot * 1.5f * stretch
        val h = dot * 1.5f / kotlin.math.sqrt(stretch)
        drawRoundRect(
            color.copy(alpha = 1f),
            topLeft = androidx.compose.ui.geometry.Offset(cx - w / 2, cy - h / 2),
            size = androidx.compose.ui.geometry.Size(w, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2),
        )
    }
}

/**
 * Dragging over the dock: a drop of liquid follows your finger along the dock and melts into the slot
 * you'd drop into.
 */
@androidx.annotation.RequiresApi(31)
@Composable
private fun DockLiquid(drag: DragState, geometry: HomeGeometry, slots: Int, iconSize: Dp, modifier: Modifier) {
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
        val slotW = size.width / slots.coerceAtLeast(1)
        val slotCenter = androidx.compose.ui.geometry.Offset(slotW * (lastSlot.intValue + 0.5f), size.height / 2)
        val fx = (drag.position.x - dock.left).coerceIn(0f, size.width)
        val finger = androidx.compose.ui.geometry.Offset(fx, size.height / 2)
        drawCircle(color, radius = r * presence, center = slotCenter)
        drawCircle(color, radius = r * 0.55f * presence, center = finger)
    }
}
