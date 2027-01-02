package fr.luba.poc.simulation

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.obstacles.RobotEnvelope
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2027-01-02, user: the mower fits through the narrow part, it only transits there; the problem is when it pivots. */
class NarrowRunsTest {
    private val robot = RobotEnvelope.YUKA_MINI
    /** Two lawns 3 m apart joined by a neck 0.6 m wide at the top and by a wide way round at the bottom. */
    private val outline = listOf(Point(0.0, 0.0), Point(11.0, 0.0), Point(11.0, 20.0), Point(7.0, 20.0), Point(7.0, 18.3), Point(4.0, 18.3),
        Point(4.0, 20.0), Point(0.0, 20.0))
    private val wall = listOf(Point(4.0, 3.0), Point(7.0, 3.0), Point(7.0, 17.7), Point(4.0, 17.7))
    private fun planner(danger: List<List<Point>> = emptyList()) = TrajectoryPlanner(RobotMap(listOf(MapShape(1, 0, outline)), true, "test"),
        robot.halfWidthM + 0.05, listOf(wall), robot = robot, recordedBoundary = true, dangerLines = danger)
    private val from = Point(2.0, 16.0); private val to = Point(9.0, 16.0)
    private fun length(p: List<Point>) = p.zipWithNext().sumOf { (a, b) -> a.distance(b) }

    @Test fun `a transit takes the narrow part in one straight line`() {
        val path = planner().between(from, to)
        assertTrue("through the neck: $path", length(path) < 12.0)
        // No corner where the chassis could not pivot: none between the two lawns.
        assertTrue(path.toString(), path.none { it.x > 4.0 && it.x < 7.0 })
        val crossing = path.zipWithNext().single { (a, b) -> a.x < 4.0 && b.x > 7.0 }
        assertTrue("middle of the neck: $crossing", listOf(crossing.first, crossing.second).all { abs(it.y - 18.0) < 0.3 })
        assertEquals(path.reversed(), planner().between(to, from))
    }

    @Test fun `a Danger border beside the narrow part sends it the long way`() {
        val path = planner(listOf(listOf(Point(4.0, 18.3), Point(7.0, 18.3)))).between(from, to)
        assertTrue("the long way: $path", path.any { it.y < 3.0 })
    }

    @Test fun `a neck slightly bent is crossed with one gentle bend, a sharper one is not`() {
        fun neck(shift: Double): RobotMap = RobotMap(listOf(MapShape(1, 0, listOf(Point(0.0, 15.0), Point(4.0, 15.0), Point(4.0, 17.74), Point(5.5, 17.74), Point(7.0, 17.74 + shift),
            Point(7.0, 15.0), Point(11.0, 15.0), Point(11.0, 20.0), Point(7.0, 20.0), Point(7.0, 18.26 + shift), Point(5.5, 18.26), Point(4.0, 18.26), Point(4.0, 20.0), Point(0.0, 20.0)))), true, "test")
        fun runs(shift: Double): List<NarrowRuns.Run> {
            val f = org.locationtech.jts.geom.GeometryFactory(); val p = neck(shift).shapes.single().points
            val ground = f.createPolygon((p + p.first()).map { org.locationtech.jts.geom.Coordinate(it.x, it.y) }.toTypedArray())
            return NarrowRuns.of(ground, ground.buffer(-robot.halfWidthM), robot)
        }
        assertEquals(2, runs(0.0).single().path.size)
        val bent = runs(0.25).single().path
        assertEquals(bent.toString(), 3, bent.size)
        assertTrue("too sharp to roll through", runs(1.2).isEmpty())
    }
}
