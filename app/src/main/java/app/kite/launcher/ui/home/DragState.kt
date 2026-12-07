package app.kite.launcher.ui.home

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.kite.launcher.AppItem
import app.kite.launcher.data.HomeItem
import app.kite.launcher.data.HomeLayout
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.isWidgetLike
import kotlin.math.floor
import kotlin.math.roundToInt

/** What is being dragged. */
sealed interface DragPayload {
    val app: AppItem?
    val spanW: Int
    val spanH: Int

    data class FromDrawer(override val app: AppItem) : DragPayload {
        override val spanW = 1
        override val spanH = 1
    }

    data class FromWorkspace(val item: HomeItem, override val app: AppItem?) : DragPayload {
        override val spanW get() = item.w
        override val spanH get() = item.h
    }

    data class FromDock(val slot: Int, override val app: AppItem, val suggested: Boolean) : DragPayload {
        override val spanW = 1
        override val spanH = 1
    }

    /** An app dragged out of an open folder — a home folder ([folderId]) or a dock folder ([dockSlot]). */
    data class FromFolder(val folderId: Long?, val dockSlot: Int?, override val app: AppItem) : DragPayload {
        override val spanW = 1
        override val spanH = 1
    }
}

val DragPayload.isApp: Boolean
    get() = app != null && (this !is DragPayload.FromWorkspace || item.type == ItemType.App)

val DragPayload.isFolder: Boolean
    get() = this is DragPayload.FromWorkspace && item.type == ItemType.Folder

/** Where it would land. */
sealed interface DropTarget {
    data class Cell(val x: Int, val y: Int, val page: Int = 0) : DropTarget
    data class Dock(val slot: Int) : DropTarget
    data object Remove : DropTarget
    data object Uninstall : DropTarget
    data object None : DropTarget
}

/** Screen positions (root coordinates) of the drop areas, reported by the composables that draw them. */
@Stable
class HomeGeometry {
    var workspace by mutableStateOf(Rect.Zero)
    var dock by mutableStateOf(Rect.Zero)
    var removeZone by mutableStateOf(Rect.Zero)
    var uninstallZone by mutableStateOf(Rect.Zero)
    var cols by mutableIntStateOf(4)
    var rows by mutableIntStateOf(5)
    var dockSlots by mutableIntStateOf(4)
    var currentPage by mutableIntStateOf(0)

    /** Width of one page (px). Less than the workspace when an unfolded foldable shows two pages side by side. */
    var pageWidth by mutableStateOf(0f)

    /** Left edge (root px) of each laid-out page, kept up to date as pages scroll; plain map, read while dragging. */
    val pageLefts = HashMap<Int, Float>()

    /** Each dock slot's bounds (root px): the dock can be a row, a column (phone on its side) or split around a fold. */
    val dockSlotRects = HashMap<Int, Rect>()

    val cellWidth: Float get() = if (cols > 0) (if (pageWidth > 0f) pageWidth else workspace.width) / cols else 0f
    val cellHeight: Float get() = if (rows > 0) workspace.height / rows else 0f

    /** Left edge (root px) of [page]: where it sits now, or the workspace's edge when it isn't laid out. */
    fun pageLeft(page: Int): Float = pageLefts[page] ?: workspace.left

    /** The page under [x]: with two pages showing, the one on that side of the fold (the nearer one in the gap). */
    fun pageAt(x: Float): Int {
        val w = if (pageWidth > 0f) pageWidth else workspace.width
        val shown = pageLefts.filter { (_, left) -> left + w > workspace.left + 1f && left < workspace.right - 1f }
        if (shown.isEmpty()) return currentPage
        shown.entries.firstOrNull { (_, left) -> x >= left && x < left + w }?.let { return it.key }
        return shown.minBy { (_, left) -> minOf(kotlin.math.abs(x - left), kotlin.math.abs(x - left - w)) }.key
    }

    /** The dock slot under [pos] (or the nearest one), for a finger already over the dock. */
    fun dockSlotAt(pos: Offset): Int {
        val rects = dockSlotRects.filterKeys { it < dockSlots }
        if (rects.isEmpty()) {
            return floor((pos.x - dock.left) / (dock.width / dockSlots.coerceAtLeast(1))).toInt().coerceIn(0, (dockSlots - 1).coerceAtLeast(0))
        }
        rects.entries.firstOrNull { it.value.contains(pos) }?.let { return it.key }
        return rects.minBy { (it.value.center - pos).getDistanceSquared() }.key
    }

    /** Centre (root px) of dock slot [slot]. */
    fun dockSlotCenter(slot: Int): Offset = dockSlotRects[slot]?.center ?: run {
        val slotW = dock.width / dockSlots.coerceAtLeast(1)
        Offset(dock.left + slotW * (slot + 0.5f), dock.center.y)
    }
}

@Stable
class DragState {
    var payload by mutableStateOf<DragPayload?>(null)
        private set
    var position by mutableStateOf(Offset.Zero)
        private set

    /** Finger offset inside the dragged shadow, and the shadow's size (px). */
    var grab = Offset.Zero
        private set
    var ghostSize = Size.Zero
        private set

    val active: Boolean get() = payload != null

    /** Where the drag started (root px) — a cancelled drop flies back here. */
    var origin = Offset.Zero
        private set

    /** The settled reading of the hover (merge or make room), updated after a short dwell. */
    var hover by mutableStateOf<Hover?>(null)

    /** Where (root px, centre) and how big the ghost was last drawn — the release animation starts there. */
    var ghostCenter = Offset.Zero
    var ghostScale = 1f

    /** The icon flying into place after you let go. */
    var settle by mutableStateOf<Settle?>(null)

    fun start(payload: DragPayload, at: Offset, grab: Offset, size: Size) {
        this.grab = grab
        this.ghostSize = size
        this.position = at
        this.origin = at
        this.hover = null
        this.payload = payload
    }

    fun move(to: Offset) {
        position = to
    }

    fun end(): DragPayload? = payload.also {
        payload = null
        hover = null
    }

    fun target(g: HomeGeometry): DropTarget {
        val p = payload ?: return DropTarget.None
        val pos = position
        if (g.removeZone.contains(pos)) return DropTarget.Remove
        if (g.uninstallZone.contains(pos)) return DropTarget.Uninstall
        if ((p.isApp || p.isFolder) && g.dock.contains(pos) && g.dockSlots > 0) {
            return DropTarget.Dock(g.dockSlotAt(pos))
        }
        if (g.workspace.contains(pos) && g.cellWidth > 0f && g.cellHeight > 0f) {
            val w = p.spanW.coerceIn(1, g.cols)
            val h = p.spanH.coerceIn(1, g.rows)
            val page = g.pageAt(pos.x)
            val left = g.pageLeft(page)
            return if (w == 1 && h == 1) {
                DropTarget.Cell(
                    floor((pos.x - left) / g.cellWidth).toInt().coerceIn(0, g.cols - 1),
                    floor((pos.y - g.workspace.top) / g.cellHeight).toInt().coerceIn(0, g.rows - 1),
                    page,
                )
            } else {
                val topLeft = pos - grab
                DropTarget.Cell(
                    ((topLeft.x - left) / g.cellWidth).roundToInt().coerceIn(0, g.cols - w),
                    ((topLeft.y - g.workspace.top) / g.cellHeight).roundToInt().coerceIn(0, g.rows - h),
                    page,
                )
            }
        }
        return DropTarget.None
    }
}

/**
 * What the finger means right now. Over the middle of an app or folder it merges; anywhere else on an
 * occupied cell the occupants slide out of the way ([displaced]) so the dragged item can land there.
 */
data class Hover(
    val cell: DropTarget.Cell,
    val mergeWith: HomeItem? = null,
    val displaced: Map<Long, Pair<Int, Int>> = emptyMap(),
    /** A widget held over the middle of another widget: dropping stacks them (in the one underneath). */
    val stackWith: HomeItem? = null,
)

/** How a drop should be applied, decided by the live preview. */
data class DropPlan(val merge: Boolean, val displaced: Map<Long, Pair<Int, Int>>, val stackWith: Long? = null)

fun Hover.toPlan() = DropPlan(merge = mergeWith != null, displaced = displaced, stackWith = stackWith?.id)

/** The release animation: the ghost flies [from] → [to] and ends at [endScale] (0 = swallowed). */
data class Settle(
    val payload: DragPayload,
    val from: Offset,
    val to: Offset,
    val startScale: Float,
    val endScale: Float,
    val hideCell: DropTarget.Cell?,
    val page: Int = -1,
    val displaced: Map<Long, Pair<Int, Int>> = emptyMap(),
    val id: Long = System.nanoTime(),
)

fun DragState.readHover(g: HomeGeometry, items: List<HomeItem>, iconCenterLift: Float): Hover? {
    val p = payload ?: return null
    val cell = target(g) as? DropTarget.Cell ?: return null
    val draggedId = (p as? DragPayload.FromWorkspace)?.item?.id
    val pageItems = items.filter { it.page == cell.page && it.id != draggedId }
    val w = p.spanW.coerceIn(1, g.cols)
    val h = p.spanH.coerceIn(1, g.rows)
    if (p.isApp) {
        val occupant = pageItems.firstOrNull { it.overlaps(cell.x, cell.y, 1, 1) }
        if (occupant != null && (occupant.type == ItemType.App || occupant.type == ItemType.Folder)) {
            val center = Offset(
                g.pageLeft(cell.page) + g.cellWidth * (cell.x + 0.5f),
                g.workspace.top + g.cellHeight * (cell.y + 0.5f) - iconCenterLift,
            )
            val radius = minOf(g.cellWidth, g.cellHeight) * 0.36f
            if ((position - center).getDistance() < radius) return Hover(cell, mergeWith = occupant)
        }
    }
    // A widget held over the middle of another widget (any size): let go to stack them, like iOS. The stack keeps the
    // size and place of the widget underneath. (This used to need the exact same size and cell, which was nearly
    // impossible to hit, so stacking by dragging seemed not to work at all.)
    val dragged = (p as? DragPayload.FromWorkspace)?.item
    if (dragged != null && dragged.type.isWidgetLike && g.cellWidth > 0f && g.cellHeight > 0f) {
        val centre = position - grab + Offset(ghostSize.width / 2f, ghostSize.height / 2f)
        val left = g.pageLeft(cell.page)
        val top = g.workspace.top
        val under = pageItems.firstOrNull { b ->
            if (!b.type.isWidgetLike) return@firstOrNull false
            // The middle of the widget underneath: its centre, ±30 % of its size (at least half a cell each way).
            val cx = left + g.cellWidth * (b.x + b.w / 2f)
            val cy = top + g.cellHeight * (b.y + b.h / 2f)
            val rx = maxOf(g.cellWidth * b.w * 0.3f, g.cellWidth * 0.5f)
            val ry = maxOf(g.cellHeight * b.h * 0.3f, g.cellHeight * 0.5f)
            kotlin.math.abs(centre.x - cx) <= rx && kotlin.math.abs(centre.y - cy) <= ry
        }
        if (under != null) return Hover(cell, stackWith = under)
    }
    val blockers = pageItems.filter { it.overlaps(cell.x, cell.y, w, h) }
    if (blockers.isEmpty()) return Hover(cell)
    // Reserve the landing area, then nudge each blocker to the closest free spot (often the dragged item's old cell).
    var layout = HomeLayout(pageItems).add(ItemType.App, "\u0000hole", cell.x, cell.y, w, h, cell.page)
    val moved = LinkedHashMap<Long, Pair<Int, Int>>()
    // Dragging within the page: blockers first try to swap into the space the dragged item left behind.
    val from = (p as? DragPayload.FromWorkspace)?.item?.takeIf { it.page == cell.page }
    for (b in blockers) {
        val swapX = from?.let { it.x + (b.x - cell.x) }
        val swapY = from?.let { it.y + (b.y - cell.y) }
        val swap = if (swapX != null && swapY != null && layout.fits(swapX, swapY, b.w, b.h, g.cols, g.rows, except = b.id, page = cell.page)) swapX to swapY else null
        val spot = swap ?: layout.nearestSpot(b.w, b.h, g.cols, g.rows, b.x, b.y, except = b.id, page = cell.page) ?: return Hover(cell)
        layout = layout.update(b.id) { it.copy(x = spot.first, y = spot.second) }
        moved[b.id] = spot
    }
    return Hover(cell, displaced = moved)
}
