package fr.luba.poc.alerts

import fr.luba.poc.gateway.GatewayHealth
import fr.luba.poc.gateway.GatewayHealthText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-10, user: the gateway left in a freezer reached 1 °C with no warning on the pilot. */
class GatewayTemperatureAlertTest {
    private fun level(deciC: Int, thermal: Int = 0, prior: Severity? = null) = GatewayAlertPolicy.temperature(deciC, thermal, prior)

    @Test fun coldAndHotBatteriesAreFlagged() {
        assertNull(level(200))
        assertNull(level(GatewayAlertPolicy.TEMPERATURE_UNKNOWN))
        assertEquals(Severity.WARNING, level(10)) // the freezer reading
        assertEquals(Severity.WARNING, level(50))
        assertEquals(Severity.CRITICAL, level(0))
        assertEquals(Severity.CRITICAL, level(-50))
        assertEquals(Severity.WARNING, level(450))
        assertEquals(Severity.CRITICAL, level(500))
        assertEquals(Severity.WARNING, level(300, thermal = 3))
        assertEquals(Severity.CRITICAL, level(300, thermal = 4))
    }

    @Test fun hysteresisKeepsTheAlertUntilClearlyBack() {
        assertNull(level(60))
        assertEquals(Severity.WARNING, level(60, prior = Severity.WARNING))
        assertNull(level(71, prior = Severity.WARNING))
        assertEquals(Severity.CRITICAL, level(15, prior = Severity.CRITICAL))
        assertEquals(Severity.WARNING, level(25, prior = Severity.CRITICAL))
        assertEquals(Severity.WARNING, level(440, prior = Severity.WARNING))
        assertNull(level(420, prior = Severity.WARNING))
    }

    @Test fun belowZeroIsShownAndWarned() {
        val h = GatewayHealth(batteryTempDeciC = -35)
        assertTrue(GatewayHealthText.temperature(h), GatewayHealthText.temperature(h).contains("3") && GatewayHealthText.temperature(h) != "—")
        assertTrue(h.warnings().toString(), h.warnings().any { it.contains("°C") })
        assertEquals("—", GatewayHealthText.temperature(GatewayHealth()))
    }
}
