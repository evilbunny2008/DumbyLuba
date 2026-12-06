package fr.luba.poc.simulation

import fr.luba.poc.map.GateSide
import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Holds at the front gate ([GateCrossing], user 2026-12-06): a route going beyond the inside stop waits there for the
 * gate to be opened, and the same on the way back at the outside stop.
 */
class GateCrossingTest {
    // Gate across x = 0: inside stop 1.5 m before it (room for the gate to open), outside stop 1 m beyond.
    private val inside = Point(-1.5, 0.0)
    private val outside = Point(1.0, 0.0)

    private fun route(vararg p: Point, blades: Boolean = false) = p.toList().zipWithNext().map { (a, b) -> SimEdge(a, b, blades) }

    @Test
    fun aLongEdgeThroughTheGateHoldsAtTheInsideStop() {
        val path = route(Point(-10.0, 0.3), Point(10.0, 0.3), Point(10.0, 5.0))
        val hold = GateCrossing.next(path, 0, Point(-10.0, 0.3), inside, outside)
        assertNotNull(hold); hold!!
        assertEquals(GateSide.INSIDE, hold.side)
        assertEquals(0, hold.edge)
        assertEquals(-1.5, hold.at.x, 1e-9)
        assertEquals(0.3, hold.at.y, 1e-9)
        assertEquals(0, hold.resumeIndex(path))
    }

    @Test
    fun theWayBackHoldsAtTheOutsideStop() {
        val path = route(Point(10.0, 5.0), Point(10.0, -0.2), Point(-10.0, -0.2))
        val hold = GateCrossing.next(path, 0, Point(10.0, 5.0), inside, outside)
        assertEquals(GateSide.OUTSIDE, hold?.side)
        assertEquals(1, hold?.edge)
        assertEquals(1.0, hold!!.at.x, 1e-9)
    }

    @Test
    fun aRouteThatOnlyPassesTheInsideStopDoesNotHold() {
        // Turns away along the fence before the gate.
        val path = route(Point(-10.0, 0.0), Point(-1.5, 0.5), Point(-1.5, 10.0))
        assertNull(GateCrossing.next(path, 0, Point(-10.0, 0.0), inside, outside))
    }

    @Test
    fun noStopsSavedNoHold() {
        val path = route(Point(-10.0, 0.0), Point(10.0, 0.0))
        assertNull(GateCrossing.next(path, 0, null, null, outside))
        assertNull(GateCrossing.next(path, 0, null, inside, null))
    }

    @Test
    fun releasedFromTheInsideStopTheRobotDrivesOnThenHoldsOnTheWayBack() {
        // Out through the gate, mowing beyond it, back in through the gate.
        val path = route(Point(-10.0, 0.0), Point(10.0, 0.0), Point(10.0, 0.6), Point(-10.0, 0.6))
        val atStop = Point(-1.5, 0.0)
        // Just released at the inside stop: no new hold there, the next one is outside on the way back.
        val next = GateCrossing.next(path, 0, atStop, inside, outside, released = GateSide.INSIDE)
        assertEquals(GateSide.OUTSIDE, next?.side)
        assertEquals(2, next?.edge)
    }

    @Test
    fun theRobotAlreadyPastTheGateDoesNotHoldBehindIt() {
        val path = route(Point(-10.0, 0.0), Point(10.0, 0.0))
        assertNull(GateCrossing.next(path, 0, Point(2.0, 0.0), inside, outside))
    }

    @Test
    fun aHoldOnAnEdgeEndResumesWithTheNextEdge() {
        val path = route(Point(-10.0, 0.0), Point(-1.5, 0.0), Point(5.0, 0.0))
        val hold = GateCrossing.next(path, 0, Point(-10.0, 0.0), inside, outside)!!
        assertEquals(0, hold.edge)
        assertEquals(1, hold.resumeIndex(path))
    }
}
