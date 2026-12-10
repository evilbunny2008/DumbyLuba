package fr.luba.poc.map

import fr.luba.poc.obstacles.ObstacleDisc
import fr.luba.poc.obstacles.RobotEnvelope
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Sweep pattern ([TurnStyle.SWEEP]): passes bent round a small obstacle instead of stopping at its turning reserve.
 *
 * 2026-12-10, a 6.6 × 5.6 m area with a 10 cm clothes line pole in the middle (Yuka mini): every pass stopped at the
 * pole's turning reserve, 0.8 m from it, so the area fell into 14 cells and was planned with 55 pivots, only 4 cells
 * taking rolling U-turns. Bent passes keep the area in one cell, so the racetrack order ([Racetrack]) applies to all of it.
 *
 * Bend of a pass whose line comes within [radiusM] of the obstacle centre: an arc of [TurnOptimizer.FOLLOW_RADIUS_M]
 * turning away, an arc of [radiusM] round the obstacle on the side the pass is on, and an arc back onto the pass line,
 * every arc tangent to the next one and sampled every [TurnOptimizer.ARC_STEP_DEGREES]. The robot centre stays at least
 * [radiusM] from the obstacle centre: the turning reserve plus [GAP_M], so no part of the chassis reaches the obstacle's
 * margin at any heading (only the side clear was not enough: the Yuka mini's 41 cm front overhang reached the margin on
 * the straight approach to the bend). That is more than the side reserve of the tracking guard
 * ([fr.luba.poc.obstacles.FollowObstacleGuard.passReachM]) and the margin of the mission navigation (half-width + 5 cm,
 * [fr.luba.poc.planning.RoutePlanning.mission]).
 */
object ObstacleBend {
    /** Largest physical radius + margin bent round; larger obstacles keep cutting the passes. */
    const val MAX_EXCLUSION_M = 0.35
    /** A pass that cannot be bent at this orientation: the orientation is skipped, not the whole plan. */
    class Refused(message: String) : IllegalArgumentException(message)

    /** Gap kept between the chassis and the obstacle's margin along the bend. */
    const val GAP_M = 0.02
    /** Straight pass kept before and after a bend, so that the U-turns at the pass ends are unchanged. */
    const val MIN_LEAD_M = 0.3

    /** Physical radius + margin of a planner disc (whose radius includes the turning envelope). */
    fun exclusionM(disc: ObstacleDisc, robot: RobotEnvelope): Double = disc.radiusM - robot.turnClearanceM

    fun eligible(disc: ObstacleDisc, robot: RobotEnvelope): Boolean = exclusionM(disc, robot).let { it > 0.0 && it <= MAX_EXCLUSION_M }

    /** Distance kept between the robot centre and the obstacle centre along a bend. */
    fun radiusM(disc: ObstacleDisc, robot: RobotEnvelope): Double =
        max(exclusionM(disc, robot) + robot.turnClearanceM + GAP_M, TurnOptimizer.FOLLOW_RADIUS_M)

    /**
     * Pass [a] → [b] bent round each of [discs] its line comes within [radiusM] of; `listOf(a, b)` when none. Null when a
     * bend does not fit: too close to a pass end ([MIN_LEAD_M]), overlapping another bend, or passing within [radiusM] of
     * another disc. The pass ends, where the robot may pivot, keep each disc's whole turning reserve.
     */
    fun bend(a: Point, b: Point, discs: List<ObstacleDisc>, robot: RobotEnvelope): List<Point>? {
        val length = a.distance(b)
        if (discs.isEmpty()) return listOf(a, b)
        if (discs.any { disc -> Point(disc.x, disc.y).let { c -> c.distance(a) < disc.radiusM || c.distance(b) < disc.radiusM } }) return null
        if (length < 1e-6) return listOf(a, b)
        val u = Point((b.x - a.x) / length, (b.y - a.y) / length)
        val n = Point(-u.y, u.x)
        val rho = TurnOptimizer.FOLLOW_RADIUS_M
        class Bend(val from: Double, val to: Double, val points: List<Point>)
        val bends = discs.mapNotNull { disc ->
            val radius = radiusM(disc, robot)
            val along = (disc.x - a.x) * u.x + (disc.y - a.y) * u.y
            val lateral = (disc.x - a.x) * n.x + (disc.y - a.y) * n.y
            if (abs(lateral) >= radius) return@mapNotNull null
            // Pole frame: x along the pass, y to its left, origin at the obstacle centre; the pass line at y = side·e.
            val side = if (lateral > 0) -1.0 else 1.0
            val e = abs(lateral)
            val half = sqrt((radius + rho) * (radius + rho) - (e + rho) * (e + rho))
            fun world(x: Double, y: Double) = Point(disc.x + x * u.x + y * n.x, disc.y + x * u.y + y * n.y)
            val local = mutableListOf<Pair<Double, Double>>()
            fun arc(cx: Double, cy: Double, r: Double, from: Double, to: Double) {
                val steps = max(1, ceil(Math.toDegrees(abs(to - from)) / TurnOptimizer.ARC_STEP_DEGREES).toInt())
                (1..steps).forEach { k -> val t = from + (to - from) * k / steps; local.add(cx + r * cos(t) to cy + r * sin(t)) }
            }
            val fy = side * (e + rho)
            // Entry arc: from under its centre (on the pass line) to the tangent point with the bend circle.
            val entryFrom = atan2(-side * rho, 0.0)
            val entryTo = atan2(-fy, half)
            local.add(-half to side * e)
            arc(-half, fy, rho, entryFrom, entryFrom + signedSweep(entryFrom, entryTo, side))
            // Bend circle: over the obstacle from the entry tangent point to the exit one.
            val bendFrom = atan2(fy, -half)
            val bendTo = atan2(fy, half)
            arc(0.0, 0.0, radius, bendFrom, bendFrom + signedSweep(bendFrom, bendTo, -side))
            // Exit arc, the mirror of the entry.
            val exitFrom = atan2(-fy, -half)
            val exitTo = atan2(-side * rho, 0.0)
            arc(half, fy, rho, exitFrom, exitFrom + signedSweep(exitFrom, exitTo, side))
            Bend(along - half, along + half, local.map { (x, y) -> world(x, y) })
        }.sortedBy { it.from }
        if (bends.isEmpty()) return listOf(a, b)
        if (bends.first().from < MIN_LEAD_M || bends.last().to > length - MIN_LEAD_M) return null
        if (bends.zipWithNext().any { (p, q) -> q.from < p.to + 0.05 }) return null
        val path = listOf(a) + bends.flatMap { it.points } + b
        // Every disc, bent round or not, stays at its bend distance from the whole path.
        if (discs.any { disc -> val c = Point(disc.x, disc.y); val r = radiusM(disc, robot) - 1e-3
                path.zipWithNext().any { (p, q) -> Geometry.distance(c, p, q) < r } }) return null
        return path
    }

    /** Angle from [from] to [to] turning counter-clockwise when [direction] > 0, clockwise otherwise, in (0, 2π]. */
    private fun signedSweep(from: Double, to: Double, direction: Double): Double {
        var d = to - from
        if (direction > 0) { while (d <= 1e-12) d += 2 * Math.PI; while (d > 2 * Math.PI) d -= 2 * Math.PI }
        else { while (d >= -1e-12) d -= 2 * Math.PI; while (d < -2 * Math.PI) d += 2 * Math.PI }
        return d
    }
}
