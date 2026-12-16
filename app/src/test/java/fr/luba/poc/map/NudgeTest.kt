package fr.luba.poc.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NudgeTest {
    // A square with two extra points on its bottom side, without handles (a dense outline).
    private val ring = listOf(Point(0.0, 0.0), Point(1.0, 0.0), Point(2.0, 0.0), Point(3.0, 0.0), Point(3.0, 3.0), Point(0.0, 3.0))
    private val handles = listOf(0, 3, 4, 5)

    @Test fun thePointAlone() = assertEquals(listOf(2), Nudge.indices(ring, 2, handles, NudgeTarget.POINT, true))

    @Test fun theSideAfterTakesThePointsUpToTheNextHandle() =
        assertEquals(listOf(0, 1, 2, 3), Nudge.indices(ring, 0, handles, NudgeTarget.SIDE_AFTER, true))

    @Test fun theSideBeforeTakesThePointsFromThePreviousHandle() =
        assertEquals(listOf(0, 1, 2, 3), Nudge.indices(ring, 3, handles, NudgeTarget.SIDE_BEFORE, true))

    @Test fun closedOutlinesWrapRound() {
        assertEquals(listOf(5, 0), Nudge.indices(ring, 5, handles, NudgeTarget.SIDE_AFTER, true))
        assertEquals(listOf(5, 0), Nudge.indices(ring, 0, handles, NudgeTarget.SIDE_BEFORE, true))
    }

    @Test fun anOpenPathHasNoSideBeyondItsEnds() {
        assertNull(Nudge.indices(ring, 5, handles, NudgeTarget.SIDE_AFTER, false))
        assertNull(Nudge.indices(ring, 0, handles, NudgeTarget.SIDE_BEFORE, false))
    }

    @Test fun aChosenPointWithoutAHandleStillBoundsItsSides() =
        assertEquals(listOf(2, 3), Nudge.indices(ring, 2, handles, NudgeTarget.SIDE_AFTER, true))

    @Test fun shiftingMovesOnlyThoseIndices() {
        val moved = Nudge.shift(ring, listOf(0, 1, 2, 3), 0.0, -Nudge.STEP_M)
        assertEquals(Point(1.0, -0.05), moved[1])
        assertEquals(Point(3.0, 3.0), moved[4])
    }
}
