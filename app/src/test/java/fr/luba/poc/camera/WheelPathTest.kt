package fr.luba.poc.camera

import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.vision.CameraGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Side lines of the joystick path over the camera picture ([WheelPath]). */
class WheelPathTest {
    private val geometry = CameraGeometry.DEFAULT
    private val robot = RobotEnvelope.LUBA2

    @Test fun drivingStraightTheSidesConvergeTowardsTheHorizonEitherSideOfTheMiddle() {
        val (left, right) = WheelPath.sides(0.0, geometry, robot)
        assertTrue(left.isNotEmpty() && right.isNotEmpty())
        assertTrue(left.all { it.x < geometry.centerX } && right.all { it.x > geometry.centerX })
        // Further ahead: higher in the picture, closer to the middle, never above the horizon.
        assertTrue(left.zipWithNext().all { (a, b) -> b.y < a.y && b.x > a.x && b.y > geometry.horizon })
        assertTrue(left.last().aheadM <= WheelPath.REACH_M && left.last().aheadM > WheelPath.REACH_M - 0.1)
        // Symmetric about the middle.
        left.zip(right).forEach { (l, r) -> assertEquals(geometry.centerX - l.x, r.x - geometry.centerX, 1e-9); assertEquals(l.y, r.y, 1e-9) }
    }

    @Test fun turningLeftBendsBothSidesToTheLeftOfTheStraightLines() {
        val straight = WheelPath.sides(0.0, geometry, robot)
        val bent = WheelPath.sides(0.5, geometry, robot)
        for (i in 0..1) {
            val far = bent[i].last(); val same = straight[i].minBy { kotlin.math.abs(it.aheadM - far.aheadM) }
            assertTrue("side $i: $far vs $same", far.x < same.x)
        }
        val mirrored = WheelPath.sides(-0.5, geometry, robot)
        assertTrue(mirrored[1].last().x > straight[1].minBy { kotlin.math.abs(it.aheadM - mirrored[1].last().aheadM) }.x)
    }

    @Test fun aTightTurnStopsWhereTheArcTurnsBack() {
        // Radius 0.3 m: the inner side barely moves forward; nothing drawn behind the bumper or wrapping round.
        val (left, right) = WheelPath.sides(1 / 0.3, geometry, robot)
        (left + right).forEach { assertTrue(it.aheadM >= 0.05 && it.aheadM <= WheelPath.REACH_M) }
        assertTrue(left.zipWithNext().all { (a, b) -> b.aheadM >= a.aheadM } && right.zipWithNext().all { (a, b) -> b.aheadM >= a.aheadM })
    }
}
