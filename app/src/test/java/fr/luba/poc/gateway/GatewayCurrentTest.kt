package fr.luba.poc.gateway

import fr.luba.poc.map.PhoneGravity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 2026-12-05, user: the gateway charge should also show how many amps go in, as the pilot sees it. */
class GatewayCurrentTest {
    @Test fun theCurrentReachesThePilotWithOrWithoutTheAcceleration() {
        val tilted = GatewayHealth(batteryPercent = 64, charging = true, gravity = PhoneGravity(0.1, 0.2, 9.8), gravityAgeMs = 40, currentMa = 1234)
        val got = GatewayHealth.decode(tilted.encode())!!
        assertEquals(1234, got.currentMa); assertEquals(40, got.gravityAgeMs)
        val flat = GatewayHealth(batteryPercent = 64, charging = true, currentMa = 850)
        val back = GatewayHealth.decode(flat.encode())!!
        assertEquals(850, back.currentMa); assertNull(back.gravity)
        assertEquals(GatewayHealth.CURRENT_UNKNOWN, GatewayHealth.decode(GatewayHealth(batteryPercent = 64).encode())!!.currentMa)
    }

    @Test fun microampsOrMilliampsAnySignBecomeMilliampsIntoTheBattery() {
        assertEquals(1500, GatewayHealth.currentMa(-1_500_000, plugged = true, percent = 60))
        assertEquals(1500, GatewayHealth.currentMa(1500, plugged = true, percent = 60))
        assertEquals(-350, GatewayHealth.currentMa(350_000, plugged = false, percent = 60))
        assertEquals(GatewayHealth.CURRENT_UNKNOWN, GatewayHealth.currentMa(0, plugged = true, percent = 60))
    }

    @Test fun theBatteryLabelShowsAmps() {
        val h = GatewayHealth(batteryPercent = 64, charging = true, currentMa = 1234)
        assertEquals("+1.23A", h.currentText())
        assertEquals("-0.35A", h.copy(charging = false, currentMa = -350).currentText())
        assertEquals("64 % +1.23A", GatewayHealthText.battery(h))
        assertNull(GatewayHealth(batteryPercent = 64).currentText())
    }
}
