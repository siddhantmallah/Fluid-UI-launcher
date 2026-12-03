package app.kite.launcher.backup

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import androidx.datastore.preferences.core.Preferences
import java.io.File
import org.json.JSONObject

/** One widget from another app: enough to put it back after its id was lost (reinstall, new phone). */
data class WidgetEntry(
    /** The id it has in the home layout: a real appWidgetId, or a negative placeholder while it waits to come back. */
    val id: Int,
    /** Provider, as ComponentName.flattenToString(). */
    val provider: String,
    /** Profile serial the provider lives in (already matched to this phone once a backup is opened). */
    val serial: Long,
    val label: String,
    val minW: Int = 0,
    val minH: Int = 0,
    val maxW: Int = 0,
    val maxH: Int = 0,
) {
    val component: ComponentName? get() = ComponentName.unflattenFromString(provider)

    fun options(): Bundle? {
        if (minW <= 0 && minH <= 0) return null
        return Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, minW)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, minH)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, maxW.coerceAtLeast(minW))
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, maxH.coerceAtLeast(minH))
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("provider", provider)
        .put("serial", serial)
        .put("label", label)
        .put("minW", minW)
        .put("minH", minH)
        .put("maxW", maxW)
        .put("maxH", maxH)

    companion object {
        fun fromJson(o: JSONObject): WidgetEntry? = runCatching {
            WidgetEntry(
                id = o.getInt("id"),
                provider = o.getString("provider"),
                serial = o.optLong("serial", 0L),
                label = o.optString("label").ifBlank { "widget" }.take(80),
                minW = o.optInt("minW").coerceIn(0, 4000),
                minH = o.optInt("minH").coerceIn(0, 4000),
                maxW = o.optInt("maxW").coerceIn(0, 4000),
                maxH = o.optInt("maxH").coerceIn(0, 4000),
            )
        }.getOrNull()?.takeIf { it.component != null }
    }
}

/** What a backup holds, for the "Restore this backup?" question. */
data class BackupSummary(
    val created: Long,
    val device: String,
    val appVersion: String,
    val settings: Int,
    val pages: Int,
    val homeItems: Int,
    val widgets: Int,
    val customIcons: Int,
    val wallpaper: Boolean,
    val hiddenApps: Int,
    /** True when the backup came from a different version of Fluid AI (its settings are migrated on restore). */
    val otherVersion: Boolean,
)

/** A restore problem, worded for people. */
class BackupException(message: String) : Exception(message)

/** A backup file that passed every check and is ready to restore. Nothing on the phone has changed yet. */
class BackupFile internal constructor(
    internal val zipFile: File,
    val summary: BackupSummary,
    internal val stores: Map<String, Preferences>,
    internal val sharedPrefs: Map<String, ByteArray>,
    /** Widgets from other apps, with profile serials already matched to this phone. */
    val widgets: List<WidgetEntry>,
    /** Paths under the launcher's files folder (wallpaper, custom icons). */
    internal val files: List<String>,
    internal val serialMap: Map<Long, Long>,
    internal val includesFiles: Boolean,
)
