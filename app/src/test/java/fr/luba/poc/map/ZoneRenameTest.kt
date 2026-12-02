package fr.luba.poc.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 2026-12-02: a phone-only zone can be renamed after it was recorded; the new name is the one synced to the robot. */
class ZoneRenameTest {
    private val square = listOf(Point(0.0, 0.0), Point(4.0, 0.0), Point(4.0, 4.0), Point(0.0, 4.0))
    private val zone = AddedZone(7L, 1L, "DumbyLuba zone DL zone 1 · 16.0 m²", "DL zone 1", square)

    @Test fun theNameAndTheListLabelChangeTheAreaStays() {
        val renamed = MapCorrections.renamed(zone, "  Back lawn ")!!
        assertEquals("Back lawn", renamed.name)
        assertEquals("DumbyLuba zone Back lawn · 16.0 m²", renamed.label)
        assertEquals(zone.id, renamed.id)
        assertEquals(zone.points, renamed.points)
    }

    @Test fun blankOrUnchangedNamesAreRefused() {
        assertNull(MapCorrections.renamed(zone, "   "))
        assertNull(MapCorrections.renamed(zone, "DL zone 1"))
    }

    @Test fun theCorrectedMapAndTheStoreCarryTheNewName() {
        val renamed = MapCorrections.renamed(zone, "Back lawn")!!
        assertEquals(MapCorrections.MAX_NAME_LENGTH, MapCorrections.renamed(zone, "x".repeat(60))!!.name.length)
        val map = RobotMap(listOf(MapShape(1L, 0, listOf(Point(-20.0, -20.0), Point(20.0, -20.0), Point(20.0, 20.0), Point(-20.0, 20.0)), "Lawn")), true, "BLE")
        val shape = MapCorrections.apply(map, listOf(renamed)).map.shapes.single { it.id == renamed.shapeId }
        assertEquals("Back lawn", shape.name)
    }
}
