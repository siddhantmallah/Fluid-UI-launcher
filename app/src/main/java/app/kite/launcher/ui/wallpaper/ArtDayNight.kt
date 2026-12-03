package app.kite.launcher.ui.wallpaper

import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import kotlin.random.Random

// Auto day & night: every design is painted twice from the same seed — once in daylight, once at night — so the
// shapes line up exactly and only the light changes when the phone switches between light and dark mode.
//
// Rule for these painters: anything that differs between day and night draws its randomness from [extra]
// (its own generator), never from Art.rnd, so both versions consume Art.rnd identically.

/** A design with a day and a night version. */
internal class ArtPair(val id: String, val name: String, val day: ArtDesign, val night: ArtDesign) {
    fun variant(night: Boolean) = if (night) this.night else day
}

private fun pair(id: String, name: String, seed: Int, usesYou: Boolean = false, paint: Art.(night: Boolean) -> Unit) = ArtPair(
    id, name,
    ArtDesign("dn_${id}_day", "$name · Day", Category.DayNight, seed, usesYou) { paint(false) },
    ArtDesign("dn_${id}_night", "$name · Night", Category.DayNight, seed, usesYou) { paint(true) },
)

/** Night-only stars from their own generator. */
private fun Art.nightStars(extra: Random, count: Int, maxY: Float) {
    val tints = listOf(0xFFFFFFFF.toInt(), col(0xFFD6E4FF), col(0xFFFFEBD2))
    repeat(count) {
        val x = extra.nextFloat() * w
        val y = extra.nextFloat() * maxY
        val f = extra.nextFloat()
        val rr = (1.2f + 3.2f * f * f * f) * u
        c.drawCircle(x, y, rr, pen(withAlpha(tints[extra.nextInt(tints.size)], 0.35f + 0.6f * extra.nextFloat())))
    }
}

/** The sun by day, a soft full moon by night, at the same spot. */
private fun Art.sunOrMoon(night: Boolean, x: Float, y: Float, radius: Float, sun: Int = col(0xFFFFFBEF), halo: Int = col(0xFFFFF0C8)) {
    if (night) {
        glow(x, y, radius * 5.5f, col(0xFFB9C6FF), 0.32f)
        c.drawCircle(x, y, radius * 0.86f, pen(col(0xFFF4F1E4)))
        // A few faint "seas".
        c.drawCircle(x - radius * 0.28f, y - radius * 0.18f, radius * 0.22f, pen(withAlpha(col(0xFFCFCAB8), 0.55f)))
        c.drawCircle(x + radius * 0.22f, y + radius * 0.2f, radius * 0.16f, pen(withAlpha(col(0xFFCFCAB8), 0.45f)))
        c.drawCircle(x + radius * 0.3f, y - radius * 0.3f, radius * 0.1f, pen(withAlpha(col(0xFFCFCAB8), 0.4f)))
    } else {
        glow(x, y, radius * 6f, halo, 0.85f)
        c.drawCircle(x, y, radius, pen(sun))
    }
}

/** Puffy clouds placed with Art.rnd (same in both versions), painted bright by day and dim by night. */
private fun Art.puffs(night: Boolean, count: Int, top: Float, bottom: Float) {
    repeat(count) {
        val x = r(0f, w)
        val y = r(top, bottom)
        val width = r(220f, 420f) * u
        val color = if (night) withAlpha(col(0xFF2C3566), 0.55f) else withAlpha(0xFFFFFFFF.toInt(), 0.9f)
        val p = Path()
        val n = ri(4, 6)
        for (i in 0 until n) {
            val t = i / (n - 1f)
            val pr = width * r(0.12f, 0.2f) * (1f - kotlin.math.abs(t - 0.5f))
            p.addCircle(x - width / 2f + t * width, y - pr * 0.4f, pr.coerceAtLeast(10f * u), Path.Direction.CW)
        }
        c.save()
        c.clipRect(x - width, y - width, x + width, y)
        c.drawPath(p, pen(color))
        c.restore()
    }
}

private fun Art.dnHills(night: Boolean) {
    val extra = Random(911)
    if (night) vertical(col(0xFF050916), col(0xFF101A3C), col(0xFF2B2F5E), stops = floatArrayOf(0f, 0.55f, 1f), bottom = h * 0.66f)
    else vertical(col(0xFF7DB8EE), col(0xFFBFDDF5), col(0xFFFCEBD0), stops = floatArrayOf(0f, 0.55f, 1f), bottom = h * 0.66f)
    if (night) nightStars(extra, 260, h * 0.6f)
    sunOrMoon(night, w * 0.68f, h * 0.2f, 66f * u)
    puffs(night, 4, h * 0.18f, h * 0.42f)
    val day = listOf(col(0xFFB4D6A4), col(0xFF86BE7C), col(0xFF56A060), col(0xFF2F7A47))
    val dark = listOf(col(0xFF27355A), col(0xFF1C2A4A), col(0xFF142039), col(0xFF0B1528))
    for (i in 0 until 4) {
        val ridge = ridge(h * (0.5f + 0.1f * i), h * r(0.03f, 0.06f), r(0.5f, 1.1f), detail = 0.2f)
        val top = (if (night) dark else day)[i]
        val bottom = mix(top, 0xFF000000.toInt(), if (night) 0.25f else 0.15f)
        c.drawPath(ridge.path, shaded(linear(0f, ridge.top, 0f, ridge.top + h * 0.3f, intArrayOf(top, bottom))))
        // Rim light: warm by day, cool moonlight by night.
        c.drawPath(ridge.path, line(withAlpha(if (night) col(0xFF8FA2FF) else col(0xFFFFF3D2), if (night) 0.18f else 0.4f), 3f * u))
    }
    if (night) vignette(0.35f)
    grain(0.045f)
}

private fun Art.dnDunes(night: Boolean) {
    val extra = Random(923)
    if (night) vertical(col(0xFF0B0B24), col(0xFF231C4A), col(0xFF4A2E5C), stops = floatArrayOf(0f, 0.6f, 1f), bottom = h * 0.55f)
    else vertical(col(0xFFF8E9D6), col(0xFFF2CFAE), bottom = h * 0.55f)
    if (night) nightStars(extra, 220, h * 0.5f)
    sunOrMoon(night, w * 0.64f, h * 0.2f, 70f * u, sun = col(0xFFFFF6EA), halo = col(0xFFFFE2BF))
    val day = listOf(col(0xFFE7B58A), col(0xFFD99A6C), col(0xFFC57F54), col(0xFFA9623E), col(0xFF83472D))
    val dark = listOf(col(0xFF3F3260), col(0xFF332852), col(0xFF281F44), col(0xFF1D1735), col(0xFF130F26))
    for (i in day.indices) {
        val ridge = ridge(h * (0.42f + 0.13f * i), h * r(0.04f, 0.07f), r(0.35f, 0.7f), detail = 0.15f)
        val color = (if (night) dark else day)[i]
        c.drawPath(ridge.path, shaded(linear(0f, ridge.top, w, ridge.top + h * 0.2f, intArrayOf(mix(color, 0xFFFFFFFF.toInt(), if (night) 0.06f else 0.12f), mix(color, 0xFF000000.toInt(), 0.12f)))))
        c.drawPath(ridge.path, line(withAlpha(if (night) col(0xFFB4B8FF) else 0xFFFFFFFF.toInt(), if (night) 0.14f else 0.25f), 2.5f * u))
    }
    grain(0.06f)
}

private fun Art.dnLake(night: Boolean) {
    val extra = Random(937)
    val horizon = h * 0.58f
    if (night) vertical(col(0xFF03060F), col(0xFF0D1838), col(0xFF1E2C58), stops = floatArrayOf(0f, 0.6f, 1f), bottom = horizon)
    else vertical(col(0xFF9CC9F0), col(0xFFD8E9F6), col(0xFFF6E6E4), stops = floatArrayOf(0f, 0.6f, 1f), bottom = horizon)
    if (night) nightStars(extra, 240, horizon * 0.9f)
    val mx = w * 0.32f
    val my = h * 0.2f
    sunOrMoon(night, mx, my, 58f * u)
    val far = range(horizon, h * 0.2f, roughness = 0.55f, bottom = horizon + 2f)
    val near = range(horizon, h * 0.11f, roughness = 0.5f, bottom = horizon + 2f)
    val farC = if (night) col(0xFF2A3866) else col(0xFFA6B7D6)
    val nearC = if (night) col(0xFF16213F) else col(0xFF6F86AE)
    c.drawPath(far.path, shaded(linear(0f, far.top, 0f, horizon, intArrayOf(farC, mix(farC, nearC, 0.4f)))))
    // Snow caps catch the light.
    c.save()
    c.clipPath(far.path)
    c.drawRect(-2f, far.top - 2f, w + 2f, far.top + h * 0.045f, pen(withAlpha(if (night) col(0xFFC9D3FF) else 0xFFFFFFFF.toInt(), if (night) 0.28f else 0.75f)))
    c.restore()
    c.drawPath(near.path, pen(nearC))
    // Water: the sky darkened, with the mountains mirrored and softened.
    val water = if (night) intArrayOf(col(0xFF101C3E), col(0xFF050A18)) else intArrayOf(col(0xFF8FB4DA), col(0xFF4E78A8))
    c.drawRect(-2f, horizon, w + 2f, h + 2f, shaded(linear(0f, horizon, 0f, h, water)))
    c.save()
    c.translate(0f, horizon * 2f)
    c.scale(1f, -1f)
    c.drawPath(far.path, pen(withAlpha(farC, 0.42f)))
    c.drawPath(near.path, pen(withAlpha(nearC, 0.5f)))
    c.restore()
    // The light's path on the water.
    soft(blur = 18f * u, scale = 0.15f, alpha = if (night) 0.7f else 0.55f, mode = PorterDuff.Mode.SCREEN) {
        var y = horizon + 10f * u
        var k = 0
        while (y < h) {
            val half = (40f + (y - horizon) * 0.18f) * u
            c.drawRect(mx - half, y, mx + half, y + 6f * u, pen(withAlpha(if (night) col(0xFFE8ECFF) else col(0xFFFFF6DF), 0.75f - 0.04f * (k % 9))))
            y += 26f * u
            k++
        }
    }
    grain(0.045f)
}

private fun Art.dnWaves(night: Boolean) {
    val base = you.primary
    val second = you.tertiary
    if (night) vertical(tone(base, 0.08f), tone(second, 0.14f)) else vertical(tone(base, 0.94f), tone(second, 0.86f))
    soft(blur = 220f * u) { glow(w * r(0.55f, 0.78f), h * 0.16f, 620f * u, tone(second, if (night) 0.4f else 0.88f, 0.7f), if (night) 0.6f else 0.9f) }
    for (i in 0 until 5) {
        val ridge = ridge(h * (0.4f + 0.125f * i), h * r(0.022f, 0.045f), r(0.55f, 1.25f), detail = 0.22f)
        shadow(ridge.path, blur = 34f * u, dy = -8f * u, alpha = if (night) 0.35f else 0.2f, color = tone(base, 0.06f))
        val hue = if (i % 2 == 0) base else second
        val top = if (night) tone(hue, 0.16f + 0.05f * i) else tone(hue, 0.82f - 0.1f * i)
        val bottom = if (night) tone(hue, 0.1f + 0.04f * i) else tone(hue, 0.72f - 0.1f * i)
        c.drawPath(ridge.path, shaded(linear(0f, ridge.top, 0f, ridge.top + h * 0.25f, intArrayOf(top, bottom))))
    }
    grain(0.035f)
}

private fun Art.dnGlow(night: Boolean) {
    val dayColors = listOf(col(0xFFF7A8C4), col(0xFF9DB8F5), col(0xFFFFD0A6), col(0xFFC3A6F0), col(0xFFFFF1E0))
    val nightColors = listOf(col(0xFF6A1B4D), col(0xFF1B3A8A), col(0xFF7A3B12), col(0xFF4A2380), col(0xFF0F5E66))
    val colors = if (night) nightColors else dayColors
    fill(if (night) col(0xFF06060C) else col(0xFFF3E9F2))
    soft(blur = 260f * u, scale = 0.06f, alpha = if (night) 0.9f else 1f) {
        val spots = listOf(0.2f to 0.15f, 0.85f to 0.3f, 0.3f to 0.6f, 0.75f to 0.85f, 0.5f to 0.45f)
        spots.forEachIndexed { i, (x, y) ->
            c.drawCircle(w * x + r(-60f, 60f) * u, h * y + r(-60f, 60f) * u, r(300f, 460f) * u, pen(colors[i % colors.size]))
        }
    }
    soft(blur = 120f * u, scale = 0.1f, alpha = if (night) 0.45f else 0.6f, mode = PorterDuff.Mode.SCREEN) {
        glow(w * r(0.3f, 0.7f), h * r(0.2f, 0.4f), 360f * u, colors.last(), 0.7f)
    }
    grain(0.065f)
}

private fun Art.dnSkyline(night: Boolean) {
    val extra = Random(953)
    val ground = h * 0.8f
    if (night) vertical(col(0xFF040714), col(0xFF121A3A), col(0xFF3A2A55), stops = floatArrayOf(0f, 0.65f, 1f), bottom = ground)
    else vertical(col(0xFF9FC8EC), col(0xFFE4EEF6), col(0xFFFFE2CC), stops = floatArrayOf(0f, 0.65f, 1f), bottom = ground)
    if (night) nightStars(extra, 160, h * 0.45f)
    sunOrMoon(night, w * 0.72f, h * 0.18f, 54f * u)
    // Two rows of towers: far (paler) and near.
    for (row in 0..1) {
        var x = -0.03f * w
        val minH = if (row == 0) 0.22f else 0.12f
        val maxH = if (row == 0) 0.44f else 0.3f
        val farDay = if (row == 0) col(0xFFB7C6DA) else col(0xFF7F93B2)
        val farNight = if (row == 0) col(0xFF1A2347) else col(0xFF0E152E)
        val body = if (night) farNight else farDay
        while (x < w * 1.03f) {
            val bw = r(70f, 150f) * u
            val bh = h * r(minH, maxH)
            val top = ground - bh
            c.drawRect(x, top, x + bw - 6f * u, ground + 2f, pen(body))
            if (chance(0.3f)) c.drawRect(x + bw * 0.4f, top - 40f * u, x + bw * 0.45f, top, pen(body)) // an antenna
            // Windows on a grid; by night some are lit.
            val cell = 22f * u
            var wy = top + cell
            while (wy < ground - cell) {
                var wx = x + cell * 0.6f
                while (wx < x + bw - cell) {
                    val litColor = if (night) {
                        if (extra.nextFloat() < 0.32f) withAlpha(if (extra.nextFloat() < 0.8f) col(0xFFFFD98A) else col(0xFFBFE3FF), if (row == 0) 0.55f else 0.85f) else null
                    } else withAlpha(0xFFFFFFFF.toInt(), if (row == 0) 0.18f else 0.22f)
                    if (litColor != null) c.drawRect(wx, wy, wx + cell * 0.45f, wy + cell * 0.55f, pen(litColor))
                    wx += cell
                }
                wy += cell * 1.25f
            }
            x += bw
        }
    }
    c.drawRect(-2f, ground, w + 2f, h + 2f, pen(if (night) col(0xFF070B18) else col(0xFF5E6F8C)))
    if (night) {
        soft(blur = 80f * u, scale = 0.1f, alpha = 0.5f, mode = PorterDuff.Mode.SCREEN) {
            c.drawRect(RectF(-2f, ground - h * 0.06f, w + 2f, ground + h * 0.02f), pen(col(0xFF5A3D8A)))
        }
    }
    grain(0.05f)
}

internal val dayNightPairs: List<ArtPair> by lazy {
    listOf(
        pair("waves", "Tonal waves", 1101, usesYou = true) { dnWaves(it) },
        pair("hills", "Rolling hills", 1103) { dnHills(it) },
        pair("lake", "Mountain lake", 1109) { dnLake(it) },
        pair("dunes", "Dunes", 1117) { dnDunes(it) },
        pair("glow", "Glow", 1123) { dnGlow(it) },
        pair("skyline", "Skyline", 1129) { dnSkyline(it) },
    )
}
