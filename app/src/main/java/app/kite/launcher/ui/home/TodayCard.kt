package app.kite.launcher.ui.home

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.MutableInteractionSource
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Umbrella
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kite.launcher.data.Settings
import app.kite.launcher.glance.Agenda
import app.kite.launcher.glance.AgendaEvent
import app.kite.launcher.glance.Travel
import app.kite.launcher.glance.Trip
import app.kite.launcher.glance.weatherLabel
import app.kite.launcher.kite
import app.kite.launcher.system.SystemActions
import app.kite.launcher.ui.fluid.FluidEnter
import app.kite.launcher.ui.fluid.liquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

/** One generated line on the Today card. */
private data class TodayPill(
    val id: String,
    val lead: String?,
    val text: String,
    val icon: ImageVector? = null,
    val art: ImageBitmap? = null,
    val onClick: (() -> Unit)? = null,
)

/**
 * "Today" — a card that writes itself. It looks at your calendar, free time, weather, music and alarm and
 * generates a one-line summary plus pills for what matters now; pills drip in one by one when they change.
 */
@Composable
fun TodayCard(settings: Settings, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val kite = context.kite
    val now by rememberMinuteTicker()
    val weather by rememberWeatherState(settings.weather)
    val media by kite.media.state.collectAsStateWithLifecycle()
    val events by produceState(emptyList<AgendaEvent>(), settings.calendarEvents, now / 60_000) {
        value = if (settings.calendarEvents) withContext(Dispatchers.IO) { Agenda.upcoming(context, now) } else emptyList()
    }
    val nextWithPlace = events.firstOrNull { it.begin > now && it.location != null }
    val trip by produceState<Trip?>(null, nextWithPlace?.id, settings.travelTimes, now / (5 * 60_000L)) {
        val place = nextWithPlace?.location
        value = if (settings.travelTimes && place != null) Travel.trip(context, place, settings.trafficKey)?.takeIf { it.minutes > 0 } else null
    }
    val alarm = remember(now) { context.getSystemService(android.app.AlarmManager::class.java)?.nextAlarmClock?.triggerTime }

    val locale = LocalConfiguration.current.locales[0]
    val is24h = DateFormat.is24HourFormat(context)
    val timeFormat = remember(locale, is24h) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, if (is24h) "Hm" else "hma"), locale) }
    val dateFormat = remember(locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEEMMMd"), locale) }
    val shortDate = remember(locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale) }
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)

    // ---- generate the summary ----
    val remaining = events.filter { it.end > now }
    val ongoing = remaining.firstOrNull { it.begin <= now }
    val upcoming = remaining.firstOrNull { it.begin > now }
    val greeting = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Winding down"
    }
    val summary = when {
        !settings.calendarEvents -> "$greeting. Here's your day."
        ongoing != null -> "You're in ${ongoing.title} until ${timeFormat.format(Date(ongoing.end))}."
        remaining.isEmpty() -> if (hour >= 18) "Nothing else today — time to relax." else "Nothing on your calendar. Enjoy the free time."
        remaining.size == 1 -> "You have one more thing today."
        else -> "You have ${numberWord(remaining.size)} things left today."
    }

    // ---- Fluid AI: let on-device Gemini Nano phrase the briefing (facts only; refreshed at most hourly) ----
    val aiStatus by app.kite.launcher.ai.KiteAI.status.collectAsStateWithLifecycle()
    // Which apps are waiting (names + counts only — never notification text) so the briefing can mention it.
    val byApp by kite.notifications.byApp.collectAsStateWithLifecycle()
    val waiting = remember(byApp) {
        byApp.values.filter { it.isNotEmpty() && !app.kite.launcher.system.AppLock.isLocked(it.first().packageName, it.first().user) }.sortedByDescending { it.size }.take(3).mapNotNull { list ->
            val pkg = list.first().packageName
            runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
                ?.let { "$it (${list.size})" }
        }
    }
    val facts = buildString {
        val hour = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
        val partOfDay = when (hour) { in 5..11 -> "morning"; in 12..16 -> "afternoon"; in 17..20 -> "evening"; else -> "night" }
        append("Time: ").append(SimpleDateFormat("EEEE", locale).format(Date(now))).append(" ").append(partOfDay).append(". ")
        if (settings.calendarEvents) {
            if (remaining.isEmpty()) append("No more calendar events today. ")
            else append("Events left today: ").append(remaining.take(3).joinToString("; ") { "${timeFormat.format(Date(it.begin))} ${it.title}" }).append(". ")
            if (ongoing != null) append("Currently in: ${ongoing.title}. ")
            if (upcoming != null && ongoing == null && upcoming.begin - now >= 45 * 60_000L) append("Free time until next event: ${duration(upcoming.begin - now)}. ")
        }
        weather?.let { w ->
            append("Weather: ${w.temperature}${w.unit}, ${weatherLabel(w.code)}. ")
            w.rainAt?.let { append("Rain likely around ${timeFormat.format(Date(it))}. ") }
        }
        trip?.let { append("Drive to next event: ${it.minutes} min. ") }
        media?.takeIf { settings.nowPlaying && it.playing }?.let { append("Playing: ${it.title}${it.artist?.let { a -> " by $a" } ?: ""}. ") }
        if (waiting.isNotEmpty()) append("Unread notifications from: ${waiting.joinToString(", ")}. ")
    }
    val factsKey = facts.replace(Regex("Time: [^.]*\\."), "") + (now / 3_600_000L)
    val aiLine by produceState<String?>(null, factsKey, aiStatus) {
        value = if (aiStatus == app.kite.launcher.ai.KiteAI.Status.Ready) app.kite.launcher.ai.KiteAI.briefing(facts) else null
    }

    // ---- generate the pills ----
    val pills = buildList {
        remaining.take(3).forEach { e ->
            add(TodayPill("e${e.id}${e.begin}", timeFormat.format(Date(e.begin)), e.title, onClick = { e.open(context) }))
        }
        if (upcoming != null && ongoing == null) {
            val free = upcoming.begin - now
            if (free >= 45 * 60_000L) add(TodayPill("free", null, "You've got ${duration(free)} free", Icons.Outlined.Coffee))
        }
        trip?.let { t ->
            val leaveAt = (nextWithPlace?.begin ?: now) - t.minutes * 60_000L
            val text = if (leaveAt <= now) "Leave now · ${t.minutes} min drive" else "Leave by ${timeFormat.format(Date(leaveAt))} · ${t.minutes} min"
            add(TodayPill("trip", null, text, Icons.Outlined.DirectionsCar, onClick = { Travel.openDirections(context, t.dest) }))
        }
        weather?.let { w ->
            val rain = w.rainAt
            if (rain != null && rain - now < 3 * 3_600_000L) {
                add(TodayPill("rain", null, "Rain likely around ${timeFormat.format(Date(rain))} — take an umbrella", Icons.Outlined.Umbrella))
            } else {
                add(TodayPill("weather", "${w.temperature}${w.unit}", weatherLabel(w.code), onClick = { SystemActions.webSearch(context, "weather", settings.webEngine) }))
            }
        }
        media?.takeIf { settings.nowPlaying && it.playing }?.let { m ->
            add(TodayPill("music", null, listOfNotNull(m.title, m.artist).joinToString(" · "), Icons.Outlined.MusicNote, art = m.art, onClick = { kite.media.open(context) }))
        }
        if (alarm != null && hour >= 19 && alarm - now in 0..14 * 3_600_000L) {
            add(TodayPill("alarm", null, "Alarm set for ${timeFormat.format(Date(alarm))}", Icons.Outlined.Alarm, onClick = { SystemActions.openClock(context) }))
        }
    }

    // ---- the living card ----
    val live = rememberLiveTime()
    val shape = RoundedCornerShape(30.dp)
    val white = Color.White
    val weekday = remember(locale) { SimpleDateFormat("EEEE", locale) }
    val dayMonth = remember(locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale) }
    val hourFormat = remember(locale, is24h) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, if (is24h) "H" else "ha"), locale) }
    val w = weather
    val tapSource = remember { MutableInteractionSource() }
    Box(
        modifier
            .fillMaxSize()
            .padding(6.dp)
            .clip(shape)
            .clickable(tapSource, null) { live.wake() },
    ) {
        SkyBackdrop(now, w, live, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().liquidGlass(shape, fill = 0f, rim = 0.42f))
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxWidth < 240.dp
            // Short cards (the default 3×2) keep the header slim so the briefing gets two full lines.
            val short = maxHeight < 150.dp
            val roomy = maxHeight >= 168.dp
            val tall = maxHeight >= 250.dp
            val chipRoom = ((maxHeight - 250.dp) / 40.dp).toInt().coerceIn(1, 4)
            val pad = if (compact) 14.dp else 18.dp
            Column(Modifier.fillMaxSize().padding(horizontal = pad, vertical = if (short) 10.dp else if (compact) 12.dp else 16.dp)) {
                // Header: live weather on the left, the day on the right.
                Row(verticalAlignment = Alignment.Top) {
                    if (w != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable(tapSource, null) { SystemActions.webSearch(context, "weather", settings.webEngine) },
                        ) {
                            WeatherGlyph(w.code, w.isDay, live, white, Modifier.size(if (short) 28.dp else if (compact) 34.dp else 44.dp))
                            Text(
                                "${w.temperature}°",
                                color = white,
                                fontSize = if (short) 26.sp else if (compact) 30.sp else 38.sp,
                                lineHeight = if (short) 28.sp else if (compact) 32.sp else 40.sp,
                                fontWeight = FontWeight.Light,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    } else {
                        Text(greeting, color = white, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.clickable(tapSource, null) { SystemActions.openCalendar(context) }) {
                        if (short) {
                            Text(shortDate.format(Date(now)), color = white, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        } else {
                            Text(weekday.format(Date(now)), color = white, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(dayMonth.format(Date(now)), color = white.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        val hi = w?.high
                        val lo = w?.low
                        if (hi != null && lo != null) {
                            Text("↑$hi°  ↓$lo°", color = white.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(if (short) 4.dp else if (compact) 6.dp else 10.dp))
                val line = aiLine ?: summary
                key(line) {
                    FluidEnter(0) {
                        Text(
                            if (aiLine != null) "✦ $line" else line,
                            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = white,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // Hourly strip when there's room: the next few hours at a glance.
                val hours = w?.hours.orEmpty()
                if (roomy && hours.size >= 4) {
                    Spacer(Modifier.weight(1f, fill = true))
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        hours.take(if (compact) 4 else 6).forEachIndexed { i, hf ->
                            val day = sunProgress(hf.at, w?.sunrise, w?.sunset)?.let { it in 0f..1f } ?: w?.isDay ?: true
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (i == 0) "Now" else hourFormat.format(Date(hf.at)), color = white.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                WeatherGlyph(hf.code, day, live, white, Modifier.padding(vertical = 3.dp).size(22.dp))
                                Text("${hf.temperature}°", color = white, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                    }
                }
                // Tall cards also list what's coming up.
                if (tall) {
                    Spacer(Modifier.height(10.dp))
                    pills.filter { it.id != "weather" }.take(chipRoom).forEachIndexed { index, pill ->
                        key(pill.id) { FluidEnter(index + 1) { GlassChip(pill) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassChip(pill: TodayPill) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .then(if (pill.onClick != null) Modifier.clickable(onClick = pill.onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        when {
            pill.art != null -> Image(pill.art, contentDescription = null, modifier = Modifier.size(20.dp).clip(CircleShape))
            pill.icon != null -> Icon(pill.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            else -> Icon(Icons.Outlined.CalendarToday, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
        }
        pill.lead?.let {
            Text(it, style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f), maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        }
        Text(
            pill.text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

private fun numberWord(n: Int) = listOf("no", "one", "two", "three", "four", "five", "six").getOrElse(n) { n.toString() }

private fun duration(ms: Long): String {
    val minutes = ms / 60_000L
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0L -> "${m}m"
        m == 0L -> "${h}h"
        else -> "${h}h ${m}m"
    }
}
