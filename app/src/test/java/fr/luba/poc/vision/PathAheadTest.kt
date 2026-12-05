package fr.luba.poc.vision

import fr.luba.poc.map.Point
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PathAheadTest {
    private val robot = Point(-10.17, 9.22)
    private val heading = 31.0
    /** Route of the 15:44 map sync from where the camera stopped the mower: along the carport, then turning right. */
    private val route = PathAhead.ahead(robot, listOf(Point(-9.83, 9.41), Point(-9.64, 9.53), Point(-9.46, 9.65), Point(-9.33, 9.86),
        Point(-9.21, 10.07), Point(-9.08, 10.27), Point(-8.96, 10.48)))

    /** 2026-12-05 15:44: the parked car on the left edge of the frame, the route going away from it. */
    @Test fun theParkedCarBesideTheRouteDoesNotStopIt() {
        val car = Detection("car", 0.54f, 0.00f, 0.00f, 0.29f, 0.62f)
        assertTrue(PathAhead.beside(car, robot, heading, 0.41, 0.2065, route))
    }

    @Test fun anObjectOnTheRouteStillStopsIt() {
        val car = Detection("car", 0.54f, 0.35f, 0.00f, 0.65f, 0.62f)
        assertFalse(PathAhead.beside(car, robot, heading, 0.41, 0.2065, route))
        // The same car on the left, with the route turning left into it.
        val left = PathAhead.ahead(robot, listOf(Point(-9.9, 9.38), Point(-10.0, 10.2)))
        assertFalse(PathAhead.beside(Detection("car", 0.54f, 0.00f, 0.00f, 0.29f, 0.62f), robot, heading, 0.41, 0.2065, left))
    }

    @Test fun withoutARouteEveryObjectAheadStops() {
        assertFalse(PathAhead.beside(Detection("car", 0.54f, 0.00f, 0.00f, 0.29f, 0.62f), robot, heading, 0.41, 0.2065, emptyList()))
    }

    @Test fun theRouteIsCutToTheLookAheadLength() {
        val long = PathAhead.ahead(Point(0.0, 0.0), listOf(Point(10.0, 0.0)))
        assertTrue(long.last().distance(Point(PathAhead.LOOK_M, 0.0)) < 1e-9)
    }
}
