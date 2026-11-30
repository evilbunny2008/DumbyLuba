package fr.luba.poc.protocol

import org.junit.Assert.*
import org.junit.Test

class GatewayAccessoryTest {
    private val commands = Commands()

    @Test fun headlampOnOffAndReadPassEverythingElseIsRefused() {
        assertTrue(GatewayAccessory.allows(commands.headlamp(true)))
        assertTrue(GatewayAccessory.allows(commands.headlamp(false)))
        assertTrue(GatewayAccessory.allows(commands.headlampRead()))
        assertFalse(GatewayAccessory.allows(commands.stop()))
        assertFalse(GatewayAccessory.allows(commands.video(true)))
        assertFalse(GatewayAccessory.allows(commands.manualMow(0, 0, 60)))
        assertFalse(GatewayAccessory.allows(byteArrayOf(1, 2, 3)))
    }
}
