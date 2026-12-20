package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2

class TransitJogsTest {
    private fun e(ax: Double, ay: Double, bx: Double, by: Double, cutting: Boolean = false) = SimEdge(Point(ax, ay), Point(bx, by), cutting)
    private fun dir(e: SimEdge) = Math.toDegrees(atan2(e.b.y - e.a.y, e.b.x - e.a.x))
    private fun turn(a: SimEdge, b: SimEdge) = abs(((dir(b) - dir(a) + 540.0) % 360.0) - 180.0)

    // The step seen in the gate (2026-12-20 route): 2.29 m, 0.22 m at -77°, then on at +81°.
    private val gate = listOf(e(-4.53, 19.11, -3.36, 21.08), e(-3.36, 21.08, -3.15, 21.01), e(-3.15, 21.01, -2.86, 21.61), e(-2.86, 21.61, -2.35, 22.65))

    @Test fun stepFoldedAway() {
        val out = TransitJogs.smooth(gate) { _, _ -> true }
        assertEquals(gate.size, out.size)
        assertEquals(gate[0].a, out[0].a); assertEquals(gate[1].b, out[1].b)
        assertTrue(out.zipWithNext().all { (a, b) -> turn(a, b) < 20.0 })
    }

    @Test fun keptWhenTheShortcutLeavesTheSurface() = assertEquals(gate, TransitJogs.smooth(gate) { _, _ -> false })

    @Test fun cuttingNeverTouched() {
        val cut = gate.mapIndexed { i, x -> if (i == 1) x.copy(cutting = true, bladesOn = true) else x }
        assertEquals(cut, TransitJogs.smooth(cut) { _, _ -> true })
    }

    @Test fun realCornerKept() {
        // 90° corner then on in the same turning sense: not a step.
        val corner = listOf(e(0.0, 0.0, 2.0, 0.0), e(2.0, 0.0, 2.0, 0.3), e(2.0, 0.3, 0.0, 0.3))
        assertEquals(corner, TransitJogs.smooth(corner) { _, _ -> true })
    }
}
