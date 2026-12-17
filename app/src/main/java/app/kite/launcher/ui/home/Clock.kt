package app.kite.launcher.ui.home

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kite.launcher.data.ClockStyle
import app.kite.launcher.system.SystemActions
import app.kite.launcher.ui.theme.rememberGoogleFont
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

/** How one clock style draws: the time's font, how wide its digits run, and the date line under it. */
private class ClockLook(
    val time: FontFamily,
    val timeWeight: FontWeight,
    /** Average digit width in em, to fit the time to the cell. */
    val digitEm: Float,
    val tracking: Float,
    val minuteAlpha: Float,
    val colonAlpha: Float,
    val date: FontFamily,
    val dateWeight: FontWeight,
    val dateItalic: Boolean,
    val dateSkeleton: String,
    val dateCase: (String) -> String,
    val dateTracking: Float,
)

@Composable
private fun rememberClockLook(style: ClockStyle): ClockLook {
    val locale = LocalConfiguration.current.locales[0]
    return when (style) {
        ClockStyle.Modern -> {
            val f = rememberGoogleFont("Outfit", "sans-serif-light", FontWeight.ExtraLight, FontWeight.Normal)
            remember(f) { ClockLook(f, FontWeight.ExtraLight, 0.56f, -0.02f, 1f, 0.9f, f, FontWeight.Normal, false, "EEEEdMMMM", { it }, 0.02f) }
        }
        ClockStyle.Classic -> {
            val f = rememberGoogleFont("DM Serif Display", "serif", FontWeight.Normal)
            val i = rememberGoogleFont("DM Serif Display", "serif", FontWeight.Normal, italic = true)
            remember(f, i) { ClockLook(f, FontWeight.Normal, 0.6f, -0.01f, 1f, 1f, i, FontWeight.Normal, true, "EEEEdMMMM", { it }, 0.01f) }
        }
        ClockStyle.Bold -> {
            val f = rememberGoogleFont("Nunito", "sans-serif-black", FontWeight.Black, FontWeight.ExtraBold)
            remember(f) { ClockLook(f, FontWeight.Black, 0.64f, -0.03f, 1f, 1f, f, FontWeight.ExtraBold, false, "EEEdMMM", { it.uppercase(locale) }, 0.12f) }
        }
        ClockStyle.Mono -> {
            val f = rememberGoogleFont("JetBrains Mono", "monospace", FontWeight.Light, FontWeight.Normal)
            remember(f) { ClockLook(f, FontWeight.Light, 0.62f, -0.04f, 1f, 0.45f, f, FontWeight.Normal, false, "EEEddMMM", { it.lowercase(locale) }, 0.04f) }
        }
        ClockStyle.Minimal -> {
            val f = rememberGoogleFont("Inter", "sans-serif", FontWeight.Light, FontWeight.Medium)
            remember(f) { ClockLook(f, FontWeight.Light, 0.6f, -0.02f, 1f, 1f, f, FontWeight.Medium, false, "EEEEdMMMM", { it }, 0.02f) }
        }
    }
}

/**
 * Big, resizable clock, centred in its cell, in one of five type styles. Digits roll over when the
 * minute changes (once a minute, nothing runs in between). Stacks hours over minutes when tall.
 */
@Composable
fun ClockWidget(color: Color, shadow: Shadow?, style: ClockStyle = ClockStyle.Modern, modifier: Modifier = Modifier, interactive: Boolean = true) {
    val context = LocalContext.current
    val now by rememberMinuteTicker()
    val locale: Locale = LocalConfiguration.current.locales[0]
    val is24h = DateFormat.is24HourFormat(context)
    val look = rememberClockLook(style)
    val hourFormat = remember(locale, is24h) { SimpleDateFormat(if (is24h) "HH" else "h", locale) }
    val minuteFormat = remember(locale) { SimpleDateFormat("mm", locale) }
    val dateFormat = remember(locale, look) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, look.dateSkeleton), locale) }
    // A shorter date ("Wed, 3 Dec") for when the long one doesn't fit across.
    val shortDateFormat = remember(locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale) }
    val noRipple = remember { MutableInteractionSource() }
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            // Kept as a picture: digits this big are drawn as shapes with a blurred shadow, which was redone on every frame of a
            // page swipe. Now only when the minute changes.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .clickable(noRipple, null, enabled = interactive) { SystemActions.openClock(context) }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        val hours = hourFormat.format(Date(now))
        val minutes = minuteFormat.format(Date(now))
        val minimal = style == ClockStyle.Minimal
        val stacked = !minimal && maxWidth < maxHeight * 0.95f
        val lines = if (stacked) 2 else 1
        val availW = constraints.maxWidth.toFloat()
        // A little air above and below, so the date never sits on the cell edge.
        val availH = (constraints.maxHeight - with(density) { 12.dp.toPx() }).coerceAtLeast(1f)

        fun timeStyle(size: Float) = TextStyle(
            fontFamily = look.time,
            fontWeight = look.timeWeight,
            fontSize = size.sp,
            lineHeight = size.sp,
            letterSpacing = (size * look.tracking).sp,
            fontFeatureSettings = "tnum, lnum",
            color = color,
            shadow = shadow,
            textAlign = TextAlign.Center,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
        )
        fun dateStyle(size: Float) = TextStyle(
            fontFamily = look.date,
            fontWeight = look.dateWeight,
            fontStyle = if (look.dateItalic) FontStyle.Italic else FontStyle.Normal,
            fontSize = size.sp,
            letterSpacing = (size * look.dateTracking).sp,
            color = color.copy(alpha = color.alpha * 0.88f),
            shadow = shadow,
            textAlign = TextAlign.Center,
        )
        // The time, measured for real (widest digits "8"), so neither it nor the date can run past the edges.
        val sample = if (stacked) "88" else "8".repeat(hours.length) + ":" + "88"
        fun timeBox(size: Float): IntSize {
            val m = measurer.measure(sample, timeStyle(size), maxLines = 1, softWrap = false)
            return IntSize(m.size.width, m.size.height * lines)
        }
        /** Largest time size (sp) that fits [w] × [h] px. */
        fun fitTime(w: Float, h: Float): Float {
            val chars = if (stacked) 2f else hours.length + minutes.length + (if (style == ClockStyle.Mono) 1f else 0.45f)
            val byWidth = with(density) { (w / (chars * look.digitEm)).toSp().value }
            val byHeight = with(density) { (h / lines * 0.84f).toSp().value }
            var size = min(byWidth, byHeight)
            if (minimal) size = min(size, 64f)
            repeat(2) {
                val box = timeBox(size)
                val k = min(w / box.width.coerceAtLeast(1), h / box.height.coerceAtLeast(1))
                if (k < 1f) size *= k * 0.98f
            }
            return size.coerceAtLeast(8f)
        }
        val alone = fitTime(availW, availH)

        // Then the date, only if it fits whole — long form, else the short form, else not at all.
        fun dateFor(size: Float) = if (minimal) min(18f, with(density) { (availH * 0.16f).toSp().value }).coerceAtLeast(11f) else (size * 0.14f).coerceIn(12f, 20f)
        fun gapFor(size: Float) = if (minimal) 4f else (size * 0.08f).coerceIn(2f, 10f)
        val wantsDate = minimal || maxHeight >= 88.dp
        var shown: Pair<String, TextLayoutResult>? = null
        var size = alone
        if (wantsDate) {
            val full = look.dateCase(dateFormat.format(Date(now)))
            val brief = look.dateCase(shortDateFormat.format(Date(now)))
            val dateSp = dateFor(alone)
            val gapPx = with(density) { gapFor(alone).dp.toPx() }
            val pick = listOf(full, brief).distinct().firstNotNullOfOrNull { text ->
                val m = measurer.measure(text, dateStyle(dateSp), maxLines = 1, softWrap = false)
                m.takeIf { it.size.width <= availW }?.let { text to it }
            }
            if (pick != null) {
                // The digits give up some room for the date — but not so much that the time becomes an afterthought.
                val withDate = fitTime(availW, availH - pick.second.size.height - gapPx)
                if (withDate >= alone * 0.55f || minimal) {
                    if (timeBox(withDate).height + pick.second.size.height + gapPx <= availH) {
                        size = withDate
                        shown = pick
                    }
                }
            }
        }
        val style0 = timeStyle(size)

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (stacked) {
                RollingText(hours, style0) { 1f }
                RollingText(minutes, style0) { look.minuteAlpha }
            } else {
                val text = "$hours:$minutes"
                val colon = hours.length
                RollingText(text, style0) { i -> if (i == colon) look.colonAlpha else if (i > colon) look.minuteAlpha else 1f }
            }
            shown?.let { (text, _) ->
                Spacer(Modifier.height(gapFor(size).dp))
                Text(text, maxLines = 1, softWrap = false, style = dateStyle(dateFor(alone)))
            }
        }
    }
}

/** Each character slides up and out when it changes, like a split-flap with the hinge removed. */
@Composable
private fun RollingText(text: String, style: TextStyle, alphaAt: (Int) -> Float) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { i, c ->
            key(i) {
                val a = alphaAt(i)
                AnimatedContent(
                    targetState = c,
                    transitionSpec = {
                        (slideInVertically(tween(520, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(360, 120)))
                            .togetherWith(slideOutVertically(tween(420, easing = FastOutSlowInEasing)) { -it / 2 } + fadeOut(tween(220)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "clockDigit",
                ) { ch ->
                    Text(ch.toString(), style = style.copy(color = style.color.copy(alpha = style.color.alpha * a)))
                }
            }
        }
    }
}
