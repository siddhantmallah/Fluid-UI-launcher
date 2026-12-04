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
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.outlined.Thermostat
import app.kite.launcher.ui.home.today.RollingText
import app.kite.launcher.ui.home.today.StatGlyph
import app.kite.launcher.ui.home.today.TodayStat
import app.kite.launcher.ui.home.today.StatGrid
import app.kite.launcher.ui.home.today.StatPillRow
import app.kite.launcher.ui.home.today.TodayEnter
import app.kite.launcher.ui.home.today.TodayInputs
import app.kite.launcher.ui.home.today.buildTodayStats
import app.kite.launcher.ui.home.today.rememberBatteryLevel
import app.kite.launcher.ui.home.today.rememberOutdoors
import app.kite.launcher.ui.home.today.rememberPlaceName
import app.kite.launcher.ui.home.today.rememberScreenTime
import app.kite.launcher.ui.home.today.rememberTripTo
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
import app.kite.launcher.data.homeDest
import app.kite.launcher.data.workDest
import app.kite.launcher.glance.Agenda
import app.kite.launcher.glance.AgendaEvent
import app.kite.launcher.glance.Travel
import app.kite.launcher.glance.Trip
import app.kite.launcher.glance.weatherLabel
import app.kite.launcher.kite
import app.kite.launcher.system.SystemActions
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
    // Richer context: where you are, how far home and work are, the air, the sun, and the phone itself.
    // Each is null until known (or without its permission/setting), and its stat is simply left out.
    val place by rememberPlaceName(settings.weather || settings.travelTimes, now)
    val outdoors by rememberOutdoors(settings.weather, now)
    val homeTrip by rememberTripTo(settings.homeDest.takeIf { settings.travelTimes }, settings.trafficKey, now)
    val workTrip by rememberTripTo(settings.workDest.takeIf { settings.travelTimes }, settings.trafficKey, now)
    val battery by rememberBatteryLevel()
    val screenTime by rememberScreenTime(now)

    val locale = LocalConfiguration.current.locales[0]
    val is24h = DateFormat.is24HourFormat(context)
    val timeFormat = remember(locale, is24h) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, if (is24h) "Hm" else "hma"), locale) }
    val dateFormat = remember(locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEEMMMd"), locale) }
    val shortDate = remember(locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale) }
    val hourFormat = remember(locale, is24h) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, if (is24h) "H" else "ha"), locale) }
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
    // Private Space apps never reach the AI prompt, not even by name.
    val profileList by kite.apps.profiles.collectAsStateWithLifecycle()
    val privateUsers = remember(profileList) { profileList.filter { it.kind == app.kite.launcher.data.ProfileKind.Private }.map { it.user }.toSet() }
    val waiting = remember(byApp, privateUsers) {
        byApp.values.filter { it.isNotEmpty() && it.first().user !in privateUsers && !app.kite.launcher.system.AppLock.isLocked(it.first().packageName, it.first().user) }.sortedByDescending { it.size }.take(3).mapNotNull { list ->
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
        media?.takeIf { settings.nowPlaying && it.playing && !app.kite.launcher.system.AppLock.isLocked(it.packageName, android.os.Process.myUserHandle()) }?.let { append("Playing: ${it.title}${it.artist?.let { a -> " by $a" } ?: ""}. ") }
        if (waiting.isNotEmpty()) append("Unread notifications from: ${waiting.joinToString(", ")}. ")
    }
    val factsKey = facts.replace(Regex("Time: [^.]*\\."), "") + (now / 3_600_000L)
    val aiLine by produceState<String?>(null, factsKey, aiStatus) {
        value = if (aiStatus == app.kite.launcher.ai.KiteAI.Status.Ready) app.kite.launcher.ai.KiteAI.briefing(facts) else null
    }

    // ---- Notification digest: three lines about everything unread, private apps left out ----
    val userData by kite.prefs.userData.collectAsStateWithLifecycle(app.kite.launcher.data.UserData())
    val entries by kite.apps.apps.collectAsStateWithLifecycle()
    val unread = remember(byApp, userData.hidden, entries, settings.todayDigest, privateUsers) {
        if (!settings.todayDigest) return@remember emptyList()
        val byPackageUser = entries.groupBy { it.component.packageName to it.user }
        byApp.values.flatten().filter { n ->
            val owners = byPackageUser[n.packageName to n.user].orEmpty()
            n.visibility != android.app.Notification.VISIBILITY_SECRET &&
                n.user !in privateUsers &&
                !app.kite.launcher.system.AppLock.isLocked(n.packageName, n.user) &&
                owners.none { it.key in userData.hidden || it.profile == app.kite.launcher.data.ProfileKind.Private }
        }.sortedByDescending { it.postTime }
    }
    val digest = remember(unread) { ruleDigest(context, unread) }
    val aiDigest by produceState<List<String>?>(null, unread.map { it.key }, aiStatus) {
        value = null
        if (aiStatus != app.kite.launcher.ai.KiteAI.Status.Ready || unread.size < 2) return@produceState
        kotlinx.coroutines.delay(400)
        val lines = unread.take(30).map { n ->
            val label = runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(n.packageName, 0)).toString() }.getOrDefault(n.packageName)
            listOfNotNull(label, n.title, n.text).joinToString(": ")
        }
        value = app.kite.launcher.ai.KiteAI.digest(lines)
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

    // ---- the stats: most relevant first; each card size shows as many as fit ----
    val leadEvent = ongoing ?: upcoming
    val stats = buildTodayStats(
        context,
        TodayInputs(
            now = now,
            settings = settings,
            weather = weather,
            outdoors = outdoors,
            homeTrip = homeTrip,
            workTrip = workTrip,
            alarm = alarm,
            battery = battery,
            screenTime = screenTime,
            event = leadEvent,
            eventOngoing = ongoing != null,
            timeFormat = timeFormat,
            hourFormat = hourFormat,
        ),
    )

    // ---- the living card ----
    val live = rememberLiveTime()
    val shape = RoundedCornerShape(30.dp)
    val white = Color.White
    val weekday = remember(locale) { SimpleDateFormat("EEEE", locale) }
    val dayMonth = remember(locale) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale) }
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
        Box(Modifier.matchParentSize().liquidGlass(shape, fill = 0f, rim = 0.42f, lens = false, shadow = false))
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxHeight < 84.dp || maxWidth < 150.dp) {
                // Very small (e.g. squeezed into a stack): the weather and the date, whichever fit whole.
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FitRow(spacing = 10.dp) {
                        if (w != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                WeatherGlyph(w.code, w.isDay, live, white, Modifier.size(26.dp))
                                Text("${w.temperature}°", color = white, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Light, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
                            }
                        } else {
                            Text(greeting, color = white, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(shortDate.format(Date(now)), color = white, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
                return@BoxWithConstraints
            }
            val compact = maxWidth < 240.dp
            // Short cards (the default 3×2) keep the header slim: place and conditions sit beside the temperature.
            val short = maxHeight < 150.dp
            val roomy = maxHeight >= 168.dp
            val tall = maxHeight >= 250.dp
            val pad = if (compact) 14.dp else 18.dp
            val vPad = if (short) 10.dp else if (compact) 12.dp else 16.dp
            val line = aiLine ?: summary
            // The unread digest needs room for its lines, so the briefing above it gets fewer.
            // Use the AI digest only when it covers as many lines as the plain per-app one.
            val digestLines = aiDigest?.takeIf { it.size >= minOf(3, digest.size) }?.map { DigestLine(it, null) } ?: digest
            val aiDigestShown = digestLines.isNotEmpty() && digestLines.first().open == null && aiDigest != null
            val showDigest = digestLines.isNotEmpty() && (roomy || tall)
            val hours = w?.hours.orEmpty()
            val condition = w?.let { listOfNotNull(weatherLabel(it.code), it.feelsLike?.let { f -> "Feels $f°" }).joinToString(" · ") }

            // ---- space budget, in dp: each section is added only if it fits, most useful first ----
            val tempLine = if (short) 30f else if (compact) 34f else 42f
            fun headerHeight(withCondition: Boolean): Float =
                if (short) maxOf(tempLine, 36f)
                else maxOf(tempLine + (if (place != null) 18f else 0f) + (if (withCondition) 17f else 0f), 52f)
            val lineH = if (compact) 20f else 24f
            // Tall cards always have the "Partly cloudy · Feels 31°" line; smaller ones only when there's room.
            var showCondition = w != null && tall
            var briefLines = when {
                tall -> if (maxHeight >= 400.dp) 3 else if (showDigest) 1 else 2
                short -> if (stats.isEmpty()) 2 else 1
                showDigest -> 1
                else -> if (stats.isEmpty()) 3 else 2
            }
            var avail = maxHeight.value - vPad.value * 2 - headerHeight(showCondition) - (if (short) 4f else 8f) - briefLines * lineH
            // Too short for the briefing's lines: drop them (whole lines, never a half-cut one).
            while (avail < 0f && briefLines > 0) {
                briefLines--
                avail += lineH
            }
            val gridCols = if (maxWidth >= 300.dp) 3 else 2
            var pillRow = false
            var gridRows = 0
            var digestMax = 0
            var hourly = false
            var chipCount = 0
            if (!tall) {
                if (stats.isNotEmpty()) {
                    if (avail < 32f && briefLines > 1) {
                        briefLines--
                        avail += lineH
                    }
                    if (avail >= 32f) {
                        pillRow = true
                        avail -= 34f
                    }
                }
                if (showDigest) {
                    digestMax = ((avail - 20f) / 20f).toInt().coerceIn(0, 3)
                    if (digestMax > 0) avail -= 20f + digestMax * 20f
                }
                if (w != null && !short) {
                    val extra = headerHeight(true) - headerHeight(false)
                    if (avail >= extra) {
                        showCondition = true
                        avail -= extra
                    }
                }
                // Hourly strip takes the digest's place on regular cards.
                hourly = roomy && hours.size >= 4 && digestLines.isEmpty() && avail >= 68f
            } else {
                val statRows = minOf((stats.size + gridCols - 1) / gridCols, 3)
                if (statRows > 0 && avail >= 60f) {
                    gridRows = 1
                    avail -= 64f
                }
                if (showDigest) {
                    val footer = if (aiDigestShown) 16f else 0f
                    digestMax = ((avail - 20f - footer) / 20f).toInt().coerceIn(0, 3)
                    if (digestMax > 0) avail -= 20f + footer + digestMax * 20f
                }
                while (gridRows < statRows && avail >= 60f) {
                    gridRows++
                    avail -= 60f
                }
                if (hours.size >= 4 && avail >= 70f) {
                    hourly = true
                    avail -= 74f
                }
                chipCount = ((avail - 10f) / 36f).toInt().coerceIn(0, 3)
            }
            // Feels-like moves into the pills when the conditions line didn't fit.
            val feels = w?.feelsLike
            val pillStats = if (pillRow && !short && !showCondition && w != null && feels != null) {
                (stats + TodayStat(
                    "feels", "Feels", "$feels", StatGlyph.Symbol(Icons.Outlined.Thermostat),
                    unit = "°", priority = if (kotlin.math.abs(feels - w.temperature) >= 3) 40 else 16,
                )).sortedByDescending { it.priority }
            } else {
                stats
            }
            val shownStats = when {
                gridRows > 0 -> stats.take(gridRows * gridCols)
                pillRow -> pillStats
                else -> emptyList()
            }

            Column(Modifier.fillMaxSize().padding(horizontal = pad, vertical = vPad)) {
                // Header: live weather and where you are on the left, the day on the right.
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (w != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable(tapSource, null) { SystemActions.webSearch(context, "weather", settings.webEngine) },
                                ) {
                                    WeatherGlyph(w.code, w.isDay, live, white, Modifier.size(if (short) 28.dp else if (compact) 34.dp else 44.dp))
                                    val tempStyle = TextStyle(
                                        fontSize = if (short) 26.sp else if (compact) 30.sp else 38.sp,
                                        lineHeight = if (short) 28.sp else if (compact) 32.sp else 40.sp,
                                        fontWeight = FontWeight.Light,
                                        letterSpacing = (-0.5).sp,
                                    )
                                    Row(Modifier.padding(start = 6.dp)) {
                                        RollingText("${w.temperature}", tempStyle, white)
                                        Text("°", style = tempStyle, color = white)
                                    }
                                }
                            } else {
                                Text(greeting, color = white, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                            if (short && (place != null || condition != null)) {
                                Column(Modifier.padding(start = 10.dp)) {
                                    place?.let { PlaceLine(it, small = true) }
                                    condition?.let {
                                        Text(it, style = MaterialTheme.typography.labelSmall, color = white.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                        if (!short) {
                            place?.let { name -> key(name) { TodayEnter(1) { PlaceLine(name, small = false, Modifier.padding(top = 2.dp)) } } }
                            if (showCondition && condition != null) {
                                Text(
                                    condition,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = white.copy(alpha = 0.75f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 1.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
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
                            Text(
                                "↑$hi°  ↓$lo°",
                                color = white.copy(alpha = 0.8f),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (briefLines > 0) Spacer(Modifier.height(if (short) 4.dp else 8.dp))
                if (briefLines > 0) key(line) {
                    TodayEnter(1) {
                        Text(
                            if (aiLine != null) "✦ $line" else line,
                            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = white,
                            maxLines = briefLines,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // Stats: one row of pills on smaller cards, a tile grid on tall ones.
                if (pillRow) {
                    Spacer(Modifier.height(if (short) 6.dp else 8.dp))
                    StatPillRow(shownStats, live, firstIndex = 2)
                }
                if (gridRows > 0) {
                    Spacer(Modifier.height(10.dp))
                    StatGrid(shownStats, gridCols, gridRows, live, firstIndex = 2)
                }
                // Unread digest.
                if (showDigest && digestMax > 0) {
                    Spacer(Modifier.height(8.dp))
                    TodayEnter(3 + minOf(shownStats.size, 3)) {
                        DigestBlock(digestLines, ai = aiDigestShown, maxLines = digestMax, footer = tall)
                    }
                }
                // Hourly strip when there's room: the next few hours at a glance.
                if (hourly) {
                    Spacer(Modifier.weight(1f, fill = true))
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        hours.take(if (compact) 4 else 6).forEachIndexed { i, hf ->
                            val day = sunProgress(hf.at, w?.sunrise, w?.sunset)?.let { it in 0f..1f } ?: w?.isDay ?: true
                            TodayEnter(4 + i) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(if (i == 0) "Now" else hourFormat.format(Date(hf.at)), color = white.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    WeatherGlyph(hf.code, day, live, white, Modifier.padding(vertical = 3.dp).size(22.dp))
                                    Text("${hf.temperature}°", color = white, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                // Tall cards also list what's coming up (minus what the stats already show).
                if (tall && chipCount > 0) {
                    val shownIds = shownStats.map { it.id }.toSet()
                    Spacer(Modifier.height(10.dp))
                    pills.filter { it.id !in setOf("weather", "rain", "alarm") && it.id !in shownIds }.take(chipCount).forEachIndexed { index, pill ->
                        key(pill.id) { TodayEnter(index + 5) { GlassChip(pill) } }
                    }
                }
            }
        }
    }
}

/** "Koramangala, Bengaluru" with a small location arrow. */
@Composable
private fun PlaceLine(name: String, small: Boolean, modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Icon(
            Icons.Outlined.NearMe,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.size(if (small) 10.dp else 12.dp),
        )
        Text(
            name,
            style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp),
        )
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

/** One digest line; [open] jumps to the newest notification it covers (null for AI lines). */
private data class DigestLine(val text: String, val open: (() -> Unit)?)

/** Three lines without AI: per app, who wrote or what's new, newest app first. */
private fun ruleDigest(context: android.content.Context, unread: List<app.kite.launcher.system.AppNotification>): List<DigestLine> {
    if (unread.isEmpty()) return emptyList()
    val pm = context.packageManager
    fun label(pkg: String) = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg.substringAfterLast('.'))
    val groups = unread.groupBy { it.packageName }.values.sortedByDescending { list -> list.maxOf { it.postTime } }
    val lines = groups.take(3).map { list ->
        val count = list.sumOf { it.count }
        val app = label(list.first().packageName)
        val who = list.mapNotNull { it.title?.takeIf { t -> t.isNotBlank() } }.distinct()
        val text = when {
            list.any { it.isMessage } && who.isNotEmpty() ->
                "$app · $count ${if (count == 1) "message" else "messages"} from ${who.take(2).joinToString(", ")}${if (who.size > 2) " +${who.size - 2}" else ""}"
            count == 1 -> "$app · ${listOfNotNull(list.first().title, list.first().text).joinToString(": ").ifBlank { "1 new" }}"
            else -> "$app · $count new${who.firstOrNull()?.let { " — $it" } ?: ""}"
        }
        val newest = list.maxBy { it.postTime }
        DigestLine(text) { newest.open(context) }
    }
    val rest = groups.drop(3)
    return if (rest.isEmpty()) lines else lines.take(2) + DigestLine(
        "+ ${rest.sumOf { l -> l.sumOf { it.count } } + groups[2].sumOf { it.count }} more from ${(listOf(groups[2]) + rest).take(3).joinToString(", ") { label(it.first().packageName) }}",
        null,
    )
}

@Composable
private fun DigestBlock(lines: List<DigestLine>, ai: Boolean, maxLines: Int, footer: Boolean) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.13f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        lines.take(maxLines).forEach { line ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { line.open?.invoke() ?: SystemActions.expandNotifications(context) }
                    .padding(vertical = 2.dp),
            ) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.85f)))
                Text(
                    line.text,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        if (ai && footer) {
            Text("✦ Summed up on your phone", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1)
        }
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
