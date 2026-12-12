package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExitMemoryTest {
    @Test fun aSecondExitAtTheSamePlaceOfTheSameMowingRepeats() {
        val memory = ExitMemory()
        assertFalse(memory.record(1L, Point(1.8, 20.0)))
        assertTrue(memory.repeated(1L, Point(2.4, 19.5)))
        assertTrue(memory.record(1L, Point(2.4, 19.5)))
        // Deferred: the retry of that stretch starts afresh.
        assertFalse(memory.repeated(1L, Point(2.4, 19.5)))
    }

    @Test fun exitsElsewhereOrOfAnotherMowingDoNotRepeat() {
        val memory = ExitMemory()
        memory.record(1L, Point(0.0, 0.0))
        assertFalse(memory.repeated(1L, Point(3.0, 0.0)))
        assertFalse(memory.repeated(2L, Point(0.0, 0.0)))
        assertFalse(memory.record(2L, Point(0.0, 0.0)))
        assertFalse(memory.repeated(1L, Point(0.0, 0.0)))
    }
}
