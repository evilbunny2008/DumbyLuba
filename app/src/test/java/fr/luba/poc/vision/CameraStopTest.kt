package fr.luba.poc.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraStopTest {
    @Test fun `placed objects are bypassed, people, lost images and unplaced objects pause`() {
        assertEquals(CameraStop.Action.BYPASS, CameraStop.action("truck", placed = true))
        assertEquals(CameraStop.Action.BYPASS, CameraStop.action("chair", placed = true))
        assertEquals(CameraStop.Action.PAUSE, CameraStop.action("truck", placed = false))
        assertEquals(CameraStop.Action.PAUSE, CameraStop.action("person", placed = true))
        assertEquals(CameraStop.Action.PAUSE, CameraStop.action(null, placed = false))
    }

    @Test fun `people get longer to move away than a lost image`() {
        assertEquals(CameraStop.LIVING_SETTLE_MS, CameraStop.settleMs("dog"))
        assertEquals(CameraStop.STALE_SETTLE_MS, CameraStop.settleMs(null))
    }

    @Test fun `the gateway's camera abort text is recognised when its event was lost`() {
        assertTrue(CameraStop.aborted("No camera image for 2.6 s: stopped until the view is back"))
        assertTrue(CameraStop.aborted("Aucune image caméra depuis 2.6 s : arrêt jusqu'au retour de la vue"))
        assertTrue(CameraStop.aborted("Truck ahead (69 %)"))
        assertTrue(CameraStop.aborted("Camion devant (69 %)"))
        assertFalse(CameraStop.aborted("Stop requested by the pilot"))
        assertFalse(CameraStop.aborted(null))
    }

    @Test fun `lost image waits grow while it stays lost`() {
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 30_000L, 30_000L), (1..5).map { CameraStop.staleWaitMs(it) })
        assertTrue(CameraStop.obstacleAbort("Truck ahead (72 %)"))
        assertFalse(CameraStop.obstacleAbort("No camera image for 2.6 s: stopped until the view is back"))
    }
}
