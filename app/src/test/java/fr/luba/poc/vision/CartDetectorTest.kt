package fr.luba.poc.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.ln

class CartDetectorTest {
    // Two anchors: (y 0.25, x 0.25, h 0.1, w 0.2) and (y 0.6, x 0.5, h 0.4, w 0.2).
    private val anchors = floatArrayOf(0.25f, 0.25f, 0.1f, 0.2f, 0.6f, 0.5f, 0.4f, 0.2f)

    @Test
    fun bestAnchorDecodedAgainstItsAnchor() {
        // Second anchor wins (cart logit 2 > -1); offsets: y +0.5·h, x 0, size ×e^ln2 = ×2 tall, ×1 wide.
        val boxes = floatArrayOf(0f, 0f, 0f, 0f, 0.5f, 0f, ln(2f), 0f)
        val logits = floatArrayOf(0f, -1f, 0f, 2f)
        val d = CartDetector.best(boxes, logits, anchors)!!
        assertEquals("cart", d.label)
        assertEquals(0.881f, d.score, 0.001f)          // sigmoid(2)
        assertEquals(0.4f, d.left, 1e-5f); assertEquals(0.6f, d.right, 1e-5f)
        assertEquals(0.4f, d.top, 1e-5f); assertEquals(1.0f, d.bottom, 1e-5f) // y centre 0.8, height 0.8 → 0.4..1.2, clipped
    }

    @Test
    fun malformedOutputsGiveNothing() {
        assertNull(CartDetector.best(FloatArray(4), FloatArray(4), anchors))
        assertNull(CartDetector.best(FloatArray(0), FloatArray(0), FloatArray(0)))
    }
}
