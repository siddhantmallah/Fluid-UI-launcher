package app.kite.launcher.system

import android.content.Context
import app.kite.launcher.glance.Http
import app.kite.launcher.glance.Locator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Locale

/**
 * UV and air quality for the Today card. [uvNow] / [uvMax] are the UV index now and today's peak;
 * [aqi] is the US AQI (0–500) and [pm25] fine particles in µg/m³. Any of them may be missing.
 */
data class Outdoors(
    val uvNow: Double?,
    val uvMax: Double?,
    val aqi: Int?,
    val pm25: Double?,
    val fetchedAt: Long,
)

/**
 * UV index (Open-Meteo forecast) and air quality (Open-Meteo air-quality API). Free, no key, no account —
 * only the same ~1 km rounded coordinates the weather call already sends. Cached for 30 minutes.
 */
object OutdoorsRepository {
    @Volatile private var cache: Outdoors? = null

    fun cached(): Outdoors? = cache

    suspend fun refresh(context: Context, maxAgeMs: Long = 30 * 60_000L): Outdoors? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cache?.takeIf { now - it.fetchedAt < maxAgeMs }?.let { return@withContext it }
        val location = withTimeoutOrNull(12_000) { Locator.current(context, maxAgeMs = 3 * 3_600_000L) } ?: return@withContext cache
        val lat = location.latitude
        val lng = location.longitude
        val uvUrl = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=uv_index&daily=uv_index_max&forecast_days=1&timezone=auto",
            lat, lng,
        )
        val airUrl = String.format(
            Locale.US,
            "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.2f&longitude=%.2f&current=us_aqi,pm2_5&timezone=auto",
            lat, lng,
        )
        val result = withTimeoutOrNull(20_000) {
            coroutineScope {
                val uv = async { Http.get(uvUrl) }
                val air = async { Http.get(airUrl) }
                parse(uv.await(), air.await(), now)
            }
        }
        // Keep the last good values when one call fails, rather than flickering a stat off and on.
        val merged = when {
            result == null -> cache
            else -> {
                val old = cache
                Outdoors(
                    uvNow = result.uvNow ?: old?.uvNow,
                    uvMax = result.uvMax ?: old?.uvMax,
                    aqi = result.aqi ?: old?.aqi,
                    pm25 = result.pm25 ?: old?.pm25,
                    fetchedAt = now,
                )
            }
        }
        if (merged != null && (merged.uvNow != null || merged.aqi != null)) cache = merged
        cache
    }

    private fun parse(uvBody: String?, airBody: String?, now: Long): Outdoors? {
        if (uvBody == null && airBody == null) return null
        var uvNow: Double? = null
        var uvMax: Double? = null
        var aqi: Int? = null
        var pm25: Double? = null
        runCatching {
            val json = JSONObject(uvBody ?: return@runCatching)
            uvNow = json.optJSONObject("current")?.optDouble("uv_index")?.takeIf { !it.isNaN() }
            uvMax = json.optJSONObject("daily")?.optJSONArray("uv_index_max")?.optDouble(0)?.takeIf { !it.isNaN() }
        }
        runCatching {
            val current = JSONObject(airBody ?: return@runCatching).optJSONObject("current") ?: return@runCatching
            aqi = current.optDouble("us_aqi").takeIf { !it.isNaN() }?.toInt()
            pm25 = current.optDouble("pm2_5").takeIf { !it.isNaN() }
        }
        return Outdoors(uvNow, uvMax, aqi, pm25, now)
    }
}

/** WHO-style UV wording. */
fun uvLabel(uv: Double): String = when {
    uv < 3 -> "Low"
    uv < 6 -> "Moderate"
    uv < 8 -> "High"
    uv < 11 -> "Very high"
    else -> "Extreme"
}

/** US AQI category, shortened so it fits a pill. */
fun aqiLabel(aqi: Int): String = when {
    aqi <= 50 -> "Good"
    aqi <= 100 -> "Moderate"
    aqi <= 150 -> "Poor for some"
    aqi <= 200 -> "Unhealthy"
    aqi <= 300 -> "Very unhealthy"
    else -> "Hazardous"
}
