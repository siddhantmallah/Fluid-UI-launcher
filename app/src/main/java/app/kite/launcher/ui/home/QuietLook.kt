package app.kite.launcher.ui.home

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.data.QuietClockStyle
import app.kite.launcher.data.QuietInk
import app.kite.launcher.data.WallpaperLuma
import app.kite.launcher.data.WallpaperStore
import app.kite.launcher.ui.adaptive.ModalBottomSheet
import app.kite.launcher.ui.theme.rememberGoogleFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** The colours Quiet mode writes in, mixed from the wallpaper. */
val LocalQuietInk = staticCompositionLocalOf { QuietInk.of(emptyList(), 0.5f, 0.1f, false) }

/** Opens Quiet mode's clock picker (long-press the clock, or the home menu). */
object QuietClockPicker {
    val open = mutableStateOf(false)
}

/** Reads the wallpaper once when it changes; nothing runs in between. */
@Composable
fun rememberQuietInk(enabled: Boolean, darkText: Boolean, lightTheme: Boolean): QuietInk {
    val context = LocalContext.current
    val map by WallpaperLuma.map.collectAsState()
    val own by WallpaperStore.image.collectAsState()
    var changes by remember { mutableIntStateOf(0) }
    if (enabled && Build.VERSION.SDK_INT >= 27) DisposableEffect(Unit) {
        val manager = WallpaperManager.getInstance(context)
        val listener = WallpaperManager.OnColorsChangedListener { _, _ -> changes++ }
        manager.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper()))
        onDispose { manager.removeOnColorsChangedListener(listener) }
    }
    val ink by produceState(QuietInk.of(emptyList(), 0.5f, 0.1f, darkText), enabled, darkText, lightTheme, map, own, changes) {
        if (!enabled) return@produceState
        value = withContext(Dispatchers.Default) {
            val colors = runCatching {
                val mine = own?.soft?.asAndroidBitmap()
                val found = when {
                    Build.VERSION.SDK_INT < 27 -> null
                    mine != null -> {
                        val soft = if (mine.config == Bitmap.Config.HARDWARE) mine.copy(Bitmap.Config.ARGB_8888, false) else mine
                        WallpaperColors.fromBitmap(Bitmap.createScaledBitmap(soft, 64, (64 * soft.height / soft.width).coerceAtLeast(1), true))
                    }
                    else -> WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                }
                listOfNotNull(found?.primaryColor, found?.secondaryColor, found?.tertiaryColor).map { it.toArgb() }
            }.getOrDefault(emptyList())
            // Broad areas, about the size of a line of text: that's what words sit on.
            val areas = map?.let { m -> (0 until 8).flatMap { y -> (0 until 4).map { x -> m.stats(x / 4f, y / 8f, (x + 1) / 4f, (y + 1) / 8f).first } } }
            // A wallpaper Android won't show us: expect a bright one.
            // A mostly pale picture stays pale, with dark words: darkening it would only make it muddy.
            val dark = darkText || (lightTheme && areas != null && areas.average() > 0.42)
            QuietInk.of(colors, areas?.max() ?: 0.6f, areas?.min() ?: 0.2f, dark)
        }
    }
    return ink
}

/** [hour] 0..23 and [minute] as spoken: "Six" / "twenty-three". */
internal fun timeInWords(hour: Int, minute: Int): Pair<String, String> {
    val ones = listOf(
        "twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
        "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    val tens = listOf("", "", "twenty", "thirty", "forty", "fifty")
    val h = ones[hour % 12].replaceFirstChar { it.uppercase() }
    val m = when {
        minute == 0 -> "o’clock"
        minute < 10 -> "oh ${ones[minute]}"
        minute < 20 -> ones[minute]
        minute % 10 == 0 -> tens[minute / 10]
        else -> "${tens[minute / 10]}-${ones[minute % 10]}"
    }
    return h to m
}

/** Quiet mode's clock in any of its styles. [scale] 1 is full size; the picker shows them smaller. */
@Composable
fun QuietClockFace(style: QuietClockStyle, now: Long, scale: Float, text: Color, accent: Color, shadow: Shadow?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val is24 = DateFormat.is24HourFormat(context)
    val locale = Locale.getDefault()
    val hours = remember(now, is24) { SimpleDateFormat(if (is24) "HH" else "h", locale).format(Date(now)) }
    val minutes = remember(now) { SimpleDateFormat("mm", locale).format(Date(now)) }

    fun face(family: FontFamily?, weight: FontWeight, size: Float, tracking: Float) = TextStyle(
        fontFamily = family, fontWeight = weight, fontSize = (size * scale).sp, lineHeight = (size * scale * 1.04f).sp, letterSpacing = (size * scale * tracking).sp,
        fontFeatureSettings = "tnum, lnum", color = text, shadow = shadow, platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

    @Composable
    fun digits(st: TextStyle) = Text(
        buildAnnotatedString {
            append(hours)
            withStyle(SpanStyle(color = accent)) { append(":") }
            append(minutes)
        },
        style = st, maxLines = 1, softWrap = false, modifier = modifier,
    )
    when (style) {
        QuietClockStyle.Simple -> digits(face(null, FontWeight.Light, 76f, -0.025f))
        QuietClockStyle.Modern -> digits(face(rememberGoogleFont("Outfit", "sans-serif-thin", FontWeight.ExtraLight), FontWeight.ExtraLight, 84f, -0.02f))
        QuietClockStyle.Classic -> digits(face(rememberGoogleFont("DM Serif Display", "serif", FontWeight.Normal), FontWeight.Normal, 78f, -0.01f))
        QuietClockStyle.Bold -> digits(face(rememberGoogleFont("Nunito", "sans-serif-black", FontWeight.Black), FontWeight.Black, 78f, -0.03f))
        QuietClockStyle.Mono -> digits(face(rememberGoogleFont("JetBrains Mono", "monospace", FontWeight.Light), FontWeight.Light, 66f, -0.05f))
        QuietClockStyle.Stacked -> {
            // One text, not two: only lines within a text can sit closer than the font's own spacing.
            val st = face(rememberGoogleFont("Outfit", "sans-serif-light", FontWeight.Light), FontWeight.Light, 92f, -0.03f).copy(lineHeight = (80f * scale).sp)
            Text(
                buildAnnotatedString {
                    append(if (hours.length == 1) "0$hours" else hours)
                    append("\n")
                    withStyle(SpanStyle(color = accent)) { append(minutes) }
                },
                style = st, maxLines = 2, softWrap = false, modifier = modifier,
            )
        }
        QuietClockStyle.Words -> {
            val cal = remember(now) { Calendar.getInstance().apply { timeInMillis = now } }
            val (h, m) = timeInWords(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
            val st = face(rememberGoogleFont("DM Serif Display", "serif", FontWeight.Normal), FontWeight.Normal, 46f, -0.01f)
            Column(modifier.semantics(mergeDescendants = true) { }) {
                Text(h, style = st, maxLines = 1, softWrap = false)
                Text(m, style = st.copy(color = accent), maxLines = 1, softWrap = false)
            }
        }
        QuietClockStyle.Analogue -> {
            val cal = remember(now) { Calendar.getInstance().apply { timeInMillis = now } }
            val h = cal.get(Calendar.HOUR)
            val m = cal.get(Calendar.MINUTE)
            Canvas(modifier.padding(vertical = (6 * scale).dp).size((136 * scale).dp).semantics { contentDescription = "$hours:$minutes" }) {
                val r = size.minDimension / 2f
                val unit = scale * density
                drawCircle(text.copy(alpha = 0.08f), r)
                drawCircle(text.copy(alpha = 0.35f), r - 0.75f * unit, style = Stroke(1.5f * unit))
                for (i in 0 until 12) rotate(i * 30f) {
                    val major = i % 3 == 0
                    drawLine(text.copy(alpha = if (major) 0.95f else 0.5f), Offset(center.x, r * 0.11f), Offset(center.x, r * if (major) 0.22f else 0.17f), (if (major) 2.6f else 1.6f) * unit, StrokeCap.Round)
                }
                fun hand(angle: Float, length: Float, width: Float, color: Color) = rotate(angle) {
                    drawLine(color, Offset(center.x, center.y + r * 0.1f), Offset(center.x, center.y - r * length), width * unit, StrokeCap.Round)
                }
                hand(h * 30f + m * 0.5f, 0.46f, 4.5f, text)
                hand(m * 6f, 0.70f, 3f, accent)
                drawCircle(accent, 4.5f * unit)
            }
        }
    }
}

/** Every clock, showing the real time, on the colours they'll have on the home screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuietClockSheet(selected: QuietClockStyle, now: Long, onPick: (QuietClockStyle) -> Unit, onDismiss: () -> Unit) {
    val ink = LocalQuietInk.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text("Clock", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(14.dp))
            QuietClockStyle.entries.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { style ->
                        val on = style == selected
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).clickable { onPick(style) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(22.dp)).background(if (ink.light) ink.veil else ink.veil.copy(alpha = 1f))
                                    .border(if (on) 2.5.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                val scale = when (style) {
                                    QuietClockStyle.Stacked -> 0.46f
                                    QuietClockStyle.Analogue -> 0.56f
                                    QuietClockStyle.Words -> 0.56f
                                    else -> 0.5f
                                }
                                QuietClockFace(style, now, scale, ink.text, ink.accent, null)
                            }
                            Text(
                                style.label, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 6.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
