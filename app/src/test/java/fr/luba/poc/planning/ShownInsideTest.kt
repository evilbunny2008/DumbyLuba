package fr.luba.poc.planning

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.GeometryFactory

/** 2026-12-15, user: the mower keeps going outside the mapped areas; the whole chassis should stay inside them. */
class ShownInsideTest {
    private val factory = GeometryFactory()
    private fun rect(x0: Double, y0: Double, x1: Double, y1: Double) = listOf(Point(x0, y0), Point(x1, y0), Point(x1, y1), Point(x0, y1))
    private fun poly(p: List<Point>) = factory.createPolygon((p + p.first()).map { Coordinate(it.x, it.y) }.toTypedArray())

    /** Two zones side by side, their placed outlines 4 cm apart at the seam; planning outlines half a chassis wider. */
    private val placed = mapOf(1L to rect(0.0, 0.0, 5.0, 4.0), 2L to rect(5.04, 0.0, 10.0, 4.0))
    private val map = RobotMap(listOf(MapShape(1, 0, rect(-0.2, -0.2, 5.1, 4.2)), MapShape(2, 0, rect(4.95, -0.2, 10.2, 4.2))), true, "BLE")

    @Test fun `outer edges move inside the shown outlines and the seam stays`() {
        val cut = ShownInside.map(map, placed, outerOffsetM = 0.05)
        val a = poly(cut.shapes.first { it.id == 1L }.points); val b = poly(cut.shapes.first { it.id == 2L }.points)
        // Outer edges: chassis side at 0.10 − 0.05 inside the shown line.
        assertEquals(0.05, a.envelopeInternal.minX, 0.01)
        assertEquals(0.05, a.envelopeInternal.minY, 0.01)
        assertEquals(3.95, b.envelopeInternal.maxY, 0.01)
        assertEquals(9.95, b.envelopeInternal.maxX, 0.01)
        // The seam between the two zones is not an outside edge: both still reach it.
        assertTrue("zone 1 to the seam: ${a.envelopeInternal.maxX}", a.envelopeInternal.maxX > 5.0)
        assertTrue("zone 2 to the seam: ${b.envelopeInternal.minX}", b.envelopeInternal.minX < 5.04)
    }

    @Test fun `nothing moves without placed outlines or when the margin already covers it`() {
        assertSame(map, ShownInside.map(map, emptyMap(), 0.05))
        assertSame(map, ShownInside.map(map, placed, 0.10))
    }
}
