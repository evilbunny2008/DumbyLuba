package fr.luba.poc.camera

import org.junit.Assert.assertEquals
import fr.luba.poc.vision.PhoneCamera
import org.junit.Test

class GatewayLiveAspectTest {
    @Test fun portraitCropKeepsItsShape() {
        assertEquals(480f / 640f, liveAspect(480, 640), 0.001f)
        assertEquals(MIN_LIVE_ASPECT, liveAspect(200, 1000), 0.001f)
    }

    @Test fun landscapeAndMissingSizes() {
        assertEquals(4f / 3f, liveAspect(640, 480), 0.001f)
        assertEquals(2.4f, liveAspect(1000, 100), 0.001f)
        assertEquals(16f / 9f, liveAspect(0, 0), 0.001f)
    }

    @Test fun aheadBoxFollowsTheSetupLines() {
        val g = PhoneCamera.DEFAULT_GEOMETRY
        val r = PhoneCamera.rules(g)
        val f = aheadFraction(g)
        assertEquals(r.aheadLeft, f[0], 0.001f)
        assertEquals(r.horizon, f[1], 0.001f)
        assertEquals(r.aheadRight - r.aheadLeft, f[2], 0.001f)
        assertEquals(r.nearBottom - r.horizon, f[3], 0.001f)
    }
}
