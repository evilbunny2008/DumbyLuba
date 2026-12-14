package fr.luba.poc.map

import android.content.Context
import fr.luba.poc.Clock
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.quietly
import fr.luba.poc.simulation.MapBase
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Inputs of a failed route preparation, saved on the phone (`files/planning-dumps`, last [KEPT]) to replay it on a
 * computer. 2026-12-09: every zone failed ("Base entry axis outside the reachable passage", then "Empty free domain or
 * target") while the same map planned fine on the computer; the accesses, obstacles and avoided areas only exist on
 * the phone.
 */
object PlanningDump {
    private const val KEPT = 10

    private fun points(points: List<Point>) = JSONArray(points.map { JSONArray(listOf(it.x, it.y)) })

    fun json(stage: String, error: String, map: RobotMap, zoneIds: List<Long>, start: Point?, base: MapBase?,
             accesses: List<List<Point>>, obstacles: List<LocalObstacle>, avoidAreas: List<List<Point>>,
             settings: String?): JSONObject = JSONObject()
        .put("savedAt", Clock.now()).put("stage", stage).put("error", error)
        .put("zoneIds", JSONArray(zoneIds.map { it.toString() }))
        .put("start", start?.let { JSONArray(listOf(it.x, it.y)) })
        .put("base", base?.let { JSONObject().put("x", it.point.x).put("y", it.point.y).put("origin", it.origin)
            .put("influenceRadiusM", it.influenceRadiusM).put("entryHeadingDegrees", it.entryHeadingDegrees).put("approachDistanceM", it.approachDistanceM) })
        .put("shapes", JSONArray(map.shapes.map { s -> JSONObject().put("id", s.id.toString()).put("type", s.type).put("name", s.name).put("points", points(s.points)) }))
        .put("accesses", JSONArray(accesses.map(::points)))
        .put("obstacles", JSONArray(obstacles.map { o -> JSONObject().put("id", o.id).put("kind", o.kind.name).put("x", o.x).put("y", o.y)
            .put("radiusM", o.radiusM).put("marginM", o.marginM).put("label", o.label) }))
        .put("avoidAreas", JSONArray(avoidAreas.map(::points)))
        .put("settings", settings?.let { runCatching { JSONObject(it) }.getOrNull() })
        // Waypoint outlines kept on the phone, which routes plan on widened ([PlacedOutlines.planning]).
        .put("placed", JSONArray(PlacedOutlines.current.map { (id, pts) -> JSONObject().put("id", id.toString()).put("points", points(pts)) }))

    /** Saved off the main thread by the caller; never throws (a dump must not hide the error it records). */
    fun save(context: Context, dump: JSONObject) {
        quietly {
            val dir = File(context.getExternalFilesDir(null), "planning-dumps").apply { mkdirs() }
            File(dir, "planning-${dump.optLong("savedAt")}.json").writeText(dump.toString())
            dir.listFiles { f -> f.name.endsWith(".json") }?.sortedByDescending { it.name }?.drop(KEPT)?.forEach { it.delete() }
        }
    }
}
