package fr.luba.poc.map

import fr.luba.poc.obstacles.ObstacleDisc
import fr.luba.poc.obstacles.RobotEnvelope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Sweep pattern: passes bent round a small obstacle ([ObstacleBend]) instead of stopping at its turning reserve.
 * 2026-12-10: a 10 cm clothes line pole in the middle of an area cut it into 14 cells, planned with 55 pivots.
 */
class ObstacleBendTest {
    @After fun reset() = Geometry.useRobot(null)

    private val yuka = RobotEnvelope.YUKA_MINI
    /** Planner disc of a 10 cm pole with the 12 cm planning margin: turning reserve included. */
    private fun pole(x: Double = 0.0, y: Double = 0.0) = ObstacleDisc(x, y, 0.22 + yuka.turnClearanceM)

    private fun heading(a: Point, b: Point) = Math.toDegrees(atan2(b.y - a.y, b.x - a.x))
    private fun turn(a: Point, b: Point, c: Point) = abs(((heading(b, c) - heading(a, b)) + 540) % 360 - 180)

    /** Chassis outline of the planner round the pole's margin (+ the gap), as the planner checks it. */
    private fun clears(path: List<Point>, disc: ObstacleDisc = pole()): Boolean {
        val free = org.locationtech.jts.geom.GeometryFactory().let { f ->
            f.toGeometry(org.locationtech.jts.geom.Envelope(disc.x - 20, disc.x + 20, disc.y - 20, disc.y + 20))
                .difference(f.createPoint(org.locationtech.jts.geom.Coordinate(disc.x, disc.y)).buffer(ObstacleBend.exclusionM(disc, yuka) + ObstacleBend.SIDE_GAP_M - 1e-3, 32))
        }
        return TrajectoryEnvelope(free, yuka).pathCollision(path) == null
    }

    @Test fun passRollsRoundThePoleOnItsOwnSideAsCloseAsTheChassisAllows() {
        val disc = pole()
        // 2026-12-10, user: a 41 cm wide mower should not keep 0.7 m from a 10 cm pole when it drives past it.
        // 2026-12-20, user: with a 0 margin the mower should come right up to the obstacle: no side gap on a straight pass.
        assertEquals("side clearance", 0.22 + yuka.halfWidthM + ObstacleBend.STRAIGHT_GAP_M, ObstacleBend.sideRadiusM(disc, yuka), 1e-9)
        for (lateral in listOf(0.0, 0.1, -0.3)) {
            val radius = ObstacleBend.bendRadiusM(disc, lateral, yuka)
            // 2026-12-10: 5 cm of drift room was not enough on the robot (17 cm drift on the bend): 20 cm; 0 since 2026-12-20 (user).
            assertTrue("inside the turning reserve plus the drift room at lateral $lateral: $radius",
                radius < 0.22 + yuka.turnClearanceM + ObstacleBend.SIDE_GAP_M - 0.05)
            assertTrue("one step tighter would not clear", radius >= ObstacleBend.sideRadiusM(disc, yuka) - 1e-9)
            val a = Point(-3.0, lateral); val b = Point(3.0, lateral)
            val path = requireNotNull(ObstacleBend.bend(a, b, listOf(disc), yuka)) { "lateral $lateral" }
            assertEquals(a, path.first()); assertEquals(b, path.last())
            assertTrue("bent", path.size > 2)
            assertTrue("chassis clear at lateral $lateral", clears(path))
            path.zipWithNext().forEach { (p, q) -> assertTrue("centre at the bend radius", Geometry.distance(Point(0.0, 0.0), p, q) >= radius - 2e-3) }
            // Smooth: no vertex turns more than one arc step (no pivot), and every arc is at least the follow radius.
            path.zipWithNext().zipWithNext().forEach { (pq, qr) -> assertTrue(turn(pq.first, pq.second, qr.second) <= TurnOptimizer.ARC_STEP_DEGREES + 0.5) }
            assertEquals(0, PivotCount.of(path))
            // On the side the pass was on (straight through the centre: the left).
            val side = if (lateral >= 0) 1.0 else -1.0
            assertTrue(path.all { it.y * side >= -1e-9 })
        }
    }

    @Test fun passClearOfTheBendRadiusStaysStraight() {
        val disc = pole()
        val far = ObstacleBend.sideRadiusM(disc, yuka) + 0.01
        assertEquals(listOf(Point(-3.0, far), Point(3.0, far)), ObstacleBend.bend(Point(-3.0, far), Point(3.0, far), listOf(disc), yuka))
    }

    @Test fun noBendTooCloseToAPassEndOrWherePassEndsWouldPivotInTheReserve() {
        val disc = pole()
        // The bend would start less than the lead after the pass start.
        assertNull(ObstacleBend.bend(Point(-0.75, 0.1), Point(3.0, 0.1), listOf(disc), yuka))
        // A pass that does not need bending but ends inside the turning reserve.
        assertNull(ObstacleBend.bend(Point(-3.0, 0.9), Point(0.0, 0.6), listOf(disc), yuka))
        assertNotNull(ObstacleBend.bend(Point(-3.0, 0.1), Point(3.0, 0.1), listOf(disc), yuka))
    }

    @Test fun onlySmallObstaclesAreBentRound() {
        assertTrue(ObstacleBend.eligible(pole(), yuka))
        assertTrue(!ObstacleBend.eligible(ObstacleDisc(0.0, 0.0, 0.5 + yuka.turnClearanceM), yuka))
    }

    /** A 6 × 6 m square with the pole in the middle: one cell with the Sweep pattern, the passes rolling round the pole. */
    @Test fun sweepKeepsTheAreaInOneCellRoundAPoleOtherStylesStillCutThePasses() {
        Geometry.useRobot("Yuka-MN")
        val square = listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 6.0), Point(0.0, 6.0))
        val disc = ObstacleDisc(3.0, 3.0, 0.22 + yuka.turnClearanceM)
        fun plan(style: TurnStyle) = CoveragePlanner.plan(square, emptyList(), 0.12, 0.6, CoverageMode.LINES, true, 0, 0,
            obstacles = listOf(disc), robot = yuka, recordedBoundary = true, turnStyle = style, cutWidthM = 0.19, speedMps = 0.6)
        val sweep = plan(TurnStyle.SWEEP)
        val fast = plan(TurnStyle.FAST)
        val centre = Point(disc.x, disc.y)
        fun closest(p: Preview) = p.runs.minOf { run -> run.zipWithNext().minOf { (a, b) -> Geometry.distance(centre, a, b) } }
        assertEquals("one cell", 1, sweep.runCellIds.distinct().size)
        // Within one pass spacing (0.12 m) of the side distance: the nearest straight pass depends on where the rows fall.
        assertTrue("passes roll close round the pole: ${closest(sweep)}", closest(sweep) < ObstacleBend.sideRadiusM(disc, yuka) + 0.12)
        assertTrue("chassis side clear: ${closest(sweep)}", closest(sweep) >= ObstacleBend.sideRadiusM(disc, yuka) - 2e-3)
        assertTrue("cells either side of the pole without the Sweep pattern", fast.runCellIds.distinct().size > 1)
        val pivots = { p: Preview -> PivotCount.of(p) + 2 * (p.runs.size - 1) }
        assertTrue("fewer pivots: ${pivots(sweep)} vs ${pivots(fast)}", pivots(sweep) < pivots(fast))
    }
}
