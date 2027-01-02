package fr.luba.poc.simulation

import fr.luba.poc.map.AreaIndex
import fr.luba.poc.map.Point
import fr.luba.poc.obstacles.RobotEnvelope
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.geom.GeometryFactory

/**
 * Runs through ground too narrow to pivot on, for the transits ([TrajectoryPlanner]). 2027-01-02, user: the
 * mower easily fits through a narrow part with 5 to 10 cm to spare, it only transits there; the problem is always when it
 * pivots. Its transits took a much longer way round instead.
 *
 * A run crosses such a part in one line, straight or with one bend of [MAX_BEND_DEGREES] at most, which the tracking
 * steers through without stopping ([PathFollower.PIVOT_ENTER_DEGREES]), both ends where the whole chassis can pivot inside the outlines, so
 * nothing turns in between; the centre stays at least [INSETS_M] inside the ground it may use.
 */
internal object NarrowRuns {
    /** Chassis corner accepted this far over the outline in a pivot at the end of a run: less than the room beyond it (m). */
    const val PIVOT_OVER_M = 0.05
    /** Centre this far inside the ground it may use: the first of these that leaves a line (m). */
    private val INSETS_M = listOf(0.15, 0.10, 0.06, 0.04, 0.02)
    /** Ends looked for this far into the wide ground on each side (m), every [STEP_M], at most [MAX_ENDS] a side. */
    const val END_REACH_M = 0.8
    const val STEP_M = 0.1
    const val MAX_ENDS = 120
    /** Longest run (m). */
    const val MAX_LENGTH_M = 8.0
    /** Smallest narrow part looked at (m² of robot centres). */
    private const val MIN_AREA_M2 = 0.01

    /** Bend steered through while rolling (degrees). */
    const val MAX_BEND_DEGREES = 12.0
    /** Places tried for the bend: every [BEND_STEP_M], at most [MAX_BENDS]. */
    private const val BEND_STEP_M = 0.05
    private const val MAX_BENDS = 400

    /** [path]: two points, or three with the bend. */
    data class Run(val path: List<Point>) { val length: Double get() = path.zipWithNext().sumOf { (a, b) -> a.distance(b) } }

    private val factory = GeometryFactory()
    private fun parts(g: Geometry) = (0 until g.numGeometries).map { g.getGeometryN(it) }.filter { !it.isEmpty }

    /** Runs of [free] (robot centres) where [ground] (zones less the exclusions) is too narrow to pivot; deterministic. */
    fun of(ground: Geometry, free: Geometry, robot: RobotEnvelope): List<Run> = try {
        val turning = ground.buffer(-(robot.turnClearanceM - PIVOT_OVER_M), 8).intersection(free)
        if (turning.isEmpty) emptyList() else {
            val inside = INSETS_M.map { inset -> free.buffer(-inset, 4) }.filter { !it.isEmpty }.map { AreaIndex(it, 0.00001) }
            val turnIndex = AreaIndex(turning, 0.00001)
            // What a centre turning there cannot reach back to: the border strip along wide ground is not a narrow part.
            val strip = (robot.turnClearanceM - PIVOT_OVER_M - robot.halfWidthM) * 1.05
            parts(free.difference(turning.buffer(strip, 8))).filter { it.area >= MIN_AREA_M2 }
                .sortedWith(compareBy({ it.centroid.x }, { it.centroid.y })).flatMap { narrow ->
                    val mouths = parts(narrow.buffer(strip * 1.1, 4).intersection(turning)).filter { it.area > 1e-5 }.map { ends(it, turning, turnIndex) }
                    val bends by lazy { bends(narrow) }
                    mouths.indices.flatMap { i -> (i + 1 until mouths.size).mapNotNull { j -> best(mouths[i], mouths[j], inside) { bends } } }
                }
        }
    } catch (_: RuntimeException) { emptyList() } // Degenerate geometry: no run, the usual transits stay.

    /** Points of [turning] within [END_REACH_M] of a [mouth], on a fixed grid. */
    private fun ends(mouth: Geometry, turning: Geometry, index: AreaIndex): List<Point> {
        val near = mouth.buffer(END_REACH_M, 4).intersection(turning)
        // The piece of ground at this mouth only, not one across a wall.
        val piece = parts(near).filter { it.distance(mouth) < 0.01 }
        val box = mouth.buffer(END_REACH_M, 4).envelopeInternal
        val out = ArrayList<Pair<Double, Point>>()
        for (i in floor(box.minX / STEP_M).toInt()..ceil(box.maxX / STEP_M).toInt()) for (j in floor(box.minY / STEP_M).toInt()..ceil(box.maxY / STEP_M).toInt()) {
            val p = Point(i * STEP_M, j * STEP_M)
            if (!index.covers(p)) continue
            val at = factory.createPoint(Coordinate(p.x, p.y))
            if (piece.any { it.distance(at) < 1e-9 }) out += at.distance(mouth) to p
        }
        return out.sortedWith(compareBy({ it.first }, { it.second.x }, { it.second.y })).take(MAX_ENDS).map { it.second }
    }

    /** Places for a bend inside [narrow], on a fixed grid; none in a part too large for [MAX_BENDS]. */
    private fun bends(narrow: Geometry): List<Point> {
        val index = AreaIndex(narrow, 0.00001); val box = narrow.envelopeInternal
        if (narrow.area > MAX_BENDS * BEND_STEP_M * BEND_STEP_M) return emptyList()
        return (floor(box.minX / BEND_STEP_M).toInt()..ceil(box.maxX / BEND_STEP_M).toInt()).flatMap { i ->
            (floor(box.minY / BEND_STEP_M).toInt()..ceil(box.maxY / BEND_STEP_M).toInt()).map { j -> Point(i * BEND_STEP_M, j * BEND_STEP_M) } }.filter(index::covers)
    }

    /** Line between two mouths at the largest inset that has one: the shortest straight one, else the one that bends least. */
    private fun best(from: List<Point>, to: List<Point>, inside: List<AreaIndex>, bends: () -> List<Point>): Run? {
        val pairs = from.flatMap { a -> to.map { b -> Run(listOf(a, b)) } }.filter { it.length in 0.05..MAX_LENGTH_M }.sortedBy { it.length }
        return inside.firstNotNullOfOrNull { area ->
            pairs.firstOrNull { area.covers(it.path[0], it.path[1]) } ?: bends().flatMap { m ->
                val before = from.filter { area.covers(it, m) }; if (before.isEmpty()) return@flatMap emptyList()
                val after = to.filter { area.covers(m, it) }
                before.flatMap { a -> after.map { b -> bendDegrees(a, m, b) to Run(listOf(a, m, b)) } }
            }.filter { (bend, run) -> bend <= MAX_BEND_DEGREES && run.length <= MAX_LENGTH_M }.minWithOrNull(compareBy({ it.first }, { it.second.length }))?.second
        }
    }

    private fun bendDegrees(a: Point, m: Point, b: Point): Double {
        val turn = Math.toDegrees(atan2(b.y - m.y, b.x - m.x) - atan2(m.y - a.y, m.x - a.x))
        return abs((turn + 540) % 360 - 180)
    }
}
