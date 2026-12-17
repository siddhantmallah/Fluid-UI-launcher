package app.kite.launcher.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.kite.launcher.glance.Weather
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * A clock for widget animations that runs for a few seconds whenever home comes into view (or on [wake]),
 * then eases to a stop — the widgets come alive when you look, without redrawing at 120 Hz all day.
 */
@Stable
class LiveTime {
    var seconds by mutableFloatStateOf(0f)
        internal set
    internal var runs by mutableIntStateOf(0)
    fun wake() {
        runs++
    }
}

@Composable
fun rememberLiveTime(activeSeconds: Float = 3f): LiveTime {
    val live = remember { LiveTime() }
    LifecycleResumeEffect(Unit) {
        live.wake()
        onPauseOrDispose { }
    }
    LaunchedEffect(live.runs) {
        var last = 0L
        var elapsed = 0f
        while (elapsed < activeSeconds) {
            withFrameNanos { t ->
                if (last != 0L) {
                    val dt = ((t - last) / 1e9f).coerceAtMost(0.05f)
                    elapsed += dt
                    // Ease out over the last two seconds instead of freezing abruptly.
                    val speed = ((activeSeconds - elapsed) / 2f).coerceIn(0f, 1f)
                    live.seconds += dt * speed
                }
                last = t
            }
            // 30 fps is plenty for a small icon that turns slowly, and each of its frames redraws the whole home screen
            // just as you come back to it and start swiping.
            kotlinx.coroutines.delay(26)
        }
    }
    return live
}

enum class Sky { ClearDay, ClearNight, PartlyDay, PartlyNight, Cloudy, Rain, Snow, Storm, Fog }

fun skyFor(code: Int, isDay: Boolean): Sky = when (code) {
    0, 1 -> if (isDay) Sky.ClearDay else Sky.ClearNight
    2 -> if (isDay) Sky.PartlyDay else Sky.PartlyNight
    3 -> Sky.Cloudy
    45, 48 -> Sky.Fog
    in 51..67, in 80..82 -> Sky.Rain
    in 71..77, 85, 86 -> Sky.Snow
    in 95..99 -> Sky.Storm
    else -> Sky.Cloudy
}

private val SunYellow = Color(0xFFFFC94D)
private val RainBlue = Color(0xFF9FD3FF)

/** Animated weather icon: rays turn, clouds drift, rain and snow fall, lightning flickers, stars twinkle. */
@Composable
fun WeatherGlyph(code: Int, isDay: Boolean, live: LiveTime, tint: Color, modifier: Modifier = Modifier) {
    val sky = skyFor(code, isDay)
    Canvas(modifier) {
        val t = live.seconds
        val s = size.minDimension
        when (sky) {
            Sky.ClearDay -> sun(Offset(s * 0.5f, s * 0.5f), s * 0.22f, t)
            Sky.ClearNight -> {
                moon(Offset(s * 0.5f, s * 0.52f), s * 0.3f, tint)
                twinkle(Offset(s * 0.18f, s * 0.2f), s * 0.05f, t, 0f, tint)
                twinkle(Offset(s * 0.84f, s * 0.3f), s * 0.04f, t, 1.7f, tint)
            }
            Sky.PartlyDay -> {
                sun(Offset(s * 0.36f, s * 0.36f), s * 0.17f, t)
                cloud(Offset(s * 0.58f + sin(t * 0.6f) * s * 0.03f, s * 0.62f), s * 0.62f, tint)
            }
            Sky.PartlyNight -> {
                moon(Offset(s * 0.36f, s * 0.36f), s * 0.22f, tint.copy(alpha = 0.9f))
                cloud(Offset(s * 0.58f + sin(t * 0.6f) * s * 0.03f, s * 0.64f), s * 0.6f, tint)
            }
            Sky.Cloudy -> {
                cloud(Offset(s * 0.38f + sin(t * 0.5f) * s * 0.03f, s * 0.42f), s * 0.5f, tint.copy(alpha = 0.6f))
                cloud(Offset(s * 0.56f - sin(t * 0.5f) * s * 0.03f, s * 0.6f), s * 0.66f, tint)
            }
            Sky.Rain, Sky.Snow, Sky.Storm -> {
                val c = Offset(s * 0.5f, s * 0.4f)
                if (sky == Sky.Storm) bolt(Offset(s * 0.5f, s * 0.62f), s * 0.3f, t)
                for (i in 0 until 3) {
                    val phase = ((t * 1.3f + i * 0.33f) % 1f)
                    val x = s * (0.3f + 0.2f * i)
                    val y = s * (0.6f + 0.36f * phase)
                    val a = 1f - phase
                    if (sky == Sky.Snow) {
                        drawCircle(tint.copy(alpha = a), radius = s * 0.045f, center = Offset(x + sin(t * 2f + i) * s * 0.04f, y))
                    } else if (sky == Sky.Rain) {
                        drawLine(RainBlue.copy(alpha = a), Offset(x, y), Offset(x - s * 0.04f, y + s * 0.12f), strokeWidth = s * 0.05f, cap = StrokeCap.Round)
                    }
                }
                cloud(c, s * 0.7f, tint)
            }
            Sky.Fog -> for (i in 0 until 3) {
                val y = s * (0.32f + 0.18f * i)
                val dx = sin(t * 0.8f + i) * s * 0.06f
                drawLine(tint.copy(alpha = 0.9f - i * 0.2f), Offset(s * 0.15f + dx, y), Offset(s * 0.85f + dx, y), strokeWidth = s * 0.07f, cap = StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.sun(c: Offset, r: Float, t: Float) {
    val pulse = 1f + 0.12f * sin(t * 2.2f)
    drawCircle(Brush.radialGradient(listOf(SunYellow.copy(alpha = 0.45f), Color.Transparent), c, r * 2.4f * pulse), radius = r * 2.4f * pulse, center = c)
    rotate(t * 24f, c) {
        for (i in 0 until 8) {
            val a = i * (PI / 4).toFloat()
            drawLine(
                SunYellow,
                Offset(c.x + cos(a) * r * 1.45f, c.y + sin(a) * r * 1.45f),
                Offset(c.x + cos(a) * r * 1.95f, c.y + sin(a) * r * 1.95f),
                strokeWidth = r * 0.28f,
                cap = StrokeCap.Round,
            )
        }
    }
    drawCircle(SunYellow, radius = r, center = c)
}

private fun DrawScope.moon(c: Offset, r: Float, tint: Color) {
    val full = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(c.x + r * 0.55f, c.y - r * 0.35f), r * 0.9f)) }
    val crescent = Path().apply { op(full, bite, PathOperation.Difference) }
    drawPath(crescent, tint)
}

private fun DrawScope.twinkle(c: Offset, r: Float, t: Float, phase: Float, tint: Color) {
    val a = 0.35f + 0.65f * abs(sin(t * 1.8f + phase))
    drawLine(tint.copy(alpha = a), Offset(c.x - r, c.y), Offset(c.x + r, c.y), strokeWidth = r * 0.45f, cap = StrokeCap.Round)
    drawLine(tint.copy(alpha = a), Offset(c.x, c.y - r), Offset(c.x, c.y + r), strokeWidth = r * 0.45f, cap = StrokeCap.Round)
}

/** A soft cumulus: three puffs on a flat base, [w] wide, centred at [c]. */
private fun DrawScope.cloud(c: Offset, w: Float, color: Color) {
    val h = w * 0.34f
    drawCircle(color, radius = h * 0.62f, center = Offset(c.x - w * 0.22f, c.y + h * 0.08f))
    drawCircle(color, radius = h * 0.9f, center = Offset(c.x + w * 0.02f, c.y - h * 0.18f))
    drawCircle(color, radius = h * 0.66f, center = Offset(c.x + w * 0.26f, c.y + h * 0.05f))
    drawRoundRect(
        color,
        topLeft = Offset(c.x - w * 0.4f, c.y),
        size = Size(w * 0.8f, h * 0.6f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * 0.3f),
    )
}

private fun DrawScope.bolt(c: Offset, h: Float, t: Float) {
    val flash = if ((t * 0.55f) % 1f < 0.1f) 1f else 0.35f
    val p = Path().apply {
        moveTo(c.x + h * 0.08f, c.y - h * 0.1f)
        lineTo(c.x - h * 0.18f, c.y + h * 0.42f)
        lineTo(c.x + h * 0.02f, c.y + h * 0.42f)
        lineTo(c.x - h * 0.1f, c.y + h * 0.95f)
        lineTo(c.x + h * 0.26f, c.y + h * 0.3f)
        lineTo(c.x + h * 0.05f, c.y + h * 0.3f)
        close()
    }
    drawPath(p, SunYellow.copy(alpha = flash))
}

/** Where the day is: night, dawn, day, golden hour — from real sunrise/sunset when we have them. */
enum class DayPhase { Night, Dawn, Day, Golden }

fun dayPhase(now: Long, sunrise: Long?, sunset: Long?): DayPhase {
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
    val minutes = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
    fun minutesOf(ms: Long) = java.util.Calendar.getInstance().apply { timeInMillis = ms }.let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) }
    val rise = sunrise?.let(::minutesOf) ?: (6 * 60 + 15)
    val set = sunset?.let(::minutesOf) ?: (18 * 60 + 15)
    return when {
        minutes < rise - 40 || minutes > set + 45 -> DayPhase.Night
        minutes < rise + 50 -> DayPhase.Dawn
        minutes > set - 75 -> DayPhase.Golden
        else -> DayPhase.Day
    }
}

/** 0 at sunrise … 1 at sunset (outside daylight: < 0 or > 1). */
fun sunProgress(now: Long, sunrise: Long?, sunset: Long?): Float? {
    if (sunrise == null || sunset == null || sunset <= sunrise) return null
    // Sun times are for "today" in the forecast; shift to today's date if the cache is from yesterday.
    val day = 24 * 3_600_000L
    var rise = sunrise
    var set = sunset
    while (now - rise > day) { rise += day; set += day }
    return (now - rise).toFloat() / (set - rise)
}

private fun skyColors(phase: DayPhase, sky: Sky?): List<Color> {
    val overcast = sky == Sky.Cloudy || sky == Sky.Rain || sky == Sky.Storm || sky == Sky.Fog || sky == Sky.Snow
    return when (phase) {
        DayPhase.Night -> listOf(Color(0xFF0A0F24), Color(0xFF18204A), Color(0xFF2C2A5C))
        DayPhase.Dawn -> listOf(Color(0xFF2E3A72), Color(0xFFD9848C), Color(0xFFF4C08C))
        DayPhase.Golden -> if (overcast) listOf(Color(0xFF3B3557), Color(0xFF9A6A80), Color(0xFFC99578))
        else listOf(Color(0xFF352A6E), Color(0xFFDB5F7D), Color(0xFFF6A55A))
        DayPhase.Day -> if (overcast) listOf(Color(0xFF4C5A72), Color(0xFF75859D), Color(0xFFA9B6C8))
        else listOf(Color(0xFF2167D8), Color(0xFF4C9BF0), Color(0xFF95CCFF))
    }
}

/**
 * The Today card's living background: a sky that matches the real time of day and weather, with the sun
 * (or moon) on its arc across the card, drifting clouds, falling rain or snow, and twinkling stars at night.
 */
@Composable
fun SkyBackdrop(now: Long, weather: Weather?, live: LiveTime, modifier: Modifier = Modifier) {
    val phase = dayPhase(now, weather?.sunrise, weather?.sunset)
    val sky = weather?.let { skyFor(it.code, phase != DayPhase.Night) }
    val colors = skyColors(phase, sky)
    val progress = sunProgress(now, weather?.sunrise, weather?.sunset)
    val stars = remember { List(28) { i -> Triple(((i * 73) % 100) / 100f, ((i * 37 + 11) % 100) / 100f, (i % 5) * 0.9f) } }
    Canvas(modifier) {
        val t = live.seconds
        val w = size.width
        val h = size.height
        val tilt = app.kite.launcher.ui.fluid.FluidSensors.tilt
        drawRect(Brush.linearGradient(colors, Offset(0f, 0f), Offset(w * 0.4f, h)))

        // A slow aurora-like glow keeps the card from feeling flat.
        val gx = w * (0.7f + 0.15f * sin(t * 0.35f))
        val gy = h * (0.25f + 0.1f * cos(t * 0.3f))
        drawCircle(Brush.radialGradient(listOf(colors.last().copy(alpha = 0.45f), Color.Transparent), Offset(gx, gy), w * 0.6f), radius = w * 0.6f, center = Offset(gx, gy))

        if (phase == DayPhase.Night) {
            stars.forEach { (sx, sy, ph) ->
                val a = 0.25f + 0.6f * abs(sin(t * 1.4f + ph))
                drawCircle(Color.White.copy(alpha = a), radius = 1.6f + (ph % 1f) * 1.4f, center = Offset(sx * w + tilt.x * w * 0.03f * (1f + ph), sy * h * 0.7f + tilt.y * h * 0.03f))
            }
        }
        // The sun on its daily arc (or the moon at night), drawn as a soft glow behind the text.
        val p = progress
        if (p != null && p in 0f..1f && phase != DayPhase.Night) {
            val arcY = h * 0.85f
            val path = Path().apply {
                for (i in 0..40) {
                    val f = i / 40f
                    val x = w * (0.08f + 0.84f * f)
                    val y = arcY - h * 0.62f * sin(PI.toFloat() * f)
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
            drawPath(path, Color.White.copy(alpha = 0.18f), style = Stroke(width = 2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 10f))))
            val sx = w * (0.08f + 0.84f * p) + tilt.x * w * 0.06f
            val sy = arcY - h * 0.62f * sin(PI.toFloat() * p) + tilt.y * h * 0.06f
            // A soft glow only — a hard disc would sit on top of the text.
            val pulse = 1f + 0.08f * sin(t * 1.8f)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE7A6).copy(alpha = 0.5f), SunYellow.copy(alpha = 0.18f), Color.Transparent), Offset(sx, sy), h * 0.5f * pulse), radius = h * 0.5f * pulse, center = Offset(sx, sy))
        } else if (phase == DayPhase.Night) {
            val c = Offset(w * 0.82f, h * 0.24f)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), c, h * 0.4f), radius = h * 0.4f, center = c)
        }

        // Weather in the sky itself.
        when (sky) {
            Sky.PartlyDay, Sky.PartlyNight, Sky.Cloudy, Sky.Rain, Sky.Storm, Sky.Snow -> {
                val alpha = if (sky == Sky.PartlyDay || sky == Sky.PartlyNight) 0.16f else 0.24f
                for (i in 0 until 3) {
                    val cx = ((i * 0.41f + t * 0.012f * (i + 1)) % 1.3f - 0.15f) * w
                    val cy = h * (0.2f + 0.22f * i)
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = alpha), Color.Transparent), Offset(cx, cy), w * 0.32f), radius = w * 0.32f, center = Offset(cx, cy))
                }
            }
            else -> Unit
        }
        if (sky == Sky.Rain || sky == Sky.Storm) {
            for (i in 0 until 26) {
                val fx = ((i * 0.137f + 0.05f) % 1f)
                val fy = ((t * 0.9f + i * 0.071f) % 1f)
                val x = fx * w - fy * h * 0.12f
                val y = fy * h
                drawLine(RainBlue.copy(alpha = 0.35f), Offset(x, y), Offset(x - h * 0.02f, y + h * 0.07f), strokeWidth = 2f, cap = StrokeCap.Round)
            }
        }
        if (sky == Sky.Snow) {
            for (i in 0 until 22) {
                val fx = ((i * 0.151f + 0.03f) % 1f)
                val fy = ((t * 0.18f + i * 0.083f) % 1f)
                drawCircle(Color.White.copy(alpha = 0.7f), radius = 2.5f + (i % 3), center = Offset(fx * w + sin(t + i) * 8f, fy * h))
            }
        }
        if (sky == Sky.Storm && (t * 0.55f) % 1f < 0.06f) drawRect(Color.White.copy(alpha = 0.18f))
        // Legibility: a gentle shade at the bottom where the text sits.
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f)), startY = h * 0.35f, endY = h))
    }
}

/** Little animated equalizer for "now playing". */
@Composable
fun EqualizerBars(live: LiveTime, playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val t = live.seconds
        val bars = 4
        val gap = size.width * 0.12f
        val bw = (size.width - gap * (bars - 1)) / bars
        for (i in 0 until bars) {
            val level = if (playing) 0.3f + 0.7f * abs(sin(t * (3.1f + i * 0.9f) + i * 1.3f)) else 0.25f
            val bh = size.height * level
            drawRoundRect(
                color,
                topLeft = Offset(i * (bw + gap), size.height - bh),
                size = Size(bw, bh),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw / 2),
            )
        }
    }
}

/** Ring that fills as a meeting approaches (90 min out → start). */
@Composable
fun CountdownRing(progress: Float, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = size.minDimension * 0.14f
        val inset = stroke / 2
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(color.copy(alpha = 0.3f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
        drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}
