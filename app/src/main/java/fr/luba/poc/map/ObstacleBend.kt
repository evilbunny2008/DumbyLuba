package fr.luba.poc.map

import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleDisc
import fr.luba.poc.obstacles.RobotEnvelope
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.Geometry as JtsGeometry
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
 * Bend of a pass whose line comes within [sideRadiusM] of the obstacle centre: an arc of [TurnOptimizer.FOLLOW_RADIUS_M]
 * turning away, an arc round the obstacle on the side the pass is on, and an arc back onto the pass line, every arc
 * tangent to the next one and sampled every [TurnOptimizer.ARC_STEP_DEGREES]. The radius round the obstacle is the
 * smallest, by centimetres from [sideRadiusM], where the chassis outline of the planner ([TrajectoryEnvelope]) keeps
 * [SIDE_GAP_M] from the obstacle's margin all along the bend (drift room: 5 cm in 1.43.22 was not enough on the robot): the front corners swing out while the robot turns, so the side
 * clearance alone was not enough (first try, 2026-12-10). The whole turning reserve ([reserveM]) is kept only where the
 * robot may pivot, at the pass ends. 2026-12-10, user: a 41 cm wide mower should not keep 0.7 m from a 10 cm pole when
 * it drives past it. The side reserve of the tracking guard ([fr.luba.poc.obstacles.FollowObstacleGuard.passReachM])
 * stays inside [sideRadiusM].
 */
object ObstacleBend {
    /** Largest physical radius + margin bent round; larger obstacles keep cutting the passes. */
    const val MAX_EXCLUSION_M = 0.35
    /** A pass that cannot be bent at this orientation: the orientation is skipped, not the whole plan. */
    class Refused(message: String) : IllegalArgumentException(message)

    /** Gap added to the turning reserve at the pass ends, where the robot may pivot. */
    const val GAP_M = 0.02
    /** Gap planned between every point of the chassis and the obstacle's margin along a bend: drift room on curves. */
    const val SIDE_GAP_M = LocalObstacle.PASS_SIDE_GAP_M
    /** Step of the search for the bend radius. */
    private const val RADIUS_STEP_M = 0.01
    /** Straight pass kept before and after a bend, so that the U-turns at the pass ends are unchanged. */
    const val MIN_LEAD_M = 0.3

    /** Physical radius + margin of a planner disc (whose radius includes the turning envelope). */
    fun exclusionM(disc: ObstacleDisc, robot: RobotEnvelope): Double = disc.radiusM - robot.turnClearanceM

    fun eligible(disc: ObstacleDisc, robot: RobotEnvelope): Boolean = exclusionM(disc, robot).let { it > 0.0 && it <= MAX_EXCLUSION_M }

    /** Gap between the chassis side and the margin on a straight pass beside the obstacle ([LocalObstacle.STRAIGHT_SIDE_GAP_M]). */
    const val STRAIGHT_GAP_M = LocalObstacle.STRAIGHT_SIDE_GAP_M

    /**
     * Robot centre kept at least this far from the obstacle centre on a pass: a straight pass beyond it is not bent.
     * 2026-12-20: the chassis side [STRAIGHT_GAP_M] from the margin (it was the bend gap, 20 cm, and at least the 35 cm
     * follow radius: with the 12 cm margin floor, passes stayed 0.5–0.7 m from a 5 cm pole saved with a 0 margin).
     */
    fun sideRadiusM(disc: ObstacleDisc, robot: RobotEnvelope): Double =
        exclusionM(disc, robot) + robot.halfWidthM + STRAIGHT_GAP_M

    /** Whole turning reserve plus [GAP_M]: no pass end, where the robot may pivot, comes inside it. */
    fun reserveM(disc: ObstacleDisc, robot: RobotEnvelope): Double = disc.radiusM + GAP_M

    /**
     * Radius round [disc] of the bend of a pass whose line passes [lateral] m from its centre: the smallest one, from
     * [sideRadiusM] by [RADIUS_STEP_M], whose chassis outline clears the margin by [SIDE_GAP_M]; at most the turning
     * reserve plus [SIDE_GAP_M] (any heading clears there).
     */
    fun bendRadiusM(disc: ObstacleDisc, lateral: Double, robot: RobotEnvelope): Double {
        val exclusion = exclusionM(disc, robot)
        val e = abs(lateral)
        val key = Triple(robot, Math.round(exclusion * 1000), Math.round(e * 1000))
        return checkNotNull(radii.get()).getOrPut(key) {
            val envelope = localEnvelope(exclusion, robot)
            val most = exclusion + robot.turnClearanceM + SIDE_GAP_M
            var radius = max(sideRadiusM(disc, robot), e + RADIUS_STEP_M)
            while (radius < most) {
                val (half, local) = localBend(radius, e, 1.0)
                val path = listOf(Point(-half - 1.0, e)) + local.map { (x, y) -> Point(x, y) } + Point(half + 1.0, e)
                if (envelope.pathCollision(path) == null) return@getOrPut radius
                radius += RADIUS_STEP_M
            }
            most
        }
    }

    // Per thread: the planner may run on several threads and the envelope caches are not shared safely.
    private val radii = ThreadLocal.withInitial { HashMap<Triple<RobotEnvelope, Long, Long>, Double>() }
    private val locals = ThreadLocal.withInitial { HashMap<Pair<RobotEnvelope, Long>, TrajectoryEnvelope>() }
    private val worlds = ThreadLocal<Triple<List<ObstacleDisc>, RobotEnvelope, TrajectoryEnvelope>?>()
    private val factory = GeometryFactory()

    private fun area(discs: List<Pair<Point, Double>>, margin: Double): JtsGeometry {
        val minX = discs.minOf { it.first.x } - margin; val maxX = discs.maxOf { it.first.x } + margin
        val minY = discs.minOf { it.first.y } - margin; val maxY = discs.maxOf { it.first.y } + margin
        val box = factory.createPolygon(arrayOf(Coordinate(minX, minY), Coordinate(maxX, minY), Coordinate(maxX, maxY),
            Coordinate(minX, maxY), Coordinate(minX, minY)))
        return discs.fold(box as JtsGeometry) { free, (c, r) -> free.difference(factory.createPoint(Coordinate(c.x, c.y)).buffer(r / cos(Math.PI / 64), 16)) }
    }

    /** Free ground round one obstacle centred at the origin: outside its margin plus [SIDE_GAP_M]. */
    private fun localEnvelope(exclusion: Double, robot: RobotEnvelope): TrajectoryEnvelope =
        checkNotNull(locals.get()).getOrPut(robot to Math.round(exclusion * 1000)) { TrajectoryEnvelope(area(listOf(Point(0.0, 0.0) to exclusion + SIDE_GAP_M), 20.0), robot) }

    /** Free ground round all of [discs], for the final check of a bent pass. */
    private fun worldEnvelope(discs: List<ObstacleDisc>, robot: RobotEnvelope): TrajectoryEnvelope {
        worlds.get()?.let { (d, r, e) -> if (d == discs && r == robot) return e }
        // Straight parts: [STRAIGHT_GAP_M]; the bends were already sized for [SIDE_GAP_M] ([bendRadiusM]).
        val envelope = TrajectoryEnvelope(area(discs.map { Point(it.x, it.y) to exclusionM(it, robot) + STRAIGHT_GAP_M }, 600.0), robot)
        worlds.set(Triple(discs, robot, envelope))
        return envelope
    }

    /**
     * Bend in the obstacle's frame (x along the pass, y to its left, origin at the obstacle centre), the pass line at
     * y = side·e: half its length along the pass and its points, the start on the pass line excluded.
     */
    private fun localBend(radius: Double, e: Double, side: Double): Pair<Double, List<Pair<Double, Double>>> {
        val rho = TurnOptimizer.FOLLOW_RADIUS_M
        val half = sqrt((radius + rho) * (radius + rho) - (e + rho) * (e + rho))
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
        return half to local
    }

    /**
     * Pass [a] → [b] bent round each of [discs] its line comes within [sideRadiusM] of; `listOf(a, b)` when none. Null
     * when a bend does not fit: too close to a pass end ([MIN_LEAD_M]), overlapping another bend, or the chassis
     * coming within [SIDE_GAP_M] of the margin of a disc. The pass ends, where the robot may pivot, keep each disc's [reserveM].
     */
    fun bend(a: Point, b: Point, discs: List<ObstacleDisc>, robot: RobotEnvelope): List<Point>? {
        val length = a.distance(b)
        if (discs.isEmpty()) return listOf(a, b)
        if (discs.any { disc -> Point(disc.x, disc.y).let { c -> c.distance(a) < reserveM(disc, robot) || c.distance(b) < reserveM(disc, robot) } }) return null
        if (length < 1e-6) return listOf(a, b)
        val u = Point((b.x - a.x) / length, (b.y - a.y) / length)
        val n = Point(-u.y, u.x)
        class Bend(val from: Double, val to: Double, val points: List<Point>)
        val bends = discs.mapNotNull { disc ->
            val along = (disc.x - a.x) * u.x + (disc.y - a.y) * u.y
            val lateral = (disc.x - a.x) * n.x + (disc.y - a.y) * n.y
            if (abs(lateral) >= sideRadiusM(disc, robot)) return@mapNotNull null
            val side = if (lateral > 0) -1.0 else 1.0
            val (half, local) = localBend(bendRadiusM(disc, lateral, robot), abs(lateral), side)
            fun world(x: Double, y: Double) = Point(disc.x + x * u.x + y * n.x, disc.y + x * u.y + y * n.y)
            Bend(along - half, along + half, local.map { (x, y) -> world(x, y) })
        }.sortedBy { it.from }
        if (bends.isEmpty() && discs.none { disc -> Geometry.distance(Point(disc.x, disc.y), a, b) < sideRadiusM(disc, robot) }) return listOf(a, b)
        if (bends.isNotEmpty() && (bends.first().from < MIN_LEAD_M || bends.last().to > length - MIN_LEAD_M)) return null
        if (bends.zipWithNext().any { (p, q) -> q.from < p.to + 0.05 }) return null
        val path = listOf(a) + bends.flatMap { it.points } + b
        // The chassis clears the margin of every disc, bent round or not, along the whole pass.
        return path.takeIf { worldEnvelope(discs, robot).pathCollision(it) == null }
    }

    /** Angle from [from] to [to] turning counter-clockwise when [direction] > 0, clockwise otherwise, in (0, 2π]. */
    private fun signedSweep(from: Double, to: Double, direction: Double): Double {
        var d = to - from
        if (direction > 0) { while (d <= 1e-12) d += 2 * Math.PI; while (d > 2 * Math.PI) d -= 2 * Math.PI }
        else { while (d >= -1e-12) d -= 2 * Math.PI; while (d < -2 * Math.PI) d += 2 * Math.PI }
        return d
    }
}
