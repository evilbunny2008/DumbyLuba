package fr.luba.poc.simulation

import fr.luba.poc.history.CoverageGap
import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.GeometryFactory

/** 2026-12-15, user: after the mowing, as many missed spots as possible for the least battery ([SpotPickup]). */
class SpotPickupTest {
    private val factory = GeometryFactory()
    private fun gap(x0: Double, y0: Double, x1: Double, y1: Double): CoverageGap {
        val p = factory.createPolygon(arrayOf(Coordinate(x0, y0), Coordinate(x1, y0), Coordinate(x1, y1), Coordinate(x0, y1), Coordinate(x0, y0)))
        return CoverageGap(1L, p.area, Point((x0 + x1) / 2, (y0 + y1) / 2), p)
    }
    private val open: (Point, Point) -> Boolean = { _, _ -> true }

    @Test fun aStripGetsOnePassAlongItsLength() {
        val passes = SpotPickup.passes(gap(0.0, 0.0, 3.0, 0.15), 0, 0.16, 0.2, open)
        assertEquals(1, passes.size)
        val p = passes.single()
        assertTrue("pass ${p.meters} m", p.meters > 3.0)          // runs into the mowed grass at both ends
        assertEquals(0.0, p.points[0].y - p.points[1].y, 1e-6)    // along the strip
        assertTrue(p.areaM2 > 0.4)
    }

    @Test fun aWiderGapGetsSeveralPassesAndAnUnsafeOneIsShortened() {
        assertEquals(3, SpotPickup.passes(gap(0.0, 0.0, 2.0, 0.45), 0, 0.16, 0.2, open).size)
        val shortened = SpotPickup.passes(gap(0.0, 0.0, 3.0, 0.15), 0, 0.16, 0.2) { a, b -> maxOf(a.x, b.x) <= 2.5 && minOf(a.x, b.x) >= 0.5 }
        assertTrue(shortened.single().meters <= 2.0 + 1e-6)
        assertTrue(SpotPickup.passes(gap(0.0, 0.0, 3.0, 0.15), 0, 0.16, 0.2) { _, _ -> false }.isEmpty())
    }

    @Test fun theNearSpotsComeFirstAndTheBudgetStopsTheFarOnes() {
        val near = gap(1.0, -0.1, 3.0, 0.05); val far = gap(40.0, 20.0, 50.0, 20.15)
        val all = SpotPickup.plan(listOf(far, near), Point(0.0, 0.0), 0.0, 200.0, 0.16, 0.2, open)
        assertEquals(2, all.gaps)
        assertTrue(all.cuts.first().all { it.x < 5.0 })
        val tight = SpotPickup.plan(listOf(far, near), Point(0.0, 0.0), 0.0, 10.0, 0.16, 0.2, open)
        assertEquals(1, tight.gaps)
        assertTrue(tight.driveM <= 10.0)
    }

    @Test fun aTinySpotFarAwayIsNotWorthTheBattery() {
        val plan = SpotPickup.plan(listOf(gap(60.0, 60.0, 60.5, 60.1)), Point(0.0, 0.0), 0.0, 200.0, 0.16, 0.2, open)
        assertTrue(plan.cuts.isEmpty())
    }

    @Test fun theBudgetIsWhatTheBatteryLeavesAboveTheReturn() {
        assertEquals(0.0, SpotPickup.budgetM(25, 10.0, 15, 20, 0.05), 1e-9)         // 25 % left, 25 % needed home
        assertEquals(100.0, SpotPickup.budgetM(35, 10.0, 15, 20, 0.1), 1e-9)        // 10 points spare at 0.1 %/m
        assertEquals(SpotPickup.MAX_DRIVE_M, SpotPickup.budgetM(90, 10.0, 15, 20, 0.05), 1e-9)
        assertEquals(SpotPickup.UNMEASURED_DRIVE_M, SpotPickup.budgetM(null, null, 15, 20, null), 1e-9)
        assertEquals(0.0, SpotPickup.budgetM(18, null, 15, 20, null), 1e-9)                // below the low threshold
    }
}
