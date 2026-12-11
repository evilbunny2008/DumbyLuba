package fr.luba.poc.mapsync

import fr.luba.poc.i18n.tr
import fr.luba.poc.map.AddedNoGo
import fr.luba.poc.map.AddedPassage
import fr.luba.poc.map.AddedZone
import fr.luba.poc.map.MapCorrection
import fr.luba.poc.map.MapCorrections
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.NoGoOrigin
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Geometry as JtsGeometry
import org.locationtech.jts.geom.GeometryFactory

/**
 * Restore of the robot map from a saved copy of it ([fr.luba.poc.map.MapCache], `map-cache-history/`). 2026-12-08: a
 * factory reset sent as a "restart" (1.39.5) wiped the robot's map; the only backup was older than the latest changes.
 * Every zone, no-go zone and passage of the copy that the robot map (with the phone's corrections) does not hold is
 * added as a phone correction, like a zone recorded by driving: the map sync then records each one by driving it
 * ([MapSyncRunner]), and removes the correction once the robot holds it. Elements the robot holds but the copy does
 * not are only reported, never deleted.
 */
object MapRestore {
    /** Share of the larger of two closed outlines their overlap must cover for them to be the same element. */
    const val SAME_OVERLAP = 0.9
    /** Passages: largest mean distance between their axes. */
    const val SAME_PASSAGE_M = 0.3

    data class Plan(
        /** Corrections to add: one per element of the copy missing from the robot. */
        val added: List<MapCorrection>,
        /** Elements of the copy already in the robot map or among the phone's corrections. */
        val present: Int,
        /** Elements of the robot map that the copy does not hold (reported only). */
        val extra: List<MapShape>,
        /**
         * Part of [extra]: an older version of an element of the copy (same kind, overlapping it). The robot refuses to
         * start recording a zone inside its older copy (-1122): to delete before the sync.
         */
        val changed: List<MapShape> = emptyList(),
    )

    private val factory = GeometryFactory()

    /**
     * [saved]: the copy; [current]: the robot map with the phone's corrections applied; [robot]: the robot map alone;
     * [corrections]: the phone's corrections, for the new identifiers.
     */
    /**
     * [placed]: waypoint outlines kept on the phone ([fr.luba.poc.map.PlacedOutlines]) by robot zone id. A zone of the copy
     * that has them is restored on the waypoints, driven on its points, not on the robot's recorded outline (2026-12-11,
     * user: old maps were recovered instead of the waypoint maps).
     */
    fun plan(saved: RobotMap, current: RobotMap, robot: RobotMap, corrections: List<MapCorrection>, now: Long,
             placed: Map<Long, List<Point>> = emptyMap()): Plan {
        // Only elements the robot can record: the robot map lists single-point "passages" (2026-12-08: 13 of them
        // restored, unreadable once saved, dropped from the phone at the next start).
        val wanted = saved.shapes.filter { recordable(it) }
        val have = current.shapes.filter { SyncKind.of(it) != null }
        var nextId = MapCorrections.nextId(corrections)
        val added = mutableListOf<MapCorrection>()
        var present = 0
        for (s in wanted) {
            if (have.any { same(s, it) }) { present++; continue }
            val kind = SyncKind.of(s) ?: continue  // never null: [recordable] kept only elements of a known kind
            val name = s.name.ifBlank { kind.label }
            val label = tr("Restored: $name", "Restauré : $name")
            added += when (kind) {
                SyncKind.ZONE -> placed[s.id]?.takeIf { it.size >= 3 }?.let { AddedZone(nextId, now, label, name, open(it), driven = false) }
                    ?: AddedZone(nextId, now, label, name, open(s.points), driven = true, restored = true)
                SyncKind.NO_GO -> AddedNoGo(nextId, now, label, open(s.points), NoGoOrigin.SHAPE)
                SyncKind.PASSAGE -> AddedPassage(nextId, now, label, s.points)
            }
            nextId++
        }
        val extra = robot.shapes.filter { r -> SyncKind.of(r) != null && wanted.none { same(it, r) } }
        val changed = extra.filter { r -> wanted.any { SyncKind.of(it) == SyncKind.of(r) && overlaps(it, r) } }
        return Plan(added, present, extra, changed)
    }

    /** A zone or no-go zone of 3 points or more, or a passage of 2 points or more and [MIN_PASSAGE_M] long. */
    fun recordable(s: MapShape): Boolean = when (SyncKind.of(s)) {
        null -> false
        SyncKind.PASSAGE -> s.points.size >= 2 && s.points.zipWithNext().sumOf { (a, b) -> a.distance(b) } >= MIN_PASSAGE_M
        else -> s.points.distinct().size >= 3
    }

    const val MIN_PASSAGE_M = 1.0

    /**
     * Corrections a sync can write to the robot: a passage shorter than [MIN_PASSAGE_M] (a robot join kept on the phone
     * when its zone was replaced) only links zones for planning; the robot cannot record it. 2026-12-11, user: the map
     * menu said "3 to review" and the sync page then had nothing to sync (three such joins).
     */
    fun syncable(corrections: List<fr.luba.poc.map.MapCorrection>): Int = corrections.count { c ->
        c.enabled && (c !is AddedPassage || c.points.zipWithNext().sumOf { (a, b) -> a.distance(b) } >= MIN_PASSAGE_M)
    }

    /** Same kind and the same place ([SAME_OVERLAP], [SAME_PASSAGE_M]). */
    fun same(a: MapShape, b: MapShape): Boolean {
        val kind = SyncKind.of(a) ?: return false
        if (SyncKind.of(b) != kind) return false
        if (kind == SyncKind.PASSAGE) return meanDistance(a.points, b.points) <= SAME_PASSAGE_M && meanDistance(b.points, a.points) <= SAME_PASSAGE_M
        return runCatching {
            val pa = polygon(a.points); val pb = polygon(b.points)
            val larger = maxOf(pa.area, pb.area)
            larger > 0 && pa.intersection(pb).area >= SAME_OVERLAP * larger
        }.getOrDefault(false)
    }

    /** Closed outlines sharing at least [CHANGED_OVERLAP] of the smaller one; passages within [SAME_PASSAGE_M] * 3. */
    fun overlaps(a: MapShape, b: MapShape): Boolean {
        if (SyncKind.of(a) == SyncKind.PASSAGE) return meanDistance(a.points, b.points) <= 3 * SAME_PASSAGE_M
        return runCatching {
            val pa = polygon(a.points); val pb = polygon(b.points)
            val smaller = minOf(pa.area, pb.area)
            smaller > 0 && pa.intersection(pb).area >= CHANGED_OVERLAP * smaller
        }.getOrDefault(false)
    }

    /** Share of the smaller outline two versions of one element overlap at least ([overlaps]). */
    const val CHANGED_OVERLAP = 0.3

    private fun meanDistance(from: List<Point>, to: List<Point>): Double {
        if (from.isEmpty() || to.size < 2) return Double.MAX_VALUE
        val line = factory.createLineString(to.map { Coordinate(it.x, it.y) }.toTypedArray())
        return from.map { line.distance(factory.createPoint(Coordinate(it.x, it.y))) }.average()
    }

    private fun open(points: List<Point>) = if (points.size > 3 && points.first() == points.last()) points.dropLast(1) else points

    private fun polygon(points: List<Point>): JtsGeometry {
        val ring = if (points.first() == points.last()) points else points + points.first()
        val p = factory.createPolygon(ring.map { Coordinate(it.x, it.y) }.toTypedArray())
        return if (p.isValid) p else p.buffer(0.0)
    }
}
