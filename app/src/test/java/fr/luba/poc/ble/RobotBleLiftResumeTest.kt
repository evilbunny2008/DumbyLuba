package fr.luba.poc.ble

import fr.luba.poc.alerts.AlertKind
import fr.luba.poc.map.Point
import fr.luba.poc.simulation.RoutePhase
import fr.luba.poc.simulation.SmartFeatures
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Brief lift during a mowing with "Resume after a brief lift" on ([fr.luba.poc.diagnostics.LiftResume]): the robot
 * stops, then once level and still the lifted place is deferred to the end of the mowing and the mowing goes on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RobotBleLiftResumeTest {
    private val bench = RobotBench(Point(5.0, 4.0), 0.0)
    private val seen = linkedSetOf<String>()

    @Before fun liftResumeOn() { SmartFeatures.set(SmartFeatures.flow.value.copy(liftResume = true)) }
    @After fun tearDown() {
        SmartFeatures.set(SmartFeatures.flow.value.copy(liftResume = false))
        bench.close()
    }

    private fun collect() = bench.newEvents().forEach { e ->
        if (Regex("oulèvement|soulevé|reporté|abandonn|Reprise|reprise").containsMatchIn(e)) seen += e }
    private fun watch() { bench.sim.onTick = { collect() } }
    /** Events since the last tick included: the resume is immediate since 1.25.7, within the tick that ends the wait. */
    private fun seen(text: String) = collect().let { seen.count { it.contains(text) } }

    private fun lift() {
        bench.sim.selfCheck = 14
        bench.sim.injectError(2801)
        bench.until(30_000, "lift stop") { !bench.state.robotRoute.running }
        assertTrue(bench.dump(), bench.state.robotRoute.status.contains("2801"))
        // Put back down a few seconds later.
        bench.advance(3_000)
        bench.sim.selfCheck = 0
    }

    @Test fun `brief lift, place deferred to the end, mowing resumed on its own and finished`() {
        bench.mowingUnderway()
        watch()
        bench.advance(20_000)
        lift()
        bench.until(60_000, "automatic resume") { bench.state.robotRoute.running }
        // Brief lift: neither the mowing report nor a notification.
        assertEquals(null, bench.state.mowingReport)
        assertFalse(bench.alerted(AlertKind.LIFTED))
        assertFalse(bench.alerted(AlertKind.UNEXPECTED_STOP))
        assertTrue(seen.joinToString("\n"), seen("reportés en fin de tonte") > 0)
        assertTrue(bench.state.missionCheckpoint?.deferred.orEmpty().isNotEmpty())
        bench.until(60 * 60_000, "end of mowing") { !bench.state.robotRoute.running }
        assertEquals(seen.joinToString("\n") + "\n" + bench.dump(), RoutePhase.COMPLETE, bench.state.robotRoute.phase)
    }

    @Test fun `lifted again before getting away from the place, left to the user`() {
        bench.mowingUnderway()
        watch()
        bench.advance(20_000)
        lift()
        bench.until(60_000, "automatic resume") { bench.state.robotRoute.running }
        // Lifted again right away, still at the same place.
        lift()
        bench.advance(60_000)
        assertFalse(bench.dump(), bench.state.robotRoute.running)
        assertTrue(bench.alerted(AlertKind.RESUME_FAILED))
        // Not locked, resumable from the app: that one notification, no mowing report nor lift alerts (2026-12-01).
        assertEquals(null, bench.state.mowingReport)
        assertFalse(bench.alerted(AlertKind.LIFTED))
        assertFalse(bench.alerted(AlertKind.UNEXPECTED_STOP))
    }

    /** 2026-12-01: the robot locked itself and was unlocked on its buttons several minutes later. */
    @Test fun `robot unlocked ten minutes after the lift, mowing still resumed on its own`() {
        bench.mowingUnderway()
        watch()
        bench.advance(20_000)
        bench.sim.selfCheck = 14
        bench.sim.injectError(2801)
        bench.until(30_000, "lift stop") { !bench.state.robotRoute.running }
        bench.advance(10 * 60_000)
        assertFalse(bench.state.robotRoute.running)
        // Locked: the report and the notification come once it has stayed lifted.
        assertTrue(bench.state.mowingReport != null)
        assertTrue(bench.alerted(AlertKind.LIFTED))
        bench.sim.selfCheck = 0
        bench.until(60_000, "automatic resume") { bench.state.robotRoute.running }
    }

    /** Robot picked up after the user's STOP: never resumed by itself. */
    @Test fun `robot locked right after the user's STOP is not resumed`() {
        bench.mowingUnderway()
        watch()
        bench.advance(20_000)
        bench.ble.halt()
        bench.until(30_000, "stop") { !bench.state.robotRoute.running }
        bench.sim.selfCheck = 14
        bench.advance(5_000)
        bench.sim.selfCheck = 0
        bench.advance(60_000)
        assertFalse(bench.dump(), bench.state.robotRoute.running)
    }

    @Test fun `STOP while waiting for the robot to settle cancels the automatic resume`() {
        bench.mowingUnderway()
        watch()
        bench.advance(20_000)
        bench.sim.selfCheck = 14
        bench.sim.injectError(2801)
        bench.until(30_000, "lift stop") { !bench.state.robotRoute.running }
        bench.ble.stop()
        bench.sim.selfCheck = 0
        bench.advance(60_000)
        assertFalse(bench.state.robotRoute.running)
        assertTrue(seen.joinToString("\n"), seen("annulée") > 0)
    }
}
