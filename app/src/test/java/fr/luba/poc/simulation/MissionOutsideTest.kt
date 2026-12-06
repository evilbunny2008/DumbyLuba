package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cutting outside the run in progress, greyed on the live map (user 2026-12-06: 42 % to 100 % showed the whole route). */
class MissionOutsideTest {
    // Three 10 m stripes, linked by a transit.
    private val edges = listOf(
        SimEdge(Point(0.0, 0.0), Point(10.0, 0.0), true), SimEdge(Point(10.0, 0.0), Point(10.0, 1.0), false),
        SimEdge(Point(10.0, 1.0), Point(0.0, 1.0), true), SimEdge(Point(0.0, 1.0), Point(0.0, 2.0), false),
        SimEdge(Point(0.0, 2.0), Point(10.0, 2.0), true))

    private fun length(paths: List<List<Point>>) = paths.sumOf { p -> p.zipWithNext().sumOf { (a, b) -> a.distance(b) } }

    @Test
    fun theWholeRouteLeavesNothingOut() =
        assertTrue(MissionOutside.of(edges, listOf(MissionSpan(PlanPos(0), PlanPos(edges.size)))).isEmpty())

    @Test
    fun aRangeStartingMidStripeGreysTheCuttingBeforeIt() {
        // Start 4 m into the second stripe.
        val out = MissionOutside.of(edges, listOf(MissionSpan(PlanPos(2, Point(6.0, 1.0)), PlanPos(edges.size))))
        assertEquals(14.0, length(out), 1e-9)
        assertEquals(Point(6.0, 1.0), out.last().last())
    }

    @Test
    fun aRangeStoppingEarlyGreysTheEndAndTransitsAreNeverGreyed() {
        val out = MissionOutside.of(edges, listOf(MissionSpan(PlanPos(0), PlanPos(2, Point(5.0, 1.0)))))
        assertEquals(15.0, length(out), 1e-9)
        assertTrue(out.flatten().none { it.y > 0.0 && it.y < 1.0 || it.y > 1.0 && it.y < 2.0 })
    }

    @Test
    fun aDeferredPortionStaysUngreyed() {
        val spans = listOf(MissionSpan(PlanPos(4), PlanPos(edges.size)), MissionSpan(PlanPos(0, Point(2.0, 0.0)), PlanPos(0, Point(4.0, 0.0))))
        assertEquals(30.0 - 10.0 - 2.0, length(MissionOutside.of(edges, spans)), 1e-9)
    }
}
