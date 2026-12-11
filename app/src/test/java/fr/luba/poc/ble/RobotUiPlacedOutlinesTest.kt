package fr.luba.poc.ble

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.PlacedOutlines
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-09: kept placed outlines were planned on, and with six of them the base was linked to no zone. Routes plan on
 * the robot's own outlines; the sync and edits still start from the placed points.
 */
class RobotUiPlacedOutlinesTest {
    private val recorded = listOf(Point(0.0, 0.0), Point(10.2, 0.0), Point(10.2, 6.2), Point(0.0, 6.2))
    private val placed = listOf(Point(0.2, 0.2), Point(10.0, 0.2), Point(10.0, 6.0), Point(0.2, 6.0))
    private val map = RobotMap(listOf(MapShape(101L, 0, recorded, "Lawn")), true, "BLE")
    private val dir = Files.createTempDirectory("placed").toFile()

    @After fun clear() { PlacedOutlines.load(dir.also { it.deleteRecursively(); it.mkdirs() }) }

    /**
     * 2026-12-11, user: waypoint maps are used, not only shown. Routes plan on the placed points widened to the chassis
     * side (they are the mower's centre), never on the raw points (1.43.9: those shrank every zone).
     */
    @Test fun routesPlanOnThePlacedPointsWidenedWhileSyncKeepsThemAsTheyAre() {
        PlacedOutlines.load(dir)
        PlacedOutlines.keep(101L, placed)
        val ui = RobotUi().withMammotionMap(map, emptyList())
        val planned = ui.robotMap.shapes.single { it.id == 101L }.points
        assertEquals(PlacedOutlines.widened(placed, fr.luba.poc.obstacles.RobotEnvelope.active.halfWidthM), planned)
        assertTrue(planned.minOf { it.x } < 0.2 && planned.maxOf { it.x } > 10.0)
        assertEquals(placed, ui.mammotionMap.shapes.single { it.id == 101L }.points)
        assertEquals(placed, ui.correctedMap.map.shapes.single { it.id == 101L }.points)
        // 2026-12-10: the screens draw the placed points.
        assertEquals(placed, ui.shownMap.shapes.single { it.id == 101L }.points)
    }

    @Test fun withoutKeptOutlinesBothMapsAreTheRobots() {
        PlacedOutlines.load(dir)
        val ui = RobotUi().withMammotionMap(map, emptyList())
        assertEquals(recorded, ui.robotMap.shapes.single().points)
        assertEquals(ui.correctedMap.map, ui.robotMap)
        assertEquals(ui.robotMap, ui.shownMap)
    }

    @Test fun beforeAnyMapIsReadTheScreensShowTheRobotMap() {
        val ui = RobotUi(robotMap = map)
        assertEquals(map, ui.shownMap)
    }
}
