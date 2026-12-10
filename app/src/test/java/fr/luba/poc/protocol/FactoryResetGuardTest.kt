package fr.luba.poc.protocol

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `MctlSys.todev_reset_system` is a factory reset (PyMammotion `reset_system`). Sent from 1.39.5 as a "restart", on
 * 2026-12-08 it erased the robot's saved Wi-Fi networks and left its map unreadable; withdrawn in 1.41.1 and its
 * builder removed in 1.43.24. No source may build it again.
 */
class FactoryResetGuardTest {
    @Test fun noSourceBuildsTheFactoryReset() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val sources = root.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java") }.toList()
        assertTrue("sources found", sources.size > 100)
        val offenders = sources.filter { f -> f.readLines().any { "TodevResetSystem" in it.replace("todev_reset_system", "") } }
            .map { it.relativeTo(root).path }
        assertEquals(emptyList<String>(), offenders)
    }

    @Test fun noCommandBuildsAnEmbeddedSystemResetFrame() {
        assertTrue(Commands::class.java.declaredMethods.none { it.name.contains("restart", ignoreCase = true) || it.name.contains("resetSystem", ignoreCase = true) })
    }
}
