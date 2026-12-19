package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import fr.luba.poc.map.PhoneTilt
import kotlin.math.tan

/**
 * 2026-12-10, user: compensate better on slopes and turn uphill, more for steeper slopes; the mower kept going into
 * the fence on the slope by the footpath. Short passes back and forth across a slope that pushes the robot sideways by
 * a share of the distance it drives: with [SlopeMemory] each pass starts already turned uphill, instead of drifting
 * downhill until the trim builds up again.
 */
class SlopeMemoryTest {
    private val mpu = 0.00105
    private val dpu = 0.11

    /**
     * Passes of [lengthM] along x, alternately east and west, 0.2 m apart up the slope (+y); the ground pushes the robot
     * towards −y by [slip] of the distance driven; heading follows the command 0.4 s late. Largest downhill offset of
     * each pass from its line.
     */
    private var simHeading = 0.0

    /** Phone lying top-left on the robot ([MOUNT]) on ground rising towards +y by [tangent]: its accelerometer reading. */
    private fun phone(tangent: Double) = PhoneTilt.gravity(tangent * sin(Math.toRadians(simHeading)),
        -tangent * cos(Math.toRadians(simHeading)), MOUNT)

    private fun mow(slip: Double, memory: SlopeMemory?, passes: Int = 10, lengthM: Double = 2.5, sensor: TiltSlip? = null,
                    yaw: Double = 0.0): List<Double> = (0 until passes).map { k ->
        val y = 0.2 * k
        val east = k % 2 == 0
        val a = Point(if (east) 0.0 else lengthM, y); val b = Point(if (east) lengthM else 0.0, y)
        val follower = PathFollower(listOf(SimEdge(a, b, true)), 0, 1, 0.12).also { it.slope = memory; it.slipSensor = sensor }
        var x = a.x; var py = a.y; var heading = if (east) 0.0 else 180.0
        val lag = ArrayDeque(List(2) { 0.0 })
        var worst = 0.0
        for (step in 0 until 400) {
            simHeading = heading
            val c = follower.command(Point(x, py), heading, 300, 351, dpu, mpu, 80)
            if (c.done) break
            lag.addLast(c.angular * dpu); heading += lag.removeFirst() * 0.2
            // Yaw towards downhill (−y) of [yaw] °/s while moving: clockwise heading east, anticlockwise heading west.
            if (c.linear > 0) heading += -cos(Math.toRadians(heading)) * yaw * 0.2
            val v = c.linear * mpu * 0.2
            x += v * cos(Math.toRadians(heading)); py += v * sin(Math.toRadians(heading)) - slip * v
            worst = maxOf(worst, y - py)
        }
        follower.command(b, heading, 300, 351, dpu, mpu, 80)
        worst
    }

    @Test fun `passes on a slope start turned uphill once the slope is known`() {
        for (degrees in listOf(5.0, 12.0)) {
            val slip = sin(Math.toRadians(degrees))
            val without = mow(slip, null)
            val with = mow(slip, SlopeMemory())
            println("SLOPE ${degrees}°: without %s | with %s".format(without.joinToString { "%.2f".format(it) }, with.joinToString { "%.2f".format(it) }))
            // First passes alike (nothing known yet); then far less downhill drift than starting from zero each pass.
            assertEquals(without[0], with[0], 0.02)
            val late = with.drop(4).max(); val lateWithout = without.drop(4).max()
            assertTrue("$degrees°: $late vs $lateWithout", late < lateWithout * 0.7)
            assertTrue("$degrees°: $late", late < 0.08)
        }
    }

    /** Steep slope (20°): the uphill angle is no longer capped at 12°. */
    @Test fun `a steep slope gets more than the former 12 degree cap`() {
        val slip = sin(Math.toRadians(20.0))
        val with = mow(slip, SlopeMemory(), passes = 12)
        println("SLOPE 20°: ${with.joinToString { "%.2f".format(it) }}")
        // Held at 12° it stayed 0.28 m downhill; what is left is the turn from the line to the uphill angle at each start.
        assertTrue("${with.drop(6)}", with.drop(6).max() < 0.12)
    }

    /**
     * The gateway phone's tilt gives the slope before any slip: the first pass already turns uphill (mount known from the
     * flat-ground reference), and the slip per unit of slope (0.8 here, 0.5 assumed) is fitted from the passes.
     */
    @Test fun `the phone tilt turns the mower uphill from the first pass`() {
        for (degrees in listOf(8.0, 15.0)) {
            val tangent = tan(Math.toRadians(degrees))
            val slip = 0.8 * tangent
            val without = mow(slip, null)
            val tilt = mow(slip, null, sensor = TiltSlip({ phone(tangent) }, MOUNT))
            println("TILT ${degrees}°: without %s | tilt %s".format(without.joinToString { "%.2f".format(it) }, tilt.joinToString { "%.2f".format(it) }))
            assertTrue("$degrees° first pass: ${tilt[0]} vs ${without[0]}", tilt[0] < without[0] * 0.8)
            // Left: the turn from the line's heading to the uphill angle at the start of each pass.
            assertTrue("$degrees° later: ${tilt.drop(3)}", tilt.drop(3).max() < without.max() * 0.6)
        }
    }

    /** Mount unknown (automatic, never saved): the tilt is learnt from the slips of the first lines, then used. */
    @Test fun `an unknown mount is learnt from the first passes`() {
        val tangent = tan(Math.toRadians(12.0))
        val slip = 0.8 * tangent
        val without = mow(slip, null)
        val tilt = mow(slip, null, sensor = TiltSlip({ phone(tangent) }, null))
        println("TILT unknown mount: without %s | tilt %s".format(without.joinToString { "%.2f".format(it) }, tilt.joinToString { "%.2f".format(it) }))
        assertTrue("${tilt.drop(6)} vs ${without.drop(6)}", tilt.drop(6).max() < without.drop(6).max() * 0.6)
    }

    /**
     * 2026-12-12, fence along the footpath: an expected slip of the wrong sign (tilted phone holder) held the mower
     * downhill until it left the area. Ground pushing it right by [slip], expectation of a strong slip to the left:
     * dropped once the robot is off its line to the right, then the line's own measurement takes over.
     */
    @Test fun `a wrong expected slip is dropped before the mower leaves its line`() {
        val wrong = object : PathFollower.SlipSensor {
            override fun expected() = 0.3
            override fun observe(measured: Double, metres: Double) {}
            override fun commit() {}
        }
        val slip = 0.15
        fun drive(sensor: PathFollower.SlipSensor?): Pair<Double, PathFollower> {
            val east = PathFollower(listOf(SimEdge(Point(0.0, 0.0), Point(6.0, 0.0), true)), 0, 1, 0.12).also { it.slipSensor = sensor }
            var x = 0.0; var y = 0.0; var heading = 0.0; var worst = 0.0
            val lag = ArrayDeque(List(2) { 0.0 })
            for (step in 0 until 400) {
                val c = east.command(Point(x, y), heading, 300, 351, dpu, mpu, 80)
                if (c.done) break
                lag.addLast(c.angular * dpu); heading += lag.removeFirst() * 0.2
                val v = c.linear * mpu * 0.2
                x += v * cos(Math.toRadians(heading)); y += v * sin(Math.toRadians(heading)) - slip * v
                worst = maxOf(worst, -y)
            }
            return worst to east
        }
        val (plain, _) = drive(null)
        val (worst, follower) = drive(wrong)
        println("WRONG EXPECTATION: worst %.2f m right of the line (no expectation %.2f)".format(worst, plain))
        // 0.30 m without dropping it (the field: 0.27–0.35 m, out of the area).
        assertTrue("$worst vs $plain", worst < 0.22)
        assertEquals(1, follower.droppedExpectations)
    }

    /**
     * 2026-12-15, fence out front: after each U-turn the robot arrives uphill of its pass and converges to it; that alone
     * dropped the right expectation (21 lines of one leg), and the passes ran towards the fence with little trim.
     * Ground pushing it right by [slip], expectation right: kept while it converges, so it stays off the fence side.
     */
    @Test fun `arriving uphill of the line after a turn keeps the expected slip`() {
        val slip = 0.15
        val right = object : PathFollower.SlipSensor {
            override fun expected() = -slip
            override fun observe(measured: Double, metres: Double) {}
            override fun commit() {}
        }
        fun drive(sensor: PathFollower.SlipSensor?): Pair<Double, PathFollower> {
            val east = PathFollower(listOf(SimEdge(Point(0.0, 0.0), Point(5.0, 0.0), true)), 0, 1, 0.12).also { it.slipSensor = sensor }
            // 15 cm uphill (left) of the line, heading along it: the way out of a U-turn.
            var x = 0.0; var y = 0.15; var heading = 0.0; var worst = 0.0
            val lag = ArrayDeque(List(2) { 0.0 })
            for (step in 0 until 400) {
                val c = east.command(Point(x, y), heading, 300, 351, dpu, mpu, 80)
                if (c.done) break
                lag.addLast(c.angular * dpu); heading += lag.removeFirst() * 0.2
                val v = c.linear * mpu * 0.2
                x += v * cos(Math.toRadians(heading)); y += v * sin(Math.toRadians(heading)) - slip * v
                if (x > 1.0) worst = maxOf(worst, -y)
            }
            return worst to east
        }
        val (plain, _) = drive(null)
        val (worst, follower) = drive(right)
        println("UPHILL ARRIVAL: worst %.2f m downhill of the line (no expectation %.2f), dropped %d".format(worst, plain, follower.droppedExpectations))
        assertEquals(0, follower.droppedExpectations)
        assertTrue("$worst vs $plain", worst < plain - 0.015)
    }

    /**
     * 2026-12-19, front fence: one leg dropped the expected slip on 7 lines and, from the 2nd, ignored it for the rest of
     * the leg. One leg back and forth across a slope, expectation constant (right): wrong on every west pass (dropped
     * there), right on the east ones, which keep using it after two dropped west passes: early in the last pass the
     * estimate is the expectation's (until 1.49.48 only the pass's own few decimetres of measurement, about −0.02).
     */
    @Test fun `an expectation dropped on two lines still helps the later lines of the leg`() {
        val slip = 0.12
        val right = object : PathFollower.SlipSensor {
            override fun expected() = -slip
            override fun observe(measured: Double, metres: Double) {}
            override fun commit() {}
        }
        val ys = listOf(0.0, 0.6, 1.2, 1.8, 2.4)
        val edges = ys.flatMapIndexed { k, y ->
            val east = k % 2 == 0
            val line = SimEdge(Point(if (east) 0.0 else 3.0, y), Point(if (east) 3.0 else 0.0, y), true)
            if (k == ys.lastIndex) listOf(line) else listOf(line, SimEdge(line.b, Point(line.b.x, ys[k + 1]), true))
        }
        var earlyEstimate: Double? = null
        fun drive(sensor: PathFollower.SlipSensor?): Pair<Double, PathFollower> {
            val follower = PathFollower(edges, 0, edges.size, 0.12).also { it.slipSensor = sensor }
            var x = 0.0; var y = 0.0; var heading = 0.0; var worst = 0.0
            earlyEstimate = null
            val lag = ArrayDeque(List(2) { 0.0 })
            for (step in 0 until 6000) {
                val c = follower.command(Point(x, y), heading, 300, 351, dpu, mpu, 80)
                if (c.done) break
                lag.addLast(c.angular * dpu); heading += lag.removeFirst() * 0.2
                val v = c.linear * mpu * 0.2
                x += v * cos(Math.toRadians(heading)); y += v * sin(Math.toRadians(heading)) - slip * v
                if (follower.index == edges.lastIndex && x in 0.2..1.5) worst = maxOf(worst, ys.last() - y)
                if (follower.index == edges.lastIndex && x >= 0.6 && earlyEstimate == null)
                    earlyEstimate = follower.slopeDiagnostics()["slopeEstimate"] as Double
            }
            return worst to follower
        }
        val (plain, _) = drive(null)
        val (worst, follower) = drive(right)
        println("LEG AFTER DROPS: last pass worst %.2f m downhill (no expectation %.2f), dropped %d, early estimate %.3f"
            .format(worst, plain, follower.droppedExpectations, earlyEstimate))
        assertTrue("${follower.droppedExpectations}", follower.droppedExpectations >= 2)
        assertTrue("$earlyEstimate", earlyEstimate!! < -0.08)
        assertTrue("$worst vs $plain", worst <= plain + 0.01)
    }

    /**
     * 2026-12-19, flat passes: the expectation from the phone tilt was wrong on every line (21 dropped) and, used again
     * on each new line, made the robot weave. Wrong on every line: off for the rest of the leg after 2 lines in a row.
     */
    @Test fun `an expectation wrong on two lines in a row is off for the rest of the leg`() {
        // Real slope (slip downhill, towards -y); the expectation has the wrong sign on every pass, east and west.
        val slip = 0.12
        var heading = 0.0
        var switchedOff = false
        val wrong = object : PathFollower.SlipSensor {
            override fun expected() = if (cos(Math.toRadians(heading)) > 0) slip else -slip
            override fun observe(measured: Double, metres: Double) {}
            override fun commit() {}
            override fun switchOff() { switchedOff = true }
            override fun switchedOff() = switchedOff
        }
        val ys = listOf(0.0, 0.6, 1.2, 1.8, 2.4, 3.0)
        val edges = ys.flatMapIndexed { k, y ->
            val east = k % 2 == 0
            val line = SimEdge(Point(if (east) 0.0 else 3.0, y), Point(if (east) 3.0 else 0.0, y), true)
            if (k == ys.lastIndex) listOf(line) else listOf(line, SimEdge(line.b, Point(line.b.x, ys[k + 1]), true))
        }
        fun drive(sensor: PathFollower.SlipSensor?): Triple<Double, PathFollower, Any?> {
            val follower = PathFollower(edges, 0, edges.size, 0.12).also { it.slipSensor = sensor }
            var x = 0.0; var y = 0.0; var worst = 0.0; var off: Any? = null
            heading = 0.0
            val lag = ArrayDeque(List(2) { 0.0 })
            for (step in 0 until 8000) {
                val c = follower.command(Point(x, y), heading, 300, 351, dpu, mpu, 80)
                if (c.done) break
                lag.addLast(c.angular * dpu); heading += lag.removeFirst() * 0.2
                val v = c.linear * mpu * 0.2
                x += v * cos(Math.toRadians(heading)); y += v * sin(Math.toRadians(heading)) - slip * v
                if (follower.index >= edges.size - 3) {
                    worst = maxOf(worst, abs(y - ys[if (follower.index == edges.lastIndex) ys.lastIndex else ys.lastIndex - 1]).takeIf { follower.index != edges.size - 2 } ?: 0.0)
                    if (off == null) off = follower.slopeDiagnostics()["slopeOff"]
                }
            }
            return Triple(worst, follower, off)
        }
        val (plain, _, _) = drive(null)
        val (worst, follower, off) = drive(wrong)
        println("WRONG EVERY LINE: dropped %d, off %s, last passes worst %.3f m (no expectation %.3f)".format(follower.droppedExpectations, off, worst, plain))
        assertEquals(2, follower.droppedExpectations)
        assertEquals(true, off)
        assertTrue("$worst vs $plain", worst <= plain + 0.01)
        // The next leg (a recovery) starts with it off: no 2 more wrong lines.
        val (_, next, _) = drive(wrong)
        assertEquals(0, next.droppedExpectations)
    }

    @Test fun `the tilt expectation switched off stays off for the next legs, then comes back`() {
        val tilt = TiltSlip({ null }, 0.0)
        assertFalse(tilt.switchedOff())
        tilt.switchOff()
        assertTrue(tilt.switchedOff())
    }

    @Test fun `sloping ground slows the mower and the speed comes back past the hold distance`() {
        var degrees: Double? = 8.0
        val tilted = object : PathFollower.SlipSensor {
            override fun expected(): Double? = null
            override fun observe(measured: Double, metres: Double) {}
            override fun commit() {}
            override fun slopeDegrees() = degrees
        }
        val follower = PathFollower(listOf(SimEdge(Point(0.0, 0.0), Point(10.0, 0.0), true)), 0, 1, 0.12)
        val slow = (PathFollower.SLOPE_SLOW_MPS / mpu).toInt()
        // No slope source at all (pilot tracking, ESP32 parity): unchanged.
        assertEquals(400, follower.slopeSpeedLimit(Point(0.0, 0.0), 400, mpu))
        follower.slipSensor = tilted
        assertEquals(slow.toDouble(), follower.slopeSpeedLimit(Point(1.0, 0.0), 400, mpu).toDouble(), 1.0)
        // Below the slow speed already: kept.
        assertEquals(100, follower.slopeSpeedLimit(Point(1.0, 0.0), 100, mpu))
        // Flat again: held for SLOPE_SLOW_HOLD_M, then full speed.
        degrees = 2.0
        assertEquals(slow.toDouble(), follower.slopeSpeedLimit(Point(2.0, 0.0), 400, mpu).toDouble(), 1.0)
        assertEquals(400, follower.slopeSpeedLimit(Point(1.0 + PathFollower.SLOPE_SLOW_HOLD_M + 0.1, 0.0), 400, mpu))
        // Gentle tilt but a slip remembered there: slowed.
        follower.slope = SlopeMemory().also { m ->
            repeat(10) { m.observe(Point(5.0, 0.0), 0.0, 1.0, -0.08, 0.5) }; m.commit() }
        assertTrue(follower.slopeSpeedLimit(Point(5.0, 0.0), 400, mpu) < 400)
    }

    private companion object { const val MOUNT = 90.0 }

    @Test fun `a line learns only across its own direction and both ways agree`() {
        val m = SlopeMemory()
        assertNull(m.slip(Point(0.5, 0.5)))
        // East-west line (left normal +y): slip 0.1 towards −y.
        repeat(3) { m.observe(Point(0.5, 0.5), 0.0, 1.0, -0.1, 1.0); m.commit() }
        val s = requireNotNull(m.slip(Point(0.5, 0.5)))
        assertEquals(-0.1, s.y, 0.02); assertEquals(0.0, s.x, 1e-9)
        // The same line driven west (left normal −y) measures +0.1: the same slip.
        m.observe(Point(0.5, 0.5), 0.0, -1.0, 0.1, 1.0); m.commit()
        assertEquals(-0.1, m.slip(Point(0.5, 0.5))!!.y, 0.02)
        // A north-south line measures the other component, the first one kept.
        repeat(3) { m.observe(Point(0.5, 0.5), -1.0, 0.0, -0.05, 1.0); m.commit() }
        val both = m.slip(Point(0.5, 0.5))!!
        assertEquals(0.05, both.x, 0.02); assertEquals(-0.1, both.y, 0.02)
        // Nothing far away; neighbours count.
        assertNull(m.slip(Point(5.5, 5.5)))
        assertTrue(abs(m.slip(Point(1.5, 0.5))!!.y) > 0.05)
    }

    /**
     * 2026-12-13, by the fence along the footpath: the robot yawed downhill harder than its heading loop held, so the
     * measured slip stayed small and the trim was built again from zero on every pass. The trim each line ended with is
     * now remembered by place and the next pass there starts from it.
     */
    @Test fun `passes against a downhill yaw start from the trim the previous ones needed`() {
        val without = mow(0.0, null, passes = 8, lengthM = 5.0, yaw = 4.0)
        val memory = SlopeMemory()
        val with = mow(0.0, memory, passes = 8, lengthM = 5.0, yaw = 4.0)
        assertTrue("trim remembered", memory.trim(Point(2.5, 0.6)) != null)
        assertTrue("later passes stay closer: without $without, with $with", with.drop(4).max() < without.drop(4).max() - 0.03)
    }

    @Test fun `remembered trim survives a save and restore`() {
        val memory = SlopeMemory()
        memory.observeTrim(Point(0.5, 0.5), 0.0, 1.0, 0.15, 2.0); memory.commit()
        val copy = SlopeMemory().also { it.restore(memory.toJson()) }
        val t = requireNotNull(copy.trim(Point(0.5, 0.5)))
        assertEquals(requireNotNull(memory.trim(Point(0.5, 0.5))).y, t.y, 1e-9)
        assertNull("no slip invented", copy.slip(Point(0.5, 0.5)))
    }
}
