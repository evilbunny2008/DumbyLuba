package fr.luba.poc.planning

import fr.luba.poc.map.CoveragePlanner
import fr.luba.poc.map.Geometry
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.OrientationMode
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.obstacles.RobotEnvelope
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-12: two small areas with WALL sides and no border lap were refused ("Residual area 1.6 m²", "1.8 m²"). Pass
 * ends keep a pivot radius from a wall ([CoveragePlanner.wallKeptM]), so the strip along it is never mowed, but the
 * coverage target still counted it. Without a border lap that strip is now left out of the target, like the ring around
 * a point obstacle.
 */
class WallCoverageTest {
    private val robot = RobotEnvelope.YUKA_MINI
    private val zone = MapShape(1L, 0, listOf(Point(0.0, 0.0), Point(4.0, 0.0), Point(4.0, 3.0), Point(0.0, 3.0)), "Area A")
    /** Walls along the south and west sides, across the passes. */
    private val walls = listOf(listOf(Point(0.0, 3.0), Point(0.0, 0.0), Point(4.0, 0.0)))

    private fun plan(borderPasses: Int, wallLines: List<List<Point>>): CandidateResult {
        val map = RobotMap(listOf(zone), true, "test")
        return RoutePlanning.calculate(PlanningRequest(map, listOf(zone.id), Point(2.0, 1.5), robot = robot,
            config = PlanningConfig(spacingM = 0.1, cutWidthM = 0.19, minimumCoverage = 0.95, borderPasses = borderPasses, noGoPasses = 0,
                boundary = BoundaryMeaning.RECORDED_TRACE, orientation = OrientationMode.MANUAL, manualAngleDeg = 60,
                candidateBudget = 4, localSearchBudget = 8),
            borders = emptyList(), dangerLines = emptyList(), wallLines = wallLines)).selected
    }

    @Test(timeout = 600000) fun aSmallAreaWithWallsAndNoBorderLapStillValidates() {
        Geometry.useRobot("Yuka-MN")
        try {
            val walled = plan(0, walls)
            assertTrue("${walled.status}: ${walled.diagnostics}", walled.valid)
            // The strip along the walls is out of the target, by about its length times its unreachable width.
            val bare = plan(0, emptyList())
            assertTrue(bare.valid)
            val strip = 7.0 * (CoveragePlanner.wallKeptM(robot) - 0.5)
            assertTrue("${bare.metrics!!.targetAreaM2} vs ${walled.metrics!!.targetAreaM2}",
                bare.metrics.targetAreaM2 - walled.metrics.targetAreaM2 >= strip)
            // With a border lap along the walls the strip stays in the target: the lap mows it.
            val lapped = plan(1, walls)
            assertTrue("${lapped.metrics?.targetAreaM2} vs ${walled.metrics.targetAreaM2}",
                lapped.metrics!!.targetAreaM2 > walled.metrics.targetAreaM2)
        } finally {
            Geometry.useRobot(null)
        }
    }
}
