package fr.luba.poc.protocol

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-05 20:36, user: two "station moved" popups after a recharge; self-check 29 cleared by itself 61 s after docking. */
class StationMovedSettleTest {
    @Test fun theFirstMinuteAfterDockingIsNotShown() {
        assertTrue(SelfCheck.stationMovedSettling(29, 1_000, 1_000))
        assertTrue(SelfCheck.stationMovedSettling(29, 1_000, 62_000))
        assertFalse("still there after 90 s", SelfCheck.stationMovedSettling(29, 1_000, 1_000 + SelfCheck.STATION_MOVED_SETTLE_MS))
        assertFalse("another protection", SelfCheck.stationMovedSettling(25, 1_000, 2_000))
        assertFalse("start unknown", SelfCheck.stationMovedSettling(29, null, 2_000))
    }
}
