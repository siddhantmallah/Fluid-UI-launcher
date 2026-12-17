package app.kite.launcher.ui.home

import android.app.ActivityOptions
import android.os.Process
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.kite.launcher.data.AppEntry
import app.kite.launcher.kite
import app.kite.launcher.system.AppUsage
import app.kite.launcher.system.SystemActions
import app.kite.launcher.system.SystemHistory
import app.kite.launcher.system.SystemSnapshot
import app.kite.launcher.system.SystemStats
import app.kite.launcher.system.UsageToday
import app.kite.launcher.ui.components.AppIcon
import app.kite.launcher.ui.fluid.GlassLook
import app.kite.launcher.ui.fluid.LocalGlass
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// ---------------------------------------------------------------- look

/**
 * The widget's palette: neutrals that follow the launcher's light / dark theme, one accent (the wallpaper's
 * primary colour), and amber / red that only appear when something actually needs attention.
 */
private class Ink(val dark: Boolean, val accent: Color, glass: GlassLook) {
    private val fill = if (glass.on) (0.94f * glass.fillScale).coerceIn(0.55f, 0.94f) else 0.94f
    val top = if (dark) Color(0xFF232326).copy(alpha = fill) else Color(0xFFFFFFFF).copy(alpha = fill)
    val bottom = if (dark) Color(0xFF19191B).copy(alpha = fill) else Color(0xFFF4F4F6).copy(alpha = fill)
    val rimTop = if (dark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.05f)
    val rimBottom = if (dark) Color.White.copy(alpha = 0.04f) else Color.Black.copy(alpha = 0.08f)
    val text = if (dark) Color(0xFFF5F5F7) else Color(0xFF1D1D1F)
    val text2 = text.copy(alpha = if (dark) 0.62f else 0.6f)
    val text3 = text.copy(alpha = if (dark) 0.4f else 0.42f)
    val track = text.copy(alpha = if (dark) 0.11f else 0.08f)
    val warn = if (dark) Color(0xFFFFB340) else Color(0xFFC46A00)
    val alert = if (dark) Color(0xFFFF6B60) else Color(0xFFD70015)
    val shadow = !glass.on

    fun tone(level: Level) = when (level) {
        Level.Ok -> accent
        Level.Warn -> warn
        Level.Alert -> alert
    }
}

@Composable
private fun rememberInk(): Ink {
    val cs = MaterialTheme.colorScheme
    val glass = LocalGlass.current
    val dark = cs.surface.luminance() < 0.5f
    return remember(dark, cs.primary, glass) { Ink(dark, cs.primary, glass) }
}

private enum class Level { Ok, Warn, Alert }

private fun TextStyle.tnum() = copy(fontFeatureSettings = "tnum")

private fun style(size: TextUnit, color: Color, weight: FontWeight = FontWeight.Normal, tracking: TextUnit = 0.sp) =
    TextStyle(color = color, fontSize = size, lineHeight = size * 1.2f, fontWeight = weight, letterSpacing = tracking)

private fun numStyle(size: TextUnit, color: Color, weight: FontWeight = FontWeight.Medium) =
    TextStyle(
        color = color, fontSize = size, lineHeight = size * 1.1f, fontWeight = weight,
        letterSpacing = if (size.value >= 22f) (-0.6).sp else 0.sp, fontFeatureSettings = "tnum",
    )

// ---------------------------------------------------------------- readings

private fun pctOf(f: Float) = (f * 100).roundToInt().coerceIn(0, 100)

private fun gb(b: Long): String = if (b >= 100_000_000_000L) "%.0f".format(b / 1e9) else "%.1f".format(b / 1e9)

private fun usedOf(used: Long, total: Long) =
    if (total >= 1_000_000_000L) "${gb(used)} / ${gb(total)} GB" else "${SystemStats.formatBytes(used)} / ${SystemStats.formatBytes(total)}"

private fun ghz(mhz: Int) = if (mhz >= 1000) "%.1f GHz".format(mhz / 1000f) else "$mhz MHz"

private fun ramLevel(s: SystemSnapshot) = if (s.lowMemory || s.ram >= 0.92f) Level.Warn else Level.Ok

private fun storageLevel(s: SystemSnapshot) = when {
    s.storage >= 0.96f -> Level.Alert
    s.storage >= 0.88f -> Level.Warn
    else -> Level.Ok
}

private fun heatLevel(s: SystemSnapshot): Level {
    val t = s.battery.tempC ?: 0f
    return when {
        s.thermalStatus >= 3 || t >= 45f -> Level.Alert
        s.thermalStatus == 2 || t >= 40f -> Level.Warn
        else -> Level.Ok
    }
}

/** One calm word or two for the header: what, if anything, needs attention right now. */
private fun statusOf(s: SystemSnapshot): Pair<Level, String> = when {
    heatLevel(s) == Level.Alert -> Level.Alert to "Hot"
    storageLevel(s) == Level.Alert -> Level.Alert to "Storage full"
    heatLevel(s) == Level.Warn -> Level.Warn to "Warm"
    ramLevel(s) == Level.Warn -> Level.Warn to "Low memory"
    storageLevel(s) == Level.Warn -> Level.Warn to "Storage low"
    s.cpu >= 0.85f -> Level.Ok to "Busy"
    else -> Level.Ok to "All good"
}

/** The latest sample plus the gliding values every layout draws from. */
private class Vitals(
    val hist: SystemHistory,
    val cpu: State<Float>,
    val ram: State<Float>,
    val storage: State<Float>,
    val tempC: State<Float>,
    /** GPU load, or the GPU clock as a share of the highest seen when only the clock is readable; null when hidden. */
    val gpu: State<Float>?,
    val gpuIsClock: Boolean,
) {
    val now: SystemSnapshot get() = hist.now
    val heat: Float get() = ((tempC.value - 20f) / 25f).coerceIn(0f, 1f)
}

/** One app in "Most used today". */
private class TopApp(val entry: AppEntry, val ms: Long)

/** What the "Most used today" list shows. */
private sealed interface UsageView {
    data object Loading : UsageView
    data object NoAccess : UsageView
    data class Ready(val apps: List<TopApp>) : UsageView
}

private class UsageActions(val open: (AppEntry, androidx.compose.ui.geometry.Rect?) -> Unit, val grant: () -> Unit)

@Composable
private fun glide(target: Float, ms: Int = 300): State<Float> =
    animateFloatAsState(target, tween(ms, easing = FastOutSlowInEasing), label = "glide")

// ---------------------------------------------------------------- widget

/**
 * System health: CPU, memory, storage, battery temperature and GPU in a calm, theme-aware card, plus the apps
 * you've spent the most time in today. [w]×[h] is the size in home-grid cells (2×1 up to 4×4). Sampling (and
 * the once-a-minute usage refresh) runs only while the widget is [visible] and the launcher is started.
 */
@Composable
fun SystemHealthWidget(w: Int, h: Int, modifier: Modifier = Modifier, visible: Boolean = true) {
    val context = LocalContext.current
    val flow = remember(context) { SystemStats.history(context) }
    // Sample only while the widget is on screen (pages beside the current one stay composed) and the
    // launcher is in front; otherwise keep the last reading and let SystemStats stop polling.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var hist by remember { mutableStateOf(flow.value) }
    LaunchedEffect(visible, lifecycle) {
        if (visible) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { flow.collect { hist = it } }
    }

    // "Most used today": every size except the two smallest strips. AppUsage caches for a minute, so coming
    // back to the home screen never costs more than one query a minute.
    val wantsApps = !(h <= 1 && w <= 3)
    var usageToday by remember { mutableStateOf<UsageToday?>(null) }
    LaunchedEffect(visible, lifecycle, wantsApps) {
        if (visible && wantsApps) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                usageToday = AppUsage.today(context)
                delay(AppUsage.REFRESH_MS)
            }
        }
    }
    val repo = remember(context) { context.kite.apps }
    val entries by repo.apps.collectAsState()
    val byPackage = remember(entries) {
        val me = Process.myUserHandle()
        entries.groupBy { it.packageName }.mapValues { (_, list) -> list.firstOrNull { it.user == me } ?: list.first() }
    }
    val usage: UsageView = remember(usageToday, byPackage) {
        val u = usageToday
        when {
            u == null -> UsageView.Loading
            !u.hasAccess -> UsageView.NoAccess
            else -> UsageView.Ready(u.apps.mapNotNull { t -> byPackage[t.packageName]?.let { TopApp(it, t.foregroundMs) } }.take(3))
        }
    }
    val view = LocalView.current
    val actions = remember(context, view) {
        UsageActions(
            open = { entry, bounds ->
                val rect = bounds?.let {
                    android.graphics.Rect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt())
                }
                val options = rect?.let { ActivityOptions.makeScaleUpAnimation(view, it.left, it.top, it.width(), it.height()).toBundle() }
                val started = repo.launch(entry, rect, options) ||
                    context.packageManager.getLaunchIntentForPackage(entry.packageName)?.let { SystemActions.start(context, it) } == true
                if (!started) SystemActions.toast(context, "Can't open ${entry.label}")
            },
            grant = { AppUsage.openAccessSettings(context) },
        )
    }

    val now = hist.now
    val peak = remember { mutableIntStateOf(0) }
    val mhz = now.gpuMHz
    SideEffect { if (mhz != null && mhz > peak.intValue) peak.intValue = mhz }
    val cpu = glide(now.cpu)
    val ram = glide(now.ram)
    val storage = glide(now.storage)
    val tempC = glide(now.battery.tempC ?: 25f)
    val gpuLoad = glide(now.gpu ?: if (mhz != null) mhz / maxOf(peak.intValue, mhz, 1).toFloat() else 0f)
    val vitals = Vitals(hist, cpu, ram, storage, tempC, if (now.gpu != null || mhz != null) gpuLoad else null, now.gpu == null)

    val ink = rememberInk()
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier
            .fillMaxSize()
            .padding(6.dp)
            .then(
                if (ink.shadow) {
                    Modifier.shadow(
                        8.dp, shape, clip = false,
                        ambientColor = Color.Black.copy(alpha = if (ink.dark) 0.3f else 0.12f),
                        spotColor = Color.Black.copy(alpha = if (ink.dark) 0.4f else 0.18f),
                    )
                } else Modifier,
            )
            .clip(shape)
            .background(Brush.verticalGradient(listOf(ink.top, ink.bottom)))
            .border(1.dp, Brush.verticalGradient(listOf(ink.rimTop, ink.rimBottom)), shape)
            .semantics {
                contentDescription = if (hist.ready) {
                    "System health: ${statusOf(now).second}. CPU ${pctOf(now.cpu)} percent, memory ${pctOf(now.ram)} percent, " +
                        "storage ${pctOf(now.storage)} percent used."
                } else "Reading sensors"
            },
    ) {
        Crossfade(hist.ready, label = "ready") { ready ->
            if (!ready) {
                ReadingSensors(ink, strip = h <= 1, visible)
            } else when {
                h <= 1 -> StripLayout(vitals, ink, w, usage, actions)
                w <= 2 -> NarrowLayout(vitals, ink, usage, actions)
                h <= 2 -> WideLayout(vitals, ink, usage, actions)
                else -> TallLayout(vitals, ink, usage, actions, roomy = w >= 4)
            }
        }
    }
}

// ---------------------------------------------------------------- layouts

/** 2×1: CPU and memory rings. 3×1 adds battery temperature; 4×1 also shows today's top app. */
@Composable
private fun StripLayout(v: Vitals, ink: Ink, w: Int, usage: UsageView, actions: UsageActions) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
        // As many rings as fit at a readable size (one on a single cell).
        val wanted = if (w >= 4) 4 else if (w >= 3) 3 else 2
        val count = (1..wanted).last { n -> n == 1 || (maxWidth - 8.dp * (n - 1)) / n >= 44.dp }
        val ring = minOf(maxHeight, (maxWidth - 8.dp * (count - 1)) / count, 104.dp)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            CpuRing(v, ink, ring)
            if (count >= 2) RamRing(v, ink, ring)
            if (count >= 3) HeatRing(v, ink, ring)
            if (count >= 4) TopAppTile(usage, ink, actions, ring)
        }
    }
}

/**
 * 2×2 to 2×4: header, two rings, then memory / storage rows and the top apps as room allows. With no room for
 * rows (2×2) the rings are CPU and RAM; otherwise CPU and battery, and RAM moves to a row with its total.
 */
@Composable
private fun NarrowLayout(v: Vitals, ink: Ink, usage: UsageView, actions: UsageActions) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
        val header = 20.dp
        val appsMin = 58.dp // title + one row
        val metric = 38.dp
        var ring = minOf((maxWidth - 12.dp) / 2, 92.dp)
        var left = maxHeight - header - 10.dp
        val showApps = left - ring - 12.dp >= appsMin
        if (!showApps) ring = minOf(ring, left).coerceAtLeast(40.dp)
        left -= ring + 12.dp
        // Storage and battery rows only when the apps still get at least two rows (or one when it's all that fits).
        val metrics = when {
            !showApps -> 0
            left - metric * 2 >= appsMin + 40.dp -> 2
            left - metric >= appsMin + 40.dp -> 1
            else -> 0
        }
        Column(Modifier.fillMaxSize()) {
            Header(v, ink, compact = true)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                CpuRing(v, ink, ring)
                if (metrics > 0) HeatRing(v, ink, ring) else RamRing(v, ink, ring)
            }
            if (metrics > 0) {
                Spacer(Modifier.height(12.dp))
                RamRow(v, ink)
                if (metrics > 1) {
                    Spacer(Modifier.height(10.dp))
                    StorageRow(v, ink)
                }
            }
            if (showApps) {
                Spacer(Modifier.height(12.dp))
                TopApps(usage, ink, actions, Modifier.fillMaxWidth().weight(1f), compact = true)
            }
        }
    }
}

/** 3×2 and 4×2: the live CPU graph on the left; memory and today's top apps on the right. */
@Composable
private fun WideLayout(v: Vitals, ink: Ink, usage: UsageView, actions: UsageActions) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 13.dp)) {
        val compact = maxWidth < 300.dp
        Column(Modifier.fillMaxSize()) {
            Header(v, ink, compact = compact)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().weight(1f)) {
                ChartBlock(v, ink, Modifier.weight(if (compact) 0.85f else 1f).fillMaxHeight(), big = false)
                Spacer(Modifier.width(if (compact) 14.dp else 18.dp))
                Column(Modifier.weight(if (compact) 1.15f else 1f).fillMaxHeight()) {
                    RamRow(v, ink, short = compact)
                    Spacer(Modifier.height(12.dp))
                    TopApps(usage, ink, actions, Modifier.fillMaxWidth().weight(1f), compact = true)
                }
            }
        }
    }
}

/** 3×3 to 4×4: header, a larger graph, a grid of vitals, then the top apps with their share of the day. */
@Composable
private fun TallLayout(v: Vitals, ink: Ink, usage: UsageView, actions: UsageActions, roomy: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
        val chart = (maxHeight * 0.3f).coerceIn(92.dp, 160.dp)
        val gridRow = 40.dp
        val appsRow = 42.dp
        val appsTitle = 22.dp
        val left = maxHeight - 20.dp - 12.dp - chart - 14.dp - 14.dp
        val gridRows = when {
            left - gridRow * 2 - 10.dp >= appsTitle + appsRow * 2 -> 2
            left - gridRow >= appsTitle + appsRow -> 1
            else -> 0
        }
        Column(Modifier.fillMaxSize()) {
            Header(v, ink, compact = !roomy)
            Spacer(Modifier.height(12.dp))
            ChartBlock(v, ink, Modifier.fillMaxWidth().height(chart), big = true)
            // 4 wide: a 2×2 grid with used / total values. 3 wide: memory on its own row, then storage % and battery.
            if (gridRows > 0) {
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth()) {
                    RamRow(v, ink, Modifier.weight(1f))
                    if (roomy) {
                        Spacer(Modifier.width(18.dp))
                        StorageRow(v, ink, Modifier.weight(1f))
                    }
                }
            }
            if (gridRows > 1) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    if (roomy) {
                        BatteryRow(v, ink, Modifier.weight(1f))
                        Spacer(Modifier.width(18.dp))
                        GpuOrThermalRow(v, ink, Modifier.weight(1f))
                    } else {
                        StorageRow(v, ink, Modifier.weight(1f), short = true)
                        Spacer(Modifier.width(16.dp))
                        BatteryRow(v, ink, Modifier.weight(1f), short = true)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            TopApps(usage, ink, actions, Modifier.fillMaxWidth().weight(1f), compact = false)
        }
    }
}

// ---------------------------------------------------------------- pieces

@Composable
private fun Header(v: Vitals, ink: Ink, compact: Boolean) {
    val (level, word) = statusOf(v.now)
    Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (compact) "System" else "System health",
            style = style(13.sp, ink.text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        // The status word only when it fits whole; the coloured dot always says it.
        Box(Modifier.padding(start = 8.dp).size(6.dp).background(ink.tone(level), CircleShape))
        FitRow(squeezeFirst = false) {
            Text(
                word, style = style(12.sp, if (level == Level.Ok) ink.text2 else ink.tone(level), FontWeight.Medium),
                maxLines = 1, modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun CpuRing(v: Vitals, ink: Ink, size: Dp) =
    Ring({ v.cpu.value }, { "${pctOf(v.cpu.value)}" }, "%", "CPU", ink.accent, ink, size)

@Composable
private fun RamRing(v: Vitals, ink: Ink, size: Dp) =
    Ring({ v.ram.value }, { "${pctOf(v.ram.value)}" }, "%", "RAM", ink.tone(ramLevel(v.now)), ink, size)

@Composable
private fun HeatRing(v: Vitals, ink: Ink, size: Dp) =
    Ring({ v.heat }, { "${v.tempC.value.roundToInt()}" }, "°", "Battery", ink.tone(heatLevel(v.now)), ink, size)

/** A clean progress ring: neutral track, one coloured arc with round ends, the value in the middle. */
@Composable
private fun Ring(progress: () -> Float, value: () -> String, unit: String, label: String, tone: Color, ink: Ink, size: Dp) {
    val density = LocalDensity.current
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = this.size.minDimension * 0.085f
            val d = this.size.minDimension - stroke
            val tl = Offset((this.size.width - d) / 2f, (this.size.height - d) / 2f)
            drawArc(ink.track, 0f, 360f, false, tl, Size(d, d), style = Stroke(stroke))
            val p = progress().coerceIn(0f, 1f)
            if (p > 0.002f) drawArc(tone, -90f, 360f * p, false, tl, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
        }
        val big = with(density) { (size * 0.25f).toSp() }
        val small = with(density) { (size * 0.115f).toSp() }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value(), style = numStyle(big, ink.text, FontWeight.SemiBold), maxLines = 1)
                Text(unit, style = numStyle(big * 0.5f, ink.text2), maxLines = 1, modifier = Modifier.padding(bottom = with(density) { (big * 0.12f).toDp() }))
            }
            // Tiny rings keep just the number.
            if (size >= 52.dp) Text(label, style = style(small, ink.text2, FontWeight.Medium), maxLines = 1)
        }
    }
}

/** Label and value on one line, a thin bar underneath. */
@Composable
private fun MetricRow(label: String, value: () -> String, progress: (() -> Float)?, tone: Color, ink: Ink, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                label, style = style(12.sp, ink.text2, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(value(), style = numStyle(12.5.sp, ink.text), maxLines = 1, modifier = Modifier.padding(start = 6.dp))
        }
        Spacer(Modifier.height(6.dp))
        if (progress != null) Bar(progress, tone, ink, Modifier.fillMaxWidth())
        else Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Bar(progress: () -> Float, tone: Color, ink: Ink, modifier: Modifier, height: Dp = 4.dp) {
    Canvas(modifier.height(height)) {
        val r = CornerRadius(this.size.height / 2f)
        drawRoundRect(ink.track, cornerRadius = r)
        val p = progress().coerceIn(0f, 1f)
        if (p > 0.002f) drawRoundRect(tone, size = Size(maxOf(this.size.width * p, this.size.height), this.size.height), cornerRadius = r)
    }
}

@Composable
private fun RamRow(v: Vitals, ink: Ink, modifier: Modifier = Modifier, short: Boolean = false) {
    val now = v.now
    MetricRow(if (short) "RAM" else "Memory", { usedOf(now.ramUsed, now.ramTotal) }, { v.ram.value }, ink.tone(ramLevel(now)), ink, modifier)
}

@Composable
private fun StorageRow(v: Vitals, ink: Ink, modifier: Modifier = Modifier, short: Boolean = false) {
    val now = v.now
    val text = if (short) ({ "${pctOf(v.storage.value)} %" }) else ({ usedOf(now.storageUsed, now.storageTotal) })
    MetricRow("Storage", text, { v.storage.value }, ink.tone(storageLevel(now)), ink, modifier)
}

@Composable
private fun BatteryRow(v: Vitals, ink: Ink, modifier: Modifier = Modifier, short: Boolean = false) {
    val now = v.now
    val text = if (now.battery.tempC != null) ({ "%.1f °C".format(v.tempC.value) }) else ({ "—" })
    MetricRow(if (short) "Battery" else "Battery temp", text, { v.heat }, ink.tone(heatLevel(now)), ink, modifier)
}

@Composable
private fun GpuOrThermalRow(v: Vitals, ink: Ink, modifier: Modifier = Modifier) {
    val now = v.now
    val gpu = v.gpu
    when {
        gpu != null && !v.gpuIsClock -> MetricRow("GPU", { "${pctOf(gpu.value)} %" }, { gpu.value }, ink.accent, ink, modifier)
        gpu != null -> MetricRow("GPU clock", { "${now.gpuMHz ?: 0} MHz" }, { gpu.value }, ink.accent, ink, modifier)
        else -> {
            val headroom = now.thermalHeadroom
            MetricRow(
                "Thermal", { now.thermalLabel },
                headroom?.let { h -> { h.coerceIn(0f, 1f) } }, ink.tone(heatLevel(now)), ink, modifier,
            )
        }
    }
}

/** One graphable metric for the chart; a tap on the chart shows the next one. */
private class Series(val label: String, val values: List<Float>, val value: State<Float>, val sub: String?)

/** The headline number with its live graph. Tap to switch between CPU, GPU (when readable) and memory. */
@Composable
private fun ChartBlock(v: Vitals, ink: Ink, modifier: Modifier, big: Boolean) {
    val hist = v.hist
    val now = v.now
    val clock = now.cores.maxOfOrNull { it.curMHz }?.takeIf { it > 0 }
    val series = buildList {
        add(Series(if (now.cpuMeasured) "CPU" else "CPU (est.)", hist.cpu, v.cpu, clock?.let(::ghz)))
        val gpu = v.gpu
        if (gpu != null && !v.gpuIsClock && hist.gpu.size >= 2) add(Series("GPU", hist.gpu, gpu, now.gpuMHz?.let { "$it MHz" }))
        add(Series("Memory", hist.ram, v.ram, usedOf(now.ramUsed, now.ramTotal)))
    }
    var page by remember { mutableIntStateOf(0) }
    val s = series[page.mod(series.size)]
    val tone = if (s.label == "Memory") ink.tone(ramLevel(now)) else ink.accent
    val tapSource = remember { MutableInteractionSource() }
    Column(
        modifier.clickable(tapSource, indication = null, role = Role.Button, onClickLabel = "Show next graph") { page++ },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.label, style = style(12.sp, ink.text2, FontWeight.Medium), maxLines = 1)
            if (s.sub != null) {
                Text(
                    s.sub, style = style(12.sp, ink.text3).tnum(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp).weight(1f, fill = false),
                )
            }
            Spacer(Modifier.weight(1f))
            if (series.size > 1) {
                series.indices.forEach { i ->
                    Box(
                        Modifier.padding(start = 4.dp).size(5.dp)
                            .background(if (i == page.mod(series.size)) ink.text2 else ink.track, CircleShape),
                    )
                }
            }
        }
        val size = if (big) 34.sp else 28.sp
        Row(verticalAlignment = Alignment.Bottom) {
            BigNumber({ "${pctOf(s.value.value)}" }, size, ink)
            Text("%", style = numStyle(size * 0.5f, ink.text2), modifier = Modifier.padding(start = 1.dp, bottom = 5.dp))
        }
        Spacer(Modifier.height(6.dp))
        Sparkline(s.values, tone, ink, now.time, Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun BigNumber(text: () -> String, size: TextUnit, ink: Ink) {
    Text(text(), style = numStyle(size, ink.text, FontWeight.SemiBold), maxLines = 1)
}

/**
 * A quiet line graph (0..1) with a soft fill. Each new sample slides in over 260 ms, then it rests until the
 * next one, so nothing animates between samples.
 */
@Composable
private fun Sparkline(values: List<Float>, tone: Color, ink: Ink, tick: Long, modifier: Modifier, window: Int = 60) {
    val shift = remember { Animatable(0f) }
    LaunchedEffect(tick) {
        shift.snapTo(1f)
        shift.animateTo(0f, tween(260, easing = LinearOutSlowInEasing))
    }
    val line = remember { Path() }
    val fill = remember { Path() }
    Canvas(modifier.clipToBounds()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val sw = 1.75.dp.toPx()
        // Baseline and a faint mid line for scale.
        drawLine(ink.track, Offset(0f, h - 0.5f), Offset(w, h - 0.5f), 1.dp.toPx())
        val n = values.size
        if (n == 0) return@Canvas
        val top = sw * 2f
        val usable = h - top - sw
        fun yOf(x: Float) = top + usable * (1f - x.coerceIn(0f, 1f))
        val right = w - 4.dp.toPx()
        // The first few readings after a start are noisy (the launcher itself is busy), and two points make a
        // steep stub rather than a graph: show just the live dot until there's a short history.
        if (n < 4) {
            drawCircle(tone, sw * 1.6f, Offset(right, yOf(values[n - 1])))
            return@Canvas
        }
        val dx = right / (window - 1).coerceAtLeast(1)
        val s = shift.value
        val first = (n - window - 1).coerceAtLeast(0)
        line.reset()
        fill.reset()
        var px = 0f
        var py = 0f
        var x0 = 0f
        for (i in first until n) {
            val x = right - (n - 1 - i) * dx + s * dx
            val y = yOf(values[i])
            if (i == first) {
                line.moveTo(x, y)
                fill.moveTo(x, h)
                fill.lineTo(x, y)
                x0 = x
            } else {
                val mx = (px + x) / 2f
                line.cubicTo(mx, py, mx, y, x, y)
                fill.cubicTo(mx, py, mx, y, x, y)
            }
            px = x
            py = y
        }
        fill.lineTo(px, h)
        fill.lineTo(x0, h)
        fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(tone.copy(alpha = if (ink.dark) 0.22f else 0.16f), tone.copy(alpha = 0f)), top, h))
        drawPath(line, tone, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val y1 = yOf(values[n - 2])
        val y2 = yOf(values[n - 1])
        drawCircle(tone, sw * 1.6f, Offset(right, y1 + (y2 - y1) * (1f - s)))
    }
}

// ---------------------------------------------------------------- most used today

@Composable
private fun TopApps(usage: UsageView, ink: Ink, actions: UsageActions, modifier: Modifier, compact: Boolean) {
    BoxWithConstraints(modifier) {
        val title = 22.dp
        val rowH = if (compact) 36.dp else 42.dp
        val room = maxHeight - title
        // Narrow columns put the time under the name so the name isn't cut down to a few letters.
        val roomy = (room / rowH).toInt()
        // Short cells: drop to one-line rows (icon, name, time) so three apps fit instead of one.
        val dense = roomy < 3 && (room / 24.dp).toInt() > roomy
        val fit = (if (dense) (room / 24.dp).toInt() else roomy).coerceIn(0, 3)
        if (fit == 0) return@BoxWithConstraints
        val rowHeight = if (dense) minOf(room / fit, 34.dp) else rowH
        val stacked = !dense && maxWidth < 170.dp
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(title), verticalAlignment = Alignment.Top) {
                Text("Most used today", style = style(12.sp, ink.text2, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            when (usage) {
                UsageView.Loading -> repeat(fit) { PlaceholderRow(ink, rowHeight, compact || dense) }
                UsageView.NoAccess -> AccessRow(ink, rowH, room, actions.grant)
                is UsageView.Ready -> {
                    if (usage.apps.isEmpty()) {
                        Text("No screen time yet today", style = style(12.5.sp, ink.text3), modifier = Modifier.padding(top = 4.dp))
                    } else {
                        val top = usage.apps.first().ms.coerceAtLeast(1L)
                        usage.apps.take(fit).forEach { a ->
                            key(a.entry.key) { AppRow(a, top, ink, rowHeight, compact || dense, stacked, actions, small = dense) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRow(a: TopApp, top: Long, ink: Ink, height: Dp, compact: Boolean, stacked: Boolean, actions: UsageActions, small: Boolean = false) {
    val bounds = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    val share by animateFloatAsState((a.ms.toFloat() / top).coerceIn(0f, 1f), tween(300, easing = FastOutSlowInEasing), label = "share")
    val iconSize = if (small) 20.dp else if (compact) 24.dp else 28.dp
    Row(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClickLabel = "Open ${a.entry.label}") { actions.open(a.entry, bounds[0]) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(a.entry, iconSize, themed = false, modifier = Modifier.onGloballyPositioned { bounds[0] = it.boundsInWindow() })
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (stacked) {
                Text(a.entry.label, style = style(12.5.sp, ink.text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(AppUsage.formatDuration(a.ms), style = numStyle(11.5.sp, ink.text2), maxLines = 1)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        a.entry.label, style = style(13.sp, ink.text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(AppUsage.formatDuration(a.ms), style = numStyle(12.5.sp, ink.text2), maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                }
            }
            if (!compact) {
                Spacer(Modifier.height(5.dp))
                Bar({ share }, ink.accent.copy(alpha = 0.75f), ink, Modifier.fillMaxWidth(), height = 3.dp)
            }
        }
    }
}

@Composable
private fun AccessRow(ink: Ink, rowH: Dp, room: Dp, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = rowH, max = maxOf(rowH, room))
            .clip(RoundedCornerShape(12.dp))
            .background(ink.track.copy(alpha = ink.track.alpha * 0.7f))
            .clickable(role = Role.Button, onClickLabel = "Open usage access settings", onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.HourglassEmpty, contentDescription = null, tint = ink.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            "Allow usage access to see your top apps",
            style = style(12.5.sp, ink.text, FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = ink.text3, modifier = Modifier.size(18.dp))
    }
}

/** Static (not shimmering) stand-in rows until the first usage query returns. */
@Composable
private fun PlaceholderRow(ink: Ink, height: Dp, compact: Boolean) {
    Row(Modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(if (compact) 24.dp else 28.dp).background(ink.track, RoundedCornerShape(8.dp)))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.fillMaxWidth(0.55f).height(10.dp).background(ink.track, RoundedCornerShape(5.dp)))
    }
}

/** 4×1: today's top app as a tile beside the rings (or the usage-access prompt). */
@Composable
private fun TopAppTile(usage: UsageView, ink: Ink, actions: UsageActions, size: Dp) {
    val bounds = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    val first = (usage as? UsageView.Ready)?.apps?.firstOrNull()
    val icon = size * 0.42f
    Column(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = first != null || usage == UsageView.NoAccess, role = Role.Button) {
                if (first != null) actions.open(first.entry, bounds[0]) else actions.grant()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            first != null -> {
                AppIcon(first.entry, icon, themed = false, modifier = Modifier.onGloballyPositioned { bounds[0] = it.boundsInWindow() })
                Spacer(Modifier.height(5.dp))
                Text(AppUsage.formatDuration(first.ms), style = numStyle(12.5.sp, ink.text, FontWeight.SemiBold), maxLines = 1)
                Text("Top today", style = style(10.5.sp, ink.text2, FontWeight.Medium), maxLines = 1)
            }
            usage == UsageView.NoAccess -> {
                Box(Modifier.size(icon).background(ink.track, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.HourglassEmpty, contentDescription = null, tint = ink.accent, modifier = Modifier.size(icon * 0.5f))
                }
                Spacer(Modifier.height(5.dp))
                Text("Top apps", style = style(12.sp, ink.text, FontWeight.Medium), maxLines = 1)
                Text("Allow access", style = style(10.5.sp, ink.accent, FontWeight.Medium), maxLines = 1)
            }
            else -> {
                Box(Modifier.size(icon).background(ink.track, RoundedCornerShape(10.dp)))
                Spacer(Modifier.height(5.dp))
                Text(if (usage is UsageView.Ready) "No apps yet" else "—", style = style(10.5.sp, ink.text3), maxLines = 1)
            }
        }
    }
}

// ---------------------------------------------------------------- loading

/** Before the first sample only: soft placeholder shapes with a gentle shimmer. */
@Composable
private fun ReadingSensors(ink: Ink, strip: Boolean, moving: Boolean) {
    // Off screen nothing is measured yet, so the shimmer would run, unseen, for as long as you stay on the page next to it,
    // redrawing home non-stop.
    val x = if (moving) {
        rememberInfiniteTransition(label = "shimmer").animateFloat(-0.5f, 1.5f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "x").value
    } else {
        -0.5f
    }
    Canvas(Modifier.fillMaxSize().padding(16.dp)) {
        val base = ink.track
        val hi = ink.text.copy(alpha = if (ink.dark) 0.16f else 0.12f)
        val band = size.width * 0.35f
        val brush = Brush.linearGradient(
            listOf(base, hi, base),
            start = Offset(size.width * x - band, 0f), end = Offset(size.width * x + band, size.height * 0.3f),
        )
        val r = CornerRadius(6.dp.toPx())
        if (strip) {
            val d = minOf(size.height, size.width / 2.4f)
            val stroke = d * 0.085f
            drawCircle(brush, d / 2f - stroke / 2f, Offset(d / 2f, size.height / 2f), style = Stroke(stroke))
            drawCircle(brush, d / 2f - stroke / 2f, Offset(size.width - d / 2f, size.height / 2f), style = Stroke(stroke))
        } else {
            drawRoundRect(brush, Offset.Zero, Size(size.width * 0.4f, 12.dp.toPx()), r)
            drawRoundRect(brush, Offset(0f, 28.dp.toPx()), Size(size.width * 0.3f, 26.dp.toPx()), r)
            drawRoundRect(brush, Offset(0f, 64.dp.toPx()), Size(size.width, (size.height - 64.dp.toPx()) * 0.5f), r)
        }
    }
}
