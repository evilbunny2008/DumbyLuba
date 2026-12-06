package fr.luba.poc.vision

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Green plants on gravel for "Seek weeds" (2026-12-06). */
class WeedScanTest {
    private val w = 320; private val h = 240
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    /** Grey-brown gravel with [patches] (x0, y0, x1, y1 in frame fractions) painted [colour]. */
    private fun frame(vararg patches: DoubleArray, colour: Int = rgb(60, 140, 50)): IntArray {
        val pixels = IntArray(w * h) { i -> if ((i / w + i % w) % 3 == 0) rgb(128, 120, 110) else rgb(150, 142, 130) }
        for (p in patches) for (y in (p[1] * h).toInt() until (p[3] * h).toInt()) for (x in (p[0] * w).toInt() until (p[2] * w).toInt()) pixels[y * w + x] = colour
        return pixels
    }

    @Test fun `a green tuft on gravel is one blob, gravel alone none`() {
        assertTrue(WeedScan.blobs(frame(), w, h, 0.47).isEmpty())
        val blobs = WeedScan.blobs(frame(doubleArrayOf(0.45, 0.6, 0.55, 0.75)), w, h, 0.47)
        assertEquals(1, blobs.size)
        val b = blobs.single()
        assertEquals(0.45f, b.left, 0.02f); assertEquals(0.55f, b.right, 0.02f)
        assertEquals(0.75f, b.bottom, 0.03f); assertEquals(0.6f, b.top, 0.03f)
    }

    @Test fun `lawn filling the frame bottom and brown or grey patches are not weeds`() {
        // Lawn beyond the gravel edge: as wide as the frame.
        assertTrue(WeedScan.blobs(frame(doubleArrayOf(0.0, 0.5, 1.0, 0.7)), w, h, 0.47).isEmpty())
        // Dead leaves (brown) and a shadow (dark grey).
        assertTrue(WeedScan.blobs(frame(doubleArrayOf(0.4, 0.6, 0.5, 0.7), colour = rgb(120, 90, 40)), w, h, 0.47).isEmpty())
        assertTrue(WeedScan.blobs(frame(doubleArrayOf(0.4, 0.6, 0.5, 0.7), colour = rgb(30, 30, 32)), w, h, 0.47).isEmpty())
        // Green high in the sky part of the frame (trees): not looked at.
        assertTrue(WeedScan.blobs(frame(doubleArrayOf(0.4, 0.0, 0.5, 0.2)), w, h, 0.47).isEmpty())
    }

    @Test fun `a weed is placed ahead at the distance of its foot, its height from its rise`() {
        val g = CameraGeometry(horizon = 0.47, heightFy = 0.1, behindM = 0.1, fx = 0.5)
        // Foot 0.2 below the horizon: 0.5 m from the lens, straight ahead; robot at the origin heading +x, bumper 0.3 m ahead.
        val weed = requireNotNull(WeedScan.locate(WeedScan.Blob(0.45f, 0.57f, 0.55f, 0.67f, 8), Point(0.0, 0.0), 0.0, 0.3, g))
        assertEquals(0.5, weed.distanceM, 1e-6)
        assertEquals(0.0, weed.at.y, 1e-6)
        assertEquals(0.3 - 0.1 + 0.5 + weed.radiusM, weed.at.x, 1e-6)
        // Camera 0.1 / (0.5 × 4/3) = 0.15 m high; rise 0.1 over depth 0.2: half of it.
        assertEquals(0.075, weed.heightM, 1e-6)
        assertEquals(0.0, weed.bearingDeg, 1e-6)
        // Image right is the robot's right: heading +y, a weed right of centre lies towards +x.
        val right = requireNotNull(WeedScan.locate(WeedScan.Blob(0.7f, 0.6f, 0.8f, 0.67f, 4), Point(0.0, 0.0), 90.0, 0.3, g))
        assertTrue(right.at.x > 0.1)
        // Foot above the horizon or too far: not placed.
        assertNull(WeedScan.locate(WeedScan.Blob(0.4f, 0.3f, 0.5f, 0.45f, 4), Point(0.0, 0.0), 0.0, 0.3, g))
        assertNull(WeedScan.locate(WeedScan.Blob(0.4f, 0.45f, 0.5f, 0.5f, 4), Point(0.0, 0.0), 0.0, 0.3, g))
    }

    @Test fun `weeds survive the wire`() {
        val weeds = listOf(WeedScan.Weed(Point(1.25, -3.5), 0.08, 0.06, 1.4, 135.0), WeedScan.Weed(Point(0.0, 2.0), 0.05, 0.03, 0.6, -90.0))
        val back = WeedScan.decode(WeedScan.encode(weeds))
        assertEquals(2, back.size)
        assertEquals(weeds[0].at.x, back[0].at.x, 0.01); assertEquals(weeds[1].bearingDeg, back[1].bearingDeg, 0.5)
        assertTrue(WeedScan.decode("garbage;1,2").isEmpty())
        assertNotNull(WeedScan.decode("1,2,0.1,0.05,1,0").singleOrNull())
    }
}
