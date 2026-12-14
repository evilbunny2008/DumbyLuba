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
        val lamp = DriveLamp({ sent += it; true }, { true })
        lamp.armed(true); lamp.armed(true)
        lamp.armed(false)
        assertEquals(listOf(true), sent)
    }

    @Test fun aDarkCameraImageSwitchesTheLampOnDuringADriveInDaylight() {
        val sent = mutableListOf<Boolean>()
        val lamp = DriveLamp({ sent += it; true }, { false })
        lamp.darkSeen()                                     // no drive: nothing
        lamp.armed(true)
        assertEquals(emptyList<Boolean>(), sent)
        lamp.darkSeen()
        assertEquals(listOf(true), sent)
    }

    @Test fun daylightIsLeftAlone() {
        val sent = mutableListOf<Boolean>()
        DriveLamp({ sent += it; true }, { false }).apply { armed(true); returning(true); armed(false); returning(false) }
        assertEquals(emptyList<Boolean>(), sent)
    }

    /**
     * 2026-12-14, user: on a return to dock the firmware lit the lamp dim and the app did not raise it. The Mammotion
     * return now asks for full brightness at once and again a little later (the firmware's own switch may land after).
     */
    @Test fun aMammotionReturnInTheDarkGetsTheLampAtFullBrightnessTwice() {
        val sent = mutableListOf<Boolean>()
        val pending = mutableListOf<Pair<Long, () -> Unit>>()
        val lamp = DriveLamp({ sent += it; true }, { true }, { ms, action -> pending += ms to action })
        lamp.returning(true); lamp.returning(true)
        assertEquals(listOf(true), sent)
        assertEquals(listOf(DriveLamp.RETURN_REASSERT_MS), pending.map { it.first })
        pending.single().second()
        assertEquals(listOf(true, true), sent)
        // Docked before the second request: nothing more.
        lamp.returning(false); lamp.returning(true); lamp.returning(false)
        pending.last().second()
        assertEquals(listOf(true, true, true), sent)
    }

    /** A lamp already on (the firmware's dim one, or the user's) is still raised to full brightness for a drive. */
    @Test fun aLampAlreadyOnIsStillRaisedToFullBrightness() {
        val sent = mutableListOf<Boolean>()
        DriveLamp({ sent += it; true }, { true }).apply { armed(true); darkSeen() }
        assertEquals(listOf(true, true), sent)
    }
}
