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
import android.graphics.RadialGradient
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
    IOS("iOS", "Layered glass tiles with smooth corners"),
    Raised("3D", "Glossy raised buttons with depth"),
    Pixel("Pixel", "Chunky 8-bit pixel art"),
    Ascii("ASCII", "Drawn with text characters"),
}

/**
 * Light keeps each icon's own background; Dark puts its colour on a dark tile; Auto follows the theme; Clear is
 * see-through glass; Tinted paints every icon in your wallpaper's colour.
 */
enum class IconTone(val label: String) { Light("Light"), Dark("Dark"), Auto("Match theme"), Clear("Clear"), Tinted("Tinted") }

object IconLooks {
    /** Part of the saved icons' names: raise it when the drawing changes, so old pictures aren't shown first. */
    const val VERSION = 7

    private const val DARK_TOP = 0xFF2B2C31.toInt()
    private const val DARK_BOTTOM = 0xFF141518.toInt()

    /** Renders [drawable] in [look]. [tint] is only used by [IconFinish.Tinted]. */
    fun render(drawable: Drawable, look: IconLook, shape: IconShape, finish: IconFinish, tint: Int, sizePx: Int): Drawable {
        val dark = finish != IconFinish.Light
        if (look == IconLook.Original && !dark) return IconShapes.shaped(drawable, shape, sizePx)
        val bitmap = when (look) {
            IconLook.Original -> GlassIcons.render(drawable, maskPath(shape, sizePx.toFloat()), finish, tint, sizePx, glass = false)
            IconLook.IOS -> (sizePx * 0.035f).let { inset ->
                GlassIcons.render(drawable, squircle(sizePx - inset * 2).apply { offset(inset, inset) }, finish, tint, sizePx, glass = true)
            }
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

    /**
     * ASCII art on a little terminal screen: a deep tile tinted from the app's own colour (dark in both themes),
     * the logo in dense, bright, saturated characters with a phosphor bloom, and the icon's coloured background as a
     * calmer texture around it, so each app keeps its colour and shape at a glance.
     */
    private fun ascii(drawable: Drawable, shape: IconShape, dark: Boolean, sizePx: Int): Bitmap {
        val g = 16
        val step = 7
        val n = g * step
        val sample = tile(drawable, false, n)
        val measured = glyphStrength(sample)
        val strength = measured ?: FloatArray(n * n) { 1f }
        val colors = IntArray(n * n)
        sample.getPixels(colors, 0, n, 0, 0, n, n)

        // Per cell: how much of it is logo, and the logo's and the background's own colours there.
        val cellV = FloatArray(g * g)
        val cellA = FloatArray(g * g)
        val cellLogo = IntArray(g * g)
        val cellField = IntArray(g * g)
        val total = FloatArray(8) // logo r, g, b, w, then background r, g, b, w
        for (cy in 0 until g) for (cx in 0 until g) {
            var s = 0f
            var a = 0f
            var lr = 0f; var lg = 0f; var lb = 0f; var lw = 0f
            var fr = 0f; var fg = 0f; var fb = 0f; var fw = 0f
            for (y in cy * step until (cy + 1) * step) for (x in cx * step until (cx + 1) * step) {
                val i = y * n + x
                val p = colors[i]
                val pa = Color.alpha(p) / 255f
                val v = strength[i]
                // Squared, so each side's own colour wins over the anti-aliased edge between them.
                val kl = (v * v + 0.002f) * pa
                val kf = ((1 - v) * (1 - v) + 0.002f) * pa
                s += v
                a += pa
                lr += Color.red(p) * kl; lg += Color.green(p) * kl; lb += Color.blue(p) * kl; lw += kl
                fr += Color.red(p) * kf; fg += Color.green(p) * kf; fb += Color.blue(p) * kf; fw += kf
            }
            val i = cy * g + cx
            cellV[i] = s / (step * step)
            cellA[i] = a / (step * step)
            cellLogo[i] = rgbOf(lr, lg, lb, lw)
            cellField[i] = rgbOf(fr, fg, fb, fw)
            total[0] += lr; total[1] += lg; total[2] += lb; total[3] += lw
            total[4] += fr; total[5] += fg; total[6] += fb; total[7] += fw
        }
        // Stretch contrast per icon so thin logos still come out as dense characters.
        val top = cellV.max().coerceAtLeast(0.05f)
        for (i in cellV.indices) cellV[i] = (cellV[i] / top).coerceIn(0f, 1f)

        val logoHsv = hsvOf(rgbOf(total[0], total[1], total[2], total[3]))
        val fieldHsv = hsvOf(rgbOf(total[4], total[5], total[6], total[7]))
        // A dark, colourless logo on a coloured background (black on yellow, say) can't glow on a dark screen:
        // light up the background instead, and the logo reads as the dark shape cut out of it.
        val fieldLit = measured != null && logoHsv[2] < 0.32f && logoHsv[1] < 0.3f && fieldHsv[1] >= 0.25f && fieldHsv[2] > 0.35f
        val fieldColoured = fieldHsv[1] >= 0.2f && fieldHsv[2] > 0.2f
        // The app's colour, bright: tints the screen, the rim and any white characters.
        val tint = dominantHue(colors)?.let { brightHue(it, 0.8f, 1f) }

        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val size = sizePx.toFloat()
        val path = maskPath(shape, size)

        // The screen: near-black, tinted from the app's colour, a little lighter at the top.
        val tileTop = if (tint == null) 0xFF181A20.toInt() else mix(0xFF0B0E14.toInt(), tint, if (dark) 0.2f else 0.26f)
        val tileBottom = if (tint == null) 0xFF08090C.toInt() else mix(0xFF040609.toInt(), tint, if (dark) 0.08f else 0.12f)
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, size, tileTop, tileBottom, Shader.TileMode.CLAMP)
        })
        canvas.save()
        canvas.clipPath(path)
        canvas.drawRect(0f, 0f, size, size, Paint().apply {
            shader = RadialGradient(size / 2, size * 0.46f, size * 0.74f, intArrayOf(0, 0, 0x73000000), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        })

        val cell = size / g
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = cell * 1.24f
            textScaleX = 1.18f
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = cell * 0.045f
        }
        // Phosphor bloom behind the bright characters.
        val glow = Paint(paint).apply { maskFilter = BlurMaskFilter(cell * 0.6f, BlurMaskFilter.Blur.NORMAL) }
        val baseline = cell / 2 - (paint.descent() + paint.ascent()) / 2
        val ramp = ASCII_RAMP
        val dot = ((tint?.let { mix(Color.WHITE, it, 0.35f) } ?: Color.WHITE) and 0x00FFFFFF) or (0x3A shl 24)
        for (cy in 0 until g) for (cx in 0 until g) {
            val i = cy * g + cx
            if (cellA[i] < 0.4f) continue
            val lit = if (fieldLit) 1f - cellV[i] else cellV[i]
            val x = cx * cell + cell / 2
            val y = cy * cell + baseline
            val index: Int
            if (lit >= 0.3f) {
                // The logo: dense, bright, saturated characters.
                val level = ((lit - 0.3f) / 0.7f).coerceIn(0f, 1f)
                index = 8 + (level * (ramp.length - 9)).roundToInt()
                val c = phosphor(if (fieldLit) cellField[i] else cellLogo[i], tint)
                glow.color = (c and 0x00FFFFFF) or ((0x34 + 0x5C * level).toInt() shl 24)
                canvas.drawText(ramp, index, index + 1, x, y, glow)
                paint.color = c
            } else if (fieldLit) {
                // The dark logo cut out of a lit background: just a faint dot.
                index = 1
                paint.color = (fieldTone(cellField[i]) and 0x00FFFFFF) or (0x48 shl 24)
            } else if (fieldColoured) {
                // The icon's coloured background as a calmer texture, so the app keeps its colour at a glance.
                index = 3 + (cx * 3 + cy * 5) % 4
                paint.color = (fieldTone(cellField[i]) and 0x00FFFFFF) or (0xD2 shl 24)
            } else {
                // White or black backgrounds become a faint dot grid on the screen.
                index = 1
                paint.color = dot
            }
            canvas.drawText(ramp, index, index + 1, x, y, paint)
        }
        // Faint scanlines and a glassy sheen on top, like a little terminal screen.
        val pitch = maxOf(3f, size / 48f)
        val line = Paint().apply { color = 0x1A000000 }
        var sy = pitch * 0.5f
        while (sy < size) {
            canvas.drawRect(0f, sy, size, sy + pitch / 3f, line)
            sy += pitch
        }
        canvas.drawRect(0f, 0f, size, size * 0.5f, Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, size * 0.5f, 0x1CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        })
        canvas.restore()
        // A lit rim, so the dark tile still stands apart on dark wallpapers.
        val rim = tint?.let { mix(it, Color.WHITE, 0.45f) } ?: Color.WHITE
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = size * 0.018f
            shader = LinearGradient(
                0f, 0f, 0f, size,
                (rim and 0x00FFFFFF) or ((if (dark) 0x70 else 0x60) shl 24),
                ((tint ?: Color.WHITE) and 0x00FFFFFF) or (0x26 shl 24),
                Shader.TileMode.CLAMP,
            )
        })
        return out
    }

    // ---- helpers ------------------------------------------------------------------------------------

    /** Character ramp from empty to densest, monospace. */
    private const val ASCII_RAMP = " .,:;-=+*ox%#&8@"

    /**
     * A logo character's colour on the dark screen: the app's own hue at full brightness and pushed saturation.
     * White, grey or black logos light up near-white, warmed with the app's [tint].
     */
    private fun phosphor(c: Int, tint: Int?): Int {
        val hsv = hsvOf(c)
        if (hsv[1] < 0.16f) return if (tint == null) Color.rgb(238, 242, 248) else mix(Color.rgb(248, 250, 253), tint, 0.18f)
        hsv[1] = (hsv[1] * 1.2f + 0.12f).coerceIn(0.6f, 1f)
        hsv[2] = 1f
        return Color.HSVToColor(hsv)
    }

    /** A coloured background as texture: the same hue, rich but darker than the logo so the logo stays on top. */
    private fun fieldTone(c: Int): Int {
        val hsv = hsvOf(c)
        if (hsv[1] < 0.12f) return Color.rgb(150, 156, 166)
        hsv[1] = (hsv[1] * 1.15f + 0.1f).coerceIn(0.55f, 1f)
        hsv[2] = 0.64f
        return Color.HSVToColor(hsv)
    }

    /**
     * The icon's dominant colour: the busiest hue among its saturated pixels (so a gradient or a multi-colour logo
     * still gives one clear colour, not a muddy average). Null for black-and-white icons.
     */
    internal fun dominantHue(px: IntArray): Int? {
        val bins = 12
        val weight = FloatArray(bins)
        val r = FloatArray(bins)
        val gr = FloatArray(bins)
        val b = FloatArray(bins)
        val hsv = FloatArray(3)
        var any = 0f
        for (p in px) {
            if (Color.alpha(p) < 128) continue
            Color.colorToHSV(p, hsv)
            any += 1f
            if (hsv[1] < 0.25f || hsv[2] < 0.2f) continue
            val bin = ((hsv[0] / 360f) * bins).toInt().coerceIn(0, bins - 1)
            val w = hsv[1] * hsv[2]
            weight[bin] += w
            r[bin] += Color.red(p) * w; gr[bin] += Color.green(p) * w; b[bin] += Color.blue(p) * w
        }
        var best = 0
        for (i in 1 until bins) if (weight[i] > weight[best]) best = i
        if (any == 0f || weight[best] < any * 0.03f) return null
        return rgbOf(r[best], gr[best], b[best], weight[best])
    }

    /** [c]'s hue at saturation [s] and value [v]. */
    private fun brightHue(c: Int, s: Float, v: Float): Int {
        val hsv = hsvOf(c)
        hsv[1] = s
        hsv[2] = v
        return Color.HSVToColor(hsv)
    }

    private fun hsvOf(c: Int): FloatArray = FloatArray(3).also { Color.colorToHSV(c, it) }

    private fun rgbOf(r: Float, g: Float, b: Float, w: Float): Int =
        if (w <= 0f) Color.BLACK else Color.rgb((r / w).toInt().coerceIn(0, 255), (g / w).toInt().coerceIn(0, 255), (b / w).toInt().coerceIn(0, 255))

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

    private fun hasSquareForeground(drawable: AdaptiveIconDrawable, sizePx: Int): Boolean {
        val fg = drawable.foreground ?: return false
        val n = 64
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val bleed = n / 4
        fg.setBounds(-bleed, -bleed, n + bleed, n + bleed)
        fg.draw(Canvas(bmp))
        return squareBounds(bmp, minFill = 0.5f) != null
    }

    fun tile(drawable: Drawable, dark: Boolean, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bleed = (sizePx * 0.25f).toInt()
        if (drawable is AdaptiveIconDrawable) {
            // A dark logo (black text on yellow, say) would vanish on the dark tile: keep its own background then.
            // So would a foreground that is itself a solid square (some themed icons): on the dark tile it reads as a
            // pasted-on square. Keep its own background so the square blends into it.
            val background = if (dark && !hasDarkForeground(drawable) && !hasSquareForeground(drawable, sizePx)) darkTile() else drawable.background
            background?.apply { setBounds(-bleed, -bleed, sizePx + bleed, sizePx + bleed); draw(canvas) }
            drawable.foreground?.apply { setBounds(-bleed, -bleed, sizePx + bleed, sizePx + bleed); draw(canvas) }
        } else {
            val icon = drawable.toBitmap(sizePx, sizePx)
            val square = squareBounds(icon)
            if (square != null) {
                // Already a full square tile (some apps, and some phone themes, hand out a flat square bitmap):
                // shrunk onto our tile it showed as a white square inside a dark one. Let it fill the shape instead.
                canvas.drawBitmap(icon, square, android.graphics.RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                return bitmap
            }
            val background = if (dark) darkTile() else ColorDrawable(Color.WHITE)
            background.setBounds(0, 0, sizePx, sizePx)
            background.draw(canvas)
            val inset = sizePx * 0.14f
            canvas.drawBitmap(icon, null, android.graphics.RectF(inset, inset, sizePx - inset, sizePx - inset), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return bitmap
    }

    /**
     * The opaque square a legacy icon is drawn as, when it is one (a filled, roughly square block covering most of
     * the bitmap, corners included, with at most a little rounding), else null for ordinary shaped logos.
     */
    internal fun squareBounds(icon: Bitmap, minFill: Float = 0.6f): android.graphics.Rect? {
        val n = icon.width
        if (n < 8 || icon.height != n) return null
        val px = IntArray(n * n)
        icon.getPixels(px, 0, n, 0, 0, n, n)
        var l = n
        var t = n
        var r = -1
        var b = -1
        for (y in 0 until n) for (x in 0 until n) {
            if (Color.alpha(px[y * n + x]) > 200) {
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > b) b = y
            }
        }
        val w = r - l + 1
        val h = b - t + 1
        if (w < n * minFill || h < n * minFill || kotlin.math.abs(w - h) > n * 0.06f) return null
        // Filled: nearly every pixel inside the box is opaque, and so are points close to its corners (a round or
        // irregular logo leaves its corners empty).
        var opaque = 0
        for (y in t..b) for (x in l..r) if (Color.alpha(px[y * n + x]) > 200) opaque++
        if (opaque < w * h * 0.93f) return null
        val k = (w * 0.12f).toInt()
        val corners = listOf(l + k to t + k, r - k to t + k, l + k to b - k, r - k to b - k)
        if (corners.any { (x, y) -> Color.alpha(px[y * n + x]) <= 200 }) return null
        // Trim the bitmap's own rounded corners (their radius is where the top row turns opaque) so the shape
        // mask, not those corners, makes the outline: a 45° point on a corner arc sits 0.3 × radius in from each side.
        var radius = 0
        while (l + radius < r && Color.alpha(px[t * n + l + radius]) <= 200) radius++
        val trim = (radius * 0.32f + w * 0.01f).toInt().coerceAtMost(w / 6)
        return android.graphics.Rect(l + trim, t + trim, r + 1 - trim, b + 1 - trim)
    }

    private fun darkTile(): Drawable = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(DARK_TOP, DARK_BOTTOM))

    /** Outline for [shape]; System asks the phone for its own icon mask. */
    fun maskPath(shape: IconShape, size: Float): Path =
        if (shape == IconShape.System) {
            Path(AdaptiveIconDrawable(ColorDrawable(), ColorDrawable()).apply { setBounds(0, 0, size.roundToInt(), size.roundToInt()) }.iconMask)
        } else {
            IconShapes.path(shape, size)
        }

    /**
     * A tile with continuous corners: straight sides that ease into the curve instead of meeting it at a point. (The
     * superellipse this used to be bulges along its sides, which is what makes lookalike tiles look inflated.)
     */
    fun squircle(size: Float): Path = Path().apply {
        val r = size * 0.276f
        // Distances along each side and into the corner, as fractions of the radius.
        val a = 1.528665f * r
        val b = 1.088493f * r
        val c = 0.868407f * r
        val d = 0.669934f * r
        val e = 0.065496f * r
        val f = 0.631494f * r
        val g = 0.074911f * r
        val h = 0.372824f * r
        val k = 0.169060f * r
        // [at] turns "this far from the corner, along the side we arrive on and the side we leave on" into a point.
        fun corner(at: (Float, Float) -> Pair<Float, Float>) {
            fun to(x: Float, y: Float) = at(x, y).let { lineTo(it.first, it.second) }
            fun curve(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) {
                val p = at(x1, y1)
                val q = at(x2, y2)
                val end = at(x, y)
                cubicTo(p.first, p.second, q.first, q.second, end.first, end.second)
            }
            to(a, 0f)
            curve(b, 0f, c, 0f, d, e)
            to(f, g)
            curve(h, k, k, h, g, f)
            curve(e, d, 0f, c, 0f, b)
            to(0f, a)
        }
        moveTo(a, 0f)
        corner { x, y -> size - x to y }
        corner { x, y -> size - y to size - x }
        corner { x, y -> x to size - y }
        corner { x, y -> y to x }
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
