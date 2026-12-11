package fr.luba.poc.simulation

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.MapStation
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.obstacles.RobotEnvelope
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallClearanceTest {
    private val zone = MapShape(1, 0, listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 6.0), Point(0.0, 6.0)), "Area A")
    private val map = RobotMap(listOf(zone), complete = true)
    /** Wall along part of the bottom edge, ending at x = 5. */
    private val wall = listOf(Point(0.0, 0.0), Point(5.0, 0.0))
    private val robot = RobotEnvelope.YUKA_MINI
    private val planner = TrajectoryPlanner(map, robot.halfWidthM + 0.05, emptyList(), robot = robot, wallLines = listOf(wall))

    @Test fun aLinkGrazingTheEndOfAWallIsRefused() {
        // 0.3 m from the wall end, as the rolling join that hit the retaining wall.
        assertFalse(planner.wallClear(listOf(Point(2.0, 2.0), Point(5.0, 0.3), Point(8.0, 2.0))))
    }

    @Test fun aLinkKeepingItsDistanceFromTheWallIsAccepted() {
        assertTrue(planner.wallClear(listOf(Point(2.0, 2.0), Point(5.0, 1.0), Point(8.0, 2.0))))
    }

    @Test fun aLinkBetweenPassesAlongTheWallMayStayAsCloseAsItsEnds() {
        assertTrue(planner.wallClear(listOf(Point(1.0, 0.35), Point(1.5, 0.5), Point(2.0, 0.35))))
        assertFalse(planner.wallClear(listOf(Point(1.0, 0.35), Point(1.5, 0.2), Point(2.0, 0.35))))
    }

    @Test fun withoutWallEveryLinkIsClear() {
        val plain = TrajectoryPlanner(map, robot.halfWidthM + 0.05, emptyList(), robot = robot)
        assertTrue(plain.wallClear(listOf(Point(5.0, 0.1), Point(6.0, 0.1))))
    }

    @Test fun aMapReloadedFromTheCacheIsTheSameForPlanning() {
        val station = MapStation(Point(1.0, 1.0), 90.0, "observed")
        val live = RobotMap(listOf(zone), complete = true, source = "BLE map", station = station)
        val cached = RobotMap(listOf(zone), complete = true, source = "Local cache · BLE map", station = station)
        assertTrue(live.samePlanAs(cached))
        assertFalse(live.samePlanAs(cached.copy(shapes = listOf(zone.copy(points = zone.points.map { Point(it.x + 0.1, it.y) })))))
        assertFalse(live.samePlanAs(cached.copy(complete = false)))
    }
}
