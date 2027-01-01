package fr.luba.poc.ble

import fr.luba.poc.map.Point
import fr.luba.poc.simulation.RobotRouteUi
import fr.luba.poc.simulation.RoutePhase
import fr.luba.poc.vision.CameraCheck
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.json.JSONArray
import org.json.JSONObject

/**
 * State of a mowing run by the gateway, sent to the watching pilots about once a second
 * ([fr.luba.poc.gateway.GatewayProtocol.MISSION_STATE_EVENT]) so that they show it as if they ran it: phase, status,
 * progress, the trail driven (new points only, the whole of it again every [RESYNC_MS] for a pilot that came in late)
 * and a pending camera question. The planned route only goes as a fingerprint ([planId]); a pilot showing another one
 * asks for it ([fr.luba.poc.gateway.MissionControl.PLAN]) and gets it whole ([encodePlan]). 2027-01-01: never sent, a
 * pilot restarted during a mowing drew what was left at its own last resume, or nothing, and no later change of route.
 */
object MissionMirror {
    /** Trail points per message: the whole message stays well under a gateway frame (16 KB). */
    const val MAX_POINTS = 500
    const val RESYNC_MS = 30_000L
    /** Unchanged state sent again this often anyway, so a pilot knows the gateway is still running the mowing. */
    const val KEEPALIVE_MS = 5_000L

    private fun points(list: List<Point>) = JSONArray().also { a ->
        list.forEach { p -> a.put(String.format(Locale.ROOT, "%.2f", p.x).toDouble()); a.put(String.format(Locale.ROOT, "%.2f", p.y).toDouble()) }
    }

    private fun decodePoints(a: JSONArray?): List<Point> =
        if (a == null) emptyList() else (0 until a.length() / 2).map { i -> Point(a.getDouble(2 * i), a.getDouble(2 * i + 1)) }

    private fun cm(v: Double) = Math.round(v * 100)

    /** Fingerprint of the planned route and of the part left out of this run, to the centimetre ([encodePlan] rounds to it). */
    fun planId(route: RobotRouteUi): Int {
        var id = 17
        fun add(list: List<Point>) { id = 31 * id + list.size; list.forEach { id = 31 * (31 * id + cm(it.x).hashCode()) + cm(it.y).hashCode() } }
        add(route.planned); route.outside.forEach(::add)
        return id
    }

    /** Fingerprint of the last route seen, worked out again only when its lists change (asked about once a second). */
    class PlanId {
        private var planned: List<Point>? = null
        private var outside: List<List<Point>>? = null
        private var id = 0
        fun of(route: RobotRouteUi): Int {
            if (route.planned !== planned || route.outside !== outside) { id = planId(route); planned = route.planned; outside = route.outside }
            return id
        }
    }

    /** The planned route, compressed, for [MissionChunks]. */
    fun encodePlan(route: RobotRouteUi): ByteArray {
        // Whole centimetres, as in [planId]: another rounding of the halves and the pilot would ask for the route for ever.
        fun whole(list: List<Point>) = points(list.map { Point(cm(it.x) / 100.0, cm(it.y) / 100.0) })
        val json = JSONObject().put("p", whole(route.planned)).put("o", JSONArray().also { a -> route.outside.forEach { a.put(whole(it)) } })
        return ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(json.toString().toByteArray()) } }.toByteArray()
    }

    /** Pilot side: [route] with the planned route of the gateway. */
    fun applyPlan(route: RobotRouteUi, data: ByteArray): RobotRouteUi {
        val json = JSONObject(GZIPInputStream(data.inputStream()).use { it.readBytes() }.toString(Charsets.UTF_8))
        val outside = json.getJSONArray("o")
        return route.copy(planned = decodePoints(json.getJSONArray("p")), outside = (0 until outside.length()).map { decodePoints(outside.getJSONArray(it)) })
    }

    /** Pilot side: does the state [text] announce another planned route than [shown]? False from a gateway that announces none. */
    fun planDiffers(text: String, shown: Int): Boolean = JSONObject(text).let { it.has("pl") && it.getInt("pl") != shown }

    /** Gateway side: what to send next, or null when nothing changed. */
    class Publisher {
        private var sentTrail = 0
        private var lastState = ""
        private var lastSentAt = 0L
        /** The first message carries the whole trail. */
        private var resyncAt = -RESYNC_MS
        private val plan = PlanId()

        fun next(route: RobotRouteUi, question: CameraCheck.Question?, now: Long): String? {
            val state = JSONObject().put("p", route.phase.name).put("r", route.running).put("s", route.started).put("t", route.status)
                .put("i", route.index).put("n", route.count).put("c", route.cutProgress ?: JSONObject.NULL).put("h", route.heightMm)
                .put("rc", route.rechargeCycles).put("pl", plan.of(route))
                .put("q", question?.let { JSONObject().put("id", it.id).put("label", it.label).put("score", it.score).put("at", it.at) } ?: JSONObject.NULL)
            val stateText = state.toString()
            val trail = route.trail
            val full = trail.size < sentTrail || now - resyncAt >= RESYNC_MS
            val fresh = if (full) decimate(trail) else trail.subList(sentTrail, minOf(trail.size, sentTrail + MAX_POINTS))
            if (!full && fresh.isEmpty() && stateText == lastState && now - lastSentAt < KEEPALIVE_MS) return null
            if (full) { resyncAt = now; sentTrail = trail.size } else sentTrail += fresh.size
            lastState = stateText; lastSentAt = now
            return state.put("full", full).put("tr", points(fresh)).toString()
        }

        private fun decimate(trail: List<Point>): List<Point> =
            if (trail.size <= MAX_POINTS) trail else (0 until MAX_POINTS).map { i -> trail[i * (trail.size - 1) / (MAX_POINTS - 1)] }
    }

    /** Pilot side: [route] updated from [text], and the camera question pending on the gateway (null: none). */
    fun apply(route: RobotRouteUi, text: String): Pair<RobotRouteUi, CameraCheck.Question?> {
        val j = JSONObject(text)
        val fresh = decodePoints(j.optJSONArray("tr"))
        val trail = if (j.optBoolean("full")) fresh else route.trail + fresh
        val phase = runCatching { RoutePhase.valueOf(j.getString("p")) }.getOrDefault(route.phase)
        val q = j.optJSONObject("q")?.let { CameraCheck.Question(it.getLong("id"), it.getString("label"), it.getInt("score"), it.getLong("at"), null) }
        return route.copy(phase = phase, running = j.getBoolean("r"), started = j.getBoolean("s"), status = j.getString("t"),
            index = j.getInt("i"), count = j.getInt("n"), cutProgress = if (j.isNull("c")) null else j.getDouble("c"),
            heightMm = j.getInt("h"), rechargeCycles = j.getInt("rc"), trail = trail) to q
    }
}
