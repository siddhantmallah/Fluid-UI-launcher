package app.kite.launcher.data

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/**
 * Quiet mode's colours, mixed from the wallpaper so the words look like they belong to it: [text] is nearly white (or
 * nearly black) with a breath of the wallpaper's own colour, [accent] is that colour at a readable strength, and [veil]
 * is its deep (or pale) shade, laid over the softened picture just strongly enough ([veilAlpha]) to read on.
 */
@Immutable
data class QuietInk(val text: Color, val accent: Color, val onAccent: Color, val veil: Color, val veilAlpha: Float) {
    val light: Boolean get() = text.luminance() > 0.5f

    companion object {
        /** What body text needs against its background. */
        private const val READABLE = 5.5f

        /**
         * [colors] are the wallpaper's main colours, most important first. [brightest] and [darkest] are how bright (0..1)
         * its lightest and darkest broad areas are. [preferDark] asks for dark text (a pale wallpaper in light theme).
         */
        fun of(colors: List<Int>, brightest: Float, darkest: Float, preferDark: Boolean): QuietInk {
            // The most colourful of the main colours carries the mood; a grey wallpaper stays grey.
            val pick = colors.maxByOrNull { c ->
                val (_, s, l) = hsl(c)
                s * (1f - kotlin.math.abs(l - 0.5f))
            } ?: 0xFF3A4A66.toInt()
            val (hue, saturation, _) = hsl(pick)
            val colourful = saturation.coerceAtMost(0.9f)
            fun shade(s: Float, l: Float) = Color.hsl(hue, s.coerceIn(0f, 1f), l)
            val text = if (preferDark) shade(colourful * 0.45f, 0.11f) else shade(colourful * 0.9f, 0.965f)
            val accent = if (preferDark) shade(colourful * 0.85f, 0.30f) else shade(colourful, 0.80f)
            val veil = if (preferDark) shade(colourful * 0.6f, 0.95f) else shade(colourful * 0.55f, 0.09f)
            // The thinnest veil that still lets the text read over the worst part of the picture.
            val worst = if (preferDark) darkest else brightest
            var alpha = 0.26f
            while (alpha < 0.78f && contrast(text.luminance(), worst * (1 - alpha) * (1 - alpha) + veil.luminance() * alpha) < READABLE) alpha += 0.04f
            return QuietInk(text, accent, if (preferDark) Color.White else shade(colourful * 0.6f, 0.12f), veil, alpha)
        }

        private fun hsl(c: Int): Triple<Float, Float, Float> {
            val r = ((c shr 16) and 255) / 255f
            val g = ((c shr 8) and 255) / 255f
            val b = (c and 255) / 255f
            val hi = max(r, max(g, b))
            val lo = min(r, min(g, b))
            val l = (hi + lo) / 2f
            val d = hi - lo
            if (d < 0.004f) return Triple(0f, 0f, l)
            val h = when (hi) {
                r -> ((g - b) / d + 6f) % 6f
                g -> (b - r) / d + 2f
                else -> (r - g) / d + 4f
            } * 60f
            return Triple(h.coerceIn(0f, 360f), (d / (1f - kotlin.math.abs(2f * l - 1f))).coerceIn(0f, 1f), l)
        }

        fun contrast(a: Float, b: Float) = (max(a, b) + 0.05f) / (min(a, b) + 0.05f)
    }
}
