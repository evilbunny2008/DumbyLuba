package fr.luba.poc.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-02 21:30 AEDT, after dark with the lamp off: the map sync drove the robot into the garden cart. */
class DriveLampTest {
    private val lat = -33.87; private val lon = 151.21 // Sydney, a generic AEDT location
    private val cart = 1_796_207_427_000L          // 2026-12-02 21:30:27 AEDT
    private val noon = cart - 9 * 3_600_000L        // 12:30 AEDT

    @Test fun theSunIsDownAtTheCartAndHighAtNoon() {
        assertTrue(SunPosition.elevation(lat, lon, cart) < -10.0)
        assertTrue(SunPosition.elevation(lat, lon, noon) > 70.0)
        assertTrue(DriveLamp.dark(lat, lon, cart))
        assertFalse(DriveLamp.dark(lat, lon, noon))
        assertFalse(DriveLamp.dark(null, null, cart))
    }

    @Test fun onForADriveInTheDarkAndLeftOnForTheDocking() {
        val sent = mutableListOf<Boolean>()
        val lamp = DriveLamp({ false }, { sent += it; true }, { true })
        lamp.armed(true); lamp.armed(true)
        lamp.armed(false)
        assertEquals(listOf(true), sent)
    }

    @Test fun aDarkCameraImageSwitchesTheLampOnDuringADriveInDaylight() {
        val sent = mutableListOf<Boolean>()
        val lamp = DriveLamp({ false }, { sent += it; true }, { false })
        lamp.darkSeen()                                     // no drive: nothing
        lamp.armed(true)
        assertEquals(emptyList<Boolean>(), sent)
        lamp.darkSeen()
        assertEquals(listOf(true), sent)
    }

    @Test fun theUsersLampAndDaylightAreLeftAlone() {
        val sent = mutableListOf<Boolean>()
        DriveLamp({ true }, { sent += it; true }, { true }).apply { armed(true); darkSeen(); armed(false) }
        DriveLamp({ false }, { sent += it; true }, { false }).apply { armed(true); armed(false) }
        assertEquals(emptyList<Boolean>(), sent)
    }
}
