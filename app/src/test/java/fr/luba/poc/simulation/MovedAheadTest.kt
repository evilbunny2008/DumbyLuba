package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import fr.luba.poc.map.Preview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MovedAheadTest {
    // Blades-off stretch through a gate (0 → 6 m along x), then a cutting pass.
    private val edges = listOf(
        SimEdge(Point(0.0, 0.0), Point(3.0, 0.0), false),
        SimEdge(Point(3.0, 0.0), Point(6.0, 0.0), false),
        SimEdge(Point(6.0, 0.0), Point(10.0, 0.0), true),
    )
    private fun checkpoint(edge: Int, point: Point?) = MissionCheckpoint("AA:BB", "map", "plan", edges.size, Preview(emptyList(), 0.0, 0, 0),
        true, 50, 20, 90, edge = edge, point = point, totalMeters = 4.0, startedAt = 1L)

    @Test fun robotDrivenThroughTheGateResumesWhereItStands() {
        val moved = SmartResume.movedAhead(edges, checkpoint(0, Point(1.0, 0.0)), Point(4.0, 0.2), 2L)
        assertNotNull(moved)
        assertEquals(1, moved!!.edge)
        assertTrue(moved.point!!.distance(Point(4.0, 0.0)) < 1e-6)
    }

    @Test fun smallMoveAheadStillTaken() {
        // 0.4 m ahead: going back for it would cost two pivots.
        assertNotNull(SmartResume.movedAhead(edges, checkpoint(0, Point(1.0, 0.0)), Point(1.4, 0.05), 2L))
    }

    @Test fun robotBehindOrAwayIsLeftAlone() {
        assertNull(SmartResume.movedAhead(edges, checkpoint(0, Point(2.0, 0.0)), Point(1.0, 0.0), 2L))
        assertNull(SmartResume.movedAhead(edges, checkpoint(0, Point(1.0, 0.0)), Point(4.0, 2.0), 2L))
    }

    @Test fun mowingNeverSkipped() {
        // Robot moved onto the cutting pass: the checkpoint stays.
        assertNull(SmartResume.movedAhead(edges, checkpoint(0, Point(1.0, 0.0)), Point(8.0, 0.0), 2L))
    }
}
