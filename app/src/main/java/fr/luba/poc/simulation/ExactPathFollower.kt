package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Follows a recorded mowing path exactly ([fr.luba.poc.map.AddedMowPath]): a tight place (a gutter, a culvert) that the
 * robot may only enter along one line, or it can roll over on the side slopes.
 *
 * No corridor and no map checks here: the path is trusted as driven. The robot drives the points in order, pivots in
 * place wherever the heading differs too much (no turn-rate cap: the space is too tight for arcs), and never cuts a
 * corner. Off the line by more than [DRIFT_M]: it does not give up. It stops, pivots to face the point of the path where
 * it veered off, drives back to it, turns to the path's direction and carries on from there ([Mode.RETURN],
 * [Mode.REALIGN]).
 *
 * Positions are the points the robot publishes, as recorded; headings in degrees, counter-clockwise from +x.
 */
class ExactPathFollower(points: List<Point>, start: Int = 0) {
    enum class Mode { FOLLOW, RETURN, REALIGN, DONE }

    /** [rejoin]: point of the path the robot is heading back to (veer-off point), null while following. */
    data class Command(val linear: Int, val angular: Int, val mode: Mode, val segment: Int, val offM: Double, val rejoin: Point?) {
        val done: Boolean get() = mode == Mode.DONE
    }

    companion object {
        /** Off the line by more than this: back to the veer-off point. */
        const val DRIFT_M = 0.10
        /** Point reached (veer-off point, end of the path). */
        const val ARRIVE_M = 0.05
        /** Heading error beyond which the robot pivots in place rather than steering while driving. */
        const val PIVOT_ENTER_DEG = 15.0
        /** Pivot ended below this heading error. */
        const val PIVOT_EXIT_DEG = 6.0
        /** After [PIVOT_REVERSALS] changes of direction in one pivot (heading published once a second), a wider exit. */
        const val PIVOT_LOOSE_EXIT_DEG = 12.0
        const val PIVOT_REVERSALS = 3
        /** Point aimed at, ahead along the current segment (never beyond its end: corners are not cut). */
        const val LOOKAHEAD_M = 0.25
        /** Steering while driving: joystick units per degree of heading error at [STEER_REFERENCE_LINEAR]. */
        const val STEER_PER_DEG = 4.0
        /**
         * Forward speed [STEER_PER_DEG] was set for: slower, the steering shrinks in proportion so a heading error bends
         * the path the same amount (the heading arrives about a second late; a sharper bend at crawling speed would weave).
         */
        const val STEER_REFERENCE_LINEAR = 180
        /** Search window for the robot's progress along the path. */
        private const val WINDOW_SEGMENTS = 3

        fun wrap(degrees: Double): Double = ((degrees % 360 + 540) % 360) - 180
        fun bearing(from: Point, to: Point): Double = Math.toDegrees(atan2(to.y - from.y, to.x - from.x))

        /** Projection of [p] on the segment [a]–[b]: fraction along it, clamped to 0..1. */
        fun fraction(p: Point, a: Point, b: Point): Double {
            val dx = b.x - a.x; val dy = b.y - a.y
            val len2 = dx * dx + dy * dy
            if (len2 < 1e-12) return 0.0
            return (((p.x - a.x) * dx + (p.y - a.y) * dy) / len2).coerceIn(0.0, 1.0)
        }

        fun at(a: Point, b: Point, t: Double) = Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

        /** Index and projection of the segment nearest to [p] among all of [points]: where to resume after a stop. */
        fun nearest(points: List<Point>, p: Point): Pair<Int, Point> {
            require(points.size >= 2)
            var best = 0; var bestPoint = points[0]; var bestD = Double.MAX_VALUE
            for (i in 0 until points.size - 1) {
                val q = at(points[i], points[i + 1], fraction(p, points[i], points[i + 1]))
                val d = q.distance(p)
                if (d < bestD) { bestD = d; best = i; bestPoint = q }
            }
            return best to bestPoint
        }
    }

    val points: List<Point> = points.filterIndexed { i, p -> i == 0 || p.distance(points[i - 1]) >= 0.005 }
    init { require(this.points.size >= 2) { "A mowing path needs at least two distinct points" } }

    /** Current segment (points[segment] → points[segment + 1]). */
    var segment: Int = start.coerceIn(0, this.points.size - 2)
        private set
    var mode: Mode = Mode.FOLLOW
        private set
    /** Point of the path where the robot veered off, while it goes back to it. */
    var rejoin: Point? = null
        private set
    /** Furthest fraction reached along the current segment. */
    private var reachedT = 0.0
    /** Furthest point reached on the path (projection), where the robot is sent back to after a drift. */
    val reached: Point get() = at(points[segment], points[segment + 1], reachedT)
    private var pivoting = false
    private var pivotSign = 0
    private var pivotReversals = 0

    val lengthM: Double = this.points.zipWithNext().sumOf { (a, b) -> a.distance(b) }

    /** Distance left to the end of the path from the furthest point reached. */
    fun remainingM(): Double = reached.distance(points[segment + 1]) +
        (segment + 1 until points.size - 1).sumOf { points[it].distance(points[it + 1]) }

    /** Distance from [p] to the path near the current segment. */
    fun offset(p: Point): Double = (segment until minOf(points.size - 1, segment + WINDOW_SEGMENTS)).minOf { i ->
        at(points[i], points[i + 1], fraction(p, points[i], points[i + 1])).distance(p) }

    /** Moves forward along the path to the furthest segment the robot is beside (never backwards). */
    private fun advance(p: Point) {
        while (segment < points.size - 2) {
            val a = points[segment]; val b = points[segment + 1]
            if (p.distance(b) > ARRIVE_M && fraction(p, a, b) < 1.0) break
            segment++; reachedT = 0.0
        }
        reachedT = maxOf(reachedT, fraction(p, points[segment], points[segment + 1]))
    }

    private fun pivot(error: Double, speed: Int): Int? {
        val sign = if (error > 0) 1 else -1
        val exit = if (pivotReversals >= PIVOT_REVERSALS) PIVOT_LOOSE_EXIT_DEG else PIVOT_EXIT_DEG
        if (pivoting && abs(error) <= exit) { endPivot(); return null }
        if (!pivoting && abs(error) <= PIVOT_ENTER_DEG) return null
        if (pivoting && pivotSign != 0 && sign != pivotSign) pivotReversals++
        pivoting = true; pivotSign = sign
        return sign * speed
    }

    private fun endPivot() { pivoting = false; pivotSign = 0; pivotReversals = 0 }

    private fun steer(error: Double, linear: Int, maxAngular: Int): Command {
        val angular = (error * STEER_PER_DEG * linear / STEER_REFERENCE_LINEAR).toInt().coerceIn(-maxAngular, maxAngular)
        return Command(linear, angular, mode, segment, 0.0, rejoin)
    }

    /**
     * Command for the robot at [position] with [headingDeg]. [linear]: forward speed along the path; [pivotAngular]:
     * pivot speed in place (also the steering cap while driving).
     */
    fun command(position: Point, headingDeg: Double, linear: Int, pivotAngular: Int): Command {
        if (mode == Mode.DONE) return Command(0, 0, mode, segment, 0.0, null)
        val off = offset(position)
        when (mode) {
            Mode.FOLLOW -> {
                advance(position)
                val end = points.last()
                if (segment == points.size - 2 && (position.distance(end) <= ARRIVE_M || fraction(position, points[segment], end) >= 1.0)) {
                    mode = Mode.DONE; endPivot(); return Command(0, 0, mode, segment, off, null)
                }
                if (offset(position) > DRIFT_M) {
                    // Veered off: back to the furthest point reached on the line.
                    mode = Mode.RETURN; rejoin = reached; endPivot()
                    return Command(0, 0, mode, segment, off, rejoin)
                }
                val a = points[segment]; val b = points[segment + 1]
                val t = fraction(position, a, b)
                val segLen = a.distance(b)
                val aheadT = if (segLen < 1e-9) 1.0 else minOf(1.0, t + LOOKAHEAD_M / segLen)
                val target = at(a, b, aheadT)
                // Close to the segment end: aim along the segment, not at a point under the robot.
                val aim = if (position.distance(target) < 0.03) bearing(a, b) else bearing(position, target)
                val error = wrap(aim - headingDeg)
                pivot(error, pivotAngular)?.let { return Command(0, it, mode, segment, off, null) }
                return steer(error, linear, pivotAngular).copy(offM = off)
            }
            Mode.RETURN -> {
                val target = requireNotNull(rejoin)
                if (position.distance(target) <= ARRIVE_M) {
                    mode = Mode.REALIGN; endPivot()
                    return command(position, headingDeg, linear, pivotAngular)
                }
                val error = wrap(bearing(position, target) - headingDeg)
                pivot(error, pivotAngular)?.let { return Command(0, it, mode, segment, off, target) }
                return steer(error, linear, pivotAngular).copy(offM = off)
            }
            Mode.REALIGN -> {
                val error = wrap(bearing(points[segment], points[segment + 1]) - headingDeg)
                // Turned to the path's direction: carries on along it.
                if (abs(error) <= PIVOT_EXIT_DEG || (pivotReversals >= PIVOT_REVERSALS && abs(error) <= PIVOT_LOOSE_EXIT_DEG)) {
                    mode = Mode.FOLLOW; rejoin = null; endPivot()
                    return Command(0, 0, mode, segment, off, null)
                }
                if (!pivoting) { pivoting = true; pivotSign = if (error > 0) 1 else -1 }
                val sign = if (error > 0) 1 else -1
                if (sign != pivotSign) { pivotReversals++; pivotSign = sign }
                return Command(0, sign * pivotAngular, mode, segment, off, rejoin)
            }
            Mode.DONE -> return Command(0, 0, mode, segment, off, null)
        }
    }
}
