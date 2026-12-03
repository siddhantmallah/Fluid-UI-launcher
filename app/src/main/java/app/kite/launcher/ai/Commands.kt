package app.kite.launcher.ai

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.History
import app.kite.launcher.AppItem
import app.kite.launcher.glance.Agenda
import app.kite.launcher.search.QuickAction
import app.kite.launcher.system.SystemActions
import app.kite.launcher.system.Usage
import java.util.Calendar
import java.util.Date

/**
 * Plain-language commands typed into search, understood on the phone:
 *  - "silence my phone until my meeting ends" / "mute for 30 min" / "do not disturb until 5pm"
 *  - "open what I was reading last night" / "what was I watching yesterday" / "continue listening"
 * Simple phrasings are matched by rules (works on every phone); Gemini Nano maps freer wording onto the same
 * actions through [KiteAI.understand]. Nothing is sent anywhere.
 */
object Commands {
    /** When silence should end: a time, or "the end of my current/next meeting". */
    sealed interface Until {
        data class At(val millis: Long) : Until
        data object Meeting : Until
    }

    enum class Kind(val noun: String, val verb: String) { Reading("reading", "read"), Watching("watching", "watched"), Listening("listening", "listened"), Using("using", "used") }
    enum class When(val label: String) { LastNight("last night"), ThisMorning("this morning"), Yesterday("yesterday"), Earlier("earlier today"), Recently("recently") }

    private val silenceRe = Regex(
        "^(?:please\\s+)?(?:silence|mute|quiet|hush|turn on dnd|turn on do not disturb|do not disturb|dnd|go silent|make (?:my )?phone silent)" +
            "(?:\\s+(?:my|the))?(?:\\s+(?:phone|notifications|everything))?(?:\\s+(?:until|till|til)\\s+(.+)|\\s+for\\s+(.+))?$",
    )
    private val durationRe = Regex("^(?:an?|one|\\d{1,3})\\s*(m|min|mins|minutes?|h|hr|hrs|hours?)$")
    private val timeRe = Regex("^(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)?$")

    /** Rule-based understanding; null when it isn't one of these commands. */
    fun parseSilence(text: String, now: Calendar = Calendar.getInstance()): Until? {
        val m = silenceRe.find(text.trim().lowercase().trimEnd('.', '!')) ?: return null
        val until = m.groupValues[1].trim()
        val forPart = m.groupValues[2].trim()
        return when {
            forPart.isNotEmpty() -> parseDuration(forPart)?.let { Until.At(now.timeInMillis + it) }
            until.isEmpty() -> Until.At(now.timeInMillis + 60 * 60_000L)
            until.contains("meeting") || until.contains("event") || until.contains("call ends") || until.contains("class") -> Until.Meeting
            until.contains("tomorrow") || until.contains("morning") -> Until.At(nextClock(now, 7, 0))
            until.contains("tonight") || until.contains("evening") -> Until.At(nextClock(now, 18, 0))
            else -> parseClock(until, now)?.let { Until.At(it) }
        }
    }

    fun parseRecall(text: String): Pair<Kind, When>? {
        val t = text.trim().lowercase()
        val kind = when {
            Regex("\\b(read|reading)\\b").containsMatchIn(t) -> Kind.Reading
            Regex("\\b(watch|watching|watched)\\b").containsMatchIn(t) -> Kind.Watching
            Regex("\\b(listen|listening|listened)\\b").containsMatchIn(t) -> Kind.Listening
            Regex("\\b(using|used|doing|was on)\\b").containsMatchIn(t) -> Kind.Using
            else -> return null
        }
        val recallish = listOf("what i was", "what was i", "where i left", "continue", "resume", "back to", "pick up", "last night", "yesterday", "this morning", "earlier")
        if (recallish.none { it in t }) return null
        val whenPart = when {
            "last night" in t || "tonight" in t -> When.LastNight
            "this morning" in t || "morning" in t -> When.ThisMorning
            "yesterday" in t -> When.Yesterday
            "earlier" in t || "today" in t -> When.Earlier
            else -> When.Recently
        }
        return kind to whenPart
    }

    /** Ready-to-tap actions for [query]; blocking (calendar and usage lookups), call off the main thread. */
    fun actions(context: Context, query: String, apps: List<AppItem>, onLaunch: (AppItem) -> Unit): List<QuickAction> {
        parseSilence(query)?.let { until -> return listOfNotNull(silenceAction(context, until)) }
        parseRecall(query)?.let { (kind, whenPart) -> return listOfNotNull(recallAction(context, kind, whenPart, apps, onLaunch)) }
        return emptyList()
    }

    // ---- Silence --------------------------------------------------------------------------------

    fun silenceAction(context: Context, until: Until): QuickAction? {
        val now = System.currentTimeMillis()
        val (end, why) = when (until) {
            is Until.At -> until.millis to null
            Until.Meeting -> {
                if (!Agenda.hasPermission(context)) {
                    return QuickAction("Silence until your meeting ends", "Needs calendar access — turn on Calendar in Fluid AI settings", Icons.Outlined.DoNotDisturbOn) {
                        SystemActions.toast(it, "Turn on calendar events in Fluid AI settings › At a Glance first")
                    }
                }
                val events = Agenda.upcoming(context, now)
                val meeting = events.firstOrNull { it.begin <= now && it.end > now } ?: events.firstOrNull { it.begin - now in 0..20 * 60_000L }
                    ?: return QuickAction("No meeting right now", "Nothing on your calendar in the next 20 min", Icons.Outlined.DoNotDisturbOn) {}
                meeting.end to meeting.title
            }
        }
        if (end <= now) return null
        val time = DateFormat.getTimeFormat(context).format(Date(end))
        val title = "Silence until $time"
        val subtitle = listOfNotNull(why?.let { "End of \"$it\"" }, "Do Not Disturb · Fluid AI").joinToString(" · ")
        return QuickAction(title, subtitle, Icons.Outlined.DoNotDisturbOn) { silence(it, end) }
    }

    /** Turns on Do Not Disturb (priority only — alarms and starred contacts still get through) until [until]. */
    fun silence(context: Context, until: Long) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.isNotificationPolicyAccessGranted) {
            SystemActions.toast(context, "Allow Do Not Disturb access for Fluid AI, then try again")
            SystemActions.start(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return
        }
        runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) }
        context.getSharedPreferences("silence", Context.MODE_PRIVATE).edit().putLong("until", until).apply()
        val am = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(
            context, 0, Intent(context, SilenceEndReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, pending)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, pending)
        }
        SystemActions.toast(context, "Silenced until ${DateFormat.getTimeFormat(context).format(Date(until))}")
    }

    /** Ends a silence Fluid AI started — unless you changed Do Not Disturb yourself in the meantime. */
    class SilenceEndReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val prefs = context.getSharedPreferences("silence", Context.MODE_PRIVATE)
            if (prefs.getLong("until", 0L) == 0L) return
            prefs.edit().remove("until").apply()
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.isNotificationPolicyAccessGranted && nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
            }
        }
    }

    // ---- Recall: "open what I was reading last night" ----------------------------------------------

    fun recallAction(context: Context, kind: Kind, whenPart: When, apps: List<AppItem>, onLaunch: (AppItem) -> Unit): QuickAction? {
        if (!Usage.hasAccess(context)) {
            return QuickAction("Open what you were ${kind.noun} ${whenPart.label}", "Needs Usage access — tap to allow", Icons.Outlined.History) {
                Usage.openSettings(it)
            }
        }
        val app = recall(context, kind, whenPart, apps)
            ?: return QuickAction("Nothing you were ${kind.noun} ${whenPart.label}", "No matching apps in that time", Icons.Outlined.History) {}
        return QuickAction(
            "Open ${app.label}",
            "What you were ${kind.noun} ${whenPart.label} · Fluid AI",
            if (kind == Kind.Reading) Icons.Outlined.AutoStories else Icons.Outlined.History,
        ) { onLaunch(app) }
    }

    /** The app you spent longest in during that time window, matching the kind (reading → books, news, browsers…). */
    fun recall(context: Context, kind: Kind, whenPart: When, apps: List<AppItem>): AppItem? {
        val (from, to) = window(whenPart)
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val events = runCatching { usm.queryEvents(from, to) }.getOrNull() ?: return null
        val time = HashMap<String, Long>()
        val opened = HashMap<String, Long>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> opened[e.packageName] = e.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED -> opened.remove(e.packageName)?.let { start ->
                    time[e.packageName] = (time[e.packageName] ?: 0L) + (e.timeStamp - start)
                }
            }
        }
        opened.forEach { (pkg, start) -> time[pkg] = (time[pkg] ?: 0L) + (to - start) }
        val byPackage = apps.associateBy { it.entry.packageName }
        return time.entries
            .filter { it.key != context.packageName && it.value > 20_000 }
            .mapNotNull { (pkg, ms) -> byPackage[pkg]?.let { it to ms } }
            .filter { (app, _) -> matches(context, app, kind) }
            .maxByOrNull { it.second }?.first
    }

    private val readers = listOf("kindle", "books", "reader", "medium", "pocket", "news", "flipboard", "inshorts", "wattpad", "scribd", "feedly", "substack", "comics", "manga", "wikipedia", "reddit", "quora")
    private val browsers = listOf("chrome", "browser", "firefox", "brave", "opera", "edge", "duckduckgo", "vivaldi", "samsung.android.app.sbrowser")
    private val videos = listOf("youtube", "netflix", "primevideo", "hotstar", "disney", "video", "tv", "twitch", "vlc", "mxtech", "jiocinema", "zee5", "sonyliv")
    private val audio = listOf("spotify", "music", "podcast", "audible", "soundcloud", "gaana", "jiosaavn", "wynk", "audiobook", "pocketcasts")

    private fun matches(context: Context, app: AppItem, kind: Kind): Boolean {
        val pkg = app.entry.packageName.lowercase()
        val category = if (Build.VERSION.SDK_INT >= 26) runCatching { context.packageManager.getApplicationInfo(app.entry.packageName, 0).category }.getOrDefault(-1) else -1
        return when (kind) {
            Kind.Reading -> category == ApplicationInfo.CATEGORY_NEWS || readers.any { it in pkg } || browsers.any { it in pkg }
            Kind.Watching -> category == ApplicationInfo.CATEGORY_VIDEO || videos.any { it in pkg }
            Kind.Listening -> category == ApplicationInfo.CATEGORY_AUDIO || audio.any { it in pkg }
            Kind.Using -> true
        }
    }

    private fun window(whenPart: When): Pair<Long, Long> {
        val now = Calendar.getInstance()
        fun at(daysAgo: Int, hour: Int) = (now.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -daysAgo)
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val hour = now.get(Calendar.HOUR_OF_DAY)
        val t = now.timeInMillis
        return when (whenPart) {
            // Before 4 am, "last night" is still tonight.
            When.LastNight -> if (hour < 4) at(1, 19) to t else at(1, 19) to at(0, 4)
            When.ThisMorning -> at(0, 4) to minOf(t, at(0, 12))
            When.Yesterday -> at(1, 0) to at(0, 0)
            When.Earlier -> at(0, 0) to t
            When.Recently -> t - 6 * 3_600_000L to t
        }
    }

    // ---- small parsers ----

    private fun parseDuration(text: String): Long? {
        val m = durationRe.find(text.trim()) ?: return null
        val n = m.groupValues[0].takeWhile { it.isDigit() }.toIntOrNull() ?: 1
        val unit = m.groupValues[1]
        val minutes = if (unit.startsWith("h")) n * 60 else n
        return minutes.takeIf { it in 1..24 * 60 }?.let { it * 60_000L }
    }

    private fun parseClock(text: String, now: Calendar): Long? {
        val m = timeRe.find(text.replace("o'clock", "").trim()) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        when (m.groupValues[3]) {
            "pm" -> if (h < 12) h += 12
            "am" -> if (h == 12) h = 0
            // "until 5" in the afternoon means 5 pm.
            else -> if (h in 1..11 && h + 12 > now.get(Calendar.HOUR_OF_DAY) && h <= now.get(Calendar.HOUR_OF_DAY)) h += 12
        }
        if (h !in 0..23 || min !in 0..59) return null
        return nextClock(now, h, min)
    }

    private fun nextClock(now: Calendar, hour: Int, minute: Int): Long {
        val c = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (c.timeInMillis <= now.timeInMillis) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }
}
