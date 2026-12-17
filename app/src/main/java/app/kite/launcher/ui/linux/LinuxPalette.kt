package app.kite.launcher.ui.linux

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** Semantic terminal colours. Output stores tones, not colours, so `theme` recolours the whole scrollback. */
enum class Tone { Fg, Dim, Accent, Accent2, Green, Yellow, Red, Blue, Magenta, Cyan, White }

/** One Linux-mode colour scheme: desktop shell, panels and the 8-colour terminal palette. */
@Immutable
data class LinuxPalette(
    val id: String,
    val title: String,
    /** Deep background (top) and its gradient partner (bottom). */
    val bg: Color,
    val bg2: Color,
    /** Panel fill (drawn translucent) and a raised variant for hovers / chips. */
    val surface: Color,
    val surfaceHi: Color,
    val border: Color,
    val fg: Color,
    val dim: Color,
    val accent: Color,
    val accent2: Color,
    val green: Color,
    val yellow: Color,
    val red: Color,
    val blue: Color,
    val magenta: Color,
    val cyan: Color,
    /** Light scheme: dark text on a pale desktop (elementary style). */
    val light: Boolean = false,
) {
    fun tone(t: Tone): Color = when (t) {
        Tone.Fg -> fg
        Tone.Dim -> dim
        Tone.Accent -> accent
        Tone.Accent2 -> accent2
        Tone.Green -> green
        Tone.Yellow -> yellow
        Tone.Red -> red
        Tone.Blue -> blue
        Tone.Magenta -> magenta
        Tone.Cyan -> cyan
        Tone.White -> if (light) fg else Color.White
    }

    /** Green → yellow → red as [load] climbs, like htop meters. */
    fun heat(load: Float): Color = when {
        load < 0.5f -> lerp(green, yellow, (load / 0.5f).coerceIn(0f, 1f))
        else -> lerp(yellow, red, ((load - 0.5f) / 0.5f).coerceIn(0f, 1f))
    }

    val panel: Color get() = surface.copy(alpha = 0.72f)
    val ansi: List<Color> get() = listOf(red, green, yellow, blue, magenta, cyan, accent, fg)
}

object LinuxPalettes {
    val GlassLight = LinuxPalette(
        id = "glass", title = "Glass · light",
        bg = Color(0xFFF2F5FA), bg2 = Color(0xFFE6ECF5),
        surface = Color(0xFFFFFFFF), surfaceHi = Color(0xFFFFFFFF), border = Color(0xFFD5DCE8),
        fg = Color(0xFF1D1D1F), dim = Color(0xFF63666E),
        accent = Color(0xFF0A7AFF), accent2 = Color(0xFF5E5CE6),
        green = Color(0xFF28A948), yellow = Color(0xFFE08600), red = Color(0xFFE5342B),
        blue = Color(0xFF0A7AFF), magenta = Color(0xFFA048D4), cyan = Color(0xFF1C93AB),
        light = true,
    )
    /**
     * For words straight on clear glass: white, in light and dark, like the wallpaper's own labels. Panels that are paper-like
     * (popovers) keep the palette's own colours.
     */
    fun onGlass(p: LinuxPalette): LinuxPalette = GlassDark.copy(
        id = p.id, title = p.title, fg = Color.White, dim = Color.White.copy(alpha = 0.70f),
        // Chips and lines on the glass: the same slate a shade lighter, never black holes or white wires.
        bg = if (p.light) Color(0xFF5D6B8A) else Color(0xFF3B4560), border = if (p.light) Color(0xFF93A3C4) else Color(0xFF5F6C8C),
        surface = if (p.light) Color(0xFF4A5672) else Color(0xFF2A3145), surfaceHi = if (p.light) Color(0xFF5D6B8A) else Color(0xFF3B4560),
    ).let {
        // On bright glass the colours themselves have to be lighter to be read.
        if (!p.light) it else it.copy(
            accent = Color(0xFFA9D3FF), accent2 = Color(0xFFCFCBFF), blue = Color(0xFFA9D3FF), cyan = Color(0xFFA6ECFF),
            green = Color(0xFF8CF5A8), yellow = Color(0xFFFFDB8A), red = Color(0xFFFFC2BC), magenta = Color(0xFFF3CBFF),
        )
    }
    val GlassDark = LinuxPalette(
        id = "glass-dark", title = "Glass · dark",
        bg = Color(0xFF12151D), bg2 = Color(0xFF1A1E29),
        surface = Color(0xFF1E222D), surfaceHi = Color(0xFF2B303E), border = Color(0xFF3B4254),
        fg = Color(0xFFF5F5F7), dim = Color(0xFFA7ABB6),
        accent = Color(0xFF409CFF), accent2 = Color(0xFF8E8CFF),
        green = Color(0xFF32D158), yellow = Color(0xFFFFB340), red = Color(0xFFFF6961),
        blue = Color(0xFF409CFF), magenta = Color(0xFFDA8FFF), cyan = Color(0xFF70D7FF),
    )
    val Otter = LinuxPalette(
        id = "otter", title = "Otter (teal)",
        bg = Color(0xFF07131A), bg2 = Color(0xFF0B1F27),
        surface = Color(0xFF10222B), surfaceHi = Color(0xFF173341), border = Color(0xFF24485A),
        fg = Color(0xFFD9EEF2), dim = Color(0xFF6E8E99),
        accent = Color(0xFF2DD4BF), accent2 = Color(0xFF7DD3FC),
        green = Color(0xFF4ADE80), yellow = Color(0xFFFACC15), red = Color(0xFFF87171),
        blue = Color(0xFF60A5FA), magenta = Color(0xFFE879F9), cyan = Color(0xFF22D3EE),
    )
    val Matrix = LinuxPalette(
        id = "matrix", title = "Matrix",
        bg = Color(0xFF020803), bg2 = Color(0xFF041207),
        surface = Color(0xFF07170B), surfaceHi = Color(0xFF0C2612), border = Color(0xFF14421E),
        fg = Color(0xFFB8F5C4), dim = Color(0xFF3F7A4C),
        accent = Color(0xFF39FF6A), accent2 = Color(0xFF9DFFB4),
        green = Color(0xFF39FF6A), yellow = Color(0xFFD4FF57), red = Color(0xFFFF5C5C),
        blue = Color(0xFF4DE3A0), magenta = Color(0xFF8CFFB0), cyan = Color(0xFF5CFFD2),
    )
    val Amber = LinuxPalette(
        id = "amber", title = "Amber CRT",
        bg = Color(0xFF0E0904), bg2 = Color(0xFF1A1006),
        surface = Color(0xFF1C1307), surfaceHi = Color(0xFF2B1D0A), border = Color(0xFF4A3212),
        fg = Color(0xFFFFD9A0), dim = Color(0xFF9A7442),
        accent = Color(0xFFFFB000), accent2 = Color(0xFFFFCF66),
        green = Color(0xFFE5C04A), yellow = Color(0xFFFFB000), red = Color(0xFFFF6B3D),
        blue = Color(0xFFFFC870), magenta = Color(0xFFFF9E5E), cyan = Color(0xFFFFE0A3),
    )
    val Nord = LinuxPalette(
        id = "nord", title = "Arctic blue",
        bg = Color(0xFF1B202A), bg2 = Color(0xFF232A36),
        surface = Color(0xFF29303D), surfaceHi = Color(0xFF343C4C), border = Color(0xFF434C5E),
        fg = Color(0xFFE5E9F0), dim = Color(0xFF8792A8),
        accent = Color(0xFF88C0D0), accent2 = Color(0xFF81A1C1),
        green = Color(0xFFA3BE8C), yellow = Color(0xFFEBCB8B), red = Color(0xFFBF616A),
        blue = Color(0xFF5E81AC), magenta = Color(0xFFB48EAD), cyan = Color(0xFF8FBCBB),
    )
    val Dusk = LinuxPalette(
        id = "dusk", title = "Vampire dusk",
        bg = Color(0xFF181824), bg2 = Color(0xFF211F33),
        surface = Color(0xFF262438), surfaceHi = Color(0xFF332F4A), border = Color(0xFF46405F),
        fg = Color(0xFFF2F0FA), dim = Color(0xFF8E88AE),
        accent = Color(0xFFBD93F9), accent2 = Color(0xFFFF79C6),
        green = Color(0xFF50FA7B), yellow = Color(0xFFF1FA8C), red = Color(0xFFFF5555),
        blue = Color(0xFF8BE9FD), magenta = Color(0xFFFF79C6), cyan = Color(0xFF8BE9FD),
    )

    /** elementary style, light (default): calm silver desktop, blueberry accent. */
    val ElementaryLight = LinuxPalette(
        id = "elementary", title = "elementary style · light",
        bg = Color(0xFFE9EEF3), bg2 = Color(0xFFF4EEE8),
        surface = Color(0xFFFAFAFA), surfaceHi = Color(0xFFFFFFFF), border = Color(0xFFD4D7DC),
        fg = Color(0xFF333333), dim = Color(0xFF7E8087),
        accent = Color(0xFF3689E6), accent2 = Color(0xFF7A36B1),
        green = Color(0xFF3A9104), yellow = Color(0xFFC07F0A), red = Color(0xFFC6262E),
        blue = Color(0xFF0D52BF), magenta = Color(0xFF7A36B1), cyan = Color(0xFF0E9A83),
        light = true,
    )
    val ElementaryDark = LinuxPalette(
        id = "elementary-dark", title = "elementary style · dark",
        bg = Color(0xFF1E2126), bg2 = Color(0xFF2A2730),
        surface = Color(0xFF2B2E33), surfaceHi = Color(0xFF363A40), border = Color(0xFF474B52),
        fg = Color(0xFFF2F2F2), dim = Color(0xFF9EA2A8),
        accent = Color(0xFF64BAFF), accent2 = Color(0xFFCD9EF7),
        green = Color(0xFF9BDB4D), yellow = Color(0xFFFFE16B), red = Color(0xFFED5353),
        blue = Color(0xFF64BAFF), magenta = Color(0xFFCD9EF7), cyan = Color(0xFF43D6B5),
    )
    /** Ubuntu style: aubergine fading to charcoal, orange accent, Tango-ish terminal colours. */
    val Yaru = LinuxPalette(
        id = "yaru", title = "Ubuntu style · aubergine",
        bg = Color(0xFF2A0F22), bg2 = Color(0xFF171316),
        surface = Color(0xFF2C2C2C), surfaceHi = Color(0xFF383838), border = Color(0xFF4A4646),
        fg = Color(0xFFF7F7F7), dim = Color(0xFFAEA79F),
        accent = Color(0xFFE95420), accent2 = Color(0xFFE08AC4),
        green = Color(0xFF8AE234), yellow = Color(0xFFFCE94F), red = Color(0xFFEF2929),
        blue = Color(0xFF729FCF), magenta = Color(0xFFAD7FA8), cyan = Color(0xFF34E2E2),
    )
    /** Kali style: blue-black, cool blue with red highlights. */
    val Kali = LinuxPalette(
        id = "kali", title = "Kali style · midnight",
        bg = Color(0xFF080C14), bg2 = Color(0xFF0F1726),
        surface = Color(0xFF121A28), surfaceHi = Color(0xFF1A2536), border = Color(0xFF283750),
        fg = Color(0xFFE3EAF5), dim = Color(0xFF7C88A0),
        accent = Color(0xFF3E8BFF), accent2 = Color(0xFFFF4D5E),
        green = Color(0xFF3FD07A), yellow = Color(0xFFF2C14E), red = Color(0xFFFF4D5E),
        blue = Color(0xFF4C9BFF), magenta = Color(0xFFC678DD), cyan = Color(0xFF4FD6E8),
    )

    val all = listOf(GlassLight, GlassDark, Otter, Matrix, Amber, Nord, Dusk, ElementaryLight, ElementaryDark, Yaru, Kali)

    /** Accepts ids and a few friendly aliases (`theme green`, `theme dracula`, …). */
    fun find(name: String): LinuxPalette? {
        val n = name.trim().lowercase()
        all.firstOrNull { it.id == n }?.let { return it }
        return when (n) {
            "aubergine", "orange-dark" -> Yaru
            "midnight" -> Kali
            "silver", "elementary-light" -> ElementaryLight
            "teal", "default", "fluid" -> Otter
            "green", "hacker" -> Matrix
            "crt", "orange", "retro" -> Amber
            "blue", "arctic", "nordic", "frost" -> Nord
            "purple", "dracula", "vampire", "night" -> Dusk
            else -> null
        }
    }

    fun byId(id: String): LinuxPalette = all.firstOrNull { it.id == id } ?: Otter
}

val LocalLinux = staticCompositionLocalOf { LinuxPalettes.Otter }

val Mono: FontFamily = FontFamily.Monospace

fun monoStyle(color: Color, size: TextUnit = 12.sp, bold: Boolean = false): TextStyle = TextStyle(
    fontFamily = Mono,
    color = color,
    fontSize = size,
    lineHeight = (size.value * 1.35f).sp,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
)
