package fr.luba.poc.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-11, user: waypoint maps, when they exist, are shown and used (they are more accurate than the driven ones). */
class PlacedOutlinesPlanningTest {
    private fun area(p: List<Point>) = kotlin.math.abs(p.indices.sumOf { i -> val a = p[i]; val b = p[(i + 1) % p.size]; a.x * b.y - b.x * a.y }) / 2
    private val placed = listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 6.0), Point(0.0, 6.0))
    // The robot's outline: chassis side of the same drive, wobbly.
    private val wobbly = listOf(Point(-0.25, -0.15), Point(5.0, -0.3), Point(10.2, -0.2), Point(10.3, 3.0), Point(10.15, 6.25), Point(-0.2, 6.2), Point(-0.3, 3.0))

    @Test fun aKeptZonePlansOnItsWaypointsWidenedToTheChassisSide() {
        val map = RobotMap(listOf(MapShape(1L, 0, wobbly, "A"), MapShape(2L, 0, listOf(Point(20.0, 0.0), Point(22.0, 0.0), Point(22.0, 2.0)), "B")), complete = true)
        val planned = PlacedOutlines.planning(map, mapOf(1L to placed), halfWidthM = 0.2)
        val a = planned.shapes.first { it.id == 1L }.points
        // 10×6 grown by 0.2 m with round corners: ≈ 60 + 0.2×32 + π×0.04.
        assertTrue(area(a) in 66.3..66.6)
        assertTrue(a.all { it.x in -0.21..10.21 && it.y in -0.21..6.21 })
        assertEquals(map.shapes[1], planned.shapes.first { it.id == 2L })
    }

    @Test fun aZoneSavedShortKeepsTheRobotsOutline() {
        val half = listOf(Point(-0.2, -0.2), Point(5.0, -0.2), Point(5.0, 6.2), Point(-0.2, 6.2))
        val map = RobotMap(listOf(MapShape(1L, 0, half, "A")), complete = true)
        assertEquals(half, PlacedOutlines.planning(map, mapOf(1L to placed), halfWidthM = 0.2).shapes.single().points)
    }

    @Test fun noKeptZoneLeavesTheMapAsItIs() {
        val map = RobotMap(listOf(MapShape(1L, 0, wobbly, "A")), complete = true)
        assertSame(map, PlacedOutlines.planning(map, emptyMap(), halfWidthM = 0.2))
    }
}
