package app.kite.launcher.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.kite.launcher.data.HomeItem
import app.kite.launcher.data.HomeLayout
import app.kite.launcher.data.ItemType
import app.kite.launcher.data.StackChild
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Dragging a widget onto another one stacks them, whatever their sizes. */
class StackHoverTest {
    // A 4 × 5 grid of 100 px cells, starting at the top-left of the screen.
    private val geometry = HomeGeometry().apply {
        workspace = Rect(0f, 0f, 400f, 500f)
        cols = 4
        rows = 5
    }

    private val clock = HomeItem(1, ItemType.Clock, "", x = 0, y = 0, w = 4, h = 2)
    private val glance = HomeItem(2, ItemType.Glance, "", x = 0, y = 3, w = 2, h = 1)
    private val app = HomeItem(3, ItemType.App, "pkg/app", x = 3, y = 4, w = 1, h = 1)

    /** Drags [item] (grabbed by its centre) so that its centre is at [centre]. */
    private fun hoverWith(item: HomeItem, centre: Offset): Hover? {
        val size = Size(item.w * 100f, item.h * 100f)
        val grab = Offset(size.width / 2, size.height / 2)
        val drag = DragState()
        drag.start(DragPayload.FromWorkspace(item, null), Offset(item.x * 100f, item.y * 100f) + grab, grab, size)
        drag.move(centre)
        return drag.readHover(geometry, listOf(clock, glance, app), iconCenterLift = 0f)
    }

    @Test fun aSmallerWidgetOverTheMiddleOfABigOneStacks() {
        assertEquals(clock.id, hoverWith(glance, Offset(200f, 100f))?.stackWith?.id)
    }

    @Test fun nearTheEdgeItMakesRoomInstead() {
        // Centre just inside the clock's bottom edge: outside its middle, so no stacking.
        assertNull(hoverWith(glance, Offset(200f, 195f))?.stackWith)
    }

    @Test fun appsNeverStack() {
        assertNull(hoverWith(app, Offset(200f, 100f))?.stackWith)
    }

    @Test fun droppingKeepsTheSizeOfTheWidgetUnderneath() {
        val layout = HomeLayout(listOf(clock, glance)).stackOnto(clock.id, glance.id)
        val stack = layout.items.single()
        assertEquals(ItemType.Stack, stack.type)
        assertEquals(4 to 2, stack.w to stack.h)
        assertEquals(listOf(StackChild(ItemType.Clock), StackChild(ItemType.Glance)), stack.stackChildren)
        assertEquals(1, stack.stackIndex) // the one you dropped shows on top
    }
}
