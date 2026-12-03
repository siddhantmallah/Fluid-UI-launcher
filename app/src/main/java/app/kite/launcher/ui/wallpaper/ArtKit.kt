package app.kite.launcher.ui.wallpaper

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Material You colours that the "You" designs are tinted with. */
internal data class YouColors(val primary: Int, val secondary: Int, val tertiary: Int) {
    val key: String get() = Integer.toHexString(primary * 961 + secondary * 31 + tertiary)
}

internal const val TAU = (2 * PI).toFloat()

/** A colour from a 0xAARRGGBB literal. */
internal fun col(argb: Long): Int = argb.toInt()

internal fun mix(a: Int, b: Int, t: Float): Int = ColorUtils.blendARGB(a, b, t.coerceIn(0f, 1f))

internal fun withAlpha(color: Int, alpha: Float): Int =
    ColorUtils.setAlphaComponent(color, (alpha.coerceIn(0f, 1f) * 255).roundToInt())

/** The same hue at another lightness (0–1), with saturation kept in a calm range unless given. */
internal fun tone(base: Int, lightness: Float, saturation: Float? = null): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(base, hsl)
    hsl[1] = saturation ?: hsl[1].coerceIn(0.16f, 0.62f)
    hsl[2] = lightness.coerceIn(0f, 1f)
    return ColorUtils.HSLToColor(hsl)
}

/** A ridge line (hills, waves, dunes): a filled shape from a wavy top edge down past the bottom. */
internal class Ridge(val path: Path, private val xs: FloatArray, private val ys: FloatArray) {
    fun y(x: Float): Float {
        if (x <= xs.first()) return ys.first()
        for (i in 1 until xs.size) if (x <= xs[i]) {
            val t = (x - xs[i - 1]) / (xs[i] - xs[i - 1])
            return ys[i - 1] + (ys[i] - ys[i - 1]) * t
        }
        return ys.last()
    }
    val top: Float get() = ys.min()
}

/**
 * A drawing context for one wallpaper. Everything is drawn in "art units" — the full wallpaper's pixels —
 * whatever the size of the bitmap underneath, so a thumbnail and the real thing come out identical.
 * [px] is how many bitmap pixels one art unit covers; [rnd] is seeded, so every render is the same.
 */
internal class Art(
    val c: Canvas,
    val w: Float,
    val h: Float,
    val rnd: Random,
    val px: Float,
    val you: YouColors,
) {
    /** A size unit: a thousandth of the short side. */
    val u = min(w, h) / 1000f
    val cx = w / 2f

    fun r(a: Float, b: Float) = a + rnd.nextFloat() * (b - a)
    fun ri(a: Int, b: Int) = rnd.nextInt(a, b + 1)
    fun chance(p: Float) = rnd.nextFloat() < p
    fun <T> pick(list: List<T>): T = list[rnd.nextInt(list.size)]

    /** A normally distributed number (mean 0, deviation 1). */
    fun gauss(): Float {
        val a = rnd.nextFloat().coerceAtLeast(1e-6f)
        val b = rnd.nextFloat()
        return sqrt(-2f * ln(a)) * cos(TAU * b)
    }

    fun pen(color: Int = Color.BLACK) =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.color = color }

    fun line(color: Int, width: Float) = pen(color).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun text(color: Int, size: Float, mono: Boolean = true) = pen(color).apply {
        typeface = if (mono) Typeface.MONOSPACE else Typeface.DEFAULT
        textSize = size
        isSubpixelText = true
        textAlign = Paint.Align.LEFT
    }

    fun fill(color: Int) = c.drawColor(color)

    fun shaded(shader: Shader) = pen().apply { this.shader = shader }

    fun linear(x0: Float, y0: Float, x1: Float, y1: Float, colors: IntArray, stops: FloatArray? = null) =
        LinearGradient(x0, y0, x1, y1, colors, stops, Shader.TileMode.CLAMP)

    /** Fills everything with a top-to-bottom gradient. */
    fun vertical(vararg colors: Int, stops: FloatArray? = null, top: Float = 0f, bottom: Float = h) {
        c.drawRect(-2f, -2f, w + 2f, h + 2f, shaded(linear(0f, top, 0f, bottom, colors, stops)))
    }

    /** Fills everything with a gradient between two points. */
    fun diagonal(x0: Float, y0: Float, x1: Float, y1: Float, vararg colors: Int) {
        c.drawRect(-2f, -2f, w + 2f, h + 2f, shaded(linear(x0, y0, x1, y1, colors)))
    }

    /** A soft round light that fades to nothing at [radius]. */
    fun glow(x: Float, y: Float, radius: Float, color: Int, alpha: Float = 1f) {
        if (radius <= 0f) return
        val g = RadialGradient(
            x, y, radius,
            intArrayOf(withAlpha(color, alpha), withAlpha(color, alpha * 0.42f), withAlpha(color, alpha * 0.1f), withAlpha(color, 0f)),
            floatArrayOf(0f, 0.3f, 0.65f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawCircle(x, y, radius, shaded(g))
    }

    /** Darkens the edges a little, like a lens. */
    fun vignette(strength: Float = 0.45f, color: Int = Color.BLACK) {
        val radius = hypot(w / 1.3f, h) * 0.62f
        val g = RadialGradient(
            cx, h * 0.5f, radius,
            intArrayOf(withAlpha(color, 0f), withAlpha(color, 0f), withAlpha(color, strength)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawRect(-2f, -2f, w + 2f, h + 2f, shaded(g))
    }

    /**
     * Draws [block] into a small layer, blurs it and lays it back scaled up — big, smooth soft light for
     * almost nothing. [blur] is in art units. [mode] blends the layer (SCREEN for light, null for normal).
     */
    fun soft(blur: Float, scale: Float = 0.1f, alpha: Float = 1f, mode: PorterDuff.Mode? = null, block: Art.() -> Unit) {
        val bw = (w * px * scale).roundToInt().coerceIn(8, 1400)
        val bh = (h * px * scale).roundToInt().coerceIn(8, 2600)
        val layer = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val sx = bw / w
        val canvas = Canvas(layer).apply { scale(sx, bh / h) }
        Art(canvas, w, h, rnd, sx, you).block()
        val radius = (blur * sx).roundToInt()
        if (radius >= 1) boxBlur(layer, radius)
        val p = pen().apply {
            this.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
            if (mode != null) xfermode = PorterDuffXfermode(mode)
        }
        c.drawBitmap(layer, null, RectF(0f, 0f, w, h), p)
        layer.recycle()
    }

    /** Film grain at the bitmap's own pixel size. */
    fun grain(amount: Float = 0.05f) {
        val shader = BitmapShader(noiseTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setScale(1f / px, 1f / px) })
        }
        val p = Paint().apply { this.shader = shader; alpha = (amount * 255).roundToInt().coerceIn(0, 255) }
        c.drawRect(-2f, -2f, w + 2f, h + 2f, p)
    }

    /** CRT-style scan lines, every few bitmap pixels. */
    fun scanlines(amount: Float = 0.22f) {
        val shader = BitmapShader(scanTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setScale(1f / px, 1f / px) })
        }
        val p = Paint().apply { this.shader = shader; alpha = (amount * 255).roundToInt().coerceIn(0, 255) }
        c.drawRect(-2f, -2f, w + 2f, h + 2f, p)
    }

    /** An organic closed shape around (x, y). */
    fun blob(x: Float, y: Float, radius: Float, wobble: Float = 0.22f, points: Int = 7): Path {
        val start = r(0f, TAU)
        val step = TAU / points
        val pts = List(points) { i ->
            val a = start + i * step + r(-0.18f, 0.18f) * step
            val rr = radius * (1f + r(-wobble, wobble))
            PointF(x + cos(a) * rr, y + sin(a) * rr)
        }
        return smoothPath(pts, closed = true)
    }

    /** A filled band whose top edge is a gentle mix of two waves. */
    fun ridge(base: Float, amp: Float, freq: Float, detail: Float = 0.25f, bottom: Float = h + 4f, steps: Int = 160): Ridge {
        val ph1 = r(0f, TAU)
        val ph2 = r(0f, TAU)
        val xs = FloatArray(steps + 1)
        val ys = FloatArray(steps + 1)
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            xs[i] = -0.03f * w + t * w * 1.06f
            ys[i] = base + amp * (sin(t * freq * TAU + ph1) * (1f - detail) + sin(t * freq * TAU * 2.63f + ph2) * detail)
        }
        return Ridge(ridgePath(xs, ys, bottom), xs, ys)
    }

    /** A jagged mountain range (midpoint displacement). */
    fun range(base: Float, amp: Float, roughness: Float = 0.52f, bottom: Float = h + 4f): Ridge {
        val levels = 8
        val n = 1 shl levels
        val v = FloatArray(n + 1)
        v[0] = r(-1f, 1f)
        v[n] = r(-1f, 1f)
        var step = n
        var scale = 1f
        while (step > 1) {
            val half = step / 2
            var i = half
            while (i < n) {
                v[i] = (v[i - half] + v[i + half]) / 2f + r(-1f, 1f) * scale
                i += step
            }
            step = half
            scale *= roughness
        }
        val lo = v.min()
        val hi = v.max()
        val xs = FloatArray(n + 1) { -0.03f * w + it / n.toFloat() * w * 1.06f }
        val ys = FloatArray(n + 1) { base - amp * ((v[it] - lo) / (hi - lo).coerceAtLeast(1e-3f)) }
        return Ridge(ridgePath(xs, ys, bottom), xs, ys)
    }

    private fun ridgePath(xs: FloatArray, ys: FloatArray, bottom: Float) = Path().apply {
        moveTo(xs.first(), bottom)
        for (i in xs.indices) lineTo(xs[i], ys[i])
        lineTo(xs.last(), bottom)
        close()
    }

    /** A soft drop shadow for [path], drawn under it. */
    fun shadow(path: Path, blur: Float, dx: Float = 0f, dy: Float = 0f, alpha: Float = 0.3f, color: Int = Color.BLACK) {
        soft(blur, scale = 0.14f, alpha = alpha) {
            c.save()
            c.translate(dx, dy)
            c.drawPath(path, pen(color))
            c.restore()
        }
    }

    /**
     * Halftone dots on a grid turned by [angle] degrees; [size] gives each dot's size (0–1) from its position.
     */
    fun halftone(spacing: Float, angle: Float, color: Int, size: (Float, Float) -> Float) {
        val p = pen(color)
        val rad = Math.toRadians(angle.toDouble())
        val ca = cos(rad).toFloat()
        val sa = sin(rad).toFloat()
        val reach = hypot(w, h) / 2f + spacing
        val cy = h / 2f
        var gy = -reach
        while (gy <= reach) {
            var gx = -reach
            while (gx <= reach) {
                val x = cx + gx * ca - gy * sa
                val y = cy + gx * sa + gy * ca
                if (x > -spacing && x < w + spacing && y > -spacing && y < h + spacing) {
                    val v = size(x, y)
                    if (v > 0.04f) c.drawCircle(x, y, spacing * 0.56f * v.coerceAtMost(1.15f), p)
                }
                gx += spacing
            }
            gy += spacing
        }
    }

    /** A star: a bright core and a little light around it; big ones get diffraction spikes. */
    fun star(x: Float, y: Float, radius: Float, color: Int, spikes: Boolean = false) {
        glow(x, y, radius * 5f, color, 0.35f)
        c.drawCircle(x, y, radius, pen(color))
        if (spikes) {
            val len = radius * 16f
            for (k in 0..1) {
                val p = pen().apply {
                    strokeWidth = radius * 0.32f
                    style = Paint.Style.STROKE
                    shader = if (k == 0) linear(x - len, y, x + len, y, intArrayOf(withAlpha(color, 0f), withAlpha(color, 0.75f), withAlpha(color, 0f)))
                    else linear(x, y - len, x, y + len, intArrayOf(withAlpha(color, 0f), withAlpha(color, 0.75f), withAlpha(color, 0f)))
                }
                if (k == 0) c.drawLine(x - len, y, x + len, y, p) else c.drawLine(x, y - len, x, y + len, p)
            }
        }
    }

    /** A scattering of small stars; [where] picks positions (default: anywhere above [maxY]). */
    fun starField(count: Int, minR: Float, maxR: Float, maxY: Float = h, alpha: ClosedFloatingPointRange<Float> = 0.35f..1f) {
        val tints = listOf(Color.WHITE, col(0xFFD6E4FF), col(0xFFFFEBD2), col(0xFFE8F0FF))
        repeat(count) {
            val x = r(0f, w)
            val y = r(0f, maxY)
            val rr = minR + (maxR - minR) * rnd.nextFloat().let { it * it * it }
            c.drawCircle(x, y, rr, pen(withAlpha(pick(tints), r(alpha.start, alpha.endInclusive))))
        }
    }

    /** A point on a cubic Bézier curve. */
    fun bezier(p: List<PointF>, t: Float): PointF {
        val m = 1f - t
        val a = m * m * m
        val b = 3f * m * m * t
        val cc = 3f * m * t * t
        val d = t * t * t
        return PointF(a * p[0].x + b * p[1].x + cc * p[2].x + d * p[3].x, a * p[0].y + b * p[1].y + cc * p[2].y + d * p[3].y)
    }
}

/** A smooth curve through [pts] (Catmull-Rom turned into cubic Béziers). */
internal fun smoothPath(pts: List<PointF>, closed: Boolean): Path {
    val p = Path()
    val n = pts.size
    if (n < 2) return p
    p.moveTo(pts[0].x, pts[0].y)
    val count = if (closed) n else n - 1
    for (i in 0 until count) {
        val p0 = pts[if (closed) (i - 1 + n) % n else max(i - 1, 0)]
        val p1 = pts[i]
        val p2 = pts[(i + 1) % n]
        val p3 = pts[if (closed) (i + 2) % n else min(i + 2, n - 1)]
        p.cubicTo(
            p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f,
            p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f,
            p2.x, p2.y,
        )
    }
    if (closed) p.close()
    return p
}

/** Light and dark specks; drawn faintly over a picture it reads as film grain and hides gradient banding. */
private val noiseTile: Bitmap by lazy {
    val n = 128
    val r = Random(77)
    val pixels = IntArray(n * n) {
        val v = r.nextInt(256)
        if (r.nextBoolean()) Color.argb(v, 255, 255, 255) else Color.argb(v, 0, 0, 0)
    }
    Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888)
}

private val scanTile: Bitmap by lazy {
    val pixels = intArrayOf(0, 0, Color.BLACK, Color.BLACK)
    Bitmap.createBitmap(pixels, 1, 4, Bitmap.Config.ARGB_8888)
}

/** A three-pass box blur (close to a Gaussian), in place, on premultiplied channels. */
internal fun boxBlur(bmp: Bitmap, radius: Int, passes: Int = 3) {
    val w = bmp.width
    val h = bmp.height
    val r = radius.coerceAtMost(min(w, h) / 2).coerceAtLeast(1)
    val px = IntArray(w * h)
    bmp.getPixels(px, 0, w, 0, 0, w, h)
    val a = IntArray(w * h)
    val rr = IntArray(w * h)
    val gg = IntArray(w * h)
    val bb = IntArray(w * h)
    for (i in px.indices) {
        val c = px[i]
        val al = c ushr 24
        a[i] = al
        rr[i] = ((c shr 16) and 0xFF) * al / 255
        gg[i] = ((c shr 8) and 0xFF) * al / 255
        bb[i] = (c and 0xFF) * al / 255
    }
    val tmp = IntArray(w * h)
    repeat(passes) {
        blurChannel(a, tmp, w, h, r)
        blurChannel(rr, tmp, w, h, r)
        blurChannel(gg, tmp, w, h, r)
        blurChannel(bb, tmp, w, h, r)
    }
    for (i in px.indices) {
        val al = a[i].coerceIn(0, 255)
        px[i] = if (al == 0) 0 else Color.argb(
            al,
            (rr[i] * 255 / al).coerceIn(0, 255),
            (gg[i] * 255 / al).coerceIn(0, 255),
            (bb[i] * 255 / al).coerceIn(0, 255),
        )
    }
    bmp.setPixels(px, 0, w, 0, 0, w, h)
}

private fun blurChannel(ch: IntArray, tmp: IntArray, w: Int, h: Int, r: Int) {
    val div = 2 * r + 1
    for (y in 0 until h) {
        val row = y * w
        var sum = 0
        for (i in -r..r) sum += ch[row + i.coerceIn(0, w - 1)]
        for (x in 0 until w) {
            tmp[row + x] = (sum + r) / div
            sum += ch[row + (x + r + 1).coerceAtMost(w - 1)] - ch[row + (x - r).coerceAtLeast(0)]
        }
    }
    for (x in 0 until w) {
        var sum = 0
        for (i in -r..r) sum += tmp[i.coerceIn(0, h - 1) * w + x]
        for (y in 0 until h) {
            ch[y * w + x] = (sum + r) / div
            sum += tmp[(y + r + 1).coerceAtMost(h - 1) * w + x] - tmp[(y - r).coerceAtLeast(0) * w + x]
        }
    }
}
