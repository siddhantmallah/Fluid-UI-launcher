package app.kite.launcher.ui.drawer

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import app.kite.launcher.ui.fluid.liquidGlass
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextOverflow
import app.kite.launcher.DrawerGroup
import app.kite.launcher.ui.fluid.AuroraBackdrop
import app.kite.launcher.ui.fluid.LocalFluid
import app.kite.launcher.ui.home.FolderIcon
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material.icons.outlined.WorkOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.kite.launcher.AppItem
import app.kite.launcher.data.Profile
import app.kite.launcher.data.ProfileKind
import app.kite.launcher.data.Settings
import app.kite.launcher.search.Matcher
import app.kite.launcher.ui.components.AppTile
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Composable
fun AppDrawer(
    controller: DrawerController,
    apps: List<AppItem>,
    profiles: List<Profile>,
    settings: Settings,
    onLaunch: (AppItem, Rect?) -> Unit,
    onAppLongPress: (AppItem) -> Unit,
    onToggleProfile: (Profile) -> Unit,
    dragging: Boolean,
    suggestions: List<AppItem>,
    groups: List<DrawerGroup>,
    /** Tab the drawer opens on (Work during work hours). */
    defaultTab: ProfileKind = ProfileKind.Personal,
    /** Focus at work: hide distracting apps unless you search for them. */
    hideDistracting: Boolean = false,
    onOpenGroup: (DrawerGroup, Rect?) -> Unit,
    /** How much of the apps an open group or menu hides, 0..1; the drawer's own glass stays. */
    covered: () -> Float = { 0f },
    panelAlpha: Float,
    onAppDragStart: (AppItem, Offset, Size) -> Unit,
    onAppDrag: (Offset) -> Unit,
    onAppDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Everything that changes as the drawer moves or the list scrolls is watched in effects or read while drawing, not
    // here: reading it here recomposed every tile on screen as the drawer landed, closed or began to scroll.
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(defaultTab) }
    val gridState = rememberLazyGridState()
    // Suggestions and groups can arrive a moment after the first open; the list must not stay parked below them.
    var moved by remember { mutableStateOf(false) }
    LaunchedEffect(gridState) { gridState.interactionSource.interactions.collect { if (it is DragInteraction.Start) moved = true } }
    val focusManager = LocalFocusManager.current
    var searchFocused by remember { mutableStateOf(false) }
    // The search pill always stays at the bottom: it used to hide while the list moved and only came back once it had
    // stopped, which in practice meant scrolling to the very end to reach it.
    val landed = remember { derivedStateOf { controller.progress >= 0.999f } }
    val scope = rememberCoroutineScope()

    // Start fresh every time the drawer closes (but not while an app is being dragged out of it).
    val draggingNow by rememberUpdatedState(dragging)
    val firstTab by rememberUpdatedState(defaultTab)
    LaunchedEffect(Unit) {
        snapshotFlow { controller.progress <= 0f && !draggingNow }.collectLatest { closed ->
            if (!closed) return@collectLatest
            query = ""
            selected = firstTab
            focusManager.clearFocus()
            moved = false
            gridState.scrollToItem(0)
        }
    }

    // New results start from the top: clearing a search used to leave the full list scrolled to where the
    // results had been.
    LaunchedEffect(query.isBlank(), query.trim()) { if (controller.progress > 0f) gridState.scrollToItem(0) }

    val profile = profiles.firstOrNull { it.kind == selected }
    val locked = profile != null && profile.quiet && profile.kind == ProfileKind.Private
    val focusHidden = remember(apps, selected, hideDistracting) {
        if (!hideDistracting) emptySet() else apps.filter { it.entry.profile == selected && app.kite.launcher.system.WorkHours.isDistracting(it) }.map { it.key }.toSet()
    }
    val shown = remember(apps, query, selected, locked, focusHidden) {
        val base = if (locked) emptyList() else apps.filter { it.entry.profile == selected }
        if (query.isBlank()) base.filter { it.key !in focusHidden } else Matcher.rank(base, query, label = { it.label })
    }
    // Pixel-style "suggested apps" row above the A–Z list.
    val topRow = if (query.isBlank() && selected == ProfileKind.Personal) suggestions else emptyList()
    // Optional category sections (Settings → App drawer → Categories) replace the A–Z list and the groups row.
    val categorized = settings.drawerCategories && query.isBlank() && !locked
    val sections = remember(shown, categorized) {
        if (!categorized) {
            emptyList()
        } else {
            shown.groupBy { app.kite.launcher.AppGroups.categoryOf(it) ?: "Other" }.toList()
                .sortedWith(compareBy<Pair<String, List<AppItem>>> { it.first == "Other" }.thenBy { it.first })
        }
    }
    val groupRow = if (query.isBlank() && selected == ProfileKind.Personal && !categorized) groups else emptyList()
    LaunchedEffect(topRow.isEmpty(), groupRow.isEmpty()) { if (!moved) gridState.scrollToItem(0) }
    val offset = (if (topRow.isEmpty()) 0 else topRow.size + 1) + (if (groupRow.isEmpty()) 0 else 1)
    val letterIndex = remember(shown, query, offset, categorized) {
        if (query.isNotBlank() || categorized) emptyMap()
        else buildMap { shown.forEachIndexed { i, app -> putIfAbsent(sectionLetter(app.label), i + offset) } }
    }

    // Phones use the column count from Settings; wide windows fit as many ~96 dp columns as there's room for.
    // Unfolded like a book, an even count with even margins puts the fold between two columns, never on an icon.
    val window = app.kite.launcher.ui.adaptive.LocalWindowLayout.current
    val bookFold = window.bookFold != null
    val columns = when {
        bookFold -> {
            val n = ((window.widthDp - 48f) / 96f).toInt().coerceAtLeast(4)
            GridCells.Fixed(if (n % 2 == 0) n else n - 1)
        }
        window.wide -> GridCells.Adaptive(96.dp)
        else -> GridCells.Fixed(settings.drawerColumns)
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val fluid = LocalFluid.current
    val gridSpot = remember { GridSpot() }
    with(androidx.compose.ui.platform.LocalDensity.current) {
        gridSpot.fadeFrom = (navBottom + 138.dp).toPx()
        gridSpot.fadeTo = (navBottom + 66.dp).toPx()
    }
    val edgeDepth = with(LocalDensity.current) { 64.dp.toPx() }
    val cornerPx = with(LocalDensity.current) { 28.dp.toPx() }
    val buddy = app.kite.launcher.ui.mascot.anime.rememberDrawerBuddy()
    val panelColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = panelAlpha)
    val liquid = remember { LiquidEdge() }
    // The keyboard, but only while the drawer is open: typing in search used to lay the hidden drawer out again too,
    // three or four times as the keyboard slid in.
    val ime = WindowInsets.ime
    val keyboard = remember(ime) { WindowInsetsWhile(ime) { landed.value } }
    Surface(
        modifier = modifier
            .fillMaxSize()
            .then(if (buddy) Modifier.drawerBuddyTouches() else Modifier)
            .then(
                if (fluid) {
                    // Liquid edge: mid-swipe the middle leads and the sides lag, like pulling up a sheet of
                    // liquid; it settles flat as the drawer lands. Drawn, not clipped: clipping to a path
                    // that changes every frame made the GPU rebuild full-screen masks each frame and stutter.
                    Modifier.drawBehind {
                        val p = controller.progress.coerceIn(0f, 1f)
                        val sag = 4f * p * (1f - p) * edgeDepth
                        if (sag < 0.5f) {
                            drawRoundRect(
                                panelColor,
                                size = androidx.compose.ui.geometry.Size(size.width, size.height + cornerPx),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx),
                            )
                        } else {
                            // The drawer sits on whole pixels (see its layer), so the two pieces meet without a seam.
                            val cut = kotlin.math.ceil(sag) + 1f
                            drawPath(liquid.edge(size.width, cut, p, sag, edgeDepth), panelColor)
                            drawRect(panelColor, topLeft = Offset(0f, cut), size = Size(size.width, size.height - cut))
                        }
                    }
                } else {
                    Modifier
                },
            ),
        color = if (fluid) Color.Transparent else panelColor,
        shape = if (fluid) androidx.compose.ui.graphics.RectangleShape else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        // Fluid: frosted glass over the blurred wallpaper, with a slow colour wash. The wash is a plain rectangle, so
        // it only comes in as the liquid edge settles flat; mid-swipe it showed as a hard-edged box beside the edge.
        if (fluid) DrawerWash(controller)
        Column(
            Modifier
                .fillMaxSize()
                // The content rides under the liquid edge: the sides of the edge lag behind the middle, so without
                // this the tabs and the A–Z index poke out above the edge at the sides mid-swipe.
                .then(
                    if (fluid) {
                        Modifier.graphicsLayer {
                            val p = controller.progress.coerceIn(0f, 1f)
                            translationY = 4f * p * (1f - p) * edgeDepth
                            alpha = 1f - covered()
                            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                        }
                    } else {
                        Modifier
                    },
                )
                .nestedScroll(controller.nestedScroll)
                .windowInsetsPadding(keyboard),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .sheetDrag(controller)
                    .statusBarsPadding(),
            ) {
                if (buddy) {
                    // The buddy hangs from the camera here (see DrawerBuddy); it stands in for the handle.
                    Spacer(Modifier.fillMaxWidth().height(DrawerBuddyBand))
                } else {
                    Box(
                        Modifier
                            .padding(top = 8.dp, bottom = 6.dp)
                            .align(Alignment.CenterHorizontally)
                            .size(width = 32.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
                    )
                }
                if (profiles.size > 1) {
                    if (fluid) {
                        LiquidTabs(profiles, selected, onSelect = { selected = it }, onToggle = onToggleProfile)
                    } else {
                        ProfileChips(profiles, selected, onSelect = { selected = it }, onToggle = onToggleProfile)
                    }
                }
            }

            if (profile != null && profile.quiet) QuietBanner(profile, onToggleProfile)
            if (focusHidden.isNotEmpty() && query.isBlank()) {
                Text(
                    "Focus at work · ${focusHidden.size} apps hidden until work ends. Search to open one.",
                    style = MaterialTheme.typography.labelMedium,
                    // Primary, not a theme grey: the grey disappears on clear glass.
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                )
            }

            Box(Modifier.weight(1f).then(if (buddy) Modifier.nestedScroll(DrawerBuddyBus.scrollObserver) else Modifier)) {
                LazyVerticalGrid(
                    columns = columns,
                    state = gridState,
                    contentPadding = PaddingValues(start = if (bookFold) 24.dp else 8.dp, end = 24.dp, top = 4.dp, bottom = navBottom + 130.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .onPlaced { gridSpot.coords = it },
                ) {
                    if (topRow.isNotEmpty()) {
                        items(topRow, key = { "suggested:" + it.key }) { app ->
                            AppTile(
                                modifier = Modifier.liquidRow(controller, gridSpot, fluid),
                                app = app,
                                iconSize = settings.iconSize.dp.dp,
                                themed = settings.themedIcons,
                                showLabel = true,
                                onClick = { bounds -> onLaunch(app, bounds) },
                                onLongClick = { onAppLongPress(app) },
                                onDragStart = { root, size -> onAppDragStart(app, root, size) },
                                onDrag = onAppDrag,
                                onDragEnd = onAppDragEnd,
                            )
                        }
                        item(key = "suggested-divider", span = { GridItemSpan(maxLineSpan) }) {
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                        }
                    }
                    if (groupRow.isNotEmpty()) {
                        item(key = "groups", span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.liquidRow(controller, gridSpot, fluid)) { GroupsRow(groupRow, settings, onOpenGroup) }
                        }
                    }
                    val tile: @Composable (AppItem) -> Unit = { app ->
                        AppTile(
                            modifier = Modifier.liquidRow(controller, gridSpot, fluid),
                            app = app,
                            iconSize = settings.iconSize.dp.dp,
                            themed = settings.themedIcons,
                            showLabel = true,
                            onClick = { bounds -> onLaunch(app, bounds) },
                            onLongClick = { onAppLongPress(app) },
                            dimmed = profile?.quiet == true,
                            onDragStart = { root, size -> onAppDragStart(app, root, size) },
                            onDrag = onAppDrag,
                            onDragEnd = onAppDragEnd,
                        )
                    }
                    if (categorized) {
                        sections.forEach { (name, list) ->
                            item(key = "cat:$name", span = { GridItemSpan(maxLineSpan) }) {
                                CategoryHeader(name, list.size, Modifier.liquidRow(controller, gridSpot, fluid))
                            }
                            items(list, key = { it.key }) { app -> tile(app) }
                        }
                    } else {
                        items(shown, key = { it.key }) { app -> tile(app) }
                    }
                }
                // 10 dp above the keyboard, or above the nav bar with it closed, moving with the keyboard as it
                // slides. Read while placing, not composing: reading the keyboard's height here recomposed the
                // whole drawer on every frame of the keyboard animation.
                val imeInsets = WindowInsets.ime
                DrawerSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    onGo = { shown.firstOrNull()?.let { onLaunch(it, null) } },
                    onFocusChange = { searchFocused = it },
                    floating = true,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                        .offset {
                            val lift = (navBottom + 4.dp).roundToPx() - imeInsets.getBottom(this)
                            androidx.compose.ui.unit.IntOffset(0, -lift.coerceAtLeast(0))
                        }
                        // Sized by the pill's own width animation (below it in the chain), so it stays a round glow.
                        .then(
                            if (fluid) {
                                Modifier.dropShadow(
                                    CircleShape,
                                    androidx.compose.ui.graphics.shadow.Shadow(radius = 18.dp, color = Color.Black.copy(alpha = 0.16f), offset = androidx.compose.ui.unit.DpOffset(0.dp, 6.dp)),
                                )
                            } else {
                                Modifier
                            },
                        ),
                )
                if (letterIndex.size > 1) {
                    FastScroller(
                        fluid = fluid,
                        letters = letterIndex.keys.toList(),
                        onLetter = { letter -> moved = true; letterIndex[letter]?.let { scope.launch { gridState.scrollToItem(it) } } },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(bottom = navBottom),
                    )
                }
            }
        }
    }
}

/** The drawer's slow colour wash; its own composable, so showing and hiding it recomposes nothing else. */
@Composable
private fun DrawerWash(controller: DrawerController) {
    val visible by remember { derivedStateOf { controller.progress > 0f } }
    if (!visible) return
    AuroraBackdrop(
        Modifier.graphicsLayer {
            alpha = ((controller.progress - 0.85f) / 0.15f).coerceIn(0f, 1f)
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
        },
        strength = 0.22f,
    )
}

/** [insets] while [on], nothing otherwise. Read while measuring. */
private class WindowInsetsWhile(private val insets: WindowInsets, private val on: () -> Boolean) : WindowInsets {
    override fun getLeft(density: androidx.compose.ui.unit.Density, layoutDirection: androidx.compose.ui.unit.LayoutDirection) =
        if (on()) insets.getLeft(density, layoutDirection) else 0
    override fun getTop(density: androidx.compose.ui.unit.Density) = if (on()) insets.getTop(density) else 0
    override fun getRight(density: androidx.compose.ui.unit.Density, layoutDirection: androidx.compose.ui.unit.LayoutDirection) =
        if (on()) insets.getRight(density, layoutDirection) else 0
    override fun getBottom(density: androidx.compose.ui.unit.Density) = if (on()) insets.getBottom(density) else 0
}

private fun sectionLetter(label: String): Char {
    val c = Matcher.normalize(label).firstOrNull()?.uppercaseChar() ?: '#'
    return if (c.isLetter()) c else '#'
}

private fun Modifier.sheetDrag(controller: DrawerController) = pointerInput(controller) {
    val tracker = VelocityTracker()
    var travelled = 0f
    detectVerticalDragGestures(
        onDragStart = {
            tracker.resetTracking()
            travelled = 0f
        },
        onDragEnd = { controller.settle(tracker.calculateVelocity().y) },
        onDragCancel = { controller.settle(0f) },
    ) { change, dy ->
        change.consume()
        travelled += dy
        tracker.addPosition(change.uptimeMillis, Offset(0f, travelled))
        controller.dragBy(dy)
    }
}

@Composable
private fun DrawerSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
    onFocusChange: (Boolean) -> Unit = {},
    floating: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val fluid = LocalFluid.current
    var focused by remember { mutableStateOf(false) }
    // Floating: a compact frosted pill that hugs "Search apps" and grows into a wide field when you tap it.
    // The pill itself is measured at the animated width every frame, so its round ends stay round and its
    // contents never jump (it used to grow inside a square clip, then snap left on the first letter).
    val expanded = focused || query.isNotEmpty()
    val grow = androidx.compose.animation.core.animateFloatAsState(
        if (expanded) 1f else 0f,
        androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "pillGrow",
    )
    // Hiding the keyboard (Back) ends the search session: the pill settles back unless there's a query.
    if (floating && focused) {
        val focusManager = LocalFocusManager.current
        val ime = WindowInsets.ime
        val density = LocalDensity.current
        LaunchedEffect(Unit) {
            var seen = false
            androidx.compose.runtime.snapshotFlow { ime.getBottom(density) > 0 }.collect { open ->
                if (open) seen = true else if (seen) focusManager.clearFocus()
            }
        }
    }
    val glass = fluid && app.kite.launcher.ui.fluid.LocalGlassBackdrop.current != null && app.kite.launcher.ui.fluid.lensSupported
    Surface(
        shape = CircleShape,
        color = when {
            !floating -> cs.surfaceContainerHighest
            // Real glass shows through: only a light frost on top of it.
            glass -> cs.surfaceContainerHighest.copy(alpha = 0.35f)
            else -> cs.surfaceContainerHighest.copy(alpha = if (fluid) 0.9f else 1f)
        },
        shadowElevation = if (floating && !glass) 8.dp else 0.dp,
        modifier = modifier
            .then(
                if (floating) {
                    Modifier.layout { measurable, constraints ->
                        val compact = 150.dp.roundToPx().coerceAtMost(constraints.maxWidth)
                        val full = (constraints.maxWidth * 0.86f).toInt().coerceAtLeast(compact)
                        val w = (compact + (full - compact) * grow.value).toInt().coerceIn(constraints.minWidth, constraints.maxWidth)
                        val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                        layout(w, placeable.height) { placeable.place(0, 0) }
                    }
                } else {
                    Modifier.fillMaxWidth()
                },
            )
            .height(if (floating) 44.dp else 48.dp)
            .then(if (floating && fluid) Modifier.liquidGlass(CircleShape, fill = 0.04f, rim = 0.5f, shadow = false) else Modifier),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (floating) 16.dp else 18.dp, end = if (query.isNotEmpty()) 4.dp else if (floating) 20.dp else 12.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = if (floating) cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(if (floating) 20.dp else 24.dp))
            Box(Modifier.weight(1f).padding(start = if (floating) 8.dp else 12.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        "Search apps",
                        style = if (floating) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                    cursorBrush = SolidColor(cs.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onGo() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged {
                            focused = it.isFocused
                            onFocusChange(it.isFocused)
                        },
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Rounded.Close, contentDescription = "Clear") }
            }
        }
    }
}

private fun ProfileKind.icon(): ImageVector = when (this) {
    ProfileKind.Personal -> Icons.Outlined.Person
    ProfileKind.Work -> Icons.Outlined.Work
    ProfileKind.Private -> Icons.Outlined.Lock
    ProfileKind.Clone -> Icons.Outlined.ContentCopy
}

@Composable
private fun ProfileChips(
    profiles: List<Profile>,
    selected: ProfileKind,
    onSelect: (ProfileKind) -> Unit,
    onToggle: (Profile) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        profiles.distinctBy { it.kind }.forEach { p ->
            FilterChip(
                selected = p.kind == selected,
                onClick = { onSelect(p.kind) },
                label = { Text(p.kind.title) },
                leadingIcon = { Icon(p.kind.icon(), contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
        }
        Spacer(Modifier.weight(1f))
        val current = profiles.firstOrNull { it.kind == selected }
        if (current != null && current.kind != ProfileKind.Personal && !current.quiet) {
            AssistChip(
                onClick = { onToggle(current) },
                label = { Text(if (current.kind == ProfileKind.Private) "Lock" else "Pause") },
                leadingIcon = {
                    Icon(
                        if (current.kind == ProfileKind.Private) Icons.Outlined.Lock else Icons.Outlined.WorkOff,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun QuietBanner(profile: Profile, onToggle: (Profile) -> Unit) {
    val private = profile.kind == ProfileKind.Private
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
            Icon(if (private) Icons.Outlined.Lock else Icons.Outlined.WorkOff, contentDescription = null)
            Text(
                if (private) "${profile.kind.title} is locked. Unlock to see its apps here." else "${profile.kind.title} apps are paused",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            )
            TextButton(onClick = { onToggle(profile) }) {
                Icon(if (private) Icons.Outlined.LockOpen else Icons.Outlined.Work, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(if (private) "Unlock" else "Turn on", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

/** Section title in the category drawer, e.g. "Social & Chat · 12". */
@Composable
private fun CategoryHeader(name: String, count: Int, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 2.dp),
    ) {
        Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(
            "  ·  $count",
            style = MaterialTheme.typography.labelMedium,
            // Follows the header colour: a theme grey vanishes on clear glass over a dark wallpaper.
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
        )
    }
}

/** A–Z strip on the right edge: touch or drag to jump. In Fluid design the letter swells out of the strip as a drop. */
@Composable
private fun FastScroller(letters: List<Char>, onLetter: (Char) -> Unit, modifier: Modifier = Modifier, fluid: Boolean = false) {
    var active by remember { mutableStateOf<Char?>(null) }
    // Fluid: the drop keeps showing its last letter while it sinks back into the strip.
    var shown by remember { mutableStateOf<Char?>(null) }
    var touchY by remember { mutableStateOf(0f) }
    var columnTop by remember { mutableStateOf(0f) }
    val swell = remember { androidx.compose.animation.core.Animatable(0f) }
    val haptics = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val goo = fluid && app.kite.launcher.ui.fluid.gooSupported
    LaunchedEffect(active) {
        if (!goo) return@LaunchedEffect
        if (active != null) {
            shown = active
            swell.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 420f))
        } else if (shown != null) {
            swell.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 520f))
            shown = null
        }
    }
    Box(modifier.fillMaxHeight().then(if (goo) Modifier.width(160.dp) else Modifier)) {
        if (goo && shown != null) {
            val density = LocalDensity.current
            val blur = with(density) { 10.dp.toPx() }
            val color = cs.primaryContainer.copy(alpha = 1f)
            // The drop and a bead on the strip, blurred and re-sharpened together so they share a liquid neck.
            androidx.compose.foundation.Canvas(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { renderEffect = app.kite.launcher.ui.fluid.gooEffect(blur) },
            ) {
                val s = swell.value
                val y = columnTop + touchY
                val stripX = size.width - 12.dp.toPx()
                val far = size.width - 104.dp.toPx()
                val x = stripX + (far - stripX) * s
                drawCircle(color, radius = 13.dp.toPx() * (0.6f + 0.4f * s.coerceIn(0f, 1f)), center = Offset(stripX, y))
                drawCircle(color, radius = 34.dp.toPx() * s.coerceIn(0f, 1.2f), center = Offset(x, y))
            }
            Text(
                shown.toString(),
                style = MaterialTheme.typography.headlineMedium,
                color = cs.onPrimaryContainer,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .graphicsLayer {
                        val s = swell.value
                        translationX = -(12.dp.toPx() + (92.dp.toPx()) * s) + size.width / 2f
                        translationY = columnTop + touchY - size.height / 2f
                        alpha = ((s - 0.35f) / 0.4f).coerceIn(0f, 1f)
                    },
            )
        }
        Column(
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(24.dp)
                .fillMaxHeight(0.85f)
                .onPlaced { columnTop = it.positionInParent().y }
                .pointerInput(letters) {
                    fun pick(y: Float) {
                        touchY = y.coerceIn(0f, size.height.toFloat())
                        val i = ((y / size.height) * letters.size).toInt().coerceIn(0, letters.lastIndex)
                        val c = letters[i]
                        if (c != active) {
                            active = c
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onLetter(c)
                        }
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        pick(down.position.y)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            change.consume()
                            pick(change.position.y)
                        }
                        active = null
                    }
                },
        ) {
            letters.forEach { letter ->
                Text(
                    letter.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (letter == active) cs.primary else cs.onSurfaceVariant,
                )
            }
        }
        if (!goo) {
            active?.let { letter ->
                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(end = 72.dp)
                        .size(64.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(letter.toString(), style = MaterialTheme.typography.headlineMedium, color = cs.onPrimaryContainer)
                    }
                }
            }
        }
    }
}

/** Where the drawer grid is, so each tile can tell how far down it sits. Not state: read only while drawing. */
private class GridSpot {
    var coords: LayoutCoordinates? = null

    /** Rows fade out between these two distances from the bottom of the grid (px): just above, and behind, the search pill. */
    var fadeFrom = 0f
    var fadeTo = 0f
}

/**
 * Drawer rows move like liquid: while the sheet is pulled up, the rows near the top trail behind and catch up as
 * it lands (and lead the way down when it closes). Only transforms change, and nothing moves once it's open.
 */
@Composable
private fun Modifier.liquidRow(controller: DrawerController, grid: GridSpot, fluid: Boolean): Modifier {
    val spot = remember { floatArrayOf(0f) }
    // Rows melt away as they reach the search pill. One alpha per row: fading the pixels themselves needed the bottom of
    // the list drawn twice and through a buffer on every frame of a scroll.
    val melt = remember { mutableFloatStateOf(1f) }
    return this
        .onPlaced { c ->
            val g = grid.coords
            if (g != null && g.isAttached && c.isAttached) {
                val y = g.localPositionOf(c, Offset.Zero).y
                spot[0] = (y / g.size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                val left = g.size.height - (y + c.size.height / 2f)
                melt.floatValue = ((left - grid.fadeTo) / (grid.fadeFrom - grid.fadeTo).coerceAtLeast(1f)).coerceIn(0f, 1f)
            }
        }
        .graphicsLayer {
            // Icon and label don't overlap, so fading each draw call matches fading the row, without a buffer per row.
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            val fade = melt.floatValue
            val p = controller.progress
            if (!fluid || p >= 1f || p <= 0f) {
                alpha = fade
                return@graphicsLayer
            }
            val lag = 0.32f * (1f - spot[0])
            val local = ((p - lag) / (1f - lag)).coerceIn(0f, 1f)
            val eased = 1f - (1f - local) * (1f - local)
            translationY = (1f - eased) * 110.dp.toPx() * (1.2f - spot[0])
            alpha = (0.25f + 0.75f * eased) * fade
            // No scaling: text drawn at a new size every frame is re-rasterised every frame.
        }
}

/**
 * Personal / Work / Secure Folder as tabs with one liquid pill underneath. Switching tabs stretches the pill:
 * the leading edge darts ahead, the trailing edge follows, and it thins in the middle like a drop pulled apart.
 */
@Composable
private fun LiquidTabs(
    profiles: List<Profile>,
    selected: ProfileKind,
    onSelect: (ProfileKind) -> Unit,
    onToggle: (Profile) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kinds = profiles.distinctBy { it.kind }
    val bounds = remember { androidx.compose.runtime.mutableStateMapOf<ProfileKind, Pair<Float, Float>>() }
    val left = remember { androidx.compose.animation.core.Animatable(0f) }
    val right = remember { androidx.compose.animation.core.Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    val target = bounds[selected]
    LaunchedEffect(selected, target) {
        val b = target ?: return@LaunchedEffect
        if (!placed) {
            left.snapTo(b.first)
            right.snapTo(b.second)
            placed = true
            return@LaunchedEffect
        }
        val toRight = b.first > left.value
        val fast = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.72f, stiffness = 900f)
        val slow = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.58f, stiffness = 260f)
        launch { right.animateTo(b.second, if (toRight) fast else slow) }
        launch { left.animateTo(b.first, if (toRight) slow else fast) }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        Box(Modifier.height(40.dp)) {
            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                if (!placed) return@Canvas
                val l = left.value
                val r = right.value
                val w = r - l
                val rest = target?.let { it.second - it.first } ?: w
                val stretch = ((w / rest.coerceAtLeast(1f)) - 1f).coerceIn(0f, 1.5f)
                val h = size.height * (1f - 0.22f * stretch)
                drawRoundRect(
                    cs.secondaryContainer,
                    topLeft = Offset(l, (size.height - h) / 2f),
                    size = Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxHeight()) {
                kinds.forEach { p ->
                    val on = p.kind == selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxHeight()
                            .onPlaced { c ->
                                val x = c.positionInParent().x
                                bounds[p.kind] = x to x + c.size.width
                            }
                            .clip(CircleShape)
                            .clickable(role = androidx.compose.ui.semantics.Role.Tab) { onSelect(p.kind) }
                            .padding(horizontal = 14.dp),
                    ) {
                        Icon(
                            p.kind.icon(),
                            contentDescription = null,
                            tint = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            p.kind.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        val current = profiles.firstOrNull { it.kind == selected }
        if (current != null && current.kind != ProfileKind.Personal && !current.quiet) {
            AssistChip(
                onClick = { onToggle(current) },
                label = { Text(if (current.kind == ProfileKind.Private) "Lock" else "Pause") },
                leadingIcon = {
                    Icon(
                        if (current.kind == ProfileKind.Private) Icons.Outlined.Lock else Icons.Outlined.WorkOff,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }
    }
}

/** Your groups and the generated ones, as a swipeable row of folder tiles above the A–Z list. */
@Composable
private fun GroupsRow(groups: List<DrawerGroup>, settings: Settings, onOpen: (DrawerGroup, Rect?) -> Unit) {
    Column(Modifier.padding(bottom = 4.dp)) {
        Text(
            "Groups",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(horizontal = 4.dp),
        ) {
            items(groups, key = { it.id }) { group ->
                val iconAt = remember { arrayOf<LayoutCoordinates?>(null) }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(84.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onOpen(group, iconAt[0]?.takeIf { it.isAttached }?.boundsInRoot()) }
                        .padding(vertical = 8.dp),
                ) {
                    // The group pours out of its icon, like a folder on the home screen.
                    Box(Modifier.onPlaced { iconAt[0] = it }) { FolderIcon(group.apps, settings.iconSize.dp.dp, settings.themedIcons) }
                    Text(
                        group.name,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
                    )
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    }
}
