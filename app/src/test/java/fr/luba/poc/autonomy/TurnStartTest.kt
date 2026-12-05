package fr.luba.poc.autonomy

import fr.luba.poc.i18n.AppLanguage
import fr.luba.poc.i18n.I18n
import fr.luba.poc.map.Point
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class TurnStartTest {
    @After fun reset() { I18n.chosen = AppLanguage.SYSTEM; I18n.override = null }

    @Test fun rotationRampsUpFromStandstillAndStaysGentleAfterARefusal() {
        assertEquals(-150, TurnStart.limit(-450, 0, gentle = false))
        assertEquals(300, TurnStart.limit(450, 400, gentle = false))
        assertEquals(-450, TurnStart.limit(-450, 800, gentle = false))
        // A small correction is never raised.
        assertEquals(40, TurnStart.limit(40, 0, gentle = false))
        assertEquals(0, TurnStart.limit(0, 0, gentle = false))
        assertEquals(-200, TurnStart.limit(-450, 2_000, gentle = true))
        assertEquals(450, TurnStart.limit(450, 4_000, gentle = true))
    }

    @Test fun refusalIsTheErrorCodeInEitherLanguage() {
        assertTrue(TurnStart.refused("Robot error -2804 · The robot control is delayed due to poor Bluetooth connection"))
        assertTrue(TurnStart.refused("Erreur robot -2804 · Le contrôle du robot est retardé"))
        assertFalse(TurnStart.refused("Robot error -2801"))
        assertFalse(TurnStart.refused(null))
    }

    /** 2026-11-30: four refusals in a row at x -3.11, y -3.42. */
    @Test fun aSecondRefusalAtTheSamePlaceSaysTheRobotLooksStuck() {
        val spot = Point(-3.11, -3.42)
        assertNull(TurnStart.refusal(emptyList(), spot))
        for (language in listOf(AppLanguage.ENGLISH, AppLanguage.FRENCH)) {
            I18n.chosen = language
            val stuck = TurnStart.refusal(listOf(spot), Point(-3.0, -3.3))
            assertNotNull(stuck); assertTrue(stuck!!, stuck.contains("-3.0") || stuck.contains("-3,0"))
        }
        assertNull("elsewhere", TurnStart.refusal(listOf(spot), Point(2.0, 1.0)))
        // With the clothes line pole 0.7 m ahead, the message names it and the settings to raise.
        I18n.override = "en"
        val pole = Point(-3.80, -3.26)
        val ahead = TurnStart.obstacleAhead(spot, 167.0, listOf(pole, Point(5.0, 5.0)))
        assertEquals(pole, ahead)
        assertNull("behind the robot", TurnStart.obstacleAhead(spot, -13.0, listOf(pole)))
        val named = TurnStart.refusal(listOf(spot), spot, ahead!!.distance(spot))!!
        assertTrue(named, named.contains("0.7 m ahead") && named.contains("Turn clearance in front of obstacles"))
        val many = (1..TurnStart.MAX_PER_MISSION).map { Point(it * 3.0, 0.0) }
        assertNotNull(TurnStart.refusal(many, Point(-10.0, -10.0)))
    }

    /** 2026-11-30, 23:59:30: gentle spin sent for 40 s, heading fixed at 168.4°. */
    @Test fun aSpinThatDoesNotTurnIsReportedAsABlockedTurn() {
        val stall = PivotStall()
        var t = 0L
        val verdicts = mutableListOf<Pair<Long, PivotStall.Verdict>>()
        while (t <= 20_000L) {
            val v = stall.update(t, 0, -200, 168.4)
            if (v != PivotStall.Verdict.TURNING) verdicts += t to v
            if (v == PivotStall.Verdict.BLOCKED) break
            t += 200
        }
        // 2026-12-05, user: asked again after 3 s, again 3 s later, given up after the third 3 s.
        assertEquals(listOf(PivotStall.Verdict.RETRY, PivotStall.Verdict.RETRY, PivotStall.Verdict.BLOCKED), verdicts.map { it.second })
        assertTrue("first retry at ${verdicts[0].first} ms", verdicts[0].first in TurnStart.STALL_MS..TurnStart.STALL_MS + 400)
        assertTrue("given up at ${verdicts[2].first} ms", verdicts[2].first in 3 * TurnStart.STALL_MS..3 * TurnStart.STALL_MS + 1000)
        assertTrue(TurnStart.refused(TurnStart.blocked(1)))
        // Turning normally, or driving, never trips it; across north too.
        val turning = PivotStall()
        assertFalse((0..100).any { i -> turning.update(i * 200L, 0, 300, (355.0 + i * 3) % 360) != PivotStall.Verdict.TURNING })
        val driving = PivotStall()
        assertFalse((0..100).any { i -> driving.update(i * 200L, 120, 0, 90.0) != PivotStall.Verdict.TURNING })
    }

    /** A spin that turns after being asked again starts afresh: a later stall gets its retries again. */
    @Test fun aSpinThatTurnsAfterARetryGetsItsRetriesBack() {
        val stall = PivotStall()
        var t = 0L
        while (stall.update(t, 0, -200, 90.0) != PivotStall.Verdict.RETRY) t += 200
        assertEquals(1, stall.retried)
        t += 200; stall.update(t, 0, -200, 90.0)
        t += 200; stall.update(t, 0, -200, 70.0)
        assertEquals(0, stall.retried)
    }
}
