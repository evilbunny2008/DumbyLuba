package fr.luba.poc.vision

import fr.luba.poc.map.Point
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KnownDiscsTest {
    private val bumper = 0.41

    /** 2026-12-03 18:54: the chair saved at 18:47 (robot at -2.94, 0.09), seen again from the retry. */
    private val saved = LocalObstacle("chair", ObstacleKind.OTHER, -1.5728, 0.0520, 0.3071, VisionGround.MARGIN_M)
    private val again = Detection("chair", 0.50f, 0.00f, 0.01f, 0.33f, 0.64f)
    private val robot = Point(-2.923, 0.0716)
    private val heading = 328.43

    @Test fun furnitureAlreadyPlannedRoundDoesNotStopTheRobotAgain() {
        assertTrue(KnownDiscs.planned(again, KnownDiscs.of(listOf(saved)), robot, heading, bumper))
    }

    @Test fun newMovedOrLivingThingsStillStop() {
        val discs = KnownDiscs.of(listOf(saved))
        // No saved obstacle there: the robot facing the other way sees a chair on open lawn.
        assertFalse(KnownDiscs.planned(again, discs, robot, heading + 180, bumper))
        // A person standing at the chair is never "planned round".
        assertFalse(KnownDiscs.planned(again.copy(label = "person"), discs, robot, heading, bumper))
        // Nothing saved, or position / heading unknown: stop as before.
        assertFalse(KnownDiscs.planned(again, emptyList(), robot, heading, bumper))
        assertFalse(KnownDiscs.planned(again, discs, null, heading, bumper))
        assertFalse(KnownDiscs.planned(again, discs, robot, null, bumper))
    }

    @Test fun discsTravelInTheVisionFrameAndBadEntriesAreDropped() {
        val discs = KnownDiscs.of(listOf(saved))
        assertEquals("-1.57,0.05,0.51", KnownDiscs.encode(discs))
        assertEquals(listOf(KnownDiscs.Disc(-1.57, 0.05, 0.51)), KnownDiscs.decode(KnownDiscs.encode(discs)))
        assertEquals(listOf(KnownDiscs.Disc(1.0, 2.0, 0.5)), KnownDiscs.decode("1,2,0.5;x,1,1;3,4;5,6,-1;NaN,1,1"))
        assertEquals(emptyList<KnownDiscs.Disc>(), KnownDiscs.decode(""))
    }
}
