package app.kite.launcher.ui.home.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kite.launcher.ui.fluid.LocalFluid
import app.kite.launcher.ui.home.CountdownRing
import app.kite.launcher.ui.home.LiveTime
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/** The little picture beside a stat. Animated ones only move while [LiveTime] runs, or once on entry. */
sealed interface StatGlyph {
    data class Symbol(val vector: ImageVector) : StatGlyph

    /** Where the sun is between sunrise and sunset (or the night between sunset and sunrise when [night]). */
    data class SunArc(val progress: Float, val night: Boolean) : StatGlyph

    /** Chance of rain for each of the next few hours, 0–100. */
    data class RainBars(val chances: List<Int>) : StatGlyph

    data class Battery(val level: Int, val charging: Boolean) : StatGlyph

    /** A ring that fills to [fraction] around [vector] on tiles; just the symbol on pills. */
    data class Meter(val fraction: Float, val vector: ImageVector) : StatGlyph
}

/**
 * One fact on the Today card. [value] is the bold part ("24", "6:02 PM"), [unit] trails it (" min", "%"),
 * [note] adds context on roomier layouts ("High", "+6 traffic"). Higher [priority] wins the limited space.
 */
@Immutable
data class TodayStat(
    val id: String,
    val label: String,
    val value: String,
    val glyph: StatGlyph,
    val priority: Int,
    val unit: String = "",
    val note: String? = null,
    /** Digits roll like an odometer when they change (and roll up from zero on entry). */
    val roll: Boolean = true,
    /** Gently highlighted: something worth acting on (poor air, low battery, heavy traffic). */
    val accent: Boolean = false,
    /** Free text that may need to be cut short (an event title). */
    val text: Boolean = false,
    val onClick: (() -> Unit)? = null,
)

/** Warm, quiet highlight — the only colour the stats use apart from white. */
val TodayAccent = Color(0xFFFFD79A)
private val PillFill = Color.White.copy(alpha = 0.14f)
private val TileFill = Color.White.copy(alpha = 0.12f)

/** Staggered fade + short slide up (≤ 400 ms), once, when the item first appears. Off without Fluid design. */
@Composable
fun TodayEnter(index: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val fluid = LocalFluid.current
    val progress = remember { Animatable(if (fluid) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (fluid && progress.value < 1f) {
            delay(index.coerceIn(0, 7) * 45L)
            progress.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
        }
    }
    Box(
        modifier.graphicsLayer {
            val p = progress.value
            alpha = p
            translationY = (1f - p) * 10.dp.toPx()
        },
    ) { content() }
}

/**
 * Text whose digits roll like an odometer: up when the number grows, down when it shrinks.
 * With [rollIn], the digits also roll up from zero the first time it appears.
 */
@Composable
fun RollingText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, rollIn: Boolean = true) {
    val fluid = LocalFluid.current
    var shown by remember {
        mutableStateOf(if (fluid && rollIn) text.map { if (it.isDigit()) '0' else it }.joinToString("") else text)
    }
    LaunchedEffect(text) {
        if (shown != text) {
            if (fluid) delay(120)
            shown = text
        }
    }
    val numeric = style.copy(fontFeatureSettings = "tnum")
    if (!fluid) {
        Text(text, style = numeric, color = color, maxLines = 1, modifier = modifier)
        return
    }
    Row(modifier) {
        val chars = shown.toList()
        chars.forEachIndexed { i, c ->
            // Keyed from the right, so the units digit stays put when 9 becomes 10.
            key(chars.size - i) {
                AnimatedContent(
                    targetState = c,
                    transitionSpec = {
                        val up = !(initialState.isDigit() && targetState.isDigit() && targetState < initialState)
                        val spec = tween<androidx.compose.ui.unit.IntOffset>(320, easing = FastOutSlowInEasing)
                        (slideInVertically(spec) { h -> if (up) h else -h } + fadeIn(tween(220)))
                            .togetherWith(slideOutVertically(spec) { h -> if (up) -h else h } + fadeOut(tween(160)))
                    },
                    label = "digit",
                ) { ch -> Text(ch.toString(), style = numeric, color = color, maxLines = 1) }
            }
        }
    }
}

/** Lays children out in one row, in order, leaving out any that don't fit — so the most important stats win. */
@Composable
fun FitRow(spacing: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placed = mutableListOf<Placeable>()
        var used = 0
        for (m in measurables) {
            val room = maxWidth - used - if (placed.isEmpty()) 0 else gap
            if (room <= 0) break
            val p = m.measure(loose)
            if (p.width > room) continue
            used += p.width + if (placed.isEmpty()) 0 else gap
            placed += p
        }
        val height = placed.maxOfOrNull { it.height } ?: 0
        layout(if (constraints.hasBoundedWidth) constraints.maxWidth else used, height) {
            var x = 0
            placed.forEach {
                it.placeRelative(x, (height - it.height) / 2)
                x += it.width + gap
            }
        }
    }
}

/** Compact stat for short and regular cards: glyph, label, value. */
@Composable
fun StatPill(stat: TodayStat, live: LiveTime, modifier: Modifier = Modifier) {
    val valueColor = if (stat.accent) TodayAccent else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(26.dp)
            .clip(CircleShape)
            .background(PillFill)
            .then(if (stat.onClick != null) Modifier.clickable(onClick = stat.onClick) else Modifier)
            .padding(start = 8.dp, end = 10.dp),
    ) {
        StatGlyphView(stat.glyph, live, large = false, Modifier.size(width = 16.dp, height = 14.dp))
        Spacer(Modifier.width(6.dp))
        Text(stat.label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.72f), maxLines = 1)
        Spacer(Modifier.width(5.dp))
        StatValue(stat, MaterialTheme.typography.labelLarge, valueColor, maxTextWidth = 120.dp)
    }
}

/** Two-line tile for the stat grid on tall cards. */
@Composable
fun StatTile(stat: TodayStat, live: LiveTime, modifier: Modifier = Modifier) {
    val valueColor = if (stat.accent) TodayAccent else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(TileFill)
            .then(if (stat.onClick != null) Modifier.clickable(onClick = stat.onClick) else Modifier)
            .padding(start = 11.dp, end = 9.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(stat.label, stat.note).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            StatValue(stat, MaterialTheme.typography.titleMedium, valueColor, maxTextWidth = null)
        }
        StatGlyphView(stat.glyph, live, large = true, Modifier.padding(start = 6.dp).size(width = 30.dp, height = 26.dp))
    }
}

@Composable
private fun StatValue(stat: TodayStat, style: TextStyle, color: Color, maxTextWidth: Dp?) {
    val strong = style.copy(fontWeight = FontWeight.SemiBold)
    if (stat.text || !stat.roll) {
        Text(
            stat.value + stat.unit,
            style = strong.copy(fontFeatureSettings = "tnum"),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (maxTextWidth != null) Modifier.widthIn(max = maxTextWidth) else Modifier,
        )
        return
    }
    Row(verticalAlignment = Alignment.Bottom) {
        RollingText(stat.value, strong, color)
        if (stat.unit.isNotEmpty()) {
            Text(stat.unit, style = strong.copy(fontWeight = FontWeight.Medium), color = color.copy(alpha = 0.85f), maxLines = 1)
        }
    }
}

@Composable
fun StatGlyphView(glyph: StatGlyph, live: LiveTime, large: Boolean, modifier: Modifier = Modifier) {
    when (glyph) {
        is StatGlyph.Symbol -> Box(modifier, contentAlignment = Alignment.Center) {
            Icon(glyph.vector, contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(if (large) 20.dp else 14.dp))
        }
        is StatGlyph.Meter -> if (large) {
            val fill = rememberEntryFraction(glyph.fraction)
            Box(modifier, contentAlignment = Alignment.Center) {
                CountdownRing(fill, Color.White, Modifier.size(26.dp))
                Icon(glyph.vector, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
            }
        } else {
            Box(modifier, contentAlignment = Alignment.Center) {
                Icon(glyph.vector, contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(14.dp))
            }
        }
        is StatGlyph.SunArc -> SunArcGlyph(glyph.progress, glyph.night, live, modifier)
        is StatGlyph.RainBars -> RainBarsGlyph(glyph.chances, modifier)
        is StatGlyph.Battery -> BatteryGlyph(glyph.level, glyph.charging, live, modifier)
    }
}

/** Animates from 0 to [target] when first shown, then follows changes. */
@Composable
private fun rememberEntryFraction(target: Float, durationMs: Int = 700): Float {
    val fluid = LocalFluid.current
    val anim = remember { Animatable(if (fluid) 0f else target) }
    LaunchedEffect(target) {
        if (fluid) anim.animateTo(target, tween(durationMs, easing = FastOutSlowInEasing)) else anim.snapTo(target)
    }
    return anim.value
}

/** The sun's path today as a small arc; the sun travels to where it is now and glows while the card is live. */
@Composable
fun SunArcGlyph(progress: Float, night: Boolean, live: LiveTime, modifier: Modifier = Modifier) {
    val p = rememberEntryFraction(progress.coerceIn(0f, 1f), durationMs = 1100)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = (h * 0.08f).coerceAtLeast(1.5f)
        val dot = h * 0.16f
        val left = dot
        val right = w - dot
        val base = h - stroke
        val rise = base - dot * 1.1f
        fun point(f: Float) = Offset(left + (right - left) * f, base - rise * sin(PI.toFloat() * f))
        // Horizon.
        drawLine(Color.White.copy(alpha = 0.35f), Offset(0f, base), Offset(w, base), strokeWidth = stroke * 0.7f, cap = StrokeCap.Round)
        val track = Path()
        val done = Path()
        val steps = 28
        for (i in 0..steps) {
            val f = i / steps.toFloat()
            val pt = point(f)
            if (i == 0) track.moveTo(pt.x, pt.y) else track.lineTo(pt.x, pt.y)
        }
        val doneSteps = (steps * p).toInt().coerceAtLeast(1)
        for (i in 0..doneSteps) {
            val f = (i / steps.toFloat()).coerceAtMost(p)
            val pt = point(f)
            if (i == 0) done.moveTo(pt.x, pt.y) else done.lineTo(pt.x, pt.y)
        }
        point(p).let { done.lineTo(it.x, it.y) }
        drawPath(
            track,
            Color.White.copy(alpha = 0.3f),
            style = Stroke(stroke * 0.8f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(stroke * 1.6f, stroke * 1.8f))),
        )
        drawPath(done, Color.White.copy(alpha = if (night) 0.55f else 0.9f), style = Stroke(stroke, cap = StrokeCap.Round))
        val c = point(p)
        if (night) {
            drawCircle(Color.White.copy(alpha = 0.85f), radius = dot * 0.8f, center = c, style = Stroke(stroke))
        } else {
            val pulse = 1f + 0.18f * sin(live.seconds * 2f)
            drawCircle(
                Brush.radialGradient(listOf(TodayAccent.copy(alpha = 0.55f), Color.Transparent), c, dot * 2.6f * pulse),
                radius = dot * 2.6f * pulse,
                center = c,
            )
            drawCircle(Color(0xFFFFE3A8), radius = dot, center = c)
        }
    }
}

/** Rain chance for the next hours as tiny bars that grow in. */
@Composable
fun RainBarsGlyph(chances: List<Int>, modifier: Modifier = Modifier) {
    val grow = rememberEntryFraction(1f, durationMs = 450)
    Canvas(modifier) {
        val n = chances.size.coerceAtLeast(1)
        val w = size.width
        val h = size.height
        val slot = w / n
        val bw = slot * 0.56f
        val minH = h * 0.1f
        drawLine(Color.White.copy(alpha = 0.3f), Offset(0f, h), Offset(w, h), strokeWidth = 1.5f)
        chances.forEachIndexed { i, chance ->
            val bh = (minH + (h - minH) * chance.coerceIn(0, 100) / 100f) * grow
            drawRoundRect(
                Color.White.copy(alpha = if (chance >= 50) 0.95f else 0.5f),
                topLeft = Offset(i * slot + (slot - bw) / 2, h - bh),
                size = Size(bw, bh),
                cornerRadius = CornerRadius(bw / 2),
            )
        }
    }
}

/** Battery outline with a fill that animates to the level; it breathes while charging and the card is live. */
@Composable
fun BatteryGlyph(level: Int, charging: Boolean, live: LiveTime, modifier: Modifier = Modifier) {
    val fill = rememberEntryFraction(level.coerceIn(0, 100) / 100f)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = (h * 0.09f).coerceAtLeast(1.5f)
        val bodyH = h * 0.62f
        val bodyW = w * 0.84f
        val top = (h - bodyH) / 2
        val r = CornerRadius(bodyH * 0.24f)
        drawRoundRect(Color.White.copy(alpha = 0.75f), Offset(stroke / 2, top), Size(bodyW - stroke, bodyH), r, style = Stroke(stroke))
        drawRoundRect(Color.White.copy(alpha = 0.75f), Offset(bodyW, top + bodyH * 0.3f), Size(w - bodyW, bodyH * 0.4f), CornerRadius(stroke))
        val inset = stroke * 1.6f
        val low = level <= 20 && !charging
        val alpha = if (charging) 0.7f + 0.3f * sin(live.seconds * 2.4f) else 0.95f
        drawRoundRect(
            (if (low) TodayAccent else Color.White).copy(alpha = alpha.coerceIn(0f, 1f)),
            Offset(inset, top + inset),
            Size(((bodyW - inset * 2) * fill).coerceAtLeast(stroke), bodyH - inset * 2),
            CornerRadius(bodyH * 0.12f),
        )
    }
}

/** Stats laid out as an even grid of tiles, [columns] wide and at most [rows] tall. */
@Composable
fun StatGrid(stats: List<TodayStat>, columns: Int, rows: Int, live: LiveTime, firstIndex: Int, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        stats.take(columns * rows).chunked(columns).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { c, stat ->
                    key(stat.id) {
                        TodayEnter(firstIndex + r * columns + c, Modifier.weight(1f)) { StatTile(stat, live, Modifier.fillMaxWidth()) }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** One row of pills, most important first; whatever doesn't fit is left out. */
@Composable
fun StatPillRow(stats: List<TodayStat>, live: LiveTime, firstIndex: Int, modifier: Modifier = Modifier) {
    FitRow(6.dp, modifier.fillMaxWidth()) {
        stats.forEachIndexed { i, stat ->
            key(stat.id) { TodayEnter(firstIndex + i) { StatPill(stat, live) } }
        }
    }
}
