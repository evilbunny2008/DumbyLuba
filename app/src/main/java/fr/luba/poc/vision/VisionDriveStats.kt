package fr.luba.poc.vision

import java.util.Locale

/**
 * What the gateway's camera watch saw during one drive, for its log. 2026-12-09: the mower drove into a pot on a route
 * and nothing said whether the watch was armed, whether frames came in, or whether the pot was seen and judged too
 * weak. [summary] answers the three: frames analysed, delay to the first one, and the best score of each kind the
 * watch can stop for (below [ObstacleRules.MIN_SCORE] too), over the drive or the last window.
 */
class VisionDriveStats {
    private var armedAt = 0L
    private var firstFrameAt: Long? = null
    private var frames = 0
    private var windowFrames = 0
    private var windowStart = 0L
    private val best = HashMap<String, Float>()
    private val windowBest = HashMap<String, Float>()
    private var stops = 0

    fun arm(now: Long) {
        armedAt = now; firstFrameAt = null; frames = 0; stops = 0; best.clear()
        windowFrames = 0; windowStart = now; windowBest.clear()
    }

    fun frame(detections: List<Detection>, now: Long) {
        if (firstFrameAt == null) firstFrameAt = now
        frames++; windowFrames++
        for (d in detections) {
            if (d.label !in ObstacleRules.LABELS) continue
            if (d.score > (best[d.label] ?: 0f)) best[d.label] = d.score
            if (d.score > (windowBest[d.label] ?: 0f)) windowBest[d.label] = d.score
        }
    }

    fun stopped() { stops++ }

    /** A window of [windowMs] has elapsed since the last one was read. */
    fun windowDue(now: Long, windowMs: Long = WINDOW_MS): Boolean = now - windowStart >= windowMs

    /** Fields of the window since the last call, then a new window starts. */
    fun window(now: Long): Map<String, Any?> {
        val fields = mapOf("seconds" to (now - windowStart) / 1000, "frames" to windowFrames, "best" to text(windowBest))
        windowFrames = 0; windowStart = now; windowBest.clear()
        return fields
    }

    /** Fields of the whole drive. */
    fun summary(now: Long): Map<String, Any?> = mapOf(
        "seconds" to (now - armedAt) / 1000,
        "frames" to frames,
        "firstFrameAfterMs" to firstFrameAt?.let { it - armedAt },
        "stops" to stops,
        "best" to text(best),
    )

    private fun text(scores: Map<String, Float>): String = scores.entries.sortedByDescending { it.value }.take(TOP)
        .joinToString(", ") { "${it.key} ${"%.2f".format(Locale.ROOT, it.value)}" }

    companion object {
        const val WINDOW_MS = 20_000L
        const val TOP = 6
    }
}
