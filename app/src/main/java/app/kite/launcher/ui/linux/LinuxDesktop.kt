package app.kite.launcher.ui.linux

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.AppItem
import app.kite.launcher.system.SystemHistory

private val FetchFont = 10.5.sp

private val quickCommands = listOf("neofetch", "htop", "theme", "ls", "sensors", "free -h", "ip a", "passgen", "matrix", "fortune", "ottersay hello", "cal")

/** Workspace 1: neofetch hero, live widgets, ~/Desktop shortcuts and one-tap commands. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinuxDesktop(
    stats: State<SystemHistory>,
    apps: List<AppItem>,
    desktopApps: List<AppItem>,
    onLaunch: (AppItem, Rect?) -> Unit,
    onActivities: () -> Unit,
    onRun: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalLinux.current
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        NeofetchCard(stats, apps.size)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CpuWidget(stats, Modifier.weight(1f))
            RingWidget(stats, "mem", Modifier.weight(1f)) { s -> Triple(s.ram, pct(s.ram), p.blue) }
            RingWidget(stats, "bat", Modifier.weight(1f)) { s ->
                val b = s.battery
                Triple(b.percent / 100f, "${b.percent}%" + if (b.charging) "⚡" else "", if (b.charging) p.green else if (b.percent <= 15) p.red else p.accent)
            }
        }
        LinuxPanel("~/Desktop", trailing = "${desktopApps.size} items") {
            desktopApps.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { app -> AppTile(app, onLaunch, Modifier.weight(1f), iconSize = 46) }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bg.copy(alpha = 0.5f))
                    .border(1.dp, p.border, RoundedCornerShape(12.dp)).clickable(onClick = onActivities).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("$ ", style = monoStyle(p.green, 12.sp, bold = true))
                Text("ls /usr/bin", style = monoStyle(p.fg, 12.sp), modifier = Modifier.weight(1f))
                Text("${apps.size} apps →", style = monoStyle(p.accent, 12.sp, bold = true))
            }
        }
        LinuxPanel("Quick commands", trailing = "tap to run") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quickCommands.forEach { cmd ->
                    Text(
                        "$ $cmd",
                        style = monoStyle(p.accent, 12.sp),
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(p.accent.copy(alpha = 0.1f))
                            .border(1.dp, p.accent.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .clickable { onRun(cmd) }.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun NeofetchCard(stats: State<SystemHistory>, appCount: Int) {
    val p = LocalLinux.current
    val context = LocalContext.current
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val charPx = remember(density) { measurer.measure("0123456789", monoStyle(p.fg, FetchFont)).size.width / 10f }
    LinuxPanel("~ $ neofetch", trailing = "live") {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = with(density) { maxWidth.toPx() / charPx }.toInt().coerceAtLeast(20)
            val h = stats.value
            val style = LocalDesktopStyle.current
            val text: AnnotatedString = remember(h.now.time, p, cols, appCount, style) {
                val lines = neofetchLines(context, h, p, appCount, cols, style)
                val builder = AnnotatedString.Builder()
                lines.forEachIndexed { i, l ->
                    builder.append(segsToAnnotated(l, p))
                    if (i < lines.lastIndex) builder.append("\n")
                }
                builder.toAnnotatedString()
            }
            Text(text, style = monoStyle(p.fg, FetchFont), softWrap = false, maxLines = 40)
        }
    }
}

@Composable
private fun CpuWidget(stats: State<SystemHistory>, modifier: Modifier) {
    val p = LocalLinux.current
    val h = stats.value
    LinuxPanel(null, modifier.height(118.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("cpu", style = monoStyle(p.dim, 10.sp, bold = true), modifier = Modifier.weight(1f))
            LiveDot(p.accent)
        }
        Text(pct(h.now.cpu), style = monoStyle(p.heat(h.now.cpu), 20.sp, bold = true))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            LiveGraph(h.cpu, h.now.time, p.accent, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun RingWidget(
    stats: State<SystemHistory>,
    label: String,
    modifier: Modifier,
    read: (app.kite.launcher.system.SystemSnapshot) -> Triple<Float, String, Color>,
) {
    val p = LocalLinux.current
    val (value, text, color) = read(stats.value.now)
    LinuxPanel(null, modifier.height(118.dp)) {
        Text(label, style = monoStyle(p.dim, 10.sp, bold = true))
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            RingGauge(value, color, Modifier.size(68.dp), stroke = 6.dp) {
                Text(text, style = monoStyle(p.fg, 12.sp, bold = true), maxLines = 1)
            }
        }
    }
}

/** Picks dock apps: a browser, dialer, camera and messenger when installed, else the first apps. */
fun pickDockApps(apps: List<AppItem>, count: Int): List<AppItem> {
    val groups = listOf(
        listOf("chrome", "browser", "firefox", "brave", "opera", "internet", "edge", "duckduckgo", "vivaldi"),
        listOf("dialer", "incallui", ".phone"),
        listOf("camera"),
        listOf("messaging", "mms", "messages", "whatsapp", "telegram", "signal"),
    )
    val picked = mutableListOf<AppItem>()
    for (g in groups) {
        apps.firstOrNull { a -> a !in picked && g.any { a.entry.packageName.lowercase().contains(it) } }?.let { picked += it }
    }
    for (a in apps) {
        if (picked.size >= count) break
        if (a !in picked) picked += a
    }
    return picked.take(count)
}
