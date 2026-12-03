package app.kite.launcher.glance

import android.content.Context
import android.graphics.BitmapFactory
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume

/** One search result: a real place with exact coordinates. */
data class PlaceHit(val title: String, val detail: String, val lat: Double, val lng: Double) {
    /** What Settings shows and stores as the address. */
    val label: String get() = if (detail.isBlank()) title else "$title, $detail"
}

/**
 * Address search for home and work: as-you-type suggestions from OpenStreetMap (Photon), plus the phone's own
 * geocoder, which knows house numbers OpenStreetMap often doesn't. Only the typed text (and, to rank nearby
 * places first, your approximate location) is sent.
 */
object Places {
    suspend fun search(context: Context, query: String, near: Location?): List<PlaceHit> = coroutineScope {
        val q = query.trim()
        if (q.length < 3) return@coroutineScope emptyList()
        val osm = async(Dispatchers.IO) { photon(q, near) }
        val phone = async(Dispatchers.IO) { geocoder(context, q) }
        merge(osm.await(), phone.await(), near)
    }

    /** The address at a point (after nudging the pin on the map). */
    suspend fun reverse(context: Context, lat: Double, lng: Double): PlaceHit? = withContext(Dispatchers.IO) {
        val url = String.format(Locale.US, "https://photon.komoot.io/reverse?lat=%.6f&lon=%.6f&limit=1%s", lat, lng, langParam())
        val fromOsm = Http.get(url)?.let { parsePhoton(it).firstOrNull() }
        val fromPhone = if (fromOsm == null || fromOsm.title.none { it.isDigit() }) reverseGeocoder(context, lat, lng) else null
        (fromPhone ?: fromOsm)?.copy(lat = lat, lng = lng)
    }

    private fun langParam(): String {
        // Photon speaks a handful of languages; otherwise it answers in the local one, which is fine.
        val lang = Locale.getDefault().language
        return if (lang in setOf("en", "de", "fr", "it")) "&lang=$lang" else ""
    }

    private fun photon(q: String, near: Location?): List<PlaceHit> {
        val bias = near?.let { String.format(Locale.US, "&lat=%.3f&lon=%.3f", it.latitude, it.longitude) }.orEmpty()
        val body = Http.get("https://photon.komoot.io/api/?q=${Uri.encode(q)}&limit=8${langParam()}$bias") ?: return emptyList()
        return parsePhoton(body)
    }

    private fun parsePhoton(body: String): List<PlaceHit> = runCatching {
        val features = JSONObject(body).getJSONArray("features")
        (0 until features.length()).mapNotNull { i ->
            val f = features.getJSONObject(i)
            val coords = f.getJSONObject("geometry").getJSONArray("coordinates")
            val p = f.getJSONObject("properties")
            fun str(k: String) = p.optString(k).takeIf { it.isNotBlank() && it != "null" }
            val street = listOfNotNull(str("housenumber"), str("street")).joinToString(" ").ifBlank { null }
            val title = str("name") ?: street ?: return@mapNotNull null
            val detail = listOfNotNull(
                street?.takeIf { str("name") != null },
                str("district") ?: str("locality"),
                str("city") ?: str("county"),
                str("state"),
                str("postcode"),
                str("country"),
            ).distinct().filter { it != title }.joinToString(", ")
            PlaceHit(title, detail, coords.getDouble(1), coords.getDouble(0))
        }
    }.getOrDefault(emptyList())

    private suspend fun geocoder(context: Context, q: String): List<PlaceHit> {
        if (!Geocoder.isPresent()) return emptyList()
        val g = Geocoder(context)
        val found: List<Address> = if (Build.VERSION.SDK_INT >= 33) {
            withTimeoutOrNull(6_000) {
                suspendCancellableCoroutine { cont ->
                    g.getFromLocationName(q, 5, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) { if (cont.isActive) cont.resume(addresses) }
                        override fun onError(errorMessage: String?) { if (cont.isActive) cont.resume(emptyList()) }
                    })
                }
            } ?: emptyList()
        } else {
            @Suppress("DEPRECATION")
            runCatching { g.getFromLocationName(q, 5) }.getOrNull().orEmpty()
        }
        return found.mapNotNull { it.toHit() }
    }

    private suspend fun reverseGeocoder(context: Context, lat: Double, lng: Double): PlaceHit? {
        if (!Geocoder.isPresent()) return null
        val g = Geocoder(context)
        val found: Address? = if (Build.VERSION.SDK_INT >= 33) {
            withTimeoutOrNull(6_000) {
                suspendCancellableCoroutine { cont ->
                    g.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) { if (cont.isActive) cont.resume(addresses.firstOrNull()) }
                        override fun onError(errorMessage: String?) { if (cont.isActive) cont.resume(null) }
                    })
                }
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching { g.getFromLocation(lat, lng, 1)?.firstOrNull() }.getOrNull()
        }
        return found?.toHit()
    }

    private fun Address.toHit(): PlaceHit? {
        if (!hasLatitude() || !hasLongitude()) return null
        val line = (0..maxAddressLineIndex).mapNotNull { getAddressLine(it) }.joinToString(", ")
        val first = line.substringBefore(',').trim()
        val title = featureName?.takeIf { it.isNotBlank() && it != first && !it.all { c -> c.isDigit() } }
            ?: first.ifBlank { return null }
        val detail = line.removePrefix(title).trim(',', ' ').ifBlank { listOfNotNull(locality, adminArea, countryName).joinToString(", ") }
        return PlaceHit(title, detail, latitude, longitude)
    }

    /** Both lists, nearest first when we know where you are; the same spot from both sources shows once. */
    private fun merge(osm: List<PlaceHit>, phone: List<PlaceHit>, near: Location?): List<PlaceHit> {
        val out = ArrayList<PlaceHit>()
        for (hit in phone + osm) {
            if (out.none { distanceM(it, hit) < 40.0 && it.title.equals(hit.title, ignoreCase = true) }) out += hit
        }
        if (near == null) return out.take(10)
        return out.sortedBy { h ->
            FloatArray(1).also { Location.distanceBetween(near.latitude, near.longitude, h.lat, h.lng, it) }[0] / 1000f
        }.let { sorted ->
            // Keep the sources' own ranking for close calls: only push clearly far-away places down.
            val nearOnes = sorted.filter { distanceKm(near, it) < 150f }
            (nearOnes + sorted.filter { distanceKm(near, it) >= 150f }).take(10)
        }
    }

    private fun distanceKm(near: Location, h: PlaceHit) =
        FloatArray(1).also { Location.distanceBetween(near.latitude, near.longitude, h.lat, h.lng, it) }[0] / 1000f

    private fun distanceM(a: PlaceHit, b: PlaceHit) =
        FloatArray(1).also { Location.distanceBetween(a.lat, a.lng, b.lat, b.lng, it) }[0].toDouble()
}

/** OpenStreetMap map tiles for the "is this the right spot?" map, cached in memory. */
object MapTiles {
    private val cache = LruCache<String, ImageBitmap>(64)

    fun cached(z: Int, x: Int, y: Int): ImageBitmap? = cache.get("$z/$x/$y")

    suspend fun load(z: Int, x: Int, y: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = "$z/$x/$y"
        cache.get(key)?.let { return@withContext it }
        val n = 1 shl z
        if (y !in 0 until n) return@withContext null
        val wrapped = Math.floorMod(x, n)
        runCatching {
            val conn = URL("https://tile.openstreetmap.org/$z/$wrapped/$y.png").openConnection() as HttpURLConnection
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            conn.setRequestProperty("User-Agent", "KiteLauncher/1.0 (Android)")
            try {
                if (conn.responseCode !in 200..299) null
                else conn.inputStream.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
            } finally {
                conn.disconnect()
            }
        }.getOrNull()?.also { cache.put(key, it) }
    }
}
