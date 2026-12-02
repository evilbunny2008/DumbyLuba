package fr.luba.poc.mapsync

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-02 11:46: "DL zone 1", recorded by driving over the edge of its neighbours, was started inside "Big shed" and
 * the robot refused it (error -1122, "a new perimeter cannot be added inside the task area").
 */
class MapSyncStartOutsideTest {
    private val data = JSONObject(requireNotNull(javaClass.getResourceAsStream("/mapsync-start-outside.json")).bufferedReader().use { it.readText() })
    private fun points(a: JSONArray): List<Point> = (0 until a.length()).map { Point(a.getJSONArray(it).getDouble(0), a.getJSONArray(it).getDouble(1)) }
    private val map: RobotMap = data.getJSONArray("zones").let { z ->
        RobotMap((0 until z.length()).map { i -> MapShape(i + 1L, 0, points(z.getJSONObject(i).getJSONArray("points")), z.getJSONObject(i).getString("name")) }, true, "BLE")
    }
    private val outline: List<Point> = points(data.getJSONArray("outline"))
    private val robot = Point(-12.5476, -4.8949)

    @Test fun aNewZoneOverlappingItsNeighboursStartsOutsideThem() {
        val inside = MapSyncPlanner.insideTaskArea(map, SyncKind.ZONE)
        assertTrue("where it started on 2026-12-02: inside Big shed", inside(robot))
        val trace = MapSyncPlanner.trace(SyncKind.ZONE, outline)
        val started = MapSyncPlanner.startNear(trace, true, robot, inside)
        assertFalse("start ${started.first()}", inside(started.first()))
        assertTrue(MapSyncPlanner.straightStart(started.dropLast(1), 0))
        val joins = MapSyncPlanner.joins(started, true, robot, inside)
        assertFalse(inside(joins.first().first()))
    }

    @Test fun otherKindsAndEmptyMapsAreNotRestricted() {
        assertFalse(MapSyncPlanner.insideTaskArea(map, SyncKind.NO_GO)(robot))
        assertFalse(MapSyncPlanner.insideTaskArea(RobotMap(emptyList(), true, "BLE"), SyncKind.ZONE)(robot))
    }
}
