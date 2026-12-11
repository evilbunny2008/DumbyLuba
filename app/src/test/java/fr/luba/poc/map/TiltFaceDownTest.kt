package fr.luba.poc.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** 2026-12-11, user: the gateway phone turned face down so a prism reaches its cameras. */
class TiltFaceDownTest {
    private fun close(a: PhoneGravity, b: PhoneGravity) {
        assertEquals(a.x, b.x, 1e-9); assertEquals(a.y, b.y, 1e-9); assertEquals(a.z, b.z, 1e-9)
    }

    @Test fun aFaceDownReferenceIsAccepted() {
        val flat = TiltCalibration.faceUp(PhoneGravity(0.3, -0.2, 9.79))
        val (calibration, refusal) = TiltCalibration.capture(List(6) { flat }, 90.0, 0L)
        assertNotNull(refusal ?: "", calibration)
    }

    @Test fun aSaggingFaceDownPhoneStillLevelsToTheVertical() {
        for (sag in listOf(0.0, 10.0, 30.0)) {
            val a = Math.toRadians(180.0 - sag)
            val reference = PhoneGravity(0.0, 9.8 * kotlin.math.sin(a), 9.8 * kotlin.math.cos(a))
            val leveled = TiltCalibration(reference, 0.0, 0L).level(reference)
            assertEquals(0.0, leveled.x, 1e-9); assertEquals(0.0, leveled.y, 1e-9); assertEquals(9.8, leveled.z, 1e-9)
        }
    }

    @Test fun faceDownReadsTheSlopesAsFaceUpWouldWithTheSameMount() {
        val holder = PhoneGravity(0.4, -0.3, 9.79)
        for (angle in listOf(0.0, 35.0, 90.0, 210.0)) for ((forward, right) in listOf(0.0 to 0.0, 0.12 to 0.0, -0.05 to 0.08)) {
            val up = TiltCalibration(holder, angle, 0L)
            val down = TiltCalibration(TiltCalibration.faceUp(holder), angle, 0L)
            val reading = PhoneTilt.gravity(forward, right, angle).let { PhoneGravity(it.x + holder.x, it.y + holder.y, it.z) }
            close(up.level(reading), down.level(TiltCalibration.faceUp(reading)))
        }
        // Flat ground, face down: levelled to the vertical, no slope.
        val down = TiltCalibration(TiltCalibration.faceUp(PhoneGravity(0.0, 0.0, 9.8)), 0.0, 0L)
        val (f, r) = requireNotNull(PhoneTilt.robotSlopes(down.level(PhoneGravity(0.0, 0.0, -9.8)), 0.0))
        assertEquals(0.0, f, 1e-9); assertEquals(0.0, r, 1e-9)
    }
}
