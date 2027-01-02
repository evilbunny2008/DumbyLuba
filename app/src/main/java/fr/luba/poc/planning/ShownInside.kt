package fr.luba.poc.planning

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.map.ShapeKind
import fr.luba.poc.map.kind
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.simulation.SlideField
import kotlin.math.abs
import kotlin.math.hypot
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Geometry as JtsGeometry
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.LineString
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
 * 2027-01-02, user: too conservative; the lines were driven with the centre on them and at least 5 cm to spare beside the
 * chassis, so the ground is clear half a chassis and 5 cm beyond them. Ground too narrow for the margin gets a lane along
 * its middle ([lanes]), the centre never outside the lines; before, the narrow end of an area was not mowed at all.
 *
 * Along level edges ([LevelEdges]) the centre comes to [CENTRE_M] inside instead ([WALL_CENTRE_M] along a Wall border): the chassis side a little over the shown
 * line, still [CENTRE_M] short of where it was when the outline was driven with the centre on it. A Wall border slid towards or
 * without measurements takes [WALL_SLOPE_CENTRE_M]. Danger borders, other edges the robot slides towards or without
 * measurements, and zones without placed points keep [SIDE_M].
 */
internal object ShownInside {
    /** Chassis side at least this far inside the shown outlines (m). */
    const val SIDE_M = 0.10
    /** Along a level edge, the robot's centre at least this far inside the shown outlines (m). */
    const val CENTRE_M = 0.15
    /**
     * The same along a level Wall border (m). The laps left a wide strip along retaining blocks.
     * The line was driven with at least 5 cm between the chassis and the wall: [WALL_CENTRE_M] more leaves 10 cm, for
     * laps that leave their line by up to 7 cm there.
     */
    const val WALL_CENTRE_M = 0.05
    /** Along a Wall border slid towards, or without measurements (m). */
    const val WALL_SLOPE_CENTRE_M = 0.15
    /** Narrow ground: centre this far inside the lines at least, the first of these that leaves a lane (m). */
    private val LANE_M = listOf(0.25, 0.20, 0.15, 0.10)
    /** Shortest lane kept: less is the tip of a corner (m). */
    const val MIN_LANE_M = 1.0
    /** Steps between the two margins narrower than twice this are smoothed away (m). */
    private const val SMOOTH_M = 0.15
    /** Gaps between neighbouring shown outlines closed before moving them in (m). */
    const val GAP_M = 0.15
    /** A zone cut to less than this share of its area keeps its outline (a placed outline that does not match). */
    const val MIN_KEPT = 0.5

    /** Whether the outer lap margin [outerOffsetM] leaves anything to move in ([map]). */
    fun moves(outerOffsetM: Double): Boolean = SIDE_M - outerOffsetM > 0.005

    /**
     * [map] with its zones cut to the shown outlines ([kept] placed points, the zone's own outline elsewhere) moved in by
     * [SIDE_M] − [outerOffsetM]; [map] itself when nothing is placed or the margin already covers it. [slides], [keepLines]
     * (Danger borders), [wallLines] and [halfWidthM] (robot): level edges, at [CENTRE_M] or [WALL_CENTRE_M], and [lanes].
     */
    fun map(map: RobotMap, kept: Map<Long, List<Point>>, outerOffsetM: Double, slides: SlideField = SlideField(),
            keepLines: List<List<Point>> = emptyList(), halfWidthM: Double = RobotEnvelope.active.halfWidthM,
            wallLines: List<List<Point>> = emptyList()): RobotMap {
        if (!moves(outerOffsetM)) return map
        val shrink = SIDE_M - outerOffsetM
        val zones = map.shapes.filter { it.kind == ShapeKind.ZONE && it.points.size >= 3 }
        if (zones.none { kept[it.id]?.size ?: 0 >= 3 }) return map
        val shown = runCatching {
            UnaryUnionOp.union(zones.map { z -> polygon(kept[z.id]?.takeIf { it.size >= 3 } ?: z.points).buffer(0.0) })
                .buffer(GAP_M, 4).let { wide ->
                    val inner = wide.buffer(-GAP_M - shrink, 4)
                    val unplaced = zones.filter { (kept[it.id]?.size ?: 0) < 3 }.map { polygon(it.points) }
                    val danger = lines(keepLines); val keep = danger + unplaced
                    val outline = wide.buffer(-GAP_M, 4)
                    val reach = halfWidthM + outerOffsetM
                    val walls = lines(wallLines)
                    // From the widest margin to the smallest: each step only adds ground.
                    fun step(from: JtsGeometry, centreM: Double, along: List<JtsGeometry>?, away: List<JtsGeometry>, anySlope: Boolean = false) =
                        runCatching { closer(outline, from, reach - centreM, shrink, LevelEdges.stretches(outline, slides, away, along, anySlope)) }.getOrDefault(from)
                    val level = step(inner, CENTRE_M, null, keep + walls)
                    val close = if (walls.isEmpty()) level else
                        step(step(level, WALL_SLOPE_CENTRE_M, walls, keep, anySlope = true), WALL_CENTRE_M, walls, keep)
                    runCatching { lanes(outline, close, reach, danger) }.getOrDefault(close)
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

    private val factory = GeometryFactory()
    private fun lines(list: List<List<Point>>): List<JtsGeometry> =
        list.filter { it.size >= 2 }.map { l -> factory.createLineString(l.map { Coordinate(it.x, it.y) }.toTypedArray()) }

    /**
     * [region] (chassis side, its centre [reachM] further in) with a lane wherever [outline] is too narrow for its margin:
     * the centre as far inside the lines as the width allows ([LANE_M]), not within the usual margin of [danger].
     */
    private fun lanes(outline: JtsGeometry, region: JtsGeometry, reachM: Double, danger: List<JtsGeometry>): JtsGeometry {
        val usual = SIDE_M + reachM
        var centres = region.buffer(-reachM, 4)
        val kept = danger.takeIf { it.isNotEmpty() }?.let { UnaryUnionOp.union(it).buffer(usual, 4) }
        val added = ArrayList<JtsGeometry>()
        for (inside in LANE_M) {
            val here = outline.buffer(-inside, 4).let { g -> kept?.let(g::difference) ?: g }
            // What the centre already reaches, and the ring between the two margins around it, is no lane.
            val narrow = here.difference(centres.buffer((usual - inside) * 1.5, 4))
            val found = (0 until narrow.numGeometries).map { narrow.getGeometryN(it) }.filter { g -> g.envelopeInternal.let { hypot(it.width, it.height) } >= MIN_LANE_M }
            if (found.isEmpty()) continue
            // Carried on to the ground already reached, so that the lane is not cut off from it.
            val lane = UnaryUnionOp.union(found).buffer(usual * 2, 4).intersection(here)
            added += lane; centres = centres.union(lane)
        }
        return if (added.isEmpty()) region else UnaryUnionOp.union(added.map { it.buffer(reachM, 4) } + region)
    }

    /** [inner] grown to [overM] beyond [outline] along [level], stretches of its edges; [inner] itself without any. */
    private fun closer(outline: JtsGeometry, inner: JtsGeometry, overM: Double, shrink: Double, level: List<LineString>): JtsGeometry {
        if (overM <= -shrink || level.isEmpty()) return inner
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
