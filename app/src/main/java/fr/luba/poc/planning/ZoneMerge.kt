package fr.luba.poc.planning

import fr.luba.poc.i18n.tr
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.Preview
import fr.luba.poc.map.ShapeKind
import fr.luba.poc.map.kind
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.Polygon
import org.locationtech.jts.operation.union.UnaryUnionOp

/**
 * Selected zones that touch or overlap are planned as one area (2026-12-06, user: adjacent selected areas should be
 * mowed as one where possible): the passes
 * run straight across the shared edge instead of each zone getting its own passes, turns and border loops.
 *
 * Zones closer than [TOUCH_M] join; a group whose union has a hole (zones round an unmapped gap) stays apart. The plan is
 * made on the joined outlines ([merge]) and handed back with the zones' own ids ([restore]); the caller falls back to
 * zone by zone when the joined plan is not validated.
 */
internal object ZoneMerge {
    /** Zones at most this far apart count as adjacent (recorded outlines of a shared edge rarely coincide exactly). */
    const val TOUCH_M = 0.05
    /** Ground on each side of a shared edge looked at by [seamUncutM2] (m). */
    const val SEAM_M = 0.2
    /** Ground the blades could reach left unmowed by the shared edges, accepted beyond the joined plan's (m²). 0.03 until
     * 2027-01-02: a sliver more at the join gave a long area the other one's direction, across it. */
    const val SEAM_TOLERANCE_M2 = 0.15
    /** Planned apart, how far a zone's passes may run over a shared edge: the pivot radius kept at pass ends, so that
     * both zones' passes reach the edge. Replayed on two touching areas: further over, the overlap mowed twice made the
     * plan dearer than one direction for both. */
    fun seamOverlapM(robot: fr.luba.poc.obstacles.RobotEnvelope) = robot.turnClearanceM

    /** [request] on the joined outlines; [groups]: joined zone id → the selected zone ids it stands for. */
    data class Merged(val request: PlanningRequest, val groups: Map<Long, List<Long>>)

    private val factory = GeometryFactory()
    private fun polygon(points: List<Point>): Polygon = factory.createPolygon((points + points.first()).map { Coordinate(it.x, it.y) }.toTypedArray())

    fun merge(request: PlanningRequest): Merged? {
        val zones = request.zoneIds.mapNotNull { id -> request.map.shapes.singleOrNull { it.id == id && it.kind == ShapeKind.ZONE } }
        if (zones.size < 2 || zones.size != request.zoneIds.size) return null
        val polygons = zones.map { z -> runCatching { polygon(z.points).takeIf { it.isValid } }.getOrNull() ?: return null }
        // Groups of zones linked by adjacency (union–find).
        val parent = IntArray(zones.size) { it }
        fun root(i: Int): Int { var r = i; while (parent[r] != r) r = parent[r]; return r }
        for (i in zones.indices) for (j in i + 1 until zones.size) if (polygons[i].distance(polygons[j]) <= TOUCH_M) parent[root(j)] = root(i)
        val groups = zones.indices.groupBy(::root).values.filter { it.size >= 2 }
        if (groups.isEmpty()) return null
        val usedIds = request.map.shapes.map { it.id }.toSet()
        var nextId = -1L
        val joined = LinkedHashMap<Long, List<Long>>()
        val replaced = HashMap<Long, Long>()
        val shapes = ArrayList<MapShape>()
        for (group in groups) {
            val union = UnaryUnionOp.union(group.map { polygons[it].buffer(TOUCH_M / 2, 4) }).buffer(-TOUCH_M / 2, 4)
            val outline = (union as? Polygon)?.takeIf { it.isValid && it.numInteriorRing == 0 } ?: continue
            while (nextId in usedIds) nextId--
            val id = nextId--
            val members = group.map { zones[it].id }
            joined[id] = members
            members.forEach { replaced[it] = id }
            shapes += MapShape(id, zones[group.first()].type, outline.exteriorRing.coordinates.dropLast(1).map { Point(it.x, it.y) },
                group.joinToString(" + ") { zones[it].name.trim() }.ifBlank { tr("Joined zones", "Zones réunies") })
        }
        if (joined.isEmpty()) return null
        val map = request.map.copy(shapes = request.map.shapes.filterNot { it.id in replaced } + shapes)
        val zoneIds = request.zoneIds.map { replaced[it] ?: it }.distinct()
        return Merged(request.copy(map = map, zoneIds = zoneIds, navigationMap = request.navigationMap ?: request.map,
            orientationMemory = request.orientationMemory.filterKeys { it !in replaced }), joined)
    }

    /**
     * [request] with each selected zone that touches another selected zone grown over the shared edge by [overlapM], into
     * that neighbour only, for planning the zones apart, each in its own direction. Planned on their own outlines, both
     * zones stop their passes a pivot radius short of the shared edge and a strip about a metre wide along it stays uncut
     * (2026-12-12: two touching areas apart at their long directions, 59 U-turns instead of 68, refused at 93.8 %
     * coverage). The transits keep the recorded outlines ([PlanningRequest.navigationMap]); null when nothing touches.
     */
    fun overlapped(request: PlanningRequest, overlapM: Double): PlanningRequest? {
        val zones = request.zoneIds.mapNotNull { id -> request.map.shapes.singleOrNull { it.id == id && it.kind == ShapeKind.ZONE } }
        if (zones.size < 2 || zones.size != request.zoneIds.size) return null
        val polygons = zones.map { z -> runCatching { polygon(z.points).takeIf { it.isValid } }.getOrNull() ?: return null }
        val grown = HashMap<Long, MapShape>()
        zones.forEachIndexed { i, zone ->
            val neighbours = polygons.indices.filter { j -> j != i && polygons[i].distance(polygons[j]) <= TOUCH_M }
            if (neighbours.isEmpty()) return@forEachIndexed
            val reach = polygons[i].buffer(overlapM + TOUCH_M, 8)
            val union = runCatching { UnaryUnionOp.union(listOf(polygons[i].buffer(TOUCH_M / 2, 4)) +
                neighbours.map { polygons[it].buffer(TOUCH_M / 2, 4).intersection(reach) }).buffer(-TOUCH_M / 2, 4) }.getOrNull()
            val outline = (union as? Polygon)?.takeIf { it.isValid && it.numInteriorRing == 0 } ?: return@forEachIndexed
            grown[zone.id] = zone.copy(points = outline.exteriorRing.coordinates.dropLast(1).map { Point(it.x, it.y) })
        }
        if (grown.isEmpty()) return null
        return request.copy(map = request.map.copy(shapes = request.map.shapes.map { grown[it.id] ?: it }),
            navigationMap = request.navigationMap ?: request.map)
    }

    /**
     * Ground left unmowed by [preview] along the edges the selected zones of [request] share (m²), [SEAM_M] on each side.
     * 2027-01-02, user: no pass at all between two selected areas; planned apart the strip is too small a share of the
     * whole to weigh in the coverage.
     */
    fun seamUncutM2(request: PlanningRequest, preview: Preview): Double {
        val zones = request.zoneIds.mapNotNull { id -> request.map.shapes.singleOrNull { it.id == id && it.kind == ShapeKind.ZONE } }
        val polygons = zones.map { polygon(it.points).buffer(0.0) }
        val seams = polygons.indices.flatMap { i -> (i + 1 until polygons.size).filter { polygons[i].distance(polygons[it]) <= TOUCH_M }
            .map { j -> polygons[i].buffer(SEAM_M, 4).intersection(polygons[j].buffer(SEAM_M, 4)) } }.filterNot { it.isEmpty }
        if (seams.isEmpty()) return 0.0
        val seam = UnaryUnionOp.union(seams).intersection(UnaryUnionOp.union(polygons))
        val reach = seam.envelopeInternal.also { it.expandBy(request.config.cutWidthM) }
        val mowed = preview.cuttingPaths.filter { it.size >= 2 }.map { p -> factory.createLineString(p.map { Coordinate(it.x, it.y) }.toTypedArray()) }
            .filter { it.envelopeInternal.intersects(reach) }.map { it.buffer(request.config.cutWidthM / 2, 4) }
        return if (mowed.isEmpty()) seam.area else seam.difference(UnaryUnionOp.union(mowed)).area
    }

    /** [preview] planned on the joined outlines, with the selected zones' ids back ([Preview.zoneIds], [Preview.zoneAngles]). */
    fun restore(preview: Preview, merged: Merged, zoneIds: List<Long>): Preview {
        val angleOf = preview.zoneIds.zip(preview.zoneAngles).toMap()
        val groupOf = merged.groups.flatMap { [id, members] -> members.map { it to id } }.toMap()
        return preview.copy(zoneIds = zoneIds,
            zoneAngles = if (preview.zoneAngles.size == preview.zoneIds.size) zoneIds.map { angleOf[groupOf[it] ?: it] ?: preview.angle } else preview.zoneAngles,
            pathZoneIds = emptyList())
    }
}
