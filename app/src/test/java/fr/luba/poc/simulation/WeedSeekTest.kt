package fr.luba.poc.simulation

import fr.luba.poc.map.Geometry
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.planning.RoutePlanning
import fr.luba.poc.vision.WeedScan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Seek weeds" (2026-12-06): weed map, visit cuts and their order. */
class WeedSeekTest {
    private val square = listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 8.0), Point(0.0, 8.0))
    private val map = RobotMap(listOf(MapShape(1, 0, square, "Gravier")), true, "gravier")
    private val routes = RoutePlanning.navigation(map, RobotEnvelope.LUBA2.halfWidthM + 0.05, emptyList(), recordedBoundary = true)
    private fun weed(x: Double, y: Double, d: Double = 1.0, bearing: Double = 0.0, h: Double = 0.05) = WeedScan.Weed(Point(x, y), 0.05, h, d, bearing)

    @Test fun `sightings merge, closer ones weigh more, outside and short ones are dropped`() {
        val weeds = WeedSeek.WeedMap(listOf(square), listOf(listOf(Point(8.0, 6.0), Point(9.0, 6.0), Point(9.0, 7.0), Point(8.0, 7.0))), 0.02)
        assertEquals(1, weeds.add(listOf(weed(5.0, 5.0, d = 2.0, bearing = 10.0))))
        assertEquals("one sighting is not enough", 0, weeds.pending().size)
        weeds.add(listOf(weed(5.2, 5.0, d = 0.5, bearing = 80.0)))
        val spot = weeds.pending().single()
        assertTrue("closer sighting dominates: ${spot.at}", spot.at.x > 5.15)
        assertEquals(80.0, spot.bearingDeg, 1e-9)
        assertEquals(0.5, spot.bestDistanceM, 1e-9)
        // Outside the zone, in the no-go zone, too short: ignored.
        assertEquals(0, weeds.add(listOf(weed(12.0, 5.0), weed(8.5, 6.5), weed(3.0, 3.0, h = 0.01))))
        assertEquals(1, weeds.all.size)
        // Driven over: cut, no visit left.
        weeds.markCut(listOf(Point(5.15, 3.0), Point(5.15, 7.0)), 0.1)
        assertTrue(weeds.pending().isEmpty())
    }

    @Test fun `a visit cut lies along the sight line, longer for far sightings, clipped to the safe surface`() {
        val near = WeedSeek.Spot(Point(5.0, 4.0), 0.05, 0.05, 3, 0.4, 90.0)
        val c = requireNotNull(WeedSeek.cut(near, 90.0, routes::safe))
        assertEquals(5.0, c[0].x, 1e-9); assertEquals(5.0, c[1].x, 1e-9)
        assertTrue("driven towards +y", c[1].y > c[0].y)
        assertTrue(Geometry.distance(near.at, c[0], c[1]) < 1e-9)
        val far = near.copy(bestDistanceM = 2.0)
        val cf = requireNotNull(WeedSeek.cut(far, 270.0, routes::safe))
        assertTrue("longer: ${cf[0].distance(cf[1])}", cf[0].distance(cf[1]) > c[0].distance(c[1]))
        assertTrue("driven towards -y", cf[1].y < cf[0].y)
        // Near the border: shortened to stay on the safe surface; beyond it: no cut.
        val edge = requireNotNull(WeedSeek.cut(near.copy(at = Point(5.0, 7.3), bestDistanceM = 2.0), 90.0, routes::safe))
        assertTrue(routes.safe(edge[0], edge[1]))
        assertNull(WeedSeek.cut(near.copy(at = Point(5.0, 9.0)), 90.0, routes::safe))
    }

    @Test fun `visits go nearest first and one cut covering two weeds visits both`() {
        val spots = listOf(WeedSeek.Spot(Point(8.0, 2.0), 0.05, 0.05, 2, 1.0, 0.0), WeedSeek.Spot(Point(2.0, 2.0), 0.05, 0.05, 2, 1.0, 0.0),
            WeedSeek.Spot(Point(2.3, 2.0), 0.05, 0.05, 2, 1.0, 0.0), WeedSeek.Spot(Point(5.0, 6.0), 0.05, 0.05, 2, 1.0, 90.0))
        val cuts = WeedSeek.order(spots, Point(1.0, 2.0), 0.0, routes::safe)
        assertEquals("the two weeds 30 cm apart on one sight line share a cut", 3, cuts.size)
        assertTrue("nearest first", cuts[0].any { it.x < 3.0 })
        assertTrue(cuts.all { routes.safe(it[0], it[1]) })
        val preview = WeedSeek.visitPreview(cuts, fr.luba.poc.map.Preview(emptyList(), 0.0, 0, 0, zoneIds = listOf(1L), plannerLabel = WeedSeek.SCOUT_LABEL), 1)
        assertTrue(WeedSeek.isSeek(preview)); assertEquals(1, WeedSeek.round(preview)); assertTrue(preview.rollingLinks)
        assertEquals(0, WeedSeek.round(preview.copy(plannerLabel = WeedSeek.SCOUT_LABEL)))
        assertFalse(WeedSeek.isSeek(preview.copy(plannerLabel = "Référence")))
    }
}
