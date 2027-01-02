package fr.luba.poc.planning

import fr.luba.poc.map.Point
import fr.luba.poc.simulation.SlideField
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.locationtech.jts.algorithm.Orientation
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Geometry as JtsGeometry
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.LineString
import org.locationtech.jts.geom.Polygon
import org.locationtech.jts.operation.buffer.BufferParameters

/**
 * Outer edges the robot does not slide towards, where the passes may come closer to the shown outline ([ShownInside]).
 * 2027-01-02, user: the outline laps left a strip uncut all round; the robot went over a fence line because the ground
 * slopes towards it, as in other places. So only where the pivot slides measured there ([SlideField]) show level ground
 * or ground falling away from the edge; without enough measurements the edge keeps its margin.
 */
internal object LevelEdges {
    /** Slide towards the edge still taken as level (m/s). */
    const val LEVEL_MPS = 0.004
    /** Pivot time measured around a point before its slide is trusted here (s). */
    const val MIN_MEASURED_S = 10.0
    /** The slide is read this far inside the edge (m). */
    const val INSIDE_M = 0.4
    const val STEP_M = 0.1
    /** A level stretch ends this far before an edge that is not (m). */
    const val GUARD_M = 0.5
    /** Shortest stretch used (m). */
    const val MIN_STRETCH_M = 1.0
    /** Edges this close to a kept line ([stretches]) are not level ones (m). */
    const val KEEP_AWAY_M = 0.6

    /** An edge runs along a marked line this close to it: the line is marked on the chassis side, half a chassis out (m). */
    const val ALONG_M = 0.45

    private val factory = GeometryFactory()

    /** Level stretches of the rings of [outline], those round an unmapped gap between the areas included; none within [KEEP_AWAY_M] of [keep] (Danger and Wall borders…).
     * [along]: only those beside these lines (Wall borders); [anySlope]: whether level or not. */
    fun stretches(outline: JtsGeometry, slides: SlideField, keep: List<JtsGeometry>, along: List<JtsGeometry>? = null, anySlope: Boolean = false): List<LineString> {
        if (slides.isEmpty && !anySlope) return emptyList()
        val used = { s: Sample -> (anySlope || level(s, slides)) && factory.createPoint(s.at).let { p ->
            keep.none { it.distance(p) < KEEP_AWAY_M } && along?.any { it.distance(p) < ALONG_M } != false } }
        return (0 until outline.numGeometries).mapNotNull { outline.getGeometryN(it) as? Polygon }.flatMap { p ->
            ring(p.exteriorRing.coordinates, false, used) +
                (0 until p.numInteriorRing).flatMap { ring(p.getInteriorRingN(it).coordinates, true, used) }
        }
    }

    /** [stretches] as a band [widthM] wide on both sides, cut square at the ends. */
    fun band(stretch: LineString, widthM: Double): JtsGeometry = stretch.buffer(widthM, 4, BufferParameters.CAP_FLAT)

    private class Sample(val at: Coordinate, val nx: Double, val ny: Double)

    private fun ring(ring: Array<Coordinate>, hole: Boolean, used: (Sample) -> Boolean): List<LineString> {
        // Away from the lawn: on the right of a counter-clockwise outer ring, on its left round a gap.
        val side = if (Orientation.isCCW(ring) != hole) 1.0 else -1.0
        val samples = ArrayList<Sample>()
        for (k in 0 until ring.size - 1) {
            val a = ring[k]; val b = ring[k + 1]
            val length = a.distance(b)
            if (length < 1e-6) continue
            val nx = side * (b.y - a.y) / length; val ny = -side * (b.x - a.x) / length
            val n = (length / STEP_M).roundToInt().coerceAtLeast(1)
            for (i in 0 until n) samples += Sample(Coordinate(a.x + (b.x - a.x) * i / n, a.y + (b.y - a.y) * i / n), nx, ny)
        }
        val count = samples.size
        if (count < 3) return emptyList()
        val level = BooleanArray(count) { used(samples[it]) }
        val guard = (GUARD_M / STEP_M).roundToInt()
        val kept = BooleanArray(count) { i -> (-guard..guard).all { level[Math.floorMod(i + it, count)] } }
        if (kept.all { it }) return listOf(factory.createLineString((samples.map { it.at } + samples.first().at).toTypedArray()))
        // Starts on a sample not kept, so that no stretch runs across the end of the list.
        val first = kept.indexOfFirst { !it }
        val out = ArrayList<LineString>()
        var run = ArrayList<Coordinate>()
        for (k in 1..count) {
            val i = (first + k) % count
            if (kept[i]) { run += samples[i].at; continue }
            if (run.size >= 2) factory.createLineString(run.toTypedArray()).takeIf { it.length >= MIN_STRETCH_M }?.let { out += it }
            run = ArrayList()
        }
        return out
    }

    private fun level(s: Sample, slides: SlideField): Boolean {
        val inside = Point(s.at.x - s.nx * INSIDE_M, s.at.y - s.ny * INSIDE_M)
        if (slides.measuredS(inside) < MIN_MEASURED_S) return false
        val v = slides.velocity(inside) ?: return false
        return hypot(v.x, v.y).isFinite() && v.x * s.nx + v.y * s.ny <= LEVEL_MPS
    }
}
