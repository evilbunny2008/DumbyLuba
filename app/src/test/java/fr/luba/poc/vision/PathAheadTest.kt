package fr.luba.poc.vision

import fr.luba.poc.map.Point
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Robot at the origin facing +x (its left is +y), Yuka mini: bumper 0.41 m ahead, half width 0.2065 m. */
class PathAheadTest {
    private val robot = Point(0.0, 0.0)
    private fun beside(d: Detection, route: List<Point>) = PathAhead.beside(d, robot, 0.0, 0.41, 0.2065, PathAhead.ahead(robot, route))
    /** A car filling the left fifth of the frame, near edge 0.65 m from the camera. */
    private val carLeft = Detection("car", 0.54f, 0.00f, 0.00f, 0.20f, 0.62f)

    @Test fun aCarOnTheLeftIsIgnoredWhenTheRouteTurnsRightAwayFromIt() {
        assertTrue(beside(carLeft, listOf(Point(0.6, 0.0), Point(1.6, -1.0))))
    }

    @Test fun theSameCarStopsTheRobotWhenTheRouteTurnsLeftIntoIt() {
        assertFalse(beside(carLeft, listOf(Point(0.6, 0.0), Point(1.6, 1.0))))
    }

    @Test fun anObjectStraightAheadAlwaysStops() {
        assertFalse(beside(Detection("car", 0.54f, 0.35f, 0.00f, 0.65f, 0.62f), listOf(Point(0.6, 0.0), Point(1.6, -1.0))))
    }

    /**
     * 2026-12-05 15:44: the parked car (box to 29 % of the width) is placed 0.28 m left of the robot's centre line, 7 cm
     * from its side, with the route bending left: still a stop with the camera geometry as estimated.
     */
    @Test fun theCarOf1544IsTooCloseByTheCameraEstimate() {
        assertFalse(beside(Detection("car", 0.54f, 0.00f, 0.00f, 0.29f, 0.62f), listOf(Point(0.83, 0.0), Point(1.69, 0.46))))
    }

    @Test fun withoutARouteEveryObjectAheadStops() {
        assertFalse(PathAhead.beside(carLeft, robot, 0.0, 0.41, 0.2065, emptyList()))
    }

    @Test fun theRouteIsCutToTheLookAheadLength() {
        val long = PathAhead.ahead(Point(0.0, 0.0), listOf(Point(10.0, 0.0)))
        assertTrue(long.last().distance(Point(PathAhead.LOOK_M, 0.0)) < 1e-9)
    }
}
