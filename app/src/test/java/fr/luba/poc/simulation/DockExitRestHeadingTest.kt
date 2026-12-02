package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * 2026-12-02 19:26: dock pinned down, exit line learned at 156° from the joystick, the robot publishing 154° on the dock,
 * and the exit refused against the 174° it published on the dock before ("heading 154°, axis 174°").
 */
class DockExitRestHeadingTest {
    private val base = Point(-1.7315, -1.5562)
    private fun approach(axis: Double) = Point(base.x + 1.5 * cos(Math.toRadians(axis)), base.y + 1.5 * sin(Math.toRadians(axis)))

    @Test fun aRobotOnTheLearnedLineStartsDespiteAnOlderDockHeading() {
        val exit = DockExit(base, approach(156.0), restHeading = 174.0)
        val step = exit.step(base, 154.0)
        assertTrue(step.linear > 0)
        assertEquals(154.0, step.heading, 1e-9)
    }

    @Test fun theOlderDockHeadingStillStartsToo() {
        assertTrue(DockExit(base, approach(156.0), restHeading = 174.0).step(base, 173.0).linear > 0)
    }

    @Test fun aRobotFacingNeitherIsStillRefused() {
        val refused = runCatching { DockExit(base, approach(156.0), restHeading = 174.0).step(base, 130.0) }.exceptionOrNull()
        assertTrue(refused?.message.orEmpty(), refused is IllegalStateException && refused.message.orEmpty().contains("156"))
    }
}
