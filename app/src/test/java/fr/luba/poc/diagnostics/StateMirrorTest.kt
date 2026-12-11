package fr.luba.poc.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** 2026-12-11, user: an interface adb can reach for the app's private data. */
class StateMirrorTest {
    @Test fun mapStateIsCopiedOnceAndCredentialsNever() {
        val source = Files.createTempDirectory("src").toFile(); val target = Files.createTempDirectory("dst").toFile()
        source.resolve("placed-outlines.json").writeText("{\"zones\":[]}")
        source.resolve("relay-latest.json").writeText("secret")
        assertEquals(listOf("placed-outlines.json"), StateMirror.mirror(source, target))
        assertTrue(target.resolve("placed-outlines.json").readText().contains("zones"))
        assertFalse(target.resolve("relay-latest.json").exists())
        // Unchanged: not copied again.
        assertEquals(emptyList<String>(), StateMirror.mirror(source, target))
    }
}
