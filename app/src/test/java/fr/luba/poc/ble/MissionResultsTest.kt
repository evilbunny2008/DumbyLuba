package fr.luba.poc.ble

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 2027-01-02, user: "Mowing interrupted, 99 %" once the mowing run by the gateway was finished. */
class MissionResultsTest {
    @get:Rule val folder = TemporaryFolder()
    private val bundle = ByteArray(25_000) { (it * 7).toByte() }

    @Test fun `kept across a restart until the pilot confirms them`() {
        MissionResults(folder.root).keep(1_000L, bundle)
        val again = MissionResults(folder.root)
        val pieces = again.pieces()
        assertTrue(pieces.size > 1 && pieces.all { MissionResults.idOf(it) == 1_000L })
        val assembler = MissionChunks.Assembler()
        assertArrayEquals(bundle, pieces.mapNotNull { assembler.add(it) }.single())
        again.received(999L)
        assertEquals("another id confirmed", pieces.size, again.pieces().size)
        again.received(1_000L)
        assertTrue(again.pieces().isEmpty())
        assertFalse(File(folder.root, MissionResults.FILE).exists())
    }

    @Test fun `written again only where they are missing`() {
        assertTrue(MissionResults.wanted(1_000L, 0L, running = false, progressAt = 900L))
        assertTrue(MissionResults.wanted(1_000L, 0L, running = false, progressAt = null))
        assertFalse("already written", MissionResults.wanted(1_000L, 1_000L, running = false, progressAt = null))
        assertFalse("a route runs here", MissionResults.wanted(1_000L, 0L, running = true, progressAt = 900L))
        assertFalse("later progress here", MissionResults.wanted(1_000L, 0L, running = false, progressAt = 1_100L))
    }
}
