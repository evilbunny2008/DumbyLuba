package fr.luba.poc.map

import fr.luba.poc.simulation.BackOffSteering
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Joystick held straight back while recording by driving: the robot retraces the recorded path backwards and the trace
 * is erased as it goes, as in the Mammotion app when mapping (2026-12-02: reversing used to add the way back to the
 * outline, only undone by "Erase 1 m").
 *
 * The robot never steers while reversing (the steering sign in reverse has not been measured, [BackOffSteering]): it
 * reverses straight towards a point [LOOKAHEAD_M] back along the trace, and stops to pivot in place when its heading is
 * more than [BackOffSteering.ENTER_DEGREES] off, as the back-off does.
 */
object DrivenRetrace {
    /** Length of the end of the trace searched for the robot. */
    const val WINDOW_M = 3.0
    /** Farther than this from the end of the trace: plain reverse, nothing erased. */
    const val MAX_OFF_M = 0.6
    /** Distance back along the trace of the point the robot reverses towards. */
    const val LOOKAHEAD_M = 0.5
    /** Sideways joystick share (of the maximum) still treated as "straight back". */
    const val STRAIGHT_BACK_SHARE = 0.25

    /** Joystick held back without steering. */
    fun straightBack(linear: Int, angular: Int, maxAngular: Int): Boolean = linear < 0 && abs(angular) <= maxAngular * STRAIGHT_BACK_SHARE

    /** Index of the trace point nearest to [here] in its last [WINDOW_M], or null when the robot is not on it. */
    fun nearestTail(points: List<Point>, here: Point): Int? {
        if (points.size < 2) return null
        var length = 0.0
        var best: Int? = null
        var i = points.lastIndex
        while (i >= 0 && length <= WINDOW_M) {
            if (best == null || points[i].distance(here) < points[best].distance(here)) best = i
            if (i > 0) length += points[i].distance(points[i - 1])
            i--
        }
        return best?.takeIf { points[it].distance(here) <= MAX_OFF_M }
    }

    /** Point [LOOKAHEAD_M] back along [points] from the robot's nearest tail point; null off the trace or at its start. */
    fun target(points: List<Point>, here: Point): Point? {
        val k = nearestTail(points, here) ?: return null
        if (k == 0) return null
        var left = LOOKAHEAD_M
        var i = k
        while (i > 0) {
            val a = points[i]; val b = points[i - 1]; val d = a.distance(b)
            if (d >= left) return Point(a.x + (b.x - a.x) * left / d, a.y + (b.y - a.y) * left / d)
            left -= d; i--
        }
        return points.first().takeIf { it.distance(here) > 0.05 }
    }

    /** Body heading (degrees) that reverses from [here] straight towards [target]: the rear faces it. */
    fun wantedHeading(here: Point, target: Point): Double =
        (Math.toDegrees(atan2(target.y - here.y, target.x - here.x)) + 180.0 + 360.0) % 360.0

    /** Command (linear, angular) for a held reverse [linear]: pivot in place while the heading is off, else straight back. */
    fun command(linear: Int, heading: Double, here: Point, target: Point, pivoting: Boolean, degreesPerUnit: Double): Pair<Int, Int> {
        val error = BackOffSteering.error(wantedHeading(here, target), heading)
        return if (BackOffSteering.pivotNeeded(error, pivoting)) 0 to BackOffSteering.pivotAngular(error, degreesPerUnit) else linear to 0
    }

    /** [points] cut back to the robot's nearest tail point; unchanged when the robot is not on the end of the trace. */
    fun erase(points: List<Point>, here: Point): List<Point> {
        val k = nearestTail(points, here) ?: return points
        return points.take(k + 1)
    }
}
