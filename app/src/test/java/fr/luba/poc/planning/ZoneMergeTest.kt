package fr.luba.poc.planning

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-06, user: adjacent selected zones "should be treated as a single area where possible". */
class ZoneMergeTest {
    private fun rect(x0: Double, x1: Double) = listOf(Point(x0, 0.0), Point(x1, 0.0), Point(x1, 4.0), Point(x0, 4.0))
    private val config = PlanningConfig(spacingM = 0.35, minimumCoverage = 0.65, boundary = BoundaryMeaning.RECORDED_TRACE)

    @Test fun `touching zones are joined, apart ones are not`() {
        // Recorded outlines of a shared edge 2 cm apart: adjacent.
        val map = RobotMap(listOf(MapShape(1, 0, rect(0.0, 5.0), "A"), MapShape(2, 0, rect(5.02, 10.0), "B"),
            MapShape(3, 0, rect(10.3, 14.0), "C")), true, "zones")
        val merged = requireNotNull(ZoneMerge.merge(PlanningRequest(map, listOf(1L, 2L, 3L), Point(1.0, 1.0))))
        assertEquals(1, merged.groups.size)
        assertEquals(listOf(1L, 2L), merged.groups.values.single())
        assertEquals("C stays apart, 30 cm away", 2, merged.request.zoneIds.size)
        assertTrue(3L in merged.request.zoneIds)
        assertNull(ZoneMerge.merge(PlanningRequest(map, listOf(1L, 3L), Point(1.0, 1.0))))
    }

    @Test fun `two adjacent zones are mowed with passes across their shared edge`() {
        val map = RobotMap(listOf(MapShape(1, 0, rect(0.0, 5.0), "A"), MapShape(2, 0, rect(5.0, 10.0), "B")), true, "zones")
        val request = PlanningRequest(map, listOf(1L, 2L), Point(1.0, 1.0), config = config.copy(orientation = fr.luba.poc.map.OrientationMode.MANUAL, manualAngleDeg = 0))
        val joined = RoutePlanning.coverage(request).preview
        assertFalse(joined.localOnly)
        assertEquals(listOf(1L, 2L), joined.zoneIds)
        assertEquals(joined.zoneIds.size, joined.zoneAngles.size)
        assertTrue("a pass crosses x = 5", joined.runs.any { run -> run.minOf { it.x } < 4.0 && run.maxOf { it.x } > 6.0 })
        // Each zone on its own, for comparison: about twice the passes, so twice the turns at their ends (the shared edge
        // strip, kept out of both zones by the margin, is mowed too when joined: the metres are about the same).
        val apart = RoutePlanning.coverage(request.copy(zoneIds = listOf(1L))).preview.runs.size + RoutePlanning.coverage(request.copy(zoneIds = listOf(2L), start = Point(6.0, 1.0))).preview.runs.size
        assertTrue("joined ${joined.runs.size} passes, apart $apart", joined.runs.size * 3 < apart * 2)
    }
}
