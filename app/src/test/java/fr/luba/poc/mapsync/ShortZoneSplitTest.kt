package fr.luba.poc.mapsync

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-11, user: split off the part of a zone that the robot did not actually save. */
class ShortZoneSplitTest {
    // Placed: an L (6×6 square with a 6×2 arm). Robot: the square only.
    private val placed = listOf(Point(0.0, 0.0), Point(12.0, 0.0), Point(12.0, 2.0), Point(6.0, 2.0), Point(6.0, 6.0), Point(0.0, 6.0))
    private val robot = listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 6.0), Point(0.0, 6.0))

    private fun area(p: List<Point>) = kotlin.math.abs(p.indices.sumOf { i -> val a = p[i]; val b = p[(i + 1) % p.size]; a.x * b.y - b.x * a.y }) / 2

    @Test fun theMissingArmBecomesOnePartOverlappingTheZone() {
        val parts = MapSyncPlanner.splitParts(placed, robot)
        assertEquals(1, parts.size)
        val part = parts.single()
        // The arm (12 m²) plus the overlap into the square, within the placed outline.
        assertTrue(area(part) in 12.5..14.5)
        assertTrue(part.minOf { it.x } in 5.5..5.7)
        assertTrue(part.all { it.x in 5.5..12.01 && it.y in -0.01..2.5 })
    }

    @Test fun onlyZonesKeptShortAreListed() {
        val zone = MapShape(7L, 0, robot, "Back")
        val map = RobotMap(listOf(zone.copy(points = placed)), complete = true, mammotionShapes = listOf(zone))
        val shorts = MapSyncPlanner.shortZones(map, mapOf(7L to placed))
        assertEquals(listOf(7L), shorts.map { it.id })
        assertTrue(shorts.single().missingM2 in 11.0..13.0)
        // Robot slightly inside its points along the edges: no part.
        val close = robot.map { Point(it.x * 0.995 + 0.015, it.y * 0.995 + 0.015) }
        assertTrue(MapSyncPlanner.shortZones(map.copy(mammotionShapes = listOf(zone.copy(points = close))), mapOf(7L to robot)).isEmpty())
    }
}
