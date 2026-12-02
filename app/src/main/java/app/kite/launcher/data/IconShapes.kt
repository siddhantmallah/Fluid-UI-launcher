package app.kite.launcher.data

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.BitmapShader
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Pixel's app icon shapes (Wallpaper & style → Icons). System keeps whatever shape the phone uses. */
enum class IconShape(val label: String) {
    System("System default"),
    Circle("Circle"),
    Square("Square"),
    Cookie4("4-sided cookie"),
    Cookie7("7-sided cookie"),
    Arch("Arch"),
}

object IconShapes {
    /** The shape's outline filling a [size] × [size] square. */
    fun path(shape: IconShape, size: Float): Path = Path().apply {
        when (shape) {
            IconShape.System, IconShape.Circle -> addCircle(size / 2, size / 2, size / 2, Path.Direction.CW)
            IconShape.Square -> addRoundRect(RectF(0f, 0f, size, size), size * 0.24f, size * 0.24f, Path.Direction.CW)
            IconShape.Cookie4 -> cookie(this, size, lobes = 4, depth = 0.11f, startDeg = 45.0)
            IconShape.Cookie7 -> cookie(this, size, lobes = 7, depth = 0.09f, startDeg = -90.0)
            IconShape.Arch -> {
                val r = size * 0.2f
                moveTo(0f, size / 2)
                arcTo(RectF(0f, 0f, size, size), 180f, 180f, false)
                lineTo(size, size - r)
                quadTo(size, size, size - r, size)
                lineTo(r, size)
                quadTo(0f, size, 0f, size - r)
                close()
            }
        }
    }

    /** A soft scalloped outline: the radius dips gently between [lobes] rounded bumps. */
    private fun cookie(path: Path, size: Float, lobes: Int, depth: Float, startDeg: Double) {
        val steps = 240
        val c = size / 2
        val start = startDeg * PI / 180
        for (i in 0..steps) {
            val t = 2 * PI * i / steps
            val r = c * (1 - depth * (1 - cos(lobes * (t - start))) / 2).toFloat()
            val x = c + r * cos(t).toFloat()
            val y = c + r * sin(t).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    /**
     * Redraws an adaptive icon's layers inside [shape], the way Pixel does. Icons that aren't adaptive (and icon
     * pack icons) already carry their own shape, so they're left alone.
     */
    fun shaped(drawable: Drawable, shape: IconShape, sizePx: Int): Drawable {
        if (shape == IconShape.System || drawable !is AdaptiveIconDrawable) return drawable
        // Adaptive layers are 1.5× the visible icon; the extra quarter on each side is the bleed the mask cuts off.
        val art = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val artCanvas = Canvas(art)
        val bleed = (sizePx * 0.25f).toInt()
        listOfNotNull(drawable.background, drawable.foreground).forEach { layer ->
            layer.setBounds(-bleed, -bleed, sizePx + bleed, sizePx + bleed)
            layer.draw(artCanvas)
        }
        // Fill the shape's outline with the artwork (anti-aliased edges).
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        Canvas(bitmap).drawPath(path(shape, sizePx.toFloat()), paint)
        art.recycle()
        return BitmapDrawable(Resources.getSystem(), bitmap)
    }

    /**
     * Android 16-style themed icon for an app that doesn't ship one: the icon's artwork turned into a single-colour
     * glyph (whichever of its light or dark parts stand out from the background), tinted with the wallpaper palette.
     */
    fun autoThemed(drawable: Drawable, background: Int, foreground: Int, resources: Resources): Drawable? {
        val n = 108
        val src = runCatching { drawable.toBitmap(n, n, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        val px = IntArray(n * n)
        src.getPixels(px, 0, n, 0, 0, n, n)
        val lum = FloatArray(px.size)
        var min = 1f
        var max = 0f
        for (i in px.indices) {
            val p = px[i]
            lum[i] = (0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)) / 255f
            if (Color.alpha(p) > 128) {
                if (lum[i] < min) min = lum[i]
                if (lum[i] > max) max = lum[i]
            }
        }
        if (max <= min) return null
        // The icon's own background sits around the edge: whatever contrasts with it is the glyph.
        val c = n / 2f
        var edge = 0f
        var edgeCount = 0
        for (y in 0 until n) for (x in 0 until n) {
            val dx = x - c
            val dy = y - c
            val d = dx * dx + dy * dy
            if (d > (n * 0.36f) * (n * 0.36f) && d < (n * 0.44f) * (n * 0.44f) && Color.alpha(px[y * n + x]) > 200) {
                edge += (lum[y * n + x] - min) / (max - min)
                edgeCount++
            }
        }
        val invert = edgeCount > 0 && edge / edgeCount > 0.5f
        val fr = Color.red(foreground)
        val fg = Color.green(foreground)
        val fb = Color.blue(foreground)
        for (i in px.indices) {
            var v = (lum[i] - min) / (max - min)
            if (invert) v = 1 - v
            // Sharpen into a clean glyph: faint tones drop out, strong ones go solid.
            v = ((v - 0.38f) / 0.24f).coerceIn(0f, 1f)
            v = v * v * (3 - 2 * v)
            val a = (Color.alpha(px[i]) * v).toInt()
            px[i] = Color.argb(a, fr, fg, fb)
        }
        src.setPixels(px, 0, n, 0, 0, n, n)
        // The glyph covers the visible icon; adaptive foregrounds are 1.5× that, plus a little breathing room.
        val glyph = InsetDrawable(BitmapDrawable(resources, src), 0.22f)
        return AdaptiveIconDrawable(ColorDrawable(background), glyph)
    }
}
