package app.kite.launcher.ui.drawer

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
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
    onOpenGroup: (DrawerGroup) -> Unit,
    panelAlpha: Float,
    onAppDragStart: (AppItem, Offset, Size) -> Unit,
    onAppDrag: (Offset) -> Unit,
    onAppDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible by remember { derivedStateOf { controller.progress > 0f } }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(ProfileKind.Personal) }
    val gridState = rememberLazyGridState()
    val focusManager = LocalFocusManager.current
    var searchFocused by remember { mutableStateOf(false) }
    // The search pill floats at the bottom and gets out of the way while you scroll (either direction),
    // coming back a moment after the list settles. It stays put while you're typing in it.
    var pillShown by remember { mutableStateOf(true) }
    val scrolling = gridState.isScrollInProgress
    LaunchedEffect(scrolling, searchFocused) {
        if (scrolling && !searchFocused) {
            pillShown = false
        } else {
            if (!searchFocused) kotlinx.coroutines.delay(450)
            pillShown = true
        }
    }
    val pillProgress by androidx.compose.animation.core.animateFloatAsState(
        if (pillShown) 1f else 0f,
        androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "searchPill",
    )
    val scope = rememberCoroutineScope()

    // Start fresh every time the drawer closes (but not while an app is being dragged out of it).
    LaunchedEffect(visible, dragging) {
        if (!visible && !dragging) {
            query = ""
            selected = ProfileKind.Personal
            focusManager.clearFocus()
            gridState.scrollToItem(0)
        }
    }

    val profile = profiles.firstOrNull { it.kind == selected }
    val locked = profile != null && profile.quiet && profile.kind == ProfileKind.Private
    val shown = remember(apps, query, selected, locked) {
        val base = if (locked) emptyList() else apps.filter { it.entry.profile == selected }
        if (query.isBlank()) base else Matcher.rank(base, query, label = { it.label })
    }
    // Pixel-style "suggested apps" row above the A–Z list.
    val topRow = if (query.isBlank() && selected == ProfileKind.Personal) suggestions else emptyList()
    val groupRow = if (query.isBlank() && selected == ProfileKind.Personal) groups else emptyList()
    val offset = (if (topRow.isEmpty()) 0 else topRow.size + 1) + (if (groupRow.isEmpty()) 0 else 1)
    val letterIndex = remember(shown, query, offset) {
        if (query.isNotBlank()) emptyMap()
        else buildMap { shown.forEachIndexed { i, app -> putIfAbsent(sectionLetter(app.label), i + offset) } }
    }

    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val columns = if (wide) GridCells.Adaptive(96.dp) else GridCells.Fixed(settings.drawerColumns)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val fluid = LocalFluid.current
    val edgeDepth = with(LocalDensity.current) { 64.dp.toPx() }
    val cornerPx = with(LocalDensity.current) { 28.dp.toPx() }
    Surface(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (fluid) {
                    // Liquid edge: mid-swipe the middle leads and the sides lag, like pulling up a sheet of
                    // liquid; it settles flat as the drawer lands.
                    Modifier.graphicsLayer {
                        val p = controller.progress.coerceIn(0f, 1f)
                        val bulge = 4f * p * (1f - p) * edgeDepth
                        shape = LiquidEdgeShape(bulge, cornerPx)
                        clip = true
                    }
                } else {
                    Modifier
                },
            ),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = panelAlpha),
        shape = if (fluid) androidx.compose.ui.graphics.RectangleShape else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        // Fluid: frosted glass over the blurred wallpaper, with a slow colour wash.
        if (fluid && visible) AuroraBackdrop(strength = 0.22f)
        Column(
            Modifier
                .fillMaxSize()
                .nestedScroll(controller.nestedScroll)
                .imePadding(),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .sheetDrag(controller)
                    .statusBarsPadding(),
            ) {
                Box(
                    Modifier
                        .padding(top = 8.dp, bottom = 6.dp)
                        .align(Alignment.CenterHorizontally)
                        .size(width = 32.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
                )
                if (profiles.size > 1) {
                    ProfileChips(profiles, selected, onSelect = { selected = it }, onToggle = onToggleProfile)
                }
            }

            if (profile != null && profile.quiet) QuietBanner(profile, onToggleProfile)

            Box(Modifier.weight(1f)) {
                LazyVerticalGrid(
                    columns = columns,
                    state = gridState,
                    contentPadding = PaddingValues(start = 8.dp, end = 24.dp, top = 4.dp, bottom = navBottom + 130.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        // Icons melt away at the bottom edge so the clear glass pill sits on a calm backdrop
                        // (like the home bar on the wallpaper); the fade leaves with the pill while scrolling.
                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val strength = pillProgress.coerceIn(0f, 1f)
                            if (strength > 0f) {
                                val fadeTop = size.height - (navBottom + 140.dp).toPx()
                                val fadeEnd = size.height - (navBottom + 62.dp).toPx()
                                drawRect(
                                    androidx.compose.ui.graphics.Brush.verticalGradient(
                                        0f to androidx.compose.ui.graphics.Color.Black,
                                        1f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 1f - strength),
                                        startY = fadeTop,
                                        endY = fadeEnd,
                                    ),
                                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                                )
                            }
                        },
                ) {
                    if (topRow.isNotEmpty()) {
                        items(topRow, key = { "suggested:" + it.key }) { app ->
                            AppTile(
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
                            GroupsRow(groupRow, settings, onOpenGroup)
                        }
                    }
                    items(shown, key = { it.key }) { app ->
                        AppTile(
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
                }
                val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                val pillBottom = if (imeVisible) 10.dp else navBottom + 14.dp
                DrawerSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    onGo = { shown.firstOrNull()?.let { onLaunch(it, null) } },
                    onFocusChange = { searchFocused = it },
                    floating = true,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = pillBottom)
                        .then(if (searchFocused || query.isNotEmpty()) Modifier.fillMaxWidth(0.86f) else Modifier)
                        .animateContentSize(androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 420f))
                        .graphicsLayer {
                            // Slide down and shrink away like a drop sinking; spring back up.
                            val p = pillProgress
                            translationY = (1f - p) * (size.height + pillBottom.toPx() + 24.dp.toPx())
                            val sc = 0.86f + 0.14f * p
                            scaleX = sc
                            scaleY = sc
                            alpha = p.coerceIn(0f, 1f)
                        },
                )
                if (letterIndex.size > 1) {
                    FastScroller(
                        letters = letterIndex.keys.toList(),
                        onLetter = { letter -> letterIndex[letter]?.let { scope.launch { gridState.scrollToItem(it) } } },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(bottom = navBottom),
                    )
                }
            }
        }
    }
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
    // Floating: a compact frosted pill that hugs "Search apps", lifted on a soft shadow with a glassy rim;
    // the call site stretches it out while you type.
    val compact = floating && query.isEmpty()
    Surface(
        shape = CircleShape,
        color = if (floating) cs.surfaceContainerHighest.copy(alpha = if (fluid) 0.9f else 1f) else cs.surfaceContainerHighest,
        shadowElevation = if (floating) 8.dp else 0.dp,
        modifier = modifier
            .then(if (floating) Modifier else Modifier.fillMaxWidth())
            .height(if (floating) 44.dp else 48.dp)
            .then(if (floating && fluid) Modifier.liquidGlass(CircleShape, fill = 0.04f, rim = 0.5f) else Modifier),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (compact) Arrangement.Center else Arrangement.Start,
            modifier = (if (compact) Modifier else Modifier.fillMaxWidth())
                .padding(start = if (floating) 16.dp else 18.dp, end = if (compact) 20.dp else 4.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = if (floating) cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(if (floating) 20.dp else 24.dp))
            Box(if (compact) Modifier.padding(start = 8.dp) else Modifier.weight(1f).padding(start = 12.dp)) {
                if (query.isEmpty()) {
                    Text(
                        "Search apps",
                        style = if (floating) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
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
                    modifier = (if (compact) Modifier.width(86.dp) else Modifier.fillMaxWidth())
                        .onFocusChanged { onFocusChange(it.isFocused) },
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Rounded.Close, contentDescription = "Clear") }
            } else if (!floating) {
                Spacer(Modifier.width(12.dp))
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
                if (private) "Private space is locked" else "${profile.kind.title} apps are paused",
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

/** A–Z strip on the right edge: touch or drag to jump. */
@Composable
private fun FastScroller(letters: List<Char>, onLetter: (Char) -> Unit, modifier: Modifier = Modifier) {
    var active by remember { mutableStateOf<Char?>(null) }
    val haptics = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    Box(modifier.fillMaxHeight()) {
        Column(
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(24.dp)
                .fillMaxHeight(0.85f)
                .pointerInput(letters) {
                    fun pick(y: Float) {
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

/** Your groups and the generated ones, as a swipeable row of folder tiles above the A–Z list. */
@Composable
private fun GroupsRow(groups: List<DrawerGroup>, settings: Settings, onOpen: (DrawerGroup) -> Unit) {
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
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(84.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onOpen(group) }
                        .padding(vertical = 8.dp),
                ) {
                    FolderIcon(group.apps, settings.iconSize.dp.dp, settings.themedIcons)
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

/** Top edge that dips at the sides by [sag] px (0 = a normal rounded sheet). */
private class LiquidEdgeShape(private val sag: Float, private val corner: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): androidx.compose.ui.graphics.Outline {
        val w = size.width
        val h = size.height
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, sag + corner)
            quadraticTo(0f, sag, corner, sag)
            cubicTo(w * 0.28f, sag, w * 0.34f, 0f, w / 2f, 0f)
            cubicTo(w * 0.66f, 0f, w * 0.72f, sag, w - corner, sag)
            quadraticTo(w, sag, w, sag + corner)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        return androidx.compose.ui.graphics.Outline.Generic(path)
    }
}
