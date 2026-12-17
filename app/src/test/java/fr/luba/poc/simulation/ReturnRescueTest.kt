package fr.luba.poc.simulation

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.map.RobotMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReturnRescueTest {
    private fun square(id: Long, x0: Double, x1: Double) = MapShape(id, 0, listOf(Point(x0, 0.0), Point(x1, 0.0), Point(x1, 5.0), Point(x0, 5.0)), "z$id")
    private val map = RobotMap(listOf(square(1, 0.0, 5.0), square(2, 9.0, 14.0)), true, "test")
    private val robot = RobotEnvelope.active

    @Test fun nearestZoneReachingTheDockIsChosenWithTheChassisInside() {
        val t = ReturnRescue.target(map, Point(6.0, 2.5), robot) { true }!!
        assertEquals(1L, t.zone.id)
        assertEquals(5.0 - robot.halfWidthM - ReturnRescue.INSETS_M.first(), t.point.x, 1e-6)
        assertEquals(2.5, t.point.y, 1e-6)
    }

    @Test fun aZoneThatCannotReachTheDockIsSkipped() {
        val t = ReturnRescue.target(map, Point(6.0, 2.5), robot) { it.x > 7 }!!
        assertEquals(2L, t.zone.id)
        assertTrue(t.distanceM < 4.0)
    }

    @Test fun nothingWithinReachGivesNull() {
        assertNull(ReturnRescue.target(map, Point(40.0, 2.5), robot) { true })
        assertNull(ReturnRescue.target(map, Point(6.0, 2.5), robot) { false })
    }
}
