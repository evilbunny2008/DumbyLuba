package fr.luba.poc.simulation

import org.json.JSONArray
import org.json.JSONObject

/**
 * Prepared edge of each edge of a leg handed to the gateway, kept with the checkpoint ([MissionCheckpoint.gatewayLeg]).
 * A pilot restarted while the gateway carried on alone (2026-12-15, the pilot left with the Wi-Fi out of range and
 * restarted) no longer has the route of that leg: with this map it credits what the gateway mowed instead of
 * mowing it again ([MissionCheckpoint.gatewayReached]).
 *
 * Stored as runs of consecutive prepared edges; leg edges without one (links between portions) are not in any run.
 */
data class GatewayLegMap(val legId: Int, val size: Int, val runs: List<Run>) {
    data class Run(val legFrom: Int, val engineFrom: Int, val count: Int)

    /** Prepared edge reached at leg edge [legIndex]: its own, or that of the last mapped edge before it; null before any. */
    fun reached(legIndex: Int): Int? {
        val run = runs.filter { it.legFrom <= legIndex }.maxByOrNull { it.legFrom } ?: return null
        return run.engineFrom + minOf(legIndex - run.legFrom, run.count - 1)
    }

    fun encode(): JSONObject = JSONObject().put("legId", legId).put("size", size)
        .put("runs", JSONArray().also { a -> runs.forEach { a.put(JSONArray().put(it.legFrom).put(it.engineFrom).put(it.count)) } })

    companion object {
        /** Map of a leg of [size] edges, [engineEdge] giving each one's prepared edge (null for a link). */
        fun of(legId: Int, size: Int, engineEdge: (Int) -> Int?): GatewayLegMap {
            val runs = ArrayList<Run>()
            var start = -1; var engineStart = 0; var count = 0
            for (i in 0 until size) {
                val e = engineEdge(i)
                if (e != null && count > 0 && e == engineStart + count) { count++; continue }
                if (count > 0) runs += Run(start, engineStart, count)
                if (e != null) { start = i; engineStart = e; count = 1 } else count = 0
            }
            if (count > 0) runs += Run(start, engineStart, count)
            return GatewayLegMap(legId, size, runs)
        }

        fun decode(j: JSONObject): GatewayLegMap {
            val a = j.getJSONArray("runs")
            return GatewayLegMap(j.getInt("legId"), j.getInt("size"), (0 until a.length()).map { i ->
                a.getJSONArray(i).let { r -> Run(r.getInt(0), r.getInt(1), r.getInt(2)) } })
        }
    }
}
