package fr.luba.poc.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NodeDirectionTest {
    private val a = Point(0.0, 0.0)
    private val b = Point(1.0, 0.0)
    private val c = Point(1.0, 1.0)

    @Test fun eachPointPointsToTheNext() {
        assertEquals(a to b, nodeDirection(listOf(a, b, c), 0, false))
        assertEquals(b to c, nodeDirection(listOf(a, b, c), 1, false))
    }

    @Test fun theLastPointOfAnOpenLineContinuesFromTheOneBefore() {
        assertEquals(b to c, nodeDirection(listOf(a, b, c), 2, false))
    }

    @Test fun theLastPointOfAClosedShapePointsBackToTheFirst() {
        assertEquals(c to a, nodeDirection(listOf(a, b, c), 2, true))
    }

    @Test fun aRepeatedPointHasNoDirection() {
        assertNull(nodeDirection(listOf(a, a), 0, false))
        assertNull(nodeDirection(listOf(a), 0, false))
    }
}
