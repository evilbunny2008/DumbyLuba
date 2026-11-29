package fr.luba.poc.ble

import fr.luba.poc.map.Point
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 2026-11-30: STOP on the pilot closed the link to the gateway, and the app looked unresponsive. The on-screen STOP
 * ([RobotBle.halt]) stops the robot and the blades and keeps the link; the notification STOP ([RobotBle.stop]) still closes it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RobotBleHaltTest {
    private val bench = RobotBench(Point(5.0, 4.0), 0.0)
    @After fun tearDown() { bench.close() }

    @Test fun `on-screen STOP stops the mowing and keeps the link`() {
        bench.mowingUnderway()
        bench.advance(20_000)
        bench.ble.halt()
        bench.until(10_000, "stopped") { !bench.state.robotRoute.running }
        bench.advance(5_000)
        assertEquals(bench.dump(), ConnectionState.Receiving, bench.state.connection)
        assertTrue(bench.state.ready)
        assertFalse("blades off", bench.sim.bladesOn)
        val still = bench.sim.position
        bench.advance(5_000)
        assertTrue("robot still", bench.sim.position.distance(still) < 0.02)
        // Progress kept: the mowing can be resumed from the resume panel.
        assertNotNull(bench.state.missionCheckpoint)
        assertTrue(bench.ble.resumeRobotRoute(bench.resumeEngine()))
        bench.until(10_000, "resumed") { bench.state.robotRoute.running }
    }

    @Test fun `notification STOP still closes the link`() {
        bench.mowingUnderway()
        bench.advance(20_000)
        bench.ble.stop()
        bench.until(5_000, "closed") { bench.state.connection == ConnectionState.Disconnected }
    }
}
