package app.kite.launcher.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.kite.launcher.data.Settings
import java.net.Inet4Address
import java.util.Calendar

/**
 * Context homes: one home layout each for Morning, Work, Evening and Weekend.
 * The context comes from the clock, the work-hours schedule and (optionally) whether you're on your home Wi-Fi.
 * Home Wi-Fi is recognised by its router and subnet, so no location permission is needed.
 */
object ContextHomes {
    /** Which context is now. [atHome] is null when no home Wi-Fi is set. */
    fun current(settings: Settings, now: Calendar = Calendar.getInstance(), atHome: Boolean? = null): String {
        val day = now.get(Calendar.DAY_OF_WEEK)
        val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        // The schedule from Work hours (its defaults, 9–18 Mon–Fri, when Work hours itself is off).
        val workDay = day in settings.workDays
        val inWork = workDay && if (settings.workStart <= settings.workEnd) {
            minute in settings.workStart until settings.workEnd
        } else {
            minute >= settings.workStart || minute < settings.workEnd
        }
        return when {
            // On your home Wi-Fi you're not at work, whatever the clock says.
            inWork && atHome != true -> "Work"
            !workDay && (day == Calendar.SATURDAY || day == Calendar.SUNDAY) -> "Weekend"
            minute in 4 * 60 until 12 * 60 -> "Morning"
            else -> "Evening"
        }
    }

    /** "gw=…;net=…/24" for the Wi-Fi you're on now, or null when not on Wi-Fi. Needs only ACCESS_NETWORK_STATE. */
    fun wifiFingerprint(context: Context): String? = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val network = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(network) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
        val lp = cm.getLinkProperties(network) ?: return null
        val gateway = lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
        val link = lp.linkAddresses.firstOrNull { it.address is Inet4Address }
        val net = link?.let { la ->
            val bytes = la.address.address
            val prefix = la.prefixLength.coerceIn(0, 32)
            val mask = if (prefix == 0) 0 else -1 shl (32 - prefix)
            val ip = bytes.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xFF) }
            val masked = ip and mask
            "${(masked ushr 24) and 255}.${(masked ushr 16) and 255}.${(masked ushr 8) and 255}.${masked and 255}/$prefix"
        }
        if (gateway == null && net == null) return null
        listOfNotNull(gateway?.let { "gw=$it" }, net?.let { "net=$it" }, lp.domains?.takeIf { it.isNotBlank() }?.let { "dom=$it" }).joinToString(";")
    }.getOrNull()

    fun isAtHome(context: Context, settings: Settings): Boolean? {
        if (settings.homeNetwork.isBlank()) return null
        return wifiFingerprint(context) == settings.homeNetwork
    }
}
