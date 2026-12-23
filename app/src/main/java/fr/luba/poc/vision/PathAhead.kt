package fr.luba.poc.vision

import fr.luba.poc.map.Point
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import java.util.Locale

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
    /**
     * Route ahead sent by the pilot ([fr.luba.poc.gateway.GatewayProtocol.VISION]) while it drives the robot itself, as
     * during a map sync recording (2026-12-05 19:33: [points] stayed empty, so nothing could be judged beside the way).
     * Used when [points] is empty.
     */
    @Volatile var pilotRoute: List<Point> = emptyList()
    /**
     * Outline of the zone being recorded by a map sync, sent by the pilot; empty otherwise. The user drew it round what
     * is in the way: an object placed entirely outside it does not stop the recording ([outside]).
     */
    @Volatile var outline: List<Point> = emptyList()

    /**
     * Zone recorded through plants ([fr.luba.poc.mapsync.MapSyncPlants]): only [ObstacleRules.ALWAYS_STOP] kinds stop
     * the robot. Sent by the pilot; false otherwise.
     */
    @Volatile var throughPlants: Boolean = false

    /**
     * "Seek weeds" mowing ([fr.luba.poc.simulation.WeedSeek]): the gateway reports the green plants it sees
     * ([WeedScan], [GatewayVision.weeds]) and, as through plants, only people, animals and vehicles stop the robot.
     */
    @Volatile var seekWeeds: Boolean = false

    /**
     * Areas the robot may drive in during a mowing (zones and passages of the robot's map), sent by the pilot; empty when
     * unknown. A vehicle placed beyond them ([offMap]) cannot be reached without leaving the map, which the tracking stops.
     */
    /** Kinds of object the user said to ignore near where they were seen, for the current task ([CameraCheck]). */
    @Volatile var ignored: List<CameraCheck.Ignored> = emptyList()
    @Volatile var areas: List<List<Point>> = emptyList()

    /** Polygons as sent in the VISION frame: [encode]d outlines separated by '|'. */
    fun encodeAreas(areas: List<List<Point>>): String = areas.joinToString("|") { encode(it) }
    fun decodeAreas(text: String): List<List<Point>> = text.split('|').map(::decode).filter { it.size >= 3 }

    /**
     * Kinds that never stand inside the drawn areas: a vehicle is parked beyond the borders. 2026-12-11 08:37, the route
     * crossing the carport beside the parked car stopped on a "car" (76 %) the camera placed 10 cm inside the area's
     * border (distance estimated ±30 %); the car stands just beyond it. User: the transit there cannot hit the car
     * unless it goes right out of bounds.
     */
    val VEHICLES = setOf("car", "truck", "bus")
    /**
     * Band inside the borders where a placed vehicle still counts as beyond them: the camera's distance error close up
     * (±30 % of 1–1.5 m). That "car" reached 0.30 m inside; the route there ran 0.49 m from the border.
     */
    const val OFF_MAP_TOLERANCE_M = 0.4

    /**
     * True when [detection], a [VEHICLES] kind, lies beyond [areas]: every point of its ground quadrilateral, sampled every
     * 5 cm, outside them all or less than [OFF_MAP_TOLERANCE_M] inside a border. False when it cannot be placed or no
     * area is known.
     */
    fun offMap(detection: Detection, robot: Point, headingDeg: Double, frontM: Double, areas: List<List<Point>>): Boolean {
        if (detection.label !in VEHICLES || areas.isEmpty()) return false
        val quad = ground(detection, robot, headingDeg, frontM) ?: return false
        return samples(quad).all { p -> areas.none { area -> inside(area, p) &&
            area.indices.all { j -> segment(p, area[j], area[(j + 1) % area.size]) >= OFF_MAP_TOLERANCE_M } } }
    }

    /** Points of the quadrilateral a, b, c, d every 5 cm (bilinear). */
    private fun samples(quad: List<Point>): List<Point> {
        val a = quad[0]; val b = quad[1]; val c = quad[2]; val d = quad[3]
        val across = maxOf(1, (a.distance(b) / 0.05).toInt()); val deep = maxOf(1, (a.distance(d) / 0.05).toInt())
        return (0..across).flatMap { i -> (0..deep).map { j ->
            val u = i.toDouble() / across; val v = j.toDouble() / deep
            Point((1 - v) * (a.x + (b.x - a.x) * u) + v * (d.x + (c.x - d.x) * u), (1 - v) * (a.y + (b.y - a.y) * u) + v * (d.y + (c.y - d.y) * u))
        } }
    }

    /** The route to check: the gateway's own tracking first, else the pilot's. */
    fun route(): List<Point> = points.takeIf { it.size >= 2 } ?: pilotRoute

    /** Points as sent in the VISION frame: "x,y;x,y" in metres, 2 decimals. */
    fun encode(points: List<Point>): String = points.joinToString(";") { "%.2f,%.2f".format(Locale.ROOT, it.x, it.y) }
    fun decode(text: String): List<Point> = text.split(';').mapNotNull { p ->
        val v = p.split(',')
        if (v.size != 2) null else runCatching { Point(v[0].toDouble(), v[1].toDouble()) }.getOrNull()?.takeIf { it.x.isFinite() && it.y.isFinite() }
    }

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
        val quad = ground(detection, robot, headingDeg, frontM) ?: return false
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

    /** Ground quadrilateral of [detection] on the map: its box's width, from its near edge to [DEPTH_M] beyond. */
    fun ground(detection: Detection, robot: Point, headingDeg: Double, frontM: Double): List<Point>? {
        val geometry = PhoneCamera.watchGeometry()
        val near = VisionGround.groundDistance(detection, geometry) ?: return null
        val far = near + DEPTH_M
        val offset = (frontM - geometry.behindM).coerceAtLeast(0.0)
        val h = Math.toRadians(headingDeg)
        fun at(forward: Double, right: Double) = Point(robot.x + forward * cos(h) + right * sin(h), robot.y + forward * sin(h) - right * cos(h))
        fun lateral(x: Float, distance: Double) = geometry.right(x.toDouble(), distance)
        return listOf(at(offset + near, lateral(detection.left, near)), at(offset + near, lateral(detection.right, near)),
            at(offset + far, lateral(detection.right, far)), at(offset + far, lateral(detection.left, far)))
    }

    /**
     * True when [detection] lies entirely outside [outline] (the zone being recorded): no part of its ground
     * quadrilateral, sampled every 5 cm, inside it. False when it cannot be placed or there is no outline.
     *
     * 2026-12-05 19:33, Area A recording: the utility box (read as a "suitcase", 69 %) beside the outline's
     * north-east corner stopped the mower; the user had drawn the outline round it.
     */
    fun outside(detection: Detection, robot: Point, headingDeg: Double, frontM: Double, outline: List<Point>): Boolean {
        if (outline.size < 3) return false
        val quad = ground(detection, robot, headingDeg, frontM) ?: return false
        if (outline.any { inside(quad, it) }) return false
        val a = quad[0]; val b = quad[1]; val d = quad[3]
        val across = maxOf(1, (a.distance(b) / 0.05).toInt()); val deep = maxOf(1, (a.distance(d) / 0.05).toInt())
        for (i in 0..across) for (j in 0..deep) {
            val u = i.toDouble() / across; val v = j.toDouble() / deep
            // Bilinear point of the quadrilateral a, b, c, d.
            val c = quad[2]
            val p = Point((1 - v) * (a.x + (b.x - a.x) * u) + v * (d.x + (c.x - d.x) * u), (1 - v) * (a.y + (b.y - a.y) * u) + v * (d.y + (c.y - d.y) * u))
            if (inside(outline, p)) return false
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
