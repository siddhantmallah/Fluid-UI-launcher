package app.kite.launcher.ui.wallpaper

import android.graphics.Color
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.abs

// Galaxy: nebulae, star fields with depth, planets.

private fun Art.brightStars(count: Int, maxY: Float = h) {
    val tints = listOf(Color.WHITE, col(0xFFCFE0FF), col(0xFFFFE3C4))
    repeat(count) {
        val big = chance(0.3f)
        star(r(w * 0.06f, w * 0.94f), r(0f, maxY), (if (big) r(3.2f, 4.6f) else r(1.8f, 2.8f)) * u, pick(tints), spikes = big)
    }
}

private fun Art.nebula(top: Int, bottom: Int, gas: List<Int>, core: Int, dust: Int) {
    vertical(top, bottom)
    starField(1500, 0.7f * u, 1.7f * u, alpha = 0.2f..0.8f)
    // The cloud follows one sweeping curve across the frame.
    val curve = listOf(
        PointF(r(-0.1f, 0.3f) * w, r(0f, 0.18f) * h),
        PointF(r(0.7f, 1.15f) * w, r(0.22f, 0.42f) * h),
        PointF(r(-0.15f, 0.3f) * w, r(0.55f, 0.75f) * h),
        PointF(r(0.6f, 1.1f) * w, r(0.88f, 1.05f) * h),
    )
    soft(blur = 150f * u, scale = 0.1f, mode = PorterDuff.Mode.SCREEN) {
        repeat(46) {
            val p = bezier(curve, r(0f, 1f))
            glow(p.x + gauss() * 120f * u, p.y + gauss() * 120f * u, r(160f, 360f) * u, pick(gas), r(0.25f, 0.55f))
        }
    }
    soft(blur = 45f * u, scale = 0.18f, mode = PorterDuff.Mode.SCREEN) {
        repeat(90) {
            val p = bezier(curve, r(0.05f, 0.95f))
            glow(p.x + gauss() * 70f * u, p.y + gauss() * 70f * u, r(40f, 130f) * u, pick(gas), r(0.15f, 0.4f))
        }
        repeat(14) {
            val p = bezier(curve, r(0.3f, 0.7f))
            glow(p.x + gauss() * 50f * u, p.y + gauss() * 50f * u, r(60f, 140f) * u, core, r(0.2f, 0.45f))
        }
    }
    // Dark dust lanes in front of the glow.
    soft(blur = 55f * u, scale = 0.16f, alpha = 0.75f) {
        repeat(26) {
            val p = bezier(curve, r(0.1f, 0.9f))
            c.drawPath(blob(p.x + 60f * u + gauss() * 40f * u, p.y + gauss() * 40f * u, r(30f, 90f) * u, 0.4f, 6), pen(withAlpha(dust, r(0.35f, 0.7f))))
        }
    }
    // Near stars cluster around the cloud.
    repeat(500) {
        val p = bezier(curve, r(0f, 1f))
        val rr = r(0.8f, 2.2f) * u
        c.drawCircle(p.x + gauss() * 160f * u, p.y + gauss() * 160f * u, rr, pen(withAlpha(Color.WHITE, r(0.4f, 0.95f))))
    }
    brightStars(14)
    vignette(0.35f)
    grain(0.03f)
}

/** A shaded sphere lit from the upper left; [stripes] gives gas-giant bands. */
private fun Art.planet(x: Float, y: Float, radius: Float, light: Int, dark: Int, stripes: List<Int>, tilt: Float, atmosphere: Int) {
    val body = Path().apply { addCircle(x, y, radius, Path.Direction.CW) }
    glow(x, y, radius * 1.35f, atmosphere, 0.35f)
    c.save()
    c.clipPath(body)
    c.drawCircle(x, y, radius, pen(light))
    if (stripes.isNotEmpty()) soft(blur = radius * 0.035f, scale = 0.3f) {
        c.save()
        c.rotate(tilt, x, y)
        var yy = y - radius
        while (yy < y + radius) {
            val band = r(0.03f, 0.12f) * radius
            c.drawRect(x - radius * 1.2f, yy, x + radius * 1.2f, yy + band, pen(withAlpha(pick(stripes), r(0.45f, 0.9f))))
            yy += band
        }
        c.restore()
    }
    // Night side.
    val shade = RadialGradient(
        x - radius * 0.42f, y - radius * 0.42f, radius * 1.75f,
        intArrayOf(withAlpha(dark, 0f), withAlpha(dark, 0.15f), withAlpha(dark, 0.92f), dark),
        floatArrayOf(0f, 0.38f, 0.72f, 1f), Shader.TileMode.CLAMP,
    )
    c.drawCircle(x, y, radius, shaded(shade))
    c.restore()
    // A thin lit rim on the day side.
    c.drawArc(x - radius, y - radius, x + radius, y + radius, 170f, 110f, false, line(withAlpha(atmosphere, 0.55f), radius * 0.012f))
}

private fun Art.rings(x: Float, y: Float, radius: Float, tilt: Float, color: Int, front: Boolean) {
    c.save()
    c.translate(x, y)
    c.rotate(tilt)
    c.clipRect(-radius * 3f, if (front) 0f else -radius * 3f, radius * 3f, if (front) radius * 3f else 0f)
    var rx = radius * 1.32f
    while (rx < radius * 2.25f) {
        val bandW = r(0.012f, 0.05f) * radius
        val a = if (abs(rx - radius * 1.78f) < radius * 0.05f) 0.08f else r(0.25f, 0.8f)
        c.drawOval(-rx, -rx * 0.2f, rx, rx * 0.2f, line(withAlpha(mix(color, Color.WHITE, r(0f, 0.3f)), a), bandW))
        rx += bandW * 0.9f
    }
    c.restore()
}

private fun Art.ringedGiant() {
    vertical(col(0xFF04050D), col(0xFF0B1030), col(0xFF1B1238))
    starField(1300, 0.7f * u, 1.6f * u, alpha = 0.25f..0.85f)
    soft(blur = 200f * u, mode = PorterDuff.Mode.SCREEN) {
        glow(w * 0.25f, h * 0.2f, 520f * u, col(0xFF5B3A9E), 0.45f)
        glow(w * 0.7f, h * 0.35f, 420f * u, col(0xFF1E5A8C), 0.35f)
    }
    brightStars(10, maxY = h * 0.55f)
    val x = w * 0.6f
    val y = h * 0.68f
    val radius = 300f * u
    val tilt = -16f
    rings(x, y, radius, tilt, col(0xFFE8D2B0), front = false)
    planet(x, y, radius, col(0xFFE9C996), col(0xFF07060C), listOf(col(0xFFD9A86C), col(0xFFF3DDB5), col(0xFFB9824F), col(0xFFEAD0A4)), tilt, col(0xFFFFD9A8))
    rings(x, y, radius, tilt, col(0xFFE8D2B0), front = true)
    // A small moon.
    planet(w * 0.3f, h * 0.36f, 46f * u, col(0xFFB8C3D6), col(0xFF06070C), emptyList(), 0f, col(0xFFCFE0FF))
    grain(0.03f)
}

private fun Art.starRiver() {
    vertical(col(0xFF02030A), col(0xFF0A1330), col(0xFF233355), stops = floatArrayOf(0f, 0.6f, 1f))
    starField(1300, 0.6f * u, 1.5f * u, alpha = 0.2f..0.8f)
    // The band runs corner to corner.
    val x0 = w * 0.02f
    val y0 = h * 0.92f
    val x1 = w * 0.98f
    val y1 = h * 0.05f
    val dx = x1 - x0
    val dy = y1 - y0
    fun along(t: Float, off: Float): PointF {
        val len = kotlin.math.hypot(dx, dy)
        return PointF(x0 + dx * t - dy / len * off, y0 + dy * t + dx / len * off)
    }
    soft(blur = 180f * u, mode = PorterDuff.Mode.SCREEN) {
        repeat(40) {
            val p = along(r(0f, 1f), gauss() * 110f * u)
            glow(p.x, p.y, r(200f, 340f) * u, pick(listOf(col(0xFF8FA8E8), col(0xFFB7A6E0), col(0xFF6E8FD0))), r(0.2f, 0.4f))
        }
    }
    soft(blur = 60f * u, scale = 0.16f, mode = PorterDuff.Mode.SCREEN) {
        repeat(60) {
            val t = r(0.15f, 0.85f)
            val p = along(t, gauss() * 50f * u)
            glow(p.x, p.y, r(60f, 150f) * u, pick(listOf(col(0xFFFFE2C0), col(0xFFFFF4E4), col(0xFFE9C9A8))), r(0.15f, 0.4f) * (1f - abs(t - 0.5f)))
        }
    }
    repeat(3200) {
        val p = along(r(0f, 1f), gauss() * 150f * u)
        c.drawCircle(p.x, p.y, r(0.6f, 1.8f) * u, pen(withAlpha(Color.WHITE, r(0.25f, 0.9f))))
    }
    soft(blur = 26f * u, scale = 0.2f, alpha = 0.85f) {
        var t = 0.08f
        var off = 0f
        while (t < 0.92f) {
            off += gauss() * 8f * u
            val p = along(t, off)
            c.drawPath(blob(p.x, p.y, r(14f, 42f) * u, 0.45f, 6), pen(withAlpha(col(0xFF05070F), r(0.4f, 0.8f))))
            t += 0.007f
        }
    }
    brightStars(12, maxY = h * 0.75f)
    // Airglow and mountains.
    soft(blur = 120f * u) { c.drawRect(0f, h * 0.78f, w, h * 0.9f, pen(withAlpha(col(0xFF3B5B7A), 0.55f))) }
    c.drawPath(range(h * 0.86f, h * 0.1f, 0.5f).path, pen(col(0xFF0B1224)))
    c.drawPath(range(h * 0.93f, h * 0.09f, 0.56f).path, pen(col(0xFF03050B)))
    grain(0.03f)
}

private fun Art.twinMoons() {
    vertical(col(0xFF06141F), col(0xFF15274A), col(0xFF3B2A5C), stops = floatArrayOf(0f, 0.55f, 1f))
    starField(1100, 0.6f * u, 1.6f * u, alpha = 0.2f..0.85f)
    soft(blur = 220f * u, mode = PorterDuff.Mode.SCREEN) {
        glow(w * 0.8f, h * 0.75f, 600f * u, col(0xFF8A4FA8), 0.4f)
        glow(w * 0.2f, h * 0.45f, 450f * u, col(0xFF2A7FA0), 0.3f)
    }
    brightStars(10)
    // A big crescent, lit from the right.
    fun crescent(x: Float, y: Float, radius: Float, lit: Int, glowColor: Int) {
        glow(x + radius * 0.3f, y, radius * 1.5f, glowColor, 0.35f)
        val body = Path().apply { addCircle(x, y, radius, Path.Direction.CW) }
        c.save()
        c.clipPath(body)
        c.drawCircle(x, y, radius, shaded(linear(x - radius, y - radius, x + radius, y + radius, intArrayOf(mix(lit, Color.BLACK, 0.2f), lit))))
        soft(blur = radius * 0.12f, scale = 0.25f) {
            c.drawCircle(x - radius * 0.38f, y - radius * 0.12f, radius * 1.02f, pen(col(0xFF070A16)))
        }
        c.restore()
    }
    crescent(w * 0.36f, h * 0.27f, 260f * u, col(0xFFF4E6D4), col(0xFFFFE2B8))
    crescent(w * 0.7f, h * 0.55f, 70f * u, col(0xFFBFD7F2), col(0xFF9CC8FF))
    grain(0.03f)
}

internal val galaxyArt: List<ArtDesign> = listOf(
    ArtDesign("nebula_violet", "Violet nebula", Category.Galaxy, 101) {
        nebula(col(0xFF05040F), col(0xFF120B2A), listOf(col(0xFF7B3FD1), col(0xFF2E6FD8), col(0xFFC04BB8), col(0xFF23A6C9)), col(0xFFFFE6F6), col(0xFF050310))
    },
    ArtDesign("ringed_giant", "Ringed giant", Category.Galaxy, 113) { ringedGiant() },
    ArtDesign("star_river", "Star river", Category.Galaxy, 127) { starRiver() },
    ArtDesign("nebula_ember", "Ember nebula", Category.Galaxy, 131) {
        nebula(col(0xFF0A0306), col(0xFF1C0812), listOf(col(0xFFE0533A), col(0xFFB8327A), col(0xFFF09A3E), col(0xFF7A2A9E)), col(0xFFFFF0D8), col(0xFF0A0206))
    },
    ArtDesign("twin_moons", "Twin moons", Category.Galaxy, 149) { twinMoons() },
)
