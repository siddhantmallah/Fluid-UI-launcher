package app.kite.launcher.data

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Built-in icon styles. Every style is drawn from the app's own icon, so it works for practically every app — no
 * icon pack has to know the app.
 */
enum class IconLook(val label: String, val blurb: String) {
    Original("Original", "Each app's own icon"),
    IOS("iOS", "Full-bleed tiles with smooth corners"),
    Raised("3D", "Glossy raised buttons with depth"),
    Pixel("Pixel", "Chunky 8-bit pixel art"),
    Ascii("ASCII", "Drawn with text characters"),
}

/** Light keeps each icon's own background; Dark puts it on a dark tile; Auto follows the theme. */
enum class IconTone(val label: String) { Light("Light"), Dark("Dark"), Auto("Match theme") }

object IconLooks {
    private const val DARK_TOP = 0xFF2B2C31.toInt()
    private const val DARK_BOTTOM = 0xFF141518.toInt()

    /** Renders [drawable] in [look]. [dark] puts adaptive icons on a dark tile (iOS 18-style dark icons). */
    fun render(drawable: Drawable, look: IconLook, shape: IconShape, dark: Boolean, sizePx: Int): Drawable {
        if (look == IconLook.Original && !dark) return IconShapes.shaped(drawable, shape, sizePx)
        val bitmap = when (look) {
            IconLook.Original -> fill(maskPath(shape, sizePx.toFloat()), tile(drawable, dark, sizePx), sizePx)
            IconLook.IOS -> ios(drawable, dark, sizePx)
            IconLook.Raised -> raised(drawable, shape, dark, sizePx)
            IconLook.Pixel -> pixel(drawable, shape, dark, sizePx)
            IconLook.Ascii -> ascii(drawable, shape, dark, sizePx)
        }
        return BitmapDrawable(Resources.getSystem(), bitmap)
    }

    /** "Make your own" icon: one or two letters (or an emoji) on a colour, in the chosen shape. */
    fun made(text: String, color: Int, shape: IconShape, sizePx: Int): Drawable {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawPath(maskPath(shape, sizePx.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        val light = luminance(color) > 0.6f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = if (light) 0xFF1B1B1F.toInt() else Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = sizePx * if (text.codePointCount(0, text.length) <= 1) 0.48f else 0.38f
        }
        val y = sizePx / 2f - (paint.descent() + paint.ascent()) / 2
        canvas.drawText(text, sizePx / 2f, y, paint)
        return BitmapDrawable(Resources.getSystem(), bitmap)
    }

    /** Your own photo as the icon, centre-cropped into the chosen shape. */
    fun photo(source: Bitmap, shape: IconShape, sizePx: Int): Drawable {
        val side = minOf(source.width, source.height)
        val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, sizePx, sizePx, true)
        return BitmapDrawable(Resources.getSystem(), fill(maskPath(shape, sizePx.toFloat()), scaled, sizePx))
    }

    // ---- styles -------------------------------------------------------------------------------------

    private fun ios(drawable: Drawable, dark: Boolean, sizePx: Int): Bitmap {
        val inset = sizePx * 0.03f
        val path = squircle(sizePx - inset * 2).apply { offset(inset, inset) }
        val out = fill(path, tile(drawable, dark, sizePx), sizePx)
        // A hairline edge keeps light tiles from melting into light wallpapers.
        Canvas(out).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.008f
            color = if (dark) 0x26FFFFFF else 0x14000000
        })
        return out
    }

    private fun raised(drawable: Drawable, shape: IconShape, dark: Boolean, sizePx: Int): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val inner = sizePx * 0.84f
        val left = (sizePx - inner) / 2
        val top = sizePx * 0.05f
        val path = maskPath(shape, inner).apply { offset(left, top) }
        // Soft contact shadow under the button.
        val shadow = Path(path).apply { offset(0f, sizePx * 0.06f) }
        canvas.drawPath(shadow, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x66000000
            maskFilter = BlurMaskFilter(sizePx * 0.05f, BlurMaskFilter.Blur.NORMAL)
        })
        val art = Bitmap.createScaledBitmap(tile(drawable, dark, sizePx), inner.roundToInt(), inner.roundToInt(), true)
        canvas.save()
        canvas.translate(left, top)
        canvas.drawPath(maskPath(shape, inner), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        })
        // Light from above: a glossy top and a shaded base give the tile its depth.
        canvas.drawPath(maskPath(shape, inner), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, inner, intArrayOf(0x73FFFFFF, 0x00FFFFFF, 0x00000000, 0x4D000000), floatArrayOf(0f, 0.45f, 0.62f, 1f), Shader.TileMode.CLAMP)
        })
        canvas.drawPath(maskPath(shape, inner), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.014f
            shader = LinearGradient(0f, 0f, 0f, inner, 0x99FFFFFF.toInt(), 0x1AFFFFFF, Shader.TileMode.CLAMP)
        })
        canvas.restore()
        return out
    }

    private fun pixel(drawable: Drawable, shape: IconShape, dark: Boolean, sizePx: Int): Bitmap {
        val work = 120
        val art = fill(maskPath(shape, work.toFloat()), tile(drawable, dark, work), work)
        val n = 20
        val small = Bitmap.createScaledBitmap(art, n, n, true)
        val px = IntArray(n * n)
        small.getPixels(px, 0, n, 0, 0, n, n)
        // Posterize to a small palette and snap edges: no half-transparent pixels in 8-bit art.
        for (i in px.indices) {
            val p = px[i]
            px[i] = if (Color.alpha(p) < 110) 0 else Color.rgb(level(Color.red(p)), level(Color.green(p)), level(Color.blue(p)))
        }
        // A darker outline around the silhouette, like hand-made sprites.
        val outlined = px.copyOf()
        for (y in 0 until n) for (x in 0 until n) {
            val i = y * n + x
            if (px[i] == 0) continue
            val edge = x == 0 || y == 0 || x == n - 1 || y == n - 1 ||
                px[i - 1] == 0 || px[i + 1] == 0 || px[i - n] == 0 || px[i + n] == 0
            if (edge) outlined[i] = shade(px[i], 0.62f)
        }
        small.setPixels(outlined, 0, n, 0, 0, n, n)
        return Bitmap.createScaledBitmap(small, sizePx, sizePx, false)
    }

    private fun ascii(drawable: Drawable, shape: IconShape, dark: Boolean, sizePx: Int): Bitmap {
        val g = 14
        val sample = tile(drawable, false, 98)
        val strength = glyphStrength(sample) ?: FloatArray(98 * 98) { 1f }
        val colors = IntArray(98 * 98)
        sample.getPixels(colors, 0, 98, 0, 0, 98, 98)

        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val path = maskPath(shape, sizePx.toFloat())
        val cell = sizePx / g.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = cell * 1.18f
        }
        val ramp = " .:-=+*#%@"
        val step = 98 / g
        // Average glyph strength and glyph-weighted colour per cell.
        val cellS = FloatArray(g * g)
        val cellC = IntArray(g * g)
        val cellA = FloatArray(g * g)
        for (cy in 0 until g) for (cx in 0 until g) {
            var s = 0f
            var r = 0f
            var gr = 0f
            var b = 0f
            var w = 0f
            var a = 0f
            for (y in cy * step until (cy + 1) * step) for (x in cx * step until (cx + 1) * step) {
                val i = y * 98 + x
                val k = strength[i] + 0.04f
                s += strength[i]
                a += Color.alpha(colors[i]) / 255f
                r += Color.red(colors[i]) * k; gr += Color.green(colors[i]) * k; b += Color.blue(colors[i]) * k
                w += k
            }
            val n = (step * step).toFloat()
            cellS[cy * g + cx] = s / n
            cellA[cy * g + cx] = a / n
            cellC[cy * g + cx] = Color.rgb((r / w).toInt().coerceIn(0, 255), (gr / w).toInt().coerceIn(0, 255), (b / w).toInt().coerceIn(0, 255))
        }
        // Stretch contrast per icon so thin glyphs still come out as dense characters.
        val top = cellS.max().coerceAtLeast(0.05f)
        // The tile takes a deep (or pale) version of the icon's background colour, so each app keeps its identity.
        var br = 0f
        var bgc = 0f
        var bb = 0f
        var bn = 0
        for (i in cellS.indices) if (cellA[i] >= 0.4f && cellS[i] / top <= 0.18f) {
            br += Color.red(cellC[i]); bgc += Color.green(cellC[i]); bb += Color.blue(cellC[i]); bn++
        }
        val base = if (dark) 0xFF0D1117.toInt() else 0xFFF3EFE6.toInt()
        val bgAvg = if (bn == 0) base else Color.rgb((br / bn).toInt(), (bgc / bn).toInt(), (bb / bn).toInt())
        // White or near-black backgrounds would only turn the tile grey: keep the plain tile for those.
        val chroma = maxOf(Color.red(bgAvg), Color.green(bgAvg), Color.blue(bgAvg)) - minOf(Color.red(bgAvg), Color.green(bgAvg), Color.blue(bgAvg))
        val plain = bn == 0 || (dark && luminance(bgAvg) > 0.72f && chroma < 70) || (!dark && luminance(bgAvg) < 0.12f)
        val tileColor = if (plain) base else mix(bgAvg, base, if (dark) 0.72f else 0.7f)
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tileColor })
        canvas.save()
        canvas.clipPath(path)
        for (cy in 0 until g) for (cx in 0 until g) {
            val i = cy * g + cx
            if (cellA[i] < 0.4f) continue
            val v = (cellS[i] / top).coerceIn(0f, 1f)
            val glyph = v > 0.18f
            // Background cells get a faint dot so the icon's shape still shows; glyph cells get dense characters.
            val index = if (glyph) (3 + (v * (ramp.length - 4)).roundToInt()).coerceIn(3, ramp.length - 1) else 2
            var c = cellC[i]
            if (glyph) {
                c = if (dark) mix(c, Color.WHITE, if (luminance(c) < 0.45f) 0.45f else 0.08f) else mix(c, Color.BLACK, if (luminance(c) > 0.55f) 0.5f else 0.08f)
            } else {
                // The icon's own background colour, kept vivid so the app is recognisable at a glance.
                c = if (dark) mix(c, Color.WHITE, if (luminance(c) < 0.2f) 0.3f else 0f) else mix(c, Color.BLACK, if (luminance(c) > 0.8f) 0.35f else 0f)
                c = (c and 0x00FFFFFF) or (0xC8 shl 24)
            }
            paint.color = c
            val x = cx * cell + cell / 2
            val y = cy * cell + cell / 2 - (paint.descent() + paint.ascent()) / 2
            canvas.drawText(ramp[index].toString(), x, y, paint)
        }
        canvas.restore()
        return out
    }

    // ---- helpers ------------------------------------------------------------------------------------

    /**
     * The icon as a full square: adaptive layers with their bleed (background swapped for a dark tile in [dark]),
     * or a legacy icon centred on a plain tile.
     */
    private fun hasDarkForeground(drawable: AdaptiveIconDrawable): Boolean {
        val fg = drawable.foreground ?: return false
        val n = 48
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val bleed = n / 4
        fg.setBounds(-bleed, -bleed, n + bleed, n + bleed)
        fg.draw(Canvas(bmp))
        val px = IntArray(n * n)
        bmp.getPixels(px, 0, n, 0, 0, n, n)
        var sum = 0f
        var count = 0
        for (c in px) if (Color.alpha(c) > 128) { sum += luminance(c); count++ }
        return count > n * n / 40 && sum / count < 0.3f
    }

    fun tile(drawable: Drawable, dark: Boolean, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bleed = (sizePx * 0.25f).toInt()
        if (drawable is AdaptiveIconDrawable) {
            // A dark logo (black text on yellow, say) would vanish on the dark tile: keep its own background then.
            val background = if (dark && !hasDarkForeground(drawable)) darkTile() else drawable.background
            background?.apply { setBounds(-bleed, -bleed, sizePx + bleed, sizePx + bleed); draw(canvas) }
            drawable.foreground?.apply { setBounds(-bleed, -bleed, sizePx + bleed, sizePx + bleed); draw(canvas) }
        } else {
            val background = if (dark) darkTile() else ColorDrawable(Color.WHITE)
            background.setBounds(0, 0, sizePx, sizePx)
            background.draw(canvas)
            val icon = drawable.toBitmap(sizePx, sizePx)
            val inset = sizePx * 0.14f
            canvas.drawBitmap(icon, null, android.graphics.RectF(inset, inset, sizePx - inset, sizePx - inset), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return bitmap
    }

    private fun darkTile(): Drawable = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(DARK_TOP, DARK_BOTTOM))

    /** Outline for [shape]; System asks the phone for its own icon mask. */
    fun maskPath(shape: IconShape, size: Float): Path =
        if (shape == IconShape.System) {
            Path(AdaptiveIconDrawable(ColorDrawable(), ColorDrawable()).apply { setBounds(0, 0, size.roundToInt(), size.roundToInt()) }.iconMask)
        } else {
            IconShapes.path(shape, size)
        }

    /** iOS's continuous-corner "squircle" (a superellipse). */
    fun squircle(size: Float): Path = Path().apply {
        val n = 5.0
        val c = size / 2
        val steps = 160
        for (i in 0..steps) {
            val t = 2 * Math.PI * i / steps
            val cos = kotlin.math.cos(t)
            val sin = kotlin.math.sin(t)
            val x = c + c * (abs(cos).pow(2 / n) * kotlin.math.sign(cos)).toFloat()
            val y = c + c * (abs(sin).pow(2 / n) * kotlin.math.sign(sin)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    private fun fill(path: Path, art: Bitmap, sizePx: Int): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val scaled = if (art.width == sizePx) art else Bitmap.createScaledBitmap(art, sizePx, sizePx, true)
        Canvas(out).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        })
        return out
    }

    /**
     * How strongly each pixel belongs to the icon's glyph (0 = background, 1 = glyph): whichever of the light or
     * dark tones contrasts with the colour around the edge. Null when the icon is a single flat colour.
     */
    fun glyphStrength(bitmap: Bitmap): FloatArray? {
        val n = bitmap.width
        val px = IntArray(n * n)
        bitmap.getPixels(px, 0, n, 0, 0, n, n)
        val lum = FloatArray(px.size) { luminance(px[it]) }
        var min = 1f
        var max = 0f
        for (i in px.indices) if (Color.alpha(px[i]) > 128) {
            min = minOf(min, lum[i]); max = maxOf(max, lum[i])
        }
        if (max - min < 0.08f) return null
        var edge = 0f
        var count = 0
        for (y in 0 until n) for (x in 0 until n) {
            if (x in 3 until n - 3 && y in 3 until n - 3) continue
            edge += (lum[y * n + x] - min) / (max - min)
            count++
        }
        val invert = count > 0 && edge / count > 0.5f
        return FloatArray(px.size) { i ->
            var v = (lum[i] - min) / (max - min)
            if (invert) v = 1 - v
            v = ((v - 0.3f) / 0.4f).coerceIn(0f, 1f)
            v * Color.alpha(px[i]) / 255f
        }
    }

    private fun level(v: Int): Int = ((v / 255f * 4).roundToInt() * 255 / 4).coerceIn(0, 255)

    private fun shade(c: Int, f: Float): Int = Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    private fun mix(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt(),
    )

    fun luminance(c: Int): Float = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
}
