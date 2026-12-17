package app.kite.launcher.system

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Something happening right now that an app keeps a notification for: a route, a timer, a delivery, a missed call. */
data class LiveItem(
    val key: String,
    val kind: Kind,
    val title: String,
    val text: String?,
    /** For timers: when it reaches zero. For stopwatches: when it started. */
    val clock: Long? = null,
    val countsDown: Boolean = false,
    /** 0..1 where the app says how far along it is. */
    val progress: Float? = null,
    internal val intent: PendingIntent? = null,
) {
    enum class Kind { Navigation, Timer, Stopwatch, MissedCall, Progress }

    fun open(context: Context) {
        sendPending(context, intent ?: return)
    }
}

/** At a Glance's live updates, read from ongoing notifications. Memory only; nothing is stored or sent. */
class LiveNow {
    private val _items = MutableStateFlow<List<LiveItem>>(emptyList())
    val items: StateFlow<List<LiveItem>> = _items.asStateFlow()

    internal fun update(active: Array<StatusBarNotification>, ownPackage: String) {
        // Equal lists don't wake anyone: apps repost their progress several times a second.
        _items.value = active.filter { it.packageName != ownPackage }.mapNotNull { runCatching { item(it) }.getOrNull() }
            .distinctBy { it.kind to it.title }.sortedBy { it.kind }
    }

    internal fun reset() {
        _items.value = emptyList()
    }

    private fun item(sbn: StatusBarNotification): LiveItem? {
        val n = sbn.notification
        // Locked apps stay private on the home screen too, and so do other profiles (Private Space, work).
        if (n.visibility == Notification.VISIBILITY_SECRET || sbn.user != android.os.Process.myUserHandle() || AppLock.isLocked(sbn.packageName, sbn.user)) return null
        val extras = n.extras ?: return null
        val title = extras.line(Notification.EXTRA_TITLE)
        val text = extras.line(Notification.EXTRA_TEXT)
        fun of(kind: LiveItem.Kind, clock: Long? = null, down: Boolean = false, progress: Float? = null): LiveItem? {
            val name = title ?: text ?: return null
            return LiveItem(sbn.key, kind, name, text.takeIf { title != null }, clock, down, progress, n.contentIntent)
        }
        val ongoing = n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0
        val ticking = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
        val down = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX)
        return when {
            n.category == Notification.CATEGORY_MISSED_CALL -> if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) null else of(LiveItem.Kind.MissedCall)
            !ongoing || n.category == Notification.CATEGORY_CALL || n.category == Notification.CATEGORY_TRANSPORT -> null
            n.category == Notification.CATEGORY_NAVIGATION -> of(LiveItem.Kind.Navigation)
            ticking && down -> of(LiveItem.Kind.Timer, n.`when`, down = true)
            ticking && (n.category == STOPWATCH || n.category == Notification.CATEGORY_ALARM) -> of(LiveItem.Kind.Stopwatch, n.`when`)
            // A delivery, ride, download or update that reports how far it is.
            max > 0 && !extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE) -> {
                val part = extras.getInt(Notification.EXTRA_PROGRESS).toFloat() / max
                // In steps of 5 %: fine enough to read, and not a redraw per percent.
                of(LiveItem.Kind.Progress, progress = ((part * 20).toInt() / 20f).coerceIn(0f, 1f))?.copy(text = null)
            }
            else -> null
        }
    }

    private fun Bundle.line(key: String): String? =
        getCharSequence(key)?.toString()?.replace('\n', ' ')?.trim()?.takeIf { it.isNotEmpty() }?.take(80)

    private companion object {
        /** Notification.CATEGORY_STOPWATCH, public since Android 12. */
        const val STOPWATCH = "stopwatch"
    }
}

/** Opens what a notification opens, with the permission newer Android versions want for that. */
internal fun sendPending(context: Context, pending: PendingIntent) {
    runCatching {
        if (Build.VERSION.SDK_INT >= 34) {
            @Suppress("DEPRECATION")
            val options = android.app.ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
            pending.send(context, 0, null, null, null, null, options)
        } else {
            pending.send()
        }
    }
}
