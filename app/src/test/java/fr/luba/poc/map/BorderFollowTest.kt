package fr.luba.poc.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BorderFollowTest {
    private val square = listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 10.0), Point(0.0, 10.0))
    private fun map(points: List<Point>) = RobotMap(listOf(MapShape(7L, 0, points, "A")), true, "test")
    private fun wallOnTheRightSide(points: List<Point> = square) =
        BorderTypes.annotate(MapShape(7L, 0, points, "A"), requireNotNull(BorderTypes.select(MapShape(7L, 0, points, "A"), Point(10.0, 2.0), Point(10.0, 8.0))),
            BorderType.WALL, 1L, 0L)

    @Test fun aSideMovedOutTakesItsMarkWithIt() {
        val moved = square.toMutableList().also { it[1] = Point(10.5, 0.0); it[2] = Point(10.5, 10.0) }
        val out = BorderTypes.follow(listOf(wallOnTheRightSide()), map(square), map(moved)).single()
        assertTrue("on the new side: ${out.points}", out.points.all { kotlin.math.abs(it.x - 10.5) < 1e-6 })
        assertEquals(2.0, out.points.minOf { it.y }, 1e-6)
        assertEquals(8.0, out.points.maxOf { it.y }, 1e-6)
        assertEquals(BorderAnnotationStatus.EXACT, BorderTypes.resolve(out, map(moved)).status)
    }

    @Test fun withAPointAddedTheEndsAreProjected() {
        val moved = listOf(Point(0.0, 0.0), Point(10.3, 0.0), Point(10.3, 5.0), Point(10.3, 10.0), Point(0.0, 10.0))
        val out = BorderTypes.follow(listOf(wallOnTheRightSide()), map(square), map(moved)).single()
        assertTrue(out.points.all { kotlin.math.abs(it.x - 10.3) < 1e-6 })
        assertEquals(BorderAnnotationStatus.EXACT, BorderTypes.resolve(out, map(moved)).status)
    }

    @Test fun aWholeOutlineMarkTakesTheWholeNewOutline() {
        val shape = MapShape(7L, 0, square, "A")
        val whole = BorderTypes.annotate(shape, BorderTypes.selectWhole(shape), BorderType.DANGER, 2L, 0L)
        val moved = square.map { Point(it.x * 1.1, it.y) }
        val out = BorderTypes.follow(listOf(whole), map(square), map(moved)).single()
        assertEquals(moved + moved.first(), out.points)
    }

    @Test fun marksOnUnchangedOutlinesStayAsTheyAre() {
        val wall = wallOnTheRightSide()
        assertSame(wall, BorderTypes.follow(listOf(wall), map(square), map(square)).single())
    }

    @Test fun aMarkPlacedNowhereIsStillUsedForPlanning() {
        val far = BorderAnnotation(3L, 99L, BorderType.DANGER, listOf(Point(50.0, 50.0), Point(52.0, 50.0)), 0L, 0L)
        assertEquals(listOf(far.points), BorderTypes.typedLines(map(square), listOf(far), BorderType.DANGER, null))
    }

    @Test fun aMarkNeverGoesTheLongWayRound() {
        // Same outline listed the other way round with a point added: carried end to end, the arc was the rest of the ring.
        val moved = listOf(Point(0.0, 0.0), Point(0.0, 10.0), Point(10.2, 10.0), Point(10.2, 5.0), Point(10.2, 0.0))
        val out = BorderTypes.follow(listOf(wallOnTheRightSide()), map(square), map(moved)).single()
        val length = out.points.zipWithNext().sumOf { (a, b) -> a.distance(b) }
        assertEquals(6.0, length, 0.05)
        assertTrue(out.points.all { kotlin.math.abs(it.x - 10.2) < 1e-6 })
    }

    @Test fun aCarryThatWouldGrowTheMarkLeavesItAsItWas() {
        // The side moved far away: no stretch of the new outline follows the mark, it is left for the user to place.
        val wall = wallOnTheRightSide()
        val moved = listOf(Point(0.0, 0.0), Point(30.0, 0.0), Point(30.0, 1.0), Point(30.0, 10.0), Point(0.0, 10.0))
        val out = BorderTypes.follow(listOf(wall), map(square), map(moved)).single()
        assertTrue(out.points.zipWithNext().sumOf { (a, b) -> a.distance(b) } <= 6.0 * 1.5 + 2.0)
    }

    @Test fun aMarkPlacedNowhereCanStillBeTapped() {
        val far = BorderAnnotation(3L, 99L, BorderType.DANGER, listOf(Point(50.0, 50.0), Point(52.0, 50.0)), 0L, 0L)
        assertEquals(listOf(far), BorderTypes.unplaced(map(square), listOf(far)))
        assertEquals(far, BorderTypes.annotationNear(map(square), listOf(far), Point(51.0, 50.1), 0.3))
    }
}
