package app.kite.launcher.ui.wallpaper

import android.graphics.Path
import android.graphics.PointF
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// Material: soft tonal shapes. The first three take their hue from the user's Material You colours.

private fun Art.tonalWaves(base: Int, second: Int, glowColor: Int, lightTop: Float = 0.93f) {
    vertical(tone(base, lightTop), tone(second, lightTop - 0.08f))
    soft(blur = 220f * u) { glow(w * r(0.55f, 0.78f), h * 0.16f, 620f * u, tone(glowColor, 0.88f, 0.7f), 0.9f) }
    val layers = 5
    for (i in 0 until layers) {
        val t = i / (layers - 1f)
        val baseY = h * (0.4f + 0.125f * i)
        val ridge = ridge(baseY, h * r(0.022f, 0.045f), r(0.55f, 1.25f), detail = 0.22f)
        shadow(ridge.path, blur = 34f * u, dy = -8f * u, alpha = 0.22f, color = tone(base, 0.18f))
        val hue = if (i % 2 == 0) base else second
        val top = tone(hue, 0.8f - 0.12f * i * (1f - 0.1f * t))
        val bottom = tone(hue, 0.7f - 0.12f * i)
        c.drawPath(ridge.path, shaded(linear(0f, ridge.top, 0f, ridge.top + h * 0.25f, intArrayOf(top, bottom))))
    }
    grain(0.035f)
}

private fun Art.softBlobs(bg: Int, colors: List<Int>, dark: Int) {
    fill(bg)
    soft(blur = 190f * u, scale = 0.08f) {
        repeat(5) { c.drawPath(blob(r(0f, w), r(0f, h), r(260f, 460f) * u, 0.3f), pen(withAlpha(pick(colors), 0.55f))) }
    }
    val anchors = listOf(
        floatArrayOf(0.16f, 0.17f, 380f), floatArrayOf(0.86f, 0.5f, 300f), floatArrayOf(0.3f, 0.86f, 430f),
        floatArrayOf(0.72f, 0.12f, 150f), floatArrayOf(0.58f, 0.36f, 96f), floatArrayOf(0.2f, 0.55f, 70f),
    )
    anchors.forEachIndexed { i, a ->
        val path = blob(w * a[0] + r(-30f, 30f) * u, h * a[1] + r(-30f, 30f) * u, a[2] * u, 0.2f, 6 + i % 3)
        shadow(path, blur = 50f * u, dy = 22f * u, alpha = 0.2f, color = dark)
        val colr = colors[i % colors.size]
        c.drawPath(path, shaded(linear(w * a[0], h * a[1] - a[2] * u, w * a[0], h * a[1] + a[2] * u, intArrayOf(mix(colr, 0xFFFFFFFF.toInt(), 0.18f), colr))))
    }
    grain(0.04f)
}

private fun Art.tonalArcs(base: Int, accent: Int) {
    fill(tone(base, 0.9f))
    soft(blur = 260f * u) { glow(w * 0.75f, h * 0.2f, 700f * u, tone(accent, 0.82f), 0.7f) }
    val ox = w * 0.14f
    val oy = h * 0.96f
    val steps = 7
    for (i in steps downTo 1) {
        val radius = i * h * 0.108f
        val path = Path().apply { addCircle(ox, oy, radius, Path.Direction.CW) }
        shadow(path, blur = 40f * u, dx = 6f * u, dy = -10f * u, alpha = 0.18f, color = tone(base, 0.15f))
        c.drawPath(path, pen(tone(base, 0.86f - (steps - i) * 0.064f)))
    }
    // A sun and its halo.
    val sx = w * 0.76f
    val sy = h * 0.23f
    val sr = 120f * u
    c.drawCircle(sx, sy, sr * 1.7f, line(withAlpha(tone(accent, 0.55f), 0.35f), 3f * u))
    val sun = Path().apply { addCircle(sx, sy, sr, Path.Direction.CW) }
    shadow(sun, blur = 40f * u, dy = 16f * u, alpha = 0.2f, color = tone(accent, 0.2f))
    c.drawPath(sun, pen(tone(accent, 0.66f)))
    grain(0.035f)
}

/** Material 3's scalloped "cookie" shape. */
private fun Art.cookie(x: Float, y: Float, radius: Float, lobes: Int, depth: Float, turn: Float): Path {
    val pts = List(lobes * 8) { i ->
        val a = i * TAU / (lobes * 8) + turn
        val rr = radius * (1f + depth * cos(a * lobes))
        PointF(x + cos(a) * rr, y + sin(a) * rr)
    }
    return smoothPath(pts, closed = true)
}

private fun Art.pebbles(bg: Int, colors: List<Int>) {
    fill(bg)
    soft(blur = 240f * u) { glow(w * 0.3f, h * 0.25f, 700f * u, 0xFFFFFFFF.toInt(), 0.6f) }
    val placed = mutableListOf<FloatArray>()
    var tries = 0
    while (placed.size < 11 && tries < 400) {
        tries++
        val radius = r(70f, 200f) * u
        val x = r(w * 0.1f, w * 0.9f)
        val y = r(h * 0.06f, h * 0.94f)
        if (placed.any { hypot(it[0] - x, it[1] - y) < (it[2] + radius) * 1.12f }) continue
        placed += floatArrayOf(x, y, radius)
    }
    placed.forEachIndexed { i, p ->
        val (x, y, radius) = Triple(p[0], p[1], p[2])
        val turn = r(0f, TAU)
        val shape = when (i % 5) {
            0 -> cookie(x, y, radius, 8, 0.07f, turn)
            1 -> Path().apply { addCircle(x, y, radius, Path.Direction.CW) }
            2 -> Path().apply {
                addRoundRect(x - radius, y - radius, x + radius, y + radius, radius * 0.42f, radius * 0.42f, Path.Direction.CW)
                transform(android.graphics.Matrix().apply { setRotate(Math.toDegrees(turn.toDouble()).toFloat(), x, y) })
            }
            3 -> cookie(x, y, radius, 4, 0.12f, turn)
            else -> Path().apply {
                addRoundRect(x - radius * 1.25f, y - radius * 0.62f, x + radius * 1.25f, y + radius * 0.62f, radius * 0.62f, radius * 0.62f, Path.Direction.CW)
                transform(android.graphics.Matrix().apply { setRotate(Math.toDegrees(turn.toDouble()).toFloat(), x, y) })
            }
        }
        shadow(shape, blur = 36f * u, dx = 10f * u, dy = 20f * u, alpha = 0.22f, color = 0xFF3A2A20.toInt())
        val colr = colors[i % colors.size]
        c.drawPath(shape, shaded(linear(x - radius, y - radius, x + radius, y + radius, intArrayOf(mix(colr, 0xFFFFFFFF.toInt(), 0.14f), colr))))
    }
    grain(0.05f)
}

internal val materialArt: List<ArtDesign> = listOf(
    ArtDesign("you_waves", "Tonal waves", Category.Material, 11, usesYou = true) {
        tonalWaves(you.primary, you.tertiary, you.secondary)
    },
    ArtDesign("you_blobs", "Your colours", Category.Material, 23, usesYou = true) {
        softBlobs(
            tone(you.primary, 0.94f),
            listOf(tone(you.primary, 0.62f), tone(you.tertiary, 0.72f), tone(you.secondary, 0.8f), tone(you.primary, 0.45f)),
            tone(you.primary, 0.2f),
        )
    },
    ArtDesign("you_arcs", "Rings", Category.Material, 37, usesYou = true) {
        tonalArcs(you.primary, you.tertiary)
    },
    ArtDesign("sage_waves", "Sage", Category.Material, 41) {
        tonalWaves(col(0xFF6F9471), col(0xFF8DA36A), col(0xFFF3E7C2))
    },
    ArtDesign("peach_blobs", "Peach", Category.Material, 53) {
        softBlobs(col(0xFFFBE6DA), listOf(col(0xFFF2A283), col(0xFFE57F6A), col(0xFFF6C49C), col(0xFFC76C5A)), col(0xFF6B3326))
    },
    ArtDesign("ocean_arcs", "Tide", Category.Material, 67) {
        tonalArcs(col(0xFF2F6DB5), col(0xFFF0B64A))
    },
    ArtDesign("clay_pebbles", "Pebbles", Category.Material, 71) {
        pebbles(col(0xFFEDE4D8), listOf(col(0xFFC9734F), col(0xFF6F7F5C), col(0xFFE2B66B), col(0xFF3F4E5A), col(0xFFD9A08B)))
    },
)
