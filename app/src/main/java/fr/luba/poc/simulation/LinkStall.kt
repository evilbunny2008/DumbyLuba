package fr.luba.poc.simulation

import fr.luba.poc.map.Point

/**
 * Gateway tracking stopped by a congested Bluetooth link to the robot, not by a lost one: write queue saturated or a
 * write left unconfirmed for a moment ([fr.luba.poc.gateway.GatewayRobot.linkProblem]). The gateway has stopped the
 * robot and the link is still open, so the mission resumes by itself from the robot's real position once the link has
 * settled. Until 2026-11-30 these ended the mowing ("BLE interrupted: write queue saturated (6 frames pending)", three
 * times in one morning with the gateway phone on weak Bluetooth). A closed link or a write refused by the robot still
 * stops the mission.
 */
object LinkStall {
    /** Resumes for a congested link in a row without progress ([RecoveryStreak]); beyond that the link is deemed too unstable. */
    const val MAX_RESUMES = 8
    /** Pause before the resume, for the gateway's write queue to drain. */
    const val SETTLE_MS = 5_000L

    private val MARKERS = listOf(
        "write queue saturated", "file d'écriture saturée",
        "write unconfirmed by the robot", "écriture sans confirmation du robot",
    )

    /** Stop reason sent by the gateway (either language, phone or ESP32) that is a congested link. */
    fun transient(reason: String?): Boolean = reason != null && MARKERS.any { reason.contains(it, ignoreCase = true) }
}

/**
 * Resumes in a row without the robot getting [PROGRESS_M] away from the previous stop, at most [max]. 2027-01-01: counted
 * over the whole mowing, stops minutes and many passes apart used up the 8 of a congested link, each one having resumed.
 */
class RecoveryStreak(private val max: Int) {
    var count = 0
        private set
    private var last: Point? = null

    /** One more stop, at [here] (null: unknown, counted as no progress). False once over the limit. */
    fun next(here: Point?): Boolean {
        val before = last
        count = if (here != null && before != null && here.distance(before) >= PROGRESS_M) 1 else count + 1
        if (here != null) last = here
        return count <= max
    }

    companion object { const val PROGRESS_M = 2.0 }
}
