package fr.luba.poc.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-02: joystick held back while mapping retraces the recorded path and erases it, as in the Mammotion app. */
class DrivenRetraceTest {
    /** East 2 m, then north 1 m, a point every 10 cm (as recorded). */
    private val trace = (0..20).map { Point(it * 0.1, 0.0) } + (1..10).map { Point(2.0, it * 0.1) }

    @Test fun onlyAStraightBackJoystickRetraces() {
        assertTrue(DrivenRetrace.straightBack(-200, 0, 400))
        assertTrue(DrivenRetrace.straightBack(-200, 90, 400))
        assertFalse("steering back", DrivenRetrace.straightBack(-200, 150, 400))
        assertFalse("forwards", DrivenRetrace.straightBack(200, 0, 400))
    }

    @Test fun theRobotReversesTowardsAPointBackAlongTheTrace() {
        val here = Point(2.0, 1.0)
        val target = DrivenRetrace.target(trace, here)!!
        assertEquals(2.0, target.x, 1e-9); assertEquals(0.5, target.y, 1e-9)
        // Facing north, the rear faces the target: straight back.
        assertEquals(-200 to 0, DrivenRetrace.command(-200, 90.0, here, target, false, 0.12))
        // Round the corner: the target is west along the first leg, the robot pivots in place first.
        val corner = Point(2.0, 0.1)
        val next = DrivenRetrace.target(trace, corner)!!
        assertTrue("$next", next.x < 1.7 && next.y < 0.01)
        val pivot = DrivenRetrace.command(-200, 90.0, corner, next, false, 0.12)
        assertEquals(0, pivot.first)
        assertTrue("heading must decrease towards 0°: $pivot", pivot.second < 0)
    }

    @Test fun theTraceIsErasedBackToTheRobot() {
        val kept = DrivenRetrace.erase(trace, Point(2.02, 0.48))
        assertEquals(Point(2.0, 0.5), kept.last())
        assertEquals(26, kept.size)
        assertEquals("off the trace: unchanged", trace, DrivenRetrace.erase(trace, Point(1.0, 1.5)))
        assertNull("nothing left behind the start", DrivenRetrace.target(trace.take(3), Point(0.0, 0.0)))
    }
}
