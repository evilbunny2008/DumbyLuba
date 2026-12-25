package fr.luba.poc.mapsync

import fr.luba.poc.map.CorrectionStatus
import fr.luba.poc.map.EditedPassage
import fr.luba.poc.map.MapCorrectionStore
import fr.luba.poc.map.MapCorrections
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** 2026-12-22, user: a passage already in the robot could not be selected on the correction map to change its points. */
class EditedPassageTest {
    private fun rect(x: Double, y: Double, w: Double, h: Double) = listOf(Point(x, y), Point(x + w, y), Point(x + w, y + h), Point(x, y + h))
    private val lawn = MapShape(101L, 0, rect(0.0, 0.0, 20.0, 12.0), "Lawn")
    private val back = MapShape(102L, 0, rect(30.0, 0.0, 10.0, 10.0), "Back")
    private val link = MapShape(301L, 2, listOf(Point(19.0, 6.0), Point(31.0, 6.0)))
    private val raw = RobotMap(listOf(lawn, back, link), true, "BLE")
    private val moved = listOf(Point(19.0, 5.0), Point(25.0, 5.5), Point(31.0, 5.0))
    private val edit = EditedPassage(1, 0L, "Passage · points moved", 301L, MapCorrections.fingerprint(link), moved)

    @Test fun `the robot passage takes the moved points`() {
        val corrected = MapCorrections.apply(raw, listOf(edit))
        assertEquals(CorrectionStatus.APPLIED, corrected.status[1L])
        assertEquals(moved, corrected.map.shapes.single { it.id == 301L }.points)
        assertEquals(301L, MapCorrections.shapeOf(edit))
    }

    /** 2026-12-25: a robot passage cut down to its two ends applies; only the editor's area sums cannot take a line. */
    @Test fun `a passage cut down to its two ends applies`() {
        val ends = listOf(Point(19.5, 4.0), Point(30.5, 4.0))
        val corrected = MapCorrections.apply(raw, listOf(edit.copy(points = ends)))
        assertEquals(CorrectionStatus.APPLIED, corrected.status[1L])
        assertEquals(ends, corrected.map.shapes.single { it.id == 301L }.points)
        assertTrue("a line has no area diff", runCatching { MapCorrections.diff(link.points, ends) }.isFailure ||
            MapCorrections.diff(link.points, ends) == ("" to ""))
    }

    @Test fun `an edit of a missing passage or of a zone is not applied`() {
        assertEquals(CorrectionStatus.MISSING, MapCorrections.apply(raw, listOf(edit.copy(target = 999L))).status[1L])
        assertEquals(CorrectionStatus.MISSING, MapCorrections.apply(raw, listOf(edit.copy(target = 101L))).status[1L])
    }

    @Test fun `the sync replaces the robot passage`() {
        val item = MapSyncPlanner.differences(raw, MapCorrections.apply(raw, listOf(edit)), listOf(edit)).single()
        assertEquals(SyncAction.REPLACE, item.action)
        assertEquals(SyncKind.PASSAGE, item.kind)
        assertEquals(301L, item.previous?.id)
        assertEquals(listOf(1L), item.correctionIds)
    }

    @Test fun `a passage moved by less than two centimetres is not synced`() {
        val tiny = edit.copy(points = listOf(Point(19.0, 6.01), Point(31.0, 6.0)))
        assertTrue(MapSyncPlanner.differences(raw, MapCorrections.apply(raw, listOf(tiny)), listOf(tiny)).isEmpty())
    }

    @Test fun `the edit is saved and read back`() {
        val dir = Files.createTempDirectory("edited-passage").toFile()
        val store = MapCorrectionStore(dir)
        store.save(listOf(edit))
        assertEquals(listOf(edit), MapCorrectionStore(dir).load())
    }
}
