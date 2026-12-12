package fr.luba.poc.autonomy

import fr.luba.poc.map.PhoneGravity
import fr.luba.poc.map.Point
import fr.luba.poc.simulation.PathFollower
import fr.luba.poc.simulation.SimEdge
import fr.luba.poc.simulation.SlopeMemory
import fr.luba.poc.simulation.TiltSlip
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlopeStateStoreTest {
    private fun learnt(): SlopeMemory = SlopeMemory().apply {
        repeat(3) { observe(Point(2.5, 19.5), 0.0, 1.0, -0.2, 1.0); commit() }
    }

    @Test fun `slope memory and tilt model survive a gateway restart`() {
        val dir = Files.createTempDirectory("slope").toFile()
        val memory = learnt()
        val tilt = TiltSlip({ PhoneGravity(0.5, 0.0, 9.7) }, 90.0)
        repeat(3) { tilt.observe(-0.1, 1.0); tilt.commit() }
        val mount = TiltMountSpec(90.0, null)
        SlopeStateStore(dir).write(memory, tilt, SlopeStateStore.mountKey(mount))

        val restored = SlopeMemory().also { SlopeStateStore(dir).restore(it) }
        val before = requireNotNull(memory.slip(Point(2.5, 19.5)))
        val after = requireNotNull(restored.slip(Point(2.5, 19.5)))
        assertEquals(before.x, after.x, 1e-9); assertEquals(before.y, after.y, 1e-9)

        val again = TiltSlip({ PhoneGravity(0.5, 0.0, 9.7) }, 90.0).also { SlopeStateStore(dir).restore(it, SlopeStateStore.mountKey(mount)) }
        assertEquals(requireNotNull(tilt.expected()), requireNotNull(again.expected()), 1e-9)
        // Another mount: the fit is not reused.
        val other = TiltSlip({ PhoneGravity(0.5, 0.0, 9.7) }, 0.0)
        val prior = other.expected()
        SlopeStateStore(dir).restore(other, SlopeStateStore.mountKey(TiltMountSpec(0.0, null)))
        assertEquals(prior, other.expected())
    }

    @Test fun `no saved state leaves an empty memory`() {
        val dir = Files.createTempDirectory("slope").toFile()
        val memory = SlopeMemory().also { SlopeStateStore(dir).restore(it) }
        assertTrue(memory.isEmpty)
        assertNull(SlopeStateStore(dir).read())
    }

    @Test fun `the follower reports its slope state`() {
        val follower = PathFollower(listOf(SimEdge(Point(0.0, 0.0), Point(5.0, 0.0), true)), 0, 1, 0.12).also { it.slope = learnt() }
        follower.command(Point(0.5, 0.0), 0.0, 300, 351, 0.11, 0.00105, 80)
        val d = follower.slopeDiagnostics()
        assertNotNull(d["slopeTrimDeg"]); assertEquals("none", d["slopeSource"])
    }
}
