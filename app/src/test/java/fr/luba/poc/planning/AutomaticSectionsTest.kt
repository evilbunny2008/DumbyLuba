package fr.luba.poc.planning

import fr.luba.poc.map.CoverageMode
import fr.luba.poc.map.CoveragePlanner
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.OrientationMode
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.map.SweepOptions
import fr.luba.poc.map.TurnStyle
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2

/**
 * 2026-12-12, user: the automatic direction should also consider breaking areas into sections, and planning several
 * selected areas apart, when that gives long stretches rather than lots of turns.
 */
class AutomaticSectionsTest {
    /** L shape: a 20 × 6 m arm along x and a 6 × 14 m arm along y. */
    private val ell = listOf(Point(0.0, 0.0), Point(20.0, 0.0), Point(20.0, 6.0), Point(6.0, 6.0), Point(6.0, 20.0), Point(0.0, 20.0))

    /** Directions (0–179°) of the passes at least [min] long. */
    private fun directions(runs: List<List<Point>>, min: Double = 2.0) = runs.flatMap { it.zipWithNext() }
        .filter { (a, b) -> a.distance(b) >= min }
        .map { (a, b) -> ((Math.toDegrees(atan2(b.y - a.y, b.x - a.x)) % 180 + 180) % 180).let { if (it > 179.5) 0.0 else it } }

    private fun distinct(angles: List<Double>) = angles.fold(listOf<Double>()) { kept, a ->
        if (kept.any { abs(it - a) < 5 || abs(it - a) > 175 }) kept else kept + a }

    @Test(timeout = 600000) fun anLShapedAreaIsSplitIntoSectionsWithFewerTurns() {
        fun plan(sections: Boolean) = CoveragePlanner.plan(ell, emptyList(), 0.15, 0.6, CoverageMode.LINES, true, 0, 0,
            recordedBoundary = true, turnStyle = TurnStyle.LAWN, cutWidthM = 0.19, speedMps = 0.6,
            sweepOptions = SweepOptions((0 until 180 step 15).toList()), sections = sections)
        val single = plan(false)
        val split = plan(true)
        assertTrue("one direction without sections: ${distinct(directions(single.runs))}", distinct(directions(single.runs)).size == 1)
        assertTrue("two directions with sections: ${distinct(directions(split.runs))}", distinct(directions(split.runs)).size == 2)
        assertTrue("U-turns ${split.connectors} vs ${single.connectors}", split.connectors < single.connectors)
    }

    @Test(timeout = 900000) fun automaticPlansTheSectionsAndTheManualAngleDoesNot() {
        val zone = MapShape(1L, 0, ell, "Area A")
        fun plan(orientation: OrientationMode) = RoutePlanning.coverage(PlanningRequest(RobotMap(listOf(zone), true, "test"), listOf(1L), Point(3.0, 3.0),
            config = PlanningConfig(spacingM = 0.15, cutWidthM = 0.19, borderPasses = 0, noGoPasses = 0, boundary = BoundaryMeaning.RECORDED_TRACE,
                orientation = orientation, manualAngleDeg = 0, candidateBudget = 4, localSearchBudget = 8, turnStyle = TurnStyle.LAWN)))
        val automatic = plan(OrientationMode.AUTOMATIC)
        assertTrue(automatic.report?.selected?.diagnostics.toString(), !automatic.preview.localOnly)
        assertTrue("automatic: ${distinct(directions(automatic.preview.runs))} ${automatic.preview.runs.size} runs",
            distinct(directions(automatic.preview.runs)).size == 2)
        val manual = plan(OrientationMode.MANUAL)
        assertTrue("manual: ${distinct(directions(manual.preview.runs))}", distinct(directions(manual.preview.runs)).size == 1)
    }

    @Test(timeout = 900000) fun twoTouchingAreasAreEachMowedAlongTheirLength() {
        // The same L as two touching areas: an arm along x and an arm along y.
        val a = MapShape(1L, 0, listOf(Point(0.0, 0.0), Point(20.0, 0.0), Point(20.0, 6.0), Point(0.0, 6.0)), "Area A")
        val b = MapShape(2L, 0, listOf(Point(0.0, 6.0), Point(6.0, 6.0), Point(6.0, 20.0), Point(0.0, 20.0)), "Area B")
        val request = PlanningRequest(RobotMap(listOf(a, b), true, "test"), listOf(1L, 2L), Point(3.0, 3.0),
            config = PlanningConfig(spacingM = 0.15, cutWidthM = 0.19, borderPasses = 0, noGoPasses = 0, boundary = BoundaryMeaning.RECORDED_TRACE,
                candidateBudget = 4, localSearchBudget = 8, turnStyle = TurnStyle.LAWN))
        val chosen = RoutePlanning.coverage(request)
        assertTrue(chosen.report?.selected?.diagnostics.toString(), !chosen.preview.localOnly)
        // Each arm mowed along its length: along x for A, along y for B.
        assertTrue("angles ${chosen.preview.zoneAngles}", chosen.preview.zoneAngles.map { (it % 180 + 180) % 180 } == listOf(0, 90))
        // Planned apart on their own outlines the strip along the shared edge stays uncut; run over it, it is mowed.
        val own = RoutePlanning.calculate(request).selected
        val over = RoutePlanning.calculate(requireNotNull(ZoneMerge.overlapped(request, ZoneMerge.seamOverlapM(request.robot)))).selected
        assertTrue("coverage ${own.metrics?.coverage} -> ${over.metrics?.coverage}", over.metrics!!.coverage > own.metrics!!.coverage + 0.01)
    }
}

class CheaperApartTest {
    private fun candidate(score: Double, covered: Double, passes: Int, valid: Boolean = true): CandidateResult {
        val preview = fr.luba.poc.map.Preview(emptyList(), 0.0, 0, 0, passes = List(passes) { listOf(Point(0.0, it.toDouble()), Point(5.0, it.toDouble())) })
        val metrics = MissionMetrics(score, 0.0, 0, 0, 0.0, 0.0, 100.0, covered, 100.0 - covered, 0.0, 0.0, 0)
        return CandidateResult("c", if (valid) PlanStatus.VALIDATED_IN_MODEL else PlanStatus.PARTIAL_COVERAGE, preview, metrics, if (valid) score else null, emptyList())
    }

    @Test fun apartIsKeptWhenCheaperAndMowingNearlyAsMuchWithFewerTurns() {
        val config = PlanningConfig()
        assertTrue(CoverageEngine.cheaperApart(candidate(100.0, 97.0, 20), candidate(200.0, 98.0, 40), config))
        // Sweep: the strip between the areas is not given up for fewer turns.
        val sweep = config.copy(turnStyle = TurnStyle.SWEEP)
        assertTrue(!CoverageEngine.cheaperApart(candidate(100.0, 97.0, 20), candidate(200.0, 98.0, 40), sweep))
        assertTrue(CoverageEngine.cheaperApart(candidate(100.0, 98.0, 20), candidate(200.0, 98.0, 40), sweep))
        // More turns: only 0.2 point less grass allowed.
        assertTrue(!CoverageEngine.cheaperApart(candidate(100.0, 97.0, 50), candidate(200.0, 98.0, 40), config))
        // Dearer, or not validated: joined kept.
        assertTrue(!CoverageEngine.cheaperApart(candidate(300.0, 98.0, 20), candidate(200.0, 98.0, 40), config))
        assertTrue(!CoverageEngine.cheaperApart(candidate(100.0, 98.0, 20, valid = false), candidate(200.0, 98.0, 40), config))
    }
}
