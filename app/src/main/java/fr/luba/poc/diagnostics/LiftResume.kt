package fr.luba.poc.diagnostics

import fr.luba.poc.i18n.tr
import fr.luba.poc.map.Point

/**
 * Lifts that should not, or no longer, stop a mowing.
 *
 * Stale lifts: the robot publishes its error history with its own date (Unix seconds). On 2026-11-29 (Yuka Mini 600,
 * Area A) four tilts (-1004) arrived right after a resume, robot still, dated 2 to 25 s earlier: they happened
 * while the robot was stopped (unlocked by hand on its buttons) and each one stopped the fresh resume. A lift dated
 * before the tracking started, with the robot not reporting itself lifted now, is logged and ignored.
 *
 * Resume after a brief lift (opt-in, [fr.luba.poc.simulation.SmartFeatureFlags.liftResume]): the same day the lift
 * sensor (-2801) tripped during pivots on uneven ground, again and again at the same two places, and the mowing waited
 * for a manual resume each time. Once the robot is level and still for [SETTLE_MS], the mowing resumes on its own, at
 * most [MAX_PER_MISSION] times per mowing, skipping the place like a blockage
 * ([fr.luba.poc.simulation.SmartResume.deferBlocked]): the lifted segment is deferred to the end of the mowing, and
 * given up if lifted again during that retry. Lifted again at the same place before getting away from it (outside
 * that retry): left to the user.
 */
object LiftResume {
    /** Robot self-check "lifted" ([fr.luba.poc.protocol.SelfCheck]). */
    const val LIFTED_SELF_CHECK = 14L
    /** Robot and phone clocks: a lift dated up to this much before the start still counts. */
    const val CLOCK_TOLERANCE_S = 1L
    /**
     * Robot level (not lifted), no new lift and not moved for this long before resuming. 0 since 2026-11-30 (was 10 s,
     * so about 20 s after a lift, read as no resume at all): resumed as soon as the robot is level and two readings
     * [POLL_MS] apart agree within [STILL_M].
     */
    const val SETTLE_MS = 0L
    /** Robot state checked this often while waiting to resume. */
    const val POLL_MS = 250L
    /**
     * Level, unprotected and still this long before a map sync resumes after a lift: the robot publishes its lift
     * protection up to a second after the lift error (2026-12-17 17:45).
     */
    const val SYNC_SETTLE_MS = 3_000L
    /** Movement still allowed while settled (RTK noise of a robot at rest). */
    const val STILL_M = 0.05
    /**
     * Automatic resume abandoned if the robot has not settled after this long. 30 min since 2026-12-01 (was 2 min): a
     * robot that locks itself waits for someone to walk out and unlock it on its buttons, like the Mammotion app, which
     * then carries on by itself; 2 minutes ran out before that.
     */
    const val WINDOW_MS = 30 * 60_000L
    /**
     * A mowing stopped for another reason (blades, tracking…) and the robot reporting itself lifted or locked within
     * this long: handled as a lift (2026-12-01 12:36: "Blade rotation interrupted", then self-check 14 a second later).
     */
    const val LOCKED_AFTER_STOP_MS = 15_000L
    /**
     * Still reporting itself lifted this long after the stop: the robot has locked itself (it waits for its buttons),
     * not a brief lift. The mowing report and the notifications are held back until then (2026-12-01).
     */
    const val LOCKED_MS = 5_000L
    const val MAX_PER_MISSION = 5
    /** A new lift closer than this to an automatically resumed one: the same place. */
    const val SAME_SPOT_M = 1.5
    /**
     * Mowed this far along the route since a resume: the robot has got away from that place, and a later lift near it
     * (the next pass, 2026-12-01 13:32: 1.3 m from a spot resumed six minutes earlier) is a new one, resumed again.
     */
    const val AWAY_M = 3.0

    /** Spot of an automatic resume, with the route meters mowed at that resume ([MissionCheckpoint.doneMeters]). */
    data class Spot(val at: Point, val doneMeters: Double)

    /** Spots the robot has not yet got away from: less than [AWAY_M] mowed since their resume. */
    fun near(spots: List<Spot>, doneMeters: Double?): List<Point> =
        spots.filter { doneMeters == null || doneMeters - it.doneMeters < AWAY_M }.map { it.at }

    /** Robot-dated lift ([timestamp], Unix s) earlier than the start of the tracking [sinceMs] (Unix ms). */
    fun predates(timestamp: Long?, sinceMs: Long): Boolean {
        if (timestamp == null || timestamp < 1_000_000_000L || sinceMs <= 0L) return false // robot clock, not a date
        return timestamp < sinceMs / 1000 - CLOCK_TOLERANCE_S
    }

    /** Lift error to ignore: dated before the tracking started while the robot does not report itself lifted now. */
    fun stale(timestamp: Long?, sinceMs: Long, selfCheck: Long?): Boolean =
        selfCheck != LIFTED_SELF_CHECK && predates(timestamp, sinceMs)

    sealed interface Decision {
        data object Resume : Decision
        data class Refuse(val reason: String) : Decision
    }

    /**
     * May a lift at [at] be resumed automatically, given the spots already resumed in this mowing ([resumed])? [retry]:
     * the robot was retrying a segment deferred after a lift or blockage at that place (it will be given up). [near]:
     * the resumed spots the robot has not got away from yet ([near]).
     */
    fun decide(resumed: List<Point>, at: Point?, retry: Boolean = false, near: List<Point> = resumed): Decision = when {
        resumed.size >= MAX_PER_MISSION -> Decision.Refuse(tr("$MAX_PER_MISSION automatic resumes already in this mowing", "déjà $MAX_PER_MISSION reprises automatiques dans cette tonte"))
        at == null -> Decision.Refuse(tr("robot position unknown", "position du robot inconnue"))
        !retry && near.any { it.distance(at) < SAME_SPOT_M } -> Decision.Refuse(tr("lifted again at the same place before getting away from it", "soulevé de nouveau au même endroit avant de s'en éloigner"))
        else -> Decision.Resume
    }

    /** Robot level: not reporting itself lifted. */
    fun level(selfCheck: Long?): Boolean = selfCheck != null && selfCheck != LIFTED_SELF_CHECK
}

/**
 * Robot errors that do not stop a joystick drive (2026-12-11, user: a manual drive stopped at once with a "stale" error):
 * the error list read as the drive starts held the -1100 "out of a task area" of a return to base refused 14 s earlier.
 * Bumper contacts always stop it; lifts have their own rule ([LiftResume.stale]).
 */
object ManualDriveErrors {
    /** Out of a task area or in a no-go zone: driving back onto the map by hand is the way out. */
    const val OFF_MAP = 1100

    /** Why [code] does not stop the joystick drive started at [startedAtMs] (Unix ms), or null when it does. */
    fun ignored(code: Int, timestamp: Long?, startedAtMs: Long, contact: Boolean): String? = when {
        contact -> null
        LiftResume.predates(timestamp, startedAtMs) -> tr("dated before the drive started", "antérieure au début du pilotage")
        kotlin.math.abs(code) == OFF_MAP -> tr("off the map: driving back onto it by hand", "hors de la carte : le retour sur la carte se fait à la main")
        else -> null
    }
}
