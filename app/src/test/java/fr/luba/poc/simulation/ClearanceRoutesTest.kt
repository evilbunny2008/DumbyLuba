package fr.luba.poc.simulation

import fr.luba.poc.map.Geometry
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.obstacles.RobotEnvelope
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-10, user: transits ran too close to the edges and the front casters took the robot over them far too easily;
 * a few extra metres are better. Two areas joined by a 1.3 m neck along one side: the shortest transit grazes the
 * neck's corners at half a width from the outline, a caster robot's goes through the middle.
 */
class ClearanceRoutesTest {
    private val outline = listOf(Point(0.0, 0.0), Point(16.0, 0.0), Point(16.0, 6.0), Point(10.0, 6.0), Point(10.0, 1.3),
        Point(6.0, 1.3), Point(6.0, 6.0), Point(0.0, 6.0))
    private val map = RobotMap(listOf(MapShape(1, 0, outline, "A")), true, "neck")
    private val start = Point(3.0, 5.0)
    private val end = Point(13.0, 5.0)

    private fun clearance(p: Point) = (outline + outline[0]).zipWithNext().minOf { (a, b) -> Geometry.distance(p, a, b) }
    private fun samples(path: List<Point>) = path.zipWithNext().flatMap { (a, b) ->
        val n = maxOf(1, (a.distance(b) / 0.05).toInt()); (0..n).map { Point(a.x + (b.x - a.x) * it / n, a.y + (b.y - a.y) * it / n) } }
    private fun length(path: List<Point>) = path.zipWithNext().sumOf { (a, b) -> a.distance(b) }

    @Test fun casterTransitGoesThroughTheMiddleOfANeckForAFewMetresMore() {
        val yuka = TrajectoryPlanner(map, 0.0, emptyList(), robot = RobotEnvelope.YUKA_MINI, recordedBoundary = true)
        val path = yuka.between(start, end)
        val inNeck = samples(path).filter { it.x in 6.2..9.8 }
        assertTrue("through the neck", inNeck.isNotEmpty())
        val worst = inNeck.minOf(::clearance)
        // Middle of the neck: 0.65 m from both sides; the shortest path grazes a corner at half a width (0.2 m).
        assertTrue("centre in the neck at least 0.55 m from its sides: $worst", worst >= 0.55)
        // Away from the neck, at least the side gap the casters need wherever the room allows it.
        val roomy = samples(path).filter { (it.x < 5.0 || it.x > 11.0) && it.distance(start) > 1.0 && it.distance(end) > 1.0 }
        assertTrue("clear of the outline in the rooms: ${roomy.minOf(::clearance)}", roomy.minOf(::clearance) >= 0.6)
        val straight = 2 * Point(6.0, 1.1).distance(start) + 4.0
        assertTrue("a few metres longer at most: ${length(path)} vs $straight", length(path) <= straight + 6.0)
    }

    @Test fun robotsWithoutCastersKeepTheirTransits() {
        val luba = TrajectoryPlanner(map, 0.0, emptyList(), robot = RobotEnvelope.LUBA2, recordedBoundary = true)
        // Unchanged routing: no clearance grid built for them.
        assertTrue(luba.between(start, end).size >= 2)
        assertTrue(!TrajectoryPlanner.widerTransits(RobotEnvelope.LUBA2))
    }

    @Test fun costGrowsAgainstTheOutline() {
        val grid = requireNotNull(ClearanceRoutes.build(
            org.locationtech.jts.geom.GeometryFactory().createPolygon((outline + outline[0]).map { org.locationtech.jts.geom.Coordinate(it.x, it.y) }.toTypedArray()),
            org.locationtech.jts.geom.GeometryFactory().createPolygon((outline + outline[0]).map { org.locationtech.jts.geom.Coordinate(it.x, it.y) }.toTypedArray()).buffer(-0.2),
            CASTER_BORDER_CLEARANCE_M, 0.2))
        assertTrue(grid.weight(0.2) > 4.9 && grid.weight(0.75) == 1.0 && grid.weight(0.5) in 1.5..2.5)
        // A metre along the edge costs more than a metre in the open.
        assertTrue(grid.cost(listOf(Point(1.0, 0.25), Point(2.0, 0.25))) > 3 * grid.cost(listOf(Point(1.0, 3.0), Point(2.0, 3.0))))
    }
}
