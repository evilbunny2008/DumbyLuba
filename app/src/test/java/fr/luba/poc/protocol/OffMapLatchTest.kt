package fr.luba.poc.protocol

import fr.luba.poc.autonomy.LegSpec
import fr.luba.poc.diagnostics.NavSafety
import fr.luba.poc.map.*
import fr.luba.poc.simulation.PointPlanner
import org.junit.Assert.*
import org.junit.Test
import fr.luba.poc.autonomy.TiltMountSpec
import fr.luba.poc.map.PhoneGravity

/** 2026-10-20: self-check 25 beyond the mapped zones does not prevent the blade-OFF moves there. */
class OffMapLatchTest {
    private val zone = listOf(Point(0.0, 0.0), Point(20.0, 0.0), Point(20.0, 20.0), Point(0.0, 20.0))
    private val map = RobotMap(listOf(MapShape(1, 0, zone)), true, "BLE")

    @Test fun onlySelfCheck25BeyondTheMapWithClearSensorsIsIgnored() {
        assertTrue(OffMapLatch.ignored(25L, 0, beyond = true))
        assertFalse("inside the zones: collision lock", OffMapLatch.ignored(25L, 0, beyond = false))
        assertFalse("bumper pressed", OffMapLatch.ignored(25L, 1, beyond = true))
        assertFalse("sensors unknown", OffMapLatch.ignored(25L, null, beyond = true))
        assertFalse("STOP lock", OffMapLatch.ignored(11L, 0, beyond = true))
        assertFalse("other protection", OffMapLatch.ignored(41L, 0, beyond = true))
        assertTrue(OffMapLatch.movable(10L, 0, beyond = false))
        // Joystick: 25 without contact ignored inside the zones too (2026-12-02, lawn turning to gravel), never with a bumper bit.
        assertTrue(OffMapLatch.joystickIgnored(25L, 0))
        assertFalse("bumper pressed", OffMapLatch.joystickIgnored(25L, 1))
        assertFalse("sensors unknown", OffMapLatch.joystickIgnored(25L, null))
        assertFalse("STOP lock", OffMapLatch.joystickIgnored(11L, 0))
        assertFalse(OffMapLatch.movable(25L, 0, beyond = false))
        // Mowing: 25 with no contact code and clear sensors is leaving the path, inside the zones too (2026-12-24).
        assertTrue(OffMapLatch.offPath(25L, 0))
        assertFalse("bumper pressed", OffMapLatch.offPath(25L, 1))
        assertFalse("lift", OffMapLatch.offPath(25L, 4))
        assertFalse("sensors unknown", OffMapLatch.offPath(25L, null))
        assertFalse("other protection", OffMapLatch.offPath(41L, 0))
    }

    @Test fun anAreaAddedOnThePhoneIsBeyondTheRobotMap() {
        val added = listOf(Point(20.0, 0.0), Point(30.0, 0.0), Point(30.0, 20.0), Point(20.0, 20.0))
        val corrected = RobotMap(listOf(MapShape(1, 0, zone), MapShape(-1_000_067, 0, added)), true, "BLE",
            mammotionShapes = listOf(MapShape(1, 0, zone)))
        assertFalse(PointPlanner.beyondMapped(corrected, Point(25.0, 10.0)))
        assertTrue(PointPlanner.beyondRobotMap(corrected, Point(25.0, 10.0)))
        assertFalse(PointPlanner.beyondRobotMap(corrected, Point(10.0, 10.0)))
        val sections = PointPlanner.beyondRobotMapSections(corrected, listOf(Point(10.0, 10.0), Point(28.0, 10.0)))
        assertEquals(1, sections.size)
        assertTrue(OffMapLatch.onSections(Point(25.0, 10.0), sections))
        assertFalse(OffMapLatch.onSections(Point(10.0, 10.0), sections))
    }

    /**
     * 2026-12-19: on a passage between two areas the robot raised 25 with nothing touched; the passage counted as its own
     * map, so the leg took it for a collision and every resume was refused. A passage is beyond its task area.
     */
    @Test fun aPassageIsBeyondTheRobotMapButStillMapped() {
        val other = listOf(Point(40.0, 0.0), Point(60.0, 0.0), Point(60.0, 20.0), Point(40.0, 20.0))
        val passage = listOf(Point(19.0, 10.0), Point(41.0, 10.0))
        val shapes = listOf(MapShape(1, 0, zone), MapShape(3, 0, other), MapShape(2, 2, passage))
        val linked = RobotMap(shapes, true, "BLE", mammotionShapes = shapes)
        assertFalse("still mapped: no drive back inside", PointPlanner.beyondMapped(linked, Point(30.0, 10.0)))
        assertTrue(PointPlanner.beyondRobotMap(linked, Point(30.0, 10.0)))
        assertFalse(PointPlanner.beyondRobotMap(linked, Point(10.0, 10.0)))
        assertTrue(OffMapLatch.ignored(25L, 0, PointPlanner.beyondRobotMap(linked, Point(30.0, 10.0))))
        val sections = PointPlanner.beyondRobotMapSections(linked, listOf(Point(10.0, 10.0), Point(50.0, 10.0)))
        assertTrue(OffMapLatch.onSections(Point(30.0, 10.0), sections))
        assertFalse(OffMapLatch.onSections(Point(10.0, 10.0), sections))
        assertFalse(OffMapLatch.onSections(Point(50.0, 10.0), sections))
    }

    @Test fun beyondTheMappedZonesIncludesTheChassisAcrossTheBorder() {
        assertFalse(PointPlanner.beyondMapped(map, Point(10.0, 10.0)))
        assertFalse(PointPlanner.beyondMapped(map, Point(19.5, 10.0)))
        assertTrue("centre 20 cm inside the border", PointPlanner.beyondMapped(map, Point(19.8, 10.0)))
        assertTrue(PointPlanner.beyondMapped(map, Point(24.0, 10.0)))
        assertFalse("no position", PointPlanner.beyondMapped(map, null))
        assertFalse("incomplete map", PointPlanner.beyondMapped(map.copy(complete = false), Point(24.0, 10.0)))
        assertFalse("demo map", PointPlanner.beyondMapped(Geometry.demo(), Point(500.0, 500.0)))
        // A passage counts as mapped.
        val withPassage = map.copy(shapes = map.shapes + MapShape(2, 2, listOf(Point(20.0, 10.0), Point(30.0, 10.0))))
        assertFalse(PointPlanner.beyondMapped(withPassage, Point(25.0, 10.0)))
    }

    @Test fun backInsideIsTheNearestPlaceWellInsideTheZones() {
        // 2026-12-06: resume refused with self-check 25 beyond the zone; the robot is driven back in instead.
        val target = requireNotNull(PointPlanner.backInside(map, Point(21.0, 10.0)))
        assertEquals(20.0 - OffMapLatch.INSIDE_TOLERANCE_M - PointPlanner.BACK_INSIDE_M, target.x, 0.01)
        assertEquals(10.0, target.y, 0.01)
        assertFalse(PointPlanner.beyondMapped(map, target))
        assertNull("already inside", PointPlanner.backInside(map, Point(10.0, 10.0)))
        assertNull("no position", PointPlanner.backInside(map, null))
    }

    @Test fun wellInsideAlsoServesARobotWhoseChassisIsOverTheEdge() {
        // 2026-12-09: centre 13 cm inside the edge, chassis out, every start refused; driven in first.
        val target = requireNotNull(PointPlanner.wellInside(map, Point(19.87, 10.0)))
        assertEquals(20.0 - OffMapLatch.INSIDE_TOLERANCE_M - PointPlanner.BACK_INSIDE_M, target.x, 0.01)
        assertEquals(10.0, target.y, 0.01)
        assertNull("well inside already: nowhere to go", PointPlanner.wellInside(map, Point(10.0, 10.0))?.takeIf { it.distance(Point(10.0, 10.0)) > 0.01 })
    }

    @Test fun noGoZoneCountsAsAnEdgeOfTheTaskArea() {
        val noGo = MapShape(3, 1, listOf(Point(8.0, 8.0), Point(12.0, 8.0), Point(12.0, 12.0), Point(8.0, 12.0)))
        val withNoGo = map.copy(shapes = map.shapes + noGo)
        assertTrue("centre inside the no-go", PointPlanner.atExclusion(withNoGo, Point(10.0, 10.0)))
        assertTrue("centre 18 cm from it, rear of the chassis inside", PointPlanner.atExclusion(withNoGo, Point(12.18, 10.0)))
        assertFalse(PointPlanner.atExclusion(withNoGo, Point(12.5, 10.0)))
        assertFalse("no no-go zone", PointPlanner.atExclusion(map, Point(10.0, 10.0)))
        assertFalse("incomplete map", PointPlanner.atExclusion(withNoGo.copy(complete = false), Point(10.0, 10.0)))
        assertFalse(PointPlanner.atExclusion(withNoGo, null))
        // The move to a point keeps beyondMapped alone: a no-go zone is not beyond the map.
        assertFalse(PointPlanner.beyondMapped(withNoGo, Point(12.18, 10.0)))
        assertTrue(OffMapLatch.atEdge(withNoGo, Point(12.18, 10.0)))
        assertTrue(OffMapLatch.atEdge(withNoGo, Point(19.8, 10.0)))
        assertFalse(OffMapLatch.atEdge(withNoGo, Point(15.0, 15.0)))
    }

    /**
     * 2026-10-25, 15:33:37 (Fold log): pivot at a corner of the Aire de jeux border pass, self-check 25 without a contact
     * code. On the real map, the robot stood 18 cm from a no-go zone, right behind it: back-off impossible, joystick
     * refused, robot pushed by hand.
     */
    @Test fun fieldCaseOfTheBorderPivotAgainstANoGoZone() {
        val json = org.json.JSONObject(requireNotNull(javaClass.getResourceAsStream("/planner-reference-map.json")).bufferedReader().use { it.readText() })
        val array = json.getJSONArray("shapes")
        val shapes = (0 until array.length()).map { i -> val s = array.getJSONObject(i); val p = s.getJSONArray("points")
            MapShape(s.getString("id").toLong(), s.getInt("type"), (0 until p.length()).map { Point(p.getJSONArray(it).getDouble(0), p.getJSONArray(it).getDouble(1)) }, s.getString("name")) }
        val real = RobotMap(shapes, true, "BLE")
        val stuck = Point(-18.8601, 12.9687)
        assertTrue(PointPlanner.atExclusion(real, stuck))
        assertFalse("inside the zone: not beyond the map", PointPlanner.beyondMapped(real, stuck))
        assertTrue(OffMapLatch.ignored(25L, 0, OffMapLatch.atEdge(real, stuck)))
        // Swing poles (registered obstacles, not no-go zones): 25 there stays the collision lock.
        assertFalse(OffMapLatch.atEdge(real, Point(-8.8, 9.34)))
    }

    @Test fun sectionsTravelToTheGatewayAndAreBounded() {
        val sections = listOf(listOf(Point(20.0, 10.0), Point(24.0, 10.0)))
        val spec = LegSpec(1, 2, 0, cutting = false, shown = true, watchBattery = false, departure = false, lastArrivalM = null,
            heightMm = 60, speedPercent = 50, returnPercent = 20, baseApproach = null, guardId = 3, physicalGuardId = 3,
            calibration = null, obstacles = emptyList(), sampling = false, offMapSections = sections)
        assertEquals(sections, LegSpec.decode(spec.encode()).offMapSections)
        assertTrue(LegSpec.decode(spec.copy(latchFree = true).encode()).latchFree)
        assertFalse(LegSpec.decode(spec.encode()).latchFree)
        // Gateway phone mount (1.44.10): travels with the leg, absent when unknown.
        val mount = TiltMountSpec(90.0, PhoneGravity(0.3, -0.2, 9.7))
        assertEquals(mount, LegSpec.decode(spec.copy(tiltMount = mount).encode()).tiltMount)
        assertEquals(TiltMountSpec(null, null), LegSpec.decode(spec.copy(tiltMount = TiltMountSpec(null, null)).encode()).tiltMount)
        assertEquals(null, LegSpec.decode(spec.encode()).tiltMount)
        // Outline recorded through the gateway (2026-12-20): the recording state travels with the leg, absent otherwise.
        assertEquals(32, LegSpec.decode(spec.copy(drawState = 32).encode()).drawState)
        assertEquals(null, LegSpec.decode(spec.encode()).drawState)
        assertEquals(mount, LegSpec.decode(spec.copy(tiltMount = mount, drawState = 31).encode()).tiltMount)
        assertEquals(emptyList<List<Point>>(), LegSpec.decode(spec.copy(offMapSections = emptyList()).encode()).offMapSections)
        assertTrue(OffMapLatch.onSections(Point(22.0, 10.8), sections))
        assertFalse(OffMapLatch.onSections(Point(22.0, 11.5), sections))
        val long = (0..500).map { Point(it * 0.1, 0.0) }
        val bounded = LegSpec.boundedSections(List(12) { long })
        assertEquals(LegSpec.MAX_OFF_MAP_SECTIONS, bounded.size)
        assertTrue(bounded.all { it.size <= LegSpec.MAX_OFF_MAP_POINTS && it.first() == long.first() && it.last() == long.last() })
    }

    @Test fun moveStartAcceptsTheLatchOnlyWhenAsked() {
        fun start(ignore: Boolean) = NavSafety.startFailure("Luba-VS", 100, 80, 11, 0, 25L, false, false, false, 60, ignoreOffMapLatch = ignore)
        assertNull(start(true))
        assertNotNull(start(false))
        assertNotNull(NavSafety.startFailure("Luba-VS", 100, 80, 11, 0, 11L, false, false, false, 60, ignoreOffMapLatch = true))
    }
}
