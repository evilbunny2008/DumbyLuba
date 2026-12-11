package fr.luba.poc.map

import fr.luba.poc.mapsync.MapSyncPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-11, user: merge areas. Area A and Area B side by side, a recorded gap between them. */
class MergedZonesTest {
    private fun rect(x0: Double, x1: Double, y0: Double = 0.0, y1: Double = 4.0) = listOf(Point(x0, y0), Point(x1, y0), Point(x1, y1), Point(x0, y1))
    private val a = MapShape(11L, 0, rect(0.0, 5.0), "Area A")
    private val b = MapShape(12L, 0, rect(5.3, 9.0), "Area B")
    private val far = MapShape(13L, 0, rect(12.0, 15.0), "Area C")
    private val map = RobotMap(listOf(a, b, far), true, "BLE")
    private fun merge(id: Long = 1L, absorbed: MapShape = b) = MergedZones(id, 0L, "A + B", a.id, absorbed.id, absorbed.name, absorbed.points)

    @Test fun onlyNearbyZonesAreOffered() {
        assertEquals(listOf(b.id), MapCorrections.mergeable(map, a).map { it.id })
        assertTrue(MapCorrections.mergeable(map, far).isEmpty())
    }

    @Test fun theMergedZoneCoversBothAndTheGapBetweenThem() {
        val corrected = MapCorrections.apply(map, listOf(merge()))
        assertEquals(CorrectionStatus.APPLIED, corrected.status[1L])
        assertNull("absorbed zone gone", corrected.map.shapes.firstOrNull { it.id == b.id })
        val joined = corrected.map.shapes.single { it.id == a.id }
        assertEquals("Area A", joined.name)
        assertEquals(9.0 * 4.0, MapCorrections.polygonArea(joined.points), 0.05)
        assertEquals(listOf(a.id), corrected.edited.keys.toList())
    }

    @Test fun theRestOfTheOutlinesIsUnchanged() {
        // A notch 0.4 m wide on Area A's far side stays: only the gap facing Area B is filled.
        val notched = a.copy(points = listOf(Point(0.0, 0.0), Point(5.0, 0.0), Point(5.0, 4.0), Point(2.2, 4.0), Point(2.2, 3.0), Point(1.8, 3.0), Point(1.8, 4.0), Point(0.0, 4.0)))
        val corrected = MapCorrections.apply(RobotMap(listOf(notched, b), true, "BLE"), listOf(merge()))
        val joined = corrected.map.shapes.single { it.id == a.id }
        assertEquals(9.0 * 4.0 - 0.4, MapCorrections.polygonArea(joined.points), 0.05)
    }

    @Test fun zonesTooFarApartAreRefused() {
        val corrected = MapCorrections.apply(map, listOf(merge(absorbed = far)))
        assertEquals(CorrectionStatus.REFUSED, corrected.status[1L])
        assertTrue(corrected.map.shapes.any { it.id == far.id })
    }

    @Test fun theMergeStillAppliesOnceTheAbsorbedZoneLeftTheRobot() {
        val corrected = MapCorrections.apply(RobotMap(listOf(a, far), true, "BLE"), listOf(merge()))
        assertEquals(CorrectionStatus.APPLIED, corrected.status[1L])
        assertEquals(36.0, MapCorrections.polygonArea(corrected.map.shapes.single { it.id == a.id }.points), 0.05)
    }

    @Test fun noFillAcrossAWallMarkedEdge() {
        // Retaining blocks between the two: Area A's facing edge marked as a wall.
        val wall = listOf(Point(5.0, 0.0), Point(5.0, 4.0))
        assertEquals(listOf(wall), MapCorrections.wallsBetween(a.points, b.points, listOf(wall, listOf(Point(20.0, 0.0), Point(20.0, 4.0)))))
        val corrected = MapCorrections.apply(map, listOf(merge().copy(walls = listOf(wall))))
        assertEquals(CorrectionStatus.REFUSED, corrected.status[1L])
        assertTrue(corrected.reasons[1L]!!.let { it.contains("wall") || it.contains("mur") })
        assertTrue(corrected.map.shapes.any { it.id == b.id })
    }

    @Test fun theMergeIsSavedAndReadBack() {
        val list = listOf<MapCorrection>(merge(), merge(id = 2L).copy(walls = listOf(listOf(Point(5.0, 0.0), Point(5.0, 4.0)))))
        assertEquals(list, MapCorrectionJson.decode(MapCorrectionJson.encode(list)))
    }

    @Test fun theSyncDeletesTheAbsorbedZoneFirstAndTakesItsCorrections() {
        val patchB = ShapeOffset(1L, 0L, "B offset", b.id, null, 0.1)
        val corrections = listOf(patchB, merge(id = 2L))
        val corrected = MapCorrections.apply(map, corrections)
        val item = MapSyncPlanner.differences(map, corrected, corrections).single()
        assertEquals(a.id, item.shapeId)
        assertEquals(listOf(b.id), item.absorbed)
        assertEquals(setOf(1L, 2L), item.correctionIds.toSet())
        // Once B is gone from the robot, nothing more to delete.
        val after = RobotMap(listOf(a, far), true, "BLE")
        val again = MapSyncPlanner.differences(after, MapCorrections.apply(after, listOf(merge(id = 2L))), listOf(merge(id = 2L))).single()
        assertFalse(again.absorbed.isNotEmpty())
    }
}
