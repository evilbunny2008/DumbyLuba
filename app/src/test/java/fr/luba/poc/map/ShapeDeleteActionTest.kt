package fr.luba.poc.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 2026-12-25, user: a selected area, passage or no-go zone offers Delete in the correction editor. */
class ShapeDeleteActionTest {
    private val square = listOf(Point(0.0, 0.0), Point(4.0, 0.0), Point(4.0, 4.0), Point(0.0, 4.0))
    private val zone = MapShape(101L, 0, square, "Lawn")
    private val passage = MapShape(301L, 2, listOf(Point(4.0, 2.0), Point(8.0, 2.0)))
    private val raw = RobotMap(listOf(zone, passage), true, "BLE")
    private val drawn = AddedZone(5, 0L, "DL zone", "Shed", square.map { Point(it.x + 10, it.y) })
    private val robotDelete: (MapShape) -> Boolean = { true }

    @Test fun aDrawnShapeRemovesItsCorrection() {
        val shape = MapShape(drawn.shapeId, 0, drawn.points, "Shed")
        var removed: MapCorrection? = null
        val action = deleteAction(shape, listOf(drawn), raw, null, onPhone = { removed = it }, onRobot = { error("not the robot") })
        assertNotNull(action); action!!()
        assertEquals(drawn, removed)
    }

    @Test fun aRobotShapeIsDeletedFromTheRobotAsTheRobotHoldsIt() {
        var asked: MapShape? = null
        // Shown with kept points (placed outlines): the robot's own copy is what gets deleted.
        val shown = PlacedOutlines.over(raw, mapOf(301L to listOf(Point(3.0, 2.0), Point(9.0, 2.0))))
        deleteAction(shown.shapes.single { it.id == 301L }, emptyList(), shown, robotDelete, onPhone = { error("not the phone") }, onRobot = { asked = it })!!()
        assertEquals(passage, asked)
        deleteAction(zone, emptyList(), raw, robotDelete, onPhone = {}, onRobot = { asked = it })!!()
        assertEquals(zone, asked)
    }

    @Test fun noRobotLinkOffersNoRobotDelete() {
        assertNull(deleteAction(zone, emptyList(), raw, null, onPhone = {}, onRobot = {}))
    }
}
