package app.kite.launcher.search

import android.content.pm.ShortcutInfo
import app.kite.launcher.AppItem
import app.kite.launcher.data.LaunchStat
import app.kite.launcher.system.Torch

data class SearchResults(
    val apps: List<AppItem> = emptyList(),
    val shortcuts: List<ShortcutInfo> = emptyList(),
    val calculation: Calculation? = null,
    val actions: List<QuickAction> = emptyList(),
    val settings: List<SettingShortcut> = emptyList(),
) {
    val isEmpty: Boolean
        get() = apps.isEmpty() && shortcuts.isEmpty() && calculation == null && actions.isEmpty() && settings.isEmpty()
}

/** Everything local (and instant) that search can find. Contacts are looked up separately, off the main thread. */
object SearchProvider {
    fun search(
        query: String,
        apps: List<AppItem>,
        shortcuts: List<ShortcutInfo>,
        usage: Map<String, LaunchStat>,
        torch: Torch,
    ): SearchResults {
        val q = query.trim()
        if (q.isEmpty()) return SearchResults()
        return SearchResults(
            apps = Matcher.rank(apps, q, label = { it.label }, boost = { usage[it.key]?.count ?: 0 }),
            shortcuts = if (q.length >= 2) Matcher.rank(shortcuts, q, label = { it.shortLabel?.toString().orEmpty() }).take(4) else emptyList(),
            calculation = Calculator.evaluate(q),
            actions = QuickActions.forQuery(q, torch),
            settings = SettingsShortcuts.search(q),
        )
    }
}
