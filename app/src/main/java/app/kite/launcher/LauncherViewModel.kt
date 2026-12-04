package app.kite.launcher

import app.kite.launcher.data.dockFolderKeys
import app.kite.launcher.data.dockFolderName
import app.kite.launcher.data.isDockFolder
import app.kite.launcher.data.dockFolderKey
import android.app.Application
import app.kite.launcher.system.AppLock
import android.os.Process
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.kite.launcher.data.AppEntry
import app.kite.launcher.data.HomeItem
import app.kite.launcher.data.HomeLayout
import app.kite.launcher.data.Spot
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.LaunchStat
import app.kite.launcher.data.Settings
import app.kite.launcher.data.UserData
import app.kite.launcher.system.Usage
import app.kite.launcher.ui.home.DragPayload
import app.kite.launcher.ui.home.DropTarget
import app.kite.launcher.ui.home.DropPlan
import app.kite.launcher.ui.home.isApp
import app.kite.launcher.data.HomeEditor
import app.kite.launcher.ai.KiteAI
import app.kite.launcher.data.DrawerGroupData
import app.kite.launcher.data.ProfileKind
import app.kite.launcher.data.folderRef
import app.kite.launcher.data.isWidgetLike
import android.content.pm.ShortcutInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator

/** An app as the user sees it: with their custom name, hidden and locked flags applied. */
data class AppItem(val entry: AppEntry, val label: String, val hidden: Boolean, val locked: Boolean = false, val mindful: Boolean = false) {
    val key: String get() = entry.key
    val lockKey: String get() = AppLock.keyFor(entry)
}

/** A home-grid item with its app resolved (null for widgets and built-ins). */
data class PlacedItem(val item: HomeItem, val app: AppItem?, val folderApps: List<AppItem> = emptyList())

data class DockSlot(val app: AppItem?, val suggested: Boolean, val folderName: String? = null, val folderApps: List<AppItem> = emptyList())

class LauncherViewModel(application: Application) : AndroidViewModel(application) {
    private val kite = application as KiteApp
    val repo = kite.apps
    val prefs = kite.prefs
    val widgets = kite.widgets

    val settings: StateFlow<Settings> = prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val userData: StateFlow<UserData> = prefs.userData.stateIn(viewModelScope, SharingStarted.Eagerly, UserData())
    val profiles = repo.profiles

    val apps: StateFlow<List<AppItem>> = combine(repo.apps, userData) { list, data ->
        val collator = Collator.getInstance()
        list.map { AppItem(it, data.renamed[it.key] ?: it.label, it.key in data.hidden, AppLock.keyFor(it) in data.locked, it.key in data.mindful) }
            .sortedWith(compareBy(collator) { it.label })
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val visibleApps: StateFlow<List<AppItem>> = apps.map { list -> list.filterNot { it.hidden } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val workspace: StateFlow<List<PlacedItem>> = combine(apps, userData) { list, data ->
        val byKey = list.associateBy { it.key }
        data.layout.items.mapNotNull { item ->
            when (item.type) {
                ItemType.App -> byKey[item.ref]?.let { PlacedItem(item, it) }
                ItemType.Folder -> PlacedItem(item, null, item.folderKeys.mapNotNull { byKey[it] })
                else -> PlacedItem(item, null)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Package → score from Android usage stats (only when Usage access is granted). */
    private val usageScores = MutableStateFlow<Map<String, Double>>(emptyMap())
    private val fallbackPackages = MutableStateFlow<List<String>>(emptyList())

    /** Dock: pinned apps, with empty slots filled by suggestions — like the Pixel launcher. */
    val dock: StateFlow<List<DockSlot>> = combine(apps, userData, settings, usageScores, fallbackPackages) { list, data, s, usage, fallback ->
        val byKey = list.associateBy { it.key }
        val raw = data.layout.dockSlots(s.homeColumns)
        val pinned = raw.map { key -> if (isDockFolder(key)) null else key?.let(byKey::get) }
        val inDockFolders = raw.filter { isDockFolder(it) }.flatMap { dockFolderKeys(it!!) }
        // Like Pixel, never suggest an app you can already see on the home screen.
        val onHome = data.layout.items.flatMap { if (it.type == ItemType.App) listOf(it.ref) else if (it.type == ItemType.Folder) it.folderKeys else emptyList() }
        val exclude = pinned.mapNotNull { it?.key }.toSet() + inDockFolders + onHome + data.blockedSuggestions
        val pool = list.filter { !it.hidden && it.key !in exclude && it.entry.packageName != application.packageName }
        val suggestions = if (s.dockSuggestions) rank(pool, data.stats, usage, fallback).iterator() else emptyList<AppItem>().iterator()
        pinned.mapIndexed { index, app ->
            val key = raw[index]
            when {
                isDockFolder(key) -> DockSlot(null, suggested = false, folderName = dockFolderName(key!!), folderApps = dockFolderKeys(key).mapNotNull(byKey::get))
                app != null -> DockSlot(app, suggested = false)
                suggestions.hasNext() -> DockSlot(suggestions.next(), suggested = true)
                else -> DockSlot(null, suggested = false)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** "Frequently used" in search. */
    val suggestions: StateFlow<List<AppItem>> = combine(visibleApps, userData, usageScores) { list, data, usage ->
        rank(list.filter { it.entry.packageName != application.packageName }, data.stats, usage, emptyList()).take(12)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** App-drawer groups: the ones you made, then ones Kite generates from app categories. */
    val drawerGroups: StateFlow<List<DrawerGroup>> = combine(visibleApps, userData, settings) { list, data, s ->
        val byKey = list.associateBy { it.key }
        val mine = data.drawerGroups.map { g -> DrawerGroup(g.id, g.name, g.keys.mapNotNull(byKey::get), generated = false) }
            .filter { it.apps.isNotEmpty() }
        val generated = if (s.autoGroups) AppGroups.generate(list).filter { gen -> mine.none { it.name.equals(gen.name, ignoreCase = true) } } else emptyList()
        mine + generated
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _homeEvents = MutableSharedFlow<Boolean>(extraBufferCapacity = 4)
    /** Emits when Home is pressed (true = animate, false = snap). */
    val homeEvents: SharedFlow<Boolean> = _homeEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            fallbackPackages.value = withContext(Dispatchers.IO) { repo.defaultFavoritePackages() } + "com.android.vending"
            seedHomeIfNeeded()
            centreClocksOnce()
            val layout = prefs.userData.first().layout
            // Widgets saved in other context homes stay bound too.
            widgets.cleanup(layout.widgetIds() + prefs.contextWidgetIds())
        }
        // Context homes: swap to the Morning / Work / Evening / Weekend layout when the context changes.
        viewModelScope.launch {
            settings.map { it.contextHomes to it }.distinctUntilChanged().collectLatest { (on, s) ->
                if (!on) return@collectLatest
                while (true) {
                    val atHome = withContext(Dispatchers.IO) { app.kite.launcher.system.ContextHomes.isAtHome(getApplication(), s) }
                    val name = app.kite.launcher.system.ContextHomes.current(s, java.util.Calendar.getInstance(), atHome)
                    val current = prefs.userData.first().contextName
                    if (name != current && prefs.switchContext(current, name)) toast("Switched to your $name home")
                    kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L + 500)
                }
            }
        }
        refreshUsage()
        watchNewInstalls()
        // Fluid AI follows its setting; status is re-checked whenever it changes.
        viewModelScope.launch {
            settings.map { it.aiEnabled }.distinctUntilChanged().collect { KiteAI.enabled = it }
        }
        // Work hours: pause work apps when the workday ends and resume them when it starts. Only acts when
        // the phase changes over, so pausing or resuming by hand in between sticks.
        viewModelScope.launch {
            while (true) {
                val s = settings.value
                if (s.workHours && s.workAutoPause) {
                    val phase = if (app.kite.launcher.system.WorkHours.isNow(s)) "in" else "out"
                    if (phase != prefs.workPhase()) {
                        val work = repo.profiles.value.filter { it.kind == ProfileKind.Work }
                        work.forEach { p -> if (p.quiet != (phase == "out")) repo.setQuietMode(p.user, phase == "out") }
                        prefs.put(app.kite.launcher.data.Keys.workPhase, phase)
                    }
                }
                kotlinx.coroutines.delay(30_000)
            }
        }
    }

    /** 1.3: the clock is centred now; widen (or at least centre) clocks placed against the left edge before. */
    private suspend fun centreClocksOnce() {
        val key = androidx.datastore.preferences.core.booleanPreferencesKey("clock_centred_v1")
        if (prefs.flag(key)) return
        val s = prefs.settings.first()
        val c = s.homeColumns
        prefs.updateHome { layout ->
            layout.items.filter { it.type == ItemType.Clock && it.w < c }.fold(layout) { acc, item ->
                val mid = (c - item.w) / 2
                when {
                    acc.fits(0, item.y, c, item.h, c, s.homeRows, except = item.id, page = item.page) -> acc.update(item.id) { it.copy(x = 0, w = c) }
                    item.x != mid && acc.fits(mid, item.y, item.w, item.h, c, s.homeRows, except = item.id, page = item.page) -> acc.update(item.id) { it.copy(x = mid) }
                    else -> acc
                }
            }
        }
        prefs.put(key, true)
    }

    private suspend fun seedHomeIfNeeded() {
        val data = prefs.userData.first()
        if (data.homeSeeded) return
        val list = repo.apps.first { it.isNotEmpty() }
        // A fresh home gets the grid that suits this screen (phone, wide phone, foldable or tablet), unless one was picked.
        val grid = app.kite.launcher.ui.adaptive.DeviceGrid.defaults(getApplication())
        if (prefs.value(app.kite.launcher.data.Keys.homeColumns) == null) prefs.put(app.kite.launcher.data.Keys.homeColumns, grid.columns)
        if (prefs.value(app.kite.launcher.data.Keys.homeRows) == null) prefs.put(app.kite.launcher.data.Keys.homeRows, grid.rows)
        if (prefs.value(app.kite.launcher.data.Keys.drawerColumns) == null) prefs.put(app.kite.launcher.data.Keys.drawerColumns, grid.drawerColumns)
        val s = prefs.settings.first()
        val me = Process.myUserHandle()
        val defaults = fallbackPackages.value.mapNotNull { pkg -> list.firstOrNull { it.packageName == pkg && it.user == me }?.key }
        // Pixel-like first run: At a Glance on top, a big clock, phone + messages in the dock
        // (the other dock slots fill with suggestions), browser & camera just above the dock.
        var layout = HomeLayout(dock = defaults.take(2))
            .add(ItemType.Glance, "", 0, 0, s.homeColumns, 1)
            .add(ItemType.Clock, "", 0, 1, s.homeColumns, 2)
        val rest = (defaults.drop(2).take(2) + data.legacyFavorites).distinct().filter { it !in layout.dock }
        for (key in rest) {
            val spot = layout.bottomSpot(s.homeColumns, s.homeRows) ?: break
            layout = layout.add(ItemType.App, key, spot.first, spot.second, 1, 1)
        }
        prefs.setHome(layout)
    }

    fun onHome(animate: Boolean) {
        _homeEvents.tryEmit(animate)
    }

    fun refreshApps() = repo.refresh()

    fun refreshUsage() = viewModelScope.launch {
        usageScores.value = withContext(Dispatchers.IO) { Usage.scores(getApplication()) }
    }

    fun recordLaunch(app: AppItem) = viewModelScope.launch { prefs.recordLaunch(app.key) }

    // ---- home editing --------------------------------------------------------------------------

    private val cols get() = settings.value.homeColumns
    private val rows get() = settings.value.homeRows

    private fun toast(message: String) = Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()

    fun addAppToHome(app: AppItem) = viewModelScope.launch {
        var placed = false
        prefs.updateHome { layout ->
            val spot = layout.firstSpotAnyPage(1, 1, cols, rows) ?: return@updateHome layout
            placed = true
            layout.add(ItemType.App, app.key, spot)
        }
        toast(if (placed) "Added ${app.label} to home screen" else "No room on the home screen")
    }

    fun addWidget(widgetId: Int, w: Int, h: Int, at: Spot? = null) = viewModelScope.launch {
        var placed = false
        prefs.updateHome { layout ->
            // You chose the spot: put it exactly there.
            if (at != null && layout.fits(at.x, at.y, w.coerceIn(1, cols), h.coerceIn(1, rows), cols, rows, page = at.page)) {
                placed = true
                return@updateHome layout.add(ItemType.Widget, widgetId.toString(), at.x, at.y, w.coerceIn(1, cols), h.coerceIn(1, rows), at.page)
            }
            // Try the requested size, then shrink until it fits somewhere.
            val sizes = generateSequence(w.coerceIn(1, cols) to h.coerceIn(1, rows)) { (cw, ch) ->
                when {
                    cw == 1 && ch == 1 -> null
                    ch >= cw && ch > 1 -> cw to ch - 1
                    else -> cw - 1 to ch
                }
            }
            for ((cw, ch) in sizes.filter { (cw, ch) -> cw * ch * 2 >= w * h }) {
                for (page in 0 until layout.pageCount) {
                    val spot = layout.firstSpot(cw, ch, cols, rows, page) ?: continue
                    placed = true
                    return@updateHome layout.add(ItemType.Widget, widgetId.toString(), spot.first, spot.second, cw, ch, page)
                }
            }
            // No room: give it a fresh page.
            placed = true
            layout.add(ItemType.Widget, widgetId.toString(), 0, 0, w.coerceIn(1, cols), h.coerceIn(1, rows), layout.pageCount)
        }
        if (!placed) {
            widgets.delete(widgetId)
            toast("No room on the home screen")
        }
    }

    fun builtinSize(type: ItemType): Pair<Int, Int> = when (type) {
        ItemType.Clock -> cols to 2 // full width, so the centred clock sits in the middle
        ItemType.Today -> cols to 2 // grows with weather and events; resize for the hourly strip
        ItemType.Health -> cols to 2
        ItemType.Pet -> minOf(cols, 2) to 2
        else -> cols to 1
    }

    fun addBuiltin(type: ItemType, at: Spot? = null) = viewModelScope.launch {
        val (w, h) = builtinSize(type)
        if (at != null) {
            var placed = false
            prefs.updateHome { layout ->
                if (!layout.fits(at.x, at.y, w, h, cols, rows, page = at.page)) return@updateHome layout
                placed = true
                layout.add(type, "", at.x, at.y, w, h, at.page)
            }
            if (placed) return@launch
        }
        // Largest size that fits, shrinking step by step (e.g. 6×3 → 5×3 → … → 1×1).
        if (!HomeEditor.add(kite, type, "", w, h)) toast("No room on the home screen")
    }

    fun removeItem(item: HomeItem) = viewModelScope.launch {
        item.widgetIds.forEach(widgets::delete) // a widget's own id, or every widget in a stack
        if (item.type == ItemType.Shortcut) repo.unpinShortcut(item)
        prefs.updateHome { layout ->
            // Apps and folders can come back with a shake (widgets can't — their data is gone).
            if (item.type == ItemType.App || item.type == ItemType.Folder) {
                undoSnapshot = layout
                undoWhat = "removing ${if (item.type == ItemType.Folder) "\"${item.folderName}\"" else "that app"}"
                _canUndoTidy.value = true
            }
            layout.remove(item.id)
        }
    }

    fun resizeItem(item: HomeItem, x: Int, y: Int, w: Int, h: Int) = viewModelScope.launch {
        prefs.updateHome { layout ->
            if (layout.fits(x, y, w, h, cols, rows, except = item.id, page = item.page)) layout.update(item.id) { it.copy(x = x, y = y, w = w, h = h) } else layout
        }
    }

    fun setDock(slot: Int, app: AppItem?) = viewModelScope.launch {
        prefs.updateHome { it.withDock(cols, slot, app?.key) }
    }

    fun blockSuggestion(app: AppItem) = viewModelScope.launch {
        prefs.blockSuggestion(app.key)
        toast("Fluid AI won't suggest ${app.label}")
    }

    /** Applies a finished drag & drop. */
    fun drop(payload: DragPayload, target: DropTarget, plan: DropPlan? = null) = viewModelScope.launch {
        when (target) {
            DropTarget.None -> Unit
            DropTarget.Uninstall -> payload.app?.let { repo.uninstall(it.entry) }
            DropTarget.Remove -> when (payload) {
                is DragPayload.FromWorkspace -> removeItem(payload.item)
                is DragPayload.FromDock -> if (payload.suggested) blockSuggestion(payload.app) else setDock(payload.slot, null)
                is DragPayload.FromDrawer -> Unit
                is DragPayload.FromFolder -> prefs.updateHome { takeOutOfFolder(it, payload) }
            }
            is DropTarget.Dock -> dropOnDock(payload, target.slot)
            is DropTarget.Cell -> dropOnCell(payload, target.x, target.y, target.page, plan)
        }
    }

    private suspend fun dropOnCell(payload: DragPayload, x: Int, y: Int, page: Int, plan: DropPlan? = null) {
        var failed = false
        var newFolder: Pair<Long, List<String>>? = null
        prefs.updateHome { current ->
            if (payload is DragPayload.FromFolder && payload.folderId != null && (plan?.merge ?: true)) {
                val home = current.items.firstOrNull { it.page == page && it.overlaps(x, y, 1, 1) }
                if (home?.id == payload.folderId) return@updateHome current
            }
            // An app pulled out of a folder leaves it first (a folder left with one app becomes that app).
            val taken = if (payload is DragPayload.FromFolder) takeOutOfFolder(current, payload) else current
            val w = payload.spanW.coerceIn(1, cols)
            val h = payload.spanH.coerceIn(1, rows)
            // Leftovers of apps that are gone (uninstalled, or in a profile that's no longer there) aren't drawn on
            // the home screen, but they still held their cells: dropping on that empty-looking spot sent the icon
            // somewhere else. The spot looks free, so it is: the invisible leftover makes way.
            val present = apps.value.mapTo(HashSet()) { it.key }
            val layout = if (present.isEmpty()) {
                taken
            } else {
                taken.items
                    .filter { it.type == ItemType.App && it.ref !in present && it.page == page && it.overlaps(x, y, w, h) }
                    .fold(taken) { l, ghost -> l.remove(ghost.id) }
            }
            val except = (payload as? DragPayload.FromWorkspace)?.item?.id
            // Dropping an app onto an app makes a folder; onto a folder adds it — like Pixel.
            val occupant = layout.items.firstOrNull { it.page == page && it.id != except && it.overlaps(x, y, 1, 1) }
            val app = payload.app
            // A widget dropped right onto one of the same size: the two become a stack.
            val stackOn = plan?.stackWith
            if (stackOn != null && payload is DragPayload.FromWorkspace && payload.item.type.isWidgetLike) {
                val target = layout.items.firstOrNull { it.id == stackOn && it.page == page && it.type.isWidgetLike }
                if (target != null && target.id != payload.item.id) return@updateHome layout.stackOnto(target.id, payload.item.id)
            }
            // The live preview decides: merge only if it showed the merge, otherwise the occupant made room.
            val mergeAllowed = plan?.merge ?: true
            if (mergeAllowed && payload.isApp && app != null && occupant != null && (occupant.type == ItemType.App || occupant.type == ItemType.Folder)) {
                if (occupant.type == ItemType.App && occupant.ref == app.key) return@updateHome layout
                val merged = if (occupant.type == ItemType.App) {
                    // Name it from what's inside (Social, Music…); Fluid AI may refine it a moment later.
                    val keys = listOf(occupant.ref, app.key)
                    val name = AppGroups.nameFor(keys.mapNotNull { k -> apps.value.firstOrNull { it.key == k } }) ?: "Folder"
                    newFolder = occupant.id to keys
                    layout.update(occupant.id) { it.copy(type = ItemType.Folder, ref = folderRef(name, keys)) }
                } else {
                    val keys = (occupant.folderKeys + app.key).distinct()
                    newFolder = occupant.id to keys
                    layout.update(occupant.id) { it.copy(ref = folderRef(it.folderName, keys)) }
                }
                return@updateHome when (payload) {
                    is DragPayload.FromWorkspace -> merged.remove(payload.item.id)
                    is DragPayload.FromDock -> if (payload.suggested) merged else merged.withDock(cols, payload.slot, null)
                    is DragPayload.FromDrawer, is DragPayload.FromFolder -> merged
                }
            }
            // Icons that slid out of the way in the preview keep their new cells.
            var moved = layout
            plan?.displaced?.forEach { (id, cell) -> moved = moved.update(id) { it.copy(x = cell.first, y = cell.second) } }
            val arranged = if (plan?.displaced?.isNotEmpty() == true && moved.fits(x, y, w, h, cols, rows, except, page)) moved else layout
            val spot = if (arranged.fits(x, y, w, h, cols, rows, except, page)) x to y
            else arranged.nearestSpot(w, h, cols, rows, x, y, except, page)
            if (spot == null) {
                failed = true
                // Nothing changes — an app from a folder stays in its folder.
                return@updateHome current
            }
            when (payload) {
                is DragPayload.FromWorkspace -> arranged.update(payload.item.id) { it.copy(x = spot.first, y = spot.second, page = page) }
                is DragPayload.FromDrawer -> arranged.add(ItemType.App, payload.app.key, spot.first, spot.second, 1, 1, page)
                is DragPayload.FromFolder -> arranged.add(ItemType.App, payload.app.key, spot.first, spot.second, 1, 1, page)
                is DragPayload.FromDock -> {
                    val added = arranged.add(ItemType.App, payload.app.key, spot.first, spot.second, 1, 1, page)
                    if (payload.suggested) added else added.withDock(cols, payload.slot, null)
                }
            }
        }
        if (failed) toast("No room on the home screen")
        newFolder?.let { (id, keys) -> nameFolderWithAi(id, keys) }
    }

    /** Lets on-device AI suggest a better folder name when the category guess was generic. */
    private fun nameFolderWithAi(folderId: Long, keys: List<String>) = viewModelScope.launch {
        val members = keys.mapNotNull { k -> apps.value.firstOrNull { it.key == k } }
        val labels = members.map { it.label }
        // Instant offline guess first (re-evaluated as apps are added), then let Gemini Nano refine it.
        val suggestion = KiteAI.folderName(labels) ?: AppGroups.nameFor(members) ?: return@launch
        prefs.updateHome { l ->
            l.update(folderId) { item ->
                // Only replace the automatic name, never one the user typed.
                if (item.type == ItemType.Folder && (item.folderName == "Folder" || AppGroups.isGeneratedName(item.folderName))) {
                    item.copy(ref = folderRef(suggestion, item.folderKeys))
                } else {
                    item
                }
            }
        }
    }

    private suspend fun dropOnDock(payload: DragPayload, slot: Int) {
        var newFolder: Pair<Int, List<String>>? = null
        prefs.updateHome { layout ->
            val existing = layout.dockSlots(cols).getOrNull(slot)
            // A home folder dragged into the dock moves there whole (whatever was in the slot takes its place).
            if (payload is DragPayload.FromWorkspace && payload.item.type == ItemType.Folder) {
                val docked = layout.withDock(cols, slot, dockFolderKey(payload.item.folderName, payload.item.folderKeys))
                return@updateHome when {
                    existing == null -> docked.remove(payload.item.id)
                    isDockFolder(existing) -> docked.update(payload.item.id) { it.copy(ref = folderRef(dockFolderName(existing), dockFolderKeys(existing))) }
                    else -> docked.update(payload.item.id) { it.copy(type = ItemType.App, ref = existing) }
                }
            }
            val app = payload.app ?: return@updateHome layout
            val fromSlot = (payload as? DragPayload.FromDock)?.slot
            if (fromSlot == slot) return@updateHome layout.withDock(cols, slot, app.key) // dropping a suggestion in place pins it
            if ((payload as? DragPayload.FromFolder)?.dockSlot == slot) return@updateHome layout // back into its own dock folder
            // Onto a dock folder: into the folder.
            if (isDockFolder(existing)) {
                val keys = (dockFolderKeys(existing!!) + app.key).distinct()
                return@updateHome removeDragSource(layout.withDock(cols, slot, dockFolderKey(dockFolderName(existing), keys)), payload)
            }
            // Onto a pinned app: a folder right in the dock, like Pixel's hotseat.
            if (existing != null && existing != app.key) {
                val keys = listOf(existing, app.key)
                val name = AppGroups.nameFor(keys.mapNotNull { k -> apps.value.firstOrNull { it.key == k } }) ?: "Folder"
                newFolder = slot to keys
                return@updateHome removeDragSource(layout.withDock(cols, slot, dockFolderKey(name, keys)), payload)
            }
            removeDragSource(layout.withDock(cols, slot, app.key), payload)
        }
        newFolder?.let { (s, keys) -> nameDockFolderWithAi(s, keys) }
    }

    private fun removeDragSource(layout: HomeLayout, payload: DragPayload): HomeLayout = when (payload) {
        is DragPayload.FromDrawer -> layout
        is DragPayload.FromDock -> if (payload.suggested) layout else layout.withDock(cols, payload.slot, null)
        is DragPayload.FromWorkspace -> layout.remove(payload.item.id)
        is DragPayload.FromFolder -> takeOutOfFolder(layout, payload)
    }

    /** Removes a dragged app from the folder it came from; one app left turns the folder back into that app. */
    private fun takeOutOfFolder(layout: HomeLayout, payload: DragPayload.FromFolder): HomeLayout {
        val key = payload.app.key
        payload.folderId?.let { id ->
            val folder = layout.items.firstOrNull { it.id == id && it.type == ItemType.Folder } ?: return layout
            val left = folder.folderKeys - key
            return when (left.size) {
                0 -> layout.remove(folder.id)
                1 -> layout.update(folder.id) { it.copy(type = ItemType.App, ref = left.single(), w = 1, h = 1) }
                else -> layout.update(folder.id) { it.copy(ref = folderRef(it.folderName, left)) }
            }
        }
        payload.dockSlot?.let { slot ->
            val existing = layout.dockSlots(cols).getOrNull(slot)
            if (!isDockFolder(existing)) return layout
            val left = dockFolderKeys(existing!!) - key
            return layout.withDock(
                cols,
                slot,
                when (left.size) {
                    0 -> null
                    1 -> left.single()
                    else -> dockFolderKey(dockFolderName(existing), left)
                },
            )
        }
        return layout
    }

    private fun updateDockFolder(slot: Int, transform: (name: String, keys: List<String>) -> String?) = viewModelScope.launch {
        prefs.updateHome { l ->
            val key = l.dockSlots(cols).getOrNull(slot)
            if (!isDockFolder(key)) l else l.withDock(cols, slot, transform(dockFolderName(key!!), dockFolderKeys(key)))
        }
    }

    fun renameDockFolder(slot: Int, name: String) = updateDockFolder(slot) { _, keys -> dockFolderKey(name.ifBlank { "Folder" }, keys) }

    fun addAppsToDockFolder(slot: Int, added: List<String>) = updateDockFolder(slot) { name, keys -> dockFolderKey(name, (keys + added).distinct()) }

    /** Taking the last-but-one app out turns the folder back into that app. */
    fun removeFromDockFolder(slot: Int, app: AppItem) = updateDockFolder(slot) { name, keys ->
        val left = keys - app.key
        when (left.size) {
            0 -> null
            1 -> left.single()
            else -> dockFolderKey(name, left)
        }
    }

    private fun nameDockFolderWithAi(slot: Int, keys: List<String>) = viewModelScope.launch {
        val labels = keys.mapNotNull { k -> apps.value.firstOrNull { it.key == k }?.label }
        val suggestion = KiteAI.folderName(labels) ?: return@launch
        updateDockFolder(slot) { name, current ->
            if (name == "Folder" || AppGroups.isGeneratedName(name)) dockFolderKey(suggestion, current) else dockFolderKey(name, current)
        }
    }

    // ---- Fluid AI: tidy up, undo -------------------------------------------------------------------
    private var undoSnapshot: HomeLayout? = null
    private var undoWhat = ""
    private val _canUndoTidy = kotlinx.coroutines.flow.MutableStateFlow(false)
    val canUndoTidy: StateFlow<Boolean> = _canUndoTidy

    fun <T> putSetting(key: androidx.datastore.preferences.core.Preferences.Key<T>, value: T) = viewModelScope.launch { prefs.put(key, value) }

    /**
     * Sorts every app on each page into a folder for its category — loose apps and apps sitting in some
     * other folder alike. A folder that's already mostly that category is reused (and keeps its name if you
     * renamed it); otherwise one is made where the first loose app was. Folders left with one app turn back
     * into that app, empty ones disappear. On-device AI then names new folders. Undo restores everything.
     */
    fun tidyUp() = viewModelScope.launch {
        val byKey = apps.value.associateBy { it.key }
        fun cat(key: String) = byKey[key]?.let { AppGroups.categoryOf(it) }
        val touched = mutableListOf<Long>()
        var sorted = 0
        prefs.updateHome { layout ->
            val before = layout
            var l = layout
            for (page in layout.items.map { it.page }.distinct().sorted()) {
                class Spot(val key: String, val holder: Long)
                val spots = l.items.filter { it.page == page }.flatMap { item ->
                    when (item.type) {
                        ItemType.App -> listOf(Spot(item.ref, item.id))
                        ItemType.Folder -> item.folderKeys.map { Spot(it, item.id) }
                        else -> emptyList()
                    }
                }
                val groups = spots.mapNotNull { sp -> cat(sp.key)?.let { it to sp } }.groupBy({ it.first }, { it.second }).filter { it.value.size >= 2 }
                for ((category, members) in groups) {
                    val short = category.substringBefore(" &")
                    fun current(id: Long) = l.items.firstOrNull { it.id == id }
                    // A folder that's at least half this category already becomes the home for all of them.
                    val target = members.map { it.holder }.distinct().mapNotNull(::current).filter { it.type == ItemType.Folder }
                        .maxByOrNull { f -> f.folderKeys.count { cat(it) == category } }
                        ?.takeIf { f -> f.folderKeys.count { cat(it) == category } * 2 >= f.folderKeys.size }
                    val targetId: Long = when {
                        target != null -> target.id
                        else -> {
                            val anchor = members.mapNotNull { current(it.holder) }.firstOrNull { it.type == ItemType.App }
                            if (anchor != null) {
                                l = l.update(anchor.id) { it.copy(type = ItemType.Folder, ref = folderRef(short, listOf(anchor.ref))) }
                                anchor.id
                            } else {
                                val spot = l.nearestSpot(1, 1, cols, rows, 0, 0, page = page) ?: continue
                                val ids = l.items.map { it.id }.toSet()
                                l = l.add(ItemType.Folder, folderRef(short, emptyList()), spot.first, spot.second, 1, 1, page)
                                l.items.first { it.id !in ids }.id
                            }
                        }
                    }
                    for (m in members) {
                        if (m.holder == targetId) continue
                        val holder = current(m.holder) ?: continue
                        l = when (holder.type) {
                            ItemType.App -> l.remove(holder.id)
                            ItemType.Folder -> l.update(holder.id) { it.copy(ref = folderRef(it.folderName, it.folderKeys - m.key)) }
                            else -> l
                        }
                        sorted++
                    }
                    l = l.update(targetId) { t ->
                        val keepName = target != null && t.folderName != "Folder" && !AppGroups.isGeneratedName(t.folderName)
                        t.copy(ref = folderRef(if (keepName) t.folderName else short, (t.folderKeys + members.map { it.key }).distinct()))
                    }
                    touched += targetId
                }
                // Folders emptied by the sort: one app left → just the app; none → gone.
                l.items.filter { it.page == page && it.type == ItemType.Folder }.forEach { f ->
                    when (f.folderKeys.size) {
                        0 -> l = l.remove(f.id)
                        1 -> l = l.update(f.id) { it.copy(type = ItemType.App, ref = f.folderKeys.single()) }
                    }
                }
            }
            if (l != before) {
                undoSnapshot = before
                undoWhat = "tidy up"
            }
            l
        }
        _canUndoTidy.value = sorted > 0
        toast(if (sorted == 0) "Already tidy — every app is in its category folder" else "✦ Sorted $sorted app${if (sorted == 1) "" else "s"} into category folders")
        prefs.homeLayout().items.filter { it.id in touched && it.type == ItemType.Folder }.forEach { nameFolderWithAi(it.id, it.folderKeys) }
    }

    fun undoTidy() = undoLast()

    /** Puts the home screen back as it was before the last Tidy up or removal (also: shake the phone). */
    fun undoLast() = viewModelScope.launch {
        val before = undoSnapshot ?: return@launch
        prefs.updateHome { before }
        toast("Undid ${undoWhat.ifBlank { "last change" }}")
        undoSnapshot = null
        undoWhat = ""
        _canUndoTidy.value = false
    }

    // ---- folders ------------------------------------------------------------------------------------

    fun renameFolder(folder: HomeItem, name: String) = viewModelScope.launch {
        prefs.updateHome { l ->
            l.update(folder.id) { if (it.type == ItemType.Folder) it.copy(ref = folderRef(name.trim().ifBlank { "Folder" }, it.folderKeys)) else it }
        }
    }

    /** Takes an app out of a folder; a folder left with one app turns back into that app. */
    fun addAppsToFolder(folder: HomeItem, keys: List<String>) = viewModelScope.launch {
        val all = (folder.folderKeys + keys).distinct()
        prefs.updateHome { l -> l.update(folder.id) { it.copy(ref = folderRef(it.folderName, (it.folderKeys + keys).distinct())) } }
        nameFolderWithAi(folder.id, all)
    }

    fun addAppsToDrawerGroup(groupId: String, keys: List<String>) = viewModelScope.launch {
        prefs.updateDrawerGroups { groups -> groups.map { if (it.id == groupId) it.copy(keys = (it.keys + keys).distinct()) else it } }
    }

    fun removeFromFolder(folder: HomeItem, app: AppItem) = viewModelScope.launch {
        prefs.updateHome { l ->
            val current = l.items.firstOrNull { it.id == folder.id } ?: return@updateHome l
            val left = current.folderKeys - app.key
            when (left.size) {
                0 -> l.remove(current.id)
                1 -> l.update(current.id) { it.copy(type = ItemType.App, ref = left.single(), w = 1, h = 1) }
                else -> l.update(current.id) { it.copy(ref = folderRef(it.folderName, left)) }
            }
        }
    }

    /** Home "Add to folder…": into an existing folder, or a new folder made from this icon. */
    fun addToHomeFolder(app: AppItem, folderId: Long?, newName: String?, from: HomeItem?) = viewModelScope.launch {
        var placed = true
        prefs.updateHome { l ->
            if (folderId != null) {
                val folder = l.items.firstOrNull { it.id == folderId && it.type == ItemType.Folder } ?: return@updateHome l
                val merged = l.update(folder.id) { it.copy(ref = folderRef(it.folderName, (it.folderKeys + app.key).distinct())) }
                if (from != null && from.type == ItemType.App) merged.remove(from.id) else merged
            } else {
                val name = newName?.trim().orEmpty().ifBlank { "Folder" }
                if (from != null && from.type == ItemType.App) {
                    l.update(from.id) { it.copy(type = ItemType.Folder, ref = folderRef(name, listOf(app.key))) }
                } else {
                    val spot = l.firstSpotAnyPage(1, 1, cols, rows)
                    if (spot == null) {
                        placed = false
                        l
                    } else {
                        l.add(ItemType.Folder, folderRef(name, listOf(app.key)), spot)
                    }
                }
            }
        }
        if (!placed) toast("No room on the home screen")
    }

    // ---- app drawer groups -------------------------------------------------------------------------

    fun addToDrawerGroup(app: AppItem, groupId: String?, newName: String?) = viewModelScope.launch {
        prefs.updateDrawerGroups { groups ->
            if (groupId != null) {
                groups.map { if (it.id == groupId) it.copy(keys = (it.keys + app.key).distinct()) else it }
            } else {
                groups + DrawerGroupData(System.currentTimeMillis().toString(36), newName?.trim().orEmpty().ifBlank { "Group" }, listOf(app.key))
            }
        }
    }

    /** Saving a generated group turns it into your own group (so you can rename or edit it). */
    fun keepGeneratedGroup(group: DrawerGroup, name: String = group.name) = viewModelScope.launch {
        prefs.updateDrawerGroups { it + DrawerGroupData(System.currentTimeMillis().toString(36), name, group.apps.map { a -> a.key }) }
    }

    fun removeFromDrawerGroup(groupId: String, app: AppItem) = viewModelScope.launch {
        prefs.updateDrawerGroups { groups -> groups.map { if (it.id == groupId) it.copy(keys = it.keys - app.key) else it } }
    }

    fun renameDrawerGroup(groupId: String, name: String) = viewModelScope.launch {
        prefs.updateDrawerGroups { groups -> groups.map { if (it.id == groupId) it.copy(name = name.trim().ifBlank { it.name }) else it } }
    }

    fun deleteDrawerGroup(groupId: String) = viewModelScope.launch {
        prefs.updateDrawerGroups { groups -> groups.filterNot { it.id == groupId } }
    }

    // ---- shortcuts on the home screen -------------------------------------------------------------

    fun addShortcutToHome(shortcut: ShortcutInfo) = viewModelScope.launch {
        val placed = HomeEditor.addShortcut(kite, shortcut)
        toast(if (placed) "Added ${shortcut.shortLabel} to home screen" else "No room on the home screen")
    }

    // ---- new installs (Pixel's "Add app icons to Home screen") -------------------------------------

    private fun watchNewInstalls() = viewModelScope.launch {
        var known: Set<String>? = null
        repo.apps.collect { list ->
            if (list.isEmpty()) return@collect
            val personal = list.filter { it.profile == ProfileKind.Personal }
            val packages = personal.map { it.packageName }.toSet()
            val previous = known
            known = packages
            if (previous == null || !settings.value.autoAddApps || !userData.value.homeSeeded) return@collect
            val now = System.currentTimeMillis()
            for (pkg in packages - previous) {
                val entry = personal.first { it.packageName == pkg }
                val installedAt = runCatching { entry.info.firstInstallTime }.getOrDefault(0L)
                if (now - installedAt < 15 * 60_000L) HomeEditor.addApp(kite, entry.key)
            }
        }
    }

    // ---- per-app actions ------------------------------------------------------------------------

    fun setHidden(app: AppItem, hidden: Boolean) = viewModelScope.launch { prefs.setHidden(app.key, hidden) }

    fun setIconOverride(app: AppItem, spec: String?) = viewModelScope.launch { prefs.setIconOverride(app.key, spec) }

    fun setLocked(app: AppItem, locked: Boolean) = viewModelScope.launch { prefs.setLocked(app.lockKey, locked) }

    /** Long-press "Pause before opening": a 5-second breath and today's open count before the app starts. */
    fun toggleMindful(app: AppItem) = viewModelScope.launch {
        prefs.setMindful(app.key, !app.mindful)
        toast(if (app.mindful) "${app.label} opens straight away again" else "${app.label} now opens after a short pause")
    }

    suspend fun countMindfulOpen(app: AppItem): Int = prefs.countMindfulOpen(app.key)

    /** Remember the Wi-Fi you're on now as home (for context homes). */
    fun rememberHomeWifi() = viewModelScope.launch {
        val print = withContext(Dispatchers.IO) { app.kite.launcher.system.ContextHomes.wifiFingerprint(getApplication()) }
        if (print == null) toast("Connect to your home Wi-Fi first") else {
            prefs.put(app.kite.launcher.data.Keys.homeNetwork, print)
            toast("This Wi-Fi is now home")
        }
    }

    fun resetContextHomes() = viewModelScope.launch {
        prefs.resetContexts()
        toast("Context homes will learn again from now")
    }

    /** Long-press "Lock" / "Unlock": locking is instant; removing a lock asks for your fingerprint, face or PIN first. */
    fun toggleLock(app: AppItem) {
        val context = getApplication<Application>()
        when {
            app.locked -> AppLock.confirm("Remove lock from ${app.label}") { ok ->
                if (ok) {
                    setLocked(app, false)
                    toast("${app.label} is unlocked")
                }
            }
            !AppLock.canLock(context) ->
                toast("Set a screen lock (PIN, pattern or password) first to lock apps")
            else -> {
                setLocked(app, true)
                toast("${app.label} is locked")
            }
        }
    }

    fun rename(app: AppItem, label: String?) = viewModelScope.launch {
        prefs.rename(app.key, label?.takeIf { it.isNotBlank() && it != app.entry.label })
    }

    private fun rank(pool: List<AppItem>, stats: Map<String, LaunchStat>, usage: Map<String, Double>, fallback: List<String>): List<AppItem> {
        val now = System.currentTimeMillis()
        val scored = pool.mapNotNull { app ->
            val own = stats[app.key]?.let { s -> s.count / (1.0 + (now - s.lastLaunch).coerceAtLeast(0) / 86_400_000.0) } ?: 0.0
            val system = usage[app.entry.packageName] ?: 0.0
            val score = if (usage.isNotEmpty()) system * 10 + own else own
            if (score > 0) app to score else null
        }.sortedByDescending { it.second }.map { it.first }
        val seen = scored.map { it.key }.toHashSet()
        val extra = fallback.mapNotNull { pkg -> pool.firstOrNull { it.entry.packageName == pkg && it.key !in seen } }
        // Still short (little history yet)? Newest installs are a good guess, like Pixel's "new app" suggestions.
        val recent = pool.sortedByDescending { runCatching { it.entry.info.firstInstallTime }.getOrDefault(0L) }.take(8)
        return (scored + extra + recent).distinctBy { it.key }
    }
}
