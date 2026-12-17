package app.kite.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    private fun HomeLayout.noOverlaps(cols: Int, rows: Int): Boolean = items.all { a ->
        a.x >= 0 && a.y >= 0 && a.x + a.w <= cols && a.y + a.h <= rows &&
            items.none { b -> b.id != a.id && b.page == a.page && b.overlaps(a.x, a.y, a.w, a.h) }
    }

    @Test fun aHiddenIconNeverBlocksADropAndIsNeverLost() {
        val l = HomeLayout().add(ItemType.App, "locked", 0, 2, 1, 1).add(ItemType.App, "budget", 5, 2, 1, 1)
        val hidden = setOf(l.items.first { it.ref == "locked" }.id)
        val id = l.items.first { it.ref == "budget" }.id
        val out = l.editVisible(hidden, 6, 6) { v ->
            assertTrue(v.fits(0, 2, 1, 1, 6, 6))
            v.update(id) { it.copy(x = 0, y = 2) }
        }
        assertEquals(0 to 2, out.items.first { it.ref == "budget" }.let { it.x to it.y })
        assertEquals(setOf("locked", "budget"), out.items.map { it.ref }.toSet())
        assertTrue(out.noOverlaps(6, 6))
        // Not in the way: it stays put, and a new item never takes its id.
        val added = l.editVisible(hidden, 6, 6) { it.add(ItemType.App, "new", 3, 3, 1, 1) }
        assertEquals(0 to 2, added.items.first { it.ref == "locked" }.let { it.x to it.y })
        assertEquals(3, added.items.map { it.id }.toSet().size)
        assertSame(l, l.editVisible(hidden, 6, 6) { it })
    }

    @Test fun reflowLeavesAFittingGridAlone() {
        val l = HomeLayout(dock = listOf("a", "b")).add(ItemType.App, "x", 3, 4, 1, 1).add(ItemType.Clock, "", 0, 0, 4, 2)
        assertSame(l, l.reflow(4, 5))
    }

    @Test fun reflowMovesItemsPastTheNewEdgeWithoutOverlaps() {
        var l = HomeLayout()
        for (x in 0 until 6) for (y in 0 until 6) l = l.add(ItemType.App, "app$x$y", x, y, 1, 1)
        l = l.add(ItemType.Clock, "", 0, 0, 6, 2, page = 1)
        val out = l.reflow(4, 5)
        assertTrue(out.noOverlaps(4, 5))
        assertEquals(l.items.map { it.ref }.sorted(), out.items.map { it.ref }.sorted()) // nothing lost
        // Items that fitted keep their cell.
        assertEquals(out.items.first { it.ref == "app00" }.let { Triple(it.page, it.x, it.y) }, Triple(0, 0, 0))
        assertEquals(4, out.items.first { it.type == ItemType.Clock }.w)
    }

    @Test fun reflowMovesHiddenDockAppsIntoEmptySlotsThenHome() {
        val l = HomeLayout(dock = listOf("a", null, "c", "d", "e", "f"))
        val out = l.reflow(4, 5)
        assertEquals(listOf("a", "e", "c", "d"), out.dock)
        assertEquals(listOf("f"), out.items.filter { it.type == ItemType.App }.map { it.ref })
    }

    @Test fun withoutAppsCleansIconsFoldersAndDock() {
        val l = HomeLayout(dock = listOf("gone", dockFolderKey("Dock", listOf("gone", "keep")), dockFolderKey("Two", listOf("p", "q"))))
            .add(ItemType.App, "gone", 0, 0, 1, 1)
            .add(ItemType.App, "keep", 1, 0, 1, 1)
            .add(ItemType.Folder, folderRef("F", listOf("gone", "a", "b")), 2, 0, 1, 1)
            .add(ItemType.Folder, folderRef("G", listOf("gone", "a")), 3, 0, 1, 1)
            .add(ItemType.Folder, folderRef("H", listOf("gone")), 0, 1, 1, 1)
        val out = l.withoutApps(setOf("gone"))
        assertFalse("gone" in out.appKeys())
        assertEquals(listOf(null, "keep", dockFolderKey("Two", listOf("p", "q"))), out.dock)
        assertEquals(listOf("a", "b"), out.items.first { it.type == ItemType.Folder }.folderKeys)
        assertEquals("a", out.items.first { it.x == 3 }.ref) // one app left: just the app
        assertTrue(out.items.none { it.x == 0 && it.y == 1 }) // empty folder gone
    }

    @Test fun folderNamesCannotBreakTheSavedLayout() {
        val l = HomeLayout().add(ItemType.Folder, folderRef("Work\tstuff\nnew\u0002", listOf("a", "b")), 0, 0, 1, 1)
        val back = HomeLayout.decode(l.encodeItems(), l.encodeDock())
        assertEquals(1, back.items.size)
        assertEquals("Work stuff new", back.items.single().folderName)
        assertEquals(listOf("a", "b"), back.items.single().folderKeys)
    }
}
