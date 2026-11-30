package fr.luba.poc.gateway

import fr.luba.poc.ble.MotionSetpoints

/**
 * What the gateway wrote to the robot in the first [WINDOW_MS] of an autonomous tracking, with the robot states seen, for
 * the gateway log. 2026-11-30: -2804 "robot control is delayed due to poor Bluetooth connection" raised 2 to 3 s after
 * the start of trackings (blades ON or OFF, link at -24 dBm), and nothing on either phone said what the robot had
 * received in between.
 */
class StartTrace(private val start: Long, queuedAtStart: Int) {
    private val lines = StringBuilder("q0=$queuedAtStart")
    private var count = 0
    private var lastWriteAt = start
    private var maxGapMs = 0L
    private var slowestWriteMs = 0
    private var lastState: Int? = null

    fun expired(now: Long) = now - start > WINDOW_MS

    fun write(now: Long, label: String, setpoint: MotionSetpoints.Setpoint?, writeMs: Int, code: Int, queued: Int) {
        if (count >= MAX_ENTRIES) return
        count++
        maxGapMs = maxOf(maxGapMs, now - lastWriteAt); lastWriteAt = now
        slowestWriteMs = maxOf(slowestWriteMs, writeMs)
        lines.append(" | +").append(now - start).append(' ').append(label)
        setpoint?.let { lines.append('(').append(it.linear).append(',').append(it.angular).append(')') }
        lines.append(" w").append(writeMs)
        if (code != 0) lines.append(" c").append(code)
        if (queued > 0) lines.append(" q").append(queued)
    }

    fun state(now: Long, robotState: Int?) {
        if (robotState == null || robotState == lastState) return
        lastState = robotState
        note(now, "S$robotState")
    }

    fun note(now: Long, text: String) { lines.append(" | +").append(now - start).append(' ').append(text) }

    fun entry(why: String): Pair<String, Map<String, Any?>> =
        "Start of tracking ($why): $lines" to mapOf("writes" to count, "maxGapMs" to maxGapMs, "slowestWriteMs" to slowestWriteMs)

    companion object {
        const val EVENT = "gateway_start_trace"
        const val WINDOW_MS = 6000L
        const val MAX_ENTRIES = 120
    }
}
