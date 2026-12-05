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

    /** A smooth outline is driven on its points, closed. */
    @Test fun theExactTraceDrivesThePointsClosed() {
        val round = (0 until 20).map { k -> val a = Math.toRadians(18.0 * k); Point(3 * kotlin.math.cos(a), 3 * kotlin.math.sin(a)) }
        val trace = MapSyncPlanner.exactTrace(round + Point(3.0, 0.001))
        assertEquals(trace.first(), trace.last())
        assertTrue(trace.all { kotlin.math.abs(kotlin.math.hypot(it.x, it.y) - 3.0) < 0.04 })
    }

    /** 2026-12-05 11:42: a sharp corner is curved inside the zone, never pivoted on a point of the edge. */
    @Test fun sharpCornersAreCurvedInsideWithoutPivots() {
        Geometry.useRobot("Yuka-MNLKJ5Z6")
        val square = listOf(Point(0.0, 0.0), Point(5.0, 0.0), Point(5.0, 4.0), Point(0.0, 4.0))
        val trace = MapSyncPlanner.exactTrace(square)
        assertEquals(trace.first(), trace.last())
        assertTrue(Point(5.0, 4.0) !in trace)
        // Inside the points (a few mm of rounding allowed), and no chord turns enough to make the tracking pivot.
        assertTrue(trace.all { it.x in -0.005..5.005 && it.y in -0.005..4.005 })
        val open = trace.dropLast(1)
        val maxTurn = open.indices.maxOf { i ->
            val a = open[(i - 1 + open.size) % open.size]; val b = open[i]; val c = open[(i + 1) % open.size]
            val t = Math.toDegrees(kotlin.math.atan2(b.y - a.y, b.x - a.x) - kotlin.math.atan2(c.y - b.y, c.x - b.x))
            kotlin.math.abs(((t + 540) % 360) - 180)
        }
        assertTrue("largest turn $maxTurn°", maxTurn < 30.0)
    }

    /**
     * 12:13, Driveway: an inward corner (and a corner placed as several points a few cm apart) is driven as a bend too,
     * never more than [MapSyncPlanner.SMOOTH_OUTSIDE_M] outside the points, on ground the chassis covered.
     */
    @Test fun inwardCornersAndPointClustersAreBendsJustOutsideThePoints() {
        val ell = listOf(Point(0.0, 0.0), Point(4.0, 0.0), Point(4.0, 2.0), Point(2.0, 2.0), Point(2.03, 2.05), Point(2.0, 2.12), Point(2.0, 4.0), Point(0.0, 4.0))
        val trace = MapSyncPlanner.exactTrace(ell)
        assertTrue(Point(2.0, 2.0) !in trace)
        val area = org.locationtech.jts.geom.GeometryFactory().let { f -> f.createPolygon((ell + ell.first()).map { org.locationtech.jts.geom.Coordinate(it.x, it.y) }.toTypedArray()) }
        val worst = trace.maxOf { area.distance(org.locationtech.jts.geom.GeometryFactory().createPoint(org.locationtech.jts.geom.Coordinate(it.x, it.y))) }
        assertTrue("outside by $worst", worst <= MapSyncPlanner.SMOOTH_OUTSIDE_M + 1e-6)
        val open = trace.dropLast(1)
        val maxTurn = open.indices.maxOf { i ->
            val a = open[(i - 1 + open.size) % open.size]; val b = open[i]; val c = open[(i + 1) % open.size]
            val t = Math.toDegrees(kotlin.math.atan2(b.y - a.y, b.x - a.x) - kotlin.math.atan2(c.y - b.y, c.x - b.x))
            kotlin.math.abs(((t + 540) % 360) - 180)
        }
        assertTrue("largest turn $maxTurn°", maxTurn < 30.0)
    }

    @Test fun theGroundOfAMowerPlacedZoneReachesHalfAChassisBeyondItsPoints() {
        Geometry.useRobot("Yuka-MNLKJ5Z6")
        val ground = MapSyncPlanner.exactGround(channel)
        assertTrue(ground.minOf { it.y } < -0.2 && ground.maxOf { it.y } > 0.58)
        assertTrue(ground.minOf { it.x } < -0.2 && ground.maxOf { it.x } > 4.2)
        // Half a chassis, not its turning reach: a pivot on the edge must stay refused.
        assertTrue(ground.minOf { it.y } > -0.3)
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
