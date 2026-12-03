package app.kite.launcher.data

import android.content.pm.ShortcutInfo
import app.kite.launcher.KiteApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first

/**
 * Adds things to the home screen from anywhere — including when Kite's home activity isn't running
 * (e.g. Chrome's "Add to Home screen").
 */
object HomeEditor {
    /** For edits started from UI that may close before they finish (a sheet, the placement overlay). */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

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

    // ---- widget stacks ------------------------------------------------------------------------------

    /** Adds [child] to the widget or stack [targetId] (making it a stack) and shows it on top. */
    suspend fun addToStack(app: KiteApp, targetId: Long, child: StackChild): Boolean {
        var done = false
        app.prefs.updateHome { layout ->
            val target = layout.items.firstOrNull { it.id == targetId } ?: return@updateHome layout
            val children = target.asStackChildren
            if (children.isEmpty()) return@updateHome layout
            done = true
            layout.setStack(targetId, children + child, children.size)
        }
        if (!done && child.type == ItemType.Widget) app.widgets.delete(child.widgetId)
        return done
    }

    /** Remembers which widget a stack shows. */
    suspend fun setStackIndex(app: KiteApp, id: Long, index: Int) {
        app.prefs.updateHome { layout ->
            val item = layout.items.firstOrNull { it.id == id && it.type == ItemType.Stack } ?: return@updateHome layout
            if (item.stackIndex == index) layout else layout.update(id) { it.copy(ref = stackRef(index, it.stackChildren)) }
        }
    }

    /** New order (and members) for a stack; app widgets dropped from it are deleted. */
    suspend fun editStack(app: KiteApp, id: Long, children: List<StackChild>, index: Int) {
        var gone = emptyList<Int>()
        app.prefs.updateHome { layout ->
            val item = layout.items.firstOrNull { it.id == id && it.type == ItemType.Stack } ?: return@updateHome layout
            gone = item.widgetIds - children.filter { it.type == ItemType.Widget }.map { it.widgetId }.toSet()
            if (children.isEmpty()) layout.remove(id) else layout.setStack(id, children, index)
        }
        gone.forEach(app.widgets::delete)
    }

    /** Takes the child at [index] out of a stack and deletes it (a stack left with one widget becomes that widget). */
    suspend fun removeFromStack(app: KiteApp, id: Long, index: Int) {
        val item = app.prefs.homeLayout().items.firstOrNull { it.id == id && it.type == ItemType.Stack } ?: return
        val children = item.stackChildren.toMutableList()
        if (index !in children.indices) return
        children.removeAt(index)
        editStack(app, id, children, index.coerceAtMost(children.size - 1))
    }

    /** Splits a stack: the shown widget stays put, the others go to the nearest free spots of the same size. */
    suspend fun unstack(app: KiteApp, id: Long) {
        val s = app.prefs.settings.first()
        val cols = s.homeColumns
        val rows = s.homeRows
        app.prefs.updateHome { layout ->
            val item = layout.items.firstOrNull { it.id == id && it.type == ItemType.Stack } ?: return@updateHome layout
            val children = item.stackChildren
            val shown = children.getOrNull(item.stackIndex) ?: return@updateHome layout
            var l = layout.update(id) { it.copy(type = shown.type, ref = shown.ref) }
            for (child in children.filterIndexed { i, _ -> i != item.stackIndex }) {
                val near = l.nearestSpot(item.w, item.h, cols, rows, item.x, item.y, page = item.page)
                val spot = near?.let { Spot(item.page, it.first, it.second) } ?: l.firstSpotAnyPage(item.w, item.h, cols, rows)
                    ?: Spot(l.pageCount, 0, 0)
                l = l.add(child.type, child.ref, spot.x, spot.y, item.w, item.h, spot.page)
            }
            l
        }
    }
}
