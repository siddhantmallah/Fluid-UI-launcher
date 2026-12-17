package app.kite.launcher.ui.home.today

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.kite.launcher.data.Settings
import app.kite.launcher.glance.AgendaEvent
import app.kite.launcher.glance.Locator
import app.kite.launcher.glance.Travel
import app.kite.launcher.glance.Trip
import app.kite.launcher.glance.Weather
import app.kite.launcher.system.Outdoors
import app.kite.launcher.system.OutdoorsRepository
import app.kite.launcher.system.PlaceNames
import app.kite.launcher.system.ScreenTime
import app.kite.launcher.system.SystemActions
import app.kite.launcher.system.aqiLabel
import app.kite.launcher.system.uvLabel
import app.kite.launcher.ui.home.sunProgress
import app.kite.launcher.ui.settings.SettingsActivity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.roundToInt

private const val QUARTER_HOUR = 15 * 60_000L

/** Goes up by one each time home is resumed — a cheap key for "refresh when the user looks". */
@Composable
fun rememberResumeCount(): Int {
    val count = remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        count.intValue++
        onPauseOrDispose { }
    }
    return count.intValue
}

/** True while home is on screen; network refreshes only happen then. */
@Composable
private fun rememberIsVisible(): () -> Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return remember(lifecycle) { { lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) } }
}

/** "Koramangala, Bengaluru", when the user already allowed location for weather or travel times. */
@Composable
fun rememberPlaceName(enabled: Boolean, now: Long): State<String?> {
    val context = LocalContext.current
    val resumes = rememberResumeCount()
    val visible = rememberIsVisible()
    val allowed = enabled && Locator.hasPermission(context)
    return produceState(if (allowed) PlaceNames.cached(context) else null, allowed, resumes, now / QUARTER_HOUR) {
        if (!allowed) {
            value = null
            return@produceState
        }
        if (visible()) value = PlaceNames.current(context.applicationContext) ?: value
    }
}

/** UV index and air quality, alongside weather (same opt-in, same coarse location). */
@Composable
fun rememberOutdoors(enabled: Boolean, now: Long): State<Outdoors?> {
    val context = LocalContext.current
    val resumes = rememberResumeCount()
    val visible = rememberIsVisible()
    return produceState(if (enabled) OutdoorsRepository.cached() else null, enabled, resumes, now / QUARTER_HOUR) {
        if (!enabled) {
            value = null
            return@produceState
        }
        if (visible()) value = OutdoorsRepository.refresh(context.applicationContext) ?: value
    }
}

/** Drive time from here to [address] (the commute code At a Glance uses), refreshed every 15 minutes while visible. */
@Composable
fun rememberTripTo(address: String?, trafficKey: String, now: Long): State<Trip?> {
    val context = LocalContext.current
    val resumes = rememberResumeCount()
    val visible = rememberIsVisible()
    return produceState<Trip?>(null, address, trafficKey, resumes, now / QUARTER_HOUR) {
        if (address.isNullOrBlank()) {
            value = null
            return@produceState
        }
        if (visible()) value = Travel.trip(context.applicationContext, address, trafficKey) ?: value
    }
}

/** Screen time today, only with Usage access already granted. */
@Composable
fun rememberScreenTime(now: Long): State<Long?> {
    val context = LocalContext.current
    val resumes = rememberResumeCount()
    return produceState<Long?>(null, resumes, now / (5 * 60_000L)) {
        value = ScreenTime.today(context.applicationContext)
    }
}

data class BatteryLevel(val level: Int, val charging: Boolean)

@Composable
fun rememberBatteryLevel(): State<BatteryLevel?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<BatteryLevel?>(null) }
    // Only while home is started: nothing shows the level in the background, and registering again re-reads it.
    LifecycleStartEffect(context) {
        fun read(intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            if (level >= 0) state.value = BatteryLevel(level * 100 / scale, charging)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) = read(intent)
        }
        read(ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED))
        onStopOrDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return state
}

/** Everything the stats are built from; null means "not available", and that stat is simply left out. */
class TodayInputs(
    val now: Long,
    val settings: Settings,
    val weather: Weather?,
    val outdoors: Outdoors?,
    val homeTrip: Trip?,
    val workTrip: Trip?,
    val alarm: Long?,
    val battery: BatteryLevel?,
    val screenTime: Long?,
    /** The event the card leads with (in progress, or next). */
    val event: AgendaEvent?,
    val eventOngoing: Boolean,
    val timeFormat: SimpleDateFormat,
    val hourFormat: SimpleDateFormat,
)

/** Builds the stats, most relevant first. */
fun buildTodayStats(context: Context, input: TodayInputs): List<TodayStat> {
    val now = input.now
    val s = input.settings
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val hour = cal.get(Calendar.HOUR_OF_DAY)
    val weekday = cal.get(Calendar.DAY_OF_WEEK).let { it != Calendar.SATURDAY && it != Calendar.SUNDAY }
    fun time(ms: Long) = input.timeFormat.format(Date(ms))
    val out = mutableListOf<TodayStat>()

    // ---- the next thing on the calendar ----
    input.event?.let { e ->
        val soon = input.eventOngoing || e.begin - now < 2 * 3_600_000L
        val label = when {
            input.eventOngoing -> "Now"
            e.begin - now < 60 * 60_000L -> "In ${((e.begin - now) / 60_000L).coerceAtLeast(1)} min"
            else -> time(e.begin)
        }
        out += TodayStat(
            "e${e.id}${e.begin}", label, e.title, StatGlyph.Symbol(Icons.Outlined.CalendarToday),
            priority = if (soon) 90 else 58, roll = false, text = true, onClick = { e.open(context) },
        )
    }

    // ---- home and work ----
    val travelOn = s.travelTimes && Locator.hasPermission(context)
    val homeSet = s.homeAddress.isNotBlank()
    val workSet = s.workAddress.isNotBlank()
    if (travelOn) {
        // Same rhythm as At a Glance: weekday mornings lean to work, evenings to home.
        val toWork = weekday && hour in 6..10
        val toHome = weekday && hour in 16..20
        fun trip(id: String, label: String, trip: Trip?, relevant: Boolean) {
            if (trip == null) return
            if (trip.minutes <= 0) {
                out += TodayStat(id, label, "You're here", StatGlyph.Symbol(if (id == "home") Icons.Outlined.Home else Icons.Outlined.Work), priority = 6, roll = false, text = true)
                return
            }
            val delay = trip.delayMinutes ?: 0
            out += TodayStat(
                id, label,
                when {
                    // Without live traffic it's a range, not one exact-looking number.
                    !trip.live && trip.minutes < 100 -> "${trip.fastest}–${trip.minutes}"
                    trip.minutes < 60 -> "${trip.minutes}"
                    else -> formatDuration(trip.minutes * 60_000L)
                },
                StatGlyph.Symbol(Icons.Outlined.DirectionsCar),
                unit = if (trip.minutes < 60 || (!trip.live && trip.minutes < 100)) " min" else "",
                priority = if (relevant) 86 else 52,
                note = if (delay >= 2) "+$delay traffic" else if (trip.live) "Live traffic" else "Estimate",
                roll = trip.live,
                accent = delay >= 10,
                onClick = { Travel.openDirections(context, trip.dest) },
            )
        }
        if (homeSet) trip("home", "Home", input.homeTrip, toHome || (!toWork && hour >= 12))
        if (workSet) trip("work", "Work", input.workTrip, toWork)
    }
    if (!travelOn || (!homeSet && !workSet)) {
        out += TodayStat(
            "commute-setup", "Home & work", "Set up", StatGlyph.Symbol(Icons.Outlined.Home),
            priority = 12, roll = false, note = "Drive times",
            onClick = { SystemActions.start(context, Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
        )
    }

    // ---- weather extras ----
    val w = input.weather
    var daytime = hour in 7..17
    if (w != null) {
        // Rain chance over the next six hours.
        val next = w.hours.filter { it.at >= now - 30 * 60_000L }.take(6)
        if (next.size >= 3) {
            val peak = next.maxBy { it.rainChance }
            val chance = peak.rainChance
            out += TodayStat(
                "rain", "Rain", "$chance", StatGlyph.RainBars(next.map { it.rainChance }),
                unit = "%",
                note = if (chance >= 30) "around ${input.hourFormat.format(Date(peak.at))}" else "next 6h",
                priority = when {
                    chance >= 50 -> 88
                    chance >= 30 -> 62
                    chance > 0 -> 38
                    else -> 18
                },
                accent = chance >= 70,
            )
        }

        // Daylight: the sun's place between sunrise and sunset, or the wait for tomorrow's.
        val rise0 = w.sunrise
        val set0 = w.sunset
        val p = sunProgress(now, rise0, set0)
        if (p != null && rise0 != null && set0 != null) {
            val day = 24 * 3_600_000L
            var rise: Long = rise0
            var set: Long = set0
            while (now - rise > day) { rise += day; set += day }
            daytime = p in 0f..1f
            out += when {
                p in 0f..1f -> TodayStat(
                    "sun", "Sunset", time(set), StatGlyph.SunArc(p, night = false),
                    priority = if (set - now < 90 * 60_000L) 74 else 34, roll = false,
                    note = "${formatDuration(set - now)} of light",
                )
                p < 0f -> {
                    val night = ((now - (set - day)).toFloat() / (rise - (set - day))).coerceIn(0f, 1f)
                    TodayStat(
                        "sun", "Sunrise", time(rise), StatGlyph.SunArc(night, night = true),
                        priority = if (rise - now < 90 * 60_000L) 70 else 28, roll = false,
                        note = "in ${formatDuration(rise - now)}",
                    )
                }
                else -> {
                    val night = ((now - set).toFloat() / (rise + day - set)).coerceIn(0f, 1f)
                    TodayStat(
                        "sun", "Sunrise", time(rise + day), StatGlyph.SunArc(night, night = true),
                        priority = 24, roll = false,
                    )
                }
            }
        }
    }
    input.outdoors?.let { o ->
        val uvNow = o.uvNow
        val uvMax = o.uvMax
        if (daytime && uvNow != null) {
            val uv = uvNow.roundToInt()
            out += TodayStat(
                "uv", "UV", "$uv", StatGlyph.Meter((uvNow / 11.0).toFloat().coerceIn(0f, 1f), Icons.Outlined.WbSunny),
                note = uvLabel(uvNow), priority = when {
                    uv >= 6 -> 80
                    uv >= 3 -> 44
                    else -> 20
                },
                accent = uv >= 8,
            )
        } else if (!daytime && uvMax != null && hour < 12) {
            out += TodayStat(
                "uv", "UV peak", "${uvMax.roundToInt()}", StatGlyph.Meter((uvMax / 11.0).toFloat().coerceIn(0f, 1f), Icons.Outlined.WbSunny),
                note = uvLabel(uvMax), priority = 14,
            )
        }
        o.aqi?.let { aqi ->
            out += TodayStat(
                "air", "Air", "$aqi", StatGlyph.Meter((aqi / 300f).coerceIn(0f, 1f), Icons.Outlined.Air),
                note = aqiLabel(aqi), priority = when {
                    aqi > 150 -> 87
                    aqi > 100 -> 76
                    aqi > 50 -> 42
                    else -> 26
                },
                accent = aqi > 100,
            )
        }
    }

    // ---- the phone ----
    input.alarm?.takeIf { it - now in 0..24 * 3_600_000L }?.let { at ->
        val evening = hour >= 19 || hour < 4
        out += TodayStat(
            "alarm", "Alarm", time(at), StatGlyph.Symbol(Icons.Outlined.Alarm),
            priority = if (evening && at - now <= 14 * 3_600_000L) 78 else 25, roll = false,
            note = "in ${formatDuration(at - now)}",
            onClick = { SystemActions.openClock(context) },
        )
    }
    input.battery?.let { b ->
        val low = b.level <= 20 && !b.charging
        out += TodayStat(
            "battery", "Battery", "${b.level}", StatGlyph.Battery(b.level, b.charging),
            unit = "%",
            note = when {
                b.charging && b.level >= 100 -> "Charged"
                b.charging -> "Charging"
                low -> "Saver"
                else -> null
            },
            priority = when {
                low -> 92
                b.charging -> 48
                else -> 19
            },
            accent = low,
            onClick = if (low) ({ SystemActions.openBatterySaver(context) }) else null,
        )
    }
    input.screenTime?.takeIf { it >= 60_000L }?.let { ms ->
        out += TodayStat("screen", "Screen", formatDuration(ms), StatGlyph.Symbol(Icons.Outlined.HourglassBottom), priority = 21, note = "today")
    }

    return out.sortedByDescending { it.priority }
}

/** "3h 12m", "45m". */
fun formatDuration(ms: Long): String {
    val minutes = (ms / 60_000L).coerceAtLeast(0)
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0L -> "${m}m"
        m == 0L -> "${h}h"
        else -> "${h}h ${m}m"
    }
}
