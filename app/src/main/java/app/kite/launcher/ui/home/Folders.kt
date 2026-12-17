package app.kite.launcher.ui.home

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.key
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.layout.boundsInRoot
import android.content.pm.ShortcutInfo
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Add
import app.kite.launcher.ui.fluid.FluidAlertDialog as AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.kite.launcher.AppItem
import app.kite.launcher.data.HomeItem
import app.kite.launcher.data.Settings
import app.kite.launcher.kite
import app.kite.launcher.search.Matcher
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.components.AppTile
import app.kite.launcher.ui.components.CoordsHolder
import app.kite.launcher.ui.components.ItemGestureCallbacks
import app.kite.launcher.ui.components.LocalBadges
import app.kite.launcher.ui.components.NotificationBadge
import app.kite.launcher.ui.components.ShortcutIcon
import app.kite.launcher.ui.components.itemGestures
import app.kite.launcher.ui.fluid.LocalFluid
import app.kite.launcher.ui.fluid.LongPressAnchor
import app.kite.launcher.ui.fluid.gooEffect
import app.kite.launcher.ui.fluid.gooSupported
import app.kite.launcher.ui.fluid.liquidGlass
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** Icon + label tile with launcher gestures — shared by folders and pinned shortcuts. */
@Composable
private fun HomeTile(
    label: String,
    iconSize: Dp,
    showLabel: Boolean,
    labelShadow: Shadow?,
    description: String,
    onClick: (Rect?) -> Unit,
    onLongRelease: () -> Unit,
    onDragStart: (root: Offset, iconSize: Size) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    icon: @Composable (Modifier) -> Unit,
) {
    val coords = remember { CoordsHolder() }
    val interaction = remember { MutableInteractionSource() }
    val iconPx = with(LocalDensity.current) { iconSize.toPx() }
    val callbacks = ItemGestureCallbacks(
        onTap = { onClick(coords.boundsInRoot()) },
        onLongRelease = {
            LongPressAnchor.last = coords.boundsInRoot()
            onLongRelease()
        },
        onDragStart = { root, _ -> onDragStart(root, Size(iconPx, iconPx)) },
        onDrag = onDrag,
        onDragEnd = onDragEnd,
    )
    Column(
        Modifier
            // No clip, so notification dots can sit just outside the icon; Fluid design gives feedback with
            // the squish instead of a grey square.
            .then(if (LocalFluid.current) Modifier else Modifier.clip(RoundedCornerShape(18.dp)).indication(interaction, ripple()))
            .itemGestures(callbacks, interaction)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                onClick(label = "Open") { onClick(null); true }
                onLongClick(label = "Options") { onLongRelease(); true }
            }
            .padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon(Modifier.onGloballyPositioned { coords.value = it })
        if (showLabel) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium.copy(shadow = labelShadow),
                color = LocalContentColor.current,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
            )
        }
    }
}

/**
 * Pixel-style folder icon: a soft squircle (liquid glass in Fluid design) with up to four app icons
 * arranged for how many there are — one big, two on a diagonal, three in a triangle, four in a grid.
 */
@Composable
fun FolderIcon(apps: List<AppItem>, size: Dp, themed: Boolean, modifier: Modifier = Modifier) {
    val badges = LocalBadges.current
    val count = apps.sumOf { badges(it.entry) }
    val fluid = LocalFluid.current
    val cs = MaterialTheme.colorScheme
    // The same size, place and corners as the app icons next to it: some styles leave room for a shadow.
    val ios = app.kite.launcher.ui.components.LocalIconLook.current == app.kite.launcher.data.IconLook.IOS
    val inset = size * iconTrim()
    val lift = size * iconLift()
    val tile = size - inset * 2
    val shape = RoundedCornerShape(tile * if (ios) 0.29f else 0.34f)
    Box(modifier.size(size)) {
        Box(
            Modifier
                .fillMaxSize()
                .offset(y = -lift)
                .padding(inset)
                .then(
                    if (fluid) Modifier.liquidGlass(shape, tint = Color.White, fill = 0.34f, rim = 0.7f)
                    else Modifier.clip(shape).background(cs.secondaryContainer.copy(alpha = 0.92f)),
                ),
        ) {
            // Like iOS: rows of three once there are more than four, filled from the top left.
            val shown = apps.take(if (ios && apps.size > 4) 9 else 4)
            // (x, y, scale) as fractions of the folder size.
            val slots: List<Triple<Float, Float, Float>> = when (shown.size) {
                0 -> emptyList()
                in 1..9 if ios -> {
                    val across = if (shown.size > 4) 3 else 2
                    val edge = 0.115f
                    val gap = if (across == 3) 0.045f else 0.05f
                    val each = (1f - 2 * edge - gap * (across - 1)) / across
                    List(shown.size) { i -> Triple(edge + (each + gap) * (i % across), edge + (each + gap) * (i / across), each) }
                }
                1 -> listOf(Triple(0.19f, 0.19f, 0.62f))
                2 -> listOf(Triple(0.1f, 0.1f, 0.46f), Triple(0.44f, 0.44f, 0.46f))
                3 -> listOf(Triple(0.08f, 0.1f, 0.42f), Triple(0.5f, 0.1f, 0.42f), Triple(0.29f, 0.5f, 0.42f))
                else -> listOf(Triple(0.09f, 0.09f, 0.4f), Triple(0.51f, 0.09f, 0.4f), Triple(0.09f, 0.51f, 0.4f), Triple(0.51f, 0.51f, 0.4f))
            }
            shown.zip(slots).forEach { (app, slot) ->
                AppIcon(app.entry, tile * slot.third, themed, Modifier.offset(tile * slot.first, tile * slot.second))
            }
        }
        NotificationBadge(count, size, Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp))
    }
}

@Composable
fun FolderTile(
    item: HomeItem,
    apps: List<AppItem>,
    settings: Settings,
    labelShadow: Shadow?,
    actions: HomeActions,
) {
    if (item.w > 1 || item.h > 1) {
        ExpandedFolder(item, apps, settings, actions)
        return
    }
    val iconSize = settings.iconSize.dp.dp
    // A springy "gulp" whenever an app lands in (or leaves) the folder.
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(apps.size) {
        bounce.snapTo(0.78f)
        bounce.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 420f))
    }
    HomeTile(
        label = item.folderName,
        iconSize = iconSize,
        showLabel = settings.homeLabels,
        labelShadow = labelShadow,
        description = "Folder ${item.folderName}, ${apps.size} apps",
        onClick = { bounds -> actions.openFolder(item, bounds) },
        onLongRelease = { actions.startResize(item) },
        onDragStart = { root, size -> actions.beginDrag(DragPayload.FromWorkspace(item, null), root, Offset(size.width / 2, size.height / 2), size) },
        onDrag = actions::dragTo,
        onDragEnd = actions::endDrag,
    ) { mod ->
        FolderIcon(apps, iconSize, settings.themedIcons, mod.graphicsLayer { scaleX = bounce.value; scaleY = bounce.value })
    }
}

/** A deep shortcut pinned to the home screen (e.g. "New message", or a website added from Chrome). */
@Composable
fun ShortcutTile(item: HomeItem, settings: Settings, labelShadow: Shadow?, actions: HomeActions) {
    val repo = LocalContext.current.kite.apps
    val iconSize = settings.iconSize.dp.dp
    val shortcut by produceState<ShortcutInfo?>(null, item.ref) { value = repo.shortcutFor(item) }
    val label = shortcut?.shortLabel?.toString()?.takeIf { it.isNotBlank() } ?: item.shortcutLabel
    HomeTile(
        label = label,
        iconSize = iconSize,
        showLabel = settings.homeLabels,
        labelShadow = labelShadow,
        description = label,
        onClick = { bounds -> actions.launchShortcut(item, bounds) },
        onLongRelease = { actions.startResize(item) },
        onDragStart = { root, size -> actions.beginDrag(DragPayload.FromWorkspace(item, null), root, Offset(size.width / 2, size.height / 2), size) },
        onDrag = actions::dragTo,
        onDragEnd = actions::endDrag,
    ) { mod ->
        val sc = shortcut
        if (sc != null) {
            ShortcutIcon(sc, iconSize, mod)
        } else {
            Box(mod.size(iconSize).clip(RoundedCornerShape(iconSize * 0.3f)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)))
        }
    }
}

/**
 * An open folder (or app-drawer group). In Fluid design it grows out of the folder icon as a drop of liquid
 * glass; elsewhere it scales in from the centre. Tap the title to rename, "Add apps" to fill it.
 */
@Composable
fun FolderPopup(
    title: String,
    key: Any,
    apps: List<AppItem>,
    settings: Settings,
    onLaunch: (AppItem, Rect?) -> Unit,
    onAppLongPress: (AppItem) -> Unit,
    onRename: ((String) -> Unit)?,
    onDismiss: () -> Unit,
    origin: Rect? = null,
    subtitle: String? = null,
    onAddApps: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onAppDragStart: ((AppItem, Offset, Size) -> Unit)? = null,
    onAppDrag: (Offset) -> Unit = {},
    onAppDragEnd: () -> Unit = {},
    reveal: Animatable<Float, AnimationVector1D>? = null,
) {
    var name by remember(key) { mutableStateOf(title) }
    // Long-press and move an app to drag it out: the panel melts away (but stays composed, so the drag keeps
    // its finger) and closes once the app is dropped.
    var draggingOut by remember(key) { mutableStateOf(false) }
    val shown by androidx.compose.animation.core.animateFloatAsState(if (draggingOut) 0f else 1f, tween(160), label = "folderOut")
    val fluid = LocalFluid.current
    val reduced = app.kite.launcher.ui.components.rememberReducedMotion()
    // 0 = shut (the folder icon), 1 = open. The caller can share it, so the wallpaper blur follows the panel.
    val own = remember(key) { Animatable(0f) }
    val progress = reveal ?: own
    val scope = rememberCoroutineScope()
    var closing by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) {
        progress.snapTo(0f)
        if (reduced) progress.snapTo(1f) else progress.animateTo(1f, FolderOpenSpring)
    }
    val focus = LocalFocusManager.current
    fun close() {
        if (closing) return
        closing = true
        focus.clearFocus()
        if (onRename != null && name.trim() != title && name.isNotBlank()) onRename(name)
        scope.launch {
            // Back into the icon on the same path it came out on, a little quicker.
            if (reduced) progress.snapTo(0f) else progress.animateTo(0f, FolderCloseSpring)
            onDismiss()
        }
    }
    BackHandler(enabled = !draggingOut) { close() }

    val noRipple = remember { MutableInteractionSource() }
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val iconSize = settings.iconSize.dp.dp
    val columns = 4

    val floating = app.kite.launcher.ui.fluid.LocalFloatingGlass.current
    val dark = cs.surface.luminance() < 0.5f
    BoxWithConstraints(
        Modifier.fillMaxSize().graphicsLayer {
            // Steps back for a menu opened on one of its apps.
            alpha = shown * if (floating.soft) 1f - floating.menu.value.coerceIn(0f, 1f) else 1f
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
        },
    ) {
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }
        // Foldables: the panel opens on the side of the fold its icon is on (book), or in the half it's in
        // (tabletop), so it never lies across the fold.
        val window = app.kite.launcher.ui.adaptive.LocalWindowLayout.current
        val book = window.bookFold
        val table = window.tabletop
        val margin = with(density) { 16.dp.toPx() }
        val startSide = book != null && (origin?.center?.x ?: 0f) < book.centerX
        val paneL = if (book == null || startSide) 0f else book.right
        val paneR = if (book == null) screenW else if (startSide) book.left else screenW
        val lowerHalf = table != null && (origin?.center?.y ?: 0f) > table.centerY
        val bandT = if (table == null || !lowerHalf) 0f else table.bottom
        val bandB = if (table == null) screenH else if (lowerHalf) screenH else table.top
        val paneW = with(density) { (paneR - paneL).toDp() }
        val bandH = with(density) { (bandB - bandT).toDp() }
        val width = minOf(paneW - 32.dp, 380.dp)
        val rowsCount = max(1, ceil(apps.size / columns.toFloat()).toInt())
        val gridH = (iconSize + 44.dp) * rowsCount
        val extra = (if (subtitle != null) 22.dp else 0.dp) + (if (onAddApps != null) 56.dp else 0.dp) + (if (footer != null) 48.dp else 0.dp)
        val height = minOf(76.dp + gridH + extra + 20.dp, if (table != null) bandH - 32.dp else maxHeight * 0.78f)
        val wPx = with(density) { width.toPx() }
        val hPx = with(density) { height.toPx() }
        val left = (paneL + paneR - wPx) / 2
        val topMin = maxOf(bandT + margin, if (table == null || lowerHalf) with(density) { 56.dp.toPx() } else with(density) { 40.dp.toPx() })
        val topMax = (bandB - hPx - if (table != null) margin else with(density) { 24.dp.toPx() }).coerceAtLeast(topMin)
        val top = if (origin != null) (origin.center.y - hPx / 2).coerceIn(topMin, topMax)
        else ((bandT + bandB - hPx) / 2).coerceIn(topMin, topMax)
        val final = Rect(left, top, left + wPx, top + hPx)

        // Dim + tap outside to close.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = progress.value.coerceIn(0f, 1f)
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha // no full-screen offscreen buffer
                }
                .background(Color.Black.copy(alpha = floating.dim(dark, 0.38f)))
                .clickable(noRipple, null, enabled = !draggingOut) { close() },
        )

        val glass = cs.surfaceContainer
        val panelShape = RoundedCornerShape(34.dp)
        val cornerPx = with(density) { 34.dp.toPx() }
        val from = origin?.takeIf { it.width > 1f && it.height > 1f }
        // A container transform, all on the GPU: the panel is laid out once at its final size and only its layer
        // moves, scales and is clipped. Opening, it starts as exactly the folder icon (same box, same corners)
        // and grows into the panel; closing, it shrinks back into the icon. Nothing is re-measured or
        // re-blurred per frame, which is what made the old liquid version stutter.
        Box(
            Modifier
                .offset { IntOffset(final.left.roundToInt(), final.top.roundToInt()) }
                .width(width)
                .height(height)
                .graphicsLayer {
                    val p = progress.value
                    val q = p.coerceIn(0f, 1f)
                    if (from != null) {
                        // Scaled so the icon's box fits inside the panel, then clipped down to exactly that box.
                        val s0 = maxOf(from.width / wPx, from.height / hPx).coerceIn(0.05f, 1f)
                        val scale = lerp(s0, 1f, p)
                        scaleX = scale
                        scaleY = scale
                        translationX = lerp(from.center.x, final.center.x, q) - final.center.x
                        translationY = lerp(from.center.y, final.center.y, q) - final.center.y
                        val clipW = lerp(from.width / s0, wPx, q)
                        val clipH = lerp(from.height / s0, hPx, q)
                        val r = lerp(minOf(from.width, from.height) * 0.34f / s0, cornerPx, q).coerceAtMost(minOf(clipW, clipH) / 2f)
                        shape = RevealShape(clipW, clipH, r)
                        // Melt into the icon underneath at the very start and end, instead of a pale square popping.
                        alpha = (p / 0.18f).coerceIn(0f, 1f)
                    } else {
                        val scale = 0.9f + 0.1f * p
                        scaleX = scale
                        scaleY = scale
                        alpha = q
                        shape = panelShape
                    }
                    clip = true
                }
                .background(if (fluid) floating.veil(dark, glass) else glass)
                .then(if (fluid) Modifier.liquidGlass(panelShape, fill = 0f, rim = if (dark) 0.6f else 0.9f, lens = false, shadow = false) else Modifier)
                .clickable(noRipple, null) { },
        ) {
            Column(
                Modifier
                    .graphicsLayer {
                        // The icons and title arrive once the panel has mostly grown, and leave first on the way back.
                        alpha = if (from == null) 1f else ((progress.value - 0.35f) / 0.45f).coerceIn(0f, 1f)
                    }
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Title pill — tap to rename.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(cs.onSurface.copy(alpha = if (floating.soft) 0.09f else 0.06f))
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                ) {
                    BasicTextField(
                        value = name,
                        readOnly = onRename == null,
                        onValueChange = { name = it.take(32) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge.copy(color = cs.onSurface, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium),
                        cursorBrush = SolidColor(cs.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        modifier = Modifier.width(
                            IntrinsicTextWidth(name, onRename != null, MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium)),
                        ),
                    )
                    if (onRename != null) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Rename", tint = cs.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp).size(16.dp))
                    }
                }
                subtitle?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    apps.chunked(columns).forEachIndexed { rowIndex, row ->
                        Row(Modifier.fillMaxWidth()) {
                            // A folder that fits on one row sits centred, like Pixel.
                            val centred = rowsCount == 1 && row.size < columns
                            if (centred) Spacer(Modifier.weight((columns - row.size) / 2f))
                            row.forEachIndexed { i, app ->
                                // Centred, so long names don't push their icons out of the column.
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    AppTile(
                                        app = app,
                                        iconSize = iconSize,
                                        themed = settings.themedIcons,
                                        showLabel = true,
                                        onClick = { bounds -> onLaunch(app, bounds) },
                                        onLongClick = { onAppLongPress(app) },
                                        onDragStart = onAppDragStart?.let { start ->
                                            { root, size ->
                                                focus.clearFocus()
                                                draggingOut = true
                                                start(app, root, size)
                                            }
                                        },
                                        onDrag = onAppDrag,
                                        onDragEnd = {
                                            onAppDragEnd()
                                            if (onRename != null && name.trim() != title && name.isNotBlank()) onRename(name)
                                            onDismiss()
                                        },
                                    )
                                }
                            }
                            if (centred) Spacer(Modifier.weight((columns - row.size) / 2f))
                            else repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                if (onAddApps != null) {
                    // On glass the colour behind is anyone's guess, so the words stay black or white.
                    val ink = if (floating.soft) cs.onSurface else cs.primary
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(top = 10.dp)
                            .clip(CircleShape)
                            .background(ink.copy(alpha = if (floating.soft) 0.09f else 0.12f))
                            .clickable(onClick = onAddApps)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
                        Text("Add apps", style = MaterialTheme.typography.labelLarge, color = ink, modifier = Modifier.padding(start = 6.dp))
                    }
                }
                footer?.invoke()
            }
        }
    }
}

private val FolderOpenSpring = spring<Float>(dampingRatio = 0.9f, stiffness = 700f)
private val FolderCloseSpring = spring<Float>(dampingRatio = 1f, stiffness = 900f)

/** The visible part of an opening folder: a [w]×[h] rounded box centred in the panel. */
private class RevealShape(private val w: Float, private val h: Float, private val r: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline {
        val left = (size.width - w) / 2f
        val top = (size.height - h) / 2f
        return androidx.compose.ui.graphics.Outline.Rounded(androidx.compose.ui.geometry.RoundRect(left, top, left + w, top + h, CornerRadius(r)))
    }
}

/**
 * Sizes the title field to its text so the pencil sits right after the name — measured in the real style
 * (honouring the phone's font size), so titles are never cut off.
 */
@Composable
private fun IntrinsicTextWidth(text: String, editable: Boolean, style: androidx.compose.ui.text.TextStyle): Dp {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = LocalDensity.current
    val shown = text.ifEmpty { "Folder" }
    val px = remember(shown, style, density) { measurer.measure(shown, style, maxLines = 1).size.width }
    return with(density) { px.toDp() } + (if (editable) 12.dp else 4.dp)
}

/** Pick apps to add to a folder or group. */
@Composable
fun AppPickerDialog(
    title: String,
    apps: List<AppItem>,
    exclude: Set<String>,
    onAdd: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf<String>() }
    val shown = remember(apps, query) {
        val pool = apps.filter { it.key !in exclude }
        if (query.isBlank()) pool else Matcher.rank(pool, query, label = { it.label })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search apps") },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                    items(shown, key = { it.key }) { app ->
                        val checked = app.key in picked
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { if (checked) picked.remove(app.key) else picked.add(app.key) }
                                .padding(vertical = 4.dp, horizontal = 4.dp),
                        ) {
                            AppIcon(app.entry, 36.dp, false)
                            Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 12.dp))
                            Checkbox(checked = checked, onCheckedChange = null)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onAdd(picked.toList())
                onDismiss()
            }, enabled = picked.isNotEmpty()) { Text(if (picked.isEmpty()) "Add" else "Add ${picked.size}") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A folder in the dock: tap (or long-press) to open it in place. */
@Composable
fun DockFolderTile(slot: Int, name: String, apps: List<AppItem>, settings: Settings, actions: HomeActions, size: androidx.compose.ui.unit.Dp? = null) {
    val iconSize = size ?: settings.iconSize.dp.dp
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(apps.size) {
        bounce.snapTo(0.78f)
        bounce.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 420f))
    }
    FolderIcon(
        apps,
        iconSize,
        settings.themedIcons,
        Modifier
            .onGloballyPositioned { bounds = it.boundsInRoot() }
            .graphicsLayer { scaleX = bounce.value; scaleY = bounce.value }
            .clip(RoundedCornerShape(iconSize * 0.3f))
            .combinedClickable(
                onClick = { actions.openDockFolder(slot, bounds) },
                onLongClick = { actions.openDockFolder(slot, bounds) },
                onClickLabel = "Open folder $name",
            ),
    )
}

/**
 * A folder resized to 2×1 or bigger becomes a glass panel: its apps sit right there and open with one tap,
 * so a whole category takes the space of a widget. Tap the panel (or "+N") for the full folder; long-press
 * to move or resize it like any other item.
 */
@Composable
private fun ExpandedFolder(item: HomeItem, apps: List<AppItem>, settings: Settings, actions: HomeActions) {
    val fluid = LocalFluid.current
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var sizePx by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
    val textColor = if (fluid) Color.White else cs.onSecondaryContainer
    val callbacks = ItemGestureCallbacks(
        onTap = { actions.openFolder(item, bounds) },
        onLongRelease = { actions.startResize(item) },
        onDragStart = { root, local -> actions.beginDrag(DragPayload.FromWorkspace(item, null), root, local, sizePx) },
        onDrag = actions::dragTo,
        onDragEnd = actions::endDrag,
    )
    Box(
        Modifier
            .fillMaxSize()
            .padding(6.dp)
            .onGloballyPositioned {
                bounds = it.boundsInRoot()
                sizePx = androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())
            }
            .itemGestures(callbacks),
    ) {
        // The folder's own colour, taken from its icons; the name sits in a tab that melts into the corner.
        val tint = rememberIconTint(apps)
        val tabH = 30.dp
        val tabText = if (tint.luminance() > 0.55f) Color.Black.copy(alpha = 0.85f) else Color.White
        GooeyFolderShape(tint, tabH, item.folderName, Modifier.matchParentSize())
        // One-column panels are narrow: smaller type and tighter padding so more of the name fits.
        val narrow = item.w <= 1
        Text(
            item.folderName,
            style = if (narrow) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = tabText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .height(tabH)
                .widthIn(max = 150.dp)
                .padding(start = if (narrow) 8.dp else 14.dp, end = if (narrow) 8.dp else 16.dp, top = if (narrow) 8.dp else 6.dp),
        )
        BoxWithConstraints(Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp, bottom = 8.dp, top = tabH)) {
            // Fit as many apps as the panel's real size allows (cells are often taller than wide), shrinking
            // icons a little before giving up and showing "+N".
            val full = settings.iconSize.dp.dp
            val titleH = 26.dp
            fun gridFor(icon: androidx.compose.ui.unit.Dp, withTitle: Boolean): Pair<Int, Int> {
                val step = icon * 1.22f
                val h = maxHeight - (if (withTitle) titleH else 0.dp)
                return (maxWidth / step).toInt().coerceAtLeast(1) to (h / step).toInt().coerceAtLeast(1)
            }
            val showTitle = false
            var icon = full
            var grid = gridFor(icon, showTitle)
            while (grid.first * grid.second < apps.size && icon > full * 0.72f) {
                icon *= 0.92f
                grid = gridFor(icon, showTitle)
            }
            val gCols = grid.first
            val gRows = grid.second
            val fits = gCols * gRows
            val shown = if (apps.size > fits) apps.take(fits - 1) else apps
            val more = apps.size - shown.size
            Column(Modifier.fillMaxSize()) {
                if (showTitle) {
                    Text(
                        item.folderName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.height(titleH).padding(start = 6.dp, top = 2.dp),
                    )
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val cw = maxWidth / gCols
                    val ch = maxHeight / gRows
                    shown.forEachIndexed { i, app ->
                        key(app.key) {
                            var appBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
                            Box(Modifier.offset(cw * (i % gCols), ch * (i / gCols)).size(cw, ch), contentAlignment = Alignment.Center) {
                                AppIcon(
                                    app.entry,
                                    icon,
                                    settings.themedIcons,
                                    Modifier
                                        .onGloballyPositioned { appBounds = it.boundsInRoot() }
                                        .clip(RoundedCornerShape(icon * 0.3f))
                                        .clickable(onClickLabel = app.label) { actions.launch(app, appBounds) },
                                )
                            }
                        }
                    }
                    if (more > 0) {
                        val i = shown.size
                        Box(Modifier.offset(cw * (i % gCols), ch * (i / gCols)).size(cw, ch), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier
                                    .size(icon)
                                    .clip(RoundedCornerShape(icon * 0.3f))
                                    .background(textColor.copy(alpha = 0.18f))
                                    .clickable { actions.openFolder(item, bounds) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("+$more", color = textColor, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Average of the folder's icon colours (vivid pixels count more), deepened a little for contrast. */
@Composable
private fun rememberIconTint(apps: List<AppItem>): Color {
    val context = LocalContext.current
    val fallback = MaterialTheme.colorScheme.secondary
    val tint by produceState(fallback, apps.map { it.key }) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                var r = 0f
                var g = 0f
                var b = 0f
                var weight = 0f
                val px = 20
                apps.take(6).forEach { app ->
                    val drawable = app.entry.info.getIcon(0) ?: return@forEach
                    val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(bmp)
                    drawable.setBounds(0, 0, px, px)
                    drawable.draw(canvas)
                    val hsv = FloatArray(3)
                    for (y in 0 until px) for (x in 0 until px) {
                        val c = bmp.getPixel(x, y)
                        val a = android.graphics.Color.alpha(c) / 255f
                        if (a < 0.5f) continue
                        android.graphics.Color.colorToHSV(c, hsv)
                        val w = a * (0.15f + hsv[1] * hsv[2])
                        r += android.graphics.Color.red(c) * w
                        g += android.graphics.Color.green(c) * w
                        b += android.graphics.Color.blue(c) * w
                        weight += w
                    }
                    bmp.recycle()
                }
                if (weight == 0f) fallback else {
                    val avg = Color(r / weight / 255f, g / weight / 255f, b / weight / 255f)
                    androidx.compose.ui.graphics.lerp(avg, Color.Black, 0.18f)
                }
            }.getOrDefault(fallback)
        }
    }
    return tint
}

/**
 * The big folder's silhouette: a panel plus a name tab in its top-right corner, drawn as liquid (metaball
 * goo) so the tab melts into the panel instead of sitting on it, filled with the folder's own colour.
 */
@Composable
private fun GooeyFolderShape(tint: Color, tabH: Dp, name: String, modifier: Modifier) {
    val density = LocalDensity.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val tabW = with(density) {
        (measurer.measure(name, labelStyle, maxLines = 1).size.width.toDp() + 30.dp).coerceIn(56.dp, 150.dp)
    }
    val goo = LocalFluid.current && gooSupported && Build.VERSION.SDK_INT >= 31
    val blur = with(density) { 9.dp.toPx() }
    Canvas(modifier.graphicsLayer { if (goo) renderEffect = gooEffect(blur, 0.62f) else alpha = 0.62f }) {
        val tab = tabH.toPx()
        val radius = 26.dp.toPx()
        val tw = tabW.toPx().coerceAtMost(size.width * 0.8f)
        // Panel starts half a tab down; the tab sticks up out of the top-right corner.
        drawRoundRect(tint, topLeft = Offset(0f, tab * 0.55f), size = androidx.compose.ui.geometry.Size(size.width, size.height - tab * 0.55f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius))
        drawRoundRect(tint, topLeft = Offset(size.width - tw, 0f), size = androidx.compose.ui.geometry.Size(tw, tab), cornerRadius = androidx.compose.ui.geometry.CornerRadius(tab / 2))
    }
}
