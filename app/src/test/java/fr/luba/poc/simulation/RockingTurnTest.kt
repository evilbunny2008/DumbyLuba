package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Multi-point turns instead of pivots in place ([PathFollower.rocking], 2026-12-06, user: "ideally the mower shouldn't
 * turn more then 25 degrees on the same spot").
 */
class RockingTurnTest {
    private val mpu = DeadReckoning.DEFAULT_METERS_PER_UNIT
    private val dpu = DeadReckoning.DEFAULT_DEGREES_PER_UNIT

    private class Run(val done: Boolean, val pivots: Int, val maxStrokeDegrees: Double, val reverses: Int, val end: Point, val maxOffLineM: Double)

    /** Ideal unicycle following [edges] with [rocking]: commands applied at once, 0.1 s steps. */
    private fun drive(edges: List<SimEdge>, start: Point, heading: Double, rocking: Boolean): Run {
        val follower = PathFollower(edges, 0, edges.size, 0.1).also { it.rocking = rocking }
        var p = start; var h = heading
        var pivots = 0; var reverses = 0
        var strokeTurn = 0.0; var maxStroke = 0.0; var lastSign = 0
        var maxOff = 0.0
        repeat(6000) {
            val c = follower.command(p, h, 150, 300, dpu, mpu)
            if (c.done) return Run(true, pivots, maxStroke, reverses, p, maxOff)
            if (c.linear == 0 && c.angular != 0) pivots++
            val sign = Integer.signum(c.linear)
            if (sign != lastSign) { strokeTurn = 0.0; if (sign < 0) reverses++ }
            lastSign = sign
            val dt = 0.1
            val dh = c.angular * dpu * dt
            // Strokes of the multi-point turn only: the steering afterwards is a rolling curve, not a turn on the spot.
            if (follower.rockingNow && c.linear != 0) { strokeTurn += abs(dh); maxStroke = maxOf(maxStroke, strokeTurn) } else if (!follower.rockingNow) strokeTurn = 0.0
            h += dh
            val v = c.linear * mpu * dt
            p = Point(p.x + v * cos(Math.toRadians(h)), p.y + v * sin(Math.toRadians(h)))
            maxOff = maxOf(maxOff, edges.minOf { fr.luba.poc.map.Geometry.distance(p, it.a, it.b) })
        }
        return Run(false, pivots, maxStroke, reverses, p, maxOff)
    }

    private val corner = listOf(SimEdge(Point(0.0, 0.0), Point(2.0, 0.0), true), SimEdge(Point(2.0, 0.0), Point(2.0, 2.0), true))
    private val uTurn = listOf(SimEdge(Point(0.0, 0.0), Point(2.0, 0.0), true), SimEdge(Point(2.0, 0.0), Point(2.0, 0.2), true), SimEdge(Point(2.0, 0.2), Point(0.0, 0.2), true))

    /** 2026-12-06 15:55, user: "going forward and turning at the same time" worked better than turning on the spot. */
    @Test fun `a right-angle corner and a U-turn are driven forward on a tight arc, without pivot or reversing`() {
        for (edges in listOf(corner, uTurn)) {
            val pivot = drive(edges, Point(0.0, 0.0), 0.0, rocking = false)
            assertTrue(pivot.done); assertTrue("the usual follower pivots", pivot.pivots > 0)
            val rock = drive(edges, Point(0.0, 0.0), 0.0, rocking = true)
            assertTrue("reached the end", rock.done)
            assertEquals("no rotation without travel", 0, rock.pivots)
            assertEquals("forward only: never reverses", 0, rock.reverses)
            assertTrue("stays near the route: ${rock.maxOffLineM}", rock.maxOffLineM < 0.45)
            assertTrue(rock.end.distance(edges.last().b) < 0.15)
        }
    }

    @Test fun `off the line by 50 degrees mid-pass it steers back on an arc instead of turning on the spot`() {
        val line = listOf(SimEdge(Point(0.0, 0.0), Point(6.0, 0.0), true))
        val rock = drive(line, Point(0.5, 0.0), 50.0, rocking = true)
        assertTrue(rock.done)
        assertEquals(0, rock.pivots)
        assertEquals("no strokes either: an arc", 0, rock.reverses)
    }

    @Test fun `a robot that does not move during the strokes ends up pivoting, so the usual blockage checks apply`() {
        val follower = PathFollower(corner, 0, corner.size, 0.1).also { it.rocking = true }
        val at = Point(2.0, 0.0)
        var pivoted = false
        repeat(PathFollower.MAX_STROKES * PathFollower.STROKE_COMMANDS + 5) {
            val c = follower.command(at, 0.0, 150, 300, dpu, mpu)
            if (c.linear == 0 && c.angular != 0) pivoted = true
        }
        assertTrue(pivoted)
        assertTrue(!follower.rockingNow)
    }
}
