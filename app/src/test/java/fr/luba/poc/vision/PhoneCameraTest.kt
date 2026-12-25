package fr.luba.poc.vision

import org.junit.After
import org.junit.Assert.assertArrayEquals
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

    /** 2026-12-25, user: the gateway takes the crop set on the pilot, even when it holds settings stamped later. */
    @Test fun aRemotePilotsSettingsAreTakenWhateverTheirTime() {
        PhoneCamera.offer(PhoneCameraSettings(usePhone = true, cropTop = 0.1, changedAt = 9_000))
        assertTrue(PhoneCamera.offer(PhoneCameraSettings(usePhone = true, cropTop = 0.3, changedAt = 1_000), fromPilot = true))
        assertEquals(0.3, PhoneCamera.settings.value.cropTop, 1e-9)
        assertTrue(PhoneCamera.settings.value.changedAt > 9_000)
        // The same settings again change nothing; the gateway's own frames still need to be newer.
        assertFalse(PhoneCamera.offer(PhoneCameraSettings(usePhone = true, cropTop = 0.3, changedAt = 2_000), fromPilot = true))
        assertFalse(PhoneCamera.offer(PhoneCameraSettings(usePhone = true, cropTop = 0.1, changedAt = 1_000)))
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
        PhoneCamera.frame(byteArrayOf(1), 1_500, send = { _, stem, _ -> sent += stem })
        assertTrue(sent.isEmpty())
        PhoneCamera.frame(byteArrayOf(2), 2_600, send = { _, stem, _ -> sent += stem })
        PhoneCamera.frame(byteArrayOf(3), 2_800, send = { _, stem, _ -> sent += stem })
        assertEquals(listOf(PhoneCamera.PREVIEW_STEM), sent)
        // The same request again (frame re-sent with the same id) asks nothing new.
        PhoneCamera.previewAsked(7, now = 3_000)
        PhoneCamera.frame(byteArrayOf(4), 6_000, send = { _, stem, _ -> sent += stem })
        assertEquals(1, sent.size)
    }

    @Test fun livePicturesGoAtTheirPaceUntilTheHoldEnds() {
        PhoneCamera.resetLive()
        val sent = mutableListOf<Long>()
        PhoneCamera.liveAsked(true, now = 0)
        listOf(100L, 300L, 600L, 900L, 1_200L).forEach { at -> PhoneCamera.frame(byteArrayOf(1), at, send = { t, stem, _ -> if (stem == PhoneCamera.LIVE_STEM) sent += t }) }
        assertEquals(listOf(100L, 600L, 1_200L), sent)
        PhoneCamera.tick(now = PhoneCamera.LIVE_HOLD_MS + 1)
        assertFalse(PhoneCamera.streaming.value)
        PhoneCamera.frame(byteArrayOf(1), PhoneCamera.LIVE_HOLD_MS + 2_000, send = { t, _, _ -> sent += t })
        assertEquals(3, sent.size)
    }

    @Test fun theLiveRequestFollowsTheScreensShowingIt() {
        PhoneCamera.resetLive()
        assertFalse(PhoneCamera.liveWanted)
        PhoneCamera.holdLive(true); PhoneCamera.holdLive(true); PhoneCamera.holdLive(false)
        assertTrue(PhoneCamera.liveWanted)
        PhoneCamera.holdLive(false); PhoneCamera.holdLive(false)
        assertFalse(PhoneCamera.liveWanted)
        PhoneCamera.liveReceived(byteArrayOf(9), now = 1_000)
        assertNotNull(PhoneCamera.freshLive(now = 1_000 + PhoneCamera.LIVE_STALE_MS))
        assertNull(PhoneCamera.freshLive(now = 1_001 + PhoneCamera.LIVE_STALE_MS))
        PhoneCamera.resetLive()
    }

    private fun cornersInside(w: Int, h: Int, s: PhoneCameraSettings, win: PhoneCameraWindow): Boolean {
        val t = Math.toRadians(s.rollDeg); val c = Math.cos(t); val sn = Math.sin(t)
        return listOf(-1, 1).all { i -> listOf(-1, 1).all { j ->
            val x = win.centerX + i * win.width / 2; val y = win.centerY + j * win.height / 2
            Math.abs(x * c + y * sn) <= w / 2.0 + 1e-3 && Math.abs(-x * sn + y * c) <= h / 2.0 + 1e-3 } }
    }

    @Test fun theClearWindowIsTheWholeCropWhenNothingIsBlack() {
        val s = PhoneCameraSettings(rollDeg = 27.0, cropLeft = 0.1, cropTop = 0.05).sane()
        val win = PhoneCamera.window(960, 720, s); val clear = PhoneCamera.clearWindow(960, 720, s)
        assertEquals(win.width, clear.width, 1e-6); assertEquals(win.height, clear.height, 1e-6)
    }

    @Test fun theClearWindowLeavesOutTheBlackCorners() {
        val s = PhoneCameraSettings(rollDeg = -27.0, cropTop = -0.3, cropBottom = 0.1, cropLeft = -0.2, cropRight = -0.2).sane()
        val win = PhoneCamera.window(960, 720, s); val clear = PhoneCamera.clearWindow(960, 720, s)
        assertFalse(cornersInside(960, 720, s, win))
        assertTrue(cornersInside(960, 720, s, clear))
        assertTrue(clear.width <= win.width + 1e-6 && clear.height <= win.height + 1e-6)
        // Still a good part of the levelled picture's inscribed rectangle.
        val inscribed = PhoneCamera.window(960, 720, PhoneCameraSettings(rollDeg = -27.0))
        assertTrue(clear.width * clear.height >= 0.8 * inscribed.width * inscribed.height)
    }

    @Test fun theClearWindowIsNoThinStripOnATurnedWidenedPicture() {
        // A turned picture, levelled a lot and widened on every side: the clear part kept was a thin strip (about a
        // third of the window's width) before the search over row pairs.
        val s = PhoneCameraSettings(quarterTurns = 1, rollDeg = 29.0, cropLeft = -0.3, cropRight = -0.3, cropTop = -0.3, cropBottom = -0.3).sane()
        val win = PhoneCamera.window(640, 480, s); val clear = PhoneCamera.clearWindow(640, 480, s)
        assertTrue(cornersInside(480, 640, s, clear)) // turned: the frame is 480 wide
        assertTrue(clear.width >= 0.5 * win.width)
        assertTrue(clear.height >= 0.7 * win.height)
    }

    @Test fun aLiveStemCarriesTheClearPart() {
        val clear = floatArrayOf(0.1f, 0.25f, 0.6f, 0.5f)
        val stem = PhoneCamera.liveStem(clear)
        assertEquals("live:0.1000,0.2500,0.6000,0.5000", stem)
        assertArrayEquals(clear, PhoneCamera.liveClear(stem), 1e-6f)
        // An older gateway sends a bare stem with the clear part alone: shown whole.
        assertArrayEquals(PhoneCamera.WHOLE, PhoneCamera.liveClear(PhoneCamera.LIVE_STEM), 0f)
        assertArrayEquals(PhoneCamera.WHOLE, PhoneCamera.liveClear("live:x,1,2"), 0f)
        // Out of range values stay inside the picture.
        assertArrayEquals(floatArrayOf(0.5f, 0f, 0.5f, 1f), PhoneCamera.liveClear("live:0.5,-1,0.9,3"), 1e-6f)
        assertNull(PhoneCamera.liveClear(VisionPhotoWire.stem("person", 0.8f, null, null)))
        assertNull(PhoneCamera.liveClear(PhoneCamera.PREVIEW_STEM))
    }

    @Test fun theClearFractionIsTheClearWindowInTheCrop() {
        val plain = PhoneCameraSettings(rollDeg = 27.0, cropLeft = 0.1, cropTop = 0.05).sane()
        assertArrayEquals(PhoneCamera.WHOLE, PhoneCamera.clearFraction(960, 720, plain), 1e-4f)
        val s = PhoneCameraSettings(rollDeg = -27.0, cropTop = -0.3, cropBottom = 0.1, cropLeft = -0.2, cropRight = -0.2).sane()
        val f = PhoneCamera.clearFraction(960, 720, s)
        val win = PhoneCamera.window(960, 720, s); val clear = PhoneCamera.clearWindow(960, 720, s)
        assertEquals(clear.width / win.width, f[2].toDouble(), 1e-4)
        assertEquals(clear.height / win.height, f[3].toDouble(), 1e-4)
        assertTrue(f[0] >= 0f && f[1] >= 0f && f[0] + f[2] <= 1.0001f && f[1] + f[3] <= 1.0001f)
    }

    @Test fun aJpegSizeIsReadFromItsHeader() {
        val header = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 4, 0, 0,
            0xFF.toByte(), 0xC0.toByte(), 0, 11, 8, 0x01, 0xE0.toByte(), 0x02, 0x80.toByte(), 3, 0, 0, 0, 0)
        assertEquals(640 to 480, PhoneCamera.jpegSize(header))
        assertNull(PhoneCamera.jpegSize(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4, 5, 6, 7, 8, 9)))
    }

    /** 2026-12-25: the gateway's own controller must not close the live picture a watching pilot asked for. */
    @Test fun onlyAPilotOpensOrClosesTheLivePicture() {
        assertEquals(true, PhoneCamera.liveRequest("L", fromThisPhone = false))
        assertEquals(false, PhoneCamera.liveRequest("", fromThisPhone = false))
        assertNull("older pilot: left as it is", PhoneCamera.liveRequest(null, fromThisPhone = false))
        assertNull(PhoneCamera.liveRequest("", fromThisPhone = true))
        assertNull(PhoneCamera.liveRequest("L", fromThisPhone = true))
    }

    /** 2026-12-25: two layouts, the case bends with a cold pack inside; each keeps its own crop and calibration. */
    @Test fun twoLayoutsKeepTheirOwnCrop() {
        val normal = PhoneCameraSettings(usePhone = true, cropTop = 0.1, changedAt = 5)
        val (first, kept) = PhoneCamera.swapped(normal, null)
        assertTrue("first switch starts from a copy", first.sameLayout(normal))
        assertSame(normal, kept)
        val cold = first.copy(cropTop = 0.25)
        val (back, keptCold) = PhoneCamera.swapped(cold.copy(usePhone = false), kept)
        assertEquals(0.1, back.cropTop, 1e-9)
        assertFalse("camera choice follows the one in use", back.usePhone)
        assertEquals(0.25, keptCold.cropTop, 1e-9)
    }
}
