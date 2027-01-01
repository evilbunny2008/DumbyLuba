package fr.luba.poc.autonomy

import fr.luba.poc.autonomy.ReportStall.Step
import fr.luba.poc.simulation.TransientResume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportStallTest {
    @Test
    fun freshReportsRun() {
        val stall = ReportStall()
        assertEquals(Step.RUN, stall.step(0, false))
        assertEquals(Step.RUN, stall.step(200, false))
    }

    /** 2026-12-04 10:48: reports stopped 4.7 s while the robot camera started; the drive now waits and resumes. */
    @Test
    fun aCameraStartStallIsWaitedOut() {
        val stall = ReportStall()
        assertEquals(Step.STOP, stall.step(2100, true))
        var t = 2300L
        while (t < 6700) { assertEquals(Step.WAIT, stall.step(t, true)); t += 200 }
        assertEquals(Step.RESUMED, stall.step(6800, false))
        assertEquals(Step.RUN, stall.step(7000, false))
    }

    @Test
    fun aStallLongerThanTheHoldFails() {
        val stall = ReportStall()
        assertEquals(Step.STOP, stall.step(0, true))
        assertEquals(Step.WAIT, stall.step(ReportStall.MAX_HOLD_MS, true))
        assertEquals(Step.FAIL, stall.step(ReportStall.MAX_HOLD_MS + 1, true))
    }

    @Test
    fun aLinkThatKeepsStallingFails() {
        val stall = ReportStall()
        repeat(ReportStall.MAX_HOLDS) { n ->
            assertEquals(Step.STOP, stall.step(n * 10_000L, true))
            assertEquals(Step.RESUMED, stall.step(n * 10_000L + 3000, false))
        }
        assertEquals(Step.FAIL, stall.step(50_000, true))
    }

    @Test
    fun staleMeansOlderThanTwoSeconds() {
        assertFalse(ReportStall.stale(1000, 2000))
        assertTrue(ReportStall.stale(2001, 500))
        assertTrue(ReportStall.stale(500, 2001))
        assertTrue(ReportStall.stale(-5, 500))
    }

    /** 2026-12-05 19:58, user: a stale or missing position is waited for at least 10 s. */
    @Test fun aStaleReportIsWaitedForAtLeastTenSeconds() {
        val stall = ReportStall()
        assertEquals(Step.STOP, stall.step(0, true))
        assertEquals(Step.WAIT, stall.step(10_000, true))
        assertEquals(Step.RESUMED, stall.step(10_500, false))
    }

    /** 2027-01-01: the robot cut its blades 1 s after a 2 s gap, and the mowing stayed stopped. */
    @Test fun bladesStoppedJustAfterAStallAreAPassingFaultOnly() {
        val stall = ReportStall()
        assertFalse("no stall", TransientResume.transient(stall.bladesStopped(0)))
        stall.step(2_100, true); stall.step(2_300, false)
        assertTrue(TransientResume.transient("Route interrupted: " + stall.bladesStopped(3_300)))
        assertFalse("long after", TransientResume.transient(stall.bladesStopped(2_300 + ReportStall.AFTERMATH_MS + 1)))
    }
}
