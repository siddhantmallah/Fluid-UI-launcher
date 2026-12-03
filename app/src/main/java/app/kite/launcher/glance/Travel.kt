package app.kite.launcher.glance

import android.content.Context
import android.content.Intent
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.os.Build
import app.kite.launcher.system.SystemActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.math.roundToInt

data class Place(val lat: Double, val lng: Double)

/**
 * A drive from here to [dest]. [delayMinutes] is the live traffic delay — only known when a TomTom key is set
 * ([live] = true). Without one, [minutes] is a typical, traffic-free estimate from OpenStreetMap (OSRM).
 */
data class Trip(val dest: Place, val minutes: Int, val delayMinutes: Int?, val distanceKm: Double, val live: Boolean)

object Travel {
    private val places = ConcurrentHashMap<String, Place>()
    private val failedPlaces = ConcurrentHashMap<String, Long>()
    private val trips = ConcurrentHashMap<String, Pair<Trip, Long>>()

    /** Drive from your current (approximate) location to [address]. Cached for 10 minutes. */
    suspend fun trip(context: Context, address: String, trafficKey: String?): Trip? = withContext(Dispatchers.IO) {
        val dest = geocode(context, address) ?: return@withContext null
        val origin = Locator.current(context) ?: return@withContext null
        val now = System.currentTimeMillis()
        val cacheKey = String.format(Locale.US, "%.3f,%.3f>%.4f,%.4f|%b", origin.latitude, origin.longitude, dest.lat, dest.lng, !trafficKey.isNullOrBlank())
        trips[cacheKey]?.takeIf { now - it.second < 10 * 60_000L }?.let { return@withContext it.first }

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
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${dest.lat},${dest.lng}&travelmode=driving"))
        if (!SystemActions.start(context, nav) && !SystemActions.start(context, web)) SystemActions.toast(context, "No maps app found")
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
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context)
        val result: Address? = if (Build.VERSION.SDK_INT >= 33) {
            withTimeoutOrNull(8_000) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocationName(address, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (cont.isActive) cont.resume(addresses.firstOrNull())
                        }

                        override fun onError(errorMessage: String?) {
                            if (cont.isActive) cont.resume(null)
                        }
                    })
                }
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching { geocoder.getFromLocationName(address, 1)?.firstOrNull() }.getOrNull()
        }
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

    /** Typical drive time without live traffic, from the public OSRM server. */
    private fun osrm(origin: Location, dest: Place): Trip? {
        val url = String.format(
            Locale.US,
            "https://router.project-osrm.org/route/v1/driving/%.5f,%.5f;%.5f,%.5f?overview=false",
            origin.longitude, origin.latitude, dest.lng, dest.lat,
        )
        val body = Http.get(url) ?: return null
        return runCatching {
            val route = JSONObject(body).getJSONArray("routes").getJSONObject(0)
            Trip(
                dest = dest,
                minutes = (route.getDouble("duration") / 60.0).roundToInt().coerceAtLeast(1),
                delayMinutes = null,
                distanceKm = route.getDouble("distance") / 1000.0,
                live = false,
            )
        }.getOrNull()
    }
}
