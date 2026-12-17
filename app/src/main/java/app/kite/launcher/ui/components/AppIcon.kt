package app.kite.launcher.ui.components

import androidx.compose.ui.draw.drawBehind
import android.content.pm.ShortcutInfo
import androidx.compose.foundation.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import app.kite.launcher.ui.fluid.LocalFluid
import app.kite.launcher.ui.fluid.LongPressAnchor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kite.launcher.AppItem
import app.kite.launcher.data.AppEntry
import app.kite.launcher.data.IconFinish
import app.kite.launcher.data.IconStyle
import app.kite.launcher.data.IconTone
import app.kite.launcher.kite

/** The chosen icon pack's package ("" = the apps' own icons). */
val LocalIconPack = androidx.compose.runtime.staticCompositionLocalOf { "" }

/** Pixel icon shape and "themed icons for every app", from Settings. */
val LocalIconShape = androidx.compose.runtime.staticCompositionLocalOf { app.kite.launcher.data.IconShape.System }
val LocalThemeAllIcons = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Built-in icon style and tone, and per-app icon choices ("Change icon"). */
val LocalIconLook = androidx.compose.runtime.staticCompositionLocalOf { app.kite.launcher.data.IconLook.Original }
val LocalIconTone = androidx.compose.runtime.staticCompositionLocalOf { app.kite.launcher.data.IconTone.Light }
val LocalIconOverrides = androidx.compose.runtime.staticCompositionLocalOf { emptyMap<String, String>() }

/** Quiet mode: icons in grey and no notification badges. */
val LocalQuiet = androidx.compose.runtime.staticCompositionLocalOf { false }
private val GreyFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) })

/** A finger on the icon dims it, at once. */
private val PressedFilter = androidx.compose.ui.graphics.ColorFilter.tint(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.28f), androidx.compose.ui.graphics.BlendMode.SrcAtop)

@Composable
fun rememberIconStyle(themed: Boolean): IconStyle {
    val cs = MaterialTheme.colorScheme
    val bg = cs.primaryContainer.toArgb()
    val fg = cs.onPrimaryContainer.toArgb()
    val pack = LocalIconPack.current
    val shape = LocalIconShape.current
    val themeAll = LocalThemeAllIcons.current
    val look = LocalIconLook.current
    val night = cs.background.luminance() < 0.5f
    val finish = when (LocalIconTone.current) {
        IconTone.Light -> IconFinish.Light
        IconTone.Dark -> IconFinish.Dark
        IconTone.Auto -> if (night) IconFinish.Dark else IconFinish.Light
        IconTone.Clear -> if (night) IconFinish.ClearDark else IconFinish.ClearLight
        IconTone.Tinted -> if (night) IconFinish.TintedDark else IconFinish.TintedLight
    }
    val tint = if (finish.tinted) cs.primary.toArgb() else 0
    return remember(themed, bg, fg, pack, shape, themeAll, look, finish, tint) { IconStyle(themed, bg, fg, pack, shape, themeAll, look, finish, tint) }
}

@Composable
fun AppIcon(entry: AppEntry, size: Dp, themed: Boolean, modifier: Modifier = Modifier, pressed: Boolean = false) {
    val repo = LocalContext.current.kite.apps
    val px = with(LocalDensity.current) { size.roundToPx() }
    val style = rememberIconStyle(themed)
    val override = LocalIconOverrides.current[entry.key]
    val bitmap by produceState(repo.cachedIcon(entry, px, style, override), entry.key, entry.info, px, style, override) {
        // Cold start: show last run's icon from disk at once; the fresh render below always replaces it.
        if (value == null) repo.savedIcon(entry, px, style, override)?.let { value = it }
        value = repo.icon(entry, px, style, override)
    }
    IconImage(bitmap, size, modifier, pressed)
}

@Composable
fun ShortcutIcon(shortcut: ShortcutInfo, size: Dp, modifier: Modifier = Modifier) {
    val repo = LocalContext.current.kite.apps
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bitmap by produceState<ImageBitmap?>(null, shortcut.id, shortcut.`package`, px) {
        value = repo.shortcutIcon(shortcut, px)
    }
    IconImage(bitmap, size, modifier)
}

@Composable
private fun IconImage(bitmap: ImageBitmap?, size: Dp, modifier: Modifier, pressed: Boolean = false) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, modifier = Modifier.fillMaxSize(), colorFilter = if (pressed) PressedFilter else if (LocalQuiet.current) GreyFilter else null)
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(size * 0.08f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            )
        }
    }
}

/**
 * Icon + label. Tap opens, long-press opens the app menu, long-press-and-move starts a drag
 * (when [onDragStart] is set). Reports icon bounds so the app can zoom out of its icon.
 */
/** Per-cell look from contrast-aware icons (null: use the screen-wide colour). */
val LocalCellTone = androidx.compose.runtime.compositionLocalOf<app.kite.launcher.data.CellTone?> { null }

@Composable
fun AppTile(
    app: AppItem,
    iconSize: Dp,
    themed: Boolean,
    showLabel: Boolean,
    onClick: (Rect?) -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    labelShadow: Shadow? = null,
    dimmed: Boolean = false,
    suggested: Boolean = false,
    onDragStart: ((root: Offset, iconSize: Size) -> Unit)? = null,
    onDrag: (Offset) -> Unit = {},
    onDragEnd: () -> Unit = {},
) {
    val iconCoords = remember { CoordsHolder() }
    val interaction = remember { MutableInteractionSource() }
    val badge = LocalBadges.current(app.entry)
    val iconPx = with(LocalDensity.current) { iconSize.toPx() }
    val callbacks = ItemGestureCallbacks(
        onTap = { onClick(iconCoords.boundsInRoot()) },
        onLongRelease = {
            LongPressAnchor.last = iconCoords.boundsInRoot()
            onLongClick()
        },
        onDragStart = onDragStart?.let { start -> { root, _ -> start(root, Size(iconPx, iconPx)) } },
        onDrag = onDrag,
        onDragEnd = onDragEnd,
    )
    Column(
        modifier
            // No clip, so notification dots can sit just outside the icon; Fluid design gives feedback with
            // the squish instead of a grey square.
            .then(if (LocalFluid.current) Modifier else Modifier.clip(RoundedCornerShape(18.dp)).indication(interaction, ripple()))
            .itemGestures(callbacks, interaction)
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append(app.label)
                    if (app.locked) append(", locked")
                    if (suggested) append(", suggested app")
                    if (badge > 0) append(if (badge == 1) ", 1 notification" else ", $badge notifications")
                }
                onClick(label = "Open") { onClick(null); true }
                onLongClick(label = "App options") { onLongClick(); true }
            }
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .alpha(if (dimmed) 0.45f else 1f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val ring = if (suggested) {
            Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f), CircleShape).padding(4.dp)
        } else {
            Modifier
        }
        // Fluid: icons give a little under your finger and settle back without wobbling.
        val pressed by interaction.collectIsPressedAsState()
        val squish by animateFloatAsState(
            if (pressed && LocalFluid.current) 0.93f else 1f,
            spring(dampingRatio = 0.78f, stiffness = 900f),
            label = "squish",
        )
        val tone = LocalCellTone.current
        val plate = tone?.plate
        Box(
            ring
                .graphicsLayer { scaleX = squish; scaleY = squish }
                // Contrast-aware: a soft halo separates the icon from a busy patch of wallpaper.
                .then(
                    if (plate != null) Modifier.drawBehind {
                        drawCircle(
                            androidx.compose.ui.graphics.Brush.radialGradient(
                                listOf(plate, plate.copy(alpha = plate.alpha * 0.5f), androidx.compose.ui.graphics.Color.Transparent),
                                center, size.minDimension * 0.78f,
                            ),
                            radius = size.minDimension * 0.78f,
                        )
                    } else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            AppIcon(app.entry, if (suggested) iconSize - 8.dp else iconSize, themed, Modifier.onGloballyPositioned { iconCoords.value = it }, pressed)
            if (!LocalQuiet.current) NotificationBadge(badge, iconSize, Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp))
            if (app.locked) LockBadge(iconSize, Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp))
        }
        if (showLabel) {
            val tinted = tone?.text
            val tintedColor by androidx.compose.animation.animateColorAsState(tinted ?: LocalContentColor.current, label = "labelTone")
            Text(
                text = app.label,
                // With a plate behind the label, a shadow only muddies it.
                style = MaterialTheme.typography.labelMedium.copy(shadow = if (plate != null) null else labelShadow),
                color = tintedColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(top = 6.dp, start = 2.dp, end = 2.dp)
                    .then(if (plate != null) Modifier.clip(RoundedCornerShape(8.dp)).background(plate).padding(horizontal = 5.dp, vertical = 1.dp) else Modifier),
            )
        }
    }
}

/** Small padlock on a locked app's icon. */
@Composable
fun LockBadge(iconSize: Dp, modifier: Modifier = Modifier) {
    val d = (iconSize * 0.36f).coerceIn(14.dp, 22.dp)
    Box(
        modifier
            .size(d)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Filled.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(d * 0.62f),
        )
    }
}
