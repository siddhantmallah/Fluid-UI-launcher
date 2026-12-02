package app.kite.launcher.system

import app.kite.launcher.AppGroups
import app.kite.launcher.AppItem
import app.kite.launcher.data.Settings
import java.util.Calendar

/**
 * Work hours: a weekly schedule (say Mon–Fri, 9:00–18:00, overnight shifts allowed).
 * During it the drawer opens on your Work apps and, with Focus at work, hides games, video,
 * shopping and social feeds. Outside it, work apps can pause themselves.
 */
object WorkHours {
    fun isNow(s: Settings, now: Calendar = Calendar.getInstance()): Boolean {
        if (!s.workHours) return false
        val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val day = now.get(Calendar.DAY_OF_WEEK)
        return if (s.workStart <= s.workEnd) {
            day in s.workDays && minute >= s.workStart && minute < s.workEnd
        } else {
            // Overnight shift: the part after midnight belongs to the day the shift started.
            val yesterday = if (day == Calendar.SUNDAY) Calendar.SATURDAY else day - 1
            (day in s.workDays && minute >= s.workStart) || (yesterday in s.workDays && minute < s.workEnd)
        }
    }

    private val feeds = listOf("instagram", "facebook.katana", "snapchat", "com.twitter", "threads", "reddit", "tiktok", "musically", "moj", "sharechat", "josh")
    private val distractingCategories = setOf("Games", "Video", "Shopping & Food")

    /** Apps that Focus at work hides from the drawer (search still finds them). */
    fun isDistracting(app: AppItem): Boolean {
        val pkg = app.entry.packageName.lowercase()
        if (feeds.any { pkg.contains(it) }) return true
        return AppGroups.categoryOf(app) in distractingCategories
    }

    fun format(minute: Int, is24: Boolean): String {
        val h = minute / 60
        val m = minute % 60
        if (is24) return "%02d:%02d".format(h, m)
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "%d:%02d %s".format(h12, m, if (h < 12) "AM" else "PM")
    }

    val DayLetters = listOf(
        Calendar.MONDAY to "M", Calendar.TUESDAY to "T", Calendar.WEDNESDAY to "W", Calendar.THURSDAY to "T",
        Calendar.FRIDAY to "F", Calendar.SATURDAY to "S", Calendar.SUNDAY to "S",
    )
}
