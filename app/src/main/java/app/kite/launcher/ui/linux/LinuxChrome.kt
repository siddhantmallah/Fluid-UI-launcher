package app.kite.launcher.ui.linux

import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.AppItem
import app.kite.launcher.system.SystemHistory
import app.kite.launcher.ui.components.AppIcon
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Per-style desktop chrome: wallpapers (drawn here, nothing copied), panels and docks for the elementary, Ubuntu and
 * Kali styles. Everything is static until something changes; state changes animate in ≤ 300 ms.
 */

/** Where popovers open below each style's top panel. */
internal fun popoverTop(style: DesktopStyle): Dp = when (style) {
    DesktopStyle.Glass -> 50.dp
    DesktopStyle.Fluid -> 54.dp
    DesktopStyle.Elementary -> 36.dp
    DesktopStyle.Ubuntu -> 38.dp
    DesktopStyle.Kali -> 40.dp
}

/** (time, date) for the panels; recomposes once a minute. */
@Composable
internal fun rememberClockText(datePattern: String = "EEE MMM d"): Pair<String, String> {
    val context = LocalContext.current
    val now = rememberMinuteClock()
    val is24 = remember { DateFormat.is24HourFormat(context) }
    val time = now.format(DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", Locale.getDefault()))
    val date = now.format(DateTimeFormatter.ofPattern(datePattern, Locale.getDefault()))
    return time to date
}

// ---------------------------------------------------------------- wallpapers

/** Static, self-drawn wallpaper for the distro styles. */
@Composable
fun DistroBackdrop(style: DesktopStyle) {
    val p = LocalLinux.current
    Canvas(Modifier.fillMaxSize()) {
        when (style) {
            DesktopStyle.Elementary -> calmHills(p)
            DesktopStyle.Ubuntu -> aubergineRibbons(p)
            DesktopStyle.Kali -> midnightGrid(p)
            DesktopStyle.Glass, DesktopStyle.Fluid -> drawRect(Brush.verticalGradient(listOf(p.bg, p.bg2)))
        }
    }
}

/** elementary style: pale sky, a soft sun glow and three rolling hills. */
private fun DrawScope.calmHills(p: LinuxPalette) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(p.bg, p.bg2)))
    val sun = Offset(w * 0.78f, h * 0.18f)
    val r = w * 0.65f
    drawCircle(Brush.radialGradient(listOf(p.yellow.copy(alpha = if (p.light) 0.20f else 0.08f), Color.Transparent), center = sun, radius = r), radius = r, center = sun)
    val layers = listOf(
        Triple(0.60f, p.accent.copy(alpha = if (p.light) 0.16f else 0.12f), 0.05f),
        Triple(0.71f, p.cyan.copy(alpha = if (p.light) 0.15f else 0.10f), 0.04f),
        Triple(0.82f, p.accent2.copy(alpha = if (p.light) 0.12f else 0.10f), 0.035f),
    )
    layers.forEachIndexed { i, (base, color, amp) ->
        val path = Path().apply {
            moveTo(0f, h * base)
            for (s in 0 until 3) {
                val x0 = w * s / 3f
                val x1 = w * (s + 1) / 3f
                val dir = if ((s + i) % 2 == 0) -1f else 1f
                cubicTo(x0 + (x1 - x0) * 0.35f, h * (base + dir * amp), x0 + (x1 - x0) * 0.65f, h * (base + dir * amp), x1, h * base)
            }
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(path, Brush.verticalGradient(listOf(color, color.copy(alpha = color.alpha * 0.45f)), startY = h * (base - amp), endY = h))
    }
}

/** Ubuntu style: aubergine fading into charcoal with sweeping orange/plum ribbons. */
private fun DrawScope.aubergineRibbons(p: LinuxPalette) {
    val w = size.width
    val h = size.height
    drawRect(Brush.linearGradient(listOf(p.bg, p.bg2), start = Offset.Zero, end = Offset(w * 0.6f, h)))
    val glow = Offset(w * 0.12f, h * 0.22f)
    val r = w * 0.95f
    drawCircle(Brush.radialGradient(listOf(p.accent2.copy(alpha = 0.14f), Color.Transparent), center = glow, radius = r), radius = r, center = glow)
    for (i in 0 until 4) {
        val t = i / 3f
        val top = h * (0.44f - t * 0.12f)
        val path = Path().apply {
            moveTo(-w * 0.1f, h * (0.95f - t * 0.12f))
            cubicTo(w * 0.3f, h * (0.70f - t * 0.10f), w * 0.6f, h * (0.95f - t * 0.25f), w * 1.1f, top)
            lineTo(w * 1.1f, top + h * (0.035f + t * 0.02f))
            cubicTo(w * 0.6f, h * (1.0f - t * 0.25f), w * 0.3f, h * (0.76f - t * 0.10f), -w * 0.1f, h * (1.02f - t * 0.12f))
            close()
        }
        val c = if (i % 2 == 0) p.accent else p.accent2
        drawPath(path, Brush.horizontalGradient(listOf(c.copy(alpha = 0f), c.copy(alpha = 0.24f - i * 0.04f), c.copy(alpha = 0.04f))))
    }
}

/** Kali style: blue-black sky, faint stars, a red horizon and a perspective grid. */
private fun DrawScope.midnightGrid(p: LinuxPalette) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(p.bg, p.bg2, p.bg)))
    val c = Offset(w * 0.5f, h * 0.45f)
    val r = w * 0.85f
    drawCircle(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.13f), Color.Transparent), center = c, radius = r), radius = r, center = c)
    val horizon = h * 0.64f
    val rnd = java.util.Random(7)
    repeat(46) {
        drawCircle(
            p.fg.copy(alpha = 0.05f + rnd.nextFloat() * 0.14f),
            radius = (0.5f + rnd.nextFloat()) * density,
            center = Offset(rnd.nextFloat() * w, rnd.nextFloat() * horizon * 0.92f),
        )
    }
    drawLine(
        Brush.horizontalGradient(listOf(Color.Transparent, p.accent2.copy(alpha = 0.5f), Color.Transparent)),
        Offset(0f, horizon), Offset(w, horizon), strokeWidth = 1.2f * density,
    )
    val line = p.accent.copy(alpha = 0.11f)
    for (k in -9..9) drawLine(line, Offset(w / 2f, horizon), Offset(w / 2f + k * w * 0.16f, h), strokeWidth = 1f)
    var y = 0.012f
    var step = 0.012f
    while (horizon + y * h < h) {
        drawLine(line, Offset(0f, horizon + y * h), Offset(w, horizon + y * h), strokeWidth = 1f)
        step *= 1.4f
        y += step
    }
}

// ---------------------------------------------------------------- shared bits

@Composable
private fun PowerIcon(tint: Color, size: Dp = 16.dp) = Icon(Icons.Rounded.PowerSettingsNew, null, tint = tint, modifier = Modifier.size(size))

/** Battery + percent cluster used by the elementary/Ubuntu/Kali panels. */
@Composable
private fun BatteryCluster(stats: State<SystemHistory>, color: Color, bold: Boolean = true) {
    val b = stats.value.now.battery
    BatteryGlyph(b.percent, b.charging, color)
    Spacer(Modifier.width(5.dp))
    Text("${b.percent}%", style = uiStyle(color, 12.sp, bold = bold))
}

/** A launcher icon for one of the three workspaces, drawn as a rounded tile with a gradient. */
@Composable
private fun GlyphTile(icon: ImageVector, colors: List<Color>, size: Dp, corner: Dp, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.size(size).scale(pressScale(source)).clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(colors))
            .clickable(source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.52f)) }
}

@Composable
private fun LaunchableIcon(app: AppItem, size: Dp, onLaunch: (AppItem, Rect?) -> Unit) {
    val source = remember { MutableInteractionSource() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    Box(
        Modifier.size(size).scale(pressScale(source)).clickable(source, indication = null) { onLaunch(app, bounds) },
        contentAlignment = Alignment.Center,
    ) {
        AppIcon(entry = app.entry, size = size - 2.dp, themed = false, modifier = Modifier.onGloballyPositioned { bounds = it.boundsInRoot() })
    }
}

/** Colours of the three workspace tiles (desktop · terminal · monitor) for the current palette. */
@Composable
private fun workspaceTiles(): List<Pair<ImageVector, List<Color>>> {
    val p = LocalLinux.current
    return listOf(
        Icons.Rounded.Home to listOf(p.accent, p.blue),
        Icons.Rounded.Terminal to listOf(Color(0xFF454545), Color(0xFF1B1B1B)),
        Icons.Rounded.Speed to listOf(p.green, p.cyan),
    )
}

// ---------------------------------------------------------------- elementary style

/** Pantheon-like slim panel: Applications · centred clock · indicators. */
@Composable
fun ElementaryPanel(stats: State<SystemHistory>, onApplications: () -> Unit, onClock: () -> Unit, onTray: () -> Unit) {
    val p = LocalLinux.current
    val (time, date) = rememberClockText()
    BoxWithConstraints(Modifier.fillMaxWidth().height(30.dp).background(p.surface.copy(alpha = if (p.light) 0.62f else 0.55f))) {
        val compact = maxWidth < 380.dp
        val slot = Modifier.clip(RoundedCornerShape(6.dp))
        Text(
            "Applications",
            style = uiStyle(p.fg, 13.sp, bold = true),
            modifier = Modifier.align(Alignment.CenterStart).then(slot).clickable(onClick = onApplications).padding(horizontal = 12.dp, vertical = 5.dp),
        )
        Text(
            if (compact) time else "$date  $time",
            style = uiStyle(p.fg, 13.sp, bold = true),
            modifier = Modifier.align(Alignment.Center).then(slot).clickable(onClick = onClock).padding(horizontal = 10.dp, vertical = 5.dp),
        )
        Row(
            Modifier.align(Alignment.CenterEnd).then(slot).clickable(onClick = onTray).padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BatteryCluster(stats, p.fg)
            Spacer(Modifier.width(10.dp))
            PowerIcon(p.fg)
        }
    }
}

/** Three small dots above the dock: which workspace is showing (Pantheon has no visible switcher). */
@Composable
fun PageDots(page: Int, onSelect: (Int) -> Unit) {
    val p = LocalLinux.current
    Row(Modifier.padding(top = 4.dp, bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(3) { i ->
            val c by animateColorAsState(if (i == page) p.accent else p.dim.copy(alpha = 0.45f), tween(220), label = "pageDot")
            Box(Modifier.clip(CircleShape).clickable { onSelect(i) }.padding(5.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(c))
            }
        }
    }
}

/** Plank-like floating dock: a translucent rounded shelf, centred, with running dots. */
@Composable
fun PlankDock(
    apps: List<AppItem>,
    page: Int,
    onWorkspace: (Int) -> Unit,
    onTerminal: () -> Unit,
    onLaunch: (AppItem, Rect?) -> Unit,
) {
    val p = LocalLinux.current
    val tiles = workspaceTiles()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 10.dp), contentAlignment = Alignment.Center) {
        val slots = ((maxWidth.value - 48 - 3 * 52) / 52).toInt().coerceIn(0, apps.size)
        val shelf = RoundedCornerShape(18.dp)
        Row(
            Modifier.clip(shelf)
                .background(p.surfaceHi.copy(alpha = if (p.light) 0.5f else 0.32f))
                .border(1.dp, if (p.light) Color.White.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.12f), shelf)
                .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tiles.forEachIndexed { i, (icon, colors) ->
                PlankItem(active = page == i) {
                    GlyphTile(icon, colors, 44.dp, 12.dp) { if (i == 1) onTerminal() else onWorkspace(i) }
                }
            }
            apps.take(slots).forEach { app -> PlankItem(active = false) { LaunchableIcon(app, 46.dp, onLaunch) } }
        }
    }
}

@Composable
private fun PlankItem(active: Boolean, content: @Composable () -> Unit) {
    val p = LocalLinux.current
    Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        content()
        val a by animateFloatAsState(if (active) 0.85f else 0f, tween(220), label = "plankDot")
        Box(Modifier.padding(top = 3.dp).size(4.dp).clip(CircleShape).background(p.fg.copy(alpha = a)))
    }
}

// ---------------------------------------------------------------- Ubuntu style

private val UbuntuBar = Color(0xFF0A0A0A)
private val UbuntuText = Color(0xFFF2F2F2)

/** GNOME/Yaru-like top bar: Activities + workspace pill · clock · system menu. Always dark, like the real one. */
@Composable
fun UbuntuTopBar(stats: State<SystemHistory>, page: Int, onActivities: () -> Unit, onClock: () -> Unit, onTray: () -> Unit) {
    val (time, date) = rememberClockText("MMM d")
    BoxWithConstraints(Modifier.fillMaxWidth().height(32.dp).background(UbuntuBar.copy(alpha = 0.95f))) {
        val compact = maxWidth < 380.dp
        Row(
            Modifier.align(Alignment.CenterStart).padding(start = 4.dp).clip(RoundedCornerShape(50))
                .clickable(onClick = onActivities).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!compact) {
                Text("Activities", style = uiStyle(UbuntuText, 13.sp, bold = true))
                Spacer(Modifier.width(9.dp))
            }
            repeat(3) { i ->
                val w by animateDpAsState(if (i == page) 18.dp else 6.dp, tween(250), label = "ubuntuWs")
                Box(
                    Modifier.padding(horizontal = 2.dp).size(width = w, height = 6.dp).clip(CircleShape)
                        .background(UbuntuText.copy(alpha = if (i == page) 1f else 0.45f)),
                )
            }
        }
        Text(
            "$date  $time",
            style = uiStyle(UbuntuText, 13.sp, bold = true),
            modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(50)).clickable(onClick = onClock).padding(horizontal = 10.dp, vertical = 6.dp),
        )
        Row(
            Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).clip(RoundedCornerShape(50))
                .clickable(onClick = onTray).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BatteryCluster(stats, UbuntuText)
            Spacer(Modifier.width(10.dp))
            PowerIcon(UbuntuText)
        }
    }
}

/** Ubuntu-Dock-like vertical launcher on the left, orange dot beside the running workspace, app grid at the bottom. */
@Composable
fun UbuntuDock(
    apps: List<AppItem>,
    page: Int,
    onWorkspace: (Int) -> Unit,
    onTerminal: () -> Unit,
    onShowApps: () -> Unit,
    onLaunch: (AppItem, Rect?) -> Unit,
) {
    val tiles = workspaceTiles()
    BoxWithConstraints(Modifier.fillMaxHeight().width(58.dp).background(Color(0xFF181818).copy(alpha = 0.9f))) {
        val slots = ((maxHeight.value - 3 * 52 - 56 - 12) / 52).toInt().coerceIn(0, apps.size)
        Column(Modifier.fillMaxSize().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            tiles.forEachIndexed { i, (icon, colors) ->
                UbuntuDockItem(running = page == i) {
                    GlyphTile(icon, colors, 40.dp, 10.dp) { if (i == 1) onTerminal() else onWorkspace(i) }
                }
            }
            apps.take(slots).forEach { app -> UbuntuDockItem(running = false) { LaunchableIcon(app, 42.dp, onLaunch) } }
            Spacer(Modifier.weight(1f))
            UbuntuDockItem(running = false) { ShowAppsButton(onShowApps) }
        }
    }
}

@Composable
private fun UbuntuDockItem(running: Boolean, content: @Composable () -> Unit) {
    val p = LocalLinux.current
    val dot by animateFloatAsState(if (running) 1f else 0f, tween(220), label = "ubuntuDot")
    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(start = 2.dp).size(5.dp).clip(CircleShape).background(p.accent.copy(alpha = dot)))
        Box(
            Modifier.padding(start = 2.dp).size(48.dp).clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.10f * dot)),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/** The 3 × 3 dots "show applications" button. */
@Composable
private fun ShowAppsButton(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.size(42.dp).scale(pressScale(source)).clip(RoundedCornerShape(10.dp))
            .clickable(source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(20.dp)) {
            val step = size.width / 3f
            for (r in 0 until 3) for (c in 0 until 3) {
                drawCircle(UbuntuText, radius = step * 0.2f, center = Offset(step * (c + 0.5f), step * (r + 0.5f)))
            }
        }
    }
}

// ---------------------------------------------------------------- Kali style

@Composable
private fun KaliButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(width = 30.dp, height = 28.dp).clip(RoundedCornerShape(4.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun KaliSeparator() {
    val p = LocalLinux.current
    Box(Modifier.padding(horizontal = 4.dp).size(width = 1.dp, height = 18.dp).background(p.border))
}

/** Xfce-like top panel: app menu, launchers, workspace switcher … CPU, battery, clock, power. */
@Composable
fun KaliPanel(
    stats: State<SystemHistory>,
    page: Int,
    onMenu: () -> Unit,
    onWorkspace: (Int) -> Unit,
    onTerminal: () -> Unit,
    onClock: () -> Unit,
    onTray: () -> Unit,
) {
    val p = LocalLinux.current
    val (time, _) = rememberClockText()
    val s = stats.value.now
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(34.dp).background(p.surface.copy(alpha = 0.97f)).drawBehind {
            drawLine(p.border, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), strokeWidth = 1f)
        },
    ) {
        val compact = maxWidth < 392.dp
        Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            KaliButton(onMenu) { Icon(Icons.Rounded.Apps, null, tint = p.accent, modifier = Modifier.size(19.dp)) }
            KaliSeparator()
            KaliButton(onTerminal) { Icon(Icons.Rounded.Terminal, null, tint = p.fg, modifier = Modifier.size(17.dp)) }
            if (!compact) {
                KaliButton({ onWorkspace(2) }) { Icon(Icons.Rounded.Speed, null, tint = p.fg, modifier = Modifier.size(17.dp)) }
                KaliButton({ onWorkspace(0) }) { Icon(Icons.Rounded.Home, null, tint = p.fg, modifier = Modifier.size(17.dp)) }
            }
            KaliSeparator()
            Row(Modifier.clip(RoundedCornerShape(3.dp)).border(1.dp, p.border, RoundedCornerShape(3.dp))) {
                repeat(3) { i ->
                    val bg by animateColorAsState(if (i == page) p.accent else Color.Transparent, tween(200), label = "kaliWs")
                    Box(
                        Modifier.size(width = 22.dp, height = 20.dp).background(bg).clickable { onWorkspace(i) },
                        contentAlignment = Alignment.Center,
                    ) { Text("${i + 1}", style = monoStyle(if (i == page) Color.White else p.dim, 10.sp, bold = true)) }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.clip(RoundedCornerShape(4.dp)).clickable(onClick = onTray).padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrayMeter(s.cpu, p.heat(s.cpu), pct(s.cpu))
                Spacer(Modifier.width(8.dp))
                BatteryCluster(stats, p.fg)
            }
            KaliSeparator()
            Text(
                time,
                style = monoStyle(p.fg, 12.sp, bold = true),
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable(onClick = onClock).padding(horizontal = 4.dp, vertical = 5.dp),
            )
            KaliButton(onTray) { PowerIcon(p.accent2, 17.dp) }
        }
    }
}
