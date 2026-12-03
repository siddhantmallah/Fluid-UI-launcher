package app.kite.launcher.ui.wallpaper

import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

// Hero colours: pop-art abstractions — halftone, speed lines, comic bursts. No characters, logos or names.

private val INK = col(0xFF111018)

/** A jagged comic-book burst. */
private fun Art.burst(x: Float, y: Float, radius: Float, spikes: Int, inner: Float = 0.66f, jitter: Float = 0.16f): Path {
    val rot = r(0f, TAU)
    return Path().apply {
        for (i in 0 until spikes * 2) {
            val a = rot + i * TAU / (spikes * 2) + r(-0.04f, 0.04f)
            val rr = if (i % 2 == 0) radius * r(1f - jitter, 1f + jitter) else radius * r(inner - 0.05f, inner + 0.05f)
            val px0 = x + cos(a) * rr
            val py0 = y + sin(a) * rr
            if (i == 0) moveTo(px0, py0) else lineTo(px0, py0)
        }
        close()
    }
}

/** Thin wedges radiating from (x, y). */
private fun Art.rays(x: Float, y: Float, count: Int, color: Int, alpha: ClosedFloatingPointRange<Float>, width: ClosedFloatingPointRange<Float>) {
    val reach = hypot(w, h) * 1.2f
    for (i in 0 until count) {
        val a = i * TAU / count + r(-0.02f, 0.02f)
        val da = r(width.start, width.endInclusive)
        val p = Path().apply {
            moveTo(x, y)
            lineTo(x + cos(a - da) * reach, y + sin(a - da) * reach)
            lineTo(x + cos(a + da) * reach, y + sin(a + da) * reach)
            close()
        }
        c.drawPath(p, pen(withAlpha(color, r(alpha.start, alpha.endInclusive))))
    }
}

/** A long tapered streak along angle [deg]. */
private fun Art.streakLine(x: Float, y: Float, length: Float, thick: Float, deg: Float, color: Int) {
    val a = Math.toRadians(deg.toDouble())
    val dx = cos(a).toFloat()
    val dy = sin(a).toFloat()
    val nx = -dy
    val ny = dx
    val p = Path().apply {
        moveTo(x - dx * length / 2, y - dy * length / 2)
        lineTo(x + nx * thick / 2, y + ny * thick / 2)
        lineTo(x + dx * length / 2, y + dy * length / 2)
        lineTo(x - nx * thick / 2, y - ny * thick / 2)
        close()
    }
    c.drawPath(p, pen(color))
}

private fun Art.comicBurst(bg: Int, ray: Int, outer: Int, inner: Int, dot: Int) {
    fill(bg)
    val ox = cx
    val oy = h * 0.44f
    rays(ox, oy, 44, ray, 0.35f..0.7f, 0.012f..0.03f)
    halftone(24f * u, 45f, withAlpha(dot, 0.55f)) { x, y -> (hypot(x - ox, y - oy) / (h * 0.62f) - 0.3f) * 1.4f }
    val big = burst(ox, oy, 330f * u, 15)
    c.save(); c.translate(16f * u, 18f * u); c.drawPath(big, pen(INK)); c.restore()
    c.drawPath(big, pen(outer))
    c.drawPath(big, line(INK, 9f * u))
    val small = burst(ox, oy, 190f * u, 11, inner = 0.7f, jitter = 0.12f)
    c.drawPath(small, pen(inner))
    c.drawPath(small, line(INK, 7f * u))
    halftone(14f * u, 15f, withAlpha(Color.WHITE, 0.35f)) { x, y -> if (hypot(x - ox, y - oy) < 150f * u) 0.45f else 0f }
    grain(0.04f)
}

private fun Art.velocity(bgA: Int, bgB: Int, streak: Int, accent: Int) {
    diagonal(0f, 0f, w, h, bgA, bgB)
    halftone(22f * u, 30f, withAlpha(mix(bgB, Color.WHITE, 0.5f), 0.35f)) { x, y -> 1f - (x / w * 0.6f + y / h * 0.8f) }
    val deg = -24f
    repeat(70) {
        streakLine(r(-0.1f, 1.1f) * w, r(0f, 1f) * h, r(300f, 1200f) * u, r(3f, 14f) * u, deg, withAlpha(streak, r(0.12f, 0.55f)))
    }
    repeat(7) {
        streakLine(r(0.1f, 0.9f) * w, r(0.15f, 0.85f) * h, r(700f, 1500f) * u, r(16f, 34f) * u, deg, accent)
    }
    // One bold band.
    streakLine(cx, h * 0.5f, 2600f * u, 120f * u, deg, withAlpha(accent, 0.95f))
    streakLine(cx, h * 0.5f, 2600f * u, 40f * u, deg, INK)
    grain(0.04f)
}

private fun Art.halftoneDuo(a: Int, b: Int, dots: Int) {
    fill(a)
    val split = Path().apply {
        moveTo(-2f, h * 0.72f)
        lineTo(w + 2f, h * 0.3f)
        lineTo(w + 2f, h + 2f)
        lineTo(-2f, h + 2f)
        close()
    }
    c.drawPath(split, pen(b))
    halftone(26f * u, 45f, dots) { x, y -> (1f - y / (h * 0.55f)) * 1.1f - x / w * 0.25f }
    halftone(26f * u, 45f, withAlpha(INK, 0.85f)) { x, y -> (y / h - 0.62f) * 2.2f + x / w * 0.2f }
    // A bold diagonal stripe along the split.
    val stripe = Path().apply {
        moveTo(-2f, h * 0.72f - 36f * u)
        lineTo(w + 2f, h * 0.3f - 36f * u)
        lineTo(w + 2f, h * 0.3f + 36f * u)
        lineTo(-2f, h * 0.72f + 36f * u)
        close()
    }
    c.drawPath(stripe, pen(INK))
    c.save(); c.translate(0f, -54f * u); c.drawPath(stripe, line(Color.WHITE, 8f * u)); c.restore()
    grain(0.04f)
}

private fun Art.panels(ink: Int, colors: List<Int>, light: Int) {
    fill(ink)
    val gutter = 18f * u
    val rects = mutableListOf(RectF(w * 0.1f, h * 0.035f, w * 0.9f, h * 0.965f))
    // Split the page into panels.
    repeat(6) {
        val i = rects.indices.maxByOrNull { rects[it].width() * rects[it].height() } ?: 0
        val rc = rects.removeAt(i)
        if (rc.height() > rc.width() * 0.9f) {
            val y = rc.top + rc.height() * r(0.35f, 0.65f)
            rects += RectF(rc.left, rc.top, rc.right, y - gutter / 2)
            rects += RectF(rc.left, y + gutter / 2, rc.right, rc.bottom)
        } else {
            val x = rc.left + rc.width() * r(0.35f, 0.65f)
            rects += RectF(rc.left, rc.top, x - gutter / 2, rc.bottom)
            rects += RectF(x + gutter / 2, rc.top, rc.right, rc.bottom)
        }
    }
    rects.forEachIndexed { i, rc ->
        c.save()
        c.clipRect(rc)
        val base = colors[i % colors.size]
        c.drawRect(rc, pen(base))
        val pcx = rc.centerX()
        val pcy = rc.centerY()
        when (i % 4) {
            0 -> rays(pcx, pcy, 30, light, 0.25f..0.5f, 0.015f..0.035f)
            1 -> halftone(18f * u, 45f, withAlpha(ink, 0.6f)) { x, y -> (y - rc.top) / rc.height() * 1.2f }
            2 -> {
                val b = burst(pcx, pcy, max(rc.width(), rc.height()) * 0.32f, 12)
                c.drawPath(b, pen(light))
                c.drawPath(b, line(ink, 6f * u))
            }
            else -> {
                repeat(16) { streakLine(r(rc.left, rc.right), r(rc.top, rc.bottom), r(200f, 600f) * u, r(3f, 10f) * u, 0f, withAlpha(light, r(0.3f, 0.7f))) }
            }
        }
        c.restore()
        c.drawRect(rc, line(ink, 7f * u))
    }
    grain(0.05f)
}

private fun Art.emberRush() {
    diagonal(w, h, 0f, 0f, col(0xFFFFB13B), col(0xFFE2361F), col(0xFF7A0F1C))
    val ox = w * 0.92f
    val oy = h * 0.94f
    rays(ox, oy, 70, col(0xFFFFE08A), 0.12f..0.4f, 0.004f..0.012f)
    halftone(22f * u, 45f, withAlpha(INK, 0.55f)) { x, y -> (1f - hypot(x - ox, y - oy) / (h * 0.75f)) * -1.6f + 0.9f }
    val b = burst(ox, oy, 260f * u, 14, inner = 0.6f)
    c.drawPath(b, pen(col(0xFFFFF1C2)))
    grain(0.04f)
}

internal val heroArt: List<ArtDesign> = listOf(
    ArtDesign("comic_burst", "Comic burst", Category.Hero, 401) {
        comicBurst(col(0xFFD7263D), col(0xFFFFC93C), col(0xFFFFD23F), col(0xFFF26B21), col(0xFF7A0E1E))
    },
    ArtDesign("velocity", "Velocity", Category.Hero, 409) {
        velocity(col(0xFF0B2470), col(0xFF1F55E0), Color.WHITE, col(0xFFFFD23F))
    },
    ArtDesign("halftone_duo", "Halftone duo", Category.Hero, 419) {
        halftoneDuo(col(0xFFE4007C), col(0xFF00AEEF), col(0xFFFFE600))
    },
    ArtDesign("panels", "Panels", Category.Hero, 421) {
        panels(col(0xFF101422), listOf(col(0xFF1E3A6E), col(0xFFF2B632), col(0xFFD7263D), col(0xFF2A9D8F), col(0xFFF4EBD9)), col(0xFFF4EBD9))
    },
    ArtDesign("ember_rush", "Ember rush", Category.Hero, 431) { emberRush() },
)
