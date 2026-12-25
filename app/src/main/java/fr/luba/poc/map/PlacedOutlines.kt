package fr.luba.poc.map

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Outlines kept on the phone for zones the sync recorded: the points the zone was synced from (placed where the mower
 * stood, or corrected on the phone), stored under the robot's identifier of the recorded zone. User: the zones are made
 * of placed points, more exact than the path the robot records while driving round them; keep those points after the
 * sync and base every later edit and sync on them.
 *
 * [over] shows a robot map with those points in place of the robot's own outline for each kept zone; the robot's own
 * shapes stay in [RobotMap.mammotionShapes] (the cache and the "outside the robot's area" checks use them).
 */
object PlacedOutlines {
    private const val FILE = "placed-outlines.json"

    @Volatile var current: Map<Long, List<Point>> = emptyMap()
        private set
    @Volatile private var dir: File? = null

    /** Reads the kept outlines from [filesDir]; an unreadable file leaves none (the robot's outlines are shown). */
    fun load(filesDir: File) {
        dir = filesDir
        current = runCatching { decode(File(filesDir, FILE).takeIf { it.exists() }?.readText() ?: return) }.getOrDefault(emptyMap())
    }

    /**
     * Keeps [points] for the zone the robot recorded as [hash], and forgets the outlines of [replaced] (its former
     * identifiers). False when it could not be written.
     */
    @Synchronized
    fun keep(hash: Long, points: List<Point>, replaced: Collection<Long> = emptyList()): Boolean {
        // Passages too (2 points at least): 2026-12-25, user: a passage should keep its drawn points like an area; the
        // robot's copy ends on the edge of the areas, so a later edit or sync from it started with both ends refused.
        if (points.size < 2) return false
        val next = current - replaced.toSet() + (hash to points)
        return write(next)
    }

    /** Kept points of [hash] replaced by [points] ([MapSyncPlanner.shortZones] split: the robot's own outline). */
    fun replace(hash: Long, points: List<Point>): Boolean = if (points.size < 3) false else write(current + (hash to points))

    /** [map] with each kept zone drawn from its kept points; the robot's own shapes kept in [RobotMap.mammotionShapes]. */
    fun over(map: RobotMap, kept: Map<Long, List<Point>> = current): RobotMap {
        val own = map.originalShapes
        if (own.none { usable(it, kept[it.id]) }) return robotOwn(map)
        return map.copy(shapes = own.map { s -> kept[s.id]?.takeIf { usable(s, it) }?.let { s.copy(points = it) } ?: s },
            mammotionShapes = own)
    }

    /**
     * Kept points shown for [shape]: a zone's (3 points at least) or a passage's (2 at least). Routes still plan on the
     * robot's own passage ([planning]): it is the corridor the robot holds, and its placed ends lie deeper in the areas.
     */
    private fun usable(shape: MapShape, points: List<Point>?): Boolean = points != null &&
        ((shape.kind == ShapeKind.ZONE && points.size >= 3) || (shape.kind == ShapeKind.PASSAGE && points.size >= 2))

    /**
     * [map] (the robot's own outlines) for route planning, each kept zone replaced by its placed points widened by half
     * the chassis ([widened]): the points are where the mower's centre went, a robot outline is the chassis side, so the
     * widened points mean the same as the robot's outline without its wobble. A zone the robot saved short
     * ([fr.luba.poc.mapsync.MapSyncPlanner.recordedShort]) keeps the robot's outline: its points cover ground outside the
     * robot's task area.
     *
     * 2026-12-11, user: if waypoint maps exist they should be shown and used, they are more accurate than the wobbly
     * mower-driven ones. (1.43.9 planned on the robot's outlines because the raw points, read as the chassis side,
     * shrank every zone and no zone reached the base.)
     *
     * Never beyond the robot's own outline ([clipped]): the robot refuses to drive outside its task area. 2026-12-13: a
     * zone recorded as a U round a carport had placed points doubling back on themselves; widening filled the U, the
     * return to the dock was planned down the middle where the car was parked, and the robot's off-map protection
     * stopped it at the first metre outside its zone.
     */
    fun planning(map: RobotMap, kept: Map<Long, List<Point>> = current,
                 halfWidthM: Double = fr.luba.poc.obstacles.RobotEnvelope.active.halfWidthM): RobotMap {
        val own = map.originalShapes
        if (own.none { it.kind == ShapeKind.ZONE && kept[it.id] != null }) return robotOwn(map)
        return robotOwn(map).copy(shapes = own.map { s ->
            val placed = kept[s.id]?.takeIf { s.kind == ShapeKind.ZONE && it.size >= 3 && s.points.size >= 3 } ?: return@map s
            if (fr.luba.poc.mapsync.MapSyncPlanner.recordedShort(placed, s.points) != null) s
            else widened(placed, halfWidthM)?.let { clipped(it, s.points) }?.let { s.copy(points = it) } ?: s
        })
    }

    /** [points] (mower centre) pushed out by [halfWidthM], round corners, as one outline; null if it cannot be built. */
    fun widened(points: List<Point>, halfWidthM: Double): List<Point>? = runCatching {
        val f = org.locationtech.jts.geom.GeometryFactory()
        val ring = (points + points.first()).map { org.locationtech.jts.geom.Coordinate(it.x, it.y) }.toTypedArray()
        val grown = f.createPolygon(ring).buffer(0.0).buffer(halfWidthM, 4)
        val outer = (0 until grown.numGeometries).map { grown.getGeometryN(it) }.filterIsInstance<org.locationtech.jts.geom.Polygon>().maxByOrNull { it.area }
            ?: return@runCatching null
        val simple = org.locationtech.jts.simplify.TopologyPreservingSimplifier.simplify(outer, 0.02) as org.locationtech.jts.geom.Polygon
        simple.exteriorRing.coordinates.dropLast(1).map { Point(it.x, it.y) }.takeIf { it.size >= 3 }
    }.getOrNull()

    /**
     * [outline] cut to the robot's own [robot] outline (largest piece), or null when that leaves less than [MIN_KEPT]
     * of the robot's area or has holes (the robot's outline is then used as it is).
     */
    fun clipped(outline: List<Point>, robot: List<Point>): List<Point>? = runCatching {
        val f = org.locationtech.jts.geom.GeometryFactory()
        fun polygon(points: List<Point>) = f.createPolygon((points + points.first()).map { org.locationtech.jts.geom.Coordinate(it.x, it.y) }.toTypedArray()).buffer(0.0)
        val own = polygon(robot)
        val cut = polygon(outline).intersection(own)
        val piece = (0 until cut.numGeometries).map { cut.getGeometryN(it) }.filterIsInstance<org.locationtech.jts.geom.Polygon>().maxByOrNull { it.area }
            ?: return@runCatching null
        // Holes would be filled again by taking the outer ring only.
        if (piece.area < MIN_KEPT * own.area || piece.numInteriorRing > 0) return@runCatching null
        piece.exteriorRing.coordinates.dropLast(1).map { Point(it.x, it.y) }.takeIf { it.size >= 3 }
    }.getOrNull()

    /** Share of the robot's zone area the clipped outline must keep ([clipped]). */
    const val MIN_KEPT = 0.8

    /** [map] as the robot holds it, without kept outlines (what the Mammotion cache saves). */
    fun robotOwn(map: RobotMap): RobotMap = if (map.mammotionShapes == null) map else map.copy(shapes = map.originalShapes, mammotionShapes = null)

    private fun write(next: Map<Long, List<Point>>): Boolean {
        val d = dir
        if (d != null) {
            val ok = runCatching {
                val f = File(d, FILE); val tmp = File(d, "$FILE.tmp")
                tmp.writeText(encode(next)); check(tmp.renameTo(f))
            }.isSuccess
            if (!ok) return false
        }
        current = next
        return true
    }

    fun encode(kept: Map<Long, List<Point>>): String {
        val zones = JSONArray()
        kept.forEach { (id, pts) ->
            zones.put(JSONObject().put("id", id.toString()).put("points", JSONArray().apply { pts.forEach { put(JSONArray().put(it.x).put(it.y)) } }))
        }
        return JSONObject().put("schemaVersion", 1).put("zones", zones).toString()
    }

    fun decode(text: String): Map<Long, List<Point>> {
        val zones = JSONObject(text).getJSONArray("zones")
        return (0 until zones.length()).associate { i ->
            val o = zones.getJSONObject(i)
            val pts = o.getJSONArray("points")
            o.getString("id").toLong() to (0 until pts.length()).map { j -> pts.getJSONArray(j).let { Point(it.getDouble(0), it.getDouble(1)) } }
        }
    }
}
