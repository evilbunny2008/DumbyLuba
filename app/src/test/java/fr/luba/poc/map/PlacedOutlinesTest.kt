package fr.luba.poc.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PlacedOutlinesTest {
    private val recorded = listOf(Point(0.0, 0.0), Point(5.02, 0.03), Point(10.0, -0.02), Point(10.03, 6.0), Point(0.01, 6.02))
    private val placed = listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 6.0), Point(0.0, 6.0))
    private val zone = MapShape(101L, 0, recorded, "Lawn")
    private val noGo = MapShape(201L, 1, listOf(Point(2.0, 2.0), Point(3.0, 2.0), Point(3.0, 3.0)), "")
    private val map = RobotMap(listOf(zone, noGo), true, "BLE")

    /** User: the zone keeps the points it was synced from, not the path the robot recorded round them. */
    @Test fun aKeptZoneIsShownWithItsPointsAndTheRobotsOwnShapesStayBeside() {
        val shown = PlacedOutlines.over(map, mapOf(101L to placed))
        assertEquals(placed, shown.shapes.single { it.id == 101L }.points)
        assertEquals(noGo, shown.shapes.single { it.id == 201L })
        assertEquals(map.shapes, shown.originalShapes)
        // Shown again (a later republish): the same, and the cache gets the robot's own map back.
        assertEquals(shown, PlacedOutlines.over(shown, mapOf(101L to placed)))
        assertEquals(map, PlacedOutlines.robotOwn(shown))
    }

    /** 2026-12-25, user: a passage keeps its drawn points like an area; the robot's copy ends on the areas' edges. */
    @Test fun aKeptPassageIsShownWithItsDrawnEnds() {
        val robotCopy = MapShape(301L, 2, listOf(Point(10.0, 3.0), Point(20.0, 3.0)))
        val drawn = listOf(Point(9.0, 3.0), Point(15.0, 3.2), Point(21.0, 3.0))
        val withPassage = RobotMap(listOf(zone, robotCopy), true, "BLE")
        val shown = PlacedOutlines.over(withPassage, mapOf(301L to drawn))
        assertEquals(drawn, shown.shapes.single { it.id == 301L }.points)
        assertEquals(withPassage.shapes, shown.originalShapes)
        // Routes keep planning on the robot's own passage.
        assertEquals(robotCopy, PlacedOutlines.planning(withPassage, mapOf(301L to drawn)).shapes.single { it.id == 301L })
        // A zone needs three kept points; a passage two.
        assertEquals(zone, PlacedOutlines.over(withPassage, mapOf(101L to drawn.take(2), 301L to drawn.take(2))).shapes.single { it.id == 101L })
        assertEquals(drawn.take(2), PlacedOutlines.over(withPassage, mapOf(301L to drawn.take(2))).shapes.single { it.id == 301L }.points)
    }

    @Test fun aMapWithoutKeptZonesIsUnchanged() {
        assertSame(map, PlacedOutlines.over(map, emptyMap()))
        assertSame(map, PlacedOutlines.over(map, mapOf(999L to placed)))
        // Only zones take kept points.
        assertEquals(noGo, PlacedOutlines.over(map, mapOf(201L to placed)).shapes.single { it.id == 201L })
        assertNull(PlacedOutlines.over(map, mapOf(201L to placed)).mammotionShapes)
    }

    /** An edit made on the kept points stays applied (not "changed") once the map is shown with them again. */
    @Test fun anEditOfAKeptZoneIsMadeOnItsPoints() {
        val shown = PlacedOutlines.over(map, mapOf(101L to placed))
        val offset = ShapeOffset(1, 0L, "Lawn +0.5 m", 101L, MapCorrections.fingerprint(shown.shapes.single { it.id == 101L }), 0.5)
        val corrected = MapCorrections.apply(shown, listOf(offset))
        assertEquals(CorrectionStatus.APPLIED, corrected.status[1L])
        assertEquals(map.shapes, corrected.map.originalShapes)
    }

    @Test fun keptOutlinesSurviveSavingAndReading() {
        val kept = mapOf(101L to placed, 8225432394413552383L to recorded)
        assertEquals(kept, PlacedOutlines.decode(PlacedOutlines.encode(kept)))
    }
}
