package app.kite.launcher.glance

import java.util.Calendar
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Turns an empty-road drive time into an honest range. The free route service knows the roads but not the traffic, so
 * its "18 min" across a city at six in the evening is really 25 to 45. City streets slow down far more than motorways,
 * and both depend on the hour.
 */
object TypicalTraffic {
    /** Fewest and most minutes to expect for a drive that takes [freeMinutes] on empty roads over [km]. */
    fun range(freeMinutes: Double, km: Double, hour: Int, weekend: Boolean): IntRange {
        val speed = if (freeMinutes > 0) km / (freeMinutes / 60.0) else 0.0
        // 1 for city streets (up to 40 km/h even when empty), 0 for a motorway run (75 km/h and up).
        val city = ((75.0 - speed) / 35.0).coerceIn(0.0, 1.0)
        val busy = busy(hour, weekend)
        val low = freeMinutes * (1.05 + city * (0.15 + 0.3 * busy))
        val high = freeMinutes * (1.2 + city * (0.3 + 0.85 * busy))
        // Round numbers, so it doesn't look more exact than it is.
        val step = if (high < 15) 1.0 else 5.0
        val from = (floor(low / step) * step).toInt().coerceAtLeast(1)
        return from..(ceil(high / step) * step).toInt().coerceAtLeast(from + 1)
    }

    fun range(freeMinutes: Double, km: Double, at: Long): IntRange {
        val c = Calendar.getInstance().apply { timeInMillis = at }
        val day = c.get(Calendar.DAY_OF_WEEK)
        return range(freeMinutes, km, c.get(Calendar.HOUR_OF_DAY), day == Calendar.SATURDAY || day == Calendar.SUNDAY)
    }

    /** 0 (empty roads) to 1 (rush hour). */
    private fun busy(hour: Int, weekend: Boolean): Double = when {
        hour >= 23 || hour < 6 -> 0.1
        weekend -> if (hour in 11..20) 0.6 else 0.3
        hour in 8..10 || hour in 17..20 -> 1.0
        hour in 11..16 -> 0.6
        else -> 0.5
    }
}
