package fr.luba.poc.mapsync

import fr.luba.poc.map.AddedNoGo
import fr.luba.poc.map.AddedPassage
import fr.luba.poc.map.AddedZone
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Restore from a saved copy of the robot map (2026-12-08: map wiped by a factory reset, only an older backup). */
class MapRestoreTest {
    private fun rect(id: Long, type: Int, x: Double, y: Double, w: Double, h: Double, name: String = "") =
        MapShape(id, type, listOf(Point(x, y), Point(x + w, y), Point(x + w, y + h), Point(x, y + h)), name)

    @Test fun missingChangedAndExtraElementsAreToldApart() {
        val keptZone = rect(1, 0, 0.0, 0.0, 10.0, 8.0, "Area A")
        val newZone = rect(2, 0, 20.0, 0.0, 6.0, 6.0, "Area B")
        val grownZone = rect(3, 0, 0.0, 20.0, 12.0, 6.0, "Area C")
        val noGo = rect(4, 1, 2.0, 2.0, 1.0, 1.0)
        val passage = MapShape(5, 2, listOf(Point(10.0, 4.0), Point(20.0, 3.0)), "")
        val saved = RobotMap(listOf(keptZone, newZone, grownZone, noGo, passage), true, "copy")
        // Older backup: area A unchanged (new hash), area C smaller, an old zone D since removed.
        val robot = RobotMap(listOf(keptZone.copy(id = 101), rect(103, 0, 0.0, 20.0, 8.0, 6.0, "Area C"), rect(104, 0, 40.0, 0.0, 5.0, 5.0, "Area D")), true, "robot")
        val plan = MapRestore.plan(saved, robot, robot, emptyList(), 0L)
        assertEquals(1, plan.present)
        assertEquals(4, plan.added.size)
        assertEquals(setOf("Area B", "Area C"), plan.added.filterIsInstance<AddedZone>().map { it.name }.toSet())
        assertTrue(plan.added.filterIsInstance<AddedZone>().all { it.driven })
        assertEquals(1, plan.added.filterIsInstance<AddedNoGo>().size)
        assertEquals(1, plan.added.filterIsInstance<AddedPassage>().size)
        assertEquals(setOf(103L, 104L), plan.extra.map { it.id }.toSet())
        assertEquals(listOf(103L), plan.changed.map { it.id })
    }

    /** 2026-12-11, user: "3 to review" on the map menu, nothing on the sync page: short joins are not counted. */
    @Test fun shortJoinsAreNotCountedAsChangesToSync() {
        val joins = listOf(0.05, 0.77, 0.55).mapIndexed { i, m -> AddedPassage(27L + i, 0L, "join", listOf(Point(0.0, 0.0), Point(m, 0.0))) }
        assertEquals(0, MapRestore.syncable(joins))
        assertEquals(1, MapRestore.syncable(joins + AddedPassage(30L, 0L, "passage", listOf(Point(0.0, 0.0), Point(3.0, 0.0)))))
    }

    /** 2026-12-11, user: old maps were recovered instead of the waypoint maps. */
    @Test fun aZoneWithWaypointsIsRestoredOnTheWaypoints() {
        val wobbly = rect(2, 0, 20.0, 0.0, 6.0, 6.0, "Area B")
        val other = rect(3, 0, 40.0, 0.0, 4.0, 4.0, "Area C")
        val waypoints = listOf(Point(20.3, 0.3), Point(25.7, 0.3), Point(25.7, 5.7), Point(20.3, 5.7))
        val robot = RobotMap(emptyList(), true, "robot")
        val zones = MapRestore.plan(RobotMap(listOf(wobbly, other), true, "copy"), robot, robot, emptyList(), 0L, mapOf(2L to waypoints))
            .added.filterIsInstance<AddedZone>().associateBy { it.name }
        assertEquals(waypoints, zones.getValue("Area B").points)
        assertTrue(!zones.getValue("Area B").driven)
        assertTrue(zones.getValue("Area C").driven)
    }

    /** 2026-12-08: the robot map lists single-point "passages"; restored, they could not be read back and were dropped. */
    @Test fun elementsTheRobotCannotRecordAreNotRestored() {
        val dot = MapShape(6, 2, listOf(Point(1.0, 1.0)), "")
        val stub = MapShape(7, 2, listOf(Point(1.0, 1.0), Point(1.5, 1.0)), "")
        val line = MapShape(8, 2, listOf(Point(1.0, 1.0), Point(4.0, 1.0)), "")
        val robot = RobotMap(emptyList(), true, "robot")
        val plan = MapRestore.plan(RobotMap(listOf(dot, stub, line), true, "copy"), robot, robot, emptyList(), 0L)
        assertEquals(1, plan.added.size)
        val text = fr.luba.poc.map.MapCorrectionJson.encode(plan.added)
        assertEquals(1, fr.luba.poc.map.MapCorrectionJson.decode(text).size)
        assertEquals(0, fr.luba.poc.map.MapCorrectionJson.lastDropped)
    }

    @Test fun aRestoreAlreadyAddedIsNotAddedTwice() {
        val zone = rect(2, 0, 20.0, 0.0, 6.0, 6.0, "Area B")
        val saved = RobotMap(listOf(zone), true, "copy")
        val robot = RobotMap(emptyList(), true, "robot")
        val first = MapRestore.plan(saved, robot, robot, emptyList(), 0L)
        val withCorrections = fr.luba.poc.map.MapCorrections.apply(robot, first.added).map
        assertEquals(0, MapRestore.plan(saved, withCorrections, robot, first.added, 0L).added.size)
    }
}
