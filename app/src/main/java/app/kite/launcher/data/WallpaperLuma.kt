package app.kite.launcher.data

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** How bright (0..1) each spot of the wallpaper is, on a small grid. */
class LumaMap(private val w: Int, private val h: Int, private val luma: FloatArray) {
    val aspect: Float get() = w.toFloat() / h

    /** Mean and spread of brightness over a rectangle given in 0..1 wallpaper coordinates. */
    fun stats(left: Float, top: Float, right: Float, bottom: Float): Pair<Float, Float> {
        val x0 = (left * w).toInt().coerceIn(0, w - 1)
        val x1 = (right * w).toInt().coerceIn(x0 + 1, w)
        val y0 = (top * h).toInt().coerceIn(0, h - 1)
        val y1 = (bottom * h).toInt().coerceIn(y0 + 1, h)
        var sum = 0f
        var sq = 0f
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val v = luma[y * w + x]
            sum += v
            sq += v * v
            n++
        }
        if (n == 0) return 0.5f to 0f
        val mean = sum / n
        return mean to sqrt(max(0f, sq / n - mean * mean))
    }

    companion object {
        fun of(bitmap: Bitmap): LumaMap {
            val gw = 72
            val gh = max(2, (gw * bitmap.height.toFloat() / bitmap.width).toInt())
            val soft = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
            val small = Bitmap.createScaledBitmap(soft, gw, gh, true)
            val px = IntArray(gw * gh)
            small.getPixels(px, 0, gw, 0, 0, gw, gh)
            val luma = FloatArray(px.size) { i ->
                val c = px[i]
                fun lin(v: Int): Float = (v / 255f).let { if (it <= 0.04045f) it / 12.92f else ((it + 0.055f) / 1.055f).pow(2.4f) }
                0.2126f * lin((c shr 16) and 255) + 0.7152f * lin((c shr 8) and 255) + 0.0722f * lin(c and 255)
            }
            return LumaMap(gw, gh, luma)
        }
    }
}

/** What an icon on one spot of the wallpaper should look like to stay readable. */
data class CellTone(val text: Color, val plate: Color?)

/**
 * Contrast-aware icons: knows the wallpaper's brightness map so each home icon can pick light or dark text and,
 * on busy or low-contrast spots, a soft backing. Uses Fluid AI's own wallpaper copy, or the system wallpaper
 * when Android lets the launcher read it; otherwise there's no map and icons keep the global look.
 */
object WallpaperLuma {
    private val _map = MutableStateFlow<LumaMap?>(null)
    val map: StateFlow<LumaMap?> = _map.asStateFlow()

    fun update(bitmap: Bitmap?) {
        _map.value = bitmap?.let { runCatching { LumaMap.of(it) }.getOrNull() }
    }

    /** Reads the system wallpaper if allowed (many phones refuse; that's fine). */
    suspend fun loadSystem(context: Context) = withContext(Dispatchers.Default) {
        if (WallpaperStore.image.value != null) return@withContext // our own copy feeds the map
        val drawable = runCatching { WallpaperManager.getInstance(context).drawable }.getOrNull()
        val bitmap = when (drawable) {
            null -> null
            is BitmapDrawable -> drawable.bitmap
            else -> runCatching {
                val bw = drawable.intrinsicWidth.takeIf { it > 0 } ?: 540
                val bh = drawable.intrinsicHeight.takeIf { it > 0 } ?: 1170
                val s = min(1f, 540f / bw)
                Bitmap.createBitmap((bw * s).toInt().coerceAtLeast(1), (bh * s).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
                    drawable.setBounds(0, 0, it.width, it.height)
                    drawable.draw(Canvas(it))
                }
            }.getOrNull()
        }
        update(bitmap)
    }

    /**
     * The tone for a cell at [left]..[bottom] (0..1 of the screen), on a screen of [screenAspect] (w/h), with the
     * wallpaper scaled to cover the screen height and panned by [pan] (0..1) across pages.
     */
    fun tone(map: LumaMap, screenAspect: Float, pan: Float, left: Float, top: Float, right: Float, bottom: Float, lightText: Boolean): CellTone {
        // Map screen fractions onto wallpaper fractions (cover by height, pan horizontally).
        val visible = (screenAspect / map.aspect).coerceAtMost(1f)
        val start = (1f - visible) * pan.coerceIn(0f, 1f)
        fun wx(f: Float) = start + f * visible
        val (mean, spread) = map.stats(wx(left), top, wx(right), bottom)
        fun contrast(a: Float, b: Float) = (max(a, b) + 0.05f) / (min(a, b) + 0.05f)
        val whiteC = contrast(1f, mean)
        val blackC = contrast(0.01f, mean)
        // Every name keeps the home screen's one text colour: flipping single names to black or white made a
        // mixed, messy look on colourful wallpapers. Where that colour is hard to read, a soft backing helps instead.
        val best = if (lightText) whiteC else blackC
        val text = if (lightText) Color.White else Color(0xE6000000)
        val busy = spread > 0.16f
        val poor = best < 2.2f
        val plate = when {
            best >= 4.5f && !busy -> null
            lightText -> Color.Black.copy(alpha = if (busy || poor) 0.34f else 0.26f)
            else -> Color.White.copy(alpha = if (busy || poor) 0.5f else 0.38f)
        }
        return CellTone(text, plate)
    }
}
