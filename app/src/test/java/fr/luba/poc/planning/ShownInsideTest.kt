package fr.luba.poc.planning

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.simulation.SlideCell
import fr.luba.poc.simulation.SlideField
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
    /** 2026-12-22: an area enlarged on the phone after its sync; its added corner was left out of the passes. */
    @Test fun `edits not yet synced widen the shown outline the passes keep inside`() {
        // Zone 1 drawn 1 m taller than its placed points (a correction not synced); the planning outline has it too.
        val drawn = RobotMap(listOf(MapShape(1, 0, rect(0.0, 0.0, 5.0, 5.0)), MapShape(2, 0, rect(5.04, 0.0, 10.0, 4.0))), true, "BLE")
        val planning = RobotMap(listOf(MapShape(1, 0, rect(-0.2, -0.2, 5.1, 5.2)), MapShape(2, 0, rect(4.95, -0.2, 10.2, 4.2))), true, "BLE")
        val shown = ShownInside.edited(placed, drawn)
        assertEquals(drawn.shapes.first { it.id == 1L }.points, shown[1L])
        val cut = poly(ShownInside.map(planning, shown, outerOffsetM = 0.05).shapes.first { it.id == 1L }.points)
        assertEquals(4.95, cut.envelopeInternal.maxY, 0.01)
        // With the placed points alone the added metre is cut off again.
        val old = poly(ShownInside.map(planning, placed, outerOffsetM = 0.05).shapes.first { it.id == 1L }.points)
        assertEquals(3.95, old.envelopeInternal.maxY, 0.01)
    }

    /** Every cell of the test map measured, sliding at ([vx], [vy]) m/s. */
    private fun slides(vx: Double, vy: Double, weight: Double = 40.0) =
        SlideField((-2..12).flatMap { i -> (-2..6).map { j -> SlideCell(i, j, vx, vy, weight, 0L) } })
    private fun bounds(slides: SlideField, keep: List<List<Point>> = emptyList(), walls: List<List<Point>> = emptyList()) =
        ShownInside.map(map, placed, 0.05, slides, keep, halfWidthM = 0.2, wallLines = walls).shapes.map { poly(it.points).envelopeInternal }

    @Test fun `level edges let the centre come to 15 cm inside`() {
        // Chassis side 5 cm over the line (0.2 − 0.15), the lap margin of 0.05 taken by the planner.
        val (a, b) = bounds(slides(0.0, 0.0))
        assertEquals(-0.10, a.minX, 0.01); assertEquals(-0.10, a.minY, 0.01)
        assertEquals(10.10, b.maxX, 0.01); assertEquals(4.10, b.maxY, 0.01)
    }

    /** 2027-01-02, user: the fence was crossed because the ground slopes towards it. */
    @Test fun `an edge the robot slides towards keeps its margin`() {
        val (a, b) = bounds(slides(0.0, 0.02))
        assertEquals("downhill edge", 3.95, a.maxY, 0.01); assertEquals(3.95, b.maxY, 0.01)
        assertEquals("uphill edge", -0.10, a.minY, 0.01)
    }

    /** An unmapped gap enclosed by the areas: its edges follow the same rule, seen from the lawn. */
    @Test fun `round an enclosed gap, only the edges not slid towards`() {
        val lawn = factory.createPolygon(factory.createLinearRing(poly(rect(0.0, 0.0, 10.0, 10.0)).coordinates),
            arrayOf(factory.createLinearRing(poly(rect(3.0, 3.0, 7.0, 7.0)).coordinates)))
        val field = SlideField((-2..12).flatMap { i -> (-2..12).map { j -> SlideCell(i, j, 0.0, 0.02, 40.0, 0L) } })
        val gap = LevelEdges.stretches(lawn, field, emptyList()).filter { it.envelopeInternal.minX > 2.5 && it.envelopeInternal.maxX < 7.5 && it.envelopeInternal.minY > 2.5 }
        // Sliding up the map: towards the gap from below it (y = 3), away from it above (y = 7).
        assertTrue(gap.toString(), gap.isNotEmpty() && gap.all { it.envelopeInternal.minY > 3.4 })
        assertTrue(gap.toString(), gap.any { it.envelopeInternal.maxY > 6.9 })
    }

    @Test fun `no measurement or too little, usual margin`() {
        val usual = bounds(SlideField())
        assertEquals(usual, bounds(slides(0.0, 0.0, weight = 0.5)))
        assertEquals(0.05, usual[0].minX, 0.01)
    }

    @Test fun `a Danger border keeps its margin, a Wall lets the centre come to 5 cm, 15 cm when slid towards`() {
        val low = listOf(listOf(Point(-0.2, -0.2), Point(10.2, -0.2)))
        val (a, b) = bounds(slides(0.0, 0.0), keep = low)
        assertEquals(0.05, a.minY, 0.01); assertEquals(0.05, b.minY, 0.01)
        assertEquals(4.10, a.maxY, 0.01)
        val (c, _) = bounds(slides(0.0, 0.0), walls = low)
        assertEquals(-0.20, c.minY, 0.01); assertEquals(4.10, c.maxY, 0.01)
        assertEquals("slid towards", -0.10, bounds(slides(0.0, -0.02), walls = low)[0].minY, 0.01)
        assertEquals("not measured", -0.10, bounds(SlideField(), walls = low)[0].minY, 0.01)
        // The other edges keep theirs.
        assertEquals(0.05, bounds(SlideField(), walls = low)[0].minX, 0.01)
    }

    /** 2027-01-02, user: the narrow part of an area looks blocked, though the centre was driven along both its sides. */
    @Test fun `ground too narrow for the margin gets a lane inside the lines`() {
        // A 4 × 4 m area with an arm 0.5 m wide and 3 m long; planning outline 0.2 m wider.
        val lines = mapOf(1L to listOf(Point(0.0, 0.0), Point(4.0, 0.0), Point(4.0, 1.75), Point(7.0, 1.75), Point(7.0, 2.25), Point(4.0, 2.25), Point(4.0, 4.0), Point(0.0, 4.0)))
        val wide = RobotMap(listOf(MapShape(1, 0, listOf(Point(-0.2, -0.2), Point(4.2, -0.2), Point(4.2, 1.55), Point(7.2, 1.55), Point(7.2, 2.45),
            Point(4.2, 2.45), Point(4.2, 4.2), Point(-0.2, 4.2)))), true, "BLE")
        fun centres(danger: List<List<Point>>) = poly(ShownInside.map(wide, lines, 0.05, keepLines = danger, halfWidthM = 0.2).shapes.single().points).buffer(-0.249)
        val open = centres(emptyList())
        assertTrue("arm: ${open.envelopeInternal}", open.envelopeInternal.maxX > 6.7)
        assertTrue("one piece", open.numGeometries == 1)
        // Never outside the lines, nor closer to them than 10 cm.
        assertTrue(poly(lines.getValue(1L)).buffer(-0.09).contains(open))
        val danger = listOf(listOf(Point(4.0, 1.75), Point(7.0, 1.75)), listOf(Point(4.0, 2.25), Point(7.0, 2.25)))
        assertTrue("Danger along the arm", centres(danger).envelopeInternal.maxX < 4.5)
    }

    @Test fun `a zone missing from the drawn map keeps its placed points`() {
        assertEquals(placed, ShownInside.edited(placed, RobotMap(emptyList(), true, "BLE")))
    }
}
