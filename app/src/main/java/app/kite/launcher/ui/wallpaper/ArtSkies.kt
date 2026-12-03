package app.kite.launcher.ui.wallpaper

import android.graphics.Color
import android.graphics.Path
import android.graphics.PorterDuff
import kotlin.math.PI
import kotlin.math.sin

// Dreamy skies: painterly landscapes — gradient skies, layered clouds, rolling hills, a lone tree.

/**
 * A flat-bottomed cumulus with its base at [y]. Painted like a cel: a shadow body, a lit body offset
 * towards the light, then a few highlights. [fromBelow] lights it from underneath (sunsets).
 */
private fun Art.cloud(x: Float, y: Float, width: Float, lit: Int, shade: Int, highlight: Int? = null, fromBelow: Boolean = false) {
    val puffs = mutableListOf<FloatArray>()
    val n = ri(5, 8)
    for (i in 0 until n) {
        val t = i / (n - 1f)
        val hump = sin(t * PI).toFloat()
        val pr = width * (0.1f + 0.15f * hump) * r(0.82f, 1.15f)
        val px0 = x - width / 2f + t * width + r(-0.03f, 0.03f) * width
        val py0 = y - pr * r(0.3f, 0.55f) - hump * width * 0.07f
        puffs += floatArrayOf(px0, py0, pr)
    }
    repeat(ri(2, 4)) {
        val t = r(0.22f, 0.78f)
        val hump = sin(t * PI).toFloat()
        val pr = width * r(0.1f, 0.17f)
        puffs += floatArrayOf(x - width / 2f + t * width, y - width * (0.12f + 0.16f * hump), pr)
    }
    val body = Path().apply { puffs.forEach { addCircle(it[0], it[1], it[2], Path.Direction.CW) } }
    val dir = if (fromBelow) 1f else -1f
    c.save()
    c.clipRect(x - width * 2f, y - width * 2f, x + width * 2f, y)
    c.drawPath(body, pen(shade))
    c.clipPath(body)
    val litBody = Path().apply { puffs.forEach { addCircle(it[0] - it[2] * 0.1f, it[1] + dir * it[2] * 0.24f, it[2] * 0.9f, Path.Direction.CW) } }
    if (fromBelow) {
        c.save()
        c.translate(0f, width * 0.05f)
        c.drawPath(litBody, pen(withAlpha(lit, 0.85f)))
        c.restore()
    } else {
        c.drawPath(litBody, pen(lit))
    }
    if (highlight != null) {
        val hi = Path().apply { puffs.forEach { if (it[2] > width * 0.12f) addCircle(it[0] - it[2] * 0.22f, it[1] + dir * it[2] * 0.42f, it[2] * 0.55f, Path.Direction.CW) } }
        c.drawPath(hi, pen(withAlpha(highlight, 0.7f)))
    }
    c.restore()
}

/** A long thin cloud near the horizon. */
private fun Art.streak(x: Float, y: Float, width: Float, color: Int) {
    val p = Path().apply {
        var xx = x - width / 2f
        while (xx < x + width / 2f) {
            val t = (xx - (x - width / 2f)) / width
            val rr = width * 0.03f * (0.6f + sin(t * PI).toFloat()) * r(0.7f, 1.2f)
            addCircle(xx, y - rr * 0.4f, rr, Path.Direction.CW)
            xx += rr * 1.1f
        }
    }
    c.save()
    c.clipRect(x - width, y - width, x + width, y)
    c.drawPath(p, pen(color))
    c.restore()
}

private fun Art.hill(base: Float, amp: Float, freq: Float, top: Int, bottom: Int, rim: Int? = null, depth: Float = h * 0.3f): Ridge {
    val ridge = ridge(base, amp, freq, detail = 0.18f)
    c.drawPath(ridge.path, shaded(linear(0f, ridge.top, 0f, ridge.top + depth, intArrayOf(top, bottom))))
    if (rim != null) c.drawPath(ridge.path, line(withAlpha(rim, 0.55f), 3.5f * u))
    return ridge
}

/** Little brush strokes of grass just under a ridge's edge. */
private fun Art.grass(ridge: Ridge, light: Int, dark: Int, count: Int, depth: Float, xMax: Float = w) {
    repeat(count) {
        val x = r(0f, xMax)
        val y = ridge.y(x) + r(6f * u, depth)
        val len = r(8f, 22f) * u
        val color = if (chance(0.5f)) light else dark
        c.drawLine(x, y, x + r(-5f, 5f) * u, y - len, line(withAlpha(color, r(0.25f, 0.6f)), r(2f, 3.5f) * u))
    }
}

private fun Art.tree(x: Float, ground: Float, height: Float, dark: Int, mid: Int, light: Int, trunk: Int) {
    // Ground shadow.
    c.drawOval(x - height * 0.32f, ground - height * 0.025f, x + height * 0.42f, ground + height * 0.035f, pen(withAlpha(Color.BLACK, 0.18f)))
    val tw = height * 0.075f
    val trunkPath = Path().apply {
        moveTo(x - tw * 0.8f, ground + tw * 0.2f)
        quadTo(x - tw * 0.35f, ground - height * 0.3f, x - tw * 0.3f, ground - height * 0.62f)
        lineTo(x + tw * 0.25f, ground - height * 0.62f)
        quadTo(x + tw * 0.4f, ground - height * 0.3f, x + tw * 0.85f, ground + tw * 0.2f)
        close()
        // Two branches.
        moveTo(x - tw * 0.2f, ground - height * 0.42f)
        lineTo(x - height * 0.2f, ground - height * 0.62f)
        lineTo(x - height * 0.18f, ground - height * 0.65f)
        lineTo(x, ground - height * 0.48f)
        close()
        moveTo(x + tw * 0.1f, ground - height * 0.46f)
        lineTo(x + height * 0.2f, ground - height * 0.66f)
        lineTo(x + height * 0.22f, ground - height * 0.63f)
        lineTo(x + tw * 0.25f, ground - height * 0.4f)
        close()
    }
    c.drawPath(trunkPath, pen(trunk))
    val ccx = x
    val ccy = ground - height * 0.7f
    val rc = height * 0.36f
    val puffs = List(20) {
        val a = r(0f, TAU)
        val d = r(0f, 1f)
        floatArrayOf(ccx + kotlin.math.cos(a) * rc * 0.95f * d, ccy + kotlin.math.sin(a) * rc * 0.62f * d, rc * r(0.26f, 0.42f))
    }
    val canopy = Path().apply { puffs.forEach { addCircle(it[0], it[1], it[2], Path.Direction.CW) } }
    c.drawPath(canopy, pen(dark))
    c.save()
    c.clipPath(canopy)
    val midPath = Path().apply { puffs.forEach { addCircle(it[0] - it[2] * 0.16f, it[1] - it[2] * 0.24f, it[2] * 0.84f, Path.Direction.CW) } }
    c.drawPath(midPath, pen(mid))
    val lightPath = Path().apply { puffs.forEach { if (it[1] < ccy + rc * 0.1f) addCircle(it[0] - it[2] * 0.3f, it[1] - it[2] * 0.42f, it[2] * 0.48f, Path.Direction.CW) } }
    c.drawPath(lightPath, pen(withAlpha(light, 0.85f)))
    c.restore()
}

private fun Art.birds(x: Float, y: Float, count: Int, color: Int) {
    repeat(count) {
        val bx = x + r(-120f, 120f) * u
        val by = y + r(-70f, 70f) * u
        val s = r(9f, 16f) * u
        val p = Path().apply {
            moveTo(bx - s, by - s * 0.3f)
            quadTo(bx - s * 0.4f, by - s * 0.55f, bx, by)
            quadTo(bx + s * 0.4f, by - s * 0.55f, bx + s, by - s * 0.3f)
        }
        c.drawPath(p, line(color, 2.4f * u))
    }
}

private fun Art.summerHill() {
    vertical(col(0xFF2A74CF), col(0xFF66AEEB), col(0xFFD3EBF7), stops = floatArrayOf(0f, 0.45f, 0.68f), bottom = h * 0.68f)
    soft(blur = 160f * u, mode = PorterDuff.Mode.SCREEN) { glow(w * 0.22f, h * 0.08f, 520f * u, col(0xFFFFF6D8), 0.55f) }
    streak(w * 0.3f, h * 0.6f, w * 0.35f, col(0xFFEFF6FB))
    streak(w * 0.78f, h * 0.57f, w * 0.25f, col(0xFFE6F1F9))
    cloud(w * 0.85f, h * 0.15f, w * 0.22f, col(0xFFFFFFFF), col(0xFFBCD2EA), col(0xFFFFFFFF))
    cloud(w * 0.2f, h * 0.24f, w * 0.3f, col(0xFFFFFFFF), col(0xFFB6CCE6), col(0xFFFFFFFF))
    cloud(w * 0.6f, h * 0.46f, w * 0.62f, col(0xFFFDFEFF), col(0xFFAFC6E2), col(0xFFFFFFFF))
    soft(blur = 80f * u) { c.drawRect(0f, h * 0.6f, w, h * 0.68f, pen(withAlpha(col(0xFFEAF5FA), 0.7f))) }
    hill(h * 0.665f, h * 0.018f, 1.3f, col(0xFF8DBF9C), col(0xFF78AC88))
    hill(h * 0.71f, h * 0.03f, 0.9f, col(0xFF6EAE62), col(0xFF4D8A4B), rim = col(0xFFB9E39A))
    val front = hill(h * 0.8f, h * 0.045f, 0.7f, col(0xFF8CC653), col(0xFF4C8C36), rim = col(0xFFE2F5A8))
    grass(front, col(0xFFD9F59A), col(0xFF3C7A2C), 520, h * 0.18f)
    val tx = w * 0.36f
    tree(tx, front.y(tx) + 6f * u, h * 0.24f, col(0xFF2F6A32), col(0xFF4E9244), col(0xFF9CD06A), col(0xFF4A3A2E))
    birds(w * 0.7f, h * 0.3f, 3, withAlpha(col(0xFF2C4766), 0.7f))
    grain(0.03f)
}

private fun Art.goldenHour() {
    vertical(col(0xFF2A2C5F), col(0xFF8E4E8E), col(0xFFF0895C), col(0xFFFFD49C), stops = floatArrayOf(0f, 0.32f, 0.55f, 0.66f), bottom = h * 0.68f)
    val sunX = w * 0.52f
    val sunY = h * 0.62f
    soft(blur = 200f * u, mode = PorterDuff.Mode.SCREEN) { glow(sunX, sunY, 760f * u, col(0xFFFFB86B), 0.75f) }
    c.drawCircle(sunX, sunY, 64f * u, pen(col(0xFFFFF2D2)))
    streak(w * 0.34f, h * 0.58f, w * 0.4f, col(0xFFF4A47A))
    streak(w * 0.75f, h * 0.53f, w * 0.3f, col(0xFFE48A78))
    cloud(w * 0.24f, h * 0.3f, w * 0.34f, col(0xFFFFA77F), col(0xFF6B4A7E), col(0xFFFFD0A0), fromBelow = true)
    cloud(w * 0.74f, h * 0.4f, w * 0.44f, col(0xFFFF9C78), col(0xFF5E4478), col(0xFFFFD6A8), fromBelow = true)
    cloud(w * 0.6f, h * 0.14f, w * 0.26f, col(0xFFE58C8A), col(0xFF46386A), col(0xFFF5B8A0), fromBelow = true)
    hill(h * 0.67f, h * 0.02f, 1.2f, col(0xFF8A587E), col(0xFF7A4C74), rim = col(0xFFFFB98A))
    hill(h * 0.72f, h * 0.035f, 0.85f, col(0xFF5D3E68), col(0xFF4A3258), rim = col(0xFFFFA77A))
    val front = hill(h * 0.81f, h * 0.05f, 0.65f, col(0xFF35264A), col(0xFF201733), rim = col(0xFFFF9E6E))
    grass(front, col(0xFF6C4A6E), col(0xFF140E22), 380, h * 0.16f)
    val tx = w * 0.68f
    tree(tx, front.y(tx) + 6f * u, h * 0.23f, col(0xFF1C1428), col(0xFF2B1F3A), col(0xFF6E4660), col(0xFF1A1224))
    birds(w * 0.38f, h * 0.44f, 4, withAlpha(col(0xFF2A1A34), 0.8f))
    grain(0.035f)
}

private fun Art.moonlitMeadow() {
    vertical(col(0xFF081130), col(0xFF1B3366), col(0xFF46679A), stops = floatArrayOf(0f, 0.5f, 0.7f), bottom = h * 0.7f)
    starField(700, 0.7f * u, 2f * u, maxY = h * 0.6f, alpha = 0.3f..0.95f)
    val mx = w * 0.7f
    val my = h * 0.2f
    soft(blur = 180f * u, mode = PorterDuff.Mode.SCREEN) { glow(mx, my, 560f * u, col(0xFFBFD4FF), 0.6f) }
    c.drawCircle(mx, my, 72f * u, pen(col(0xFFF3F6FF)))
    c.drawCircle(mx - 18f * u, my + 10f * u, 14f * u, pen(withAlpha(col(0xFFC9D4EC), 0.6f)))
    c.drawCircle(mx + 22f * u, my - 20f * u, 9f * u, pen(withAlpha(col(0xFFC9D4EC), 0.5f)))
    cloud(w * 0.3f, h * 0.36f, w * 0.4f, col(0xFF6E86B8), col(0xFF2A3E6E), col(0xFFA9BCE4))
    cloud(w * 0.82f, h * 0.48f, w * 0.3f, col(0xFF6680B2), col(0xFF26396A), col(0xFF9FB4DE))
    streak(w * 0.5f, h * 0.63f, w * 0.5f, withAlpha(col(0xFF5C79A8), 0.8f))
    hill(h * 0.69f, h * 0.02f, 1.2f, col(0xFF2E4D6A), col(0xFF26425C), rim = col(0xFF7FA0C8))
    hill(h * 0.74f, h * 0.035f, 0.9f, col(0xFF1E3B4E), col(0xFF173041), rim = col(0xFF6D90B8))
    val front = hill(h * 0.82f, h * 0.05f, 0.65f, col(0xFF173244), col(0xFF0B1A26), rim = col(0xFF8EB0D8))
    grass(front, col(0xFF4E7A90), col(0xFF06121A), 420, h * 0.15f)
    val tx = w * 0.3f
    tree(tx, front.y(tx) + 6f * u, h * 0.22f, col(0xFF0C1A24), col(0xFF142A38), col(0xFF4A6E8C), col(0xFF0A141C))
    // Fireflies.
    soft(blur = 14f * u, scale = 0.25f, mode = PorterDuff.Mode.SCREEN) {
        repeat(36) { glow(r(w * 0.12f, w * 0.88f), r(h * 0.74f, h * 0.95f), r(14f, 26f) * u, col(0xFFE8FF8A), 0.9f) }
    }
    grain(0.035f)
}

private fun Art.mistyDawn() {
    vertical(col(0xFFAFBDE6), col(0xFFF0C8D6), col(0xFFFFE2C4), stops = floatArrayOf(0f, 0.45f, 0.62f))
    soft(blur = 200f * u, mode = PorterDuff.Mode.SCREEN) { glow(w * 0.42f, h * 0.5f, 620f * u, col(0xFFFFF0DA), 0.8f) }
    c.drawCircle(w * 0.42f, h * 0.5f, 50f * u, pen(withAlpha(col(0xFFFFF7EC), 0.9f)))
    val layers = 5
    val near = col(0xFF4C4A7A)
    val far = col(0xFFD9C6DE)
    for (i in 0 until layers) {
        val t = i / (layers - 1f)
        val base = h * (0.56f + 0.1f * i)
        val ridge = range(base, h * (0.11f - 0.012f * i), 0.5f + 0.03f * i)
        val color = mix(far, near, t)
        c.drawPath(ridge.path, shaded(linear(0f, ridge.top, 0f, base + h * 0.1f, intArrayOf(color, mix(color, col(0xFFF6E6EE), 0.25f)))))
        // Mist pooling in the valley in front of each range.
        soft(blur = 70f * u, scale = 0.12f) { c.drawRect(-10f, base - h * 0.01f, w + 10f, base + h * 0.04f, pen(withAlpha(col(0xFFFBEFF3), 0.55f - 0.07f * i))) }
    }
    birds(w * 0.6f, h * 0.32f, 5, withAlpha(col(0xFF4A3E66), 0.65f))
    grain(0.035f)
}

private fun Art.seaBreeze() {
    val horizon = h * 0.62f
    vertical(col(0xFF2F7ED3), col(0xFF8FC6F0), col(0xFFE5F2FA), stops = floatArrayOf(0f, 0.6f, 1f), bottom = horizon)
    // A tall summer thunderhead built from stacked clouds.
    cloud(w * 0.6f, horizon - h * 0.02f, w * 0.7f, col(0xFFFFFFFF), col(0xFFB0C4DE), col(0xFFFFFFFF))
    cloud(w * 0.62f, horizon - h * 0.12f, w * 0.52f, col(0xFFFFFFFF), col(0xFFBACCE4), col(0xFFFFFFFF))
    cloud(w * 0.6f, horizon - h * 0.22f, w * 0.38f, col(0xFFFFFFFF), col(0xFFC3D4EA), col(0xFFFFFFFF))
    cloud(w * 0.58f, horizon - h * 0.31f, w * 0.24f, col(0xFFFFFFFF), col(0xFFCCDBEE), col(0xFFFFFFFF))
    cloud(w * 0.2f, h * 0.16f, w * 0.2f, col(0xFFFFFFFF), col(0xFFBCD0EA))
    // Sea.
    c.drawRect(-2f, horizon, w + 2f, h + 2f, shaded(linear(0f, horizon, 0f, h, intArrayOf(col(0xFF3A8CC4), col(0xFF1C5F93), col(0xFF0F3F6C)))))
    c.drawLine(-2f, horizon, w + 2f, horizon, line(withAlpha(col(0xFFE8F4FB), 0.7f), 2.5f * u))
    repeat(260) {
        val y = horizon + (h - horizon) * r(0f, 1f).let { it * it }
        val t = (y - horizon) / (h - horizon)
        val x = r(0f, w)
        val len = (10f + 70f * t) * u * r(0.5f, 1.4f)
        c.drawLine(x, y, x + len, y, line(withAlpha(col(0xFFDDF0FB), r(0.18f, 0.5f) * (1f - t * 0.5f)), (1.5f + 2.5f * t) * u))
    }
    // A grassy headland on the left with a lone tree.
    val cliff = Path().apply {
        moveTo(-2f, h + 2f)
        lineTo(-2f, h * 0.66f)
        cubicTo(w * 0.18f, h * 0.64f, w * 0.34f, h * 0.68f, w * 0.42f, h * 0.76f)
        cubicTo(w * 0.47f, h * 0.81f, w * 0.44f, h * 0.9f, w * 0.52f, h + 2f)
        close()
    }
    c.drawPath(cliff, shaded(linear(0f, h * 0.65f, 0f, h, intArrayOf(col(0xFF7DBB52), col(0xFF3F7A33), col(0xFF2B5527)))))
    c.drawPath(cliff, line(withAlpha(col(0xFFD6F09A), 0.5f), 3f * u))
    val ridge = Ridge(cliff, floatArrayOf(-2f, w * 0.2f, w * 0.34f), floatArrayOf(h * 0.66f, h * 0.655f, h * 0.68f))
    grass(ridge, col(0xFFD0EE90), col(0xFF2E6526), 200, h * 0.1f, xMax = w * 0.34f)
    val tx = w * 0.22f
    tree(tx, h * 0.672f, h * 0.2f, col(0xFF2B6230), col(0xFF4A8C40), col(0xFF9CCF6A), col(0xFF4A3A2E))
    birds(w * 0.36f, h * 0.38f, 3, withAlpha(col(0xFF35506E), 0.7f))
    grain(0.03f)
}

internal val skiesArt: List<ArtDesign> = listOf(
    ArtDesign("summer_hill", "Summer hill", Category.Skies, 301) { summerHill() },
    ArtDesign("golden_hour", "Golden hour", Category.Skies, 307) { goldenHour() },
    ArtDesign("moonlit_meadow", "Moonlit meadow", Category.Skies, 311) { moonlitMeadow() },
    ArtDesign("misty_dawn", "Misty dawn", Category.Skies, 313) { mistyDawn() },
    ArtDesign("sea_breeze", "Sea breeze", Category.Skies, 317) { seaBreeze() },
)
