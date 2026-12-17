package fr.luba.poc.mapsync

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PassageEndsTest {
    private fun square(id: Long, x0: Double, x1: Double) = MapShape(id, 0, listOf(Point(x0, 0.0), Point(x1, 0.0), Point(x1, 5.0), Point(x0, 5.0)), "z$id")

    @Test fun aPassageBetweenTwoRobotZonesIsAccepted() {
        val map = RobotMap(listOf(square(1, 0.0, 5.0), square(2, 9.0, 14.0)), true, "test")
        assertNull(MapSyncPlanner.passageEndsOutside(map, listOf(Point(4.0, 2.5), Point(10.0, 2.5))))
    }

    @Test fun aPassageEndingInAnAreaTheRobotDoesNotHoldIsRefused() {
        val map = RobotMap(listOf(square(1, 0.0, 5.0)), true, "test")
        assertNotNull(MapSyncPlanner.passageEndsOutside(map, listOf(Point(4.0, 2.5), Point(10.0, 2.5))))
    }

    @Test fun aPassageEndingJustInsideAZoneEdgeIsRefused() {
        val map = RobotMap(listOf(square(1, 0.0, 5.0), square(2, 9.0, 14.0)), true, "test")
        assertNotNull(MapSyncPlanner.passageEndsOutside(map, listOf(Point(4.0, 2.5), Point(9.1, 2.5))))
    }
}
