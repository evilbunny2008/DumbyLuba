package fr.luba.poc.diagnostics

import fr.luba.poc.map.Point
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartTurnDriftTest {
    private val start = Point(0.0, 0.0)

    @Test fun `published point swinging during the start turn is tolerated`() {
        // Field case: 15 cm of drift during a 70 degree turn on the spot.
        assertTrue(MapNavGuard.startTurnTolerated(start, Point(-0.145, -0.05), headingTrusted = false))
    }

    @Test fun `drift beyond the start radius is not tolerated`() {
        assertFalse(MapNavGuard.startTurnTolerated(start, Point(0.4, 0.0), headingTrusted = false))
    }

    @Test fun `confirmed heading uses the normal footprint check`() {
        assertFalse(MapNavGuard.startTurnTolerated(start, Point(0.05, 0.0), headingTrusted = true))
    }

    @Test fun `no safe start recorded means no tolerance`() {
        assertFalse(MapNavGuard.startTurnTolerated(null, Point(0.05, 0.0), headingTrusted = false))
    }
}
