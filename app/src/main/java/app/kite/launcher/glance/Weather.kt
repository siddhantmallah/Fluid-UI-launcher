package app.kite.launcher.glance

import android.content.Context
import androidx.core.text.util.LocalePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

/** One hour of forecast. */
data class HourForecast(val at: Long, val temperature: Int, val code: Int, val rainChance: Int)

/** [rainAt] = start of the first hour in the next ~3 h with a high chance of rain (when it isn't raining already). */
data class Weather(
    val temperature: Int,
    val unit: String,
    val code: Int,
    val isDay: Boolean,
    val rainAt: Long?,
    val rainChance: Int,
    val fetchedAt: Long,
    val feelsLike: Int? = null,
    val high: Int? = null,
    val low: Int? = null,
    val sunrise: Long? = null,
    val sunset: Long? = null,
    val hours: List<HourForecast> = emptyList(),
    /** Tomorrow: low, high, weather code. */
    val tomorrow: Triple<Int, Int, Int>? = null,
)

/**
 * Current conditions + short-term rain from Open-Meteo (free, no API key, no account).
 * Only an approximate location (2 decimals ≈ 1 km) ever leaves the phone, and only when the user turns weather on.
 */
object WeatherRepository {
    @Volatile private var cache: Weather? = null

    fun cached(): Weather? = cache

    fun hasPermission(context: Context) = Locator.hasPermission(context)

    suspend fun refresh(context: Context, maxAgeMs: Long = 30 * 60_000L): Weather? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cache?.takeIf { now - it.fetchedAt < maxAgeMs }?.let { return@withContext it }
        val location = Locator.current(context, maxAgeMs = 3 * 3_600_000L) ?: return@withContext cache
        val fahrenheit = LocalePreferences.getTemperatureUnit() == LocalePreferences.TemperatureUnit.FAHRENHEIT
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f" +
                "&current=temperature_2m,apparent_temperature,weather_code,is_day" +
                "&hourly=temperature_2m,weather_code,precipitation_probability" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset" +
                "&forecast_hours=12&forecast_days=2&timezone=auto&timeformat=unixtime&temperature_unit=%s",
            location.latitude, location.longitude, if (fahrenheit) "fahrenheit" else "celsius",
        )
        val body = Http.get(url) ?: return@withContext cache
        runCatching {
            val json = JSONObject(body)
            val current = json.getJSONObject("current")
            val code = current.getInt("weather_code")
            var rainAt: Long? = null
            var rainChance = 0
            val hours = mutableListOf<HourForecast>()
            json.optJSONObject("hourly")?.let { hourly ->
                val times = hourly.getJSONArray("time")
                val chances = hourly.optJSONArray("precipitation_probability")
                val temps = hourly.optJSONArray("temperature_2m")
                val codes = hourly.optJSONArray("weather_code")
                for (i in 0 until times.length()) {
                    val at = times.getLong(i) * 1000
                    val chance = chances?.optInt(i, 0) ?: 0
                    if (!isWet(code) && rainAt == null && at >= now - 30 * 60_000L && at <= now + 3 * 3_600_000L && chance >= 60) {
                        rainAt = at
                        rainChance = chance
                    }
                    if (at >= now - 30 * 60_000L && temps != null && codes != null) {
                        hours += HourForecast(at, temps.optDouble(i).roundToInt(), codes.optInt(i), chance)
                    }
                }
            }
            val daily = json.optJSONObject("daily")
            fun dailyLong(key: String) = daily?.optJSONArray(key)?.optLong(0)?.takeIf { it > 0 }?.times(1000)
            fun dailyInt(key: String) = daily?.optJSONArray(key)?.optDouble(0)?.takeIf { !it.isNaN() }?.roundToInt()
            Weather(
                temperature = current.getDouble("temperature_2m").roundToInt(),
                unit = if (fahrenheit) "°F" else "°C",
                code = code,
                isDay = current.optInt("is_day", 1) == 1,
                rainAt = rainAt,
                rainChance = rainChance,
                fetchedAt = now,
                feelsLike = current.optDouble("apparent_temperature").takeIf { !it.isNaN() }?.roundToInt(),
                high = dailyInt("temperature_2m_max"),
                low = dailyInt("temperature_2m_min"),
                sunrise = dailyLong("sunrise"),
                sunset = dailyLong("sunset"),
                hours = hours,
                tomorrow = runCatching {
                    val lo = daily!!.getJSONArray("temperature_2m_min").getDouble(1).roundToInt()
                    val hi = daily.getJSONArray("temperature_2m_max").getDouble(1).roundToInt()
                    Triple(lo, hi, daily.getJSONArray("weather_code").getInt(1))
                }.getOrNull(),
            )
        }.getOrNull()?.also { cache = it } ?: cache
    }

    private fun isWet(code: Int) = code in 51..67 || code in 80..82 || code in 95..99
}

/** WMO weather code → short description. */
fun weatherLabel(code: Int): String = when (code) {
    0 -> "Clear"
    1 -> "Mostly clear"
    2 -> "Partly cloudy"
    3 -> "Cloudy"
    45, 48 -> "Fog"
    in 51..57 -> "Drizzle"
    in 61..67 -> "Rain"
    in 71..77 -> "Snow"
    in 80..82 -> "Showers"
    85, 86 -> "Snow showers"
    in 95..99 -> "Thunderstorm"
    else -> "Weather"
}
