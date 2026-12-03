package fr.luba.poc.vision

import fr.luba.poc.map.Point
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionGroundTest {
    /** 2026-12-03 08:37: the chair that stopped the join onto the patio outline. */
    private val chair = Detection("chair", 0.50f, 0.75f, 0.01f, 1.00f, 0.67f)

    @Test fun theStopWireCarriesTheBoxAndOlderWiresStillDisplay() {
        val wire = VisionStopWire.obstacle(chair)
        assertEquals("chair|0.50|0.75|0.01|1.00|0.67", wire)
        assertEquals(chair, VisionStopWire.detection("Gateway: $wire"))
        assertTrue(VisionStopWire.display(wire).contains("(50 %)"))
        assertTrue(VisionStopWire.display("chair|0.46").contains("(46 %)"))
        assertNull(VisionStopWire.detection("chair|0.46"))
        assertNull(VisionStopWire.detection(VisionStopWire.stale(3.0)))
    }

    @Test fun anObjectAheadIsPlacedInFrontAndOneToTheRightOnTheRight() {
        val robot = Point(0.0, 0.0)
        val ahead = VisionGround.locate(Detection("chair", 0.6f, 0.4f, 0.1f, 0.6f, 0.8f), robot, 90.0, 0.41)!!
        assertEquals(0.0, ahead.center.x, 1e-6)
        assertTrue(ahead.center.y > 0.5)
        val right = VisionGround.locate(chair, robot, 90.0, 0.41)!!
        assertTrue("right of a robot facing +y is +x", right.center.x > 0.2)
        // Nearer boxes (lower bottom edge) are placed nearer.
        val near = VisionGround.locate(Detection("chair", 0.6f, 0.4f, 0.1f, 0.6f, 0.95f), robot, 90.0, 0.41)!!
        assertTrue(near.distanceM < ahead.distanceM)
        assertNull(VisionGround.locate(Detection("chair", 0.6f, 0.4f, 0.1f, 0.6f, 0.45f), robot, 90.0, 0.41))
    }

    @Test fun aSecondLookGrowsTheSavedObstacleInsteadOfAddingOne() {
        val first = VisionGround.obstacle(chair, VisionGround.Spot(Point(1.0, 0.0), 0.3, 0.6), emptyList(), Point(0.0, 0.0), 1L) { "a" }
        assertEquals("a", first.id); assertEquals(1, first.incidents.size)
        val second = VisionGround.obstacle(chair, VisionGround.Spot(Point(1.4, 0.0), 0.3, 0.6), listOf(first), Point(0.0, 0.0), 2L) { "b" }
        assertEquals("a", second.id)
        assertEquals(0.5, second.radiusM, 1e-9)
        assertEquals(1.2, second.x, 1e-9)
        assertEquals(2, second.incidents.size)
        val elsewhere = VisionGround.obstacle(chair, VisionGround.Spot(Point(5.0, 0.0), 0.3, 0.6), listOf(first), Point(0.0, 0.0), 3L) { "c" }
        assertEquals("c", elsewhere.id)
    }

    @Test fun onlyFixedKindsAreSaved() {
        assertTrue("chair" in VisionGround.FIXED && "bench" in VisionGround.FIXED)
        assertTrue(listOf("person", "dog", "car", "truck").none { it in VisionGround.FIXED })
        assertTrue(LocalObstacle("x", ObstacleKind.OTHER, 0.0, 0.0, VisionGround.MAX_RADIUS_M, VisionGround.MARGIN_M).radiusM <= LocalObstacle.MAX_RADIUS_M)
    }

    /** 2026-12-03: a sync planned again round a chair starts facing it; standing or pivoting there must not stop it. */
    @Test fun onlyARobotThatDrivesIsMoving() {
        val track = MotionTrack()
        track.add(Point(0.0, 0.0), 0); track.add(Point(0.03, 0.02), 1000); track.add(Point(0.05, 0.0), 2000)
        assertTrue("pivot slide", !track.moving(2000))
        track.add(Point(0.30, 0.0), 3000)
        assertTrue(track.moving(3000))
        // Stopped since: the old samples leave the window.
        track.add(Point(0.30, 0.0), 6000)
        assertTrue(!track.moving(6000))
    }
}
