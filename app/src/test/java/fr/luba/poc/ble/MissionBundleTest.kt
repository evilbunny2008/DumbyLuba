package fr.luba.poc.ble

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MissionBundleTest {
    private val hash = "a".repeat(64)

    private fun folder(): File = Files.createTempDirectory("bundle").toFile()

    @Test fun theGatewayGetsThePilotsMowingFilesAndSettingsOnly() {
        val pilot = folder()
        File(pilot, "placed-outlines.json").writeText("""{"outlines":1}""")
        File(pilot, "obstacles.json").writeText("[]")
        File(pilot, "map-$hash.json").writeText("map")
        File(pilot, "mission-trail-$hash.bin").writeBytes(byteArrayOf(1, 2, 3))
        File(pilot, "mowing-history.json").writeText("pilot's history")
        File(pilot, "relay-latest.json").writeText("never")
        val prefs = mapOf(
            "motion_calibration" to mapOf("gain" to 0.116f, "samples" to 3, "at" to 5L, "ok" to true, "robot" to "x", "tags" to setOf("b", "a")),
            "aliyun_identity" to mapOf("token" to "secret"))
        val bundle = MissionBundle.collect(pilot, { prefs[it].orEmpty() }, sentAt = 42)

        val gateway = folder()
        File(gateway, "difficulties.json").writeText("stale, not on the pilot any more")
        File(gateway, "mowing-history.json").writeText("older copy")
        val written = mutableMapOf<String, Map<String, Any>>()
        val applied = MissionBundle.apply(bundle, gateway) { name, values -> written[name] = values }

        assertEquals(5, applied.files); assertEquals(42L, applied.sentAt)
        assertEquals("""{"outlines":1}""", File(gateway, "placed-outlines.json").readText())
        assertArrayEquals(byteArrayOf(1, 2, 3), File(gateway, "mission-trail-$hash.bin").readBytes())
        assertFalse("removed on the pilot, removed here", File(gateway, "difficulties.json").exists())
        assertEquals("pilot's history", File(gateway, "mowing-history.json").readText())
        assertFalse(File(gateway, "relay-latest.json").exists())
        assertFalse("no credentials", "aliyun_identity" in written)
        assertEquals(mapOf("gain" to 0.116f, "samples" to 3, "at" to 5L, "ok" to true, "robot" to "x", "tags" to setOf("a", "b")),
            written["motion_calibration"])
        assertTrue("every settings file replaced, empty ones too", written.keys == MissionBundle.PREFS)
    }

    @Test fun whatTheGatewayLearntGoesBackWithoutTheUsersEdits() {
        val gateway = folder()
        File(gateway, "mission-checkpoint-$hash.json").writeText("progress")
        File(gateway, "mowing-history.json").writeText("with this mowing")
        File(gateway, "placed-outlines.json").writeText("gateway's copy")
        val prefs = mapOf("motion_calibration" to mapOf("gain" to 0.12f), "smart_features" to mapOf("adaptive_speed" to false))
        val back = MissionBundle.collect(gateway, { prefs[it].orEmpty() }, 7, MissionBundle.Kind.RETURN)
        val pilot = folder()
        File(pilot, "placed-outlines.json").writeText("edited meanwhile")
        File(pilot, "mission-trail-$hash.bin").writeText("finished on the gateway")
        val written = mutableMapOf<String, Map<String, Any>>()
        MissionBundle.apply(back, pilot, MissionBundle.Kind.RETURN) { name, values -> written[name] = values }
        assertEquals("progress", File(pilot, "mission-checkpoint-$hash.json").readText())
        assertEquals("with this mowing", File(pilot, "mowing-history.json").readText())
        assertEquals("edited meanwhile", File(pilot, "placed-outlines.json").readText())
        assertFalse(File(pilot, "mission-trail-$hash.bin").exists())
        assertEquals(mapOf("gain" to 0.12f), written["motion_calibration"])
        assertFalse("settings stay the pilot's", "smart_features" in written)
        assertThrows("a return bundle is not inputs", IllegalArgumentException::class.java) { MissionBundle.apply(back, folder()) { _, _ -> } }
    }

    @Test fun aLargeBundleGoesInPiecesThatFitAGatewayFrame() {
        val data = ByteArray(25_000) { (it * 7).toByte() }
        val pieces = MissionChunks.split(3, data)
        assertEquals(3, pieces.size)
        assertTrue(pieces.all { ("mission_return\n" + it).toByteArray().size <= 16_384 })
        val assembler = MissionChunks.Assembler()
        assertEquals(null, assembler.add(MissionChunks.split(2, ByteArray(30_000)).first()))
        assertEquals(null, assembler.add(pieces[0])); assertEquals(null, assembler.add(pieces[2]))
        assertArrayEquals(data, assembler.add(pieces[1]))
    }

    @Test fun aBundleNamingAnotherFileIsRefusedBeforeAnythingIsWritten() {
        val pilot = folder(); File(pilot, "obstacles.json").writeText("[]")
        val good = MissionBundle.collect(pilot, { emptyMap<String, Any>() }, 1)
        val json = String(GZIPInputStream(good.inputStream()).readBytes())
            .replace("\"obstacles.json\"", "\"../relay-latest.json\"")
        val bad = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(json.toByteArray()) } }.toByteArray()
        val gateway = folder(); File(gateway, "obstacles.json").writeText("kept")
        assertThrows(IllegalArgumentException::class.java) { MissionBundle.apply(bad, gateway) { _, _ -> } }
        assertEquals("kept", File(gateway, "obstacles.json").readText())
    }

    /** 2026-12-26 to 2027-01-01: every handover put the pilot's old exit line back on the gateway. */
    @Test fun theDockExitLearntByTheGatewayComesBackAndSurvivesTheNextHandover() {
        val pilot = mutableMapOf<String, Map<String, Any>>("dock_exit" to mapOf("dock-exit" to "old"))
        val gateway = mutableMapOf<String, Map<String, Any>>()
        fun handOver() = MissionBundle.apply(MissionBundle.collect(folder(), { pilot[it].orEmpty() }, 1), folder()) { name, values -> gateway[name] = values }
        handOver()
        assertEquals(mapOf("dock-exit" to "old"), gateway["dock_exit"])
        gateway["dock_exit"] = mapOf("dock-exit" to "learnt")
        MissionBundle.apply(MissionBundle.collect(folder(), { gateway[it].orEmpty() }, 2, MissionBundle.Kind.RETURN), folder(), MissionBundle.Kind.RETURN) { name, values -> pilot[name] = values }
        handOver()
        assertEquals(mapOf("dock-exit" to "learnt"), gateway["dock_exit"])
    }
}
