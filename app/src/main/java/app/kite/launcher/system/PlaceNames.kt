package app.kite.launcher.system

import android.content.Context
import android.location.Address
import app.kite.launcher.glance.Locator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * "Koramangala, Bengaluru" — the neighbourhood and city you're in, from the same approximate location weather
 * uses. Reverse-geocoded on the phone's own Geocoder; never asks for permission (returns null without it).
 * Cached per ~1 km cell for a day, and the last answer is kept on disk so the card shows it instantly.
 */
object PlaceNames {
    private const val PREFS = "today_place"
    private const val DAY = 24 * 3_600_000L

    @Volatile private var memory: Triple<String, String, Long>? = null // cell, name, time

    /** Last known name (possibly stale), without touching location or the network. */
    fun cached(context: Context): String? {
        memory?.let { return it.second }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val name = prefs.getString("name", null) ?: return null
        memory = Triple(prefs.getString("cell", "") ?: "", name, prefs.getLong("at", 0L))
        return name
    }

    suspend fun current(context: Context): String? = withContext(Dispatchers.IO) {
        if (!Locator.hasPermission(context)) return@withContext null
        val stale = cached(context)
        val location = withTimeoutOrNull(12_000) { Locator.current(context) } ?: return@withContext stale
        // Same rounding as the weather call: about 1 km, so a walk across the room doesn't trigger a lookup.
        val cell = String.format(Locale.US, "%.2f,%.2f", location.latitude, location.longitude)
        memory?.let { (c, name, at) -> if (c == cell && System.currentTimeMillis() - at < DAY) return@withContext name }
        // Many phones without Google services have no geocoder: the card just shows no place name there.
        if (!SafeGeocoder.available()) return@withContext stale
        val address = SafeGeocoder.byPoint(context, location.latitude, location.longitude, timeoutMs = 8_000) ?: return@withContext stale
        val name = runCatching { format(address) }.getOrNull() ?: return@withContext stale
        val now = System.currentTimeMillis()
        memory = Triple(cell, name, now)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("cell", cell).putString("name", name).putLong("at", now).apply()
        name
    }

    /** Neighbourhood + city; or city + region when there's no neighbourhood. Never a street or house number. */
    private fun format(a: Address): String? {
        val city = a.locality ?: a.subAdminArea
        val area = a.subLocality?.takeIf { it != city }
        val parts = when {
            area != null && city != null -> listOf(area, city)
            city != null -> listOfNotNull(city, a.adminArea?.takeIf { it != city })
            else -> listOfNotNull(a.adminArea, a.countryName)
        }
        return parts.filter { it.isNotBlank() }.take(2).joinToString(", ").ifBlank { null }
    }
}
