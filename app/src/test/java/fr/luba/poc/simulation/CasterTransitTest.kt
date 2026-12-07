package fr.luba.poc.simulation

import fr.luba.poc.map.Geometry
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.planning.RoutePlanning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Front-caster robot (Yuka mini) in transit: wider berth from the outline and corners, walls kept further away, at the
 * cost of a slightly longer route; the LUBA keeps its usual transits.
 */
class CasterTransitTest {
    /** Square lawn with a 1.6 m wide strip leaving its bottom right: the inside corner is at (6, 1.6). */
    private val lawn = MapShape(1, 0, listOf(Point(0.0, 0.0), Point(12.0, 0.0), Point(12.0, 1.6), Point(6.0, 1.6),
        Point(6.0, 6.0), Point(0.0, 6.0)), "Lawn")
    private val map = RobotMap(listOf(lawn), true, "test")
    private val corner = Point(6.0, 1.6)
    /** Retaining blocks along the top of the strip, from the inside corner. */
    private val wall = listOf(Point(6.0, 1.6), Point(12.0, 1.6))
    private val start = Point(2.5, 4.5)
    private val end = Point(11.0, 0.8)

    private fun planner(robot: RobotEnvelope, walls: List<List<Point>> = emptyList()) =
        RoutePlanning.navigation(map, robot.halfWidthM + 0.05, emptyList(), robot = robot, wallLines = walls)

    private fun cornerDistance(path: List<Point>) = path.zipWithNext().minOf { (a, b) -> Geometry.distance(corner, a, b) }
    private fun length(path: List<Point>) = path.zipWithNext().sumOf { (a, b) -> a.distance(b) }

    @Test fun `caster robot takes the inside corner wide`() {
        val luba = planner(RobotEnvelope.LUBA2).between(start, end)
        val yuka = planner(RobotEnvelope.YUKA_MINI).between(start, end)
        assertTrue("wider than the usual transit: ${cornerDistance(yuka)} vs ${cornerDistance(luba)}", cornerDistance(yuka) > cornerDistance(luba) + 0.1)
        assertTrue("front corner sweep clears the corner: ${cornerDistance(yuka)}", cornerDistance(yuka) >= RobotEnvelope.YUKA_MINI.turnClearanceM + 0.1)
        assertTrue("only slightly longer", length(yuka) <= TrajectoryPlanner.CASTER_DETOUR_FACTOR * length(luba) + TrajectoryPlanner.CASTER_DETOUR_M)
    }

    @Test fun `caster robot keeps away from a wall in a narrow strip`() {
        val yuka = planner(RobotEnvelope.YUKA_MINI, listOf(wall)).between(start, end)
        val inStrip = yuka.zipWithNext().flatMap { (a, b) -> (0..10).map { i -> Point(a.x + (b.x - a.x) * i / 10, a.y + (b.y - a.y) * i / 10) } }
            .filter { it.x in 7.0..10.5 }
        assertTrue(inStrip.isNotEmpty())
        val limit = 1.6 - RobotEnvelope.YUKA_MINI.halfWidthM - TrajectoryPlanner.WALL_TRANSIT_MARGIN_M + 1e-6
        assertTrue("centre at least half a width + margin from the wall: ${inStrip.maxOf { it.y }}", inStrip.all { it.y <= limit })
    }

    @Test fun `LUBA transits are unchanged by walls`() {
        assertEquals(planner(RobotEnvelope.LUBA2).between(start, end), planner(RobotEnvelope.LUBA2, listOf(wall)).between(start, end))
    }
}
