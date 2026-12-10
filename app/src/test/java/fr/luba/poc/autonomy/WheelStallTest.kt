package fr.luba.poc.autonomy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-10: -395 during a turn against retaining blocks interrupted the mowing without backing off. */
class WheelStallTest {
    @Test fun stallsAndOverloadsAreRecoveredHardwareFaultsAreNot() {
        for (code in listOf(-395, -394, -382, -383, -389, -350, -351, -363, -123, -124)) assertTrue("$code", WheelStall.stall(code))
        // Hall sensor, phase loss, voltage, temperature, communication: still a hard stop.
        for (code in listOf(-384, -386, -391, -392, -398, -390, -352, -354, -366, -121, -125, -2804, -1100)) assertFalse("$code", WheelStall.stall(code))
    }

    @Test fun theStallReasonIsReadAsABlockedTurnInBothLanguages() {
        assertTrue(TurnStart.refused(WheelStall.reason("-395 · The right wheel hub motor experienced phase overcurrent")))
        assertTrue(TurnStart.refused("Turn blocked: wheel stalled (-395)"))
        assertTrue(TurnStart.refused("Rotation bloquée : roue bloquée (-395)"))
    }
}
