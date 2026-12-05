package fr.luba.poc.vision

import fr.luba.poc.map.Point
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The robot's route ahead during a gateway-tracked drive ([fr.luba.poc.autonomy.LegRunner]), so the camera watch can tell
 * an object on the way from one beside it.
 *
 * 2026-12-05 15:44, map sync of "Zone": the gateway camera stopped the mower for the parked car ("car" 54 %, box from the
 * left edge to 29 % of the width, bottom at 62 %); user: it had already gone past where it would have collided. The fixed
 * band ahead ([ObstacleRules.AHEAD_LEFT]..[ObstacleRules.AHEAD_RIGHT]) does not know where the route goes. That stop
 * itself is kept: with the camera geometry as estimated ([VisionGround]), the car stood 7 cm from the mower's side on a
 * route bending left towards it.
 */
object PathAhead {
    /** Route from the robot onwards, up to [LOOK_M]; empty when no route is known (then every object ahead stops). */
    @Volatile var points: List<Point> = emptyList()

    /** Length of route ahead that is checked. */
    const val LOOK_M = 2.5
    /** Clearance kept between the robot's side and an object beside the route (the camera distance is a ±30 % estimate). */
    const val CLEAR_M = 0.10
    /** Depth given to an object behind its near (bottom) edge. */
    const val DEPTH_M = 0.5

    /** [route] (vertices) cut to the part from [from] onwards, at most [LOOK_M] long. */
    fun ahead(from: Point, route: List<Point>): List<Point> {
        val out = mutableListOf(from)
        var left = LOOK_M
        for (p in route) {
            val d = out.last().distance(p)
            if (d >= left) { val t = left / d; out += Point(out.last().x + (p.x - out.last().x) * t, out.last().y + (p.y - out.last().y) * t); break }
            out += p; left -= d
        }
        return out
    }

    /**
     * True when [detection], seen from [robot] heading [headingDeg] (front bumper [frontM] ahead of it), stays at least
     * [halfWidthM] + [CLEAR_M] away from every point of [route]: beside the way, not on it. The object is the ground
     * quadrilateral from its box's near edge to [DEPTH_M] beyond, across the box's width. False whenever it cannot be
     * placed or no route is known.
     */
    fun beside(detection: Detection, robot: Point, headingDeg: Double, frontM: Double, halfWidthM: Double, route: List<Point>): Boolean {
        if (route.size < 2) return false
        val geometry = CameraGeometry.current
        val near = VisionGround.groundDistance(detection, geometry) ?: return false
        val far = near + DEPTH_M
        val offset = (frontM - geometry.behindM).coerceAtLeast(0.0)
        val h = Math.toRadians(headingDeg)
        fun at(forward: Double, right: Double) = Point(robot.x + forward * cos(h) + right * sin(h), robot.y + forward * sin(h) - right * cos(h))
        fun lateral(x: Float, distance: Double) = geometry.right(x.toDouble(), distance)
        val quad = listOf(at(offset + near, lateral(detection.left, near)), at(offset + near, lateral(detection.right, near)),
            at(offset + far, lateral(detection.right, far)), at(offset + far, lateral(detection.left, far)))
        val need = halfWidthM + CLEAR_M
        for (i in 0 until route.size - 1) {
            val a = route[i]; val b = route[i + 1]
            val steps = maxOf(1, (a.distance(b) / 0.05).toInt())
            for (k in 0..steps) {
                val p = Point(a.x + (b.x - a.x) * k / steps, a.y + (b.y - a.y) * k / steps)
                if (inside(quad, p) || quad.indices.any { j -> segment(p, quad[j], quad[(j + 1) % quad.size]) < need }) return false
            }
        }
        return true
    }

    private fun segment(p: Point, a: Point, b: Point): Double {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = dx * dx + dy * dy
        val t = if (len == 0.0) 0.0 else (((p.x - a.x) * dx + (p.y - a.y) * dy) / len).coerceIn(0.0, 1.0)
        return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
    }

    private fun inside(poly: List<Point>, p: Point): Boolean {
        var c = false
        var j = poly.size - 1
        for (i in poly.indices) {
            val a = poly[i]; val b = poly[j]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) c = !c
            j = i
        }
        return c
    }
}
