package app.kite.launcher.system

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Time spent in apps since midnight — only when the user already granted Usage access (never asks for it).
 * Counts foreground app time from the system's usage events, leaving out this launcher itself.
 */
object ScreenTime {
    @Volatile private var cache: Pair<Long, Long>? = null // value, computedAt

    // UsageEvents.Event constants by value: ACTIVITY_RESUMED = 1, ACTIVITY_PAUSED = 2,
    // SCREEN_NON_INTERACTIVE = 16, DEVICE_SHUTDOWN = 26, ACTIVITY_STOPPED = 23.
    private const val RESUMED = 1
    private const val PAUSED = 2
    private const val SCREEN_OFF = 16
    private const val STOPPED = 23
    private const val SHUTDOWN = 26

    /** Milliseconds used today, or null without Usage access. Cached for 5 minutes. */
    suspend fun today(context: Context): Long? = withContext(Dispatchers.IO) {
        if (!Usage.hasAccess(context)) return@withContext null
        val now = System.currentTimeMillis()
        val midnight = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        cache?.let { (value, at) -> if (now - at < 5 * 60_000L && at >= midnight) return@withContext value }
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return@withContext null
        val events = runCatching { usm.queryEvents(midnight, now) }.getOrNull() ?: return@withContext null
        val own = context.packageName
        val event = UsageEvents.Event()
        var total = 0L
        var openPackage: String? = null
        var openSince = 0L
        fun close(at: Long) {
            if (openPackage != null) total += (at - openSince).coerceAtLeast(0)
            openPackage = null
        }
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                RESUMED -> {
                    close(event.timeStamp)
                    if (event.packageName != own) {
                        openPackage = event.packageName
                        openSince = event.timeStamp
                    }
                }
                PAUSED, STOPPED -> if (event.packageName == openPackage) close(event.timeStamp)
                SCREEN_OFF, SHUTDOWN -> close(event.timeStamp)
            }
        }
        close(now)
        cache = total to now
        total
    }
}
