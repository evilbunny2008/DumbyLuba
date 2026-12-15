package fr.luba.poc.simulation

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.obstacles.RobotEnvelope
import org.junit.Assert.assertTrue
import org.junit.Test
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.geom.GeometryFactory

/**
 * 2026-12-15, user: on a return to the base the mower cut the corner and went out of bounds near the car. A strip
 * barely wider than the chassis (53 cm for 41 cm), its sides recorded as jagged waypoints, bending the same way at
 * both ends: the shortest path ran along its inner side, the chassis over the outline next to the car.
 */
class NarrowStripTransitTest {
    private val factory = GeometryFactory()
    private fun rect(x0: Double, y0: Double, x1: Double, y1: Double) = listOf(Point(x0, y0), Point(x1, y0), Point(x1, y1), Point(x0, y1))
    private fun polygon(points: List<Point>): Geometry =
        factory.createPolygon((points + points.first()).map { Coordinate(it.x, it.y) }.toTypedArray())

    @Test fun `a transit through a strip barely wider than the chassis keeps to its middle`() {
        val robot = RobotEnvelope.YUKA_MINI
        val width = 0.55
        // Sides recorded as waypoints 30 cm apart, 2 cm either way of the line.
        val bottom = (0..26).map { k -> Point(6.0 + k * 0.3 + (if (k == 26) 0.2 else 0.0), 3.0 - width / 2 + if (k % 2 == 0) 0.02 else -0.02) }
        val strip = bottom + bottom.reversed().map { Point(it.x, 6.0 - it.y) }
        // Lawns above both ends: the strip bends the same way at both, and the shortest path keeps to its upper side.
        val map = RobotMap(listOf(MapShape(1, 0, rect(3.0, 3.0 - width / 2, 6.0, 9.0)), MapShape(2, 0, strip),
            MapShape(3, 0, rect(14.0, 3.0 - width / 2, 17.0, 9.0))), true, "BLE")
        val routes = TrajectoryPlanner(map, robot.halfWidthM + 0.05, emptyList(), robot = robot, recordedBoundary = true)
        val path = routes.between(Point(4.5, 8.0), Point(15.5, 8.0))
        val outline = polygon(strip).boundary
        val offsets = path.zipWithNext().flatMap { (a, b) -> val n = maxOf(1, (a.distance(b) / 0.05).toInt())
            (0 until n).map { k -> Point(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n) } }
            .filter { it.x in 6.5..13.5 }
            .map { outline.distance(factory.createPoint(Coordinate(it.x, it.y))) }
        val worst = offsets.min()
        println("NARROW STRIP: closest %.3f m to a side (middle %.3f m)".format(worst, width / 2))
        // In the middle the chassis side is 7 cm inside the outline; along the side, the centre is 20.5 cm from it.
        assertTrue("closest $worst", worst >= width / 2 - 0.03)
    }

    /**
     * 2026-12-15, user: bumping the carport or house wall does not matter, bumping the car is the least desirable. The
     * lower side of the strip marked DANGER (the car): the transit keeps to the upper side (the wall) instead.
     */
    @Test fun `in a narrow strip with a danger side the transit keeps to the other side`() {
        val robot = RobotEnvelope.YUKA_MINI
        val width = 0.55
        val bottom = (0..26).map { k -> Point(6.0 + k * 0.3 + (if (k == 26) 0.2 else 0.0), 3.0 - width / 2 + if (k % 2 == 0) 0.02 else -0.02) }
        val strip = bottom + bottom.reversed().map { Point(it.x, 6.0 - it.y) }
        val map = RobotMap(listOf(MapShape(1, 0, rect(3.0, 3.0 - width / 2, 6.0, 9.0)), MapShape(2, 0, strip),
            MapShape(3, 0, rect(14.0, 3.0 - width / 2, 17.0, 9.0))), true, "BLE")
        val car = listOf(Point(6.0, 3.0 - width / 2), Point(14.0, 3.0 - width / 2))
        val routes = TrajectoryPlanner(map, robot.halfWidthM + 0.05, emptyList(), robot = robot, recordedBoundary = true, dangerLines = listOf(car))
        val path = routes.between(Point(4.5, 8.0), Point(15.5, 8.0))
        val carSide = factory.createLineString(car.map { Coordinate(it.x, it.y) }.toTypedArray())
        val fromCar = path.zipWithNext().flatMap { (a, b) -> val n = maxOf(1, (a.distance(b) / 0.05).toInt())
            (0 until n).map { k -> Point(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n) } }
            .filter { it.x in 6.5..13.5 }
            .map { carSide.distance(factory.createPoint(Coordinate(it.x, it.y))) }
        val closest = fromCar.min()
        println("NARROW STRIP, DANGER SIDE: closest %.3f m to the car side (middle %.3f m)".format(closest, width / 2))
        // Towards the far edge of the centre's ground: 6 cm more room on the car side than in the middle, less the jagging.
        assertTrue("closest $closest", closest >= width / 2 + 0.03)
    }
}
