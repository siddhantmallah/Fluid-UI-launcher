package app.kite.launcher.data

enum class ItemType { App, Widget, Clock, Glance, Folder, Shortcut, Today, Health, Pet, Stack }

/** Widgets: app widgets, Fluid AI's own ones, and stacks of them — the things that can share a footprint. */
val ItemType.isWidgetLike: Boolean
    get() = this == ItemType.Widget || this == ItemType.Stack || this in BUILTIN_WIDGETS

val BUILTIN_WIDGETS = listOf(ItemType.Today, ItemType.Glance, ItemType.Clock, ItemType.Health, ItemType.Pet)

/** One widget inside a stack: an app widget (by id) or one of Fluid AI's own. */
data class StackChild(val type: ItemType, val widgetId: Int = -1) {
    fun encode(): String = if (type == ItemType.Widget) "W$widgetId" else type.name

    /** The item this child becomes when it leaves the stack. */
    val ref: String get() = if (type == ItemType.Widget) widgetId.toString() else ""

    companion object {
        fun decode(s: String): StackChild? = when {
            s.startsWith("W") -> s.drop(1).toIntOrNull()?.let { StackChild(ItemType.Widget, it) }
            else -> ItemType.entries.firstOrNull { it.name == s && it in BUILTIN_WIDGETS }?.let { StackChild(it) }
        }
    }
}

/** Stack: ref = shown index, child1, child2, … */
fun stackRef(index: Int, children: List<StackChild>): String =
    (listOf(index.coerceIn(0, (children.size - 1).coerceAtLeast(0)).toString()) + children.map { it.encode() }).joinToString(REF_SEP.toString())

/** Separates parts inside [HomeItem.ref] for folders and shortcuts (never appears in names, keys or ids). */
const val REF_SEP = '\u001F'

/**
 * A name typed by a person (folder, drawer group), made safe to store: the layout is saved as lines of
 * tab-separated fields, so a tab or line break pasted into a name used to split a folder into broken items.
 * Every control character (tabs, line breaks, the separators below) becomes a plain space.
 */
fun storableName(name: String): String =
    buildString(name.length) { name.forEach { append(if (it.isISOControl()) ' ' else it) } }.trim()

fun folderRef(name: String, keys: List<String>): String = (listOf(storableName(name)) + keys).joinToString(REF_SEP.toString())

/** A folder can live in a dock slot too: the slot then holds this marker + the folder's name and apps. */
const val DOCK_FOLDER = '\u0002'
fun dockFolderKey(name: String, keys: List<String>): String = DOCK_FOLDER + folderRef(name, keys)
fun isDockFolder(key: String?): Boolean = key?.firstOrNull() == DOCK_FOLDER
fun dockFolderName(key: String): String = key.drop(1).substringBefore(REF_SEP).ifBlank { "Folder" }
fun dockFolderKeys(key: String): List<String> = key.drop(1).split(REF_SEP).drop(1).filter { it.isNotEmpty() }

fun shortcutRef(packageName: String, id: String, userSerial: Long, label: String): String =
    listOf(packageName, id, userSerial.toString(), storableName(label)).joinToString(REF_SEP.toString())

/** Something placed on a home page, at cell (x, y) spanning w × h cells. */
data class HomeItem(
    val id: Long,
    val type: ItemType,
    val ref: String, // app key for apps, appWidgetId for widgets
    val x: Int,
    val y: Int,
    val w: Int,
    val h: Int,
    val page: Int = 0,
) {
    val widgetId: Int get() = ref.toIntOrNull() ?: -1

    // Folder: ref = name, key1, key2, …
    val folderName: String get() = ref.substringBefore(REF_SEP).ifBlank { "Folder" }
    val folderKeys: List<String> get() = ref.split(REF_SEP).drop(1).filter { it.isNotEmpty() }

    // Shortcut: ref = package, shortcut id, user serial, label
    private val shortcutParts: List<String> get() = ref.split(REF_SEP)
    val shortcutPackage: String get() = shortcutParts.getOrElse(0) { "" }
    val shortcutId: String get() = shortcutParts.getOrElse(1) { "" }
    val shortcutUserSerial: Long get() = shortcutParts.getOrNull(2)?.toLongOrNull() ?: 0L
    val shortcutLabel: String get() = shortcutParts.getOrElse(3) { "" }

    // Stack: ref = shown index, children…
    val stackChildren: List<StackChild> get() = if (type == ItemType.Stack) ref.split(REF_SEP).drop(1).mapNotNull(StackChild::decode) else emptyList()
    val stackIndex: Int get() = (ref.substringBefore(REF_SEP).toIntOrNull() ?: 0).coerceIn(0, (stackChildren.size - 1).coerceAtLeast(0))

    /** This item as stack children: a stack's own, or the widget itself (empty for apps, folders…). */
    val asStackChildren: List<StackChild>
        get() = when {
            type == ItemType.Stack -> stackChildren
            type == ItemType.Widget -> listOf(StackChild(ItemType.Widget, widgetId))
            type in BUILTIN_WIDGETS -> listOf(StackChild(type))
            else -> emptyList()
        }

    /** App widget ids this item holds (a widget's own, every one in a stack). */
    val widgetIds: List<Int> get() = asStackChildren.filter { it.type == ItemType.Widget }.map { it.widgetId }

    fun overlaps(ox: Int, oy: Int, ow: Int, oh: Int) = x < ox + ow && ox < x + w && y < oy + oh && oy < y + h
}

/** A spot on a page. */
data class Spot(val page: Int, val x: Int, val y: Int)

/** The home screen: items across pages, plus dock slots (null = empty, filled by suggestions). */
data class HomeLayout(
    val items: List<HomeItem> = emptyList(),
    val dock: List<String?> = emptyList(),
) {
    /** Pages in use (always at least one). */
    val pageCount: Int get() = (items.maxOfOrNull { it.page } ?: 0) + 1

    fun fits(x: Int, y: Int, w: Int, h: Int, cols: Int, rows: Int, except: Long? = null, page: Int = 0): Boolean {
        if (x < 0 || y < 0 || w < 1 || h < 1 || x + w > cols || y + h > rows) return false
        return items.none { it.page == page && it.id != except && it.overlaps(x, y, w, h) }
    }

    /** The free spot on [page] nearest to (prefX, prefY). */
    fun nearestSpot(w: Int, h: Int, cols: Int, rows: Int, prefX: Int, prefY: Int, except: Long? = null, page: Int = 0): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bestDistance = Int.MAX_VALUE
        for (y in 0..rows - h) for (x in 0..cols - w) {
            if (!fits(x, y, w, h, cols, rows, except, page)) continue
            val d = (x - prefX) * (x - prefX) + (y - prefY) * (y - prefY)
            if (d < bestDistance) {
                bestDistance = d
                best = x to y
            }
        }
        return best
    }

    /** First free spot on one page, reading top-left to bottom-right. */
    fun firstSpot(w: Int, h: Int, cols: Int, rows: Int, page: Int = 0): Pair<Int, Int>? {
        for (y in 0..rows - h) for (x in 0..cols - w) if (fits(x, y, w, h, cols, rows, page = page)) return x to y
        return null
    }

    /** First free spot on any page — or the top of a brand-new page after the last one, like Pixel. */
    fun firstSpotAnyPage(w: Int, h: Int, cols: Int, rows: Int): Spot? {
        for (page in 0..pageCount) {
            firstSpot(w, h, cols, rows, page)?.let { return Spot(page, it.first, it.second) }
        }
        return null
    }

    /** First free single cell, filling from the bottom row upwards (nearest the dock). */
    fun bottomSpot(cols: Int, rows: Int, page: Int = 0): Pair<Int, Int>? {
        for (y in rows - 1 downTo 0) for (x in 0 until cols) if (fits(x, y, 1, 1, cols, rows, page = page)) return x to y
        return null
    }

    fun add(type: ItemType, ref: String, x: Int, y: Int, w: Int, h: Int, page: Int = 0): HomeLayout {
        val id = (items.maxOfOrNull { it.id } ?: 0L) + 1
        return copy(items = items + HomeItem(id, type, ref, x, y, w, h, page))
    }

    fun add(type: ItemType, ref: String, spot: Spot, w: Int = 1, h: Int = 1) = add(type, ref, spot.x, spot.y, w, h, spot.page)

    fun update(id: Long, transform: (HomeItem) -> HomeItem) = copy(items = items.map { if (it.id == id) transform(it) else it })

    /**
     * Edits the layout as it looks on screen. The items in [hidden] aren't drawn right now (an app in a locked
     * Secure Folder, a paused work profile, an archived app), so they mustn't hold a cell that looks empty: [edit]
     * doesn't see them, and afterwards each goes back where it was, or to the nearest free spot if that's taken.
     */
    fun editVisible(hidden: Set<Long>, cols: Int, rows: Int, edit: (HomeLayout) -> HomeLayout): HomeLayout {
        val aside = items.filter { it.id in hidden }
        if (aside.isEmpty()) return edit(this)
        val shown = copy(items = items - aside.toSet())
        val edited = edit(shown)
        if (edited == shown) return this
        var out = edited
        for (item in aside) {
            val id = if (out.items.any { it.id == item.id }) maxOf(out.items.maxOf { it.id }, aside.maxOf { it.id }) + 1 else item.id
            val spot = if (out.fits(item.x, item.y, item.w, item.h, cols, rows, page = item.page)) Spot(item.page, item.x, item.y)
            else out.nearestSpot(item.w, item.h, cols, rows, item.x, item.y, page = item.page)?.let { Spot(item.page, it.first, it.second) }
                ?: out.firstSpotAnyPage(item.w, item.h, cols, rows) ?: Spot(out.pageCount, 0, 0)
            out = out.copy(items = out.items + item.copy(id = id, x = spot.x, y = spot.y, page = spot.page))
        }
        return out
    }

    fun remove(id: Long) = copy(items = items.filterNot { it.id == id })

    /** Every app widget id in use, including the ones inside stacks. */
    fun widgetIds(): Set<Int> = items.flatMap { it.widgetIds }.toSet()

    /** Turns [id] into a stack (if it isn't one) holding [children] in that order, showing [index]. One child left → just that widget. */
    fun setStack(id: Long, children: List<StackChild>, index: Int): HomeLayout = update(id) { item ->
        when (children.size) {
            0 -> item
            1 -> item.copy(type = children[0].type, ref = children[0].ref)
            else -> item.copy(type = ItemType.Stack, ref = stackRef(index, children))
        }
    }

    /** Stacks [sourceId] onto [targetId]: the source's widgets join the target's and show on top; the source goes. */
    fun stackOnto(targetId: Long, sourceId: Long): HomeLayout {
        val target = items.firstOrNull { it.id == targetId } ?: return this
        val source = items.firstOrNull { it.id == sourceId } ?: return this
        if (target.asStackChildren.isEmpty() || source.asStackChildren.isEmpty()) return this
        val children = target.asStackChildren + source.asStackChildren
        return remove(sourceId).setStack(targetId, children, target.asStackChildren.size + source.stackIndex)
    }

    /** Drops empty pages in between, so pages stay 0, 1, 2… */
    fun compactPages(): HomeLayout {
        val used = items.map { it.page }.distinct().sorted()
        if (used.isEmpty() || used == used.indices.toList()) return this
        val map = used.withIndex().associate { (i, p) -> p to i }
        return copy(items = items.map { it.copy(page = map[it.page] ?: 0) })
    }

    /** Every app key the home screen refers to: apps, apps in folders, the dock and folders in the dock. */
    fun appKeys(): Set<String> = buildSet {
        items.forEach { if (it.type == ItemType.App) add(it.ref) else if (it.type == ItemType.Folder) addAll(it.folderKeys) }
        dock.forEach { k -> if (k.isNullOrEmpty()) return@forEach; if (isDockFolder(k)) addAll(dockFolderKeys(k)) else add(k) }
    }

    /**
     * The home screen without the apps in [gone] (uninstalled ones): their icons go, folders lose them (a folder
     * left with one app becomes that app, an empty one goes), and their dock slots empty out.
     */
    fun withoutApps(gone: Set<String>): HomeLayout {
        if (gone.isEmpty()) return this
        val kept = items.mapNotNull { item ->
            when (item.type) {
                ItemType.App -> item.takeIf { it.ref !in gone }
                ItemType.Folder -> {
                    val keys = item.folderKeys
                    val left = keys.filter { it !in gone }
                    when {
                        left.size == keys.size -> item
                        left.isEmpty() -> null
                        left.size == 1 -> item.copy(type = ItemType.App, ref = left.single())
                        else -> item.copy(ref = folderRef(item.folderName, left))
                    }
                }
                else -> item
            }
        }
        val slots = dock.map { k ->
            when {
                k.isNullOrEmpty() -> k
                isDockFolder(k) -> {
                    val keys = dockFolderKeys(k)
                    val left = keys.filter { it !in gone }
                    when {
                        left.size == keys.size -> k
                        left.isEmpty() -> null
                        left.size == 1 -> left.single()
                        else -> dockFolderKey(dockFolderName(k), left)
                    }
                }
                k in gone -> null
                else -> k
            }
        }
        return copy(items = kept, dock = slots)
    }

    /**
     * The home screen fitted to a [cols] × [rows] grid, after the grid got smaller. Items that still fit stay
     * exactly where they are; the rest (now off the edge, or too big) shrink to the grid and move to the nearest
     * free spot on their page, else onto a new page. Dock apps beyond the last column fill empty dock slots, then
     * go to the home screen. Nothing is lost, and a grid that already fits is returned unchanged.
     */
    fun reflow(cols: Int, rows: Int): HomeLayout {
        if (cols < 1 || rows < 1) return this
        val overflowDock = dock.drop(cols).filterNot { it.isNullOrEmpty() }
        val itemsFit = items.all { it.x >= 0 && it.y >= 0 && it.x + it.w <= cols && it.y + it.h <= rows }
        if (itemsFit && overflowDock.isEmpty()) return this

        // Dock: the overflow fills empty visible slots first.
        val visible = dockSlots(cols).toMutableList()
        val homeless = ArrayDeque(overflowDock.filterNotNull())
        for (i in visible.indices) if (visible[i] == null && homeless.isNotEmpty()) visible[i] = homeless.removeFirst()

        // Items: keep the ones that still fit, in reading order; re-place the rest.
        var out = HomeLayout(dock = visible)
        val moved = mutableListOf<HomeItem>()
        for (item in items.sortedWith(compareBy({ it.page }, { it.y }, { it.x }))) {
            val w = item.w.coerceIn(1, cols)
            val h = item.h.coerceIn(1, rows)
            if (w == item.w && h == item.h && out.fits(item.x, item.y, w, h, cols, rows, page = item.page)) {
                out = out.copy(items = out.items + item)
            } else {
                moved += item.copy(w = w, h = h)
            }
        }
        for (item in moved) {
            val near = out.nearestSpot(item.w, item.h, cols, rows, item.x.coerceAtMost(cols - item.w), item.y.coerceAtMost(rows - item.h), page = item.page)
            val spot = near?.let { Spot(item.page, it.first, it.second) } ?: out.firstSpotAnyPage(item.w, item.h, cols, rows)
                ?: Spot(out.pageCount, 0, 0)
            out = out.copy(items = out.items + item.copy(x = spot.x, y = spot.y, page = spot.page))
        }
        // Dock apps (or dock folders) with no slot left land on the home screen.
        for (key in homeless) {
            val spot = out.firstSpotAnyPage(1, 1, cols, rows) ?: Spot(out.pageCount, 0, 0)
            out = if (isDockFolder(key)) out.add(ItemType.Folder, key.drop(1), spot) else out.add(ItemType.App, key, spot)
        }
        return out.compactPages()
    }

    fun dockSlots(count: Int): List<String?> = List(count) { dock.getOrNull(it)?.takeIf { k -> k.isNotEmpty() } }

    fun withDock(count: Int, slot: Int, key: String?): HomeLayout {
        val slots = dockSlots(maxOf(count, slot + 1)).toMutableList()
        slots[slot] = key
        return copy(dock = slots)
    }

    fun encodeItems(): String = items.joinToString("\n") {
        "${it.id}\t${it.type.name}\t${it.ref}\t${it.x}\t${it.y}\t${it.w}\t${it.h}\t${it.page}"
    }

    fun encodeDock(): String = dock.joinToString("\n") { it.orEmpty() }

    companion object {
        fun decode(items: String?, dock: String?): HomeLayout {
            val parsed = items.orEmpty().split('\n').mapNotNull { line ->
                val p = line.split('\t')
                if (p.size != 7 && p.size != 8) return@mapNotNull null
                val type = ItemType.entries.firstOrNull { it.name == p[1] } ?: return@mapNotNull null
                HomeItem(
                    id = p[0].toLongOrNull() ?: return@mapNotNull null,
                    type = type,
                    ref = p[2],
                    x = p[3].toIntOrNull() ?: 0,
                    y = p[4].toIntOrNull() ?: 0,
                    w = p[5].toIntOrNull() ?: 1,
                    h = p[6].toIntOrNull() ?: 1,
                    page = p.getOrNull(7)?.toIntOrNull() ?: 0,
                )
            }
            val slots = if (dock == null) emptyList() else dock.split('\n').map { it.ifEmpty { null } }
            return HomeLayout(parsed, slots)
        }
    }
}
