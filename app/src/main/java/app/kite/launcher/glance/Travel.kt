package app.kite.launcher.glance

import android.content.Context
import android.content.Intent
import android.location.Address
import android.location.Location
import android.net.Uri
import app.kite.launcher.system.SafeGeocoder
import app.kite.launcher.system.SystemActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class Place(val lat: Double, val lng: Double)

/**
 * A drive from here to [dest]. With a TomTom key ([live] = true) [minutes] is the real time in today's traffic and
 * [delayMinutes] how much of it is traffic. Without one nobody told us about the traffic: [fastest] to [minutes] is the
 * range to expect at this time of day ([TypicalTraffic]), and it must be shown as an estimate. [minutes] is always the
 * careful number, so "leave by" times don't make anyone late.
 */
data class Trip(
    val dest: Place,
    val minutes: Int,
    val delayMinutes: Int?,
    val distanceKm: Double,
    val live: Boolean,
    val fastest: Int = minutes,
) {
    /** "40 min" when it's live, "25–45 min" when it's an estimate. */
    val time: String
        get() = when {
            live || fastest >= minutes -> span(minutes)
            minutes < 100 -> "$fastest–$minutes min" // "45–75 min" reads faster than "45 min – 1 h 15 min"
            else -> "${span(fastest)} – ${span(minutes)}"
        }

    private fun span(m: Int) = if (m < 60) "$m min" else "${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else "")
}

object Travel {
    private val places = ConcurrentHashMap<String, Place>()
    private val failedPlaces = ConcurrentHashMap<String, Long>()
    private val trips = ConcurrentHashMap<String, Pair<Trip, Long>>()

    /** Drive from your current (approximate) location to [address]. Cached for a few minutes. */
    suspend fun trip(context: Context, address: String, trafficKey: String?): Trip? = withContext(Dispatchers.IO) {
        val dest = geocode(context, address) ?: return@withContext null
        // Half an hour can put you across town: travel times need to know where you are now.
        val origin = Locator.current(context, maxAgeMs = 5 * 60_000L) ?: return@withContext null
        val now = System.currentTimeMillis()
        val cacheKey = String.format(Locale.US, "%.3f,%.3f>%.4f,%.4f|%b", origin.latitude, origin.longitude, dest.lat, dest.lng, !trafficKey.isNullOrBlank())
        trips[cacheKey]?.takeIf { now - it.second < (if (it.first.live) 4 else 10) * 60_000L }?.let { return@withContext it.first }

        val straight = FloatArray(1).also { Location.distanceBetween(origin.latitude, origin.longitude, dest.lat, dest.lng, it) }[0] / 1000.0
        val trip = if (straight < 0.7) {
            Trip(dest, 0, null, straight, live = false) // already there
        } else {
            trafficKey?.takeIf { it.isNotBlank() }?.let { tomTom(origin, dest, it) } ?: osrm(origin, dest)
        } ?: return@withContext null
        trips[cacheKey] = trip to now
        trip
    }

    fun openDirections(context: Context, dest: Place) {
        val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${dest.lat},${dest.lng}"))
        // Phones without Google Maps (Huawei Petal Maps, HERE, OsmAnd…) take a plain geo: point.
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:${dest.lat},${dest.lng}?q=${dest.lat},${dest.lng}"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${dest.lat},${dest.lng}&travelmode=driving"))
        if (!SystemActions.start(context, nav) && !SystemActions.start(context, geo) && !SystemActions.start(context, web)) {
            SystemActions.toast(context, "No maps app found")
        }
    }

    private suspend fun geocode(context: Context, address: String): Place? {
        // A place picked on the map: exact coordinates, nothing to look up.
        if (address.startsWith("geo:")) {
            val (lat, lng) = address.removePrefix("geo:").split(',').mapNotNull { it.trim().toDoubleOrNull() }.takeIf { it.size == 2 } ?: return null
            return Place(lat, lng)
        }
        val key = address.trim().lowercase()
        places[key]?.let { return it }
        // Don't hammer the geocoder for an address it couldn't find recently.
        failedPlaces[key]?.let { if (System.currentTimeMillis() - it < 30 * 60_000L) return null }
        // No geocoder on many phones without Google services: only map-picked places (geo:) get drive times there.
        if (!SafeGeocoder.available()) return null
        val result: Address? = SafeGeocoder.byName(context, address, max = 1, timeoutMs = 8_000).firstOrNull()
        val place = result?.takeIf { it.hasLatitude() && it.hasLongitude() }?.let { Place(it.latitude, it.longitude) }
        if (place != null) places[key] = place else failedPlaces[key] = System.currentTimeMillis()
        return place
    }

    /** Real-time traffic (needs the user's free TomTom key). */
    private fun tomTom(origin: Location, dest: Place, key: String): Trip? {
        val url = String.format(
            Locale.US,
            "https://api.tomtom.com/routing/1/calculateRoute/%.5f,%.5f:%.5f,%.5f/json?traffic=true&travelMode=car&key=%s",
            origin.latitude, origin.longitude, dest.lat, dest.lng, Uri.encode(key),
        )
        val body = Http.get(url) ?: return null
        return runCatching {
            val summary = JSONObject(body).getJSONArray("routes").getJSONObject(0).getJSONObject("summary")
            Trip(
                dest = dest,
                minutes = (summary.getInt("travelTimeInSeconds") / 60.0).roundToInt().coerceAtLeast(1),
                delayMinutes = (summary.optInt("trafficDelayInSeconds", 0) / 60.0).roundToInt(),
                distanceKm = summary.getInt("lengthInMeters") / 1000.0,
                live = true,
            )
        }.getOrNull()
    }

    /** An empty-road drive time from the public OSRM server, widened to what that drive usually takes at this hour. */
    private fun osrm(origin: Location, dest: Place): Trip? {
        val url = String.format(
            Locale.US,
            "https://router.project-osrm.org/route/v1/driving/%.5f,%.5f;%.5f,%.5f?overview=false",
            origin.longitude, origin.latitude, dest.lng, dest.lat,
        )
        val body = Http.get(url) ?: return null
        return runCatching {
            val route = JSONObject(body).getJSONArray("routes").getJSONObject(0)
            val km = route.getDouble("distance") / 1000.0
            val expect = TypicalTraffic.range(route.getDouble("duration") / 60.0, km, System.currentTimeMillis())
            Trip(dest = dest, minutes = expect.last, delayMinutes = null, distanceKm = km, live = false, fastest = expect.first)
        }.getOrNull()
    }
}
