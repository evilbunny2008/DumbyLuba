package fr.luba.poc.simulation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoppedDataGapTest {
    @Test fun aGapOfAFewSecondsIsWaitedOut() {
        assertTrue(StoppedDataGap.keepWaiting(stateAgeMs = 2_100, positionAgeMs = 2_100, waitedMs = 0))
        assertTrue(StoppedDataGap.keepWaiting(stateAgeMs = 5_300, positionAgeMs = 5_300, waitedMs = 3_200))
        assertTrue("position alone stale", StoppedDataGap.keepWaiting(stateAgeMs = 500, positionAgeMs = 3_000, waitedMs = 1_000))
    }

    @Test fun givesUpAfterTheLimitOrWhenTheDataIsFresh() {
        assertFalse(StoppedDataGap.keepWaiting(stateAgeMs = 12_000, positionAgeMs = 12_000, waitedMs = StoppedDataGap.MAX_WAIT_MS))
        // Fresh reports: the refusal is something else (protection, battery): no waiting.
        assertFalse(StoppedDataGap.keepWaiting(stateAgeMs = 900, positionAgeMs = 900, waitedMs = 0))
        assertFalse(StoppedDataGap.keepWaiting(stateAgeMs = 900, positionAgeMs = null, waitedMs = 0))
    }
}
