package app.kite.launcher.ui.home

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.system.BatteryReading
import app.kite.launcher.system.SystemStats
import app.kite.launcher.ui.theme.rememberGoogleFont
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private val ChargeRed = Color(0xFFFF5A5F)
private val ChargeAmber = Color(0xFFFFB547)
private val ChargeGreen = Color(0xFF3DDC97)
/** The drop is camera-black, so it reads as liquid pouring out of (and back into) the lens. */
private val ChargeInk = Color(0xFF050608)

/** Battery level 0..1 → red (empty) → amber → green (full). */
private fun chargeTone(level: Float): Color {
    val x = level.coerceIn(0f, 1f)
    return if (x < 0.5f) lerp(ChargeRed, ChargeAmber, x / 0.5f) else lerp(ChargeAmber, ChargeGreen, (x - 0.5f) / 0.5f)
}

private fun chargeNum(size: TextUnit, color: Color = Color.White, weight: FontWeight = FontWeight.Medium, family: FontFamily? = null) =
    TextStyle(color = color, fontSize = size, lineHeight = size * 1.05f, fontWeight = weight, fontFamily = family, fontFeatureSettings = "tnum")

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun mix(a: Offset, b: Offset, t: Float) = Offset(mix(a.x, b.x, t), mix(a.y, b.y, t))
private fun smooth(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** Where the front camera sits, in this composable's pixels: its centre and radius. */
private class Lens(val center: Offset, val radius: Float)

/** Last charging state seen by this process, so a recreated home screen doesn't replay the plug-in. */
private object ChargeMemory {
    var charging: Boolean? = null
}

/**
 * Charging, the quiet way: when a charger is plugged in, a drop of ink pours out of the camera hole on a gooey
 * neck and settles into a small capsule under it (bolt, "Charging", level and time to full), stays about
 * four seconds and is drawn back in. Nothing else: no full-screen orb, and it shows once per plug-in, not
 * every time the phone is unlocked or you come back home. Tap the capsule to tuck it away early.
 */
@Composable
fun ChargingGlow(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val flow = remember(context) { SystemStats.battery(context) }
    val battery by flow.collectAsStateWithLifecycle()

    val pill = remember { Animatable(0f) }
    var run by remember { mutableIntStateOf(0) }
    var dismiss by remember { mutableIntStateOf(0) }
    val sink = CubicBezierEasing(0.5f, 0f, 0.8f, 0.45f) // speeds up as the camera pulls it in

    // The flow starts from an empty reading before the real one arrives; acting on it would make every fresh
    // home screen (app start, leaving Linux mode) look like a plug-in.
    val real = battery != app.kite.launcher.system.BatteryReading()
    LaunchedEffect(battery.charging, real) {
        if (!real) return@LaunchedEffect
        val before = ChargeMemory.charging
        ChargeMemory.charging = battery.charging
        // Only a plug-in this process actually saw happen; already charging at start (or after unlocking) shows nothing.
        if (battery.charging && before == false) run++
        if (!battery.charging) pill.animateTo(0f, tween(380, easing = sink))
    }
    LaunchedEffect(run) {
        if (run == 0) return@LaunchedEffect
        pill.snapTo(0f)
        pill.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 200f))
        delay(4200)
        pill.animateTo(0f, tween(460, easing = sink))
    }
    LaunchedEffect(dismiss) {
        if (dismiss > 0) pill.animateTo(0f, tween(320, easing = sink))
    }

    val eta = remember(battery) { chargeEta(context, battery) }
    val active by remember { derivedStateOf { pill.value > 0.002f } }
    if (!active) return

    val view = LocalView.current
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.getTop(density)
    var origin by remember { mutableStateOf(Offset.Zero) }
    val numberFont = rememberGoogleFont("Outfit", "sans-serif-light", FontWeight.ExtraLight, FontWeight.Normal, FontWeight.Medium)

    BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        val w = constraints.maxWidth.toFloat()
        val lens = remember(w, origin, statusTop) { findLens(view, origin, w, statusTop, density.density) }
        val pillW = with(density) { 216.dp.toPx() }
        val pillH = with(density) { 38.dp.toPx() }
        val pillCenter = Offset(lens.center.x, maxOf(lens.center.y + lens.radius, statusTop.toFloat()) + with(density) { 10.dp.toPx() } + pillH / 2)

        Canvas(Modifier.fillMaxSize()) {
            val p = pill.value
            val c = mix(lens.center, pillCenter, p.coerceAtMost(1.1f))
            val ph = mix(lens.radius * 1.8f, pillH, p.coerceIn(0f, 1.1f))
            val pw = mix(lens.radius * 1.8f, pillW, smooth(0.35f, 1f, p))
            val goo = 1f - smooth(0.25f, 0.85f, p)
            drawDrop(lens, c, pw / 2, ph / 2, goo)
        }
        val p = pill.value
        if (p > 0.6f) {
            val noRipple = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .offset { IntOffset((pillCenter.x - pillW / 2).roundToInt(), (pillCenter.y - pillH / 2).roundToInt()) }
                    .size(with(density) { pillW.toDp() }, with(density) { pillH.toDp() })
                    .graphicsLayer { alpha = smooth(0.75f, 1f, p) }
                    .clickable(noRipple, null, onClickLabel = "Hide") { dismiss++ },
                contentAlignment = Alignment.Center,
            ) {
                PillContent(battery, eta, numberFont)
            }
        }
    }
}

/** Finds the punch-hole (or notch) camera; without one, a point at the top of the screen. */
private fun findLens(view: android.view.View, origin: Offset, width: Float, statusTop: Int, density: Float): Lens {
    if (Build.VERSION.SDK_INT >= 28) {
        val rects = view.rootWindowInsets?.displayCutout?.boundingRects.orEmpty()
        val top = rects.filter { it.top <= 4 && it.width() > 0 }.minByOrNull { abs(it.exactCenterX() - origin.x - width / 2) }
        if (top != null) {
            val r = min(top.width(), top.height()) / 2f
            // Notches are wide: use a circle at their bottom middle so the drop leaves from the edge.
            val cy = if (top.width() > top.height() * 1.6f) top.bottom - r else top.exactCenterY()
            return Lens(Offset(top.exactCenterX() - origin.x, cy - origin.y), r.coerceAtMost(28f * density))
        }
    }
    return Lens(Offset(width / 2, statusTop / 2f - origin.y.coerceAtMost(0f)), 5f * density)
}

/**
 * ChargeInk: the blob (a circle, or a capsule when [rx] > [ry]) joined to the camera by a metaball neck
 * whose thickness follows [goo] (1 = thick, 0 = snapped).
 */
private fun DrawScope.drawDrop(lens: Lens, c: Offset, rx: Float, ry: Float, goo: Float) {
    if (goo > 0.02f) {
        drawCircle(ChargeInk, lens.radius, lens.center)
        metaballNeck(lens.center, lens.radius, c, min(rx, ry), 0.5f * goo)?.let { drawPath(it, ChargeInk) }
    }
    drawRoundRect(ChargeInk, Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2), CornerRadius(ry))
    // A whisper of rim light so the ink reads on dark wallpapers too.
    drawRoundRect(Color.White.copy(alpha = 0.09f), Offset(c.x - rx, c.y - ry), Size(rx * 2, ry * 2), CornerRadius(ry), style = Stroke(1.dp.toPx()))
}

/** The classic two-circle metaball bridge (tangent points + cubic handles); null when it can't form. */
private fun metaballNeck(c1: Offset, r1: Float, c2: Offset, r2: Float, v: Float, handle: Float = 2.4f): Path? {
    val d = (c2 - c1).getDistance()
    if (r1 <= 0f || r2 <= 0f || v <= 0f || d <= abs(r1 - r2) + 0.5f) return null
    var u1 = 0f
    var u2 = 0f
    if (d < r1 + r2) {
        u1 = acos(((r1 * r1 + d * d - r2 * r2) / (2 * r1 * d)).coerceIn(-1f, 1f))
        u2 = acos(((r2 * r2 + d * d - r1 * r1) / (2 * r2 * d)).coerceIn(-1f, 1f))
    }
    val between = atan2(c2.y - c1.y, c2.x - c1.x)
    val spread = acos(((r1 - r2) / d).coerceIn(-1f, 1f))
    val pi = PI.toFloat()
    val a1 = between + u1 + (spread - u1) * v
    val a2 = between - u1 - (spread - u1) * v
    val a3 = between + pi - u2 - (pi - u2 - spread) * v
    val a4 = between - pi + u2 + (pi - u2 - spread) * v
    fun at(o: Offset, a: Float, r: Float) = Offset(o.x + r * cos(a), o.y + r * sin(a))
    val p1 = at(c1, a1, r1)
    val p2 = at(c1, a2, r1)
    val p3 = at(c2, a3, r2)
    val p4 = at(c2, a4, r2)
    val total = r1 + r2
    val d2 = min(v * handle, (p1 - p3).getDistance() / total) * min(1f, d * 2 / total)
    val h1 = at(p1, a1 - pi / 2, r1 * d2)
    val h2 = at(p2, a2 + pi / 2, r1 * d2)
    val h3 = at(p3, a3 + pi / 2, r2 * d2)
    val h4 = at(p4, a4 - pi / 2, r2 * d2)
    return Path().apply {
        moveTo(p1.x, p1.y)
        cubicTo(h1.x, h1.y, h3.x, h3.y, p3.x, p3.y)
        lineTo(p4.x, p4.y)
        cubicTo(h4.x, h4.y, h2.x, h2.y, p2.x, p2.y)
        close()
    }
}

/** The capsule's face: a bolt, "Charging" (or the time to full) and the level, like a phone's own charging chip. */
@Composable
private fun PillContent(battery: BatteryReading, eta: Eta, font: FontFamily) {
    val level = battery.percent / 100f
    val tone = chargeTone(level)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Icon(Icons.Rounded.Bolt, contentDescription = "Charging", tint = tone, modifier = Modifier.size(18.dp))
        Text(
            if (eta.full) "Charged" else eta.short.takeIf { eta.ms != null }?.let { "Full in $it" } ?: "Charging",
            style = chargeNum(13.sp, Color.White.copy(alpha = 0.9f), FontWeight.Normal, font),
            maxLines = 1,
            modifier = Modifier.padding(start = 6.dp).weight(1f),
        )
        Text("${battery.percent}%", style = chargeNum(15.sp, tone, FontWeight.Medium, font))
    }
}

/** Time-to-full text: Android's estimate, else our own from the charge current, else "calculating". */
private class Eta(val full: Boolean, val ms: Long?, val estimated: Boolean) {
    val long: String
        get() = when {
            full -> "Fully charged"
            ms != null -> "${if (estimated) "~" else ""}${hm(ms)} to 100 %"
            else -> "Calculating time to full…"
        }
    val short: String
        get() = when {
            full -> "Full"
            ms != null -> "${if (estimated) "~" else ""}${hm(ms)}"
            else -> "Charging"
        }
}

private fun hm(ms: Long): String {
    val m = ceil(ms / 60_000.0).toInt().coerceAtLeast(1)
    val h = m / 60
    val mm = m % 60
    return when {
        h == 0 -> "$mm m"
        mm == 0 -> "$h h"
        else -> "$h h $mm m"
    }
}

private fun chargeEta(context: Context, b: BatteryReading): Eta {
    if (b.full || b.percent >= 100) return Eta(true, null, false)
    b.timeToFullMs?.let { return Eta(false, it, false) }
    return Eta(false, estimateFromCurrent(context, b), true)
}

/** Remaining capacity ÷ charge current, slowed for the last 20 % where phones taper. Null when implausible. */
private fun estimateFromCurrent(context: Context, b: BatteryReading): Long? {
    val ma = b.currentMa ?: return null
    if (ma !in 50..20_000 || b.percent !in 1..99) return null
    val bm = context.getSystemService(BatteryManager::class.java) ?: return null
    val counter = runCatching { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) }.getOrNull()
        ?.takeIf { it > 0 && it != Int.MIN_VALUE } ?: return null
    val nowMah = if (counter > 100_000) counter / 1000f else counter.toFloat() // µAh on most phones
    val capacity = nowMah * 100f / b.percent
    if (capacity !in 1000f..30_000f) return null
    val fast = (80 - b.percent).coerceAtLeast(0)
    val slow = 100 - maxOf(b.percent, 80)
    val needMah = capacity * (fast + slow * 1.8f) / 100f
    val ms = (needMah / ma * 3_600_000f).toLong()
    return ms.takeIf { it in 60_000L..(24 * 3_600_000L) }
}
