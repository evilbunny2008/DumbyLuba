package fr.luba.poc.mapsync

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PassageEndsTest {
    private fun square(id: Long, x0: Double, x1: Double) = MapShape(id, 0, listOf(Point(x0, 0.0), Point(x1, 0.0), Point(x1, 5.0), Point(x0, 5.0)), "z$id")

    @Test fun aPassageBetweenTwoRobotZonesIsAccepted() {
        val map = RobotMap(listOf(square(1, 0.0, 5.0), square(2, 9.0, 14.0)), true, "test")
        assertNull(MapSyncPlanner.passageEndsOutside(map, listOf(Point(4.0, 2.5), Point(10.0, 2.5))))
    }

    @Test fun aPassageEndingInAnAreaTheRobotDoesNotHoldIsRefused() {
        val map = RobotMap(listOf(square(1, 0.0, 5.0)), true, "test")
        assertNotNull(MapSyncPlanner.passageEndsOutside(map, listOf(Point(4.0, 2.5), Point(10.0, 2.5))))
    }

    @Test fun aPassageEndingJustInsideAZoneEdgeIsRefused() {
        val map = RobotMap(listOf(square(1, 0.0, 5.0), square(2, 9.0, 14.0)), true, "test")
        assertNotNull(MapSyncPlanner.passageEndsOutside(map, listOf(Point(4.0, 2.5), Point(9.1, 2.5))))
    }

    @Test fun riskyPassagePointsAreTheShallowEndsAndThoseBesideASavedObstacle() {
        val map = RobotMap(listOf(square(1, 0.0, 5.0), square(2, 9.0, 14.0)), true, "test")
        val line = listOf(Point(4.0, 2.5), Point(7.0, 2.5), Point(9.1, 2.5))
        assertEquals(setOf(2), MapSyncPlanner.riskyPassagePoints(map, line, emptyList()))
        val pot = LocalObstacle("pot", ObstacleKind.values().first(), 5.5, 2.6, 0.2, 0.1)
        assertEquals(setOf(0, 1, 2), MapSyncPlanner.riskyPassagePoints(map, line, listOf(pot)))
        assertEquals(emptySet<Int>(), MapSyncPlanner.riskyPassagePoints(map, listOf(Point(4.0, 2.5), Point(10.0, 2.5)), emptyList()))
    }

    @Test fun progressOnAStraightPassageFollowsTheDistanceDriven() {
        val line = listOf(Point(0.0, 0.0), Point(10.0, 0.0))
        assertEquals(0.3, MapSyncPlanner.drivenShare(line, 1, Point(3.0, 0.1)), 1e-9)
        val loop = listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 10.0), Point(0.0, 10.0), Point(0.0, 0.0))
        // Near the closing corner, heading for the last point: not taken for the start.
        assertEquals(0.95, MapSyncPlanner.drivenShare(loop, 4, Point(0.0, 2.0)), 1e-9)
    }
}
