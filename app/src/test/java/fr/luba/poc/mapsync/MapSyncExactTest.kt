package fr.luba.poc.mapsync

import fr.luba.poc.map.Geometry
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-05: a zone edge placed by dropping its points on the mower is driven along the points themselves. */
class MapSyncExactTest {
    @After fun reset() = Geometry.useRobot(null)

    /** Mower-centre outline of a 4 m channel the mower drove 0.38 m apart on its two sides: no room for an inset. */
    private val channel = listOf(Point(0.0, 0.0), Point(4.0, 0.0), Point(4.0, 0.38), Point(0.0, 0.38))

    @Test fun theInsetTraceRefusesTheMowerPlacedChannel() {
        Geometry.useRobot("Yuka-MNLKJ5Z6")
        assertThrows(IllegalArgumentException::class.java) { MapSyncPlanner.trace(SyncKind.ZONE, channel) }
    }

    @Test fun theExactTraceDrivesThePointsClosed() {
        val trace = MapSyncPlanner.exactTrace(channel + Point(0.0, 0.381))
        assertEquals(channel + channel.first(), trace)
    }

    @Test fun theGroundOfAMowerPlacedZoneReachesHalfAChassisBeyondItsPoints() {
        Geometry.useRobot("Yuka-MNLKJ5Z6")
        val ground = MapSyncPlanner.exactGround(channel)
        assertTrue(ground.minOf { it.y } < -0.2 && ground.maxOf { it.y } > 0.58)
        assertTrue(ground.minOf { it.x } < -0.2 && ground.maxOf { it.x } > 4.2)
    }

    @Test fun onlyTheChosenZonesAreWidenedForTheDriveChecks() {
        val zone = MapShape(7, 0, channel, "Channel")
        val other = MapShape(8, 0, channel.map { Point(it.x, it.y + 5) }, "Other")
        val map = RobotMap(listOf(zone, other), true, "BLE")
        assertSame(map, MapSyncPlanner.withExactGround(map, emptySet()))
        val widened = MapSyncPlanner.withExactGround(map, setOf(7L))
        assertTrue(widened.shapes.first { it.id == 7L }.points.size > channel.size)
        assertEquals(other, widened.shapes.first { it.id == 8L })
    }

    /** The patio's east end is 0.65 m from the charging station: the exact trace still bends round it. */
    @Test fun theExactTraceBendsRoundTheStation() {
        val station = Point(4.3, 0.2)
        val trace = MapSyncPlanner.exactTrace(channel, station, 1.2)
        assertEquals(trace.first(), trace.last())
        assertTrue(trace.all { it.distance(station) >= 1.2 })
        // Away from the station the points are kept.
        assertTrue(Point(0.0, 0.0) in trace && Point(0.0, 0.38) in trace)
    }

    /** A saved obstacle beside a mower-placed edge is driven round, the rest of the points kept. */
    @Test fun theExactTraceBendsRoundASavedObstacle() {
        Geometry.useRobot("Yuka-MNLKJ5Z6")
        val wide = listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 3.0), Point(0.0, 3.0))
        val chair = fr.luba.poc.obstacles.LocalObstacle(id = "c", kind = fr.luba.poc.obstacles.ObstacleKind.OTHER, x = 3.0, y = -0.2,
            radiusM = 0.25, marginM = 0.2, createdAtMs = 0, updatedAtMs = 0)
        val clearance = MapSyncPlanner.obstacleClearanceM(chair)
        val trace = MapSyncPlanner.exactTrace(wide, obstacles = listOf(chair))
        assertTrue(trace.all { it.distance(Point(3.0, -0.2)) >= clearance - 0.01 })
        assertTrue(Point(0.0, 3.0) in trace && Point(6.0, 3.0) in trace)
    }
}
