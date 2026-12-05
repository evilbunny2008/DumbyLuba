package fr.luba.poc.manual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-05: the supervision tick lasts 5 minutes after the last joystick input. */
class SupervisionLeaseTest {
    private var clock = 1_000L
    private val lease = SupervisionLease { clock }

    @Test fun tickedItLastsFiveMinutesAfterTheLastInput() {
        lease.set(true)
        clock += 4 * 60_000L
        lease.renew()
        clock += 4 * 60_000L
        assertTrue(lease.active)
        clock += 60_000L
        assertFalse(lease.active)
    }

    @Test fun anInputNeverRevivesALapsedTick() {
        lease.set(true)
        clock += SupervisionLease.DURATION_MS
        lease.renew()
        assertFalse(lease.active)
        lease.expireIfLapsed()
        assertEquals(0L, lease.until)
    }

    @Test fun untickingEndsItAtOnce() {
        lease.set(true)
        lease.set(false)
        lease.renew()
        assertFalse(lease.active)
    }
}
