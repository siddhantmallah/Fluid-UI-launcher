package app.kite.launcher.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Is Google here? Phones without Google Mobile Services (Huawei with EMUI/HarmonyOS, Amazon Fire, AOSP builds)
 * have no Play services, Play Store or Google app, so everything that leans on them asks here first and steps
 * aside quietly. Only PackageManager is used — no Play services library.
 */
object Gms {
    const val PLAY_SERVICES = "com.google.android.gms"
    const val PLAY_STORE = "com.android.vending"
    const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

    private val cache = ConcurrentHashMap<String, Pair<Boolean, Long>>()

    /** Google Play services is installed and enabled. */
    fun available(context: Context): Boolean = installed(context, PLAY_SERVICES)

    /** The Google Play Store app is installed and enabled. */
    fun playStore(context: Context): Boolean = installed(context, PLAY_STORE)

    /** The Google app (search, Lens, song search) is installed and enabled. */
    fun googleApp(context: Context): Boolean = installed(context, GOOGLE_APP)

    /** [pkg] is installed, visible to us and enabled. Cached for a minute (it's asked during composition). */
    fun installed(context: Context, pkg: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        cache[pkg]?.let { (ok, at) -> if (now - at < 60_000L) return ok }
        val ok = try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= 33) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION") pm.getApplicationInfo(pkg, 0)
            }
            info.enabled && when (pm.getApplicationEnabledSetting(pkg)) {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
                else -> true
            }
        } catch (e: Exception) {
            false
        }
        cache[pkg] = ok to now
        return ok
    }

    /** Some installed, enabled app will take [intent] (what startActivity would find). */
    fun canHandle(context: Context, intent: Intent): Boolean = try {
        @Suppress("DEPRECATION")
        context.packageManager.resolveActivity(intent, if (intent.component != null) 0 else PackageManager.MATCH_DEFAULT_ONLY) != null
    } catch (e: Exception) {
        false
    }
}

/**
 * The phone's own geocoder, made safe: on many phones without Google services [Geocoder.isPresent] is false, and
 * even when it's true lookups can throw (IOException, IllegalArgumentException), return null or never answer.
 * Every call here returns empty/null instead, within [timeoutMs].
 */
object SafeGeocoder {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun available(): Boolean = try {
        Geocoder.isPresent()
    } catch (e: Throwable) {
        false
    }

    suspend fun byName(context: Context, query: String, max: Int = 5, timeoutMs: Long = 6_000): List<Address> {
        if (query.isBlank() || !available()) return emptyList()
        val app = context.applicationContext
        val found: List<Address>? = if (Build.VERSION.SDK_INT >= 33) {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine<List<Address>> { cont ->
                    val done: (List<Address>) -> Unit = { if (cont.isActive) cont.resume(it) }
                    try {
                        Geocoder(app).getFromLocationName(query, max, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) = done(addresses.toList())
                            override fun onError(errorMessage: String?) = done(emptyList())
                        })
                    } catch (e: Throwable) {
                        done(emptyList())
                    }
                }
            }
        } else {
            blocking(timeoutMs) {
                @Suppress("DEPRECATION")
                Geocoder(app).getFromLocationName(query, max)
            }
        }
        return found.orEmpty()
    }

    suspend fun byPoint(context: Context, lat: Double, lng: Double, timeoutMs: Long = 6_000): Address? {
        if (!available() || lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
        val app = context.applicationContext
        return if (Build.VERSION.SDK_INT >= 33) {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine<Address?> { cont ->
                    val done: (Address?) -> Unit = { if (cont.isActive) cont.resume(it) }
                    try {
                        Geocoder(app).getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) = done(addresses.firstOrNull())
                            override fun onError(errorMessage: String?) = done(null)
                        })
                    } catch (e: Throwable) {
                        done(null)
                    }
                }
            }
        } else {
            blocking(timeoutMs) {
                @Suppress("DEPRECATION")
                Geocoder(app).getFromLocation(lat, lng, 1)?.firstOrNull()
            }
        }
    }

    /** Old, blocking geocoder calls run off to the side so a stuck lookup can't hold the caller past [timeoutMs]. */
    private suspend fun <T> blocking(timeoutMs: Long, block: () -> T?): T? {
        val job = scope.async { runCatching { block() }.getOrNull() }
        val out = withTimeoutOrNull(timeoutMs) { job.await() }
        if (out == null) job.cancel()
        return out
    }
}
