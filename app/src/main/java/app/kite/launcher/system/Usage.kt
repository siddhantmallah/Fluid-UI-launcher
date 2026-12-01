package app.kite.launcher.system

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import kotlin.math.ln

/** Optional "Usage access": lets dock suggestions learn from every app you open, not just ones opened from Kite. */
object Usage {
    @Suppress("DEPRECATION")
    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openSettings(context: Context) {
        val specific = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        if (!SystemActions.start(context, specific)) SystemActions.start(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    /** Package → score, favouring apps used a lot and recently (last 3 days). Blocking: call off the main thread. */
    fun scores(context: Context): Map<String, Double> {
        if (!hasAccess(context)) return emptyMap()
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val now = System.currentTimeMillis()
        val stats = runCatching { usm.queryAndAggregateUsageStats(now - 3 * 86_400_000L, now) }.getOrNull() ?: return emptyMap()
        return stats.values
            .filter { it.totalTimeInForeground > 0 && it.packageName != context.packageName }
            .associate { s ->
                val minutes = s.totalTimeInForeground / 60_000.0
                val hoursAgo = (now - s.lastTimeUsed).coerceAtLeast(0) / 3_600_000.0
                s.packageName to (1 + ln(1 + minutes)) / (1 + hoursAgo / 4)
            }
    }
}
