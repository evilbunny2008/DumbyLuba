package fr.luba.poc.simulation

import fr.luba.poc.map.AreaIndex
import fr.luba.poc.map.Point
import java.util.PriorityQueue
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import org.locationtech.jts.geom.Envelope
import org.locationtech.jts.geom.Geometry

/**
 * Transits of a robot with front casters kept off the outlines, on a grid of the centre's safe surface.
 *
 * 2026-12-10, user: the transits still ran too close to the edges and the casters took the robot over them far too
 * easily; space between the route and the edge matters more than a few extra metres. A replay of the planned mission
 * showed the base ↔ area transits with the chassis side 0 to 16 cm from the outline over about 27 m each way, where
 * 0.5 to 1.7 m of room was available: through a narrow part the preferred surfaces ([PreferredArea]) fall back to the
 * shortest path, which hugs one side.
 *
 * Every step of a route costs its length × [weight] of the centre's clearance from the drawn outline: 1 at
 * [targetM] or more, up to 1 + [EDGE_PENALTY] against the outline, so that a metre along the edge is worth several
 * metres of detour and a narrow part is crossed through its middle. Bands to keep away from (DANGER, WALL) cost more
 * again. Only a guide: the result is checked like any transit ([TrajectoryPlanner] safe segments and envelope).
 */
internal class ClearanceRoutes private constructor(
    private val x0: Double, private val y0: Double, private val res: Double,
    private val nx: Int, private val ny: Int,
    /** Clearance of each free cell's centre from the drawn outline (m); negative = not free. */
    private val clearance: FloatArray,
    /** Extra weight factor of each cell (bands kept away from); 1 elsewhere. */
    private val extra: FloatArray,
    private val targetM: Double, private val floorM: Double) {

    fun weight(c: Double): Double {
        if (c >= targetM) return 1.0
        val r = ((targetM - max(c, floorM)) / (targetM - floorM)).coerceIn(0.0, 1.0)
        return 1.0 + EDGE_PENALTY * r * r
    }

    private fun cell(p: Point): Int {
        val i = floor((p.x - x0) / res).toInt(); val j = floor((p.y - y0) / res).toInt()
        return if (i in 0 until nx && j in 0 until ny) j * nx + i else -1
    }
    private fun centre(k: Int) = Point(x0 + (k % nx + 0.5) * res, y0 + (k / nx + 0.5) * res)
    private fun cellWeight(k: Int): Double = if (k < 0 || clearance[k] < 0) 1.0 + EDGE_PENALTY else weight(clearance[k].toDouble()) * extra[k]

    /** Cost of a polyline: length × weight sampled every grid step. */
    fun cost(path: List<Point>): Double = path.zipWithNext().sumOf { (a, b) -> segmentCost(a, b) }
    private fun segmentCost(a: Point, b: Point): Double {
        val length = a.distance(b)
        if (length < 1e-9) return 0.0
        val n = max(1, ceil(length / res).toInt())
        var sum = 0.0
        for (s in 0 until n) {
            val t = (s + 0.5) / n
            sum += cellWeight(cell(Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)))
        }
        return sum * length / n
    }

    /**
     * Least-cost route from [start] to [end] through the free cells, string-pulled where a straight segment is safe
     * ([safe]) and costs no more than the cells it replaces; null when the ends cannot be attached or are not connected.
     */
    fun between(start: Point, end: Point, safe: (Point, Point) -> Boolean): List<Point>? {
        val s = attach(start, safe) ?: return null
        val t = attach(end, safe) ?: return null
        val cells = search(s, t, end) ?: return null
        val raw = listOf(start) + cells.map(::centre) + end
        return pull(raw, safe)
    }

    private fun attach(p: Point, safe: (Point, Point) -> Boolean): Int? {
        val k = cell(p)
        if (k >= 0 && clearance[k] >= 0 && safe(p, centre(k))) return k
        val ci = floor((p.x - x0) / res).toInt(); val cj = floor((p.y - y0) / res).toInt()
        val reach = ceil(ATTACH_M / res).toInt()
        var best: Int? = null; var bestD = Double.POSITIVE_INFINITY
        for (dj in -reach..reach) for (di in -reach..reach) {
            val i = ci + di; val j = cj + dj
            if (i !in 0 until nx || j !in 0 until ny) continue
            val q = j * nx + i
            if (clearance[q] < 0) continue
            val d = centre(q).distance(p)
            if (d < bestD && d <= ATTACH_M && safe(p, centre(q))) { best = q; bestD = d }
        }
        return best
    }

    private fun search(s: Int, t: Int, goal: Point): List<Int>? {
        val g = DoubleArray(nx * ny) { Double.POSITIVE_INFINITY }
        val from = IntArray(nx * ny) { -1 }
        val closed = BooleanArray(nx * ny)
        val open = PriorityQueue<DoubleArray>(compareBy { it[0] })
        g[s] = 0.0
        open.add(doubleArrayOf(centre(s).distance(goal), s.toDouble()))
        while (open.isNotEmpty()) {
            val k = open.remove()[1].toInt()
            if (closed[k]) continue
            if (k == t) break
            closed[k] = true
            val i = k % nx; val j = k / nx
            val wk = cellWeight(k)
            for (dj in -1..1) for (di in -1..1) {
                if (di == 0 && dj == 0) continue
                val a = i + di; val b = j + dj
                if (a !in 0 until nx || b !in 0 until ny) continue
                val q = b * nx + a
                if (closed[q] || clearance[q] < 0) continue
                // Diagonal only between two free cells: no corner cutting.
                if (di != 0 && dj != 0 && (clearance[j * nx + a] < 0 || clearance[b * nx + i] < 0)) continue
                val step = if (di != 0 && dj != 0) res * SQRT2 else res
                val ng = g[k] + step * (wk + cellWeight(q)) / 2
                if (ng < g[q]) {
                    g[q] = ng; from[q] = k
                    open.add(doubleArrayOf(ng + centre(q).distance(goal), q.toDouble()))
                }
            }
        }
        if (g[t].isInfinite()) return null
        val cells = ArrayList<Int>()
        var k = t
        while (k != -1) { cells.add(k); if (k == s) break; k = from[k] }
        return cells.asReversed()
    }

    /** Greedy string pulling: from each kept vertex, the furthest vertex reachable by a safe segment no costlier than the path. */
    private fun pull(raw: List<Point>, safe: (Point, Point) -> Boolean): List<Point> {
        val prefix = DoubleArray(raw.size)
        for (k in 1 until raw.size) prefix[k] = prefix[k - 1] + segmentCost(raw[k - 1], raw[k])
        val out = arrayListOf(raw[0])
        var i = 0
        while (i < raw.size - 1) {
            var best = i + 1
            var j = i + 2
            var misses = 0
            while (j < raw.size && misses < PULL_LOOKAHEAD) {
                if (segmentCost(raw[i], raw[j]) <= prefix[j] - prefix[i] + 1e-6 && safe(raw[i], raw[j])) { best = j; misses = 0 } else misses++
                j++
            }
            out.add(raw[best])
            i = best
        }
        return out
    }

    companion object {
        /** Weight added against the outline: a metre there costs this many extra metres. */
        const val EDGE_PENALTY = 4.0
        /** Weight factor inside a DANGER band, and inside a WALL band. */
        const val DANGER_FACTOR = 20.0f
        const val WALL_FACTOR = 3.0f
        private const val SQRT2 = 1.4142135623730951
        private const val ATTACH_M = 0.35
        /** Vertices tried past a failed shortcut before keeping the last good one. */
        private const val PULL_LOOKAHEAD = 12
        /** Largest grid built (cells): coarser steps beyond. */
        private const val MAX_CELLS = 1_500_000
        const val STEP_M = 0.1

        /**
         * Grid of [free] (safe surface of the robot centre) with each cell's clearance from the outline of [drawn]
         * (8-neighbour chamfer distance transform, a few per cent over the exact distance), [bands] costing their
         * factor more. Null if degenerate.
         */
        fun build(drawn: Geometry, free: Geometry, targetM: Double, floorM: Double,
                  bands: List<Pair<Geometry, Float>> = emptyList()): ClearanceRoutes? = try {
            // Grid over the outline, one cell beyond it: the cells outside the outline give the clearance its zero.
            val env = Envelope(drawn.envelopeInternal).apply { expandToInclude(free.envelopeInternal) }
            if (env.isNull || free.isEmpty) null else {
                val res = max(STEP_M, sqrt(env.width * env.height / MAX_CELLS))
                val x0 = env.minX - res; val y0 = env.minY - res
                val nx = ceil(env.width / res).toInt() + 3; val ny = ceil(env.height / res).toInt() + 3
                val drawnIndex = AreaIndex(drawn, 0.0); val freeIndex = AreaIndex(free, 0.0)
                val dist = FloatArray(nx * ny)
                val freeMask = BooleanArray(nx * ny)
                for (j in 0 until ny) for (i in 0 until nx) {
                    val p = Point(x0 + (i + 0.5) * res, y0 + (j + 0.5) * res)
                    val k = j * nx + i
                    dist[k] = if (drawnIndex.covers(p)) Float.MAX_VALUE else 0f
                    freeMask[k] = freeIndex.covers(p)
                }
                chamfer(dist, nx, ny, res.toFloat())
                val bandIndex = bands.map { (g, f) -> AreaIndex(g, 0.0) to f }
                val extra = FloatArray(nx * ny) { 1f }
                val clearance = FloatArray(nx * ny) { k ->
                    if (!freeMask[k]) -1f else {
                        if (bandIndex.isNotEmpty()) {
                            val p = Point(x0 + (k % nx + 0.5) * res, y0 + (k / nx + 0.5) * res)
                            bandIndex.forEach { (index, f) -> if (index.covers(p)) extra[k] = max(extra[k], f) }
                        }
                        // Distance to the outline: from the cell centre, half a cell less than to the nearest outside cell's centre.
                        max(0f, dist[k] - res.toFloat() / 2)
                    }
                }
                ClearanceRoutes(x0, y0, res, nx, ny, clearance, extra, targetM, min(floorM, targetM - 0.01))
            }
        } catch (_: RuntimeException) { null }

        private fun chamfer(d: FloatArray, nx: Int, ny: Int, res: Float) {
            val diag = res * SQRT2.toFloat()
            for (j in 0 until ny) for (i in 0 until nx) {
                val k = j * nx + i
                if (d[k] == 0f) continue
                var v = d[k]
                if (i > 0) v = min(v, d[k - 1] + res)
                if (j > 0) {
                    v = min(v, d[k - nx] + res)
                    if (i > 0) v = min(v, d[k - nx - 1] + diag)
                    if (i < nx - 1) v = min(v, d[k - nx + 1] + diag)
                }
                d[k] = v
            }
            for (j in ny - 1 downTo 0) for (i in nx - 1 downTo 0) {
                val k = j * nx + i
                if (d[k] == 0f) continue
                var v = d[k]
                if (i < nx - 1) v = min(v, d[k + 1] + res)
                if (j < ny - 1) {
                    v = min(v, d[k + nx] + res)
                    if (i < nx - 1) v = min(v, d[k + nx + 1] + diag)
                    if (i > 0) v = min(v, d[k + nx - 1] + diag)
                }
                d[k] = v
            }
        }

    }
}
