package app.kite.launcher.glance

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

/** Approximate location for weather and travel times (only when the user turned those on). */
object Locator {
    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun current(context: Context, maxAgeMs: Long = 30 * 60_000L): Location? {
        if (!hasPermission(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val last = runCatching {
            val known = lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }
            // The newest fix, or a sharper one from about the same moment.
            known.maxOfOrNull { it.time }?.let { newest -> known.filter { newest - it.time < 120_000L }.minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE } }
        }.getOrNull()
        if (last != null && now - last.time < maxAgeMs) return last
        if (Build.VERSION.SDK_INT >= 30) {
            val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
                .firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) } ?: return last
            val fresh = withTimeoutOrNull(10_000) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val signal = CancellationSignal()
                    runCatching {
                        lm.getCurrentLocation(provider, signal, context.mainExecutor) { if (cont.isActive) cont.resume(it) }
                    }.onFailure { if (cont.isActive) cont.resume(null) }
                    cont.invokeOnCancellation { signal.cancel() }
                }
            }
            return fresh ?: last
        }
        return last
    }
}

/** Tiny HTTP GET helper (blocking — call from Dispatchers.IO). */
internal object Http {
    /**
     * Every answer we ask for (weather, air quality, routes, place names) is a few KB of JSON. A server that keeps
     * sending, by mistake or on purpose, would otherwise fill the launcher's memory, so anything past this is dropped.
     */
    private const val MAX_BYTES = 2 shl 20

    fun get(url: String): String? = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 8_000
        conn.setRequestProperty("User-Agent", "KiteLauncher/1.0 (Android)")
        try {
            if (conn.responseCode !in 200..299 || conn.contentLengthLong > MAX_BYTES) return@runCatching null
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            conn.inputStream.use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (out.size() + n > MAX_BYTES) return@runCatching null
                    out.write(buf, 0, n)
                }
            }
            out.toString(Charsets.UTF_8.name())
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
