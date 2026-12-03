package app.kite.launcher.ui.wallpaper

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// Hacker: glyph rain, terminals, circuits.

private const val GLYPHS = "ｦｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓﾔﾕﾖﾗﾘﾙﾚﾛﾜﾝ0123456789:.=*+<>"

private fun Art.rainColumns(size: Float, brightness: Float, head: Int, trail: Int, density: Float, glowHeads: Boolean) {
    val paint = text(trail, size).apply { textAlign = Paint.Align.CENTER }
    val colW = size * 1.05f
    val cols = (w / colW).toInt() + 1
    val rows = (h / size).toInt() + 2
    for (col in 0 until cols) {
        val x = col * colW + colW / 2f
        val streams = if (chance(density)) ri(1, 2) else 0
        repeat(streams) {
            val headRow = ri(4, (rows * 1.15f).toInt())
            val length = ri(8, 30)
            for (j in 0 until length) {
                val row = headRow - j
                if (row < 0 || row > rows) continue
                val y = row * size
                val fade = (1f - j / length.toFloat()).pow(1.6f)
                val g = rnd.nextInt(GLYPHS.length)
                if (j == 0) {
                    if (glowHeads) glow(x, y - size * 0.35f, size * 1.6f, trail, 0.45f * brightness)
                    paint.color = withAlpha(head, brightness)
                } else {
                    paint.color = withAlpha(mix(trail, head, if (j < 3) 0.35f else 0f), fade * brightness * r(0.7f, 1f))
                }
                c.drawText(GLYPHS, g, g + 1, x, y, paint)
            }
        }
    }
}

private fun Art.glyphRain(bg: Int, head: Int, trail: Int, depth: Boolean) {
    vertical(mix(bg, trail, 0.05f), bg)
    if (depth) {
        soft(blur = 4f * u, scale = 0.35f) { rainColumns(20f * u, 0.32f, head, trail, 0.75f, false) }
        rainColumns(30f * u, 0.6f, head, trail, 0.45f, false)
        rainColumns(46f * u, 1f, head, trail, 0.3f, true)
    } else {
        rainColumns(34f * u, 0.95f, head, trail, 0.72f, true)
    }
    soft(blur = 260f * u, mode = PorterDuff.Mode.SCREEN) { glow(cx, h * 0.45f, 700f * u, trail, 0.18f) }
    vignette(0.6f)
    grain(0.03f)
}

private fun Art.terminalLine(): String {
    fun hex(n: Int) = buildString { repeat(n) { append("0123456789abcdef"[rnd.nextInt(16)]) } }
    fun num(a: Int, b: Int) = ri(a, b).toString()
    val names = listOf("kited", "relay", "sync", "indexer", "cron", "netd", "vault", "proxy", "watcher")
    return when (rnd.nextInt(11)) {
        0 -> "$ ssh ops@10.0.${num(0, 255)}.${num(2, 254)}"
        1 -> "[  OK  ] Started ${pick(names)}.service"
        2 -> "0x${hex(8)}  ${hex(2)} ${hex(2)} ${hex(2)} ${hex(2)} ${hex(2)} ${hex(2)} ${hex(2)} ${hex(2)}"
        3 -> "> handshake ${hex(4)}:${hex(4)} ... ok"
        4 -> "$ ./scan --deep --port ${num(20, 9000)}"
        5 -> "  ${num(100, 9999).padStart(5)}  ${num(0, 99)}.${num(0, 9)}%  /usr/bin/${pick(names)}"
        6 -> "> decrypting block ${num(1, 64)}/64 [${"#".repeat(ri(4, 18)).padEnd(18, '.')}]"
        7 -> "$ cat /var/log/${pick(names)}.log | tail"
        8 -> "  checksum ${hex(16)}"
        9 -> "[ warn ] retrying route ${num(1, 9)} in ${num(1, 30)}s"
        else -> "$ git pull --rebase origin main"
    }
}

private fun Art.terminal(bg: Int, ink: Int) {
    vertical(mix(bg, ink, 0.08f), bg)
    soft(blur = 260f * u, mode = PorterDuff.Mode.SCREEN) { glow(cx, h * 0.42f, 820f * u, ink, 0.22f) }
    val size = 25f * u
    val lineH = size * 1.55f
    val left = w * 0.16f
    val paint = text(ink, size)
    val glowLayer = mutableListOf<Triple<String, Float, Int>>()
    var y = h * 0.13f
    while (y < h * 0.86f) {
        val gap = chance(0.12f)
        if (!gap) {
            val line = terminalLine()
            val color = withAlpha(ink, r(0.55f, 0.95f))
            glowLayer += Triple(line, y, color)
        }
        y += lineH
    }
    soft(blur = 6f * u, scale = 0.35f, mode = PorterDuff.Mode.SCREEN) {
        val p = text(ink, size)
        for ((line, ly, color) in glowLayer) { p.color = color; c.drawText(line, left, ly, p) }
    }
    for ((line, ly, color) in glowLayer) { paint.color = color; c.drawText(line, left, ly, paint) }
    // Prompt and cursor.
    val promptY = y + lineH * 0.2f
    paint.color = ink
    c.drawText("$ ", left, promptY, paint)
    val cw = paint.measureText("$ ")
    c.drawRect(left + cw, promptY - size * 0.8f, left + cw + size * 0.6f, promptY + size * 0.18f, pen(ink))
    scanlines(0.2f)
    vignette(0.65f)
    grain(0.035f)
}

private fun Art.circuit(bg: Int, trace: Int, hot: Int) {
    vertical(mix(bg, trace, 0.06f), bg)
    val g = 34f * u
    val cols = (w / g).toInt()
    val rows = (h / g).toInt()
    val used = BooleanArray(cols * rows)
    val dirs = listOf(1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1)
    val traces = mutableListOf<List<Pair<Int, Int>>>()
    repeat(170) {
        var x = ri(0, cols - 1)
        var y = ri(0, rows - 1)
        if (used[y * cols + x]) return@repeat
        var d = rnd.nextInt(4) * 2
        val pts = mutableListOf(x to y)
        used[y * cols + x] = true
        val len = ri(4, 22)
        for (s in 0 until len) {
            if (chance(0.22f)) d = (d + if (chance(0.5f)) 1 else 7) % 8
            val nx = x + dirs[d].first
            val ny = y + dirs[d].second
            if (nx !in 0 until cols || ny !in 0 until rows || used[ny * cols + nx]) break
            x = nx; y = ny
            used[y * cols + x] = true
            pts += x to y
        }
        if (pts.size >= 3) traces += pts
    }
    fun pathOf(pts: List<Pair<Int, Int>>) = Path().apply {
        moveTo(pts[0].first * g + g / 2, pts[0].second * g + g / 2)
        for (p in pts.drop(1)) lineTo(p.first * g + g / 2, p.second * g + g / 2)
    }
    val hotOnes = traces.filterIndexed { i, _ -> i % 9 == 0 }
    soft(blur = 18f * u, scale = 0.25f, mode = PorterDuff.Mode.SCREEN) {
        for (t in hotOnes) c.drawPath(pathOf(t), line(withAlpha(hot, 0.9f), 9f * u))
    }
    for (t in traces) {
        val isHot = t in hotOnes
        val color = if (isHot) hot else withAlpha(trace, r(0.4f, 0.85f))
        c.drawPath(pathOf(t), line(color, if (isHot) 3.4f * u else 2.6f * u))
        val (sx, sy) = t.first()
        val (ex, ey) = t.last()
        c.drawCircle(sx * g + g / 2, sy * g + g / 2, 5f * u, pen(color))
        c.drawCircle(ex * g + g / 2, ey * g + g / 2, 7f * u, line(color, 2.4f * u))
    }
    // A couple of chips.
    repeat(3) {
        val cw = r(150f, 260f) * u
        val ch = cw * r(0.6f, 1f)
        val x = r(w * 0.18f, w * 0.82f - cw)
        val y = r(h * 0.1f, h * 0.88f - ch)
        val pins = (cw / (18f * u)).toInt()
        for (i in 1 until pins) {
            val px0 = x + i * cw / pins
            c.drawLine(px0, y - 16f * u, px0, y, line(withAlpha(trace, 0.8f), 3f * u))
            c.drawLine(px0, y + ch, px0, y + ch + 16f * u, line(withAlpha(trace, 0.8f), 3f * u))
        }
        c.drawRoundRect(x, y, x + cw, y + ch, 10f * u, 10f * u, pen(mix(bg, Color.BLACK, 0.35f)))
        c.drawRoundRect(x, y, x + cw, y + ch, 10f * u, 10f * u, line(withAlpha(trace, 0.7f), 2.4f * u))
        c.drawCircle(x + 18f * u, y + 18f * u, 5f * u, line(withAlpha(trace, 0.6f), 2f * u))
    }
    vignette(0.6f)
    grain(0.035f)
}

private fun Art.hexLattice(bg: Int, edge: Int, lit: List<Int>) {
    vertical(mix(bg, edge, 0.06f), bg)
    val s = 52f * u
    val hw = sqrt(3f) * s
    fun hex(x: Float, y: Float, radius: Float) = Path().apply {
        for (k in 0..5) {
            val a = TAU / 6f * k + TAU / 12f
            val px0 = x + cos(a) * radius
            val py0 = y + sin(a) * radius
            if (k == 0) moveTo(px0, py0) else lineTo(px0, py0)
        }
        close()
    }
    val cells = mutableListOf<Triple<Float, Float, Int?>>()
    var row = 0
    var y = -s
    while (y < h + s) {
        var x = if (row % 2 == 0) 0f else hw / 2f
        while (x < w + hw) {
            cells += Triple(x, y, if (chance(0.07f)) pick(lit) else null)
            x += hw
        }
        y += s * 1.5f
        row++
    }
    soft(blur = 40f * u, scale = 0.18f, mode = PorterDuff.Mode.SCREEN) {
        for ((x, yy, color) in cells) if (color != null) c.drawPath(hex(x, yy, s * 0.9f), pen(withAlpha(color, 0.85f)))
    }
    val edgePaint = line(withAlpha(edge, 0.32f), 1.8f * u)
    for ((x, yy, color) in cells) {
        val p = hex(x, yy, s * 0.92f)
        if (color != null) c.drawPath(p, pen(withAlpha(color, r(0.3f, 0.75f))))
        c.drawPath(p, edgePaint)
    }
    vignette(0.7f)
    grain(0.035f)
}

internal val hackerArt: List<ArtDesign> = listOf(
    ArtDesign("glyph_rain", "Glyph rain", Category.Hacker, 201) {
        glyphRain(col(0xFF010603), col(0xFFD9FFE0), col(0xFF22E07A), depth = false)
    },
    ArtDesign("deep_rain", "Deep rain", Category.Hacker, 211) {
        glyphRain(col(0xFF01070B), col(0xFFE4FDFF), col(0xFF26C6DA), depth = true)
    },
    ArtDesign("amber_term", "Amber terminal", Category.Hacker, 223) {
        terminal(col(0xFF0E0904), col(0xFFFFB238))
    },
    ArtDesign("circuit", "Circuit", Category.Hacker, 227) {
        circuit(col(0xFF03100A), col(0xFF2FAF6A), col(0xFFB6FF6A))
    },
    ArtDesign("hex_lattice", "Lattice", Category.Hacker, 233) {
        hexLattice(col(0xFF050B0B), col(0xFF3FD6B0), listOf(col(0xFF2BD4A4), col(0xFF1FA2C9), col(0xFFE7FF8C)))
    },
)
