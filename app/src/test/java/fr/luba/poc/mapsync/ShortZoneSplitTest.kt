package fr.luba.poc.mapsync

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-11, user: split off the part of a zone the robot did not save, along the user's own waypoints. */
class ShortZoneSplitTest {
    // Placed: a 6×6 square with a 6×2 arm, the arm's root marked by its own points. Robot: the square only.
    private val placed = listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(12.0, 0.0), Point(12.0, 2.0), Point(6.0, 2.0), Point(6.0, 6.0), Point(0.0, 6.0))
    private val robot = listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 6.0), Point(0.0, 6.0))

    @Test fun bothShapesAreMadeOfTheWaypointsOnly() {
        val (kept, parts) = MapSyncPlanner.waypointSplit(placed, robot)!!
        assertEquals(listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 2.0), Point(6.0, 6.0), Point(0.0, 6.0)), kept)
        assertEquals(listOf(listOf(Point(6.0, 0.0), Point(12.0, 0.0), Point(12.0, 2.0), Point(6.0, 2.0))), parts)
        assertTrue((kept + parts.flatten()).all { it in placed })
    }

    @Test fun noSplitWhenTheLineWouldLeaveTheZone() {
        // A U whose missing arm's neighbours face each other across the gap of the U.
        val u = listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 6.0), Point(8.0, 6.0), Point(8.0, 2.0), Point(2.0, 2.0), Point(2.0, 6.0), Point(0.0, 6.0))
        val left = listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 2.0), Point(2.0, 2.0), Point(2.0, 6.0), Point(0.0, 6.0))
        // Missing: (10,6), (8,6); neighbours (10,0)… the line (8,2)→(10,0) stays inside: allowed.
        assertTrue(MapSyncPlanner.waypointSplit(u, left) != null)
        val concave = listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 10.0), Point(9.0, 10.0), Point(5.0, 1.0), Point(1.0, 10.0), Point(0.0, 10.0))
        val bottom = listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 0.5), Point(0.0, 0.5))
        assertNull(MapSyncPlanner.waypointSplit(concave, bottom))
    }

    @Test fun onlyZonesKeptShortAreListed() {
        val zone = MapShape(7L, 0, robot, "Back")
        val map = RobotMap(listOf(zone.copy(points = placed)), complete = true, mammotionShapes = listOf(zone))
        val shorts = MapSyncPlanner.shortZones(map, mapOf(7L to placed))
        assertEquals(listOf(7L), shorts.map { it.id })
        assertEquals(1, shorts.single().parts.size)
        val close = robot.map { Point(it.x * 0.995 + 0.015, it.y * 0.995 + 0.015) }
        assertTrue(MapSyncPlanner.shortZones(map.copy(mammotionShapes = listOf(zone.copy(points = close))), mapOf(7L to robot)).isEmpty())
    }
}
