package app.kite.launcher.data

import android.content.pm.ShortcutInfo
import app.kite.launcher.KiteApp
import kotlinx.coroutines.flow.first

/**
 * Adds things to the home screen from anywhere — including when Kite's home activity isn't running
 * (e.g. Chrome's "Add to Home screen").
 */
object HomeEditor {
    /** Places an item at the first free spot, shrinking widgets if needed. Returns false when there's no room. */
    suspend fun add(app: KiteApp, type: ItemType, ref: String, w: Int = 1, h: Int = 1): Boolean {
        val s = app.prefs.settings.first()
        val cols = s.homeColumns
        val rows = s.homeRows
        var placed = false
        app.prefs.updateHome { layout ->
            val sizes = generateSequence(w.coerceIn(1, cols) to h.coerceIn(1, rows)) { (cw, ch) ->
                when {
                    cw == 1 && ch == 1 -> null
                    ch >= cw && ch > 1 -> cw to ch - 1
                    else -> cw - 1 to ch
                }
            }
            // Try the existing pages (shrinking at most to half the size); otherwise start a new page at full size.
            val minArea = (w.coerceIn(1, cols) * h.coerceIn(1, rows) + 1) / 2
            for ((cw, ch) in sizes.filter { (cw, ch) -> cw * ch >= minArea }) {
                for (page in 0 until layout.pageCount) {
                    val spot = layout.firstSpot(cw, ch, cols, rows, page) ?: continue
                    placed = true
                    return@updateHome layout.add(type, ref, spot.first, spot.second, cw, ch, page)
                }
            }
            placed = true
            layout.add(type, ref, 0, 0, w.coerceIn(1, cols), h.coerceIn(1, rows), layout.pageCount)
        }
        return placed
    }

    /** Adds an app icon unless it's already on the home screen (on its own or in a folder). */
    suspend fun addApp(app: KiteApp, key: String): Boolean {
        val layout = app.prefs.userData.first().layout
        val already = layout.items.any { (it.type == ItemType.App && it.ref == key) || (it.type == ItemType.Folder && key in it.folderKeys) } ||
            key in layout.dock
        if (already) return true
        return add(app, ItemType.App, key)
    }

    /** Pins the shortcut with the system (so the app can't silently remove it) and places it. */
    suspend fun addShortcut(app: KiteApp, shortcut: ShortcutInfo, alreadyPinned: Boolean = false): Boolean {
        if (!alreadyPinned) app.apps.pinShortcut(shortcut)
        val ref = shortcutRef(
            shortcut.`package`,
            shortcut.id,
            app.apps.serialOf(shortcut.userHandle),
            shortcut.shortLabel?.toString() ?: shortcut.longLabel?.toString().orEmpty(),
        )
        return add(app, ItemType.Shortcut, ref)
    }
}
