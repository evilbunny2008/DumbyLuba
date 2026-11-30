package fr.luba.poc.autonomy

import fr.luba.poc.i18n.tr
import fr.luba.poc.map.Point
import kotlin.math.abs
import kotlin.math.sign

/**
 * Turns from standstill, and the robot refusing them (error -2804).
 *
 * The firmware labels -2804 "robot control is delayed due to poor Bluetooth connection", but the gateway's start traces
 * of 2026-11-30 (23:17:08, 23:17:48, 23:18:33, 23:32:17) show something else: every write confirmed in 35 to 64 ms, no
 * queue, and the error dated by the robot at the very instant of the first command, a full-speed spin on the spot
 * (`ROUTE_MOVE 0 0 -450`), always at the same place (x -3.11, y -3.42) right after a stop for an obstacle inside the robot
 * envelope; the heading moved 5° at most. 23 other starts with the same full-speed spin, elsewhere, went through. The
 * robot refuses to turn when it is pressed against something, and says Bluetooth.
 *
 * Hence: every range starts its rotation progressively ([limit]); after a refusal the pilot backs off and restarts with
 * a gentle turn ([LegSpec.gentleStart]); a second refusal at the same place stops the mission with a message saying the
 * robot looks stuck ([refusal]).
 */
object TurnStart {
    /** Firmware code of the refusal. */
    const val CODE = -2804
    /** Rotation set point at the first command of a range, then raised linearly to the full set point over [RAMP_MS]. */
    const val FIRST_ANGULAR = 150
    const val RAMP_MS = 800L
    /** Gentle start after a refusal: rotation capped at [GENTLE_ANGULAR] for [GENTLE_MS]. */
    const val GENTLE_ANGULAR = 200
    const val GENTLE_MS = 4_000L
    /** Back-off before the gentle restart. */
    const val BACK_OFF_M = 0.20
    /** A refusal closer than this to a previous one: the same place. */
    const val SAME_SPOT_M = 0.5
    /** Refusals recovered in one mission. */
    const val MAX_PER_MISSION = 4

    /** A spin on the spot that turned less than [STALL_DEGREES] in [STALL_MS] is blocked ([PivotStall]). */
    const val STALL_MS = 6_000L
    const val STALL_DEGREES = 10.0
    private val BLOCKED_MARKERS = listOf("Turn blocked", "Rotation bloquée")

    /** Stop reason (gateway or pilot, either language) that is a turn refused by the robot, or a spin that did not turn. */
    fun refused(reason: String?): Boolean = reason != null &&
        (reason.contains(CODE.toString()) || BLOCKED_MARKERS.any { reason.contains(it, ignoreCase = true) })

    /** Stop reason of a blocked spin on edge [edge] (numbered from 1). */
    fun blocked(edge: Int): String = tr("Turn blocked: heading unchanged for ${STALL_MS / 1000} s while spinning on the spot (edge $edge)",
        "Rotation bloquée : cap inchangé depuis ${STALL_MS / 1000} s en pivot sur place (arête $edge)")

    /**
     * Rotation set point [angular] [sinceStartMs] after the first motion command of a range: progressive over [RAMP_MS],
     * capped at [GENTLE_ANGULAR] for [GENTLE_MS] when [gentle]. Sign kept; never above the requested magnitude.
     */
    fun limit(angular: Int, sinceStartMs: Long, gentle: Boolean): Int {
        if (angular == 0 || sinceStartMs < 0) return angular
        val ramp = if (sinceStartMs >= RAMP_MS) Int.MAX_VALUE
            else FIRST_ANGULAR + ((maxOf(FIRST_ANGULAR, abs(angular)) - FIRST_ANGULAR) * sinceStartMs / RAMP_MS).toInt()
        val cap = if (gentle && sinceStartMs < GENTLE_MS) minOf(ramp, GENTLE_ANGULAR) else ramp
        return (sign(angular.toDouble()).toInt()) * minOf(abs(angular), cap)
    }

    /** Refusal of a recovery: null to back off and restart gently, otherwise the reason to stop the mission. */
    fun refusal(recovered: List<Point>, at: Point): String? = when {
        recovered.any { it.distance(at) < SAME_SPOT_M } -> stuck(at)
        recovered.size >= MAX_PER_MISSION -> tr("The robot refused to turn $MAX_PER_MISSION times in this mowing (error $CODE): check the wheels and the ground, then resume",
            "Le robot a refusé de tourner $MAX_PER_MISSION fois pendant cette tonte (erreur $CODE) : vérifier les roues et le sol, puis reprendre")
        else -> null
    }

    fun stuck(at: Point): String = tr(
        "The robot looks stuck at x %.1f, y %.1f: it refused to turn twice here, even gently after backing off (error $CODE, which the firmware reports as a poor Bluetooth connection; the link is fine). Check for something against it or under it, free it, then resume",
        "Le robot semble coincé en x %.1f, y %.1f : il a refusé de tourner deux fois ici, même doucement après un recul (erreur $CODE, que le firmware présente comme une mauvaise liaison Bluetooth ; la liaison est bonne). Vérifier ce qui le bloque, le dégager, puis reprendre",
    ).format(at.x, at.y)
}

/**
 * Spin on the spot that does not turn. 2026-11-30, 23:59:30: after the back-off, the gentle spin (200) was sent for
 * more than 40 s with the heading fixed at 168.4°, robot 1 m from the clothes line pole, no error from the robot. A pure
 * pivot never counted as "no progress", so the tracking went on forever, silently. Fed with every motion command and
 * the heading measured by the robot.
 */
class PivotStall(private val windowMs: Long = TurnStart.STALL_MS, private val minDegrees: Double = TurnStart.STALL_DEGREES) {
    private var since = -1L
    private var startHeading = 0.0

    /** True once a spin on the spot ([linear] 0, [angular] not 0) has turned less than [minDegrees] for [windowMs]. */
    fun update(now: Long, linear: Int, angular: Int, heading: Double?): Boolean {
        if (linear != 0 || angular == 0 || heading == null || !heading.isFinite()) { since = -1L; return false }
        if (since < 0 || turned(startHeading, heading) >= minDegrees) { since = now; startHeading = heading; return false }
        return now - since >= windowMs
    }

    private fun turned(a: Double, b: Double): Double = abs(((b - a) % 360 + 540) % 360 - 180)
}
