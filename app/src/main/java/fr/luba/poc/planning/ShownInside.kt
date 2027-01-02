package fr.luba.poc.planning

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.map.ShapeKind
import fr.luba.poc.map.kind
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.simulation.SlideField
import kotlin.math.abs
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Geometry as JtsGeometry
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.Polygon
import org.locationtech.jts.operation.union.UnaryUnionOp

/**
 * Mowing passes kept with the whole chassis inside the outlines shown on the map. 2026-12-15, user: the mower keeps
 * going outside the mapped areas; asked how far inside the outlines it should stay: the whole chassis. The outlines
 * shown are the placed points, where the mower's centre stood; the passes planned on them widened by half a chassis
 * ([fr.luba.poc.map.PlacedOutlines.planning]) ran the outer lap's centre 5 cm inside them, the chassis 15 cm over them,
 * and any tracking error put the centre itself across (the front fence: 8–23 cm outside, into the gate).
 *
 * Each zone of the passes ([PlanningRequest.map]) is cut to the union of the shown outlines moved in by
 * [SIDE_M] less the outer lap margin, so the chassis side stays [SIDE_M] inside them. Only the outer edges move: the
 * union bridges the small gaps between neighbouring zones ([GAP_M]) and the edges two zones share stay inside it. The
 * transits keep the whole surface ([PlanningRequest.navigationMap]): a strip or junction that only the widened
 * outlines join stays drivable.
 *
 * Along level edges ([LevelEdges]) the centre comes to [CENTRE_M] inside instead: the chassis side a little over the shown
 * line, still [CENTRE_M] short of where it was when the outline was driven with the centre on it. Danger and Wall borders,
 * edges the robot slides towards or without measurements, and zones without placed points keep [SIDE_M].
 */
internal object ShownInside {
    /** Chassis side at least this far inside the shown outlines (m). */
    const val SIDE_M = 0.10
    /** Along a level edge, the robot's centre at least this far inside the shown outlines (m). */
    const val CENTRE_M = 0.15
    /** Steps between the two margins narrower than twice this are smoothed away (m). */
    private const val SMOOTH_M = 0.15
    /** Gaps between neighbouring shown outlines closed before moving them in (m). */
    const val GAP_M = 0.15
    /** A zone cut to less than this share of its area keeps its outline (a placed outline that does not match). */
    const val MIN_KEPT = 0.5

    /**
     * [map] with its zones cut to the shown outlines ([kept] placed points, the zone's own outline elsewhere) moved in by
     * [SIDE_M] − [outerOffsetM]; [map] itself when nothing is placed or the margin already covers it. [slides], [keepLines]
     * (Danger and Wall borders) and [halfWidthM] (robot): level edges, at [CENTRE_M].
     */
    fun map(map: RobotMap, kept: Map<Long, List<Point>>, outerOffsetM: Double, slides: SlideField = SlideField(),
            keepLines: List<List<Point>> = emptyList(), halfWidthM: Double = RobotEnvelope.active.halfWidthM): RobotMap {
        val shrink = SIDE_M - outerOffsetM
        if (shrink <= 0.005) return map
        val zones = map.shapes.filter { it.kind == ShapeKind.ZONE && it.points.size >= 3 }
        if (zones.none { kept[it.id]?.size ?: 0 >= 3 }) return map
        val shown = runCatching {
            UnaryUnionOp.union(zones.map { z -> polygon(kept[z.id]?.takeIf { it.size >= 3 } ?: z.points).buffer(0.0) })
                .buffer(GAP_M, 4).let { wide ->
                    val inner = wide.buffer(-GAP_M - shrink, 4)
                    val unplaced = zones.filter { (kept[it.id]?.size ?: 0) < 3 }.map { polygon(it.points) }
                    val keep = keepLines.filter { it.size >= 2 }.map { l -> factory.createLineString(l.map { Coordinate(it.x, it.y) }.toTypedArray()) } + unplaced
                    runCatching { closer(wide.buffer(-GAP_M, 4), inner, LEVEL_OVER + halfWidthM + outerOffsetM, shrink, slides, keep) }.getOrDefault(inner)
                }
        }.getOrNull()?.takeUnless { it.isEmpty } ?: return map
        var changed = false
        val shapes = map.shapes.map { s ->
            if (s.kind != ShapeKind.ZONE || s.points.size < 3) return@map s
            cut(s, shown)?.also { changed = true } ?: s
        }
        return if (changed) map.copy(shapes = shapes) else map
    }

    /**
     * Shown outlines for [map]: each zone with [placed] points takes its outline from [shown] (the map as drawn, the
     * placed points with the phone's corrections not yet synced), the placed points where [shown] lacks it. 2026-12-22:
     * an area enlarged on the phone after its sync was planned on the enlarged outline, then the passes were cut back
     * to the placed points of the sync: the added corner and strip were never mowed.
     */
    fun edited(placed: Map<Long, List<Point>>, shown: RobotMap): Map<Long, List<Point>> {
        val drawn = shown.shapes.filter { it.kind == ShapeKind.ZONE && it.points.size >= 3 }.associate { it.id to it.points }
        return placed.mapValues { (id, points) -> drawn[id] ?: points }
    }

    private const val LEVEL_OVER = -CENTRE_M
    private val factory = GeometryFactory()

    /** [inner] grown to [overM] beyond [outline] along its level edges; [inner] itself without any. */
    private fun closer(outline: JtsGeometry, inner: JtsGeometry, overM: Double, shrink: Double, slides: SlideField, keep: List<JtsGeometry>): JtsGeometry {
        if (overM <= -shrink) return inner
        val level = LevelEdges.stretches(outline, slides, keep)
        if (level.isEmpty()) return inner
        val limit = outline.buffer(overM, 4)
        val bands = level.map { LevelEdges.band(it, maxOf(abs(overM), shrink) + 0.02).intersection(limit) }
        // The steps between the two margins smoothed, never below the usual one.
        return UnaryUnionOp.union(bands + inner).buffer(-SMOOTH_M, 4).buffer(SMOOTH_M, 4).intersection(limit).union(inner)
    }

    private fun cut(zone: MapShape, shown: JtsGeometry): MapShape? = runCatching {
        val own = polygon(zone.points).buffer(0.0)
        val piece = parts(own.intersection(shown)).filterIsInstance<Polygon>().maxByOrNull { it.area } ?: return@runCatching null
        if (piece.numInteriorRing > 0 || piece.area < MIN_KEPT * own.area || piece.area >= own.area - 1e-6) return@runCatching null
        zone.copy(points = piece.exteriorRing.coordinates.dropLast(1).map { Point(it.x, it.y) }.takeIf { it.size >= 3 } ?: return@runCatching null)
    }.getOrNull()
}
