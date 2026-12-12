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
        private fun key(i: Int, j: Int) = (i.toLong() shl 32) or (j.toLong() and 0xffffffffL)
        fun cellOf(v: Double) = floor(v / CELL_M).toInt()
    }

    private class Cell(var sx: Double, var sy: Double, var metres: Double)
    private val cells = HashMap<Long, Cell>()
    private class Sample(val i: Int, val j: Int, val nx: Double, val ny: Double, val observed: Double, val metres: Double)
    private val pending = ArrayList<Sample>()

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
            .put("sx", c.sx).put("sy", c.sy).put("m", c.metres)) }
        return org.json.JSONObject().put("version", 1).put("cells", array)
    }

    /** Cells of [json] ([toJson]) in place of the current ones; invalid entries skipped. */
    @Synchronized
    fun restore(json: org.json.JSONObject) {
        if (json.optInt("version") != 1) return
        val array = json.optJSONArray("cells") ?: return
        cells.clear(); pending.clear()
        for (n in 0 until array.length()) {
            val o = array.optJSONObject(n) ?: continue
            val sx = o.optDouble("sx"); val sy = o.optDouble("sy"); val m = o.optDouble("m")
            if (!(sx.isFinite() && sy.isFinite() && m.isFinite() && m > 0 && hypot(sx, sy) <= MAX_RATIO + 1e-9)) continue
            cells[key(o.optInt("i"), o.optInt("j"))] = Cell(sx, sy, m)
        }
    }

    /** Remembered slip at [p] (world vector, share of the distance driven), or null without enough driving there. */
    @Synchronized
    fun slip(p: Point): Point? {
        if (cells.isEmpty() || !p.x.isFinite() || !p.y.isFinite()) return null
        val ci = cellOf(p.x); val cj = cellOf(p.y)
        var sx = 0.0; var sy = 0.0; var sw = 0.0; var metres = 0.0
        for (di in -1..1) for (dj in -1..1) {
            val c = cells[key(ci + di, cj + dj)] ?: continue
            val w = min(c.metres, 4.0) * if (di == 0 && dj == 0) 1.0 else NEIGHBOR_WEIGHT
            sx += c.sx * w; sy += c.sy * w; sw += w; metres += c.metres
        }
        if (sw <= 0 || metres < MIN_METRES) return null
        return Point(sx / sw, sy / sw)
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

    /** End of a line: the cells it drove through move towards what it measured across its direction. */
    @Synchronized
    fun commit() {
        if (pending.isEmpty()) return
        pending.groupBy { key(it.i, it.j) }.forEach { (k, samples) ->
            val metres = samples.sumOf { it.metres }
            // Same line: one direction; the measured slip averaged over the distance.
            val nx = samples[0].nx; val ny = samples[0].ny
            val observed = samples.sumOf { it.observed * it.metres } / metres
            val c = cells.getOrPut(k) { Cell(0.0, 0.0, 0.0) }
            val step = min(MAX_STEP, LEARN_PER_M * metres)
            val gap = observed - (c.sx * nx + c.sy * ny)
            c.sx += step * gap * nx; c.sy += step * gap * ny
            val norm = hypot(c.sx, c.sy)
            if (norm > MAX_RATIO) { c.sx *= MAX_RATIO / norm; c.sy *= MAX_RATIO / norm }
            c.metres += metres
        }
        pending.clear()
    }
}
