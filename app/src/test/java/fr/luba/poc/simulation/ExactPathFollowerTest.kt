package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class ExactPathFollowerTest {
    /** Approach on the flat, a sharp turn into a narrow channel, out the far end. */
    private val path = listOf(Point(0.0, 0.0), Point(2.0, 0.0), Point(2.0, 3.0), Point(3.5, 3.0))

    private class Robot(var p: Point, var heading: Double) {
        fun step(linear: Int, angular: Int, dt: Double = 0.2) {
            heading += angular * DeadReckoning.DEFAULT_DEGREES_PER_UNIT * dt
            val v = linear * DeadReckoning.DEFAULT_METERS_PER_UNIT * dt
            val r = Math.toRadians(heading)
            p = Point(p.x + v * cos(r), p.y + v * sin(r))
        }
    }

    /** Runs the follower; [push] may move the robot sideways at a given step. Returns the commands and max offset. */
    private fun run(follower: ExactPathFollower, robot: Robot, linear: Int = 180, pivot: Int = 120,
                    push: (Int, Robot) -> Unit = { _, _ -> }): Pair<List<ExactPathFollower.Command>, Double> {
        val commands = mutableListOf<ExactPathFollower.Command>()
        var worst = 0.0
        for (i in 0 until 3000) {
            push(i, robot)
            val c = follower.command(robot.p, robot.heading, linear, pivot)
            commands += c
            if (c.done) break
            if (c.mode == ExactPathFollower.Mode.FOLLOW) worst = maxOf(worst, c.offM)
            robot.step(c.linear, c.angular)
        }
        return commands to worst
    }

    @Test fun `drives the path exactly, pivoting in place at sharp corners`() {
        val robot = Robot(Point(0.0, 0.0), 0.0)
        val (commands, worst) = run(ExactPathFollower(path), robot)
        assertTrue("reaches the end", commands.last().done)
        assertTrue("ends on the end point: ${robot.p}", robot.p.distance(path.last()) <= ExactPathFollower.ARRIVE_M + 0.02)
        assertTrue("stays on the line while following: $worst", worst <= ExactPathFollower.DRIFT_M)
        assertTrue("pivots in place at the corners", commands.any { it.linear == 0 && it.angular != 0 })
        assertTrue("never drives backwards", commands.all { it.linear >= 0 })
    }

    @Test fun `at crawling speed it still drives the path exactly`() {
        // The runner's speeds (MowPathRunner.LINEAR / PIVOT): steering scaled down with the speed, no weave.
        val robot = Robot(Point(0.0, 0.0), 0.0)
        val (commands, worst) = run(ExactPathFollower(path), robot, linear = 80, pivot = 60)
        assertTrue("reaches the end", commands.last().done)
        assertTrue("ends on the end point: ${robot.p}", robot.p.distance(path.last()) <= ExactPathFollower.ARRIVE_M + 0.02)
        assertTrue("stays on the line while following: $worst", worst <= ExactPathFollower.DRIFT_M)
        assertTrue("never faster than asked", commands.all { it.linear <= 80 && abs(it.angular) <= 60 })
    }

    @Test fun `a sideways slide sends it back to the veer-off point, then it carries on`() {
        val robot = Robot(Point(0.0, 0.0), 0.0)
        val follower = ExactPathFollower(path)
        var slidAt: Point? = null
        val (commands, _) = run(follower, robot) { i, r ->
            // Halfway up the channel, the robot slides 20 cm sideways.
            if (slidAt == null && r.p.y > 1.5 && r.p.x > 1.9) { slidAt = Point(2.0, r.p.y); r.p = Point(r.p.x + 0.2, r.p.y) }
        }
        val returning = commands.filter { it.mode == ExactPathFollower.Mode.RETURN }
        assertTrue("returns after the slide", returning.isNotEmpty())
        val rejoin = assertNotNull(returning.first().rejoin).let { returning.first().rejoin!! }
        assertTrue("rejoins where it veered off: $rejoin vs $slidAt", rejoin.distance(slidAt!!) <= 0.1)
        assertTrue("pivots on the spot to face it", returning.any { it.linear == 0 && it.angular != 0 })
        assertTrue("turns back to the path direction", commands.any { it.mode == ExactPathFollower.Mode.REALIGN })
        assertTrue("then finishes the path", commands.last().done)
    }

    @Test fun `resume picks the nearest part of the path`() {
        val (segment, at) = ExactPathFollower.nearest(path, Point(2.3, 1.2))
        assertEquals(1, segment)
        assertTrue(at.distance(Point(2.0, 1.2)) < 1e-9)
        val follower = ExactPathFollower(path, segment)
        val robot = Robot(Point(2.0, 1.2), 90.0)
        val (commands, _) = run(follower, robot)
        assertTrue(commands.last().done)
        assertTrue("never goes back to the start", commands.none { it.segment == 0 })
    }
}
