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

    /**
     * 2026-12-25: the robot ignored the start of a passage recording 8 cm inside its own outline of an area, 30 cm inside
     * the placed points the phone keeps for it. The ends are measured on the robot's own outlines.
     */
    @Test fun passageEndsAreMeasuredOnTheRobotsOwnOutline() {
        val robot = RobotMap(listOf(square(1, 0.0, 5.0), square(2, 9.0, 14.0)), true, "test")
        val placed = fr.luba.poc.map.PlacedOutlines.over(robot, mapOf(2L to listOf(Point(8.7, -0.3), Point(14.3, -0.3), Point(14.3, 5.3), Point(8.7, 5.3))))
        val ends = listOf(Point(4.0, 2.5), Point(9.08, 2.5))
        assertNotNull(MapSyncPlanner.passageEndsOutside(placed, ends))
        assertEquals(setOf(1), MapSyncPlanner.riskyPassagePoints(placed, ends, emptyList()))
        // A refused start says why.
        assertNotNull(MapSyncPlanner.unstartedReason(placed, SyncKind.PASSAGE, Point(9.12, 2.5)))
        assertNull(MapSyncPlanner.unstartedReason(placed, SyncKind.PASSAGE, Point(11.0, 2.5)))
    }

    /**
     * 2026-12-25, user: an end in a narrow lobe of an area (closer than 40 cm to its sides) should sync when the passage
     * runs well into it. Measured along the passage: 1 m into a 0.5 m wide lobe is accepted; 22 cm into a wide area is not.
     */
    @Test fun anEndDeepInANarrowLobeIsAcceptedAndAShallowOneInAWideAreaIsNot() {
        // Area 9..14 wide, with a lobe 0.5 m wide (y 2.25..2.75) reaching west to x = 7.
        val lobed = MapShape(2, 0, listOf(Point(9.0, 0.0), Point(14.0, 0.0), Point(14.0, 5.0), Point(9.0, 5.0), Point(9.0, 2.75),
            Point(7.0, 2.75), Point(7.0, 2.25), Point(9.0, 2.25)), "lobed")
        val map = RobotMap(listOf(square(1, 0.0, 5.0), lobed), true, "test")
        val deep = listOf(Point(4.0, 2.5), Point(8.0, 2.5))
        assertNull(MapSyncPlanner.passageEndsOutside(map, deep))
        assertEquals(emptySet<Int>(), MapSyncPlanner.riskyPassagePoints(map, deep, emptyList()))
        val shallow = listOf(Point(4.0, 1.0), Point(9.22, 1.0))
        assertNotNull(MapSyncPlanner.passageEndsOutside(RobotMap(listOf(square(1, 0.0, 5.0), square(2, 9.0, 14.0)), true, "test"), shallow))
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
