package fr.luba.poc.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-02 21:30 AEDT, after dark with the lamp off: the map sync drove the robot into the garden cart. */
class DriveLampTest {
    private val lat = -29.654; private val lon = 150.831
    private val cart = 1_796_207_427_000L          // 2026-12-02 21:30:27 AEDT
    private val noon = cart - 9 * 3_600_000L        // 12:30 AEDT

    @Test fun theSunIsDownAtTheCartAndHighAtNoon() {
        assertTrue(SunPosition.elevation(lat, lon, cart) < -10.0)
        assertTrue(SunPosition.elevation(lat, lon, noon) > 70.0)
        assertTrue(DriveLamp.dark(lat, lon, cart))
        assertFalse(DriveLamp.dark(lat, lon, noon))
        assertFalse(DriveLamp.dark(null, null, cart))
    }

    @Test fun onForADriveInTheDarkOffAMinuteAfterTheLast() {
        val sent = mutableListOf<Boolean>()
        val lamp = DriveLamp({ false }, { sent += it; true }, { true })
        assertEquals(0L, lamp.armed(0, true))
        val at = lamp.armed(10_000, false)
        assertEquals(10_000 + DriveLamp.LINGER_MS, at)
        lamp.armed(20_000, true)                    // next item: kept on, no new write
        lamp.tick(at)
        assertEquals(listOf(true), sent)
        val off = lamp.armed(30_000, false)
        lamp.tick(off - 1); assertEquals(listOf(true), sent)
        lamp.tick(off); assertEquals(listOf(true, false), sent)
    }

    @Test fun theUsersLampAndDaylightAreLeftAlone() {
        val sent = mutableListOf<Boolean>()
        assertEquals(0L, DriveLamp({ true }, { sent += it; true }, { true }).apply { armed(0, true) }.armed(1, false))
        assertEquals(0L, DriveLamp({ false }, { sent += it; true }, { false }).apply { armed(0, true) }.armed(1, false))
        assertEquals(emptyList<Boolean>(), sent)
    }
}
