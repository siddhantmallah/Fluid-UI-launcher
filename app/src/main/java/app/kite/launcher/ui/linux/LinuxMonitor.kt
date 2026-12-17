package app.kite.launcher.ui.linux

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.system.SystemHistory
import app.kite.launcher.system.SystemSnapshot
import app.kite.launcher.system.SystemStats
import kotlin.math.abs

/** Approximate load averages (runnable cores) over the last 15 s, 45 s and 90 s of samples. */
internal fun loadAverages(h: SystemHistory): Triple<Float, Float, Float> {
    val cores = h.now.cores.size.coerceAtLeast(1)
    fun avg(n: Int): Float {
        val s = h.cpu.takeLast(n)
        return if (s.isEmpty()) 0f else s.average().toFloat() * cores
    }
    return Triple(avg(15), avg(45), avg(90))
}

internal fun pct(v: Float): String = "%.0f%%".format(v * 100f)

/** Groups cores into clusters by their top clock: "0-3 @ 2.0 GHz". */
internal fun clusters(s: SystemSnapshot): List<String> =
    s.cores.groupBy { it.maxMHz }.toSortedMap().map { (max, cs) ->
        val ids = if (cs.size == 1) "${cs.first().index}" else "${cs.first().index}-${cs.last().index}"
        val now = cs.maxOf { it.curMHz }
        "cpu$ids  ${"%.2f".format(now / 1000f)}/${"%.2f".format(max / 1000f)} GHz"
    }

private val Gap = 12.dp

/** Workspace 2: an htop / btop style live system monitor. */
@Composable
fun LinuxMonitor(stats: State<SystemHistory>, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(Gap),
    ) {
        OverviewPanel(stats)
        CpuPanel(stats)
        GpuPanel(stats)
        MemoryPanel(stats)
        NetworkPanel(stats)
        ThermalPanel(stats)
        BatteryPanel(stats)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun OverviewPanel(stats: State<SystemHistory>) {
    val p = LocalLinux.current
    val h = stats.value
    val s = h.now
    val (l1, l2, l3) = loadAverages(h)
    val score = s.healthScore
    val scoreColor = when {
        score >= 75 -> p.green
        score >= 50 -> p.yellow
        else -> p.red
    }
    LinuxPanel(if (LocalDesktopStyle.current == DesktopStyle.Glass) "Health" else "htop · otter@fluid", trailing = "up ${SystemStats.formatDuration(s.uptimeMs)}") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RingGauge(score / 100f, scoreColor, Modifier.size(84.dp), stroke = 8.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$score", style = uiStyle(p.fg, 22.sp, bold = true))
                    Text("health", style = uiStyle(p.dim, 9.sp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                StatRow("load avg", "%.2f %.2f %.2f".format(l1, l2, l3), p.accent2)
                StatRow("cores", "${s.cores.count { it.curMHz > 0 }}/${s.cores.size} online")
                StatRow("cpu", if (s.cpuMeasured) "measured" else "estimated (clocks)", if (s.cpuMeasured) p.green else p.yellow)
                StatRow("launcher", pct(s.selfCpu) + " of 1 core", p.magenta)
                StatRow("thermal", s.thermalLabel, thermalColor(p, s.thermalStatus))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("CPU", s.cpu, p.accent, Modifier.weight(1f))
            MiniStat("GPU", s.gpu, p.magenta, Modifier.weight(1f))
            MiniStat("MEM", s.ram, p.blue, Modifier.weight(1f))
            MiniStat("DSK", s.storage, p.yellow, Modifier.weight(1f))
        }
    }
}

@Composable
private fun MiniStat(label: String, value: Float?, color: Color, modifier: Modifier) {
    val p = LocalLinux.current
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(p.bg.copy(alpha = 0.45f)).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = uiStyle(p.dim, 9.sp, bold = true))
        Text(value?.let { pct(it) } ?: "n/a", style = uiStyle(if (value == null) p.dim else color, 15.sp, bold = true))
        Spacer(Modifier.height(4.dp))
        GlowBar(value ?: 0f, color, height = 4.dp)
    }
}

internal fun thermalColor(p: LinuxPalette, status: Int): Color = when {
    status <= 0 -> p.green
    status == 1 -> p.cyan
    status == 2 -> p.yellow
    else -> p.red
}

@Composable
private fun CpuPanel(stats: State<SystemHistory>) {
    val p = LocalLinux.current
    val h = stats.value
    val s = h.now
    LinuxPanel("CPU · ${SystemStats.chipName()}", trailing = pct(s.cpu), trailingColor = p.heat(s.cpu)) {
        Box(Modifier.fillMaxWidth().height(112.dp)) {
            LiveGraph(h.cpu, s.time, p.accent, Modifier.fillMaxSize())
            Text("100%", style = uiStyle(p.dim, 9.sp), modifier = Modifier.align(Alignment.TopStart))
            Text("90s", style = uiStyle(p.dim, 9.sp), modifier = Modifier.align(Alignment.BottomStart))
        }
        Spacer(Modifier.height(10.dp))
        val cores = s.cores
        if (cores.isEmpty()) {
            Text("waiting for /sys/devices/system/cpu …", style = uiStyle(p.dim, 11.sp))
        } else {
            val split = cores.size > 4
            val half = (cores.size + 1) / 2
            val left = if (split) cores.take(half) else cores
            val right = if (split) cores.drop(half) else emptyList()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    left.forEach { c -> HtopMeter("${c.index}", c.load, pct(c.load), Modifier.fillMaxWidth()) }
                }
                if (split) Column(Modifier.weight(1f)) {
                    right.forEach { c -> HtopMeter("${c.index}", c.load, pct(c.load), Modifier.fillMaxWidth()) }
                }
            }
            Spacer(Modifier.height(8.dp))
            clusters(s).forEach { Text(it, style = uiStyle(p.dim, 10.sp)) }
        }
    }
}

@Composable
private fun GpuPanel(stats: State<SystemHistory>) {
    val p = LocalLinux.current
    val h = stats.value
    val s = h.now
    val name = s.gpuName ?: "GPU"
    val gpu = s.gpu
    LinuxPanel(
        "GPU · $name",
        trailing = gpu?.let { pct(it) + (s.gpuMHz?.let { m -> " · $m MHz" } ?: "") } ?: "n/a",
        trailingColor = gpu?.let { p.heat(it) },
    ) {
        if (gpu != null && h.gpu.size >= 2) {
            LiveGraph(h.gpu, s.time, p.magenta, Modifier.fillMaxWidth().height(90.dp))
        } else {
            Box(
                Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(12.dp))
                    .border(1.dp, p.border.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .background(p.bg.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (gpu == null) "GPU load hidden by this phone" else "sampling…",
                        style = uiStyle(p.dim, 11.sp, bold = true),
                    )
                    Text("vendor GPU counters are not readable by apps", style = uiStyle(p.dim.copy(alpha = 0.7f), 9.sp))
                }
            }
        }
    }
}

@Composable
private fun MemoryPanel(stats: State<SystemHistory>) {
    val p = LocalLinux.current
    val h = stats.value
    val s = h.now
    LinuxPanel("Memory & storage", trailing = if (s.lowMemory) "LOW MEMORY" else pct(s.ram), trailingColor = if (s.lowMemory) p.red else p.blue) {
        LiveGraph(h.ram, s.time, p.blue, Modifier.fillMaxWidth().height(56.dp))
        Spacer(Modifier.height(10.dp))
        LabeledBar("Mem", s.ram, p.blue, "${SystemStats.formatBytes(s.ramUsed)} / ${SystemStats.formatBytes(s.ramTotal)}")
        Spacer(Modifier.height(8.dp))
        LabeledBar("Swp", 0f, p.dim, "zram managed by Android")
        Spacer(Modifier.height(8.dp))
        LabeledBar("/data", s.storage, p.yellow, "${SystemStats.formatBytes(s.storageUsed)} / ${SystemStats.formatBytes(s.storageTotal)}")
    }
}

@Composable
private fun LabeledBar(label: String, fraction: Float, color: Color, detail: String) {
    val p = LocalLinux.current
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(label, style = uiStyle(color, 11.sp, bold = true), modifier = Modifier.weight(1f))
            Text(detail, style = uiStyle(p.dim, 10.sp), maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        GlowBar(fraction, color, height = 8.dp)
    }
}

@Composable
private fun NetworkPanel(stats: State<SystemHistory>) {
    val p = LocalLinux.current
    val h = stats.value
    val s = h.now
    LinuxPanel("Network · all interfaces", trailing = "live") {
        MirrorGraph(h.netRx, h.netTx, s.time, p.green, p.cyan, Modifier.fillMaxWidth().height(96.dp))
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("▼ rx ${SystemStats.formatRate(s.netRxBps)}", style = uiStyle(p.green, 11.sp, bold = true))
            Text("▲ tx ${SystemStats.formatRate(s.netTxBps)}", style = uiStyle(p.cyan, 11.sp, bold = true))
        }
        val peakRx = h.netRx.maxOrNull() ?: 0L
        val peakTx = h.netTx.maxOrNull() ?: 0L
        Text("peak 90s  rx ${SystemStats.formatRate(peakRx)} · tx ${SystemStats.formatRate(peakTx)}", style = uiStyle(p.dim, 10.sp))
    }
}

@Composable
private fun ThermalPanel(stats: State<SystemHistory>) {
    val p = LocalLinux.current
    val h = stats.value
    val s = h.now
    val temp = s.battery.tempC
    LinuxPanel("Thermals · sensors", trailing = temp?.let { "%.1f°C".format(it) } ?: "n/a", trailingColor = temp?.let { p.heat(((it - 25f) / 20f).coerceIn(0f, 1f)) }) {
        if (h.tempC.size >= 2) {
            // 20 °C … 50 °C mapped onto the graph height.
            LiveGraph(h.tempC.map { ((it - 20f) / 30f).coerceIn(0f, 1f) }, s.time, p.red, Modifier.fillMaxWidth().height(64.dp))
            Spacer(Modifier.height(8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("status", style = uiStyle(p.dim, 11.sp), modifier = Modifier.weight(1f))
            Pill(s.thermalLabel.uppercase(), thermalColor(p, s.thermalStatus))
        }
        Spacer(Modifier.height(6.dp))
        val head = s.thermalHeadroom
        if (head != null) {
            LabeledBar("headroom", head.coerceIn(0f, 1f), p.heat(head.coerceIn(0f, 1f)), "%.0f%% of throttle limit".format(head * 100f))
        } else {
            StatRow("headroom", "not reported (Android 11+)")
        }
    }
}

@Composable
private fun BatteryPanel(stats: State<SystemHistory>) {
    val p = LocalLinux.current
    val b = stats.value.now.battery
    val color = when {
        b.charging -> p.green
        b.percent <= 15 -> p.red
        b.percent <= 35 -> p.yellow
        else -> p.accent
    }
    LinuxPanel("Power · acpi", trailing = if (b.charging) "⚡ charging" else "discharging", trailingColor = if (b.charging) p.green else p.dim) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RingGauge(b.percent / 100f, color, Modifier.size(84.dp), stroke = 8.dp) {
                Text("${b.percent}%", style = uiStyle(p.fg, 18.sp, bold = true), textAlign = TextAlign.Center)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                StatRow("source", b.plug ?: "battery")
                b.currentMa?.let { StatRow("current", "%+d mA".format(it), if (it >= 0) p.green else p.yellow) }
                b.voltageMv?.let { StatRow("voltage", "%.2f V".format(it / 1000f)) }
                if (b.currentMa != null && b.voltageMv != null) {
                    StatRow("power", "%.2f W".format(abs(b.currentMa) * b.voltageMv / 1_000_000f), p.accent2)
                }
                StatRow("health", b.health, if (b.health == "Good") p.green else p.yellow)
                b.cycles?.let { StatRow("cycles", "$it") }
                b.timeToFullMs?.let { StatRow("full in", SystemStats.formatDuration(it), p.green) }
                b.technology?.let { StatRow("chemistry", it) }
            }
        }
    }
}
