package fr.luba.poc.simulation

import fr.luba.poc.autonomy.ReportStall

/**
 * Automatic resume of a mowing interrupted in the field by a passing fault, not by the robot or the ground: the gateway
 * camera's image lost for a few seconds, the link with the gateway closed then reopened, a write not confirmed in time,
 * a robot report late. 2026-12-06, Area A: about 30 interruptions in 50 min, two thirds of them such faults (9 lost
 * camera images, 3 closed links, 3 GATT timeouts, a stale report), each resumed by hand within seconds by tapping
 * "Resume". The mowing now waits for the link and a still robot, then resumes by itself from its saved progress, as
 * "Resume" does.
 *
 * 2026-12-10: also a trajectory exit that left the robot beyond its task area (self-check 25 a second after the stop):
 * the resume drives it back inside first, as "Resume" did by hand ([OUTSIDE_AREA]).
 *
 * An obstacle seen by the camera, a contact, a protection, a pause or a STOP by the user are not resumed. Resumes that
 * keep failing at the same place stop after [MAX_WITHOUT_PROGRESS]: the fault is then not passing.
 */
object TransientResume {
    /** Pause after the interruption before looking at the link: the gateway's stop and the reconnection go first. */
    const val SETTLE_MS = 5_000L
    /** Link ready for at least this delay after a reconnection (state and position reports back). */
    const val LINK_SETTLE_MS = 5_000L
    /** Robot without moving for this delay before driving it again (a stop that went unconfirmed has taken effect). */
    const val STILL_MS = 3_000L
    /** Movement still counted as standing (RTK noise). */
    const val STILL_M = 0.15
    /** Last robot report no older than this delay. */
    const val FRESH_REPORT_MS = 2_000L
    /** Time given to the link and the robot to come back before the resume is left to the user. */
    const val WINDOW_MS = 3 * 60_000L
    /** Start refusals tolerated within one wait (robot state late, link reopened a moment ago…). */
    const val MAX_ATTEMPTS = 3
    const val RETRY_MS = 8_000L
    /** Automatic resumes in a row with less than [PROGRESS_M] of mowing between them. */
    const val MAX_WITHOUT_PROGRESS = 5
    const val PROGRESS_M = 2.0

    /** Stop reason of a trajectory exit that left the robot beyond its task area (English, French). */
    const val OUTSIDE_AREA = "robot outside its task area after the exit"
    const val OUTSIDE_AREA_FR = "robot hors de sa zone de travail après la sortie"

    private val MARKERS = listOf(
        OUTSIDE_AREA, OUTSIDE_AREA_FR,
        // Gateway camera: stream gone while driving (pilot text and the gateway tracking's abort text).
        "Gateway camera: no image", "Caméra de la passerelle : aucune image",
        "No camera image for", "Aucune image caméra depuis",
        // Link with the gateway or the robot.
        "Link closed", "Liaison fermée", "Link lost", "Liaison perdue",
        "BLE interrupted", "BLE interrompu", "BLE link interrupted", "Liaison BLE interrompue",
        "gateway Wi-Fi", "Wi-Fi de la passerelle", "Gateway unreachable", "Passerelle injoignable",
        "GATT timeout", "timeout GATT",
        // A write refused on the gateway's own link (2026-12-28 13:03: "GATT write: 1" during a lost-camera pause ended the
        // gateway-run mowing for good; the link came back seconds later).
        "GATT write", "Écriture GATT",
        // Robot report late (2026-12-20: a 2.9 s gap in the positions stopped a mowing until resumed by hand).
        "Robot state stale", "État robot périmé",
        "Position missing or stale", "Position absente ou périmée",
        // No report at all for the watchdog's delay (2026-12-28 11:24: the gateway phone's radio stalled, Wi-Fi and
        // Bluetooth together; the link came back but the gateway-run mowing had ended).
        "valid telemetry timeout", "timeout télémétrie valide",
        // Blades cut by the robot for want of commands during such a gap (2027-01-01: the mowing stayed stopped). Blades
        // found stopped at any other time are not resumed.
        ReportStall.AFTER_STALL, ReportStall.AFTER_STALL_FR,
    )

    /**
     * Stops after leaving the trajectory (corridor, deviation, the robot's out-of-area protection). 2026-12-12: twice
     * in two minutes such a stop left the mower just over the edge of its area with the recovery refused ("Back-off
     * impossible", "Robot protection active"), and a critical notification each time, though Resume drove it back inside
     * and carried on at once. With the robot standing over the edge, sensors clear, they are resumed like [OUTSIDE_AREA].
     */
    private val EXIT_MARKERS = listOf(
        "Robot envelope outside the safe corridor", "Enveloppe robot hors du couloir sûr",
        "Route deviation", "Écart au trajet",
        "Robot protection active", "Protection robot active",
    )

    /** Interruption [reason] (either language) that followed a trajectory exit ([EXIT_MARKERS]). */
    fun exitStop(reason: String?): Boolean = reason != null && EXIT_MARKERS.any { reason.contains(it, ignoreCase = true) }

    /** Interruption [reason] (either language) that is a passing fault. */
    fun transient(reason: String?): Boolean = reason != null && MARKERS.any { reason.contains(it, ignoreCase = true) }

    /**
     * Automatic resumes in a row without progress after one more, given the mowing done at the previous automatic resume
     * ([lastDoneM], null: none yet) and now ([doneM]).
     */
    fun streak(previous: Int, lastDoneM: Double?, doneM: Double): Int =
        if (lastDoneM == null || doneM - lastDoneM >= PROGRESS_M) 1 else previous + 1

    /** Another automatic resume is allowed after [streak] in a row without progress. */
    fun allowed(streak: Int): Boolean = streak <= MAX_WITHOUT_PROGRESS
}
