package fr.luba.poc.vision

import org.junit.Assert.assertEquals
import org.junit.Test

class VisionDriveStatsTest {
    private fun d(label: String, score: Float) = Detection(label, score, 0.3f, 0.5f, 0.6f, 0.9f)

    @Test fun keepsTheBestScoreOfEachStoppingKindOverTheDrive() {
        val stats = VisionDriveStats()
        stats.arm(1_000)
        stats.frame(listOf(d("potted plant", 0.31f), d("kite", 0.9f)), 3_500)
        stats.frame(listOf(d("potted plant", 0.22f), d("chair", 0.40f)), 4_000)
        stats.stopped()
        val summary = stats.summary(11_000)
        assertEquals(10L, summary["seconds"])
        assertEquals(2, summary["frames"])
        assertEquals(2_500L, summary["firstFrameAfterMs"])
        assertEquals(1, summary["stops"])
        // Kinds the watch never stops for are left out; weak scores are kept.
        assertEquals("chair 0.40, potted plant 0.31", summary["best"])
    }

    @Test fun noFrameAtAllShowsAsNone() {
        val stats = VisionDriveStats()
        stats.arm(0)
        val summary = stats.summary(30_000)
        assertEquals(0, summary["frames"])
        assertEquals(null, summary["firstFrameAfterMs"])
        assertEquals("", summary["best"])
    }

    @Test fun windowsRestartAfterEachRead() {
        val stats = VisionDriveStats()
        stats.arm(0)
        stats.frame(listOf(d("vase", 0.5f)), 1_000)
        assertEquals(false, stats.windowDue(10_000))
        assertEquals(true, stats.windowDue(20_000))
        assertEquals("vase 0.50", stats.window(20_000)["best"])
        stats.frame(emptyList(), 21_000)
        val next = stats.window(40_000)
        assertEquals(1, next["frames"]); assertEquals("", next["best"])
        // The drive keeps everything.
        assertEquals("vase 0.50", stats.summary(40_000)["best"])
    }
}
