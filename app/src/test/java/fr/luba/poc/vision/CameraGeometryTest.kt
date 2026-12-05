package fr.luba.poc.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CameraGeometryTest {
    private val truth = CameraGeometry(horizon = 0.44, heightFy = 0.12, behindM = 0.18, fx = 0.36, centerX = 0.52)
    private fun mark(ahead: Double, right: Double) = CameraGeometry.Companion.Mark(ahead, right,
        truth.centerX + right * truth.fx / (ahead + truth.behindM), truth.horizon + truth.heightFy / (ahead + truth.behindM))

    /** Four marks seen through a known camera give it back. */
    @Test fun fourMarksGiveTheCameraBack() {
        val (g, refusal) = CameraGeometry.fit(listOf(mark(0.5, 0.0), mark(1.0, 0.0), mark(1.5, 0.0), mark(1.0, 0.5)))
        assertNull(refusal); assertNotNull(g)
        assertEquals(truth.horizon, g!!.horizon, 0.005)
        assertEquals(truth.heightFy, g.heightFy, 0.005)
        assertEquals(truth.behindM, g.behindM, 0.01)
        assertEquals(truth.fx, g.fx, 0.01)
        assertEquals(truth.centerX, g.centerX, 1e-9)
        // A ground point is then placed where it is.
        assertEquals(1.2 + truth.behindM, g.distance(truth.horizon + truth.heightFy / (1.2 + truth.behindM))!!, 0.01)
    }

    @Test fun aSideMarkOnTheWrongSideIsRefused() {
        val wrong = mark(1.0, 0.5).let { it.copy(x = 2 * truth.centerX - it.x) }
        assertNotNull(CameraGeometry.fit(listOf(mark(0.5, 0.0), mark(1.0, 0.0), mark(1.5, 0.0), wrong)).second)
    }

    @Test fun theGeometryTravelsToTheGatewayIntact() {
        val g = truth.copy(calibrated = true)
        assertEquals(g.encode(), CameraGeometry.decode(g.encode())!!.encode())
        assertNull(CameraGeometry.decode("nonsense"))
    }
}
