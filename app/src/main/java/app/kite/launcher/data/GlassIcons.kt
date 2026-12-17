package app.kite.launcher.data

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** How a tile is finished: the app's own colours, colour on black, see-through glass, or one colour for all. */
enum class IconFinish(val clear: Boolean = false, val tinted: Boolean = false) {
    Light, Dark, ClearLight(clear = true), ClearDark(clear = true), TintedLight(tinted = true), TintedDark(tinted = true);

    /** One colour for every app, whatever its own. */
    val mono get() = clear || tinted
}

/**
 * Icons as layers of glass. Each app's own icon is taken apart into its background and its logo, then put back together
 * the same way for every app. What makes glass look like glass rather than like a bevel:
 *  - light comes from straight above, so the rim glints along the top and bottom edges and is nearly gone at the sides;
 *  - a logo is a little see-through, so the tile's colour warms it (darkening it instead makes white look dirty);
 *  - shadows take the colour of what casts or catches them, never plain black on a coloured tile;
 *  - lettering and thin lines stay flat, because edges and shadows turn them to mush;
 *  - logos carry the same visual weight: solid squares are drawn smaller than circles and open shapes.
 */
internal object GlassIcons {
    /**
     * [glyph] lives in a bitmap one and a half tiles wide, like an adaptive icon's layers. [art]: couldn't be split.
     * [loose]: an old-style logo that never had a tile, so it's sized to fit this one.
     */
    private class Parts(val back: Bitmap?, val glyph: Bitmap?, val art: Bitmap?, val mono: Boolean = false, val loose: Boolean = false)

    /** [reach]: the circle around the logo (its diameter in px). [solid]: big simple shapes, not lettering. [cx], [cy]: where its weight is. */
    private class Look(
        val lum: Float, val spread: Float, val sat: Float, val box: RectF, val reach: Float, val solid: Boolean, val cx: Float, val cy: Float, val color: Int,
    )

    fun render(drawable: Drawable, path: Path, finish: IconFinish, tint: Int, size: Int, glass: Boolean): Bitmap {
        val s = size.toFloat()
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val one = finish.mono
        val parts = (if (one) themedParts(drawable, size) else null) ?: split(drawable, size)
        val glyph = parts.glyph?.let { if (parts.loose || parts.mono) it else withoutFaintOverlays(it) }
        val look = glyph?.let { look(it, size) }
        val tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val t = Canvas(tile)

        if (glyph == null || look == null) {
            val art = parts.art ?: parts.back!!
            if (one) t.drawColor(0xFF2C2C2E.toInt())
            t.drawBitmap(art, 0f, 0f, Paint().apply {
                if (one) {
                    colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                    alpha = if (finish.clear) 190 else 215
                }
            })
            if (finish == IconFinish.Dark) t.drawColor(0x26000000)
            if (finish.tinted) t.drawRect(0f, 0f, s, s, Paint().apply { color = glow(tint); xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY) })
            if (glass) sheen(t, s, 0x14FFFFFF, 0x14000000)
        } else {
            drawLayers(t, parts, glyph, look, finish, tint, size, glass)
        }

        val canvas = Canvas(out)
        if (glass) tileShadow(canvas, path, s)
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(tile, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
        if (glass) rim(canvas, path, s, finish)
        return out
    }

    private fun drawLayers(t: Canvas, parts: Parts, glyph: Bitmap, look: Look, finish: IconFinish, tint: Int, size: Int, glass: Boolean) {
        val s = size.toFloat()
        val back = parts.back!!
        val backColour = average(pixels(back, 16))
        val hue = IconLooks.dominantHue(pixels(back, 32))
        val lightLogo = look.lum > 0.72f && look.sat < 0.16f
        val darkLogo = look.lum < 0.3f && look.spread < 0.14f
        // A dark, many-coloured logo would be lost on black: it keeps its own background.
        val ownBack = finish == IconFinish.Light || (finish == IconFinish.Dark && look.lum < 0.3f && !darkLogo)
        // What the logo stands on, for its shadow and lower edge.
        val ground: Int
        when {
            ownBack -> {
                t.drawBitmap(back, 0f, 0f, null)
                if (finish == IconFinish.Dark) t.drawColor(0x26000000)
                val pale = IconLooks.luminance(backColour) > 0.85f
                if (glass) sheen(t, s, if (pale) 0x00FFFFFF else 0x1CFFFFFF, if (pale) 0x0D000000 else 0x1F000000)
                ground = backColour
            }
            finish == IconFinish.Dark -> { fade(t, s, 0xFF232324.toInt(), 0xFF0C0C0D.toInt()); ground = Color.BLACK }
            finish == IconFinish.ClearLight -> { fade(t, s, 0x61FFFFFF, 0x47E4E6EA); ground = 0xFF55585E.toInt() }
            finish == IconFinish.ClearDark -> { fade(t, s, 0x8C2A2A2C.toInt(), 0x99202022.toInt()); ground = Color.BLACK }
            finish == IconFinish.TintedLight -> { fade(t, s, tone(tint, 0.62f, 0.90f), tone(tint, 0.68f, 0.76f)); ground = tone(tint, 0.68f, 0.8f) }
            else -> { fade(t, s, tone(tint, 0.26f, 0.17f), tone(tint, 0.20f, 0.09f)); ground = Color.BLACK }
        }
        val fill: Shader? = when {
            ownBack || finish.clear || finish == IconFinish.TintedLight -> null
            finish == IconFinish.TintedDark -> LinearGradient(0f, 0f, 0f, s, tone(tint, 0.40f, 1f), tone(tint, 0.55f, 0.86f), Shader.TileMode.CLAMP)
            hue != null && (lightLogo || darkLogo) -> brandFill(back, hue, size)
            else -> null
        }
        val layer = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val g = Canvas(layer)
        g.drawBitmap(glyph, place(look, size, glass || parts.loose, parts.loose), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = when {
                parts.mono || (darkLogo && !ownBack) -> solidWhite()
                finish.mono -> whiteByBrightness(look)
                else -> null
            }
        })
        if (fill != null) g.drawRect(0f, 0f, s, s, Paint().apply { shader = fill; xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY) })
        if (!glass) {
            t.drawBitmap(layer, 0f, 0f, null)
            return
        }
        // See-through towards the bottom, so the tile's own colour comes up into the logo.
        val low = if (!look.solid) 0.96f else if (lightLogo || finish != IconFinish.Light) 0.87f else 0.92f
        g.drawRect(0f, 0f, s, s, Paint().apply {
            shader = LinearGradient(0f, s * 0.22f, 0f, s * 0.84f, Color.BLACK, (low * 255).roundToInt() shl 24, Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        })
        val onPale = IconLooks.luminance(ground) > 0.85f
        // On white the logo throws its own colour; on a colour, the shadow is that colour gone deep.
        val shade = if (onPale) tone(look.color, 1f, 0.62f, keep = true) else tone(ground, 1f, 0.22f, keep = true)
        if (look.solid) logoShadow(t, layer, s, shade, if (onPale) 0x42 else 0x66)
        t.drawBitmap(layer, 0f, 0f, null)
        if (look.solid) {
            edge(t, layer, s, up = false, color = shade, strength = if (onPale) 0x38 else 0x66)
            edge(t, layer, s, up = true, color = Color.WHITE, strength = if (look.lum < 0.3f && ownBack) 0x50 else 0x96)
        }
    }

    // ---- taking icons apart ------------------------------------------------------------------------

    private fun split(drawable: Drawable, size: Int): Parts {
        if (drawable is AdaptiveIconDrawable) {
            val back = layer(drawable.background, size, size)
            val fore = drawable.foreground?.let { layer(it, size + size / 2, size) } ?: return Parts(null, null, back)
            val covered = coverage(fore)
            // Everything in one layer: the picture is the icon, unless it's a logo on a plain colour.
            if (covered > 0.9f || covered < 0.015f) {
                val whole = back.copy(Bitmap.Config.ARGB_8888, true)
                Canvas(whole).drawBitmap(fore, -size / 4f, -size / 4f, null)
                return lift(whole, size) ?: Parts(null, null, whole)
            }
            // A foreground that is a plain square card with the logo on it (Maps on some phones): the card is really the
            // icon's background, and left on a dark tile it would sit there as a white box.
            IconLooks.squareBounds(fore, minFill = 0.4f)?.let { card ->
                if (card.width() > size) card.set(size / 4, size / 4, size / 4 + size, size / 4 + size)
                val whole = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                Canvas(whole).drawBitmap(fore, card, RectF(0f, 0f, size.toFloat(), size.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                // Looking right at the card's edge: the logo can come very close to it.
                lift(whole, size, edge = 0.012f)?.let { return Parts(it.back, it.glyph, null, loose = true) }
            }
            return Parts(opaque(back), fore, null)
        }
        // A copy without a density: canvases quietly resize bitmaps made for another screen density.
        val icon = drawable.toBitmap(size, size).let { it.copy(Bitmap.Config.ARGB_8888, false) ?: it }.apply { density = Bitmap.DENSITY_NONE }
        val square = IconLooks.squareBounds(icon)?.let { RectF(it) }
        val box = square ?: discBounds(icon)
        if (box != null) {
            // Already a tile of its own (square or round): let it fill ours, with its edge colour in the corners.
            val whole = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(whole)
            c.drawColor(edgeColour(icon, box))
            c.drawBitmap(
                icon, Matrix().apply { setRectToRect(box, RectF(0f, 0f, size.toFloat(), size.toFloat()), Matrix.ScaleToFit.FILL) },
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
            lift(whole, size)?.let { return it }
            // A round picture (a clock face, a photo) sits on a tile of its edge colour instead of being cut by it.
            if (square == null) {
                c.drawColor(edgeColour(icon, box))
                val inset = size * 0.1f
                c.drawBitmap(
                    icon, Matrix().apply { setRectToRect(box, RectF(inset, inset, size - inset, size - inset), Matrix.ScaleToFit.FILL) },
                    Paint(Paint.FILTER_BITMAP_FLAG),
                )
            }
            return Parts(null, null, whole)
        }
        val white = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val wide = Bitmap.createBitmap(size + size / 2, size + size / 2, Bitmap.Config.ARGB_8888)
        Canvas(wide).drawBitmap(icon, size / 4f, size / 4f, null)
        return Parts(white, wide, null, loose = true)
    }

    /** The app's own one-colour logo, where it ships one (Android 13+). */
    private fun themedParts(drawable: Drawable, size: Int): Parts? {
        if (Build.VERSION.SDK_INT < 33 || drawable !is AdaptiveIconDrawable) return null
        val mono = drawable.monochrome ?: return null
        val glyph = layer(mono, size + size / 2, size)
        if (coverage(glyph) !in 0.015f..0.8f) return null
        val white = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        return Parts(white, glyph, null, mono = true)
    }

    /** An adaptive layer drawn into a [box]-wide bitmap, at the scale where the visible tile is [size] wide. */
    private fun layer(d: Drawable?, box: Int, size: Int): Bitmap {
        val b = Bitmap.createBitmap(box, box, Bitmap.Config.ARGB_8888)
        val out = (size * 1.5f - box) / 2f
        d?.setBounds((-out).roundToInt(), (-out).roundToInt(), (box + out).roundToInt(), (box + out).roundToInt())
        d?.draw(Canvas(b))
        return b
    }

    /** A logo on one plain colour, in a single picture: separates the two by how far each pixel is from that colour. */
    private fun lift(whole: Bitmap, size: Int, edge: Float = 0.04f): Parts? {
        val px = IntArray(size * size)
        whole.getPixels(px, 0, size, 0, 0, size, size)
        val e = (size * edge).toInt()
        val last = size - 1 - e
        val ring = (0 until 12).flatMap { i ->
            val p = e + (last - e) * i / 11
            listOf(px[e * size + p], px[last * size + p], px[p * size + e], px[p * size + last])
        }
        if (ring.any { Color.alpha(it) < 250 }) return null
        val base = average(ring.toIntArray())
        if (ring.any { far(it, base) > 34 }) return null
        val wideSize = size + size / 2
        val wide = IntArray(wideSize * wideSize)
        val shift = size / 4
        var found = 0
        for (y in 0 until size) for (x in 0 until size) {
            val p = px[y * size + x]
            val a = ((far(p, base) - 26) / 90f).coerceIn(0f, 1f)
            if (a <= 0f) continue
            found++
            fun un(c: Int, b: Int) = (b + (c - b) / a).roundToInt().coerceIn(0, 255)
            wide[(y + shift) * wideSize + x + shift] = Color.argb(
                (a * 255).roundToInt(), un(Color.red(p), Color.red(base)), un(Color.green(p), Color.green(base)), un(Color.blue(p), Color.blue(base)),
            )
        }
        if (found < px.size * 0.02f || found > px.size * 0.8f) return null
        val back = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(base) }
        val glyph = Bitmap.createBitmap(wideSize, wideSize, Bitmap.Config.ARGB_8888).apply { setPixels(wide, 0, wideSize, 0, 0, wideSize, wideSize) }
        return Parts(back, glyph, null)
    }

    private fun far(a: Int, b: Int) = max(abs(Color.red(a) - Color.red(b)), max(abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b))))

    /** The square around a round icon that fills its own circle, or null. */
    private fun discBounds(icon: Bitmap): RectF? {
        val n = icon.width
        if (n < 8 || icon.height != n) return null
        val px = IntArray(n * n)
        icon.getPixels(px, 0, n, 0, 0, n, n)
        var l = n
        var t = n
        var r = -1
        var b = -1
        var solid = 0
        for (y in 0 until n) for (x in 0 until n) if (Color.alpha(px[y * n + x]) > 200) {
            solid++
            if (x < l) l = x
            if (x > r) r = x
            if (y < t) t = y
            if (y > b) b = y
        }
        val w = r - l + 1
        val h = b - t + 1
        if (w < n * 0.6f || abs(w - h) > n * 0.06f || solid < w * h * 0.76f || solid > w * h * 0.97f) return null
        // Full all the way round its circle, not just a blobby logo.
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        for (i in 0 until 24) {
            val a = i * Math.PI / 12
            val x = (cx + cos(a) * w * 0.465).roundToInt().coerceIn(0, n - 1)
            val y = (cy + sin(a) * h * 0.465).roundToInt().coerceIn(0, n - 1)
            if (Color.alpha(px[y * n + x]) < 200) return null
        }
        val trim = w * 0.015f
        return RectF(l + trim, t + trim, r + 1 - trim, b + 1 - trim)
    }

    /** The colour just inside a tile's edge. */
    private fun edgeColour(icon: Bitmap, box: RectF): Int {
        val seen = (0 until 24).map { i ->
            val a = i * Math.PI / 12
            icon.getPixel(
                (box.centerX() + cos(a) * box.width() * 0.46).roundToInt().coerceIn(0, icon.width - 1),
                (box.centerY() + sin(a) * box.height() * 0.46).roundToInt().coerceIn(0, icon.height - 1),
            )
        }
        val mid = seen.sortedBy { IconLooks.luminance(it) }[12]
        return if (seen.count { far(it, mid) < 40 } >= 20) mid or (0xFF shl 24) else average(seen.toIntArray())
    }

    /** Flat icons used to come with a long diagonal shadow and a faint sheen: see-through areas that only dirty the glass. */
    private fun withoutFaintOverlays(glyph: Bitmap): Bitmap {
        val w = glyph.width
        val px = IntArray(w * w)
        glyph.getPixels(px, 0, w, 0, 0, w, w)
        val near = (w / 110).coerceAtLeast(1)
        // Faint pixels right beside solid ones are the logo's own soft edge: those stay.
        fun solid(x: Int, y: Int) = x in 0 until w && y in 0 until w && Color.alpha(px[y * w + x]) > 170
        val drop = ArrayList<Int>()
        for (y in 0 until w) for (x in 0 until w) {
            val i = y * w + x
            if (Color.alpha(px[i]) !in 1..110) continue
            if (solid(x - near, y) || solid(x + near, y) || solid(x, y - near) || solid(x, y + near)) continue
            drop += i
        }
        if (drop.size < px.size / 400) return glyph
        for (i in drop) px[i] = 0
        return Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888).apply { setPixels(px, 0, w, 0, 0, w, w) }
    }

    // ---- measuring ---------------------------------------------------------------------------------

    private fun pixels(b: Bitmap, n: Int): IntArray {
        val small = Bitmap.createScaledBitmap(b, n, n, true)
        return IntArray(n * n).also { small.getPixels(it, 0, n, 0, 0, n, n) }
    }

    private fun average(px: IntArray): Int {
        val seen = px.filter { Color.alpha(it) > 128 }
        if (seen.isEmpty()) return Color.WHITE
        return Color.rgb(seen.sumOf { Color.red(it) } / seen.size, seen.sumOf { Color.green(it) } / seen.size, seen.sumOf { Color.blue(it) } / seen.size)
    }

    private fun opaque(b: Bitmap): Bitmap {
        if (pixels(b, 8).all { Color.alpha(it) > 250 }) return b
        val full = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        Canvas(full).drawBitmap(b, 0f, 0f, null)
        return full
    }

    /** How much of the visible tile a one-and-a-half-tile-wide layer fills (0..1). */
    private fun coverage(wide: Bitmap): Float {
        val n = 48
        val px = pixels(wide, n)
        val from = n / 6
        val to = n - n / 6
        var full = 0
        for (y in from until to) for (x in from until to) if (Color.alpha(px[y * n + x]) > 140) full++
        return full / ((to - from) * (to - from)).toFloat()
    }

    private fun look(wide: Bitmap, size: Int): Look? {
        val n = 96
        val px = pixels(wide, n)
        val hsv = FloatArray(3)
        var count = 0
        var lum = 0f
        var lum2 = 0f
        var sat = 0f
        var l = n
        var t = n
        var r = -1
        var b = -1
        for (y in 0 until n) for (x in 0 until n) {
            val p = px[y * n + x]
            if (Color.alpha(p) < 130) continue
            count++
            val v = IconLooks.luminance(p)
            lum += v
            lum2 += v * v
            Color.colorToHSV(p, hsv)
            sat += hsv[1] * hsv[2]
            if (x < l) l = x
            if (x > r) r = x
            if (y < t) t = y
            if (y > b) b = y
        }
        if (count < 24) return null
        val mean = lum / count
        val k = size * 1.5f / n
        var sx = 0f
        var sy = 0f
        var core = 0
        var far2 = 0f
        val midX = (l + r + 1) / 2f
        val midY = (t + b + 1) / 2f
        // Big simple shapes still have an inside after a thick edge is taken off; letters and lines don't.
        val e = (max(r - l, b - t) * 0.07f).roundToInt().coerceAtLeast(2)
        fun full(x: Int, y: Int) = x in 0 until n && y in 0 until n && Color.alpha(px[y * n + x]) >= 130
        for (y in t..b) for (x in l..r) if (full(x, y)) {
            sx += x + 0.5f
            sy += y + 0.5f
            far2 = max(far2, (x + 0.5f - midX) * (x + 0.5f - midX) + (y + 0.5f - midY) * (y + 0.5f - midY))
            if (full(x - e, y) && full(x + e, y) && full(x, y - e) && full(x, y + e)) core++
        }
        val reach = sqrt(far2) + 0.5f
        return Look(mean, sqrt(max(0f, lum2 / count - mean * mean)), sat / count, RectF(l * k, t * k, (r + 1) * k, (b + 1) * k), reach * 2f * k, core > count * 0.3f, sx / count * k, sy / count * k, average(px))
    }

    /** Puts the logo on the tile: in the glass look at one visual size and centred, otherwise where the app drew it. */
    private fun place(look: Look, size: Int, normalise: Boolean, loose: Boolean): Matrix {
        val m = Matrix()
        val shift = size / 4f
        val across = max(look.box.width(), look.box.height()) / size
        // Bigger than the tile on purpose (or nearly): a picture running off the edge stays as it is.
        if (!normalise || (across > 0.9f && !loose)) return m.apply { setTranslate(-shift, -shift) }
        // Same visual weight: every logo reaches the same circle, so a square (whose corners reach far) ends up smaller
        // than a disc, and nothing gets wider than the disc.
        val want = min(0.72f, 0.86f * across * size / look.reach)
        val scale = (want / across).coerceIn(if (loose) 0.5f else 0.9f, 1.6f)
        val limit = size * 0.09f
        // Centred by eye: mostly by its box, a little by where its weight sits.
        val midX = look.box.centerX() * 0.7f + look.cx * 0.3f
        val midY = look.box.centerY() * 0.7f + look.cy * 0.3f
        val dx = (size / 2f + shift - midX).coerceIn(-limit, limit)
        val dy = (size / 2f + shift - midY).coerceIn(-limit, limit)
        m.setTranslate(-look.box.centerX(), -look.box.centerY())
        m.postScale(scale, scale)
        m.postTranslate(look.box.centerX() - shift + dx, look.box.centerY() - shift + dy)
        return m
    }

    // ---- light -------------------------------------------------------------------------------------

    private fun fade(c: Canvas, s: Float, top: Int, bottom: Int) =
        c.drawRect(0f, 0f, s, s, Paint().apply { shader = LinearGradient(0f, 0f, 0f, s, top, bottom, Shader.TileMode.CLAMP) })

    private fun sheen(c: Canvas, s: Float, top: Int, bottom: Int) = c.drawRect(0f, 0f, s, s, Paint().apply {
        shader = LinearGradient(
            0f, 0f, 0f, s, intArrayOf(top, top and 0x00FFFFFF, bottom and 0x00FFFFFF, bottom), floatArrayOf(0f, 0.5f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
    })

    private fun logoShadow(c: Canvas, logo: Bitmap, s: Float, color: Int, strength: Int) {
        val offset = IntArray(2)
        val blur = Paint().apply { maskFilter = BlurMaskFilter(s * 0.045f, BlurMaskFilter.Blur.NORMAL) }
        val mask = logo.extractAlpha(blur, offset)
        c.drawBitmap(mask, offset[0].toFloat(), offset[1] + s * 0.026f, Paint().apply { this.color = color; alpha = strength })
    }

    /** A hairline along the logo's upper ([up]) or lower edges: the logo, minus itself moved away from that side. */
    private fun edge(c: Canvas, logo: Bitmap, s: Float, up: Boolean, color: Int, strength: Int) {
        val line = Bitmap.createBitmap(logo.width, logo.height, Bitmap.Config.ARGB_8888)
        val e = Canvas(line)
        val by = max(0.8f, s * 0.0058f) * if (up) 1f else -1f
        e.drawBitmap(logo, 0f, 0f, Paint().apply { colorFilter = solidWhite() })
        e.drawColor(color, PorterDuff.Mode.SRC_IN)
        e.drawBitmap(logo, 0f, by, Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        c.drawBitmap(line, 0f, 0f, Paint().apply { alpha = strength })
    }

    /** The tile rests just above the wallpaper. Drawn around it only, or it would darken see-through tiles. */
    private fun tileShadow(c: Canvas, path: Path, s: Float) {
        c.save()
        if (Build.VERSION.SDK_INT >= 26) c.clipOutPath(path)
        c.translate(0f, s * 0.011f)
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x47000000
            maskFilter = BlurMaskFilter(s * 0.017f, BlurMaskFilter.Blur.NORMAL)
        })
        c.restore()
    }

    /** The edge of the glass under a light straight above: a glint along the top, a softer one along the bottom. */
    private fun rim(c: Canvas, path: Path, s: Float, finish: IconFinish) {
        val strong = when (finish) {
            IconFinish.Light -> 0.60f
            IconFinish.Dark -> 0.34f
            IconFinish.ClearDark -> 0.48f
            IconFinish.TintedDark -> 0.72f
            IconFinish.ClearLight, IconFinish.TintedLight -> 0.80f
        }
        fun white(a: Float) = ((a * strong * 255).roundToInt() shl 24) or 0xFFFFFF
        fun light(a: Float) = LinearGradient(
            0f, 0f, 0f, s,
            intArrayOf(white(a), white(a * 0.85f), white(a * 0.16f), white(a * 0.07f), white(a * 0.14f), white(a * 0.6f), white(a * 0.8f)),
            floatArrayOf(0f, 0.05f, 0.24f, 0.5f, 0.78f, 0.95f, 1f), Shader.TileMode.CLAMP,
        )
        // Only ever inside the tile, so the outline itself stays clean.
        c.save()
        c.clipPath(path)
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = s * 0.045f
            shader = light(0.40f)
            maskFilter = BlurMaskFilter(s * 0.018f, BlurMaskFilter.Blur.NORMAL)
        })
        c.restore()
        val line = max(1f, s * 0.0075f)
        val inner = Path(path).apply {
            val k = (s - line * 1.2f) / s
            transform(Matrix().apply { setScale(k, k, s / 2f, s / 2f) })
        }
        c.drawPath(inner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = line
            shader = light(1f)
        })
    }

    // ---- colour ------------------------------------------------------------------------------------

    /** The app's own background as paint for its logo: gradients stay gradients, and dark brand colours are lifted. */
    private fun brandFill(back: Bitmap, hue: Int, size: Int): Shader {
        val n = 6
        val px = pixels(back, n)
        val hsv = FloatArray(3)
        for (i in px.indices) {
            Color.colorToHSV(if (Color.alpha(px[i]) > 128) px[i] else hue, hsv)
            hsv[2] = max(hsv[2], 0.84f)
            // Deep blue and violet glow weakly on black even at full strength; paler reads better.
            val deepBlue = (1f - abs(hsv[0] - 245f) / 45f).coerceIn(0f, 1f)
            hsv[1] = min(hsv[1], 0.94f - 0.30f * deepBlue)
            hsv[2] = max(hsv[2], 0.84f + 0.14f * deepBlue)
            px[i] = Color.HSVToColor(hsv)
        }
        val small = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
        return BitmapShader(Bitmap.createScaledBitmap(small, size, size, true), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    private fun solidWhite() = ColorMatrixColorFilter(
        floatArrayOf(0f, 0f, 0f, 0f, 255f, 0f, 0f, 0f, 0f, 255f, 0f, 0f, 0f, 0f, 255f, 0f, 0f, 0f, 1f, 0f),
    )

    /** Many-coloured logos in one colour: brighter parts solid, darker parts see-through (the other way for dark logos). */
    private fun whiteByBrightness(look: Look): ColorMatrixColorFilter {
        if (look.spread < 0.08f) return solidWhite()
        val k = if (look.lum < 0.35f) -0.9f else 0.9f
        val base = if (k < 0) 1f + 0.9f * look.lum else 1f - 0.9f * min(look.lum + look.spread, 1f)
        // Alpha = base + k × brightness. A matrix can't multiply by the old alpha, so a steep slope on it keeps clear pixels clear.
        return ColorMatrixColorFilter(
            floatArrayOf(0f, 0f, 0f, 0f, 255f, 0f, 0f, 0f, 0f, 255f, 0f, 0f, 0f, 0f, 255f, 0.299f * k, 0.587f * k, 0.114f * k, 2f, (base - 2f) * 255f),
        )
    }

    private fun glow(c: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[1] = min(hsv[1], 0.55f)
        hsv[2] = 1f
        return Color.HSVToColor(hsv)
    }

    /** [c]'s hue at saturation [s] and brightness [v]; with [keep], at its own saturation times [s]. */
    private fun tone(c: Int, s: Float, v: Float, keep: Boolean = false): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[1] = if (keep || hsv[1] < 0.06f) (hsv[1] * s).coerceIn(0f, 1f) else s
        hsv[2] = v
        return Color.HSVToColor(hsv)
    }
}
