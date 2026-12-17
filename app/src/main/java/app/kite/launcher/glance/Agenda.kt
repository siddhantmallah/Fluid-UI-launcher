package app.kite.launcher.glance

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import app.kite.launcher.system.SystemActions

data class AgendaEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val location: String?,
    /** Video call link found in the location or notes (Meet, Zoom, Teams, Webex…). */
    val joinUrl: String? = null,
) {
    fun join(context: Context) {
        val url = joinUrl ?: return open(context)
        SystemActions.start(context, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun open(context: Context) {
        val intent = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        SystemActions.start(context, intent)
    }
}

/** See [Agenda.ahead]. */
data class DayAhead(val tomorrow: AgendaEvent?, val allDay: AgendaEvent?)

/** Next timed calendar event (today, not declined) for At a Glance. */
object Agenda {
    private val meetingLink = Regex(
        "https?://(?:[a-z0-9-]+\\.)*(?:meet\\.google\\.com|zoom\\.us|zoom\\.com|teams\\.microsoft\\.com|teams\\.live\\.com|webex\\.com|whereby\\.com|meet\\.jit\\.si|chime\\.aws|gotomeeting\\.com|bluejeans\\.com)/[^\\s<>\"')]*",
        RegexOption.IGNORE_CASE,
    )

    /** Builds an event, pulling a video call link out of the location or notes. A link isn't a place to drive to. */
    private fun event(id: Long, title: String, begin: Long, end: Long, location: String?, notes: String?): AgendaEvent {
        val join = meetingLink.find(location.orEmpty())?.value ?: meetingLink.find(notes.orEmpty())?.value
        val place = location?.takeIf { it.isNotBlank() && meetingLink.find(it) == null && !it.startsWith("http") }
        return AgendaEvent(id, title, begin, end, place, join?.trimEnd('.', ','))
    }

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Timed events from now until the end of today (or tomorrow's, late at night). Blocking. */
    fun upcoming(context: Context, now: Long = System.currentTimeMillis(), limit: Int = 6): List<AgendaEvent> {
        if (!hasPermission(context)) return emptyList()
        val endOfDay = java.util.Calendar.getInstance().apply {
            timeInMillis = now
            set(java.util.Calendar.HOUR_OF_DAY, 23)
            set(java.util.Calendar.MINUTE, 59)
            set(java.util.Calendar.SECOND, 59)
        }.timeInMillis
        val until = if (endOfDay - now < 3 * 3_600_000L) endOfDay + 24 * 3_600_000L else endOfDay
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now - 12 * 3_600_000L)
            ContentUris.appendId(it, until)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION,
        )
        val selection = "${CalendarContract.Instances.ALL_DAY} = 0 AND ${CalendarContract.Instances.END} > ? AND " +
            "${CalendarContract.Instances.BEGIN} < ? AND " +
            "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED} AND " +
            "${CalendarContract.Instances.VISIBLE} = 1"
        val list = mutableListOf<AgendaEvent>()
        runCatching {
            context.contentResolver.query(uri, projection, selection, arrayOf(now.toString(), until.toString()), "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext() && list.size < limit) {
                    val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    list += event(c.getLong(0), title, c.getLong(2), c.getLong(3), c.getString(4), c.getString(5))
                }
            }
        }
        return list
    }

    /** Tomorrow's first timed event, and what's on all day today (birthdays, holidays). Blocking. */
    fun ahead(context: Context, now: Long = System.currentTimeMillis()): DayAhead {
        if (!hasPermission(context)) return DayAhead(null, null)
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val from = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = today.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        // All-day events are stored from midnight to midnight UTC, whatever the time zone here.
        val utc = today.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, minOf(now, utc) - 12 * 3_600_000L)
            ContentUris.appendId(it, to)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY,
        )
        val selection = "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED} AND ${CalendarContract.Instances.VISIBLE} = 1"
        var first: AgendaEvent? = null
        var allDay: AgendaEvent? = null
        runCatching {
            context.contentResolver.query(uri, projection, selection, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    val begin = c.getLong(2)
                    val end = c.getLong(3)
                    if (c.getInt(4) == 1) {
                        if (allDay == null && begin <= utc && end > utc) allDay = event(c.getLong(0), title, begin, end, null, null)
                    } else if (first == null && begin in from until to) {
                        first = event(c.getLong(0), title, begin, end, null, null)
                    }
                }
            }
        }
        return DayAhead(first, allDay)
    }

    /** Blocking — call from a background dispatcher. */
    fun next(context: Context, now: Long = System.currentTimeMillis()): AgendaEvent? {
        if (!hasPermission(context)) return null
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now - 12 * 3_600_000L)
            ContentUris.appendId(it, now + 12 * 3_600_000L)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION,
        )
        val selection = "${CalendarContract.Instances.ALL_DAY} = 0 AND ${CalendarContract.Instances.END} > ? AND " +
            "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED} AND " +
            "${CalendarContract.Instances.VISIBLE} = 1"
        return runCatching {
            context.contentResolver.query(uri, projection, selection, arrayOf(now.toString()), "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    return@use event(c.getLong(0), title, c.getLong(2), c.getLong(3), c.getString(4), c.getString(5))
                }
                null
            }
        }.getOrNull()
    }
}
