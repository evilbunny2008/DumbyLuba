package fr.luba.poc.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RecordingDurationTest {
    @Test
    fun shortOutlineKeepsTheUsualLimit() {
        assertEquals(NavConfig.MAX_DURATION_MS, NavConfig.recordingDurationMs(10.0))
    }

    @Test
    fun outlineThatHitTheLimitGetsRoomToFinish() {
        // 2026-12-09: 51 m outline averaged 0.084 m/s (607 s needed), stopped at 600 s.
        val limit = NavConfig.recordingDurationMs(51.3)
        assertEquals(1_282_500L, limit)
        assert(limit > 51.3 / 0.084 * 1000)
    }

    @Test
    fun veryLongOutlineIsCapped() {
        assertEquals(NavConfig.MAX_RECORDING_DURATION_MS, NavConfig.recordingDurationMs(1000.0))
    }

    @Test
    fun onlyRecordingsMayExceedTenMinutes() {
        NavConfig(pointDestination = true, maxRadiusM = 200.0, drawState = 31, maxDurationMs = 1_282_500L)
        assertThrows(IllegalArgumentException::class.java) {
            NavConfig(pointDestination = true, maxRadiusM = 200.0, maxDurationMs = 1_282_500L)
        }
    }
}
