package fr.luba.poc.simulation

import fr.luba.poc.map.CoverageMode
import fr.luba.poc.map.Geometry
import fr.luba.poc.map.Point
import fr.luba.poc.map.Preview
import fr.luba.poc.vision.WeedScan
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * "Seek weeds" mowing (user, 2026-12-06: "a new cutting mode where the mower tries to get tall weeds regardless of the
 * actual route planned, for example out front near the road there is a gravel area and all existing modes are
 * inefficient as the weeds are sparsely spread out"). Chosen with the user: scout, then visit; blades on throughout;
 * "anything sticking up" counts.
 *
 * 1. Scout ([SCOUT_LABEL]): Sweep passes [SCOUT_SPACING_M] apart, blades on, while the gateway's camera reports the green
 *    plants it sees ([WeedScan]); they gather in a [WeedMap].
 * 2. Visits ([VISIT_LABEL]): from where the scout ends, a short cut over each weed not driven over yet, in the order
 *    that drives least ([order]), joined by rolling curves. The camera keeps looking: up to [MAX_ROUNDS] rounds.
 * The robot goes home only once nothing is left (no return between the scout and the visits).
 */
object WeedSeek {
    /** [Preview.plannerLabel] of the scout and of the visit rounds: persisted with the checkpoints, not translated. */
    const val SCOUT_LABEL = "Weed scout"
    const val VISIT_LABEL = "Weed visits"
    /** Passes of the scout: the camera sees about ±1.5 m to the side at 1.5 m ahead. */
    const val SCOUT_SPACING_M = 2.5
    /** Perimeter loops of the scout: weeds gather along the edges. */
    const val SCOUT_LOOPS = 1
    const val MAX_ROUNDS = 3
    /** Sightings of one weed are merged within this distance (or its radius). */
    const val MERGE_M = 0.3
    /** A weed counts once seen on this many frames: one green frame can be a passing leaf or a reflection. */
    const val MIN_SIGHTINGS = 2
    /** The camera places a weed within about this share of its distance ([fr.luba.poc.vision.VisionGround]). */
    const val DISTANCE_ERROR = 0.3
    /** Shortest half length of a visit cut, beyond the weed's own radius. */
    const val MIN_HALF_CUT_M = 0.25
    const val MAX_HALF_CUT_M = 0.8
    /** Radius of the rolling curves used to cost the visit order ([RollingLink.RADII]). */
    private const val ORDER_RADIUS_M = 0.6

    fun isSeek(preview: Preview): Boolean = preview.plannerLabel == SCOUT_LABEL || preview.plannerLabel.startsWith(VISIT_LABEL)

    /** 0 for the scout, n for the n-th visit round. */
    fun round(preview: Preview): Int =
        if (preview.plannerLabel.startsWith(VISIT_LABEL)) preview.plannerLabel.substringAfterLast(' ').toIntOrNull() ?: 1 else 0

    fun visitLabel(round: Int) = "$VISIT_LABEL $round"

    /** Weed gathered from sightings: [at] weighted towards the closest ones, [bearingDeg] of the closest. */
    data class Spot(val at: Point, val radiusM: Double, val heightM: Double, val sightings: Int, val bestDistanceM: Double,
                    val bearingDeg: Double, val cut: Boolean = false, private val weight: Double = 0.0) {
        internal fun with(weed: WeedScan.Weed): Spot {
            val w = 1.0 / (weed.distanceM * weed.distanceM).coerceAtLeast(0.01)
            val total = weight + w
            val closer = weed.distanceM < bestDistanceM
            return copy(at = Point((at.x * weight + weed.at.x * w) / total, (at.y * weight + weed.at.y * w) / total),
                radiusM = maxOf(radiusM, weed.radiusM), heightM = maxOf(heightM, weed.heightM), sightings = sightings + 1,
                bestDistanceM = minOf(bestDistanceM, weed.distanceM), bearingDeg = if (closer) weed.bearingDeg else bearingDeg, weight = total)
        }

        companion object {
            fun of(weed: WeedScan.Weed) = Spot(weed.at, weed.radiusM, weed.heightM, 1, weed.distanceM, weed.bearingDeg,
                weight = 1.0 / (weed.distanceM * weed.distanceM).coerceAtLeast(0.01))
        }
    }

    /**
     * Weeds of one seek mowing, kept only inside [zones] and outside [noGo]. [minHeightM]: shorter green is ignored
     * (the cut height: below it the blades would not reach it anyway).
     */
    class WeedMap(private val zones: List<List<Point>>, private val noGo: List<List<Point>>, private val minHeightM: Double) {
        private val spots = ArrayList<Spot>()
        val all: List<Spot> @Synchronized get() = spots.toList()

        /** Adds the [weeds] of one batch; returns how many fell inside the zones. */
        @Synchronized fun add(weeds: List<WeedScan.Weed>): Int {
            var kept = 0
            for (weed in weeds) {
                if (weed.heightM < minHeightM) continue
                if (zones.none { Geometry.inside(weed.at, it) } || noGo.any { Geometry.inside(weed.at, it) }) continue
                kept++
                val i = spots.indices.filter { spots[it].at.distance(weed.at) <= maxOf(MERGE_M, spots[it].radiusM) }
                    .minByOrNull { spots[it].at.distance(weed.at) }
                if (i == null) spots += Spot.of(weed) else spots[i] = spots[i].with(weed).copy(cut = spots[i].cut)
            }
            return kept
        }

        /** Weeds the blades went over along [trail]: within [halfCutM] of the robot's path. */
        @Synchronized fun markCut(trail: List<Point>, halfCutM: Double) {
            if (trail.size < 2) return
            for (i in spots.indices) {
                val s = spots[i]
                if (!s.cut && trail.zipWithNext().any { (a, b) -> Geometry.distance(s.at, a, b) <= halfCutM }) spots[i] = s.copy(cut = true)
            }
        }

        /** Weeds seen often enough and not cut yet. */
        @Synchronized fun pending(): List<Spot> = spots.filter { !it.cut && it.sightings >= MIN_SIGHTINGS }
    }

    /**
     * Cut over [spot]: a straight pass through it along the direction it was seen in, long enough to cover the distance
     * error of the camera ([DISTANCE_ERROR]) and the weed's size, driven towards [towardsDeg] when given (either way
     * along the line). Clipped to what [safe] accepts around the weed; null when too little is left.
     */
    fun cut(spot: Spot, towardsDeg: Double?, safe: (Point, Point) -> Boolean): List<Point>? {
        val half = (MIN_HALF_CUT_M + spot.radiusM + DISTANCE_ERROR * spot.bestDistanceM).coerceAtMost(MAX_HALF_CUT_M)
        var h = spot.bearingDeg
        if (towardsDeg != null && abs(((towardsDeg - h) % 360 + 540) % 360 - 180) > 90) h += 180
        val r = Math.toRadians(h)
        fun at(d: Double) = Point(spot.at.x + d * cos(r), spot.at.y + d * sin(r))
        if (!safe(spot.at, spot.at)) return null
        // Largest safe stretch around the weed, in 5 cm steps each way.
        var back = 0.0
        while (back + 0.05 <= half && safe(at(-(back + 0.05)), spot.at)) back += 0.05
        var ahead = 0.0
        while (ahead + 0.05 <= half && safe(spot.at, at(ahead + 0.05))) ahead += 0.05
        if (back + ahead < 0.2) return null
        return listOf(at(-back), at(ahead))
    }

    /**
     * Visit order: from [start] heading [headingDeg], each time the weed whose cut is cheapest to reach by a rolling
     * curve, driven in the direction that turns least.
     */
    fun order(spots: List<Spot>, start: Point, headingDeg: Double, safe: (Point, Point) -> Boolean): List<List<Point>> {
        val left = spots.toMutableList()
        val cuts = ArrayList<List<Point>>()
        var here = start; var heading = headingDeg
        while (left.isNotEmpty()) {
            var best: Triple<Int, List<Point>, Double>? = null
            for ((i, spot) in left.withIndex()) {
                for (towards in listOf(spot.bearingDeg, spot.bearingDeg + 180)) {
                    val c = cut(spot, towards, safe) ?: continue
                    val cost = reach(here, heading, c[0], headingOf(c))
                    if (best == null || cost < best.third) best = Triple(i, c, cost)
                }
            }
            if (best == null) break
            val (i, c, _) = best
            cuts += c; left.removeAt(i)
            // Weeds this cut also goes over need no visit of their own.
            left.removeAll { Geometry.distance(it.at, c[0], c[1]) <= it.radiusM.coerceAtLeast(0.05) }
            here = c[1]; heading = headingOf(c)
        }
        return cuts
    }

    private fun headingOf(c: List<Point>) = Math.toDegrees(atan2(c[1].y - c[0].y, c[1].x - c[0].x))

    /** Length of the shortest rolling curve from a pose to another (no safety check: only to rank). */
    private fun reach(a: Point, ha: Double, b: Point, hb: Double): Double =
        if (a.distance(b) < 0.02) 0.0 else RollingLink.paths(a, ha, b, hb, ORDER_RADIUS_M).firstOrNull()?.let(RollingLink::length) ?: (a.distance(b) * 3)

    /** Preview of visit round [round]: the [cuts] as passes at the task height, joined by rolling curves, inside the scout's zones. */
    fun visitPreview(cuts: List<List<Point>>, scout: Preview, round: Int): Preview =
        Preview(cuts, cuts.sumOf { it[0].distance(it[1]) }, 0, 0, CoverageMode.LINES, zoneIds = scout.zoneIds,
            plannerLabel = visitLabel(round), rollingLinks = true)
}
