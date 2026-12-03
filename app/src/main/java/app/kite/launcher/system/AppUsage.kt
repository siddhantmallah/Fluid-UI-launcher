package app.kite.launcher.system

import android.annotation.SuppressLint
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar

/** Time one app spent on screen today. */
data class AppTime(val packageName: String, val foregroundMs: Long)

/** Today's screen time per app, or [hasAccess] = false when Usage access hasn't been granted. */
data class UsageToday(val hasAccess: Boolean, val apps: List<AppTime> = emptyList(), val since: Long = 0L)

/**
 * "Most used today" for the System health widget: foreground time per app since local midnight, worked out
 * from the raw usage events (resume → pause pairs), like Digital Wellbeing does. Needs Usage access.
 * Results are cached for a minute and shared by every widget on the home screen.
 */
object AppUsage {
    /** Never recompute more often than this. */
    const val REFRESH_MS = 60_000L

    private val lock = Mutex()
    @Volatile private var cached: UsageToday? = null
    @Volatile private var cachedAt = 0L

    fun hasAccess(context: Context): Boolean = Usage.hasAccess(context)

    /** Opens Settings › Usage access (this app's page where the phone supports it). */
    fun openAccessSettings(context: Context) = Usage.openSettings(context)

    /**
     * Apps by foreground time today, longest first (the launcher itself left out). Runs on [Dispatchers.IO];
     * returns the cached answer when it is under [REFRESH_MS] old, the day hasn't changed and access is unchanged.
     */
    suspend fun today(context: Context, limit: Int = 12): UsageToday = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        lock.withLock {
            val access = hasAccess(app)
            val midnight = startOfToday()
            val last = cached
            val fresh = last != null && last.hasAccess == access && last.since == midnight &&
                SystemClock.elapsedRealtime() - cachedAt < REFRESH_MS
            if (fresh && last != null) return@withLock last
            val result = if (access) {
                UsageToday(true, runCatching { compute(app, midnight, limit) }.getOrDefault(emptyList()), midnight)
            } else {
                UsageToday(false, since = midnight)
            }
            cached = result
            cachedAt = SystemClock.elapsedRealtime()
            result
        }
    }

    private fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /**
     * Pairs ACTIVITY_RESUMED with ACTIVITY_PAUSED per app (these share their values with MOVE_TO_FOREGROUND /
     * MOVE_TO_BACKGROUND, so the same pairing works on Android 8–9). An app counts as on screen while any of
     * its activities is resumed. The screen turning off or the phone shutting down closes every open session.
     */
    @SuppressLint("InlinedApi")
    private fun compute(context: Context, from: Long, limit: Int): List<AppTime> {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(from, now) ?: return emptyList()
        val self = context.packageName
        val total = HashMap<String, Long>()
        // package → (resumed activity classes, when the first of them resumed)
        val openClasses = HashMap<String, MutableSet<String>>()
        val openSince = HashMap<String, Long>()
        val seen = HashSet<String>()
        var lastEvent = from

        fun add(pkg: String, ms: Long) {
            if (ms > 0) total[pkg] = (total[pkg] ?: 0L) + ms
        }

        fun closeAll(at: Long) {
            for ((pkg, start) in openSince) add(pkg, at - start)
            openSince.clear()
            openClasses.clear()
        }

        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            if (!events.getNextEvent(e)) break
            val ts = e.timeStamp.coerceIn(from, now)
            lastEvent = maxOf(lastEvent, ts)
            val pkg = e.packageName ?: continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    seen += pkg
                    val set = openClasses.getOrPut(pkg) { HashSet() }
                    if (set.isEmpty()) openSince[pkg] = ts
                    set += e.className ?: ""
                }
                UsageEvents.Event.ACTIVITY_PAUSED -> {
                    val set = openClasses[pkg]
                    if (set == null || set.isEmpty()) {
                        // Already on screen at midnight: its first event of the day is the pause.
                        if (pkg !in seen) add(pkg, ts - from)
                    } else {
                        set.remove(e.className ?: "")
                        // Unknown class (or a pause without a matching resume): treat the app as gone.
                        if (set.isEmpty() || e.className == null) {
                            openSince.remove(pkg)?.let { add(pkg, ts - it) }
                            set.clear()
                        }
                    }
                    seen += pkg
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN -> closeAll(ts)
            }
        }
        // Still open: the launcher is on screen right now (that's when this runs), so stop counting at the last event.
        closeAll(lastEvent)

        return total.entries
            .filter { it.key != self && it.value >= 60_000L }
            .sortedByDescending { it.value }
            .take(limit)
            .map { AppTime(it.key, it.value) }
    }

    /** "1 h 12 m", "48 m", "< 1 m". */
    fun formatDuration(ms: Long): String {
        val minutes = ms / 60_000L
        val h = minutes / 60
        val m = minutes % 60
        return when {
            minutes < 1 -> "< 1 m"
            h == 0L -> "$m m"
            m == 0L -> "$h h"
            else -> "$h h $m m"
        }
    }
}
