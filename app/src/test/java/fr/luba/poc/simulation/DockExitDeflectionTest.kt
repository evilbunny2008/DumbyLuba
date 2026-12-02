package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * 2026-12-02: straight dock exits of the Yuka mini, no rotation commanded (positions and headings from the logs). The
 * bend of the line travelled is logged, never a stop: the robot's own bend (12:54) is as large as when the awning pole
 * pushed it round (12:41).
 */
class DockExitDeflectionTest {
    private fun approach(base: Point, axis: Double) = Point(base.x + 1.5 * cos(Math.toRadians(axis)), base.y + 1.5 * sin(Math.toRadians(axis)))
    private fun run(exit: DockExit, track: List<Triple<Double, Double, Double>>): Int {
        track.forEachIndexed { i, (x, y, h) -> try { exit.step(Point(x, y), h) } catch (stop: IllegalStateException) { return i } }
        return -1
    }

    /** 12:54: bent right by itself (155° → 126°); within the corridor, the exit goes on. */
    @Test fun theRobotsOwnBendDoesNotStopTheExit() {
        val base = Point(-1.0719, -1.9001)
        val exit = DockExit(base, approach(base, 140.0), restHeading = 173.5318)
        val stopped = run(exit, listOf(Triple(-1.0719, -1.9001, 173.5), Triple(-1.1562, -1.8587, 155.4), Triple(-1.247, -1.8122, 154.0),
            Triple(-1.348, -1.7569, 149.8), Triple(-1.431, -1.7001, 148.7), Triple(-1.5206, -1.6463, 148.7), Triple(-1.6095, -1.5825, 143.4),
            Triple(-1.6741, -1.5222, 137.1), Triple(-1.7364, -1.4391, 128.6), Triple(-1.8001, -1.3538, 128.3), Triple(-1.8642, -1.263, 126.2)))
        assertEquals(-1, stopped)
        assertTrue("bend ${exit.bend}", exit.bend < -20.0)
    }

    /** 12:41: pushed round by the awning pole (not on the map): the bend is logged, the 50 cm corridor stops it. */
    @Test fun anExitPushedRoundIsStoppedByTheCorridorWithItsBendLogged() {
        val base = Point(-1.0852, -1.8876)
        val exit = DockExit(base, approach(base, 140.0), restHeading = 173.5318)
        val stopped = run(exit, listOf(Triple(-1.0852, -1.8876, 173.5), Triple(-1.1843, -1.8364, 152.2), Triple(-1.2814, -1.7892, 155.0),
            Triple(-1.3765, -1.7505, 156.4), Triple(-1.4703, -1.7098, 157.4), Triple(-1.5767, -1.6697, 161.2),
            Triple(-1.6663, -1.6416, 166.4), Triple(-1.7452, -1.6331, 177.4), Triple(-1.8371, -1.6409, 188.8),
            Triple(-1.9478, -1.6597, 188.9), Triple(-2.0666, -1.68, 190.2), Triple(-2.1745, -1.7032, 191.6)))
        if (stopped < 0) fail("not stopped")
        assertTrue("bend ${exit.bend}", exit.bend > 20.0)
    }

    /** 12:32: the same dock, a nearly straight exit. */
    @Test fun aStraightExitHasASmallBend() {
        val base = Point(-0.9574, -1.9732)
        val exit = DockExit(base, approach(base, 140.0), restHeading = 173.5318)
        assertEquals(-1, run(exit, listOf(Triple(-0.9574, -1.9732, 173.5), Triple(-1.0831, -1.8941, 147.1), Triple(-1.1747, -1.8315, 146.0),
            Triple(-1.2528, -1.771, 144.8), Triple(-1.3381, -1.7035, 143.3), Triple(-1.4249, -1.6314, 141.5),
            Triple(-1.5087, -1.5549, 139.8), Triple(-1.592, -1.4806, 138.1), Triple(-1.6703, -1.4, 136.4),
            Triple(-1.746, -1.3179, 134.6), Triple(-1.7718, -1.2869, 133.3))))
        assertTrue("bend ${exit.bend}", kotlin.math.abs(exit.bend) < 15.0)
    }
}
