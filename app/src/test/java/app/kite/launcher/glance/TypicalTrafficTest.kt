package app.kite.launcher.glance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypicalTrafficTest {
    @Test fun rushHourAcrossTownCoversTheRealTime() {
        // The case that was reported: 18 minutes on empty roads, 40 in the evening.
        val r = TypicalTraffic.range(18.0, 12.0, hour = 18, weekend = false)
        assertEquals(25..45, r)
        assertTrue(40 in r)
    }

    @Test fun nightIsCloseToEmptyRoads() {
        val r = TypicalTraffic.range(18.0, 12.0, hour = 2, weekend = false)
        assertTrue("$r", r.first in 18..21 && r.last <= 30)
    }

    @Test fun motorwaysSlowDownLess() {
        val town = TypicalTraffic.range(60.0, 35.0, hour = 18, weekend = false)
        val motorway = TypicalTraffic.range(60.0, 95.0, hour = 18, weekend = false)
        assertTrue("$town $motorway", motorway.last < town.last && motorway.first <= town.first)
    }

    @Test fun shortDrivesStayARange() {
        val r = TypicalTraffic.range(1.0, 0.8, hour = 12, weekend = true)
        assertTrue("$r", r.first >= 1 && r.last > r.first)
    }
}
