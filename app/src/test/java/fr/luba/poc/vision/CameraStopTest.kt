package fr.luba.poc.vision

import org.junit.Assert.assertEquals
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
}
