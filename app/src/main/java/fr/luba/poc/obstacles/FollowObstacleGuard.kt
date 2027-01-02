package fr.luba.poc.obstacles

import fr.luba.poc.map.Geometry
import fr.luba.poc.map.Point
import kotlin.math.max
import kotlin.math.min

/**
 * Obstacle guard of the route tracking (Fold and gateway): distance from the obstacle centre to the robot's projected
 * segment below which tracking reacts. Rule shared by `RobotBle.followPath` and `autonomy.LegRunner`.
 *
 * - Escape out of a reserve ([escaping]): physical radius + turning envelope.
 * - Obstacle missing from the prepared route: full margin + envelope; it triggers a bypass.
 * - Obstacle already bypassed by the prepared route ([planned]): the route passes 5 cm from the full margin
 *   ([fr.luba.poc.simulation.ObstacleBypass.SLACK_M]); position or heading noise during a pivot was enough to stop
 *   the mowing (2026-10-14 at 14:36:57: robot 95 cm from the centre of a 0.2 + 0.3 m obstacle, guard at 93 cm,
 *   "Obstacle local dans l'enveloppe robot"). The guard tolerates [PLANNED_TOLERANCE_M] on the margin, never on the
 *   physical radius: the chassis sweep stays at least margin − 15 cm from the object.
 *
 * By construction the escape starts inside the reserve: [intrudes] only flags there the moves that bring the robot
 * closer to the obstacle (2026-10-15 at 09:06:51: robot 62 cm from the centre of a 0.2 m obstacle, escape reserve at
 * 63 cm, a 30 cm straight line moving away refused before the first command, mowing blocked).
 */
object FollowObstacleGuard {
    const val PLANNED_TOLERANCE_M = 0.15

    /** Obstacle radius the tracking keeps the chassis out of: the margin less [PLANNED_TOLERANCE_M], never the object itself. */
    fun trackedRadiusM(radiusM: Double, exclusionRadiusM: Double): Double = max(radiusM, exclusionRadiusM - PLANNED_TOLERANCE_M)

    /**
     * Escape rules kept after the escape edge until the robot is out of the tracking reserve. 2026-12-01 at 00:55: start
     * 0.47 m from the clothes line pole (margin just raised to 0.4 m), escape of 0.75 m ending 0.74 m from it, inside the
     * tracking reserve (0.78 m) where the route planner still allowed the next edge: stopped on edge 3 while moving away
     * ("Local obstacle inside the robot envelope"), then a back-off towards the pole refused by the robot (-2804).
     */
    class EscapeLatch {
        private var latched = false
        /** [escapeEdge]: on an escape edge; [inside]: the robot is still inside the tracking reserve of an obstacle. */
        fun update(escapeEdge: Boolean, inside: () -> Boolean): Boolean {
            latched = escapeEdge || latched && inside()
            return latched
        }
    }

    /** Gap kept between the chassis side and the obstacle when the robot drives past a planned obstacle ([passReachM]). */
    // 0 since 2026-12-20 (was 4 cm): straight passes are planned 5 cm from a small obstacle's margin, and a 4 cm guard
    // gap left 1 cm of drift before a stop; the chassis reaching the margin itself still stops the robot.
    const val SIDE_GAP_M = 0.0

    /**
     * Reserve of a planned obstacle for a move along the route (not an in-place pivot): the chassis side, not its turning
     * corners, with the same tolerance on the margin as [reachM]. The route links keep the side at least
     * [LocalObstacle.MIN_PLANNING_MARGIN_M] from the obstacle, the turns its whole turning envelope. 2026-12-10: links
     * planned with the side 31 cm from a pole's centre checked against its turning reserve (56 cm), four stops in two
     * minutes on the way past it.
     */
    fun passReachM(radiusM: Double, exclusionRadiusM: Double, robot: RobotEnvelope = RobotEnvelope.active): Double =
        min(reachM(radiusM, exclusionRadiusM, planned = true, escaping = false, robot = robot),
            robot.halfWidthM + SIDE_GAP_M + trackedRadiusM(radiusM, exclusionRadiusM))

    fun reachM(radiusM: Double, exclusionRadiusM: Double, planned: Boolean, escaping: Boolean,
               robot: RobotEnvelope = RobotEnvelope.active): Double = robot.turnClearanceM + when {
        escaping -> radiusM
        planned -> trackedRadiusM(radiusM, exclusionRadiusM)
        else -> exclusionRadiusM
    }

    /**
     * The move [position] → [next] enters the tracking reserve of the obstacle centred at [center]. When escaping
     * ([escaping]), a translation moving the robot centre away from the obstacle is not flagged as long as the chassis
     * does not overlap the physical disc (centre beyond radius + half-width); an approach or an in-place pivot is still
     * checked against the escape reserve (physical radius + turning envelope).
     */
    fun intrudes(center: Point, position: Point, next: Point, radiusM: Double, exclusionRadiusM: Double, planned: Boolean,
                 escaping: Boolean, robot: RobotEnvelope = RobotEnvelope.active): Boolean {
        val pivot = position.distance(next) < 1e-3
        val reach = if (planned && !escaping && !pivot) passReachM(radiusM, exclusionRadiusM, robot) else reachM(radiusM, exclusionRadiusM, planned, escaping, robot)
        if (Geometry.distance(center, position, next) >= reach) return false
        if (!escaping) return true
        val here = center.distance(position)
        // In-place pivot: the corners sweep the turning disc, check unchanged (physical radius + envelope).
        if (position.distance(next) < 1e-3) return true
        return center.distance(next) < here - 0.005 || here < radiusM + robot.halfWidthM
    }

    /**
     * Prepared route ([segments]) kept out of the tracking reserve of [obstacle] (margin and turning envelope, within
     * 1 cm): the obstacle counts as planned for the guard. Used for presumed obstacles, which may appear after the
     * preparation (recent contact during a mowing that is resumed afterwards).
     */
    fun keptOut(obstacle: LocalObstacle, segments: List<Pair<Point, Point>>, robot: RobotEnvelope = RobotEnvelope.active): Boolean {
        val center = Point(obstacle.x, obstacle.y)
        val reserve = obstacle.exclusionRadiusM + robot.turnClearanceM - 0.01
        return segments.none { (a, b) -> Geometry.distance(center, a, b) < reserve }
    }
}
