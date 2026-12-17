package app.kite.launcher.ui.fluid

import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.Add
import app.kite.launcher.data.ProfileKind
import app.kite.launcher.ai.KiteAI
import androidx.compose.material.icons.outlined.AutoAwesome
import android.content.pm.ShortcutInfo
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.AppItem
import app.kite.launcher.LauncherViewModel
import app.kite.launcher.kite
import app.kite.launcher.system.AppNotification
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.components.ShortcutIcon
import app.kite.launcher.ui.menu.MenuTarget
import app.kite.launcher.ui.menu.menuActions
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private val ActionRowHeight = 86.dp
private val ShortcutRowHeight = 50.dp
private val NotificationRowHeight = 62.dp
private val SectionGap = 8.dp
private val DigestRowHeight = 62.dp
private val MenuPadding = 10.dp

/**
 * The long-press menu as a drop of liquid glass that drips out of the app icon (Android 12+):
 * a gooey neck joins it to the icon, then actions, notifications and shortcuts settle in one by one.
 */
@RequiresApi(31)
@Composable
fun LiquidAppMenu(
    target: MenuTarget,
    anchor: Rect,
    vm: LauncherViewModel,
    onRename: (AppItem) -> Unit,
    onGroup: (MenuTarget) -> Unit,
    onDismiss: () -> Unit,
    onWidgets: ((AppItem) -> Unit)? = null,
    onIcon: ((AppItem) -> Unit)? = null,
) {
    val context = LocalContext.current
    val kite = context.kite
    val app = target.app
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val floating = LocalFloatingGlass.current
    val progress = floating.menu
    var closing by remember { mutableStateOf(false) }

    val shortcuts by produceState(emptyList<ShortcutInfo>(), app.key) { value = kite.apps.shortcutsFor(app.entry) }
    val allNotifications by kite.notifications.byApp.collectAsStateWithLifecycle()
    // A locked app's notifications (and their AI digest) stay out of the menu.
    val appNotifications = if (app.locked) emptyList() else allNotifications[kite.notifications.keyOf(app.entry.packageName, app.entry.user)].orEmpty()
    val notifications = appNotifications.take(2)
    // Fluid AI: two or more notifications get a one-line on-device digest at the top.
    val aiStatus by KiteAI.status.collectAsStateWithLifecycle()
    // Private Space apps never go into an AI prompt: their notifications show as they are, without the digest.
    val showDigest = appNotifications.size >= 2 && aiStatus == KiteAI.Status.Ready && app.entry.profile != ProfileKind.Private
    val digest by produceState<String?>(null, showDigest, appNotifications.map { it.key }) {
        value = if (showDigest) {
            KiteAI.summarizeNotifications(app.label, appNotifications.take(8).map { listOfNotNull(it.title, it.text).joinToString(": ") })
        } else {
            null
        }
    }
    val actions = remember(target) { menuActions(target, vm, onRename, onGroup, onWidgets, onIcon) }
    // At most five bubbles per row so every label stays readable; eight actions become two rows of four.
    val actionRows = remember(actions) {
        val rows = (actions.size + 4) / 5
        if (rows <= 1) listOf(actions) else actions.chunked((actions.size + rows - 1) / rows)
    }

    LaunchedEffect(Unit) { progress.snapTo(0f); progress.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 560f)) }

    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(0f, tween(130))
            onDismiss()
            then()
        }
    }
    BackHandler { close() }

    val cs = MaterialTheme.colorScheme
    val veil = floating.veil(cs.surface.luminance() < 0.5f, cs.surfaceContainerHigh)
    val glass = veil.copy(alpha = 1f)
    val onGlass = cs.onSurface
    val darkGlass = glass.luminance() < 0.5f

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }
        val margin = with(density) { 14.dp.toPx() }
        val gap = with(density) { 10.dp.toPx() }
        val menuW = with(density) { minOf(maxWidth - 28.dp, 340.dp).toPx() }

        // Fixed row heights keep the shape known up front, so the goo can animate before content measures.
        val contentH = with(density) {
            var h = MenuPadding * 2 + ActionRowHeight * actionRows.size
            if (showDigest) h += SectionGap + DigestRowHeight
            if (notifications.isNotEmpty()) h += SectionGap + NotificationRowHeight * notifications.size
            if (shortcuts.isNotEmpty()) h += SectionGap + ShortcutRowHeight * shortcuts.size
            h.toPx()
        }
        val above = anchor.top - gap - contentH > with(density) { 48.dp.toPx() }
        val finalTop = if (above) anchor.top - gap - contentH else (anchor.bottom + gap).coerceAtMost(screenH - contentH - margin)
        val finalLeft = (anchor.center.x - menuW / 2).coerceIn(margin, screenW - menuW - margin)
        val final = Rect(finalLeft, finalTop, finalLeft + menuW, finalTop + contentH)
        val iconRadius = max(anchor.width, anchor.height) * 0.56f
        // The goo rounds corners off by about 3 dp more; drawn that much tighter, they meet the 30 dp line of light.
        val cornerFinal = with(density) { 27.dp.toPx() }

        val noRipple = remember { MutableInteractionSource() }
        // Tap anywhere outside to close; a light dim follows the drop.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = progress.value.coerceIn(0f, 1f)
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha // no full-screen offscreen buffer
                }
                .background(Color.Black.copy(alpha = floating.dim(darkGlass, 0.18f)))
                .clickable(noRipple, null) { close() },
        )

        // 1. The liquid: a bubble around the icon + the menu body, melted together by the goo effect.
        val gooBlur = with(density) { 14.dp.toPx() }
        // Only where the liquid travels: the icon's bubble → the menu (p up to 1.15), plus the blur's spread.
        val reach = gooBlur * 2f + with(density) { 12.dp.toPx() }
        val gooArea = Rect(
            minOf(anchor.center.x - iconRadius * 1.1f, lerp(anchor.center.x - iconRadius, final.left, 1.15f), final.left) - reach,
            minOf(anchor.center.y - iconRadius * 1.1f, lerp(anchor.center.y - iconRadius, final.top, 1.15f), final.top) - reach,
            maxOf(anchor.center.x + iconRadius * 1.1f, lerp(anchor.center.x + iconRadius, final.right, 1.15f), final.right) + reach,
            maxOf(anchor.center.y + iconRadius * 1.1f, lerp(anchor.center.y + iconRadius, final.bottom, 1.15f), final.bottom) + reach,
        )
        BoundedCanvas(gooArea, { renderEffect = gooEffect(gooBlur, veil.alpha) }) {
            val p = progress.value
            val e = p.coerceIn(0f, 1.15f)
            val rect = Rect(
                lerp(anchor.center.x - iconRadius, final.left, e),
                lerp(anchor.center.y - iconRadius, final.top, e),
                lerp(anchor.center.x + iconRadius, final.right, e),
                lerp(anchor.center.y + iconRadius, final.bottom, e),
            )
            val corner = lerp(iconRadius, cornerFinal, p.coerceIn(0f, 1f))
            drawCircle(glass, radius = iconRadius * (1f + 0.08f * p), center = anchor.center)
            drawRoundRect(glass, topLeft = rect.topLeft, size = Size(rect.width.coerceAtLeast(1f), rect.height.coerceAtLeast(1f)), cornerRadius = CornerRadius(corner))
        }

        // The app's icon stays visible, cradled inside the drop it came from.
        val iconDp = with(density) { anchor.width.toDp() }
        AppIcon(
            app.entry,
            iconDp,
            vm.settings.collectAsState().value.themedIcons,
            Modifier.offset { IntOffset(anchor.left.roundToInt(), anchor.top.roundToInt()) },
        )

        // 2. The content, settling in row by row once the drop has formed.
        Box(
            Modifier
                .offset { IntOffset(final.left.roundToInt(), final.top.roundToInt()) }
                .width(with(density) { menuW.toDp() })
                .height(with(density) { contentH.toDp() })
                .clip(RoundedCornerShape(30.dp))
                .clickable(noRipple, null) { },
        ) {
            // Once the drop has settled into the menu, light catches its edge.
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = ((progress.value - 0.55f) / 0.4f).coerceIn(0f, 1f)
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                    }
                    .liquidGlass(RoundedCornerShape(30.dp), fill = 0f, rim = if (darkGlass) 0.6f else 0.9f, lens = false, shadow = false),
            )
            CompositionLocalProvider(LocalGlassBackdrop provides null) {
            Column(Modifier.padding(MenuPadding)) {
                var row = 0
                actionRows.forEach { rowActions ->
                    StaggerRow(progress.value, row++) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(ActionRowHeight),
                        ) {
                            rowActions.forEach { a ->
                                ActionBubble(a.icon, a.label, onGlass, darkGlass, Modifier.weight(1f)) { close { a.run() } }
                            }
                            // Keep a short last row's bubbles the same width as the row above.
                            repeat(actionRows.first().size - rowActions.size) { Box(Modifier.weight(1f)) }
                        }
                    }
                }
                if (showDigest) {
                    Box(Modifier.height(SectionGap))
                    StaggerRow(progress.value, row++) { DigestPill(digest, appNotifications.size) }
                }
                if (notifications.isNotEmpty()) {
                    Box(Modifier.height(SectionGap))
                    notifications.forEach { n ->
                        StaggerRow(progress.value, row++) {
                            NotificationPill(n, app.label, onGlass, darkGlass, onOpen = { close { n.open(context) } }, onDismiss = { kite.notifications.dismiss(n) })
                        }
                    }
                }
                if (shortcuts.isNotEmpty()) {
                    Box(Modifier.height(SectionGap))
                    shortcuts.forEach { sc ->
                        StaggerRow(progress.value, row++) {
                            ShortcutPill(
                                sc,
                                onGlass,
                                onOpen = { close { kite.apps.startShortcut(sc, null) } },
                                onPin = { close { vm.addShortcutToHome(sc) } },
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun StaggerRow(progress: Float, index: Int, content: @Composable () -> Unit) {
    val local = ((progress - 0.45f - index * 0.07f) / 0.35f).coerceIn(0f, 1f)
    Box(
        Modifier.graphicsLayer {
            alpha = local
            translationY = (1f - local) * 10.dp.toPx()
            val s = 0.92f + 0.08f * local
            scaleX = s
            scaleY = s
        },
    ) { content() }
}

@Composable
private fun ActionBubble(icon: ImageVector, label: String, tint: Color, dark: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(46.dp)
                .liquidGlass(CircleShape, tint = if (dark) Color.White else Color.Black, fill = if (dark) 0.12f else 0.06f, rim = 0.5f),
        ) { Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp)) }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

@Composable
private fun NotificationPill(n: AppNotification, appLabel: String, tint: Color, dark: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(NotificationRowHeight - 6.dp)
            .padding(horizontal = 2.dp)
            .liquidGlass(RoundedCornerShape(22.dp), tint = if (dark) Color.White else Color.Black, fill = if (dark) 0.1f else 0.05f, rim = 0.4f)
            .clickable(onClick = onOpen)
            .padding(start = 14.dp, end = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(n.title ?: appLabel, style = MaterialTheme.typography.titleSmall, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            n.text?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = tint.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (n.clearable) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
            ) { Icon(Icons.Outlined.Close, contentDescription = "Dismiss notification", tint = tint.copy(alpha = 0.7f), modifier = Modifier.size(18.dp)) }
        }
    }
}

@Composable
private fun ShortcutPill(sc: ShortcutInfo, tint: Color, onOpen: () -> Unit, onPin: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(ShortcutRowHeight)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .padding(start = 10.dp, end = 2.dp),
    ) {
        ShortcutIcon(sc, 30.dp)
        Text(
            sc.shortLabel?.toString().orEmpty(),
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp),
        )
        // A small glass "+" bubble: pin this shortcut to the home screen.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(end = 6.dp)
                .size(30.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.08f))
                .border(1.dp, tint.copy(alpha = 0.14f), CircleShape)
                .clickable(onClickLabel = "Add to home screen", onClick = onPin),
        ) { Icon(Icons.Rounded.Add, contentDescription = "Add shortcut to home screen", tint = tint.copy(alpha = 0.8f), modifier = Modifier.size(16.dp)) }
    }
}

@Composable
private fun DigestPill(text: String?, count: Int) {
    val cs = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(DigestRowHeight)
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer)))
            .padding(horizontal = 12.dp),
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Outlined.AutoAwesome,
            contentDescription = null,
            tint = cs.onPrimaryContainer,
            modifier = Modifier.size(16.dp),
        )
        androidx.compose.material3.Text(
            text ?: "Summarizing $count notifications…",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onPrimaryContainer.copy(alpha = if (text == null) 0.7f else 1f),
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}
