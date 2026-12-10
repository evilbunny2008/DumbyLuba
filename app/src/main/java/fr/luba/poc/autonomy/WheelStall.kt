package fr.luba.poc.autonomy

import fr.luba.poc.i18n.tr
import kotlin.math.abs

/**
 * Wheel motor stalled, overloaded or over current (robot error codes): the robot is pushing against something.
 *
 * 2026-12-10, an area edged with retaining blocks: during a turn next to the blocks the robot stopped moving and 3 s later
 * raised -395 (right wheel hub motor phase overcurrent). The app stopped and interrupted the mowing without backing off;
 * the resume pushed from the same spot and raised -395 again after 10 s without moving; driven 25 cm back with the
 * joystick, the next resume went on. During gateway tracking such a stall is now recovered like a turn refused by the
 * robot ([TurnStart]): straight back-off checked against the map, then a gentle restart, and a second stall at the same
 * spot stops the mowing as stuck. Hardware faults of the wheel motors (Hall sensor, phase loss, voltage, temperature,
 * communication) are not stalls and still stop at once.
 */
object WheelStall {
    /** Stalled, overloaded and overcurrent codes of the wheel hub motors (Mammotion table). */
    private val CODES = setOf(
        113, 114, 123, 124, 133, 134, 143, 144,  // front / rear hub motors: overloaded or overcurrent, stalled
        350, 351, 357, 362, 363,                 // left hub motor: stalled, overloaded, drive or phase overcurrent
        382, 383, 389, 394, 395,                 // right hub motor: the same
    )

    fun stall(code: Int): Boolean = abs(code) in CODES

    /** Reason handed to the turn recovery: [TurnStart.refused] reads it as a blocked turn. */
    fun reason(summary: String): String = tr("Turn blocked: wheel stalled ($summary)", "Rotation bloquée : roue bloquée ($summary)")

    /** Time the gateway tracking has to take the stall over before the app stops the route as before. */
    const val TAKEOVER_MS = 3_000L
}
