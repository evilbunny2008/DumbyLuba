package fr.luba.poc.mapsync

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-11: a recording restarted where the outline touches itself; the robot closed the zone there, 28 m early. */
class MapSyncPinchTest {
    // Two 6 m squares joined by a 0.4 m neck at x 6..8: the outline passes the neck twice, 0.4 m apart.
    private val dumbbell = listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 2.8), Point(8.0, 2.8), Point(8.0, 0.0), Point(14.0, 0.0),
        Point(14.0, 6.0), Point(8.0, 6.0), Point(8.0, 3.2), Point(6.0, 3.2), Point(6.0, 6.0), Point(0.0, 6.0))

    @Test fun aStartAtTheNeckIsAvoided() {
        // Robot standing at the neck, where the earlier attempt stopped.
        val started = MapSyncPlanner.startNear(dumbbell, true, Point(7.0, 2.9))
        val start = started.first()
        assertFalse("start $start at the neck", start.x in 5.5..8.5 && start.y in 2.0..4.0)
        assertEquals(started.first(), started.last())
        val joined = MapSyncPlanner.joins(dumbbell, true, Point(7.0, 2.9)).first().first()
        assertFalse("join $joined at the neck", joined.x in 5.5..8.5 && joined.y in 2.0..4.0)
    }

    @Test fun aPlainOutlineHasNoPinch() {
        val square = listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 6.0), Point(0.0, 6.0))
        assertEquals(Point(6.0, 0.0), MapSyncPlanner.startNear(square, true, Point(6.0, 0.0)).first())
    }

    @Test fun aZoneSavedShortIsNoticed() {
        val leftHalf = listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 6.0), Point(0.0, 6.0))
        assertNotNull(MapSyncPlanner.recordedShort(dumbbell, leftHalf))
        val slightlyInside = dumbbell.map { Point(it.x * 0.999 + 0.007, it.y * 0.999 + 0.003) }
        assertNull(MapSyncPlanner.recordedShort(dumbbell, slightlyInside))
        assertTrue(MapSyncPlanner.missing(dumbbell, leftHalf) > 30.0)
    }
}
