package fr.luba.poc.map

import org.junit.Assert.assertEquals
import org.junit.Test

class DragSnapTest {
    private val square = MapShape(1L, 0, listOf(Point(0.0, 0.0), Point(4.0, 0.0), Point(4.0, 4.0), Point(0.0, 4.0)), "A")
    private val map = RobotMap(listOf(square), true, "test")
    private val draft = listOf(Point(10.0, 0.0), Point(12.0, 0.0), Point(12.0, 2.0), Point(10.0, 2.0))

    private fun drop(m: Point) = DragSnap.onMap(map, draft, 3, true, m, 0.3, 0.2)

    @Test fun aPointDroppedNearACornerLandsOnIt() = assertEquals(Point(4.0, 4.0), drop(Point(4.2, 3.85)))

    @Test fun aPointDroppedNearAnEdgeLandsOnTheEdge() = assertEquals(Point(4.0, 2.0), drop(Point(4.15, 2.0)))

    @Test fun theClosingEdgeOfAnOutlineCounts() = assertEquals(Point(0.0, 2.0), drop(Point(-0.1, 2.0)))

    @Test fun pointsWinOverLines() = assertEquals(Point(4.0, 0.0), drop(Point(4.1, 0.25)))

    @Test fun farFromEverythingItStaysUnderTheFinger() = assertEquals(Point(7.0, 7.0), drop(Point(7.0, 7.0)))

    @Test fun itsOwnNeighboursDoNotCatchIt() {
        // Point 3's neighbours are 2 and 0 (closed): dropped next to point 2 it stays; next to point 1 it lands on it.
        assertEquals(Point(11.9, 2.1), drop(Point(11.9, 2.1)))
        assertEquals(Point(12.0, 0.0), drop(Point(11.9, 0.1)))
    }

    @Test fun mowingPathsAreLinesToo() {
        val path = AddedMowPath(5L, 0L, "p", "p", listOf(Point(0.0, 10.0), Point(6.0, 10.0)))
        val withPath = map.copy(mowPaths = listOf(path))
        assertEquals(Point(3.0, 10.0), DragSnap.onMap(withPath, draft, 3, true, Point(3.0, 10.1), 0.3, 0.2))
    }
}
