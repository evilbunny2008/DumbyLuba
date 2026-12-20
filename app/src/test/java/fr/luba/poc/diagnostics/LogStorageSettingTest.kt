package fr.luba.poc.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class LogStorageSettingTest {
    private val mb = 1024L * 1024
    private val runs = (1..8).map { File("run$it") to 100 * mb }

    @Test fun standardKeepsFive() = assertEquals(runs.drop(5).map { it.first }, LogStorageSetting.prunable(runs, null, 5))

    @Test fun budgetKeepsWhatFits() = assertEquals(runs.drop(7).map { it.first }, LogStorageSetting.prunable(runs, 700 * mb, 5))

    @Test fun neverFewerThanFive() = assertEquals(runs.drop(5).map { it.first }, LogStorageSetting.prunable(runs, 50 * mb, 5))

    @Test fun lowFreeSpaceFallsBackToStandard() {
        val limits = LogStorageSetting.limits(10240, null)
        assertNull(limits.mirroredRunsBytes)
        assertEquals(256 * mb, limits.otherRunsBytes)
    }
}
