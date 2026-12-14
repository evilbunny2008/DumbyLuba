package fr.luba.poc.mapsync

import fr.luba.poc.map.AddedZone
import fr.luba.poc.map.MapCorrections
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-14, user: the Mammotion API won't accept areas of about 5 m². Under 5 m² once recorded a zone is refused
 * before the sync; under 5.5 m² it is flagged, and the sync asks before starting ("Go anyway" / "Cancel").
 */
class MapSyncSmallZoneTest {
    private fun square(x: Double, side: Double) = listOf(Point(x, 0.0), Point(x + side, 0.0), Point(x + side, side), Point(x, side))
    private val lawn = MapShape(101L, 0, listOf(Point(-30.0, -30.0), Point(-10.0, -30.0), Point(-10.0, -10.0), Point(-30.0, -10.0)), "Lawn")

    private fun item(side: Double): SyncItem {
        val zone = AddedZone(1, 0L, "New", "New", square(0.0, side))
        val raw = RobotMap(listOf(lawn), true, "BLE")
        return MapSyncPlanner.differences(raw, MapCorrections.apply(raw, listOf(zone)), listOf(zone), check = { null }).single()
    }

    @Test fun aZoneUnderTheMinimumIsRefusedBeforeTheSync() {
        val small = item(2.0)
        assertTrue("${small.recordedM2}", small.recordedM2!! < MapSyncPlanner.MIN_ZONE_M2)
        assertNotNull(small.refusal)
        assertFalse(small.possible)
    }

    @Test fun aZoneCloseToTheMinimumIsAskedAbout() {
        val near = generateSequence(2.2) { it + 0.02 }.takeWhile { it < 3.2 }.map(::item)
            .first { (it.recordedM2 ?: 0.0) in MapSyncPlanner.MIN_ZONE_M2..MapSyncPlanner.WARN_ZONE_M2 - 1e-6 }
        assertNull(near.refusal)
        assertTrue(near.possible)
        assertTrue(near.nearMinimumArea)
    }

    @Test fun aLargerZoneIsNeitherRefusedNorFlagged() {
        val large = item(4.0)
        assertNull(large.refusal)
        assertFalse(large.nearMinimumArea)
    }
}
