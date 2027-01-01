package fr.luba.poc.ble

/**
 * Progress of a straight back-off ([SafetyTestRunner.reverseStraight]), heading corrections included. 2027-01-01: on a
 * slope with a loose surface the robot crept 15 cm back, slipped down again while it straightened up, and so on until the
 * user paused it; always moving a little, it never stood still for the 3 s that count as blocked. [stuck] when it gets no
 * further than before for [STUCK_MS]: the caller goes forward instead ([BackOffBlocked]).
 */
internal class BackOffProgress(private val beganMs: Long) {
    var furthest = 0.0
        private set
    /** Last time the robot got further. */
    var at = beganMs
        private set

    fun update(along: Double, now: Long) { if (along > furthest + BACK_OFF_PROGRESS_M) { furthest = along; at = now } }
    fun stuck(now: Long): Boolean = now - at >= STUCK_MS

    companion object { const val STUCK_MS = 5_000L }
}
