package fr.luba.poc.planning

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.Preview
import fr.luba.poc.map.RecordedBoundary
import fr.luba.poc.map.ShapeKind
import fr.luba.poc.map.TurnStyle
import fr.luba.poc.map.excludes
import fr.luba.poc.map.kind
import fr.luba.poc.simulation.RollingLink
import fr.luba.poc.simulation.SpotPickup
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Geometry as JtsGeometry
import org.locationtech.jts.geom.LineString

/**
 * Sweep: straight passes across the edge two selected areas share, added to the plan after a pass that ends near it. 2027-01-02, user: gaps
 * between two touching areas that more crossing over should fix.
 *
 * Joined ([ZoneMerge]) or apart, the border laps turn back before a join narrower than their turns, each on its side, and
 * leave wedges of grass between them. What is left there ([left]) gets passes in one direction, [SPACING_SHARE] of a cut
 * apart, each running into the mowed grass of both sides, far enough to turn there ([OVERRUNS_M]). Only passes reached by a rolling curve are kept: never a pivot.
 * Cheap: no coverage planning, a few directions compared.
 */
internal object SeamPasses {
    /** Ground on each side of the shared edge looked at (m): what the turns of two laps leave. */
    const val REACH_M = 0.9
    const val SPACING_SHARE = 0.8
    /** How far past the spots a pass runs, where the ground allows (m): the longer ones end where a curve fits. */
    val OVERRUNS_M = listOf(0.3, 0.8, 1.3)
    const val MIN_PASS_M = 0.8
    /** Passes at most: of more, those that mow the most. */
    const val MAX_PASSES = 14
    /** Spots smaller than this get no pass (m²). */
    const val MIN_SPOT_M2 = 0.02
    /** Least mowed by a pass (m² per metre of it), and by the whole addition (m²). */
    const val MIN_M2_PER_M = 0.004
    const val MIN_GAIN_M2 = 0.05
    /** Area a metre driven is worth, to choose between two sets of passes: mowing comes first (m² per m). */
    private const val DRIVE_COST_M2_PER_M = 0.002
    private const val DIRECTION_STEP_DEG = 15
    /** Directions whose links are worked out, the best by mowed area. */
    private const val DIRECTIONS_TRIED = 4
    /** Paths ending this near the spots are tried as the place to come from (m), at most [PLACES_TRIED]. */
    private const val NEAR_M = 2.5
    private const val PLACES_TRIED = 8
    /** Half turn asked for at the ends of a pass (m). */
    private const val TURN_RADIUS_M = 0.45

    private fun direction(p: List<Point>) = Math.toDegrees(atan2(p.last().y - p[p.size - 2].y, p.last().x - p[p.size - 2].x))
    private fun entry(p: List<Point>) = Math.toDegrees(atan2(p[1].y - p[0].y, p[1].x - p[0].x))

    private fun zones(request: PlanningRequest): List<MapShape> =
        request.zoneIds.mapNotNull { id -> request.map.shapes.singleOrNull { it.id == id && it.kind == ShapeKind.ZONE && it.points.size >= 3 } }

    private fun swath(paths: List<List<Point>>, near: JtsGeometry, cutM: Double): JtsGeometry {
        val box = near.envelopeInternal.also { it.expandBy(cutM) }
        return union(paths.filter { it.size >= 2 }.map(::line).filter { it.envelopeInternal.intersects(box) }.map { it.buffer(cutM / 2, 4) })
    }

    /** Where the robot's centre may mow: the outlines of the passes less half a chassis and the margin, off the exclusions. */
    private fun centres(request: PlanningRequest, zones: List<MapShape>): JtsGeometry {
        val inset = RecordedBoundary.centerInsetM(request.robot) + request.config.outerOffsetM
        val both = union(zones.map { polygon(it.points).buffer(ZoneMerge.TOUCH_M / 2, 4) }).buffer(-ZoneMerge.TOUCH_M / 2, 4)
        val off = request.map.shapes.filter { it.excludes && it.points.size >= 3 }.map { polygon(it.points).buffer(inset, 8) } +
            request.obstacles.map { disc(it.center, it.radiusM + request.robot.turnClearanceM) }
        return both.buffer(-inset, 8).let { if (off.isEmpty()) it else it.difference(union(off)) }
    }

    /** Ground the blades can reach within [REACH_M] of the shared edges that [preview] leaves unmowed. */
    fun left(request: PlanningRequest, preview: Preview): JtsGeometry {
        val zones = zones(request); val shapes = zones.map { polygon(it.points) }
        val seams = shapes.indices.flatMap { i -> (i + 1 until shapes.size).filter { shapes[i].distance(shapes[it]) <= ZoneMerge.TOUCH_M }
            .map { j -> shapes[i].buffer(REACH_M, 4).intersection(shapes[j].buffer(REACH_M, 4)) } }.filterNot { it.isEmpty }
        if (seams.isEmpty()) return geometryFactory.createPolygon()
        val cut = request.config.cutWidthM
        val ground = union(seams).intersection(centres(request, zones).buffer(cut / 2, 8))
        // Slivers between two passes are not gaps.
        val open = ground.difference(swath(preview.cuttingPaths, ground, cut)).buffer(-0.015, 4).buffer(0.015, 4)
        return union(parts(open).filter { it.area >= MIN_SPOT_M2 })
    }

    /** [preview] with the crossing passes, or itself when nothing is left there or no pass can be rolled to. */
    fun added(request: PlanningRequest, preview: Preview): Preview {
        if (request.config.turnStyle != TurnStyle.SWEEP || request.zoneIds.size < 2) return preview
        val paths = preview.cuttingPaths; if (paths.isEmpty() || paths.any { it.size < 2 }) return preview
        val left = left(request, preview); if (left.area < MIN_GAIN_M2) return preview
        val cut = request.config.cutWidthM; val where = centres(request, zones(request))
        val routes = PlanningTerrain(request).routes
        fun mowed(passes: List<List<Point>>) = if (passes.isEmpty()) 0.0 else left.intersection(swath(passes, left, cut)).area
        val places = places(paths, left)
        val rolls = { a: List<Point>, b: List<Point> -> RollingLink.between(a.last(), direction(a), b[0], entry(b)) { c ->
            routes.pathSafe(c, direction(a), entry(b)) && routes.wallClear(c) } != null }
        fun worth(l: List<List<Point>>) = mowed(l) - DRIVE_COST_M2_PER_M * RollingLink.length(l.flatten())
        // Passes the robot can roll into and out of, before any link is worked out.
        fun room(p: List<Point>) = routes.safe(p[0], p[1]) && turns(p[1], direction(p), routes::safe) && turns(p[0], direction(p) + 180, routes::safe)
        val best = (0 until 180 step DIRECTION_STEP_DEG).mapNotNull { d ->
            OVERRUNS_M.map { over -> lines(left, where, d.toDouble(), cut, over).filter(::room) }.filter { it.isNotEmpty() }.maxByOrNull(::worth) }
            .sortedByDescending(::worth).take(DIRECTIONS_TRIED).map { l -> l.filter { routes.pathSafe(it) } }
        // The set that could mow the most first, and no more work than needed: one that mows it all as planned is taken.
        var chosen: Pair<Int, List<List<Point>>>? = null; var worth = MIN_GAIN_M2
        for (set in best.filter { it.isNotEmpty() }.sortedByDescending(::worth)) {
            if (worth(set) <= worth) break
            for (at in places) {
                val order = ordered(set, paths[at], paths.getOrNull(at + 1), rolls); val w = if (order.isEmpty()) 0.0 else worth(order)
                if (w > worth) { worth = w; chosen = at to order }
            }
        }
        return chosen?.let { (at, passes) -> with(passes, at, request, preview) } ?: preview
    }

    /** A half turn of [TURN_RADIUS_M] to one side at least fits from [p] heading [degrees]. */
    private fun turns(p: Point, degrees: Double, safe: (Point, Point) -> Boolean): Boolean = listOf(1, -1).any { side ->
        val h = Math.toRadians(degrees); val cx = p.x - side * sin(h) * TURN_RADIUS_M; val cy = p.y + side * cos(h) * TURN_RADIUS_M
        (0..6).map { k -> val a = h - side * Math.PI / 2 + side * Math.PI * k / 6; Point(cx + cos(a) * TURN_RADIUS_M, cy + sin(a) * TURN_RADIUS_M) }
            .zipWithNext().all { (a, b) -> safe(a, b) }
    }

    /** Paths of the plan that end near [left], nearest first: where the crossing passes may come in; the last path too. */
    private fun places(paths: List<List<Point>>, left: JtsGeometry): List<Int> =
        (paths.indices.map { i -> i to left.distance(disc(paths[i].last(), 0.01)) }.filter { it.second <= NEAR_M }.sortedBy { it.second }.take(PLACES_TRIED)
            .map { it.first } + paths.lastIndex).distinct()

    /** Parallel passes over [left] heading [degrees]; each one the longest straight piece of [where] over it. */
    private fun lines(left: JtsGeometry, where: JtsGeometry, degrees: Double, cutM: Double, overrunM: Double): List<List<Point>> {
        val angle = Math.toRadians(degrees); val ux = cos(angle); val uy = sin(angle)
        val across = left.coordinates.map { -it.x * uy + it.y * ux }; val low = across.min(); val width = across.max() - low
        val count = ceil((width - cutM) / (cutM * SPACING_SHARE)).toInt().coerceAtLeast(0) + 1
        val step = if (count == 1) 0.0 else (width - cutM) / (count - 1)
        val along = left.coordinates.map { it.x * ux + it.y * uy }; val from = along.min() - overrunM; val to = along.max() + overrunM
        return (0 until count).flatMap { k ->
            val o = if (count == 1) low + width / 2 else low + cutM / 2 + k * step
            fun at(s: Double) = Point(s * ux - o * uy, s * uy + o * ux)
            parts(where.intersection(line(listOf(at(from), at(to))))).filterIsInstance<LineString>().filter { it.length >= MIN_PASS_M }.mapNotNull { piece ->
                // Only as far as it mows something, plus the overrun.
                val gained = left.intersection(piece.buffer(cutM / 2, 2)); if (gained.area < 1e-4) return@mapNotNull null
                fun along(c: Coordinate) = c.x * ux + c.y * uy
                val s = piece.coordinates.map(::along); val g = gained.coordinates.map(::along)
                var a = maxOf(s.min(), g.min() - overrunM); var b = minOf(s.max(), g.max() + overrunM)
                if (b - a < MIN_PASS_M) { a = maxOf(s.min(), b - MIN_PASS_M); b = minOf(s.max(), a + MIN_PASS_M) }
                if (gained.area < MIN_M2_PER_M * (b - a)) null else gained.area to listOf(at(a), at(b))
            }
        }.sortedByDescending { it.first }.take(MAX_PASSES).map { it.second }
    }

    /**
     * [passes] from the end of [before], each time the nearest by a safe rolling curve; those without one are left out,
     * and so are the last ones until the plan's next path ([after]) is reached by a rolling curve too.
     */
    private fun ordered(passes: List<List<Point>>, before: List<Point>, after: List<Point>?, rolls: (List<Point>, List<Point>) -> Boolean): List<List<Point>> {
        val open = passes.toMutableList(); val out = ArrayList<List<Point>>(); var here = before
        while (open.isNotEmpty()) {
            val next = open.flatMap { p -> listOf(p to p, p to p.reversed()) }
                .mapNotNull { (p, way) -> RollingLink.paths(here.last(), direction(here), way[0], entry(way), SpotPickup.ORDER_RADIUS_M).firstOrNull()?.let { Triple(p, way, RollingLink.length(it)) } }
                .sortedBy { it.third }.firstOrNull { (_, way, _) -> rolls(here, way) } ?: break
            open.remove(next.first); out += next.second; here = next.second
        }
        while (after != null && out.isNotEmpty() && !rolls(out.last(), after)) out.removeAt(out.lastIndex)
        return out
    }

    private fun with(passes: List<List<Point>>, at: Int, request: PlanningRequest, preview: Preview): Preview {
        val zones = zones(request).map { it.id to polygon(it.points) }; val zoneOf = preview.cuttingPathZones
        val cell = (preview.runCellIds.maxOrNull() ?: -1) + 1
        return preview.copy(runs = preview.runs + passes, passes = preview.passes + passes, meters = preview.meters + passes.sumOf { it[0].distance(it[1]) },
            scheduledPaths = inserted(preview.cuttingPaths, at, passes),
            runCellIds = if (preview.runCellIds.size == preview.runs.size) preview.runCellIds + passes.map { cell } else preview.runCellIds,
            pathZoneIds = if (zoneOf == null) emptyList() else inserted(zoneOf, at, passes.map { p ->
                val middle = disc(Point((p[0].x + p[1].x) / 2, (p[0].y + p[1].y) / 2), 0.01); zones.minBy { it.second.distance(middle) }.first }))
    }

    private fun <T> inserted(list: List<T>, at: Int, more: List<T>): List<T> = list.take(at + 1) + more + list.drop(at + 1)
}
