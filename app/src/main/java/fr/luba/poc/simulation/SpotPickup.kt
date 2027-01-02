package fr.luba.poc.simulation

import fr.luba.poc.history.CoverageGap
import fr.luba.poc.map.CoverageMode
import fr.luba.poc.map.Point
import fr.luba.poc.map.Preview
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.locationtech.jts.algorithm.MinimumDiameter
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Geometry as JtsGeometry
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.LineString

/**
 * Missed spots picked up at the end of a mowing (2026-12-15, user: once the mowing is complete, the robot should go
 * over as many of the missed spots as it can for the least battery). Cheap on purpose: no new coverage planning.
 *
 * 1. The mowing ends in the field, like a "Seek weeds" round ([endsInField]): no return between the last pass and the
 *    pickup.
 * 2. Its real coverage gives the gaps ([fr.luba.poc.history.CoverageMap.gaps]). Each gap gets a few straight passes
 *    along its long side ([passes]), each one checked on the safe surface.
 * 3. From where the robot stands, the pass that mows the most area per metre driven (rolling curve to reach it plus the
 *    pass itself) is taken next, until the battery budget is spent or nothing left is worth
 *    [MIN_M2_PER_M] ([plan]).
 * 4. The passes are mowed in that order with the Sweep joins (rolling curves, no pivot in place: [SweepJoins]), then
 *    the robot goes home.
 */
object SpotPickup {
    /** [Preview.plannerLabel] of the pickup route: persisted with the checkpoints, not translated. */
    const val LABEL = "Missed spots"
    /** Area mowed per metre driven below which a spot is not worth the battery (m² per m). */
    const val MIN_M2_PER_M = 0.02
    /** Driving of the pickup at most, whatever the battery (m). */
    const val MAX_DRIVE_M = 200.0
    /** Without a battery measure: this much driving at most (m). */
    const val UNMEASURED_DRIVE_M = 60.0
    /** Passes per gap at most: a wider gap is left to a new mowing. */
    const val MAX_PASSES_PER_GAP = 4
    /** Shortest pass kept (m). */
    const val MIN_PASS_M = 0.3
    /** A pass runs this far into the mowed grass at both ends of the gap (m). */
    const val OVERRUN_M = 0.15
    /** Spacing of the passes over a gap, as a share of the cut width. */
    const val SPACING_SHARE = 0.8
    /** Radius of the rolling curves used to cost the order ([RollingLink.RADII], as [WeedSeek]). */
    internal const val ORDER_RADIUS_M = 0.6

    /** Passes tried one by one once their route together is refused ([prepared]). */
    const val MAX_PREPARED = 12

    private val factory = GeometryFactory()

    data class Pass(val points: List<Point>, val areaM2: Double, val gap: Int) {
        val meters: Double get() = points[0].distance(points[1])
    }

    /** One pass of the pickup: [cut] as driven, [areaM2] it mows, [driveM] with the curve to it, over gap [gap]. */
    data class Step(val cut: List<Point>, val areaM2: Double, val driveM: Double, val gap: Int)

    /** Pickup chosen: [steps] in order, out of [gapsFound] gaps of [gapsM2]. */
    data class Plan(val steps: List<Step>, val gapsFound: Int, val gapsM2: Double) {
        val cuts: List<List<Point>> get() = steps.map { it.cut }
        val areaM2: Double get() = steps.sumOf { it.areaM2 }
        val driveM: Double get() = steps.sumOf { it.driveM }
        /** Gaps visited. */
        val gaps: Int get() = steps.map { it.gap }.distinct().size
        /** Only the passes [kept] ([prepared]). */
        fun only(kept: List<List<Point>>): Plan = copy(steps = steps.filter { it.cut in kept })
    }

    fun isPickup(preview: Preview): Boolean = preview.plannerLabel == LABEL

    /** A mowing that ends in the field so its missed spots can be picked up before going home. */
    fun endsInField(preview: Preview): Boolean =
        SmartFeatures.spotPickup && !preview.mode.isSurvey && !WeedSeek.isSeek(preview) && !isPickup(preview) && !preview.localOnly

    /**
     * Straight passes over [gap] along its long side, [spacingM] apart (at most [MAX_PASSES_PER_GAP]), each one
     * running [OVERRUN_M] into the mowed grass and shortened until [safe] accepts it.
     */
    fun passes(gap: CoverageGap, index: Int, spacingM: Double, cutWidthM: Double, safe: (Point, Point) -> Boolean): List<Pass> {
        val area = gap.area.takeUnless { it.isEmpty } ?: return emptyList()
        val rectangle = MinimumDiameter(area).minimumRectangle.coordinates
        if (rectangle.size < 4) return emptyList()
        val a = rectangle[0]; val b = rectangle[1]; val c = rectangle[2]
        val ab = hypot(b.x - a.x, b.y - a.y); val bc = hypot(c.x - b.x, c.y - b.y)
        val (along, across) = if (ab >= bc) Pair(Pair(b.x - a.x, b.y - a.y), Pair(c.x - b.x, c.y - b.y)) else Pair(Pair(c.x - b.x, c.y - b.y), Pair(b.x - a.x, b.y - a.y))
        val length = maxOf(ab, bc); val width = minOf(ab, bc)
        val angle = atan2(along.second, along.first)
        val ux = cos(angle); val uy = sin(angle)
        val acrossLength = hypot(across.first, across.second).takeIf { it > 1e-9 } ?: 1.0
        val vx = across.first / acrossLength; val vy = across.second / acrossLength
        val cx = (a.x + c.x) / 2; val cy = (a.y + c.y) / 2
        val count = ceil(width / spacingM).toInt().coerceIn(1, MAX_PASSES_PER_GAP)
        if (width > spacingM * MAX_PASSES_PER_GAP + cutWidthM) return emptyList()
        val reach = area.buffer(OVERRUN_M)
        val half = length / 2 + OVERRUN_M + 0.5
        return (0 until count).mapNotNull { k ->
            val offset = (k - (count - 1) / 2.0) * spacingM
            val ox = cx + vx * offset; val oy = cy + vy * offset
            val line = factory.createLineString(arrayOf(Coordinate(ox - ux * half, oy - uy * half), Coordinate(ox + ux * half, oy + uy * half)))
            val piece = longest(reach.intersection(line)) ?: return@mapNotNull null
            val p0 = Point(piece.getCoordinateN(0).x, piece.getCoordinateN(0).y)
            val p1 = Point(piece.getCoordinateN(piece.numPoints - 1).x, piece.getCoordinateN(piece.numPoints - 1).y)
            val kept = shortenedUntilSafe(p0, p1, safe) ?: return@mapNotNull null
            val swath = factory.createLineString(kept.map { Coordinate(it.x, it.y) }.toTypedArray()).buffer(cutWidthM / 2)
            val mowed = runCatching { area.intersection(swath).area }.getOrDefault(0.0)
            if (mowed <= 1e-4) null else Pass(kept, mowed, index)
        }
    }

    /** Longest straight piece of a clipped line. */
    private fun longest(g: JtsGeometry): LineString? =
        (0 until g.numGeometries).mapNotNull { g.getGeometryN(it) as? LineString }.filter { it.numPoints >= 2 }.maxByOrNull { it.length }

    /** [a]–[b] shortened by 5 cm steps at both ends until [safe] accepts it; null below [MIN_PASS_M]. */
    private fun shortenedUntilSafe(a: Point, b: Point, safe: (Point, Point) -> Boolean): List<Point>? {
        val total = a.distance(b)
        if (total < MIN_PASS_M) return null
        val ux = (b.x - a.x) / total; val uy = (b.y - a.y) / total
        var trim = 0.0
        while (total - 2 * trim >= MIN_PASS_M) {
            val s = Point(a.x + ux * trim, a.y + uy * trim); val e = Point(b.x - ux * trim, b.y - uy * trim)
            if (safe(s, e)) return listOf(s, e)
            trim += 0.05
        }
        return null
    }

    /**
     * Order of the pickup from [start] heading [headingDeg]: each time the pass with the most area per metre driven
     * (rolling curve to it plus the pass, driven the way that turns least), while the driving stays within [budgetM] and
     * the pass is worth [MIN_M2_PER_M].
     */
    fun plan(gaps: List<CoverageGap>, start: Point, headingDeg: Double, budgetM: Double, spacingM: Double, cutWidthM: Double,
             safe: (Point, Point) -> Boolean): Plan {
        val left = gaps.flatMapIndexed { i, gap -> passes(gap, i, spacingM, cutWidthM, safe) }.toMutableList()
        val steps = ArrayList<Step>()
        var here = start; var heading = headingDeg
        var driven = 0.0
        while (left.isNotEmpty()) {
            var best: Triple<Int, List<Point>, Double>? = null
            var bestDensity = 0.0
            for ((i, pass) in left.withIndex()) for (cut in listOf(pass.points, pass.points.reversed())) {
                val cost = reach(here, heading, cut[0], headingOf(cut)) + pass.meters
                if (driven + cost > budgetM) continue
                val density = pass.areaM2 / cost.coerceAtLeast(0.1)
                if (density > bestDensity) { bestDensity = density; best = Triple(i, cut, cost) }
            }
            if (best == null || bestDensity < MIN_M2_PER_M) break
            val (i, cut, cost) = best
            val pass = left.removeAt(i)
            steps += Step(cut, pass.areaM2, cost, pass.gap); driven += cost
            here = cut[1]; heading = headingOf(cut)
        }
        return Plan(steps, gaps.size, gaps.sumOf { it.areaM2 })
    }

    /**
     * Driving the battery allows: what is left above the return from here plus the reserve ([returnNeedPercent],
     * [reservePercent]), at [percentPerMeter] per metre of mowing; [UNMEASURED_DRIVE_M] without a measure.
     */
    fun budgetM(battery: Int?, returnNeedPercent: Double?, reservePercent: Int, lowPercent: Int, percentPerMeter: Double?): Double {
        if (battery == null) return UNMEASURED_DRIVE_M
        // Unknown return cost: the low threshold and the reserve still have to be left.
        val spare = battery - maxOf(lowPercent.toDouble(), (returnNeedPercent ?: 0.0) + reservePercent)
        if (spare <= 0.0) return 0.0
        if (percentPerMeter == null || !(percentPerMeter > 0)) return UNMEASURED_DRIVE_M
        return (spare / percentPerMeter).coerceIn(0.0, MAX_DRIVE_M)
    }

    /**
     * Route of the pickup made by [prepare], and the passes it mows. 2027-01-02: one pass the robot could not get to cost
     * the whole pickup, and it went home past the spots it could reach. When all the [cuts] together are refused, they are
     * added one at a time, in their order, and those refused are left out ([MAX_PREPARED] tried at most). Throws the first
     * failure when none can be mowed.
     */
    fun <T> prepared(cuts: List<List<Point>>, prepare: (List<List<Point>>) -> T): Pair<List<List<Point>>, T> {
        val all = runCatching { prepare(cuts) }
        all.getOrNull()?.let { return cuts to it }
        var kept: Pair<List<List<Point>>, T>? = null
        if (cuts.size > 1) for (cut in cuts.take(MAX_PREPARED)) {
            val tried = kept?.first.orEmpty() + listOf(cut)
            runCatching { prepare(tried) }.onSuccess { kept = tried to it }
        }
        return kept ?: throw requireNotNull(all.exceptionOrNull())
    }

    /**
     * Pickup refused in Sweep when its [mission] from [heading] turns in place on the way to a pass, between two, or more often on
     * the way home than going home at once ([home]). 2027-01-02: the passes in a corner were reached and left by pivots.
     */
    fun requireRolling(mission: MissionEdges, heading: Double, home: List<SimEdge>) {
        val mowing = mission.edges.take(mission.mowingTo)
        require(pivots(mowing, heading) == 0) { "Missed spot only reached by a pivot" }
        val back = mission.edges.drop((mission.mowingTo - 1).coerceAtLeast(0))
        require(pivots(back, back.firstOrNull()?.let(::directionOf) ?: heading) <= pivots(home, heading)) { "Missed spot only left by a pivot" }
    }

    /** Turns in place of [path] started heading [heading]. */
    internal fun pivots(path: List<SimEdge>, heading: Double): Int = (listOf(heading) + path.filter { it.meters > 1e-6 }.map(::directionOf))
        .zipWithNext().count { (a, b) -> abs(((b - a) % 360 + 540) % 360 - 180) > PathFollower.CORNER_DEGREES }
    private fun directionOf(e: SimEdge) = Math.toDegrees(atan2(e.b.y - e.a.y, e.b.x - e.a.x))

    /** Preview of the pickup: the [cuts] as passes joined by rolling curves, inside the mowing's zones. */
    fun preview(cuts: List<List<Point>>, mowing: Preview): Preview =
        Preview(cuts, cuts.sumOf { it[0].distance(it[1]) }, 0, 0, CoverageMode.LINES, zoneIds = mowing.zoneIds,
            plannerLabel = LABEL, rollingLinks = true)

    private fun headingOf(c: List<Point>) = Math.toDegrees(atan2(c[1].y - c[0].y, c[1].x - c[0].x))

    /** Length of the shortest rolling curve from a pose to another (no safety check: only to rank). */
    private fun reach(a: Point, ha: Double, b: Point, hb: Double): Double =
        if (a.distance(b) < 0.02) 0.0 else RollingLink.paths(a, ha, b, hb, ORDER_RADIUS_M).firstOrNull()?.let(RollingLink::length) ?: (a.distance(b) * 3)
}
