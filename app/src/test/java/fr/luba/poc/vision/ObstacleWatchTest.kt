package fr.luba.poc.vision

import fr.luba.poc.gateway.GatewayProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObstacleWatchTest {
    private val carAhead = Detection("car", 0.7f, 0.1f, 0.3f, 0.9f, 0.95f)

    @Test fun aCarCloseAheadStopsOnceSeenInTwoOfThreeFrames() {
        val watch = ObstacleWatch().apply { arm(0) }
        assertEquals(ObstacleWatch.Decision.None, watch.frame(listOf(carAhead), 1000, 1000))
        assertEquals(ObstacleWatch.Decision.None, watch.frame(emptyList(), 1200, 1200))
        val stop = watch.frame(listOf(carAhead), 1400, 1400)
        assertTrue(stop is ObstacleWatch.Decision.Stop)
        assertEquals("car", (stop as ObstacleWatch.Decision.Stop).detection?.label)
        assertFalse(stop.stale)
    }

    /**
     * 2026-12-10: a "fire hydrant" (76 %, box 0.68–0.99 × 0.29–0.83) stopped a route under the carport. NSW hydrants are
     * in the ground: the label no longer stops the mower; the same box as a car still does.
     */
    @Test fun aFireHydrantNoLongerStopsTheMower() {
        assertFalse(ObstacleRules.blocking(Detection("fire hydrant", 0.76f, 0.68f, 0.29f, 0.99f, 0.83f)))
        assertTrue(ObstacleRules.blocking(Detection("car", 0.76f, 0.68f, 0.29f, 0.99f, 0.83f)))
    }

    @Test fun aSingleFalseDetectionNeverStops() {
        val watch = ObstacleWatch().apply { arm(0) }
        var t = 0L
        repeat(10) { k ->
            t += 200
            val decision = watch.frame(if (k % 3 == 0) listOf(carAhead) else emptyList(), t, t)
            assertEquals(ObstacleWatch.Decision.None, decision)
        }
    }

    @Test fun afterAStopTheWatchHoldsWhileThePilotStops() {
        val watch = ObstacleWatch().apply { arm(0) }
        watch.frame(listOf(carAhead), 0, 0)
        assertTrue(watch.frame(listOf(carAhead), 200, 200) is ObstacleWatch.Decision.Stop)
        assertEquals(ObstacleWatch.Decision.None, watch.frame(listOf(carAhead), 400, 400))
        assertEquals(ObstacleWatch.Decision.None, watch.frame(listOf(carAhead), 600, 600))
        assertTrue(watch.frame(listOf(carAhead), 5300, 5300) is ObstacleWatch.Decision.Stop)
    }

    @Test fun farSideOrHarmlessObjectsDoNotBlock() {
        assertFalse(ObstacleRules.blocking(Detection("car", 0.9f, 0.4f, 0.1f, 0.5f, 0.3f)))      // far: small, high in the frame
        assertFalse(ObstacleRules.blocking(Detection("person", 0.9f, 0.0f, 0.4f, 0.15f, 0.95f))) // beside the way
        assertFalse(ObstacleRules.blocking(Detection("car", 0.3f, 0.2f, 0.3f, 0.8f, 0.95f)))     // unsure
        assertFalse(ObstacleRules.blocking(Detection("kite", 0.9f, 0.2f, 0.3f, 0.8f, 0.95f)))    // not an obstacle kind
        assertTrue(ObstacleRules.blocking(Detection("dog", 0.6f, 0.45f, 0.5f, 0.6f, 0.7f)))
        assertTrue(ObstacleRules.blocking(Detection("car", 0.6f, 0.0f, 0.05f, 1.0f, 0.95f)))     // fills the frame
        assertFalse(ObstacleRules.blocking(Detection("truck", 0.5f, 0.05f, 0.18f, 0.45f, 0.42f))) // 19:52: the shed, 15 m away
    }

    /** 2026-12-03 22:23: a twig on the gravel in the headlamp's light, scored "bird", stopped a map sync. */
    @Test fun aBirdNeverStopsTheMower() {
        val twig = Detection("bird", 0.54f, 0.71f, 0.60f, 0.77f, 0.69f)
        assertFalse(ObstacleRules.blocking(twig))
        assertTrue(ObstacleRules.blocking(twig.copy(label = "cat")))
    }

    /** 2026-12-03 22:29: the pot on a wheeled saucer the robot pushed; the model may call a pot a "vase". */
    @Test fun aPotIsAvoidedEvenWhenTheModelCallsItAVase() {
        val pot = Detection("vase", 0.48f, 0.30f, 0.31f, 0.64f, 0.85f)
        assertTrue(ObstacleRules.blocking(pot))
        assertTrue(pot.label in VisionGround.FIXED)
        assertEquals("Pot", ObstacleRules.label("vase"))
    }

    @Test fun aPatternFlatOnTheGroundIsNotFurniture() {
        // 2026-12-03 08:28: the roof's shadow stripes on area B bricks, path clear.
        assertFalse(ObstacleRules.blocking(Detection("bench", 0.52f, 0.49f, 0.38f, 1.0f, 0.97f)))
        // 2026-12-02 21:54: a real bench close ahead, at night.
        assertTrue(ObstacleRules.blocking(Detection("bench", 0.65f, 0.0f, 0.09f, 0.43f, 0.60f)))
        // 2026-12-07: a patch of ground in the lower right corner scored "sheep", no sheep about; a real one rises above the horizon.
        assertFalse(ObstacleRules.blocking(Detection("sheep", 0.61f, 0.59f, 0.81f, 1.0f, 1.0f)))
        assertTrue(ObstacleRules.blocking(Detection("sheep", 0.61f, 0.3f, 0.2f, 0.7f, 0.9f)))
        // Low kinds keep the plain rule: a cat close ahead stays below the horizon.
        assertTrue(ObstacleRules.blocking(Detection("cat", 0.6f, 0.4f, 0.55f, 0.6f, 0.8f)))
    }

    @Test fun aLostStreamStopsOnlyWhileDrivingAndOnceItWasLive() {
        val watch = ObstacleWatch().apply { arm(59_000) }
        assertEquals(ObstacleWatch.Decision.None, watch.tick(moving = true, now = 60_000))   // first frame still awaited
        watch.frame(emptyList(), 50_000, 60_000)                                               // left from before the arming
        assertEquals(ObstacleWatch.Decision.None, watch.tick(moving = true, now = 60_100))
        watch.frame(emptyList(), 60_000, 60_000)
        assertEquals(ObstacleWatch.Decision.None, watch.tick(moving = true, now = 60_000 + ObstacleWatch.STALE_MS - 100))
        assertEquals(ObstacleWatch.Decision.None, watch.tick(moving = false, now = 60_000 + ObstacleWatch.STALE_MS + 500))
        val stop = watch.tick(moving = true, now = 60_000 + ObstacleWatch.STALE_MS + 100)
        assertTrue(stop is ObstacleWatch.Decision.Stop && stop.stale)
    }

    @Test fun modelOutputsAreToldApartWhateverTheirOrder() {
        val labels = listOf("person", "bicycle", "car")
        val boxes = floatArrayOf(0.3f, 0.1f, 0.95f, 0.9f, 0f, 0f, 0f, 0f)
        val classes = floatArrayOf(2f, 0f)
        val scores = floatArrayOf(0.81f, 0.1f)
        val count = floatArrayOf(1f)
        for (order in listOf(listOf(boxes, classes, scores, count), listOf(scores, count, boxes, classes))) {
            val found = ObstacleDetector.decode(order, labels)
            assertEquals(1, found.size)
            assertEquals(Detection("car", 0.81f, 0.1f, 0.3f, 0.9f, 0.95f), found[0])
        }
    }

    @Test fun pilotTextIsRebuiltFromTheWire() {
        assertTrue(VisionStopWire.display(VisionStopWire.obstacle(carAhead)).contains("(70 %)"))
        assertTrue(VisionStopWire.display(VisionStopWire.stale(1.6)).contains("1.6"))
        assertTrue(VisionStopWire.display("Gateway: " + VisionStopWire.obstacle(carAhead)).contains("(70 %)"))
        assertNull(ObstacleRules.nearest(emptyList()))
    }

    @Test fun aDriveWaitsForTheCameraStreamToSettle() {
        // 2026-12-02 21:25:19 stream live, 21:25:21 first pivot refused with -2804.
        assertEquals(GatewayVision.SETTLE_MS, GatewayVision.settleMs(enabled = true, wanted = true, live = false, liveSince = 0, now = 10_000))
        assertEquals(1_000L, GatewayVision.settleMs(enabled = true, wanted = true, live = true, liveSince = 10_000, now = 12_000))
        assertEquals(0L, GatewayVision.settleMs(enabled = true, wanted = true, live = true, liveSince = 10_000, now = 13_000))
        assertEquals(0L, GatewayVision.settleMs(enabled = false, wanted = true, live = false, liveSince = 0, now = 10_000))
        assertEquals(0L, GatewayVision.settleMs(enabled = true, wanted = false, live = false, liveSince = 0, now = 10_000))
    }

    @Test fun aDarkImageAsksForTheHeadlampOncePerDrive() {
        assertEquals(0, GatewayVision.meanLuma(IntArray(10) { 0xFF000000.toInt() }))
        assertEquals(255, GatewayVision.meanLuma(IntArray(10) { 0xFFFFFFFF.toInt() }))
        GatewayVision.pilotArmed(false); GatewayVision.refresh(0)
        GatewayVision.pilotArmed(true)                       // arming resets the count
        assertFalse(GatewayVision.dark(20))
        assertFalse(GatewayVision.dark(120))                 // a bright frame breaks the run
        assertFalse(GatewayVision.dark(20))
        assertTrue(GatewayVision.dark(20))
        assertFalse(GatewayVision.dark(10))                  // asked once per drive
        GatewayVision.pilotArmed(false)
    }

    @Test fun theGatewayAnnouncesItsCameraWatch() {
        val caps = GatewayProtocol.capabilities(GatewayProtocol.Frame(GatewayProtocol.WELCOME, GatewayProtocol.welcome()))
        assertTrue(GatewayProtocol.CAP_VISION in caps)
    }
}
