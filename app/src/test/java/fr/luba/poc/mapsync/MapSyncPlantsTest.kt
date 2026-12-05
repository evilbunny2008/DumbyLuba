package fr.luba.poc.mapsync

import fr.luba.poc.map.AddedZone
import fr.luba.poc.map.MapCorrections
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleIncident
import fr.luba.poc.obstacles.ObstacleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-05 20:16, user: the camera saved Frontyard's weeping plants as an obstacle, every later plan bent the outline
 * round it and was refused, so the "drive through plants" switch could never be used: a catch-22.
 */
class MapSyncPlantsTest {
    private fun obstacle(kind: String) = LocalObstacle("o-$kind", ObstacleKind.OTHER, 5.3, 15.3, 0.32, 0.2,
        listOf(ObstacleIncident(1L, "camera_$kind", "", 4.4, 15.9)), label = kind)

    @Test fun plantsAndFurnitureSeenByTheCameraAreDrivenThroughButNotPeopleOrCars() {
        assertTrue(MapSyncPlants.cameraFixture(obstacle("potted plant")))
        assertTrue(MapSyncPlants.cameraFixture(obstacle("chair")))
        assertFalse(MapSyncPlants.cameraFixture(obstacle("car")))
        assertFalse(MapSyncPlants.cameraFixture(obstacle("person")))
        // Measured or placed by the user: always kept.
        assertFalse(MapSyncPlants.cameraFixture(LocalObstacle("pole", ObstacleKind.POLE, 0.0, 0.0, 0.1, 0.25)))
    }

    @Test fun aZoneRecordedThroughPlantsIsPlannedWithoutThem() {
        val lawn = MapShape(101L, 0, listOf(Point(0.0, 0.0), Point(30.0, 0.0), Point(30.0, 30.0), Point(0.0, 30.0)), "Lawn")
        val map = RobotMap(listOf(lawn), true, "BLE")
        val zone = AddedZone(1, 0L, "DL zone", "Frontyard", listOf(Point(3.0, 13.0), Point(5.3, 13.0), Point(5.3, 17.0), Point(3.0, 17.0)))
        val corrections = listOf(zone)
        val corrected = MapCorrections.apply(map, corrections)
        val id = corrected.map.shapes.first { it.name == "Frontyard" }.id
        val seen = mutableListOf<String>()
        fun run(plants: Set<Long>) = MapSyncPlanner.differences(map, corrected, corrections, obstacles = listOf(obstacle("potted plant")),
            check = { seen += "all"; null }, plantCheck = { seen += "plants"; null }, plants = plants).single()
        run(emptySet()); assertEquals("all", seen.last())
        run(setOf(id)); assertEquals("plants", seen.last())
    }
}
