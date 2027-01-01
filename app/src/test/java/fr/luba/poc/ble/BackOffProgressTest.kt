package fr.luba.poc.ble

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackOffProgressTest {
    /** 2027-01-01, on a slope: metres gained each second of a 30 cm back-off; the user paused it after 13 s. */
    private val slipping = listOf(0.01, 0.04, 0.07, 0.10, 0.13, 0.15, 0.10, 0.07, 0.07, 0.09, 0.12, 0.12, 0.09)

    private fun givenUpAt(metres: List<Double>): Int? = BackOffProgress(0).let { p ->
        metres.indices.firstOrNull { i -> p.update(metres[i], (i + 1) * 1000L); p.stuck((i + 1) * 1000L) }?.plus(1)
    }

    @Test fun slippingBackAndForthIsGivenUp() {
        val at = givenUpAt(slipping)
        assertTrue("given up at $at s", at != null && at <= 11)
    }

    @Test fun aSlowButSteadyBackOffGoesOn() {
        assertTrue("5 cm/s", givenUpAt((1..30).map { it * 0.05 }) == null)
        // Three seconds of straightening up in the middle.
        assertTrue(givenUpAt(listOf(0.05, 0.10, 0.10, 0.09, 0.09, 0.14, 0.19, 0.24)) == null)
        assertFalse(BackOffProgress(0).stuck(4_000))
    }
}
