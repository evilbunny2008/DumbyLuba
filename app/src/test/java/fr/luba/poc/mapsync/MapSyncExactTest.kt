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

    /** Gentle corners (here 18°) are driven through on the points themselves. */
    @Test fun theExactTraceDrivesThePointsClosed() {
        val round = (0 until 20).map { k -> val a = Math.toRadians(18.0 * k); Point(3 * kotlin.math.cos(a), 3 * kotlin.math.sin(a)) }
        val trace = MapSyncPlanner.exactTrace(round + Point(3.0, 0.001))
        assertEquals(round + round.first(), trace)
    }

    /** 2026-12-05: the points are kept, corners included (user: smoothing every corner costs mowing in the corners). */
    @Test fun theExactTraceKeepsItsCorners() {
        val square = listOf(Point(0.0, 0.0), Point(5.0, 0.0), Point(5.0, 4.0), Point(0.0, 4.0))
        assertEquals(square + square.first(), MapSyncPlanner.exactTrace(square))
    }

    /** 11:42 and 12:13: only the corner the drive check refused is curved inside, without pivots; the others kept. */
    @Test fun onlyTheRefusedCornerIsCurvedInside() {
        Geometry.useRobot("Yuka-MNLKJ5Z6")
        val square = listOf(Point(0.0, 0.0), Point(5.0, 0.0), Point(5.0, 4.0), Point(0.0, 4.0), Point(0.0, 0.0))
        val trace = MapSyncPlanner.filleted(square, fr.luba.poc.obstacles.RobotEnvelope.active.turnClearanceM, Point(5.0, 4.0))
        assertEquals(trace.first(), trace.last())
        assertTrue(Point(5.0, 4.0) !in trace)
        assertTrue(Point(0.0, 0.0) in trace && Point(5.0, 0.0) in trace && Point(0.0, 4.0) in trace)
        assertTrue(trace.all { it.x in -0.005..5.005 && it.y in -0.005..4.005 })
        val open = trace.dropLast(1)
        val turns = open.indices.map { i ->
            val a = open[(i - 1 + open.size) % open.size]; val b = open[i]; val c = open[(i + 1) % open.size]
            val t = Math.toDegrees(kotlin.math.atan2(b.y - a.y, b.x - a.x) - kotlin.math.atan2(c.y - b.y, c.x - b.x))
            b to kotlin.math.abs(((t + 540) % 360) - 180)
        }
        assertTrue(turns.filter { (p, _) -> p.distance(Point(5.0, 4.0)) < 1.0 }.all { it.second < 30.0 })
    }

    @Test fun theRefusedSpotIsReadInBothLanguages() {
        assertEquals(Point(-4.46, 21.03), MapSyncPlanner.refusedAt("Chassis collision while moving at segment 18 (-4.46 m, 21.03 m)"))
        assertEquals(Point(1.52, 27.09), MapSyncPlanner.refusedAt("Collision du châssis pendant le virage au segment 63 (1,52 m, 27,09 m)"))
        assertEquals(null, MapSyncPlanner.refusedAt("Route outside the safe surface"))
    }

    /** A concave corner stays on its point: curving it would leave the zone. */
    @Test fun concaveCornersAreKept() {
        val ell = listOf(Point(0.0, 0.0), Point(4.0, 0.0), Point(4.0, 2.0), Point(2.0, 2.0), Point(2.0, 4.0), Point(0.0, 4.0))
        assertTrue(Point(2.0, 2.0) in MapSyncPlanner.exactTrace(ell))
    }

    @Test fun theGroundOfAMowerPlacedZoneReachesHalfAChassisBeyondItsPoints() {
        Geometry.useRobot("Yuka-MNLKJ5Z6")
        val ground = MapSyncPlanner.exactGround(channel)
        assertTrue(ground.minOf { it.y } < -0.2 && ground.maxOf { it.y } > 0.58)
        assertTrue(ground.minOf { it.x } < -0.2 && ground.maxOf { it.x } > 4.2)
        // At each corner the chassis as it stood there (front overhang beyond the point), not its whole turning circle:
        // a pivot on the edge must stay refused.
        assertTrue(ground.minOf { it.y } < -0.4)
        val area = org.locationtech.jts.geom.GeometryFactory().let { f -> f.createPolygon((ground + ground.first()).map { org.locationtech.jts.geom.Coordinate(it.x, it.y) }.toTypedArray()) }
        assertTrue(!area.contains(org.locationtech.jts.geom.GeometryFactory().createPoint(org.locationtech.jts.geom.Coordinate(-0.3, -0.3))))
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
        // Away from the station the trace stays on the far end of the channel.
        assertTrue(trace.any { it.x < 0.2 })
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
        // The far side, away from the chair, stays on its points.
        assertTrue(trace.count { kotlin.math.abs(it.y - 3.0) < 1e-6 && it.x in 0.3..5.7 } >= 2)
    }
}
