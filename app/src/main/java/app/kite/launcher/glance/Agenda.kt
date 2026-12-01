package app.kite.launcher.glance

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import app.kite.launcher.system.SystemActions

data class AgendaEvent(val id: Long, val title: String, val begin: Long, val end: Long, val location: String?) {
    fun open(context: Context) {
        val intent = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        SystemActions.start(context, intent)
    }
}

/** Next timed calendar event (today, not declined) for At a Glance. */
object Agenda {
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
                    list += AgendaEvent(c.getLong(0), title, c.getLong(2), c.getLong(3), c.getString(4)?.takeIf { it.isNotBlank() })
                }
            }
        }
        return list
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
        )
        val selection = "${CalendarContract.Instances.ALL_DAY} = 0 AND ${CalendarContract.Instances.END} > ? AND " +
            "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED} AND " +
            "${CalendarContract.Instances.VISIBLE} = 1"
        return runCatching {
            context.contentResolver.query(uri, projection, selection, arrayOf(now.toString()), "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    return@use AgendaEvent(c.getLong(0), title, c.getLong(2), c.getLong(3), c.getString(4)?.takeIf { it.isNotBlank() })
                }
                null
            }
        }.getOrNull()
    }
}
