package fr.luba.poc.vision

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneCameraTest {
    @After fun tearDown() = PhoneCamera.reset()

    @Test fun settingsSurviveTheWire() {
        val s = PhoneCameraSettings(usePhone = true, quarterTurns = 3, mirror = false, rollDeg = -27.5, cropLeft = 0.1, cropRight = 0.15,
            cropTop = 0.2, cropBottom = 0.05, geometry = CameraGeometry(0.3, 0.4, 0.8, 0.7, 0.55, calibrated = true), changedAt = 1234L)
        val back = PhoneCameraSettings.decode(s.encode())
        assertNotNull(back)
        assertEquals(s, back)
    }

    @Test fun unreadableSettingsAreRefused() {
        assertNull(PhoneCameraSettings.decode(""))
        assertNull(PhoneCameraSettings.decode("2;P;0;1;0;0;0;0;0;5;0.35,0.35,0.45,0.8,0.5,0"))
        assertNull(PhoneCameraSettings.decode("1;P;0;1;x;0;0;0;0;5;0.35,0.35,0.45,0.8,0.5,0"))
    }

    @Test fun valuesOutOfRangeAreBroughtBack() {
        val s = PhoneCameraSettings(quarterTurns = 5, rollDeg = 80.0, cropLeft = 0.6, cropRight = 0.45).sane()
        assertEquals(1, s.quarterTurns)
        assertEquals(PhoneCameraSettings.MAX_ROLL, s.rollDeg, 1e-9)
        assertTrue(s.cropLeft + s.cropRight <= PhoneCameraSettings.MAX_CROP_PAIR + 1e-9)
    }

    @Test fun anUntouchedPictureIsKeptWhole() {
        val w = PhoneCamera.window(960, 720, PhoneCameraSettings())
        assertEquals(960.0, w.width, 1e-6); assertEquals(720.0, w.height, 1e-6)
        assertEquals(0.0, w.centerX, 1e-6); assertEquals(0.0, w.centerY, 1e-6)
    }

    @Test fun aQuarterTurnSwapsTheSides() {
        val w = PhoneCamera.window(960, 720, PhoneCameraSettings(quarterTurns = 1))
        assertEquals(720.0, w.width, 1e-6); assertEquals(960.0, w.height, 1e-6)
    }

    @Test fun levellingKeepsTheLargestUprightRectangleInside() {
        val w = PhoneCamera.window(960, 720, PhoneCameraSettings(rollDeg = 27.0))
        // Its corners, turned back by the roll, stay inside the camera picture.
        val t = Math.toRadians(27.0)
        for (sx in listOf(-1, 1)) for (sy in listOf(-1, 1)) {
            val x = sx * w.width / 2; val y = sy * w.height / 2
            val rx = x * Math.cos(t) + y * Math.sin(t); val ry = -x * Math.sin(t) + y * Math.cos(t)
            assertTrue(Math.abs(rx) <= 480 + 1e-6 && Math.abs(ry) <= 360 + 1e-6)
        }
        assertEquals(960.0 / 720.0, w.width / w.height, 1e-9)
        assertTrue(w.width > 600)
    }

    @Test fun negativeCropsWidenTheWindowUpToTheLimit() {
        val whole = PhoneCamera.window(1000, 1000, PhoneCameraSettings())
        val s = PhoneCameraSettings(cropTop = -0.2, cropBottom = 0.1, cropLeft = -0.9).sane()
        assertEquals(PhoneCameraSettings.MIN_CROP, s.cropLeft, 1e-9)
        val w = PhoneCamera.window(1000, 1000, s)
        assertEquals(whole.height * 1.1, w.height, 1e-6)
        assertTrue("window moved up", w.centerY < 0)
        assertEquals(whole.width * 1.5, w.width, 1e-6)
    }

    @Test fun cropsMoveTheWindow() {
        val w = PhoneCamera.window(1000, 1000, PhoneCameraSettings(cropLeft = 0.2, cropBottom = 0.3))
        assertEquals(800.0, w.width, 1e-6); assertEquals(700.0, w.height, 1e-6)
        assertEquals(100.0, w.centerX, 1e-6); assertEquals(-150.0, w.centerY, 1e-6)
    }

    @Test fun theRobotCameraKeepsItsFixedRules() {
        assertSame(ObstacleRules.ROBOT_FRAME, PhoneCamera.frameRules())
        // The near row of the phone rules is the same ground distance as the robot camera's fixed one.
        assertEquals(ObstacleRules.NEAR_BOTTOM, PhoneCamera.rules(CameraGeometry.DEFAULT).nearBottom, 0.01f)
    }

    @Test fun thePhoneCameraLooksWhereItsGeometrySays() {
        val g = CameraGeometry(0.3, 0.4, 0.75, 0.7, 0.6, calibrated = true)
        PhoneCamera.offer(PhoneCameraSettings(usePhone = true, geometry = g, changedAt = 10))
        val rules = PhoneCamera.frameRules()
        assertEquals(0.3f, rules.horizon, 1e-6f)
        assertEquals((0.3 + 0.4 / (PhoneCamera.NEAR_AHEAD_M + 0.75)).toFloat(), rules.nearBottom, 1e-5f)
        assertEquals(0.3f, rules.aheadLeft, 1e-6f); assertEquals(0.9f, rules.aheadRight, 1e-6f)
        assertSame(g, PhoneCamera.watchGeometry())
        // A chair standing just ahead stops; the same box higher up (further away) does not.
        assertTrue(ObstacleRules.blocking(Detection("chair", 0.8f, 0.5f, 0.1f, 0.7f, 0.7f)))
        assertFalse(ObstacleRules.blocking(Detection("chair", 0.8f, 0.5f, 0.05f, 0.7f, 0.5f)))
    }

    @Test fun onlyNewerSettingsAreTaken() {
        assertTrue(PhoneCamera.offer(PhoneCameraSettings(usePhone = true, changedAt = 100)))
        assertFalse(PhoneCamera.offer(PhoneCameraSettings(usePhone = false, changedAt = 100)))
        assertFalse(PhoneCamera.offer(PhoneCameraSettings(usePhone = false, changedAt = 50)))
        assertTrue(PhoneCamera.settings.value.usePhone)
    }

    @Test fun aChangeOnThePilotIsAlwaysNewer() {
        PhoneCamera.offer(PhoneCameraSettings(changedAt = 5_000))
        PhoneCamera.update(PhoneCameraSettings(usePhone = true), now = 1_000)
        assertTrue(PhoneCamera.settings.value.changedAt > 5_000)
    }

    @Test fun aPreviewIsSentOnceTheExposureHasSettled() {
        val sent = mutableListOf<String>()
        PhoneCamera.opened(now = 0)
        PhoneCamera.previewAsked(7, now = 1_000)
        PhoneCamera.frame(byteArrayOf(1), 1_500) { _, stem, _ -> sent += stem }
        assertTrue(sent.isEmpty())
        PhoneCamera.frame(byteArrayOf(2), 2_600) { _, stem, _ -> sent += stem }
        PhoneCamera.frame(byteArrayOf(3), 2_800) { _, stem, _ -> sent += stem }
        assertEquals(listOf(PhoneCamera.PREVIEW_STEM), sent)
        // The same request again (frame re-sent with the same id) asks nothing new.
        PhoneCamera.previewAsked(7, now = 3_000)
        PhoneCamera.frame(byteArrayOf(4), 6_000) { _, stem, _ -> sent += stem }
        assertEquals(1, sent.size)
    }
}
