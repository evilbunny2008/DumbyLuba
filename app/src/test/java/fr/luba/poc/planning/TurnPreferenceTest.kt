package fr.luba.poc.planning

import fr.luba.poc.map.Point
import fr.luba.poc.map.Preview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-10, user: the automatic direction should prefer the directions with the least turns. */
class TurnPreferenceTest {
    private fun preview(passes: Int) = Preview(emptyList(), 0.0, 0, 0, passes = List(passes) { listOf(Point(0.0, it.toDouble()), Point(5.0, it.toDouble())) })
    private fun candidate(passes: Int, coverage: Double) = CandidateResult("c", PlanStatus.PARTIAL_COVERAGE, preview(passes),
        MissionMetrics(0.0, 0.0, 0, 0, 0.0, 0.0, 100.0, coverage * 100, 100 - coverage * 100, 0.0, 0.0, 0), null, emptyList())

    @Test fun fewerTurnsAllowALittleMoreUncutGrass() {
        // Replayed area: 41 passes at 98.4 % against the reference's 67 passes at 99.1 %.
        assertTrue(TurnPreference.fewer(preview(41), preview(67)))
        assertEquals(TurnPreference.COVERAGE_TOLERANCE, TurnPreference.tolerance(true), 1e-12)
        assertEquals(TurnPreference.DEFAULT_TOLERANCE, TurnPreference.tolerance(false), 1e-12)
        assertFalse("more turns: the usual 0.2 point", TurnPreference.fewer(preview(71), preview(68)))
        assertFalse("no passes known: unchanged", TurnPreference.fewer(preview(0), preview(10)))
    }

    @Test fun neitherCoversEnoughTheOneWithFewerTurnsStaysWhenItMowsNearlyAsMuch() {
        assertTrue(TurnPreference.keep(candidate(6, 0.8005), candidate(9, 0.8103)))
        assertFalse("much less mowed", TurnPreference.keep(candidate(6, 0.70), candidate(9, 0.81)))
        assertFalse("more turns", TurnPreference.keep(candidate(9, 0.81), candidate(6, 0.80)))
    }
}
