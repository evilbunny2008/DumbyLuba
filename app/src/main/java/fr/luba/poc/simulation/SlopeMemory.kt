package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min

/**
 * Sideways slip of the robot while driving straight, remembered by place ([CELL_M] cells) as a world vector: the share
 * of the distance driven that the slope pushes the robot sideways (sin of the slip angle), pointing downhill.
 *
 * 2026-12-10, user: the app needs to compensate better on slopes and turn uphill, more for steeper slopes; with no
 * compensation the mower ran into the fence, and kept going into it. The slope trim of a straight line
 * ([PathFollower.SLOPE_TRIM_M]) started from zero at every pass and took metres to build up: short passes on the slope
 * by the footpath never got any, and the mower drifted downhill onto the outline. Each line now starts from the slip
 * remembered where the robot is ([PathFollower.slope]), uphill by as much as the slope needs; the trim corrects the rest.
 *
 * A line only shows the slip across it, so each line moves the cells it drove through towards what it measured
 * across its own direction ([commit], at the end of the line: within a line the remembered part does not change under
 * the trim). Lines in several directions fill in the whole vector; passes both ways along the same line agree.
 *
 * The same cells also keep the trim the lines needed beyond that slip ([trim], [observeTrim]). 2026-12-13, by the fence
 * along the footpath: the robot yawed downhill harder than its heading loop could hold, so the fused heading followed
 * the direction of travel and the measured slip stayed near 0.04 while the line needed 10°+ of trim; that trim was built
 * up again from zero on every pass (2.5° per metre) and the pass ended at the fence before it was enough.
 */
class SlopeMemory {
    companion object {
        const val CELL_M = 1.0
        /** Share of the gap to the measured slip closed per metre driven in a cell, at most [MAX_STEP] per line. */
        const val LEARN_PER_M = 0.5
        const val MAX_STEP = 0.7
        /** Slip kept at most (sin 25°): beyond, the robot is sliding rather than crabbing. */
        const val MAX_RATIO = 0.42
        /** Weight of the eight neighbouring cells in [slip]. */
        const val NEIGHBOR_WEIGHT = 0.5
        /** Metres driven in a cell (with its neighbours) before its slip is used. */
        const val MIN_METRES = 0.5
        /** Trim seeded at most (°): the line's own integrator does the rest. */
        const val MAX_TRIM_SEED_DEGREES = 15.0
        private fun key(i: Int, j: Int) = (i.toLong() shl 32) or (j.toLong() and 0xffffffffL)
        fun cellOf(v: Double) = floor(v / CELL_M).toInt()
    }

    private class Cell(var sx: Double, var sy: Double, var metres: Double, var tx: Double = 0.0, var ty: Double = 0.0, var trimMetres: Double = 0.0)
    private val cells = HashMap<Long, Cell>()
    private class Sample(val i: Int, val j: Int, val nx: Double, val ny: Double, val observed: Double, val metres: Double)
    private val pending = ArrayList<Sample>()
    private val pendingTrim = ArrayList<Sample>()

    val isEmpty get() = cells.isEmpty()

    /**
     * Cells as JSON, for the gateway to keep across restarts ([fr.luba.poc.autonomy.SlopeStateStore]). 2026-12-12: the
     * memory lived only in the gateway app, and three installs in an evening sent the mower back to the slope by the
     * footpath knowing nothing about it each time.
     */
    @Synchronized
    fun toJson(): org.json.JSONObject {
        val array = org.json.JSONArray()
        cells.forEach { (k, c) -> array.put(org.json.JSONObject().put("i", (k shr 32).toInt()).put("j", k.toInt())
            .put("sx", c.sx).put("sy", c.sy).put("m", c.metres)
            .also { o -> if (c.trimMetres > 0) o.put("tx", c.tx).put("ty", c.ty).put("tm", c.trimMetres) }) }
        return org.json.JSONObject().put("version", 1).put("cells", array)
    }

    /** Cells of [json] ([toJson]) in place of the current ones; invalid entries skipped. */
    @Synchronized
    fun restore(json: org.json.JSONObject) {
        if (json.optInt("version") != 1) return
        val array = json.optJSONArray("cells") ?: return
        cells.clear(); pending.clear(); pendingTrim.clear()
        for (n in 0 until array.length()) {
            val o = array.optJSONObject(n) ?: continue
            val sx = o.optDouble("sx"); val sy = o.optDouble("sy"); val m = o.optDouble("m")
            val tx = o.optDouble("tx", 0.0); val ty = o.optDouble("ty", 0.0); val tm = o.optDouble("tm", 0.0)
            if (!(sx.isFinite() && sy.isFinite() && m.isFinite() && m >= 0 && hypot(sx, sy) <= MAX_RATIO + 1e-9)) continue
            val trimOk = tx.isFinite() && ty.isFinite() && tm.isFinite() && tm >= 0 && hypot(tx, ty) <= MAX_RATIO + 1e-9
            if (m <= 0 && !(trimOk && tm > 0)) continue
            cells[key(o.optInt("i"), o.optInt("j"))] = if (trimOk) Cell(sx, sy, m, tx, ty, tm) else Cell(sx, sy, m)
        }
    }

    /** Remembered slip at [p] (world vector, share of the distance driven), or null without enough driving there. */
    @Synchronized
    fun slip(p: Point): Point? = around(p, { it.metres }, { it.sx }, { it.sy })

    /**
     * Remembered trim at [p] (world vector, sine of the trim: positive along a line's left normal turns it right), or
     * null without enough lines there.
     */
    @Synchronized
    fun trim(p: Point): Point? = around(p, { it.trimMetres }, { it.tx }, { it.ty })

    private fun around(p: Point, metresOf: (Cell) -> Double, xOf: (Cell) -> Double, yOf: (Cell) -> Double): Point? {
        if (cells.isEmpty() || !p.x.isFinite() || !p.y.isFinite()) return null
        val ci = cellOf(p.x); val cj = cellOf(p.y)
        var sx = 0.0; var sy = 0.0; var sw = 0.0; var metres = 0.0
        for (di in -1..1) for (dj in -1..1) {
            val c = cells[key(ci + di, cj + dj)] ?: continue
            val m = metresOf(c)
            val w = min(m, 4.0) * if (di == 0 && dj == 0) 1.0 else NEIGHBOR_WEIGHT
            sx += xOf(c) * w; sy += yOf(c) * w; sw += w; metres += m
        }
        if (sw <= 0 || metres < MIN_METRES) return null
        return Point(sx / sw, sy / sw)
    }

    /** Trim a line needed at its end ([sine] of it, along [nx], [ny]) over [metres] driven at [p]: kept until [commit]. */
    @Synchronized
    fun observeTrim(p: Point, nx: Double, ny: Double, sine: Double, metres: Double) {
        if (!(p.x.isFinite() && p.y.isFinite() && sine.isFinite() && metres > 0 && metres.isFinite())) return
        pendingTrim += Sample(cellOf(p.x), cellOf(p.y), nx, ny, sine.coerceIn(-MAX_RATIO, MAX_RATIO), metres)
    }

    /**
     * Slip [observed] across the line (share of the distance, positive towards [nx], [ny], the line's left normal) over
     * [metres] driven at [p]: kept until [commit].
     */
    @Synchronized
    fun observe(p: Point, nx: Double, ny: Double, observed: Double, metres: Double) {
        if (!(p.x.isFinite() && p.y.isFinite() && observed.isFinite() && metres > 0 && metres.isFinite())) return
        pending += Sample(cellOf(p.x), cellOf(p.y), nx, ny, observed.coerceIn(-MAX_RATIO, MAX_RATIO), metres)
    }

    /** End of a line: the cells it drove through move towards what it measured (slip, trim) across its direction. */
    @Synchronized
    fun commit() {
        learn(pending, { it.sx }, { it.sy }) { c, x, y, m -> c.sx = x; c.sy = y; c.metres += m }
        learn(pendingTrim, { it.tx }, { it.ty }) { c, x, y, m -> c.tx = x; c.ty = y; c.trimMetres += m }
        pending.clear(); pendingTrim.clear()
    }

    private fun learn(samples: List<Sample>, xOf: (Cell) -> Double, yOf: (Cell) -> Double, set: (Cell, Double, Double, Double) -> Unit) {
        samples.groupBy { key(it.i, it.j) }.forEach { (k, group) ->
            val metres = group.sumOf { it.metres }
            // Same line: one direction; the measured value averaged over the distance.
            val nx = group[0].nx; val ny = group[0].ny
            val observed = group.sumOf { it.observed * it.metres } / metres
            val c = cells.getOrPut(k) { Cell(0.0, 0.0, 0.0) }
            val step = min(MAX_STEP, LEARN_PER_M * metres)
            val gap = observed - (xOf(c) * nx + yOf(c) * ny)
            var x = xOf(c) + step * gap * nx; var y = yOf(c) + step * gap * ny
            val norm = hypot(x, y)
            if (norm > MAX_RATIO) { x *= MAX_RATIO / norm; y *= MAX_RATIO / norm }
            set(c, x, y, metres)
        }
    }
}
