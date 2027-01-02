package fr.luba.poc.map

import fr.luba.poc.difficulty.DifficultyEvent
import fr.luba.poc.difficulty.DifficultyKind
import fr.luba.poc.difficulty.DifficultyUi
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleKind
import org.junit.Assert.*
import org.junit.Test

/** Selecting an obstacle on the map and sizing its exclusion zone (2026-10-15: post hit). */
class ObstacleSelectionTest {
    private val pole = LocalObstacle("pole", ObstacleKind.POLE, 10.0, 5.0, radiusM = 0.1, marginM = 1.0)
    private val contact = DifficultyEvent("c", 1_000_000L, DifficultyKind.CONTACT, 2.5, 2.0, obstacleX = 3.0, obstacleY = 2.0)

    /** 2026-12-11: a difficulty left on the back patio could not be tapped. */
    @Test fun difficultyIsPickedWithItsLayerOnly() {
        val slip = DifficultyEvent("s", 1_000_000L, DifficultyKind.SLIP, -4.2, 1.1)
        val hit = ObstacleSelection.pick(Point(-4.0, 1.5), 40.0, emptyList(), emptyList(), emptyList(), encountersVisible = true, difficulties = listOf(slip))
        assertEquals(slip, (hit as MapPick.Encounter).event)
        assertNull(ObstacleSelection.pick(Point(-4.0, 1.5), 40.0, emptyList(), emptyList(), emptyList(), encountersVisible = true))
        // A saved obstacle there wins.
        val near = pole.copy(x = -4.1, y = 1.4)
        assertTrue(ObstacleSelection.pick(Point(-4.0, 1.5), 40.0, emptyList(), emptyList(), listOf(near), true, difficulties = listOf(slip)) is MapPick.Obstacle)
    }

    @Test fun registeredObstacleIsPickedInsideItsExclusionZone() {
        // 1.1 m excluded zone: a tap 0.9 m from the center selects the post, even at high zoom.
        val hit = ObstacleSelection.pick(Point(10.9, 5.0), 400.0, emptyList(), emptyList(), listOf(pole), encountersVisible = true)
        assertEquals("pole", (hit as MapPick.Obstacle).obstacle.id)
        assertNull(ObstacleSelection.pick(Point(12.0, 5.0), 400.0, emptyList(), emptyList(), listOf(pole), encountersVisible = true))
    }

    @Test fun registeredObstaclesStaySelectableWithTheEncountersLayerHidden() {
        assertNotNull(ObstacleSelection.pick(Point(10.0, 5.2), 40.0, listOf(contact), emptyList(), listOf(pole), encountersVisible = false))
        assertNull(ObstacleSelection.pick(Point(3.0, 2.0), 40.0, listOf(contact), emptyList(), listOf(pole), encountersVisible = false))
    }

    @Test fun nearestElementWinsBetweenAContactAndAnObstacle() {
        val near = pole.copy(x = 3.6, y = 2.0)
        val onContact = ObstacleSelection.pick(Point(3.05, 2.0), 40.0, listOf(contact), emptyList(), listOf(near), encountersVisible = true)
        assertEquals("c", (onContact as MapPick.Encounter).event.id)
        val onPole = ObstacleSelection.pick(Point(3.55, 2.0), 40.0, listOf(contact), emptyList(), listOf(near), encountersVisible = true)
        assertEquals("pole", (onPole as MapPick.Obstacle).obstacle.id)
    }

    @Test fun presumedCircleOpensThePresumedObstacle() {
        val presumed = LocalObstacle("presume-c", ObstacleKind.OTHER, 3.1, 2.0, radiusM = 0.5, marginM = 0.3)
        val hit = ObstacleSelection.pick(Point(3.7, 2.3), 200.0, listOf(contact), listOf(presumed), emptyList(), encountersVisible = true)
        assertEquals("presume-c", (hit as MapPick.Presumed).obstacle.id)
        // The contact dot itself still opens the contact (photo, details).
        val onContact = ObstacleSelection.pick(Point(3.0, 2.0), 200.0, listOf(contact), listOf(presumed), emptyList(), encountersVisible = true)
        assertEquals("c", (onContact as MapPick.Encounter).event.id)
    }

    @Test fun presumedObstaclesStaySelectableWithTheLayersHiddenWhenRoutesAvoidThem() {
        // 2026-10-31: presumed obstacles shown in the mowing preview were missing from the map (Obstacles layer off).
        val presumed = LocalObstacle("presume-c", ObstacleKind.OTHER, 3.1, 2.0, radiusM = 0.5, marginM = 0.3)
        val avoided = DifficultyUi(events = listOf(contact), presumed = listOf(presumed), avoidPresumed = true)
        assertTrue(MapExtraLayers.presumedShown(avoided, emptySet()))
        assertFalse(MapExtraLayers.presumedShown(avoided.copy(avoidPresumed = false), emptySet()))
        assertTrue(MapExtraLayers.presumedShown(avoided.copy(avoidPresumed = false), setOf(MapExtraLayer.DIFFICULTIES)))
        val hit = ObstacleSelection.pick(Point(3.5, 2.0), 40.0, listOf(contact), listOf(presumed), emptyList(),
            encountersVisible = false, presumedVisible = true)
        assertEquals("presume-c", (hit as MapPick.Presumed).obstacle.id)
        assertNull(ObstacleSelection.pick(Point(3.5, 2.0), 40.0, listOf(contact), listOf(presumed), emptyList(),
            encountersVisible = false, presumedVisible = false))
    }

    @Test fun presumedObstacleIsSavedAtItsCenterWithTheChosenSize() {
        val presumed = LocalObstacle("presume-c", ObstacleKind.OTHER, 3.2, 2.1, radiusM = 0.45, marginM = 0.3)
        val saved = ObstacleSelection.fromPresumed(presumed, ObstacleKind.TREE, 0.4, 0.62, "id", 5L, "31/10/2026 10:00")
        assertEquals("id", saved.id)
        assertEquals(ObstacleKind.TREE, saved.kind)
        assertEquals(3.2, saved.x, 1e-9)
        assertEquals(2.1, saved.y, 1e-9)
        assertEquals(0.4, saved.radiusM, 1e-9)
        assertEquals(0.62, saved.marginM, 1e-9)
        assertEquals("Obstacle rencontré le 31/10/2026 10:00", saved.label)
        // Saved, it hides the presumed obstacle made by the same contacts.
        val cluster = fr.luba.poc.difficulty.PresumedObstacles.Cluster(Point(3.2, 2.1), listOf(contact), 0.45)
        assertTrue(fr.luba.poc.difficulty.PresumedObstacles.covers(saved, cluster))
    }

    @Test fun contactIsRegisteredWithTheChosenExclusionSize() {
        val o = ObstacleSelection.fromEncounter(contact, emptyList(), ObstacleKind.POLE, 0.1, 1.0, "id", 5L, "15/10/2026 11:00")
        assertEquals(ObstacleKind.POLE, o.kind)
        assertEquals(3.0, o.x, 1e-9)
        assertEquals(0.1, o.radiusM, 1e-9)
        assertEquals(1.0, o.marginM, 1e-9)
        assertEquals(1.1, o.exclusionRadiusM, 1e-9)
        // Several contacts at the same place: center and radius of the presumed obstacle.
        val presumed = LocalObstacle("presume-c", ObstacleKind.OTHER, 3.2, 2.1, radiusM = 0.45, marginM = 0.3)
        val grouped = ObstacleSelection.fromEncounter(contact, listOf(presumed), ObstacleKind.TREE, 0.45, 0.5, "id", 5L, "d")
        assertEquals(3.2, grouped.x, 1e-9)
        assertEquals(2.1, grouped.y, 1e-9)
        assertEquals(0.45, ObstacleSelection.defaultRadius(contact, listOf(presumed)), 1e-9)
        assertEquals(fr.luba.poc.simulation.ObstacleBypass.CONTACT_RADIUS_M, ObstacleSelection.defaultRadius(contact, emptyList()), 1e-9)
    }

    @Test fun sizesAreClampedToTheObstacleLimits() {
        assertEquals(LocalObstacle.MIN_RADIUS_M, ObstacleSelection.clampRadius(0.0), 1e-9)
        assertEquals(LocalObstacle.MAX_MARGIN_M, ObstacleSelection.clampMargin(5.0), 1e-9)
        assertEquals(0.35, ObstacleSelection.clampMargin(0.3499), 1e-9)
        assertTrue(ObstacleSelection.exclusionLabel(0.1, 1.0).startsWith("En passant : côté de la tondeuse à 1,00 m de l'objet"))
    }

    /**
     * 2026-12-10: a 10 cm pole saved with no margin showed 0.56 m, the pivot reserve, as the space avoided.
     * 2026-12-20: a 0 margin is kept as 0 (no 12 cm floor, no side gap): the chassis side may come right up to the object.
     */
    @Test fun gapLabelShowsThePassGapWithThePlanningMarginAndThePivotReserveApart() {
        val robot = fr.luba.poc.obstacles.RobotEnvelope.YUKA_MINI
        assertEquals(0.05 + robot.halfWidthM, LocalObstacle.passCentreM(0.05, 0.0, robot), 1e-9)
        assertEquals(0.05 + robot.turnClearanceM, LocalObstacle.pivotCentreM(0.05, 0.0, robot), 1e-9)
        val label = ObstacleSelection.gapLabel(0.05, 0.0, robot)
        assertTrue(label, label.startsWith("En passant : côté de la tondeuse à 0,00 m de l'objet (centre à 0,26 m)"))
    }

    @Test fun tapOnARegisteredObstacleOpensItsSheet() {
        MapExtraLayers.close()
        MapExtraLayers.latest = DifficultyUi()
        MapExtraLayers.latestObstacles = listOf(pole)
        try {
            assertTrue(MapExtraLayers.tap(Point(10.3, 5.0), scale = 40.0))
            assertEquals("pole", MapExtraLayers.openedObstacle.value)
            assertNull(MapExtraLayers.openedEncounter.value)
            MapExtraLayers.close()
            assertNull(MapExtraLayers.openedObstacle.value)
        } finally { MapExtraLayers.latestObstacles = emptyList() }
    }

    @Test fun tapOnAPresumedObstacleOpensItsSheet() {
        val presumed = LocalObstacle("presume-c", ObstacleKind.OTHER, 3.1, 2.0, radiusM = 0.5, marginM = 0.3)
        MapExtraLayers.close()
        MapExtraLayers.latest = DifficultyUi(events = listOf(contact), presumed = listOf(presumed))
        try {
            assertTrue(MapExtraLayers.tap(Point(3.6, 2.0), scale = 40.0))
            assertEquals("presume-c", MapExtraLayers.openedPresumed.value)
            assertNull(MapExtraLayers.openedEncounter.value)
            assertNull(MapExtraLayers.openedObstacle.value)
            MapExtraLayers.openObstacle("pole")
            assertNull(MapExtraLayers.openedPresumed.value)
        } finally { MapExtraLayers.close(); MapExtraLayers.latest = DifficultyUi() }
    }

    /** Small posts set to the centimetre; a size saved between two stops keeps its place on the slider. */
    @Test fun radiusSliderIsFineForSmallObjects() {
        val stops = ObstacleSelection.RADIUS_STOPS_M
        assertEquals(LocalObstacle.MIN_RADIUS_M, stops.first(), 1e-9); assertEquals(LocalObstacle.MAX_RADIUS_M, stops.last(), 1e-9)
        for (cm in 2..20) assertTrue(stops.any { kotlin.math.abs(it - cm / 100.0) < 1e-9 })
        stops.forEachIndexed { i, r ->
            assertEquals(i.toFloat(), ObstacleSelection.radiusToSlider(r), 1e-3f)
            assertEquals(r, ObstacleSelection.sliderToRadius(i.toFloat()), 1e-9)
            assertEquals(r, ObstacleSelection.clampRadius(r.toFloat().toDouble()), 1e-9)
        }
        val saved = ObstacleSelection.radiusToSlider(0.48)
        assertTrue(saved > stops.indexOfFirst { it > 0.44 } && saved < stops.indexOfFirst { it > 0.49 })
    }
}
