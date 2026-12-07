package fr.luba.poc.mapsync

import fr.luba.poc.map.Geometry
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.simulation.PointPlanner
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-02: a zone with a part only slightly wider than the robot is synced by driving it in along one side and back
 * along the other, as the recording made by hand in the Mammotion app did.
 */
class MapSyncNarrowTest {
    @After fun reset() = Geometry.useRobot(null)

    private fun map(): RobotMap {
        val json = JSONObject(requireNotNull(javaClass.getResourceAsStream("/mapsync-narrow-zones.json")).bufferedReader().use { it.readText() })
        val array = json.getJSONArray("shapes")
        return RobotMap((0 until array.length()).map { i -> val s = array.getJSONObject(i); val p = s.getJSONArray("points")
            MapShape(s.getString("id").toLong(), s.getInt("type"), (0 until p.length()).map { Point(p.getJSONArray(it).getDouble(0), p.getJSONArray(it).getDouble(1)) }, s.getString("name")) },
            true, "BLE")
    }

    /** "Area B": 0.52 m where its arms meet, the 0.413 m Yuka mini drives it in two passes. */
    @Test fun theYukaMiniDrivesThroughTheNarrowPartOfAreaB() {
        Geometry.useRobot("Yuka-MNDEMO01")
        val map = map()
        val areaB = map.shapes.first { it.id == 6291860916197913968L }
        // At the LUBA's gap: too narrow for the Yuka mini's own, which refuses it.
        val trace = MapSyncPlanner.trace(SyncKind.ZONE, areaB.points, margin = MapSyncPlanner.TRACE_MARGIN_M)
        assertEquals(trace.first(), trace.last())
        // Both arms of the zone, west of the narrow part and east of it, are on the outline.
        assertTrue(trace.any { it.x < -11.5 && it.y > 10.0 })
        assertTrue(trace.any { it.x > -5.0 && it.y < 1.0 })
        // Two passes through the narrow part (x = −11.2): one along each side.
        val across = trace.zipWithNext().count { (a, b) -> (a.x - -11.2) * (b.x - -11.2) < 0 && a.y in 2.0..3.6 }
        assertEquals(2, across)
        PointPlanner.tracePlan(map, trace, emptyList(), edgeM = MapSyncPlanner.NARROW_CLEARANCE_M)
    }

    /** The area B reaches 0.7 m in front of the dock: its outline bends round it instead of being refused. */
    @Test fun theAreaBOutlineBendsRoundTheDock() {
        Geometry.useRobot("Yuka-MNDEMO01")
        val map = map()
        val areaB = map.shapes.first { it.id == 6291860916197913968L }
        val dock = Point(-1.0852, -1.8876)
        val trace = MapSyncPlanner.trace(SyncKind.ZONE, areaB.points, station = dock, stationClearanceM = 1.17, margin = MapSyncPlanner.TRACE_MARGIN_M)
        assertTrue(trace.zipWithNext().all { (a, b) -> Geometry.distance(dock, a, b) >= 1.17 })
        PointPlanner.tracePlan(map, trace, emptyList(), edgeM = MapSyncPlanner.NARROW_CLEARANCE_M)
    }

    /** A zone recorded by driving is retraced where it was driven: half a chassis + 2.5 cm in, not + [MapSyncPlanner.TRACE_MARGIN_M]. */
    @Test fun aDrivenZoneIsRetracedWhereItWasDriven() {
        Geometry.useRobot("Yuka-MNDEMO01")
        val square = listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 6.0), Point(0.0, 6.0))
        val driven = MapSyncPlanner.trace(SyncKind.ZONE, square, driven = true)
        val edited = MapSyncPlanner.trace(SyncKind.ZONE, square)
        val luba = MapSyncPlanner.trace(SyncKind.ZONE, square, robot = RobotEnvelope.LUBA2)
        // Bottom side: the centre ran half the width (0.2065 m) from the outer side of the chassis.
        val y = driven.minOf { it.y }
        assertTrue("driven at $y", y in 0.2065..0.2065 + 0.03)
        // An edited zone keeps 50 cm between the Yuka mini's side and the edge (front casters); the LUBA 2 keeps 15 cm.
        assertEquals(0.2065 + MapSyncPlanner.CASTER_TRACE_MARGIN_M, edited.minOf { it.y }, 0.01)
        assertEquals(0.2565 + MapSyncPlanner.TRACE_MARGIN_M, luba.minOf { it.y }, 0.01)
    }

    /** Two lawns joined by a strip: 0.52 m lets the Yuka mini through, 0.45 m is narrower than it plus its 2 × 2 cm. */
    @Test fun aStripSlightlyWiderThanTheRobotIsJoinedANarrowerOneIsRefused() {
        Geometry.useRobot("Yuka-MNDEMO01")
        fun dumbbell(strip: Double): List<Point> {
            val h = strip / 2
            return listOf(Point(0.0, -2.0), Point(4.0, -2.0), Point(4.0, -h), Point(7.0, -h), Point(7.0, -2.0), Point(11.0, -2.0),
                Point(11.0, 2.0), Point(7.0, 2.0), Point(7.0, h), Point(4.0, h), Point(4.0, 2.0), Point(0.0, 2.0))
        }
        val trace = MapSyncPlanner.trace(SyncKind.ZONE, dumbbell(0.52), margin = MapSyncPlanner.TRACE_MARGIN_M)
        assertTrue(trace.any { it.x < 2.0 } && trace.any { it.x > 9.0 })
        assertEquals(2, trace.zipWithNext().count { (a, b) -> (a.x - 5.5) * (b.x - 5.5) < 0 })
        assertTrue(trace.filter { it.x in 4.5..6.5 }.all { kotlin.math.abs(it.y) <= 0.26 - 0.2065 - 0.02 + 1e-6 })
        assertThrows(IllegalArgumentException::class.java) { MapSyncPlanner.trace(SyncKind.ZONE, dumbbell(0.45), margin = MapSyncPlanner.TRACE_MARGIN_M) }
    }
}
