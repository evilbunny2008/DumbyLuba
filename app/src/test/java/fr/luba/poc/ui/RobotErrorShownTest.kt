package fr.luba.poc.ui

import fr.luba.poc.protocol.RobotErrorCatalog
import fr.luba.poc.protocol.RobotErrorReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-25, user: the robot's errors shown on the pilot, over every screen. */
class RobotErrorShownTest {
    private val at = 1798177996L
    private val report = RobotErrorReport(RobotErrorCatalog.describe(-1130), "systemUpdateBuf", at, at * 1000 + 600_000, earlier = true)

    @Test fun anErrorIsShownUntilDismissedOrOld() {
        // Dated by the robot: the time shown is when it happened, not when it was read.
        assertEquals(at * 1000, report.happenedAt)
        assertTrue(RobotErrorShown.shown(report, 0L, at * 1000 + 700_000))
        assertFalse(RobotErrorShown.shown(report, report.receivedAt, at * 1000 + 700_000))
        assertFalse(RobotErrorShown.shown(report, 0L, at * 1000 + RobotErrorShown.SHOWN_MS + 1))
        assertFalse(RobotErrorShown.shown(null, 0L, at * 1000))
        // Undated (instant error): when it was received.
        assertEquals(5_000L, RobotErrorReport(RobotErrorCatalog.describe(-1100), "toapp_err_code", null, 5_000L).happenedAt)
    }

    /** 2026-12-26: a momentary lift is handled and resumed by the lift handling, so it gets no banner. */
    @Test fun liftCodesGetNoBanner() {
        val lift = RobotErrorReport(RobotErrorCatalog.describe(-1030), "toapp_err_code", null, 5_000L)
        assertFalse(RobotErrorShown.shown(lift, 0L, 6_000L))
    }
}
