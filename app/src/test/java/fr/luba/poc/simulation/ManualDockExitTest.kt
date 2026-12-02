package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** 2026-12-02: the pinned dock driven off by hand teaches the exit line. */
class ManualDockExitTest {
    private val base = Point(-1.0852, -1.8876)

    private fun along(deg: Double, d: Double, side: Double = 0.0): Point {
        val a = Math.toRadians(deg)
        return Point(base.x + d * cos(a) - side * sin(a), base.y + d * sin(a) + side * cos(a))
    }

    @Test fun aStraightJoystickExitIsLearned() {
        val exit = ManualDockExit()
        assertNull(exit.observe(base, 173.5, charging = true, manualActive = false, base = base))
        assertNull(exit.observe(along(150.0, 0.4), 150.0, charging = false, manualActive = true, base = base))
        val learned = exit.observe(along(150.0, 1.1), 150.0, charging = false, manualActive = false, base = base)
        assertNotNull(learned); learned!!
        assertEquals(150.0, learned.track, 0.5)
        assertEquals(173.5, learned.published, 0.0)
    }

    @Test fun anExitTheAppDroveOrATurningOneIsNotLearned() {
        val auto = ManualDockExit()
        auto.observe(base, 173.5, charging = true, manualActive = false, base = base)
        assertNull(auto.observe(along(150.0, 1.1), 150.0, charging = false, manualActive = false, base = base))
        val turning = ManualDockExit()
        turning.observe(base, 173.5, charging = true, manualActive = false, base = base)
        turning.observe(along(150.0, 0.5, side = 0.15), 120.0, charging = false, manualActive = true, base = base)
        assertNull(turning.observe(along(150.0, 1.1), 150.0, charging = false, manualActive = true, base = base))
    }

    @Test fun onlyAnExitFromTheDockCounts() {
        val exit = ManualDockExit()
        assertNull(exit.observe(Point(3.0, 3.0), 90.0, charging = false, manualActive = true, base = base))
        assertNull(exit.observe(Point(3.0, 4.0), 90.0, charging = false, manualActive = true, base = base))
    }
}
