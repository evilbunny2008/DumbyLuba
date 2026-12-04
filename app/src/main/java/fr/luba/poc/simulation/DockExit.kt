package fr.luba.poc.simulation

import fr.luba.poc.i18n.tr
import fr.luba.poc.map.Point
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Station exit in a slow straight line, without pivot: from the base to the link point in front of it.
 *
 * Shared by the pilot (direct Bluetooth) and the gateway on the robot (autonomous tracking), so that the exit no
 * longer depends on Wi-Fi. The lateral corridor (10 cm, [TrackingTolerance]) is checked once the robot is clear of the
 * dock ([GRACE_M]); while it rolls off the ramp only a gross deviation stops it. The published heading is only
 * checked while at rest on the base (it defines the axis): the LUBA 2 realigns its heading by itself after a few tens
 * of centimetres (jumps of 77–90° measured, ROBOT_ROUTE_BLE.md), which stopped the exit at about 20 cm. While moving,
 * the direction actually travelled is checked (beyond [TRACK_M]).
 */
class DockExit(private val base: Point, private val approach: Point,
               /**
                * Heading the robot publishes at rest on the dock when the axis was learned from its real exits
                * ([DockExitMemory]): the start check compares with it, since that published heading is not the line the
                * robot really leaves on. Null: the axis.
                */
               private val restHeading: Double? = null) {
    private val length = base.distance(approach)
    private val ux = (approach.x - base.x) / length
    private val uy = (approach.y - base.y) / length
    /** Base → link point direction (map heading convention: 0° = +x). */
    val axis = Math.toDegrees(atan2(uy, ux))
    private var start: Point? = null
    /** Position where the robot left [GRACE_M] behind: the corridor and the travelled direction are measured from here. */
    private var clear: Point? = null
    /** Direction actually travelled over the first metre (start → [clear]): the corridor follows it from there on. */
    private var lineX = ux; private var lineY = uy
    /** First gap between the published heading and the axis observed while moving (robot realignment), null otherwise. */
    var headingJump: Double? = null; private set
    /** The published heading was checked against the axis on the first step, at rest on the dock. */
    private var restChecked = false
    /** Positions since the start: the direction travelled must stay the one taken off the dock ([DEFLECTED_DEG]). */
    private val trail = ArrayList<Point>()
    /** Largest bend of the line travelled (degrees, + left), against the line once settled off the ramp. */
    var bend: Double = 0.0; private set
    /** Direction travelled over the [TRACK_M] that end [TRACK_M] further on, once settled off the ramp (a loose dock slides it sideways). */
    private var firstTrack: Double? = null

    init { require(length > 0.2) { tr("Link point too close to the base", "Point de liaison trop proche de la base") } }

    /** [linear] (angular always zero), heading used for the envelope check, [done] at the link point. */
    data class Step(val linear: Int, val heading: Double, val done: Boolean)

    fun step(position: Point, reportedHeading: Double): Step {
        val origin = start ?: position.also { start = it }
        val along = (position.x - base.x) * ux + (position.y - base.y) * uy
        val rolling = along < GRACE_M
        val moved = position.distance(origin)
        if (!rolling && clear == null && moved < TRACK_M) clear = position   // no travelled line to measure: the axis
        if (!rolling && clear == null) {
            // Line actually taken off the dock: within TRACK_HEADING_DEG of the axis, then followed. The heading published
            // on the dock can be off by several degrees (Yuka mini, 2026-12-01: 173.5° on the dock, 182° travelled).
            val track = Math.toDegrees(atan2(position.y - origin.y, position.x - origin.x))
            check(abs(RouteRecharge.headingError(axis, track)) <= TRACK_HEADING_DEG) {
                tr("Station exit deviated: direction traveled %.0f°, axis %.0f°", "Sortie de station déviée : direction parcourue %.0f°, axe %.0f°").format(track, axis) }
            clear = position
            lineX = Math.cos(Math.toRadians(track)); lineY = Math.sin(Math.toRadians(track))
        }
        val trackFrom = clear
        val lateral = if (trackFrom == null) abs((position.x - base.x) * uy - (position.y - base.y) * ux)
            else abs((position.x - trackFrom.x) * lineY - (position.y - trackFrom.y) * lineX)
        // Rolling off the ramp: a loose dock swings the robot or its position settles, only a gross deviation stops it.
        val limit = if (rolling) GRACE_LATERAL_M else TrackingTolerance.dockExitLateralM
        check(lateral <= limit) { tr("Deviation from the exit corridor >%.0f cm (%.0f cm)", "Écart au couloir de sortie >%.0f cm (%.0f cm)").format(limit * 100, lateral * 100) }
        if (along >= length - 0.05) return Step(0, axis, true)
        val heading = when {
            moved < START_M -> {
                // Heading published on the dock when its exit line was learned, or the learned line itself: 2026-12-02
                // 19:26, the dock pinned down, the robot published 154° on it (axis 156°) against 174° kept from before.
                val expected = listOfNotNull(restHeading, axis).minBy { abs(RouteRecharge.headingError(it, reportedHeading)) }
                val error = RouteRecharge.headingError(expected, reportedHeading)
                if (!restChecked) {
                    check(abs(error) <= START_HEADING_DEG) {
                        tr("Robot not aligned with the exit axis (heading %.0f°, axis %.0f°): straight-line exit refused",
                            "Robot non aligné sur l'axe de sortie (cap %.0f°, axe %.0f°) : sortie en ligne droite refusée").format(reportedHeading, expected) }
                    restChecked = true
                    reportedHeading
                } else if (abs(error) > START_HEADING_DEG) {
                    // Checked at rest on the first step. A later jump before the robot has moved is the robot leaving its
                    // stored dock pose for its live estimate (2026-12-02 12:08: 173.5° on the dock for minutes, 151° as the
                    // exit started, position unchanged): not a misalignment. The corridor and the travelled line still
                    // stop a crooked exit.
                    if (headingJump == null) headingJump = error
                    expected
                } else reportedHeading
            }
            trackFrom != null && position.distance(trackFrom) >= TRACK_M -> {
                val track = Math.toDegrees(atan2(position.y - trackFrom.y, position.x - trackFrom.x))
                check(abs(RouteRecharge.headingError(axis, track)) <= TRACK_HEADING_DEG) {
                    tr("Station exit deviated: direction traveled %.0f°, axis %.0f°",
                        "Sortie de station déviée : direction parcourue %.0f°, axe %.0f°").format(track, axis) }
                track
            }
            else -> axis
        }
        trail.add(position)
        if (firstTrack == null && moved >= 2 * TRACK_M) trail.lastOrNull { it.distance(position) >= TRACK_M }?.let { firstTrack = direction(it, position) }
        firstTrack?.let { reference ->
            // No rotation is ever commanded during the exit: the bend of the line travelled is logged (on positions, not
            // the published heading: the LUBA 2 recalibrates it by 77–90° while rolling). Not a stop: on its own the Yuka
            // mini bent 23–29° on this dock (2026-12-02 12:54), as much as when it was pushed round by the awning pole
            // (26–32°, 12:41). Obstacles near the dock are kept off its exit by the obstacle and envelope checks.
            trail.dropLast(1).lastOrNull { it.distance(position) >= TRACK_M }?.let { back ->
                val turned = -RouteRecharge.headingError(reference, direction(back, position))
                if (abs(turned) > abs(bend)) bend = turned
            }
        }
        if (moved >= START_M && headingJump == null && abs(RouteRecharge.headingError(restHeading ?: axis, reportedHeading)) > START_HEADING_DEG)
            headingJump = RouteRecharge.headingError(restHeading ?: axis, reportedHeading)
        return Step(RouteRecharge.EXIT_LINEAR, heading, false)
    }

    companion object {
        /** Distance from the starting pose beyond which the robot has started leaving the station. */
        const val STARTED_M = 0.03
        /**
         * Time allowed for the robot to start moving off its station: on 2026-12-04 at 10:48:29 the Yuka mini, its camera
         * starting, ignored the exit commands for 3 s; usually it moves within 2 s. Once moving, the 3 s blockage rule applies.
         */
        const val FIRST_MOTION_MS = 6000L

        /**
         * Reason of an envelope refusal during the exit, with the pose: [overlapping] when the chassis already
         * overlapped the free surface on its station and leaving straight ahead does not clear it.
         */
        fun envelopeRefusal(position: Point, base: Point, overlapping: Boolean): String {
            val where = "(%.2f m, %.2f m ; %.0f cm)".format(position.x, position.y, position.distance(base) * 100)
            return if (overlapping) tr("Station exit outside the safe envelope: the chassis on the base overlaps a no-go zone, an obstacle or the map edge, and leaving straight ahead does not clear it $where",
                "Sortie de station hors enveloppe sûre : le châssis sur la base chevauche une zone interdite, un obstacle ou le bord de la carte, et la sortie tout droit ne l'en dégage pas $where")
            else tr("Station exit outside the safe envelope: the next step leaves the free surface $where",
                "Sortie de station hors enveloppe sûre : le pas suivant quitte la surface libre $where")
        }
        private fun direction(from: Point, to: Point) = Math.toDegrees(atan2(to.y - from.y, to.x - from.x))

        const val LATERAL_M = 0.10
        /** Up to here the robot is still at rest on the base: its published heading must be the axis one. */
        const val START_M = 0.05
        const val START_HEADING_DEG = 10.0
        /** Distance travelled from which the measured direction (RTK noise ≈ 1–2 cm) is reliable. */
        const val TRACK_M = 0.25
        /**
         * Line taken off the dock against the axis. 15° until 2026-12-01: the Yuka mini left a loose dock at 182°, 190°
         * then 195° while publishing 173.5° on it; the axis is now learned from the real exits ([DockExitMemory]) and a
         * dock still shifting between dockings is allowed 25° around it.
         */
        const val TRACK_HEADING_DEG = 25.0
        /**
         * Distance along the exit axis over which the robot is rolling off the dock: the corridor is then only
         * [GRACE_LATERAL_M] and the travelled direction is not checked (measured from here on). 2026-12-01 12:23: dock
         * not yet fixed to the pavers, the robot (Yuka mini) moved 20 cm sideways over its first 28 cm while still
         * facing the axis, and was stopped. The chassis envelope (obstacles, no-go zones, map edge) stays checked.
         */
        const val GRACE_M = 1.0
        const val GRACE_LATERAL_M = 0.5
    }
}
