package fr.luba.poc.map

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 2026-12-02: a washing spot is a point of the map the robot can drive to, saved with an RTK FIX. */
class WashSpotTest {
    private val zone = MapShape(1, 0, listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 10.0), Point(0.0, 10.0)), "Lawn")
    private val noGo = MapShape(2, 1, listOf(Point(6.0, 6.0), Point(8.0, 6.0), Point(8.0, 8.0), Point(6.0, 8.0)), "Bed")
    private val map = RobotMap(listOf(zone, noGo), true, "BLE")

    @Test fun aPointInsideTheZonesWithAFixIsAccepted() = assertNull(WashSpot.refusal(map, Point(3.0, 3.0), rtkFix = true))

    @Test fun refusals() {
        assertNotNull("no fix", WashSpot.refusal(map, Point(3.0, 3.0), rtkFix = false))
        assertNotNull("no position", WashSpot.refusal(map, null, rtkFix = true))
        assertNotNull("outside the zones", WashSpot.refusal(map, Point(14.0, 3.0), rtkFix = true))
        assertNotNull("in the no-go zone", WashSpot.refusal(map, Point(7.0, 7.0), rtkFix = true))
        assertNotNull("map not loaded", WashSpot.refusal(RobotMap(), Point(3.0, 3.0), rtkFix = true))
    }
}
