package fr.luba.poc.gateway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GattWatchTest {
    private val watch = GattWatch().apply { opened() }
    private fun run(from: Long, to: Long, tracking: Boolean, queued: Int = 0, inFlight: Long? = null) =
        (from..to step 250).flatMap { watch.tick(it, tracking, queued, inFlight) }

    @Test fun aSummaryEveryFiveSecondsWhileDriving() {
        watch.parameters(mapOf("intervalMs" to 30.0))
        watch.tick(1000, true, 0, null)
        listOf(60, 80, 400).forEach { watch.wrote(it, ok = true, setpoint = true) }
        watch.wrote(0, ok = false, setpoint = false)
        watch.rssi(-50); watch.rssi(-70)
        watch.notified(1100); watch.notified(2900)
        val entry = run(1250, 6000, tracking = true).single()
        assertEquals(GattWatch.EVENT, entry.event)
        assertEquals(listOf(3, 180, 400, 1, -60, -70, 30.0), listOf("writes", "writeAvgMs", "writeMaxMs", "writesFailed", "rssiAvg", "rssiMin", "intervalMs").map { entry.fields[it] })
        assertEquals("silence still running", 3100L, entry.fields["silenceMaxMs"])
        assertEquals("starts afresh", 0, run(6250, 11000, tracking = true).single().fields["writes"])
    }

    @Test fun nothingWhileParked() {
        watch.tick(1000, false, 0, null); watch.wrote(50, ok = true, setpoint = false)
        assertTrue(run(1250, 20000, tracking = false).isEmpty())
    }

    @Test fun oneEntryPerStall() {
        watch.tick(1000, true, 0, null)
        assertEquals(listOf(GattWatch.STALL_EVENT), run(1250, 3000, true, queued = 5).map { it.event })
        assertTrue("already said", watch.stall(3100, 6, 200) == null)
        run(3250, 3500, true)
        assertEquals("a write that hangs", listOf(GattWatch.STALL_EVENT), run(3750, 4000, true, inFlight = 1200).map { it.event })
    }
}
