package fr.luba.poc.simulation

import fr.luba.poc.map.Geometry
import fr.luba.poc.map.Point

/**
 * Dock exit driven with the joystick, teaching the exit line ([DockExitMemory]) like the app's own exits.
 *
 * 2026-12-02: the dock, loose until then, was pinned down and the robot driven straight off it by hand; the learned line
 * kept the mean of the exits made on the loose dock, as only the app's exits ([fr.luba.poc.ble.DockExitRunner]) taught it.
 * A straight manual exit is where the person wants the robot to leave: it replaces the exits kept before.
 *
 * Fed with every position: the robot charging within [BaseDeparture.CHARGING_BASE_M] of the base sets the start; once it
 * is [DockExitMemory.TRACK_M] away, the exit is returned if the joystick drove it and its positions kept within
 * [STRAIGHT_M] of the line from the dock (no turn on the way out).
 */
class ManualDockExit {
    data class Exit(val start: Point, val published: Double, val track: Double)

    private var start: Point? = null
    private var published = 0.0
    private var manual = false
    private val trail = mutableListOf<Point>()

    fun observe(at: Point, heading: Double?, charging: Boolean, manualActive: Boolean, base: Point?): Exit? {
        if (charging && base != null && heading != null && heading.isFinite() && at.distance(base) <= BaseDeparture.CHARGING_BASE_M) {
            start = at; published = heading; manual = false; trail.clear(); return null
        }
        val from = start ?: return null
        if (manualActive) manual = true
        trail += at
        if (trail.size > MAX_POSITIONS) { start = null; return null }
        if (at.distance(from) < DockExitMemory.TRACK_M) return null
        start = null
        if (!manual || at.distance(from) > MAX_STEP_M) return null
        if (trail.any { Geometry.distance(it, from, at) > STRAIGHT_M }) return null
        val track = DockExitMemory.track(from, published, trail) ?: return null
        return Exit(from, published, track)
    }

    companion object {
        /** Widest a position may stray from the straight line off the dock. */
        const val STRAIGHT_M = 0.08
        /** First position beyond [DockExitMemory.TRACK_M] further than this (fast drive, 1 Hz positions): too coarse. */
        const val MAX_STEP_M = 1.5
        /** Positions (1 Hz) after which a robot still near the dock is no longer leaving it. */
        const val MAX_POSITIONS = 120
    }
}
