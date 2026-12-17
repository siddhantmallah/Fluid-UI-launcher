package app.kite.launcher.ui.linux

import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime

/**
 * The desktop layout. Each style is an original take on a familiar Linux desktop (no logos, no copied artwork):
 * panel placement, dock, window chrome, wallpaper and the default palette all follow the style.
 */
enum class DesktopStyle(
    val id: String,
    val title: String,
    val blurb: String,
    val defaultPalette: String,
    /** Light/dark palette pair offered by `theme light|dark`; null when the style has only one. */
    val lightPalette: String? = null,
    val darkPalette: String? = null,
) {
    Glass("glass", "Glass", "frosted widgets, a swelling dock, control centre", "glass", "glass", "glass-dark"),
    Fluid("fluid", "Fluid (original)", "floating panel, bottom dock, otter teal", "otter"),
    Elementary("elementary", "elementary style", "slim top panel, centred floating dock", "elementary", "elementary", "elementary-dark"),
    Ubuntu("ubuntu", "Ubuntu style", "Activities bar, dock on the left, orange accent", "yaru"),
    Kali("kali", "Kali style", "Xfce-like top panel, workspaces, two-line prompt", "kali");

    /** Window / card corner radius. */
    val corner: Dp
        get() = when (this) {
            Glass -> 24.dp
            Fluid -> 18.dp
            Elementary -> 12.dp
            Ubuntu -> 12.dp
            Kali -> 5.dp
        }

    /** Sans-serif chrome for the GNOME-family desktops, monospace for the hacker-ish ones. */
    val sansChrome: Boolean get() = this == Glass || this == Elementary || this == Ubuntu

    /** Label for the app overview. */
    val overviewTitle: String
        get() = when (this) {
            Fluid, Ubuntu -> "Activities"
            Glass -> "Apps"
            Elementary, Kali -> "Applications"
        }

    companion object {
        fun byId(id: String?): DesktopStyle = entries.firstOrNull { it.id == id } ?: Glass

        /** Ids plus a few aliases (`theme pantheon`, `theme gnome`, `theme xfce`). */
        fun find(name: String): DesktopStyle? {
            val n = name.trim().lowercase()
            entries.firstOrNull { it.id == n }?.let { return it }
            return when (n) {
                "pantheon", "eos", "elementaryos", "elementary-os" -> Elementary
                "frosted", "new" -> Glass
                "gnome", "ubuntu-style" -> Ubuntu
                "xfce", "kali-style" -> Kali
                "original", "otter-desktop" -> Fluid
                else -> null
            }
        }
    }
}

val LocalDesktopStyle = staticCompositionLocalOf { DesktopStyle.Fluid }

/** Linux mode's own preferences file: the chosen desktop style and colour palette. */
object LinuxPrefs {
    private const val FILE = "linux_mode"
    private const val KEY_STYLE = "style"
    private const val KEY_PALETTE = "palette"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private const val KEY_GLASS = "glass_default"

    /** Glass is the default look. The old default ("fluid") moves to it once; a style picked since then is kept. */
    fun style(context: Context): DesktopStyle {
        val p = prefs(context)
        if (!p.contains(KEY_GLASS)) {
            p.edit().putBoolean(KEY_GLASS, true).apply {
                if (p.getString(KEY_STYLE, "fluid") == "fluid") remove(KEY_STYLE).remove(KEY_PALETTE)
            }.apply()
        }
        return DesktopStyle.byId(p.getString(KEY_STYLE, null))
    }

    /** The colours a style starts with; Glass follows the phone's dark theme. */
    fun defaultPalette(context: Context, style: DesktopStyle): String {
        val night = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        return if (style == DesktopStyle.Glass && night) style.darkPalette ?: style.defaultPalette else style.defaultPalette
    }

    /** Saved palette, or the style's default when none was picked yet. */
    fun palette(context: Context, style: DesktopStyle): String =
        prefs(context).getString(KEY_PALETTE, null)?.takeIf { id -> LinuxPalettes.all.any { it.id == id } } ?: defaultPalette(context, style)

    fun save(context: Context, style: DesktopStyle, paletteId: String) {
        prefs(context).edit().putString(KEY_STYLE, style.id).putString(KEY_PALETTE, paletteId).apply()
    }
}

/** Window / card shape for the current style. */
@Composable
fun panelShape(): RoundedCornerShape = RoundedCornerShape(LocalDesktopStyle.current.corner)

/** Text style for desktop chrome (panels, dock labels): sans for elementary/Ubuntu, mono otherwise. */
@Composable
fun uiStyle(color: Color, size: TextUnit = 12.sp, bold: Boolean = false): TextStyle {
    val sans = LocalDesktopStyle.current.sansChrome
    return if (!sans) monoStyle(color, size, bold) else TextStyle(
        fontFamily = FontFamily.SansSerif,
        color = color,
        fontSize = size,
        lineHeight = (size.value * 1.3f).sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
    )
}

/** Wall clock that ticks on the minute (the panels only show hours and minutes). */
@Composable
fun rememberMinuteClock(): LocalDateTime {
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
        }
    }
    return now
}
