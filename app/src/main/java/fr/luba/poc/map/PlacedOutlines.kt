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
        if (points.size < 3) return false
        val next = current - replaced.toSet() + (hash to points)
        return write(next)
    }

    /** Kept points of [hash] replaced by [points] ([MapSyncPlanner.shortZones] split: the robot's own outline). */
    fun replace(hash: Long, points: List<Point>): Boolean = if (points.size < 3) false else write(current + (hash to points))

    /** [map] with each kept zone drawn from its kept points; the robot's own shapes kept in [RobotMap.mammotionShapes]. */
    fun over(map: RobotMap, kept: Map<Long, List<Point>> = current): RobotMap {
        val own = map.originalShapes
        if (own.none { it.kind == ShapeKind.ZONE && kept[it.id] != null }) return robotOwn(map)
        return map.copy(shapes = own.map { s -> kept[s.id]?.takeIf { s.kind == ShapeKind.ZONE && it.size >= 3 }?.let { s.copy(points = it) } ?: s },
            mammotionShapes = own)
    }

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
