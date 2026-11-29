package fr.luba.poc.ble

import fr.luba.poc.Clock
import fr.luba.poc.map.Point
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 2026-11-29: a clothes line pole saved as an obstacle after the mowing was interrupted made every resume fail with
 * "Route outside the safe surface". The resume replays the stripes planned at the start; the refusal now names the new
 * obstacle and says to start a new mowing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RobotBleResumeObstacleTest {
    private val bench = RobotBench(Point(5.0, 4.0), 0.0)
    @After fun tearDown() { bench.close() }

    @Test fun `pause keeps the link, an obstacle added since on a stripe makes the resume say why`() {
        val engine = bench.mowingUnderway()
        bench.advance(20_000)
        bench.ble.pause()
        bench.until(10_000, "paused") { !bench.state.robotRoute.running }
        // Pause: link kept, progress kept.
        assertEquals(ConnectionState.Receiving, bench.state.connection)
        val checkpoint = requireNotNull(bench.state.missionCheckpoint)
        // Pole on a long stripe still to mow, saved after the start.
        val stripes = engine.edges.withIndex().filter { it.index > checkpoint.edge && it.value.cutting && it.value.meters > 3.0 }
        val e = stripes[stripes.size / 2].value
        val now = Clock.now() + 1
        bench.ble.saveObstacle(LocalObstacle("pole", ObstacleKind.POLE, (e.a.x + e.b.x) / 2, (e.a.y + e.b.y) / 2, 0.05, 0.1,
            createdAtMs = now, updatedAtMs = now, label = "clothes line"))
        try {
            bench.resumeEngine()
            fail("Resume prepared through a new obstacle")
        } catch (refused: IllegalArgumentException) {
            assertTrue(refused.message.orEmpty(), refused.message.orEmpty().contains("clothes line"))
            assertTrue(refused.message.orEmpty(), refused.message.orEmpty().contains("nouvelle tonte"))
        }
    }
}
