package fr.luba.poc.planning

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.Preview
import fr.luba.poc.map.RobotMap
import fr.luba.poc.map.TurnStyle
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.simulation.RollingLink
import kotlin.math.atan2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2027-01-02, user: gaps between two touching areas that more crossing over should fix ([SeamPasses]). */
class SeamPassesTest {
    /** Two areas 6 m wide meeting at a neck 1.5 m high, at x = 6. */
    private val a = MapShape(1, 0, listOf(Point(0.0, 0.0), Point(5.0, 0.0), Point(6.0, 1.25), Point(6.0, 2.75), Point(5.0, 4.0), Point(0.0, 4.0)))
    private val b = MapShape(2, 0, listOf(Point(6.0, 1.25), Point(7.0, 0.0), Point(12.0, 0.0), Point(12.0, 4.0), Point(7.0, 4.0), Point(6.0, 2.75)))
    private fun request(style: TurnStyle = TurnStyle.SWEEP, ids: List<Long> = listOf(1L, 2L)) = PlanningRequest(RobotMap(listOf(a, b), true, "test"), ids, Point(1.0, 1.0),
        config = PlanningConfig(cutWidthM = 0.19, spacingM = 0.1, boundary = BoundaryMeaning.RECORDED_TRACE, turnStyle = style), robot = RobotEnvelope.YUKA_MINI)
    /** Rows along y in each area, the last ones 45 cm before the neck. */
    private val plan = Preview(((3..55).map { it * 0.1 } + (65..117).map { it * 0.1 }).mapIndexed { i, x ->
        (1.65 - maxOf(0.0, 1.0 - kotlin.math.abs(x - 6.0)) * 1.25).let { half -> listOf(Point(x, 2 - half), Point(x, 2 + half)) }.let { if (i % 2 == 0) it else it.reversed() } } +
        // A last pass that ends in the open: the rows end facing a border.
        listOf(listOf(Point(11.0, 2.0), Point(8.5, 2.0))), 0.0, 90, 0)
    private fun heading(p: Point, q: Point) = Math.toDegrees(atan2(q.y - p.y, q.x - p.x))

    @Test fun `passes cross the join, each met by a rolling curve`() {
        val request = request(); val before = SeamPasses.left(request, plan).area
        val crossed = SeamPasses.added(request, plan); val added = crossed.cuttingPaths - plan.cuttingPaths.toSet()
        assertTrue("$before m2 left at the join", before > 0.3)
        assertTrue("left ${SeamPasses.left(request, crossed).area} of $before", SeamPasses.left(request, crossed).area < before * 0.5)
        assertTrue(added.toString(), added.any { p -> p.minOf { it.x } < 5.6 && p.maxOf { it.x } > 6.4 })
        assertEquals(plan.cuttingPaths, crossed.cuttingPaths - added.toSet())
        assertEquals(crossed.cuttingPaths.size, crossed.runs.size)
        val routes = PlanningTerrain(request).routes; val first = crossed.cuttingPaths.indexOf(added.first())
        crossed.cuttingPaths.subList(maxOf(0, first - 1), minOf(crossed.cuttingPaths.size, first + added.size + 1)).zipWithNext().forEach { (p, q) ->
            val out = heading(p[p.size - 2], p.last()); val into = heading(q[0], q[1])
            assertTrue("$p to $q", RollingLink.between(p.last(), out, q[0], into) { routes.pathSafe(it, out, into) } != null) }
    }

    @Test fun `nothing is added without a gap, for one area or out of Sweep`() {
        val whole = Preview((3..37).map { listOf(Point(0.3, it * 0.1), Point(11.7, it * 0.1)) }, 0.0, 0, 0)
        assertSame(whole, SeamPasses.added(request(), whole))
        assertSame(plan, SeamPasses.added(request(TurnStyle.LAWN), plan))
        assertSame(plan, SeamPasses.added(request(ids = listOf(1L)), plan))
    }

    /** 2027-01-02: a sliver of grass left at the join had a long area mowed across instead of along. */
    @Test fun `two long areas that touch each keep their own direction`() {
        val tall = MapShape(1, 0, listOf(Point(0.0, 0.0), Point(3.0, 0.0), Point(3.0, 9.0), Point(0.0, 9.0)))
        val wide = MapShape(2, 0, listOf(Point(3.0, 0.0), Point(12.0, 0.0), Point(12.0, 3.0), Point(4.0, 3.0), Point(3.0, 1.6)))
        val request = request().copy(map = RobotMap(listOf(tall, wide), true, "test"))
        val plan = RoutePlanning.coverage(request).preview
        fun off(angle: Int, from: Int) = ((angle - from) % 180 + 180) % 180
        fun near(angle: Int, to: Int) = minOf(off(angle, to), 180 - off(angle, to)) <= 15
        assertTrue("${plan.zoneAngles}", near(plan.zoneAngles[0], 90) && near(plan.zoneAngles[1], 0))
    }
}
