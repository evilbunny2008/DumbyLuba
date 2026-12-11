package fr.luba.poc.vision

import fr.luba.poc.map.Point
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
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

    /** Area A outline traced at 2026-12-05 19:33 (138 points, from the pilot log). */
    private val areaA = listOf(
        -2.40 to 17.81, -2.61 to 17.95, -2.82 to 18.08, -2.95 to 18.19, -3.09 to 18.30, -3.22 to 18.40, -3.11 to 18.62, -3.01 to 18.84,
        -2.90 to 19.06, -2.79 to 19.27, -2.68 to 19.49, -2.57 to 19.71, -2.46 to 19.93, -2.36 to 20.14, -2.25 to 20.36, -2.07 to 20.26,
        -1.90 to 20.16, -1.72 to 20.05, -1.55 to 19.95, -1.37 to 19.85, -1.25 to 19.80, -1.12 to 19.75, -0.95 to 19.86, -0.78 to 19.98,
        -0.60 to 20.09, -0.42 to 20.04, -0.53 to 19.88, -0.65 to 19.72, -0.77 to 19.56, -0.88 to 19.40, -0.88 to 19.20, -0.88 to 19.01,
        -0.74 to 18.84, -0.60 to 18.67, -0.46 to 18.50, -0.24 to 18.40, -0.03 to 18.29, 0.19 to 18.19, 0.41 to 18.08, 0.62 to 17.98,
        0.85 to 17.93, 1.08 to 17.88, 1.31 to 17.83, 1.49 to 17.70, 1.67 to 17.56, 1.85 to 17.43, 2.03 to 17.30, 2.21 to 17.16,
        2.38 to 17.03, 2.56 to 16.89, 2.74 to 16.76, 2.97 to 16.69, 3.21 to 16.62, 3.44 to 16.55, 3.67 to 16.48, 3.84 to 16.34,
        4.01 to 16.19, 4.19 to 16.05, 4.36 to 15.91, 4.53 to 15.77, 4.71 to 15.62, 4.87 to 15.48, 5.03 to 15.34, 5.18 to 15.20,
        5.34 to 15.06, 5.50 to 14.92, 5.71 to 14.79, 5.93 to 14.65, 6.14 to 14.52, 6.35 to 14.39, 6.54 to 14.25, 6.73 to 14.12,
        6.92 to 13.98, 7.11 to 13.84, 7.29 to 13.70, 7.39 to 13.51, 7.49 to 13.31, 7.59 to 13.12, 7.69 to 12.93, 7.79 to 12.73,
        7.89 to 12.54, 7.99 to 12.35, 8.06 to 12.11, 8.13 to 11.88, 8.20 to 11.64, 8.26 to 11.41, 8.08 to 11.34, 7.89 to 11.27,
        7.71 to 11.20, 7.63 to 11.22, 7.42 to 11.36, 7.21 to 11.49, 7.00 to 11.63, 6.79 to 11.77, 6.58 to 11.91, 6.37 to 12.04,
        6.17 to 12.18, 5.96 to 12.32, 5.75 to 12.46, 5.54 to 12.59, 5.33 to 12.73, 5.12 to 12.87, 4.91 to 13.00, 4.70 to 13.14,
        4.49 to 13.28, 4.29 to 13.42, 4.08 to 13.55, 3.87 to 13.69, 3.66 to 13.83, 3.45 to 13.97, 3.24 to 14.10, 3.03 to 14.24,
        2.82 to 14.38, 2.61 to 14.51, 2.41 to 14.65, 2.20 to 14.79, 1.99 to 14.93, 1.78 to 15.06, 1.57 to 15.20, 1.36 to 15.34,
        1.15 to 15.48, 0.94 to 15.61, 0.73 to 15.75, 0.52 to 15.89, 0.32 to 16.02, 0.11 to 16.16, -0.10 to 16.30, -0.31 to 16.44,
        -0.52 to 16.57, -0.73 to 16.71, -0.94 to 16.85, -1.15 to 16.99, -1.36 to 17.12, -1.56 to 17.26, -1.77 to 17.40, -1.98 to 17.53,
        -2.19 to 17.67, -2.40 to 17.81
    ).map { (x, y) -> Point(x, y) }
    /** The utility box at 19:33:50, read as a "suitcase" 69 %, close on the right. */
    private val meter = Detection("suitcase", 0.69f, 0.55f, 0.03f, 1.00f, 0.80f)

    /** 2026-12-05 19:33, user: the outline was drawn round the meter box; the camera stopped the recording at it. */
    @Test fun theUtilityBoxBesideAreaAsCornerLiesOutsideTheOutline() {
        for ((here, h) in listOf(Point(-2.395, 19.968) to 67.65, Point(-2.30, 20.12) to 66.0, Point(-2.155, 20.342) to 64.87))
            assertTrue("$here", PathAhead.outside(meter, here, h, 0.345, areaA))
    }

    @Test fun anObjectAheadInsideTheOutlineIsNotOutsideIt() {
        // Mid-zone, heading east: the box ahead lies inside the zone.
        assertFalse(PathAhead.outside(meter, Point(2.5, 15.8), 0.0, 0.345, areaA))
        assertFalse("no outline", PathAhead.outside(meter, Point(-2.395, 19.968), 67.65, 0.345, emptyList()))
    }

    /** Area from far behind the robot to [border] ahead (x), 10 m wide. */
    private fun areaTo(border: Double) = listOf(Point(-10.0, -5.0), Point(border, -5.0), Point(border, 5.0), Point(-10.0, 5.0))

    /**
     * 2026-12-11: a "car" placed 10 cm inside the border of the area the route crossed, the parked car standing just beyond
     * it. A vehicle in the band inside the border is beyond the map; deeper inside, or another kind, it still stops.
     */
    @Test fun aVehicleAtTheBorderOfTheAreasIsBeyondTheMap() {
        val quad = requireNotNull(PathAhead.ground(carLeft, robot, 0.0, 0.41))
        val nearX = quad.minOf { it.x }
        val farX = quad.maxOf { it.x }
        assertTrue(PathAhead.offMap(carLeft, robot, 0.0, 0.41, listOf(areaTo(nearX - 0.5))))
        assertTrue("near edge 10 cm inside the border", PathAhead.offMap(carLeft, robot, 0.0, 0.41, listOf(areaTo(nearX + 0.1))))
        assertFalse("well inside", PathAhead.offMap(carLeft, robot, 0.0, 0.41, listOf(areaTo(farX + 1.0))))
        assertFalse("not a vehicle", PathAhead.offMap(carLeft.copy(label = "suitcase"), robot, 0.0, 0.41, listOf(areaTo(nearX + 0.1))))
        assertFalse("no areas", PathAhead.offMap(carLeft, robot, 0.0, 0.41, emptyList()))
    }

    @Test fun areasTravelThroughTheFrame() {
        val areas = listOf(areaTo(3.0), areaTo(6.0))
        assertEquals(areas, PathAhead.decodeAreas(PathAhead.encodeAreas(areas)))
        assertTrue(PathAhead.decodeAreas("").isEmpty())
    }

    @Test fun pointsTravelThroughTheFrame() {
        val route = listOf(Point(-2.4, 19.97), Point(-2.25, 20.36))
        assertEquals(route, PathAhead.decode(PathAhead.encode(route)))
        assertTrue(PathAhead.decode("").isEmpty())
    }
}

