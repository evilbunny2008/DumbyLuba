package fr.luba.poc.simulation

import fr.luba.poc.map.GateSide
import fr.luba.poc.map.Point

/** Stop on the route in front of the gate: edge [edge] cut at [at], waiting there for the gate opened from [side]. */
data class GateHold(val edge: Int, val at: Point, val side: GateSide) {
    /** The hold lies on the end of its edge: the route goes on with the next one. */
    fun resumeIndex(path: List<SimEdge>): Int = if (path[edge].b.distance(at) < GateCrossing.SAME_POINT_M) edge + 1 else edge
}

/**
 * Route going through the front gate (user, 2026-12-06): "if the mower needs to go beyond that location it should pause
 * the mower there until notified the gate is open, and vice versa with the outside location". The inside stop leaves
 * room for the gate to open towards it.
 *
 * A route goes through the gate when it passes the stop of one side ([NEAR_M]) and then reaches the stop of the other
 * side directly (within the straight distance between the stops plus [THROUGH_EXTRA_M]). It then holds at the point of
 * the route nearest to the first stop. A route that only passes one of the stops is not going through the gate.
 */
object GateCrossing {
    /** The route passes a gate stop when it comes this close to it. */
    const val NEAR_M = 1.0
    /** Route length allowed between the two stops beyond their straight distance (the way round the gate posts). */
    const val THROUGH_EXTRA_M = 4.0
    /** After the gate is opened from a side, no new hold on that side while the robot is this close to its stop. */
    const val RELEASED_M = 2.0
    /** Holds closer than this to the robot along the route are behind it (already there). */
    const val SAME_POINT_M = 0.05

    private data class Pass(val edge: Int, val at: Point, val along: Double, val gap: Double)

    /**
     * Next hold of [path] from edge [from], the robot at [robot] (null: from the start of that edge). [released]: side
     * whose gate was just opened, skipped while the robot is still within [RELEASED_M] of its stop.
     */
    fun next(path: List<SimEdge>, from: Int, robot: Point?, inside: Point?, outside: Point?, released: GateSide? = null): GateHold? {
        if (inside == null || outside == null || from !in path.indices) return null
        val stops = mapOf(GateSide.INSIDE to inside, GateSide.OUTSIDE to outside)
        val passes = stops.mapValues { (_, stop) -> passes(path, from, robot, stop) }
        val through = inside.distance(outside) + THROUGH_EXTRA_M
        return GateSide.entries.flatMap { side ->
            val other = passes.getValue(if (side == GateSide.INSIDE) GateSide.OUTSIDE else GateSide.INSIDE)
            val stop = stops.getValue(side)
            passes.getValue(side)
                .filterNot { side == released && robot != null && robot.distance(stop) < RELEASED_M }
                .filter { pass -> other.any { it.along > pass.along && it.along - pass.along <= through } }
                .map { side to it }
        }.minByOrNull { it.second.along }?.let { (side, pass) -> GateHold(pass.edge, pass.at, side) }
    }

    /** Closest points of the route to [stop], one per visit within [NEAR_M], with their distance along the route. */
    private fun passes(path: List<SimEdge>, from: Int, robot: Point?, stop: Point): List<Pass> {
        val visits = mutableListOf<Pass>()
        var current: Pass? = null
        var along = 0.0
        for (i in from until path.size) {
            val edge = path[i]
            val length = edge.meters
            val start = if (i == from && robot != null && length > 0) project(edge, robot).coerceIn(0.0, 1.0) else 0.0
            val t = (if (length > 0) project(edge, stop) else 0.0).coerceIn(start, 1.0)
            val at = Point(edge.a.x + (edge.b.x - edge.a.x) * t, edge.a.y + (edge.b.y - edge.a.y) * t)
            val pass = Pass(i, at, along + (t - start) * length, at.distance(stop))
            if (pass.gap <= NEAR_M && pass.along >= SAME_POINT_M) {
                // Same visit while the route stays near the stop: keep its closest point.
                current = if (current == null) pass else if (pass.gap < current.gap) pass else current
            } else if (current != null && pass.gap > NEAR_M) { visits += current; current = null }
            along += (1 - start) * length
        }
        current?.let { visits += it }
        return visits
    }

    private fun project(edge: SimEdge, p: Point): Double {
        val dx = edge.b.x - edge.a.x; val dy = edge.b.y - edge.a.y
        return ((p.x - edge.a.x) * dx + (p.y - edge.a.y) * dy) / (dx * dx + dy * dy)
    }
}
