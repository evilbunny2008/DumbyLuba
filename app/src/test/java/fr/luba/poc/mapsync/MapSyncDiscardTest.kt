package fr.luba.poc.mapsync

import fr.luba.poc.map.AddedNoGo
import fr.luba.poc.map.AddedZone
import fr.luba.poc.map.NoGoOrigin
import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 2026-12-10, user: a phone-only passage that will not sync and a no-go zone stayed on the sync page; "Delete from the
 * robot" only lists the robot's elements. Discard drops the phone changes behind a difference.
 */
class MapSyncDiscardTest {
    private val square = listOf(Point(0.0, 0.0), Point(1.0, 0.0), Point(1.0, 1.0), Point(0.0, 1.0))
    private val noGo = AddedNoGo(56, 0L, "Pole", square, NoGoOrigin.OBSTACLE)
    private val zone = AddedZone(57, 0L, "Zone", "Lawn", square.map { Point(it.x * 5, it.y * 5) })

    private fun item(ids: List<Long>) = SyncItem("create:-1000056", SyncAction.CREATE, SyncKind.NO_GO, "Pole", "", square, null, ids, square)

    @Test fun discardRemovesOnlyThatElementsPhoneChanges() {
        assertEquals(listOf(zone), MapSyncPlanner.discarded(listOf(noGo, zone), item(listOf(56))))
    }

    @Test fun nothingElseIsTouchedWhenTheItemHasNoChanges() {
        assertEquals(listOf(noGo, zone), MapSyncPlanner.discarded(listOf(noGo, zone), item(emptyList())))
    }
}
