package app.kite.launcher.ui.theme

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.text.googlefonts.Font as GoogleFontFile

/**
 * Google Fonts, downloaded once through Play services' font provider and shared with other apps.
 * Every family ends with a system font of the same weight, so text shows straight away and still
 * looks right on phones without Play services.
 */
object KiteFonts {
    @Volatile private var cached: GoogleFont.Provider? = null
    @Volatile private var looked = false

    /** Play services' own signing certificates, read from the installed (system) package. */
    @SuppressLint("PackageManagerGetSignatures")
    @Suppress("DEPRECATION")
    private fun provider(context: Context): GoogleFont.Provider? {
        if (looked) return cached
        looked = true
        cached = runCatching {
            // No Play services (Huawei, Fire, AOSP), Play services turned off, or a stand-in without the fonts
            // provider: system fonts only, so nothing ever waits on or retries a download that can't happen.
            if (!app.kite.launcher.system.Gms.available(context)) return@runCatching null
            val pm = context.packageManager
            if (pm.resolveContentProvider(FONTS_AUTHORITY, 0) == null) return@runCatching null
            val sets = mutableListOf<List<ByteArray>>()
            val old = pm.getPackageInfo(GMS, PackageManager.GET_SIGNATURES).signatures
            if (!old.isNullOrEmpty()) sets += old.map { it.toByteArray() }
            if (Build.VERSION.SDK_INT >= 28) {
                val info = pm.getPackageInfo(GMS, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
                info?.apkContentsSigners?.takeIf { it.isNotEmpty() }?.let { s -> sets += s.map { it.toByteArray() } }
                info?.signingCertificateHistory?.forEach { sets += listOf(it.toByteArray()) }
            }
            if (sets.isEmpty()) null
            else GoogleFont.Provider(FONTS_AUTHORITY, GMS, sets.distinctBy { set -> set.joinToString { it.contentHashCode().toString() } })
        }.getOrNull()
        return cached
    }

    /**
     * [name] from Google Fonts in the given weights, falling back to the system [fallback] family
     * ("sans-serif", "serif", "monospace", "sans-serif-light", ...).
     */
    fun family(context: Context, name: String, fallback: String, vararg weights: FontWeight, italic: Boolean = false): FontFamily {
        val style = if (italic) FontStyle.Italic else FontStyle.Normal
        val p = provider(context.applicationContext)
        val fonts = weights.flatMap { w ->
            listOfNotNull(
                p?.let { GoogleFontFile(GoogleFont(name), it, w, style) },
                Font(DeviceFontFamilyName(fallback), w, style),
            )
        }
        return FontFamily(fonts)
    }

    private const val GMS = "com.google.android.gms"
    private const val FONTS_AUTHORITY = "com.google.android.gms.fonts"
}

@Composable
fun rememberGoogleFont(name: String, fallback: String, vararg weights: FontWeight, italic: Boolean = false): FontFamily {
    val context = LocalContext.current
    return remember(name, fallback, italic, weights.toList()) { KiteFonts.family(context, name, fallback, *weights, italic = italic) }
}
