package fr.luba.poc.autonomy

import fr.luba.poc.i18n.tr

/**
 * Robot reports paused for a few seconds during a tracking run (on the gateway, or on the pilot for a blades-OFF drive
 * since 1.34.28): the robot is stopped and the reports are
 * waited for, instead of abandoning the drive at the first report older than 2 s.
 *
 * Yuka mini, 2026-12-04 in daylight: each time its front camera was started from cold (the pilot's live view or the
 * gateway's obstacle watch), within 1–3 s of a drive start, its Bluetooth reports stopped for 4.7–4.9 s (09:32, 10:05,
 * 10:48) and it ignored the station exit commands for 3 s (10:48:29). Every one of those drives was abandoned before the
 * robot had moved; started again a minute later with the stream already up, the same drive went through (09:33).
 *
 * A stall is ridden through at most [maxHolds] times per tracking, each for at most [maxHoldMs]: a link that keeps
 * stalling, or does not come back, still ends the drive with the usual stale-state reason.
 */
class ReportStall(private val maxHoldMs: Long = MAX_HOLD_MS, private val maxHolds: Int = MAX_HOLDS) {
    enum class Step {
        /** Reports fresh: tracking goes on. */
        RUN,
        /** Reports just went stale: stop the robot once, then wait. */
        STOP,
        /** Still stale, within the hold: keep waiting, robot stopped. */
        WAIT,
        /** Reports fresh again after a hold: tracking resumes from standstill. */
        RESUMED,
        /** Stale for longer than the hold, or once too often: the drive ends. */
        FAIL,
    }

    private var since = -1L
    private var holds = 0
    private var resumedAt = -1L

    /** Start of the hold in progress (-1 when none), for the events. */
    val holdingSince: Long get() = since
    val count: Int get() = holds

    fun step(now: Long, stale: Boolean): Step {
        if (!stale) {
            if (since < 0) return Step.RUN
            since = -1L
            resumedAt = now
            return Step.RESUMED
        }
        if (since < 0) {
            if (holds >= maxHolds) return Step.FAIL
            holds++
            since = now
            return Step.STOP
        }
        return if (now - since > maxHoldMs) Step.FAIL else Step.WAIT
    }

    /** The reports came back less than [AFTERMATH_MS] ago. */
    fun justBefore(now: Long): Boolean = resumedAt >= 0 && now - resumedAt in 0..AFTERMATH_MS

    /**
     * Stop text of blades found stopped at [now]. Just after a stall the robot cut them for want of commands, which a
     * resume settles ([fr.luba.poc.simulation.TransientResume]); otherwise something stopped them, and the user looks.
     */
    fun bladesStopped(now: Long): String = if (justBefore(now))
        tr("Blade rotation interrupted $AFTER_STALL", "Rotation des lames interrompue $AFTER_STALL_FR")
        else tr("Blade rotation interrupted", "Rotation des lames interrompue")

    companion object {
        /** 2027-01-01: reports back after 2 s, the blades reported stopped 1 s later. */
        const val AFTERMATH_MS = 5_000L
        const val AFTER_STALL = "just after the robot's reports paused"
        const val AFTER_STALL_FR = "juste après une interruption des rapports du robot"
        /** 2026-12-05 19:58, user: wait at least 10 s for a fresh position instead of failing at once. */
        const val MAX_HOLD_MS = 12_000L
        const val MAX_HOLDS = 3
        /** Event relayed to the pilot when a hold starts (fields edge, stateAgeMs, positionAgeMs, hold). */
        const val EVENT = "report_stall_hold"

        /** Reports older than 2 s: the limit of [fr.luba.poc.diagnostics.NavSafety] for the state and the position. */
        fun stale(stateAgeMs: Long, positionAgeMs: Long): Boolean = stateAgeMs !in 0..2000 || positionAgeMs !in 0..2000

        fun holdText() = tr("Robot reports paused: robot stopped, waiting up to ${MAX_HOLD_MS / 1000} s for them to come back",
            "Rapports du robot interrompus : robot arrêté, reprise attendue pendant ${MAX_HOLD_MS / 1000} s au plus")
        fun resumeText() = tr("Robot reports back: drive resumed", "Rapports du robot revenus : trajet repris")
    }
}
