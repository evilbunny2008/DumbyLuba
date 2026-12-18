package fr.luba.poc.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkParkTest {
    private val docked = LinkPark.Situation(viaGateway = true, chargeState = 1, screenActivity = false, autonomous = false,
        syncing = false, remoteLeg = false, rechargeCycle = false, checkpoint = false, resumePending = false, relay = false)

    @Test fun aChargingRobotWithNothingToDoIsIdle() {
        assertTrue(LinkPark.idle(docked))
        assertTrue(LinkPark.idle(docked.copy(chargeState = 2)))
    }

    @Test fun anythingGoingOnKeepsTheLink() {
        listOf(docked.copy(viaGateway = false), docked.copy(chargeState = 0), docked.copy(chargeState = null),
            docked.copy(screenActivity = true), docked.copy(autonomous = true), docked.copy(syncing = true),
            docked.copy(remoteLeg = true), docked.copy(rechargeCycle = true), docked.copy(checkpoint = true),
            docked.copy(resumePending = true), docked.copy(relay = true)).forEach { assertFalse(it.toString(), LinkPark.idle(it)) }
    }

    @Test fun theLinkClosesOnlyAfterTwoMinutesOfUnbrokenIdle() {
        var since = LinkPark.since(0L, true, 1_000L)
        assertEquals(1_000L, since)
        since = LinkPark.since(since, true, 61_000L)
        assertFalse(LinkPark.due(since, 61_000L))
        since = LinkPark.since(since, false, 91_000L)
        assertEquals(0L, since)
        assertFalse(LinkPark.due(since, 500_000L))
        since = LinkPark.since(since, true, 121_000L)
        assertFalse(LinkPark.due(since, 240_000L))
        assertTrue(LinkPark.due(since, 241_000L))
    }
}
