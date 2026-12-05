package fr.luba.poc.mapsync

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2

/**
 * 2026-12-02 20:05: the join onto "Back patio plus Driveway" went to the nearest outline point, 27 cm away at 90° from
 * the robot's heading, on sloping gravel; 7 pivots each slid it about 10 cm downhill and the sync stopped.
 */
class MapSyncJoinTest {
    private val square = listOf(Point(0.0, 0.0), Point(4.0, 0.0), Point(4.0, 4.0), Point(0.0, 4.0), Point(0.0, 0.0))

    private fun turn(a: Double, b: Double) = abs((a - b + 540.0) % 360.0 - 180.0)

    @Test fun withTheHeadingTheJoinAvoidsANearPointBehindTheRobot() {
        val from = Point(2.0, 0.2)
        val first = MapSyncPlanner.joins(square, closed = true, from = from, heading = 90.0).first().first()
        // Far enough that a slide of a few centimetres barely changes the bearing to chase.
        assertTrue("join $first too near", first.distance(from) >= MapSyncPlanner.JOIN_SHORT_M)
        val bearing = Math.toDegrees(atan2(first.y - from.y, first.x - from.x))
        assertTrue("turn ${turn(bearing, 90.0)} to face $first", turn(bearing, 90.0) < 135.0)
    }

    @Test fun withoutTheHeadingTheNearestPointStaysFirst() {
        val from = Point(2.0, 0.2)
        val first = MapSyncPlanner.joins(square, closed = true, from = from).first().first()
        assertEquals(0.2, first.distance(from), 1e-6)
    }

    @Test fun anUnwrappedHeadingGivesTheSameJoin() {
        val from = Point(2.0, 0.2)
        val wrapped = MapSyncPlanner.joins(square, closed = true, from = from, heading = 90.0).first().first()
        assertEquals(wrapped, MapSyncPlanner.joins(square, closed = true, from = from, heading = 90.0 - 3 * 360.0).first().first())
    }

    @Test fun aNearPointStraightAheadIsStillTaken() {
        val from = Point(2.0, 0.3)
        val first = MapSyncPlanner.joins(square, closed = true, from = from, heading = -90.0).first().first()
        assertEquals(0.3, first.distance(from), 0.15)
    }

    /** 2026-12-05 17:24: another start is the one the robot faces, away from the start already tried. */
    @Test fun anotherStartIsTheOneTheRobotFaces() {
        val square = listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 6.0), Point(0.0, 6.0))
        val from = Point(3.0, -2.0)
        // Facing east (0°): the start lies on the east part of the outline, not near the one tried at (3, 0).
        val east = MapSyncPlanner.otherStart(square, true, from, 0.0, { false }, listOf(Point(3.0, 0.0)))!!
        assertTrue(east.first().distance(Point(3.0, 0.0)) >= MapSyncPlanner.OTHER_START_M)
        assertTrue(east.first().x > 3.0)
        // Facing west: the west part.
        assertTrue(MapSyncPlanner.otherStart(square, true, from, 180.0, { false }, listOf(Point(3.0, 0.0)))!!.first().x < 3.0)
        // A passage has no other start.
        assertEquals(null, MapSyncPlanner.otherStart(square, false, from, 0.0, { false }, listOf(Point(3.0, 0.0))))
    }
}
