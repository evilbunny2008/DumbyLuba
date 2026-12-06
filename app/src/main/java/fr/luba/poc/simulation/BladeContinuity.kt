package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import fr.luba.poc.planning.MissionLeg
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.prep.PreparedGeometry
import org.locationtech.jts.geom.prep.PreparedGeometryFactory
import org.locationtech.jts.operation.union.CascadedPolygonUnion

/**
 * Blades running in transit inside the area being mowed (2026-12-06, user: "when it's in the area being mowed even in
 * transit it should mow"): a link (border → zigzag, pass → pass, zone → adjacent zone, start → first pass, and the
 * links of a recovery or an obstacle repair during the mowing) keeps the blades running if it stays entirely inside the
 * zones being mowed. The blades stop to cross ground outside them, near the base ([base]: inside its safety circle) and
 * for escape moves.
 */
object BladeContinuity {
    /** Tolerance for assigning a pass to its zone (recorded outline, roundings). */
    const val TOLERANCE_M = 0.05
    private val factory = GeometryFactory()

    /** The zones as one prepared area (tolerance included), null if none is usable. */
    private fun area(zones: List<List<Point>>): PreparedGeometry? {
        val polygons = zones.filter { it.size >= 3 }.mapNotNull { points ->
            runCatching {
                val ring = (points + points.first()).map { Coordinate(it.x, it.y) }.toTypedArray()
                factory.createPolygon(ring).let { if (it.isValid) it else it.buffer(0.0) }.buffer(TOLERANCE_M, 8)
            }.getOrNull()
        }
        if (polygons.isEmpty()) return null
        return runCatching { PreparedGeometryFactory.prepare(CascadedPolygonUnion.union(polygons)) }.getOrNull()
    }

    private fun line(path: List<Point>) = if (path.size == 1) factory.createPoint(Coordinate(path[0].x, path[0].y))
        else factory.createLineString(path.map { Coordinate(it.x, it.y) }.toTypedArray())

    private fun nearBase(path: List<Point>, base: Pair<Point, Double>?) = base != null && path.any { it.distance(base.first) < base.second }

    /** Blades running per leg: passes, and links inside the zones. */
    fun legs(mission: List<MissionLeg>, zones: List<List<Point>>, base: Pair<Point, Double>? = null): List<Boolean> {
        val area = area(zones)
        return mission.map { leg ->
            leg.cutting || (area != null && leg.path.isNotEmpty() && !nearBase(leg.path, base) && area.covers(line(leg.path)))
        }
    }

    /**
     * [edges] with every run of consecutive transit edges (blades off, not an escape) lying entirely inside [zones]
     * switched to blades on; a run partly outside stays off as a whole (no blade start and stop on every piece).
     */
    fun links(edges: List<SimEdge>, zones: List<List<Point>>, base: Pair<Point, Double>? = null): List<SimEdge> {
        val area = area(zones) ?: return edges
        val out = edges.toMutableList()
        var i = 0
        while (i < edges.size) {
            if (edges[i].bladesOn || edges[i].escape) { i++; continue }
            var j = i
            while (j < edges.size && !edges[j].bladesOn && !edges[j].escape) j++
            val path = listOf(edges[i].a) + (i until j).map { edges[it].b }
            if (!nearBase(path, base) && area.covers(line(path))) for (k in i until j) out[k] = edges[k].copy(bladesOn = true)
            i = j
        }
        return out
    }
}
