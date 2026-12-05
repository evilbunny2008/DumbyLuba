package fr.luba.poc.map

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 2026-12-05, user: front gate stops, inside (way out) and outside the gate (way back), saved with an RTK FIX. */
class GateSpotTest {
    private val zone = MapShape(1, 0, listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 10.0), Point(0.0, 10.0)), "Lawn")
    private val noGo = MapShape(2, 1, listOf(Point(6.0, 6.0), Point(8.0, 6.0), Point(8.0, 8.0), Point(6.0, 8.0)), "Bed")
    private val map = RobotMap(listOf(zone, noGo), true, "BLE")

    @Test fun insideAndBeyondTheMappedZonesAreAccepted() {
        assertNull(GateSpot.refusal(map, Point(3.0, 3.0), rtkFix = true))
        // Outside the gate is usually not mapped.
        assertNull(GateSpot.refusal(map, Point(14.0, 3.0), rtkFix = true))
    }

    @Test fun refusals() {
        assertNotNull("no fix", GateSpot.refusal(map, Point(3.0, 3.0), rtkFix = false))
        assertNotNull("no position", GateSpot.refusal(map, null, rtkFix = true))
        assertNotNull("in the no-go zone", GateSpot.refusal(map, Point(7.0, 7.0), rtkFix = true))
        assertNotNull("map not loaded", GateSpot.refusal(RobotMap(), Point(3.0, 3.0), rtkFix = true))
    }
}
