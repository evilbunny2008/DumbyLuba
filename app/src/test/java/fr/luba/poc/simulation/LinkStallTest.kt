package fr.luba.poc.simulation

import fr.luba.poc.gateway.GatewayRobot
import fr.luba.poc.i18n.AppLanguage
import fr.luba.poc.i18n.I18n
import fr.luba.poc.map.Point
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class LinkStallTest {
    @After fun reset() { I18n.chosen = AppLanguage.SYSTEM; I18n.override = null }

    private fun problems() = listOf(
        GatewayRobot.linkProblem(true, null, 6, null, 1500),
        GatewayRobot.linkProblem(true, null, 0, 1800, 1500),
        GatewayRobot.linkProblem(false, null, 0, null, 1500),
        GatewayRobot.linkProblem(true, 133, 0, null, 1500),
    )

    @Test fun `congested link resumes, closed link and refused write do not, in both languages`() {
        for (language in listOf(AppLanguage.ENGLISH, AppLanguage.FRENCH)) {
            I18n.chosen = language
            val (saturated, unconfirmed, closed, refused) = problems()
            assertTrue("$language: $saturated", LinkStall.transient(saturated))
            assertTrue("$language: $unconfirmed", LinkStall.transient(unconfirmed))
            assertFalse("$language: $closed", LinkStall.transient(closed))
            assertFalse("$language: $refused", LinkStall.transient(refused))
        }
    }

    @Test fun `reason of 2026-11-30 as logged by the pilot`() {
        assertTrue(LinkStall.transient("BLE interrupted: write queue saturated (6 frames pending)"))
        assertFalse(LinkStall.transient(null))
        assertFalse(LinkStall.transient("Robot stop not confirmed by the gateway"))
    }

    /** 2027-01-01: eight congested stops in ten minutes, the mowing going on between them, and the ninth would have ended it. */
    @Test fun stopsWithProgressBetweenThemNeverReachTheLimit() {
        val streak = RecoveryStreak(LinkStall.MAX_RESUMES)
        repeat(50) { assertTrue(streak.next(Point(it * RecoveryStreak.PROGRESS_M, 0.0))); assertEquals(1, streak.count) }
    }

    @Test fun stopsAtTheSamePlaceEndAtTheLimit() {
        val streak = RecoveryStreak(3)
        assertTrue(streak.next(Point(0.0, 0.0)))
        assertTrue("backed off a little", streak.next(Point(0.3, 0.0)))
        assertTrue("position unknown", streak.next(null))
        assertFalse(streak.next(Point(0.6, 0.0)))
        assertTrue("away at last", streak.next(Point(5.0, 0.0)))
    }
}
