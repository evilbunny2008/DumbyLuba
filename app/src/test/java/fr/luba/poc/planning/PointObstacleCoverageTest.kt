package fr.luba.poc.planning

import fr.luba.poc.map.Geometry
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-11-29: a clothes line pole saved as a point obstacle (radius 5 cm, margin 10 cm) in a 21 m² zone made every plan
 * "Route not validated: Residual area …". The robot centre keeps radius + margin + turning clearance from the obstacle,
 * but the coverage target only removed the obstacle disc: the ring the blades can never reach counted as unmowed, more
 * than the 5 % allowed on a small zone. The ring is now left out of the target, like the inset of the no-go zones.
 */
class PointObstacleCoverageTest {
    private val zone = MapShape(1L, 0, listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 3.5), Point(0.0, 3.5)), "Small lawn")

    private fun plan(obstacles: List<PlanningObstacle>, facingClearanceM: Double = 0.0): CandidateResult {
        val map = RobotMap(listOf(zone), true, "test")
        val seed = Geometry.plan(zone.points, emptyList(), spacing = 0.15, recordedBoundary = true)
        return RoutePlanning.calculate(PlanningRequest(map, listOf(zone.id), seed.cuttingPaths.first().first(), obstacles = obstacles,
            config = PlanningConfig(spacingM = 0.15, minimumCoverage = 0.95, boundary = BoundaryMeaning.RECORDED_TRACE,
                candidateBudget = 4, localSearchBudget = 8, facingObstacleClearanceM = facingClearanceM))).selected
    }

    @Test(timeout = 600000) fun smallPoleInASmallZoneStillValidates() {
        val pole = PlanningObstacle(Point(3.0, 1.75), 0.05 + 0.10)
        val result = plan(listOf(pole))
        assertTrue("${result.status}: ${result.diagnostics}", result.valid)
        assertEquals(0, result.metrics!!.geometricViolations)
        // The unreachable ring is out of the target: smaller than without the pole, by at least the cut-free disc.
        val bare = plan(emptyList())
        assertTrue(bare.valid)
        val keepOut = pole.radiusM + fr.luba.poc.obstacles.RobotEnvelope.LUBA2.turnClearanceM - PlanningConfig().cutWidthM / 2
        assertTrue("${bare.metrics!!.targetAreaM2} vs ${result.metrics.targetAreaM2}",
            bare.metrics.targetAreaM2 - result.metrics.targetAreaM2 >= Math.PI * keepOut * keepOut * 0.9)
    }

    @Test(timeout = 600000) fun passesComeUpToTheAvoidedAreaOfAThinPole() {
        // 2026-11-29: a 5 cm pole without margin kept the passes 67 cm away (the 0.6 m boundary margin applied to it)
        // instead of its avoided area (radius + turning clearance, 48 cm): 0.5 m² unmowed around it.
        val pole = PlanningObstacle(Point(3.0, 1.75), 0.05)
        val result = plan(listOf(pole))
        assertTrue("${result.status}: ${result.diagnostics}", result.valid)
        val avoided = pole.radiusM + fr.luba.poc.obstacles.RobotEnvelope.LUBA2.turnClearanceM
        val closest = result.mission.filter { it.cutting }.flatMap { it.path.zipWithNext() }
            .minOf { (a, b) -> Geometry.distance(pole.center, a, b) }
        assertTrue("closest pass $closest m, avoided area $avoided m", closest >= avoided - 1e-6 && closest <= avoided + 0.06)
    }

    /** 2026-12-01: the grass left in front of the pole by the turn clearance (1.2 m) made the route "not validated". */
    @Test(timeout = 600000) fun turnClearanceInFrontOfAPoleStillValidates() {
        val pole = PlanningObstacle(Point(3.0, 1.75), 0.1 + 0.4)
        val result = plan(listOf(pole), facingClearanceM = 1.2)
        assertTrue("${result.status}: ${result.diagnostics}", result.valid)
        val plain = plan(listOf(pole))
        assertTrue("target ${result.metrics!!.targetAreaM2} vs ${plain.metrics!!.targetAreaM2}",
            result.metrics.targetAreaM2 < plain.metrics.targetAreaM2 - 0.1)
    }
}
