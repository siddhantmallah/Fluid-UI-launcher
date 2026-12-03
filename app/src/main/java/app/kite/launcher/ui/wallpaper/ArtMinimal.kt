package app.kite.launcher.ui.wallpaper

import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import kotlin.math.cos
import kotlin.math.sin

// Minimal / abstract: gradients, grain and simple geometry.

private fun Art.auroraMesh(base: Int, colors: List<Int>) {
    fill(base)
    soft(blur = 260f * u, scale = 0.06f) {
        val spots = listOf(0.2f to 0.15f, 0.85f to 0.3f, 0.3f to 0.6f, 0.75f to 0.85f, 0.5f to 0.45f)
        spots.forEachIndexed { i, (x, y) ->
            c.drawCircle(w * x + r(-60f, 60f) * u, h * y + r(-60f, 60f) * u, r(300f, 460f) * u, pen(colors[i % colors.size]))
        }
    }
    soft(blur = 120f * u, scale = 0.1f, alpha = 0.6f, mode = PorterDuff.Mode.SCREEN) {
        glow(w * r(0.3f, 0.7f), h * r(0.2f, 0.4f), 360f * u, colors.last(), 0.7f)
    }
    grain(0.065f)
}

private fun Art.dunes(skyTop: Int, skyBottom: Int, sand: List<Int>, sun: Int) {
    vertical(skyTop, skyBottom, bottom = h * 0.55f)
    c.drawCircle(w * 0.64f, h * 0.2f, 70f * u, pen(sun))
    for (i in sand.indices) {
        val base = h * (0.42f + 0.13f * i)
        val ridge = ridge(base, h * r(0.04f, 0.07f), r(0.35f, 0.7f), detail = 0.15f)
        val color = sand[i]
        c.drawPath(ridge.path, shaded(linear(0f, ridge.top, w, ridge.top + h * 0.2f, intArrayOf(mix(color, 0xFFFFFFFF.toInt(), 0.12f), mix(color, 0xFF000000.toInt(), 0.12f)))))
        c.drawPath(ridge.path, line(withAlpha(0xFFFFFFFF.toInt(), 0.25f), 2.5f * u))
    }
    grain(0.06f)
}

private fun Art.arches(bg: Int, colors: List<Int>, sun: Int) {
    fill(bg)
    c.drawCircle(w * 0.7f, h * 0.26f, 110f * u, pen(sun))
    val ox = cx
    val oy = h * 0.9f
    val band = 92f * u
    for (i in colors.indices) {
        val outer = band * (colors.size - i + 1.6f)
        c.drawArc(RectF(ox - outer, oy - outer, ox + outer, oy + outer), 180f, 180f, true, pen(colors[i]))
    }
    c.drawArc(RectF(ox - band * 1.6f, oy - band * 1.6f, ox + band * 1.6f, oy + band * 1.6f), 180f, 180f, true, pen(bg))
    c.drawRect(-2f, oy, w + 2f, h + 2f, pen(colors.first()))
    grain(0.055f)
}

private fun Art.orbit(bg: Int, ink: Int, accent: Int) {
    vertical(bg, mix(bg, ink, 0.06f))
    val ox = cx
    val oy = h * 0.44f
    for (k in 1..5) c.drawCircle(ox, oy, 110f * u + k * 70f * u, line(withAlpha(ink, 0.22f - k * 0.025f), 2f * u))
    c.drawCircle(ox, oy, 110f * u, pen(ink))
    val a = r(0f, TAU)
    val rr = 110f * u + 3 * 70f * u
    c.drawCircle(ox + cos(a) * rr, oy + sin(a) * rr, 18f * u, pen(accent))
    grain(0.045f)
}

private fun Art.bauhaus(colors: List<Int>) {
    // Four tiles across the screen, with spare columns either side for the parallax pan.
    val size = w / 1.3f / 4f
    val cols = 8
    val left = cx - size * 4f
    val rows = (h / size).toInt() + 2
    val top = (h - rows * size) / 2f
    fill(colors[0])
    for (row in 0 until rows) for (col in 0 until cols) {
        val x = left + col * size
        val y = top + row * size
        val bg = pick(colors)
        var fg = pick(colors)
        if (fg == bg) fg = colors[(colors.indexOf(bg) + 2) % colors.size]
        c.drawRect(x, y, x + size, y + size, pen(bg))
        val p = pen(fg)
        when (rnd.nextInt(5)) {
            0 -> { // quarter circle from a corner
                val corner = rnd.nextInt(4)
                val ccx = if (corner % 2 == 0) x else x + size
                val ccy = if (corner < 2) y else y + size
                c.save(); c.clipRect(x, y, x + size, y + size); c.drawCircle(ccx, ccy, size, p); c.restore()
            }
            1 -> c.drawCircle(x + size / 2, y + size / 2, size * 0.36f, p)
            2 -> { // half circle
                c.save(); c.clipRect(x, y, x + size, y + size)
                c.drawCircle(x + size / 2, if (chance(0.5f)) y else y + size, size / 2, p)
                c.restore()
            }
            3 -> c.drawPath(Path().apply { moveTo(x, y + size); lineTo(x + size, y); lineTo(x + size, y + size); close() }, p)
            else -> {
                var k = 0
                while (k < 4) { c.drawRect(x, y + k * size / 4f, x + size, y + k * size / 4f + size / 8f, p); k++ }
            }
        }
    }
    grain(0.05f)
}

private fun Art.midnight() {
    vertical(col(0xFF000000), col(0xFF04060F), col(0xFF0B1024), stops = floatArrayOf(0f, 0.6f, 1f))
    soft(blur = 240f * u, mode = PorterDuff.Mode.SCREEN) {
        glow(w * 0.3f, h * 0.88f, 620f * u, col(0xFF3B3FD8), 0.7f)
        glow(w * 0.72f, h * 0.98f, 520f * u, col(0xFF8B3FD0), 0.55f)
    }
    grain(0.05f)
}

internal val minimalArt: List<ArtDesign> = listOf(
    ArtDesign("aurora_mesh", "Aurora", Category.Minimal, 501) {
        auroraMesh(col(0xFFF3E9F2), listOf(col(0xFFF7A8C4), col(0xFF9DB8F5), col(0xFFFFD0A6), col(0xFFC3A6F0), col(0xFFFFF1E0)))
    },
    ArtDesign("dunes", "Dunes", Category.Minimal, 509) {
        dunes(col(0xFFF6E7D6), col(0xFFF0CFAF), listOf(col(0xFFE7B58A), col(0xFFD99A6C), col(0xFFC57F54), col(0xFFA9623E), col(0xFF83472D)), col(0xFFFFF6EA))
    },
    ArtDesign("arches", "Arches", Category.Minimal, 521) {
        arches(col(0xFFF2E9DC), listOf(col(0xFFC8553D), col(0xFFE0A458), col(0xFF7A8450), col(0xFFE8B4A0)), col(0xFFE0A458))
    },
    ArtDesign("orbit", "Orbit", Category.Minimal, 523) {
        orbit(col(0xFFEEEDEA), col(0xFF1F2933), col(0xFFE4572E))
    },
    ArtDesign("bauhaus", "Grid", Category.Minimal, 541) {
        bauhaus(listOf(col(0xFFF1E8D8), col(0xFF1D3557), col(0xFFE76F51), col(0xFF2A9D8F), col(0xFFF4A261)))
    },
    ArtDesign("midnight", "Midnight", Category.Minimal, 547) { midnight() },
)
