package app.kite.launcher.ui.linux

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.system.SystemStats

val PanelShape = RoundedCornerShape(18.dp)

/** A translucent rounded desktop panel with a GNOME-style header (dot, title, trailing info). */
@Composable
fun LinuxPanel(
    title: String?,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    trailingColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalLinux.current
    val style = LocalDesktopStyle.current
    val shape = panelShape()
    val chrome = when (style) {
        // elementary: opaque cards with a soft drop shadow.
        DesktopStyle.Elementary -> Modifier
            .shadow(if (p.light) 6.dp else 3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.3f))
            .clip(shape)
            .background(p.surface.copy(alpha = if (p.light) 0.96f else 0.92f))
            .border(1.dp, p.border.copy(alpha = if (p.light) 0.6f else 0.5f), shape)
        DesktopStyle.Glass -> Modifier.glass(shape)
        // Ubuntu: flat charcoal cards.
        DesktopStyle.Ubuntu -> Modifier
            .clip(shape)
            .background(p.surface.copy(alpha = 0.9f))
            .border(1.dp, Color.White.copy(alpha = 0.07f), shape)
        // Kali: square-ish, thin bright edge.
        DesktopStyle.Kali -> Modifier
            .clip(shape)
            .background(p.surface.copy(alpha = 0.82f))
            .border(1.dp, p.border, shape)
        DesktopStyle.Fluid -> Modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(p.surfaceHi.copy(alpha = 0.55f), p.surface.copy(alpha = 0.62f))))
            .border(1.dp, Brush.verticalGradient(listOf(p.border, p.border.copy(alpha = 0.25f))), shape)
    }
    Column(modifier.then(chrome).padding(horizontal = 14.dp, vertical = 12.dp)) {
        if (title != null) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                when (style) {
                    DesktopStyle.Fluid -> {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(p.accent))
                        Spacer(Modifier.width(8.dp))
                    }
                    DesktopStyle.Kali -> Text("▸ ", style = monoStyle(p.accent, 12.sp, bold = true))
                    else -> {}
                }
                Text(title, style = uiStyle(p.fg, if (style.sansChrome) 13.sp else 12.sp, bold = true), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (trailing != null) Text(trailing, style = uiStyle(trailingColor ?: p.dim, 11.sp), maxLines = 1)
            }
        }
        content()
    }
}

/** Soft horizontal grid lines behind graphs. */
private fun DrawScope.graphGrid(color: Color, rows: Int = 4) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx()))
    for (r in 1 until rows) {
        val y = size.height * r / rows
        drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f, pathEffect = dash)
    }
}

/**
 * Draws one series right-aligned, scrolled left by [slide] (0 → 1 over a second) so new samples glide in instead of
 * jumping. [up] = false mirrors it downward from [baseline] (network upload).
 */
private fun DrawScope.drawSeries(
    values: List<Float>,
    capacity: Int,
    slide: Float,
    color: Color,
    baseline: Float,
    span: Float,
    up: Boolean,
    line: Path,
    fill: Path,
) {
    val n = values.size
    if (n < 2) return
    val step = size.width / (capacity - 2).coerceAtLeast(1)
    val shift = (1f - slide) * step
    line.reset()
    fill.reset()
    var px = 0f
    var py = 0f
    var firstX = 0f
    for (i in 0 until n) {
        val x = size.width - (n - 1 - i) * step + shift
        val v = values[i].coerceIn(0f, 1f) * span
        val y = if (up) baseline - v else baseline + v
        if (i == 0) {
            line.moveTo(x, y)
            firstX = x
        } else {
            val mx = (px + x) / 2f
            line.cubicTo(mx, py, mx, y, x, y)
        }
        px = x
        py = y
    }
    fill.addPath(line)
    fill.lineTo(px, baseline)
    fill.lineTo(firstX, baseline)
    fill.close()
    val far = if (up) baseline - span else baseline + span
    drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.42f), color.copy(alpha = 0.0f)), startY = far, endY = baseline))
    drawPath(line, color.copy(alpha = 0.22f), style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(color.copy(alpha = 0.3f), radius = 6.dp.toPx(), center = Offset(px, py))
    drawCircle(color, radius = 3.dp.toPx(), center = Offset(px, py))
}

/**
 * Graphs step once per sample, like htop. (A continuous glide redrew every graph at 120 Hz and kept a whole CPU
 * core busy.) Kept as a function so the graph code reads the same.
 */
@Composable
private fun rememberSlide(@Suppress("UNUSED_PARAMETER") stamp: Long): Animatable<Float, *> = remember { Animatable(1f) }

/** A smooth, scrolling line graph with a gradient fill. Values are 0..1 (scaled by [maxValue]). */
@Composable
fun LiveGraph(
    values: List<Float>,
    stamp: Long,
    color: Color,
    modifier: Modifier = Modifier,
    maxValue: Float = 1f,
    overlay: List<Float>? = null,
    overlayColor: Color = color,
    capacity: Int = SystemStats.HISTORY,
) {
    val p = LocalLinux.current
    val slide = rememberSlide(stamp)
    val line = remember { Path() }
    val fill = remember { Path() }
    val line2 = remember { Path() }
    val fill2 = remember { Path() }
    val m = maxValue.coerceAtLeast(1e-6f)
    val main = remember(values, m) { if (m == 1f) values else values.map { it / m } }
    val extra = remember(overlay, m) { overlay?.let { o -> if (m == 1f) o else o.map { it / m } } }
    Canvas(modifier.clipToBounds()) {
        graphGrid(p.border.copy(alpha = 0.55f))
        val span = size.height * 0.9f
        extra?.let { drawSeries(it, capacity, slide.value, overlayColor, size.height, span, true, line2, fill2) }
        drawSeries(main, capacity, slide.value, color, size.height, span, true, line, fill)
    }
}

/** Download above the centre line, upload mirrored below — one autoscaled graph. */
@Composable
fun MirrorGraph(rx: List<Long>, tx: List<Long>, stamp: Long, rxColor: Color, txColor: Color, modifier: Modifier = Modifier) {
    val p = LocalLinux.current
    val slide = rememberSlide(stamp)
    val paths = remember { List(4) { Path() } }
    val peak = remember(rx, tx) { maxOf(rx.maxOrNull() ?: 0L, tx.maxOrNull() ?: 0L, 64_000L).toFloat() }
    val target by animateFloatAsState(peak, tween(300), label = "netPeak")
    Canvas(modifier.clipToBounds()) {
        val mid = size.height / 2f
        drawLine(p.border, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 1f)
        val span = mid * 0.9f
        val scale = target.coerceAtLeast(1f)
        drawSeries(rx.map { it / scale }, SystemStats.HISTORY, slide.value, rxColor, mid, span, true, paths[0], paths[1])
        drawSeries(tx.map { it / scale }, SystemStats.HISTORY, slide.value, txColor, mid, span, false, paths[2], paths[3])
    }
}

/** htop-style meter: `label [||||||||       42.0%]` with heat-coloured ticks that ease to the new value. */
@Composable
fun HtopMeter(label: String, load: Float, text: String, modifier: Modifier = Modifier, labelWidth: Dp = 22.dp) {
    val p = LocalLinux.current
    val anim by animateFloatAsState(load.coerceIn(0f, 1f), tween(240), label = "meter")
    if (LocalDesktopStyle.current == DesktopStyle.Glass) {
        // A plain rounded bar instead of the terminal-style [||||  ].
        Row(modifier.height(22.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = uiStyle(p.dim, 12.sp, bold = true), modifier = Modifier.width(labelWidth), maxLines = 1)
            Canvas(Modifier.weight(1f).height(6.dp)) {
                val r = CornerRadius(size.height / 2f)
                drawRoundRect(p.fg.copy(alpha = 0.10f), cornerRadius = r)
                if (anim > 0.01f) drawRoundRect(p.accent, size = Size(maxOf(size.height, size.width * anim), size.height), cornerRadius = r)
            }
            Text(text, style = uiStyle(p.fg, 12.sp), modifier = Modifier.width(38.dp), maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        return
    }
    Row(modifier.height(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = monoStyle(p.accent2, 11.sp, bold = true), modifier = Modifier.width(labelWidth), maxLines = 1)
        Text("[", style = monoStyle(p.dim, 11.sp))
        Box(Modifier.weight(1f).height(14.dp), contentAlignment = Alignment.CenterEnd) {
            Canvas(Modifier.matchParentSize()) {
                val tick = 3.dp.toPx()
                val gap = 1.2.dp.toPx()
                val count = (size.width / (tick + gap)).toInt().coerceAtLeast(1)
                val filled = anim * count
                for (i in 0 until count) {
                    val x = i * (tick + gap)
                    val on = i < filled
                    val c = if (on) p.heat(i.toFloat() / count) else p.border.copy(alpha = 0.35f)
                    drawRoundRect(c, Offset(x, size.height * 0.12f), Size(tick, size.height * 0.76f), CornerRadius(1.dp.toPx()))
                }
            }
            Text(
                if (text.endsWith("%")) "${(anim * 100).toInt()}%" else text,
                style = monoStyle(p.fg, 10.sp, bold = true),
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(p.bg.copy(alpha = 0.7f)).padding(horizontal = 3.dp),
            )
        }
        Text("]", style = monoStyle(p.dim, 11.sp))
    }
}

/** A rounded progress bar with a gradient fill and a soft highlight. */
@Composable
fun GlowBar(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 10.dp) {
    val p = LocalLinux.current
    val anim by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(280), label = "bar")
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(p.border.copy(alpha = 0.4f), cornerRadius = r)
        val w = size.width * anim
        if (w > 0f) {
            drawRoundRect(
                Brush.horizontalGradient(listOf(color.copy(alpha = 0.55f), color), endX = w.coerceAtLeast(1f)),
                size = Size(w, size.height), cornerRadius = r,
            )
            // Static glint near the leading edge (an endless sheen kept the screen redrawing nonstop).
            val sx = w - 24.dp.toPx()
            drawRoundRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.2f), Color.Transparent), startX = sx - 24.dp.toPx(), endX = sx + 24.dp.toPx()),
                size = Size(w, size.height), cornerRadius = r,
            )
        }
    }
}

/** A circular gauge with a gradient sweep. */
@Composable
fun RingGauge(fraction: Float, color: Color, modifier: Modifier = Modifier, stroke: Dp = 7.dp, content: @Composable () -> Unit = {}) {
    val p = LocalLinux.current
    val anim by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(320), label = "ring")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val s = stroke.toPx()
            val arcSize = Size(size.minDimension - s, size.minDimension - s)
            val tl = Offset((size.width - arcSize.width) / 2f, (size.height - arcSize.height) / 2f)
            drawArc(p.border.copy(alpha = 0.45f), 135f, 270f, false, tl, arcSize, style = Stroke(s, cap = StrokeCap.Round))
            if (anim > 0.002f) {
                drawArc(
                    Brush.sweepGradient(listOf(color.copy(alpha = 0.5f), color, color.copy(alpha = 0.5f))),
                    135f, 270f * anim, false, tl, arcSize, style = Stroke(s, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

/** Small rounded label chip. */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = uiStyle(color, 10.sp, bold = true),
        maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** `key ........ value` row used across the monitor. */
@Composable
fun StatRow(key: String, value: String, valueColor: Color? = null, modifier: Modifier = Modifier) {
    val p = LocalLinux.current
    Row(modifier.fillMaxWidth().padding(vertical = 1.5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(key, style = uiStyle(p.dim, 11.sp), maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Text(value, style = uiStyle(valueColor ?: p.fg, 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A "live" dot that blinks once a second (two cheap redraws a second instead of a 120 Hz pulse). */
@Composable
fun LiveDot(color: Color, modifier: Modifier = Modifier) {
    val a by produceState(1f) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            value = if (value == 1f) 0.45f else 1f
        }
    }
    Canvas(modifier.size(8.dp)) {
        drawCircle(color.copy(alpha = a * 0.35f), radius = size.minDimension / 2f)
        drawCircle(color.copy(alpha = a), radius = size.minDimension / 4f)
    }
}
