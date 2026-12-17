package app.kite.launcher.ui.menu

import androidx.compose.ui.graphics.luminance
import app.kite.launcher.ui.fluid.liquidGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.AutoAwesome
import app.kite.launcher.ui.components.peakRefreshRate
import android.content.Intent
import android.content.pm.ShortcutInfo
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material3.IconButton
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.Widgets
import app.kite.launcher.ui.fluid.FluidAlertDialog as AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import app.kite.launcher.ui.adaptive.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kite.launcher.AppItem
import app.kite.launcher.LauncherViewModel
import app.kite.launcher.data.HomeItem
import app.kite.launcher.data.ProfileKind
import app.kite.launcher.kite
import app.kite.launcher.system.SystemActions
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Terminal
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.components.ShortcutIcon
import app.kite.launcher.ui.settings.SettingsActivity

/** Where the long-pressed app lives — decides which actions make sense. */
sealed interface MenuSource {
    data object Drawer : MenuSource
    data class Workspace(val item: HomeItem) : MenuSource
    data class Dock(val slot: Int, val suggested: Boolean) : MenuSource
    data class Folder(val folder: HomeItem) : MenuSource
    data class DockFolder(val slot: Int) : MenuSource
    data class DrawerGroup(val groupId: String, val generated: Boolean) : MenuSource
}

/** [anchor] = the long-pressed icon's bounds (root coordinates), so the liquid menu can grow out of it. */
data class MenuTarget(val app: AppItem, val source: MenuSource, val anchor: androidx.compose.ui.geometry.Rect? = null)

internal data class MenuAction(val icon: ImageVector, val label: String, val run: () -> Unit)

/** The quick actions that make sense for an app, depending on where it was long-pressed. */
internal fun menuActions(
    target: MenuTarget,
    vm: LauncherViewModel,
    onRename: (AppItem) -> Unit,
    onGroup: (MenuTarget) -> Unit,
    onWidgets: ((AppItem) -> Unit)? = null,
    onIcon: ((AppItem) -> Unit)? = null,
): List<MenuAction> {
    val app = target.app
    val repo = vm.repo
    val widgets = onWidgets?.takeIf { vm.widgets.hasWidgets(app.entry.packageName, app.entry.user) }
    return buildList {
        when (val source = target.source) {
            MenuSource.Drawer -> {
                add(MenuAction(Icons.Outlined.AddCircleOutline, "Add to home") { vm.addAppToHome(app) })
                add(MenuAction(Icons.Outlined.CreateNewFolder, "Add to group") { onGroup(target) })
            }
            is MenuSource.DrawerGroup -> {
                if (!source.generated) add(MenuAction(Icons.Outlined.FolderOff, "Remove from group") { vm.removeFromDrawerGroup(source.groupId, app) })
                add(MenuAction(Icons.Outlined.AddCircleOutline, "Add to home") { vm.addAppToHome(app) })
                add(MenuAction(Icons.Outlined.CreateNewFolder, "Add to group") { onGroup(target) })
            }
            is MenuSource.Workspace -> {
                add(MenuAction(Icons.Outlined.RemoveCircleOutline, "Remove") { vm.removeItem(source.item) })
                add(MenuAction(Icons.Outlined.CreateNewFolder, "Add to folder") { onGroup(target) })
            }
            is MenuSource.Folder -> add(MenuAction(Icons.Outlined.FolderOff, "Remove from folder") { vm.removeFromFolder(source.folder, app) })
            is MenuSource.DockFolder -> add(MenuAction(Icons.Outlined.FolderOff, "Remove from folder") { vm.removeFromDockFolder(source.slot, app) })
            is MenuSource.Dock -> if (source.suggested) {
                add(MenuAction(Icons.Outlined.PushPin, "Pin") { vm.setDock(source.slot, app) })
                add(MenuAction(Icons.Outlined.Block, "Don't suggest") { vm.blockSuggestion(app) })
            } else {
                add(MenuAction(Icons.Outlined.RemoveCircleOutline, "Unpin") { vm.setDock(source.slot, null) })
            }
        }
        val source = target.source
        if (source !is MenuSource.Dock || !source.suggested) {
            add(MenuAction(Icons.Outlined.Edit, "Rename") { onRename(app) })
        }
        if (target.source == MenuSource.Drawer || target.source is MenuSource.DrawerGroup) {
            add(
                MenuAction(if (app.hidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, if (app.hidden) "Unhide" else "Hide") {
                    vm.setHidden(app, !app.hidden)
                },
            )
        }
        // Pixel: the app's own widgets, straight from its long-press menu.
        if (widgets != null) add(MenuAction(Icons.Outlined.Widgets, "Widgets") { widgets(app) })
        val src = target.source
        if (onIcon != null && (src !is MenuSource.Dock || !src.suggested)) add(MenuAction(Icons.Outlined.Brush, "Icon") { onIcon(app) })
        add(MenuAction(if (app.locked) Icons.Outlined.LockOpen else Icons.Outlined.Lock, if (app.locked) "Unlock" else "Lock") { vm.toggleLock(app) })
        add(MenuAction(Icons.Outlined.SelfImprovement, if (app.mindful) "No pause" else "Pause first") { vm.toggleMindful(app) })
        add(MenuAction(Icons.Outlined.Info, "App info") { repo.openAppInfo(app.entry) })
        if (app.entry.canUninstall) add(MenuAction(Icons.Outlined.Delete, "Uninstall") { repo.uninstall(app.entry) })
    }
}

/** Long-press menu: quick actions on top, the app's own shortcuts below. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppMenuSheet(
    target: MenuTarget,
    vm: LauncherViewModel,
    themedIcons: Boolean,
    onRename: (AppItem) -> Unit,
    onGroup: (MenuTarget) -> Unit,
    onDismiss: () -> Unit,
    onWidgets: ((AppItem) -> Unit)? = null,
    onIcon: ((AppItem) -> Unit)? = null,
) {
    val context = LocalContext.current
    val repo = context.kite.apps
    val app = target.app
    val shortcuts by produceState(emptyList<ShortcutInfo>(), app.key) { value = repo.shortcutsFor(app.entry) }

    val actions = remember(target) { menuActions(target, vm, onRename, onGroup, onWidgets, onIcon) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), modifier = Modifier.peakRefreshRate()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 24.dp)) {
            AppIcon(app.entry, 48.dp, themedIcons)
            Column(Modifier.padding(start = 16.dp)) {
                Text(app.label, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = buildString {
                    if ((target.source as? MenuSource.Dock)?.suggested == true) append("Suggested · ")
                    if (app.entry.profile != ProfileKind.Personal) append(app.entry.profile.title).append(" · ")
                    append(app.entry.packageName)
                }
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 16.dp),
        ) {
            actions.forEach { a ->
                ActionButton(a.icon, a.label) {
                    a.run()
                    onDismiss()
                }
            }
        }

        // Pixel shows the app's notifications right in the long-press menu.
        val allNotifications by context.kite.notifications.byApp.collectAsStateWithLifecycle()
        // A locked app's notifications stay out of the menu.
        val notifications = if (app.locked) emptyList() else allNotifications[context.kite.notifications.keyOf(app.entry.packageName, app.entry.user)].orEmpty()
        if (notifications.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(horizontal = 24.dp))
            Text(
                if (notifications.size == 1) "1 notification" else "${notifications.size} notifications",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 4.dp),
            )
            notifications.take(3).forEach { n ->
                ListItem(
                    headlineContent = { Text(n.title ?: app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = n.text?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
                    trailingContent = if (n.clearable) {
                        {
                            IconButton(onClick = { context.kite.notifications.dismiss(n) }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Dismiss notification")
                            }
                        }
                    } else {
                        null
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            n.open(context)
                            onDismiss()
                        },
                )
            }
        }

        if (shortcuts.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(8.dp))
            shortcuts.forEach { sc ->
                ListItem(
                    headlineContent = { Text(sc.shortLabel?.toString().orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingContent = { ShortcutIcon(sc, 32.dp) },
                    trailingContent = {
                        IconButton(onClick = {
                            vm.addShortcutToHome(sc)
                            onDismiss()
                        }) { Icon(Icons.AutoMirrored.Outlined.AddToHomeScreen, contentDescription = "Add shortcut to home screen") }
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .clickable {
                            repo.startShortcut(sc, null)
                            onDismiss()
                        },
                )
            }
        }
        if (target.source == MenuSource.Drawer) {
            Text(
                "Tip: long-press and drag an app to place it anywhere on your home screen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun ActionButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.size(width = 72.dp, height = 84.dp)) {
        FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(52.dp)) {
            Icon(icon, contentDescription = label)
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Long-press on empty home screen, like Pixel: Widgets, Wallpaper & style, Home settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeMenuSheet(
    onLinux: () -> Unit = {},
    onWallpapers: (() -> Unit)? = null,
    quiet: Boolean = false,
    onQuiet: () -> Unit = {},
    onQuietClock: () -> Unit = {},
    onWidgets: () -> Unit,
    onDismiss: () -> Unit,
    onTidy: () -> Unit = {},
    canUndoTidy: Boolean = false,
    onUndoTidy: () -> Unit = {},
) {
    val context = LocalContext.current
    val origin = app.kite.launcher.ui.fluid.HomePressPoint.last
    if (app.kite.launcher.ui.fluid.LocalFluid.current && app.kite.launcher.ui.fluid.gooSupported && origin != null && android.os.Build.VERSION.SDK_INT >= 31) {
        val items = buildList<Triple<ImageVector, String, () -> Unit>> {
            add(Triple(Icons.Outlined.SelfImprovement, if (quiet) "Leave quiet mode" else "Quiet mode") { onQuiet() })
            if (quiet) add(Triple(Icons.Outlined.Schedule, "Change clock") { onQuietClock() })
            if (!quiet) add(Triple(Icons.Outlined.Widgets, "Widgets") { onWidgets() })
            if (!quiet) add(Triple(Icons.Outlined.AutoAwesome, "Tidy up with AI") { onTidy() })
            if (!quiet) add(Triple(Icons.Outlined.Terminal, "Linux mode") { onLinux() })
            if (canUndoTidy) add(Triple(Icons.Outlined.Restore, "Undo last change") { onUndoTidy() })
            add(Triple(Icons.Outlined.Wallpaper, if (onWallpapers != null) "Wallpapers" else "Wallpaper & style") { if (onWallpapers != null) onWallpapers() else SystemActions.openWallpaperPicker(context); Unit })
            add(Triple(Icons.Outlined.Settings, "Home settings") { SystemActions.start(context, Intent(context, SettingsActivity::class.java)); Unit })
        }
        LiquidHomeMenu(origin, items, onDismiss)
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.peakRefreshRate()) {
        HomeMenuRow(Icons.Outlined.SelfImprovement, if (quiet) "Leave quiet mode" else "Quiet mode") {
            onDismiss()
            onQuiet()
        }
        if (quiet) HomeMenuRow(Icons.Outlined.Schedule, "Change clock") {
            onDismiss()
            onQuietClock()
        }
        HomeMenuRow(Icons.Outlined.AutoAwesome, "Tidy up with AI") {
            onDismiss()
            onTidy()
        }
        HomeMenuRow(Icons.Outlined.Terminal, "Linux mode") {
            onDismiss()
            onLinux()
        }
        if (canUndoTidy) {
            HomeMenuRow(Icons.Outlined.Restore, "Undo last change") {
                onDismiss()
                onUndoTidy()
            }
        }
        HomeMenuRow(Icons.Outlined.Widgets, "Widgets") {
            onDismiss()
            onWidgets()
        }
        HomeMenuRow(Icons.Outlined.Wallpaper, if (onWallpapers != null) "Wallpapers" else "Wallpaper & style") {
            onDismiss()
            if (onWallpapers != null) onWallpapers() else SystemActions.openWallpaperPicker(context)
        }
        HomeMenuRow(Icons.Outlined.Settings, "Home settings") {
            SystemActions.start(context, Intent(context, SettingsActivity::class.java))
            onDismiss()
        }
        Spacer(Modifier.height(16.dp))
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun HomeMenuRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    )
}

@Composable
fun RenameDialog(app: AppItem, onRename: (String?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(TextFieldValue(app.label, TextRange(0, app.label.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename app") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Name") },
                supportingText = { Text("Original: ${app.entry.label}") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(onClick = { onRename(text.text); onDismiss() }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (app.label != app.entry.label) {
                    TextButton(onClick = { onRename(null); onDismiss() }) { Text("Reset") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** "Add to group…" / "Add to folder…": pick an existing one or name a new one. */
@Composable
fun GroupPickerDialog(
    title: String,
    groups: List<Pair<String, String>>,
    newLabel: String,
    onPick: (String) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (groups.isNotEmpty()) {
                    LazyColumn(Modifier.heightIn(max = 260.dp)) {
                        items(groups, key = { it.first }) { (id, label) ->
                            ListItem(
                                headlineContent = { Text(label) },
                                leadingContent = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        onPick(id)
                                        onDismiss()
                                    },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(30) },
                    singleLine = true,
                    label = { Text(newLabel) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onCreate(name)
                onDismiss()
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * The home long-press menu as a drop of liquid: it swells out of the spot you pressed, joined to it by a
 * gooey neck, and the rows settle in one by one. Tap outside (or back) and it drains away.
 */
@androidx.annotation.RequiresApi(31)
@Composable
private fun LiquidHomeMenu(origin: androidx.compose.ui.geometry.Offset, items: List<Triple<ImageVector, String, () -> Unit>>, onDismiss: () -> Unit) {
    val floating = app.kite.launcher.ui.fluid.LocalFloatingGlass.current
    val progress = floating.menu
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var closing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { progress.snapTo(0f); progress.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.66f, stiffness = 240f)) }
    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(0f, androidx.compose.animation.core.tween(180))
            onDismiss()
            then()
        }
    }
    androidx.activity.compose.BackHandler { close() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    val veil = floating.veil(dark, cs.surfaceContainerHigh)
    val glass = veil.copy(alpha = 1f)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }
        val rowH = with(density) { 54.dp.toPx() }
        val menuW = with(density) { 248.dp.toPx() }
        val menuH = rowH * items.size + with(density) { 16.dp.toPx() }
        val margin = with(density) { 16.dp.toPx() }
        val gap = with(density) { 20.dp.toPx() }
        // Keep clear of the status and navigation bars: measured against the bare screen height, the last row
        // ("Home settings") ended up under the navigation bar after a long-press low on the screen.
        val bars = WindowInsets.systemBars
        val safeTop = bars.getTop(density) + margin
        val safeBottom = screenH - bars.getBottom(density) - margin
        val left = (origin.x - menuW / 2).coerceIn(margin, (screenW - menuW - margin).coerceAtLeast(margin))
        val top = (if (origin.y + gap + menuH <= safeBottom) origin.y + gap else origin.y - gap - menuH)
            .coerceIn(safeTop, (safeBottom - menuH).coerceAtLeast(safeTop))
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = progress.value.coerceIn(0f, 1f)
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha // no full-screen offscreen buffer
                }
                .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = floating.dim(dark, 0.25f)))
                .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { close() },
        )
        val blur = with(density) { 14.dp.toPx() }
        // Only where the blob travels (press point → menu, plus the spring's overshoot and the blur's spread).
        val reach = blur * 2f + with(density) { 28.dp.toPx() }
        val over = 1.2f // the open spring overshoots a little past the menu's size
        val oL = origin.x + (left - origin.x) * over
        val oT = origin.y + (top - origin.y) * over
        val gooArea = androidx.compose.ui.geometry.Rect(
            minOf(origin.x, left, oL) - reach, minOf(origin.y, top, oT) - reach,
            maxOf(origin.x, left + menuW, oL + menuW * over) + reach, maxOf(origin.y, top + menuH, oT + menuH * over) + reach,
        )
        app.kite.launcher.ui.fluid.BoundedCanvas(gooArea, { renderEffect = app.kite.launcher.ui.fluid.gooEffect(blur, veil.alpha) }) {
            val p = progress.value
            val pc = p.coerceIn(0f, 1f)
            val r = with(density) { 26.dp.toPx() }
            drawCircle(glass, radius = r * (1f - 0.5f * pc), center = origin)
            val l = origin.x + (left - origin.x) * p
            val t = origin.y + (top - origin.y) * p
            val w = (menuW * p).coerceAtLeast(1f)
            val h = (menuH * p).coerceAtLeast(1f)
            drawRoundRect(glass, androidx.compose.ui.geometry.Offset(l, t), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(with(density) { 24.8.dp.toPx() /* the goo rounds it to the 28 dp of the line of light */ }))
        }
        Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()) }
                .size(with(density) { menuW.toDp() }, with(density) { menuH.toDp() })
                .graphicsLayer {
                    alpha = ((progress.value - 0.7f) / 0.3f).coerceIn(0f, 1f)
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                }
                .liquidGlass(RoundedCornerShape(28.dp), fill = 0f, rim = if (dark) 0.6f else 0.9f, lens = false, shadow = false),
        )
        Column(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()) }
                .size(with(density) { menuW.toDp() }, with(density) { menuH.toDp() })
                .padding(vertical = 8.dp),
        ) {
            items.forEachIndexed { i, (icon, title, action) ->
                // Rows fade in one after another, all done by the end of the open (a fixed 0.06 step left the 6th
                // row, "Home settings", stuck at 70 % and looking disabled).
                val step = minOf(0.06f, 0.2f / (items.size - 1).coerceAtLeast(1))
                val local = ((progress.value - 0.45f - i * step) / 0.35f).coerceIn(0f, 1f)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .graphicsLayer {
                            alpha = local
                            translationY = (1f - local) * 8.dp.toPx()
                        }
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { close(action) }
                        .padding(horizontal = 12.dp),
                ) {
                    val ai = icon == Icons.Outlined.AutoAwesome
                    Icon(icon, contentDescription = null, tint = if (ai && !floating.soft) cs.primary else cs.onSurface, modifier = Modifier.size(22.dp))
                    Text(title, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface, modifier = Modifier.padding(start = 14.dp))
                }
            }
        }
    }
}
