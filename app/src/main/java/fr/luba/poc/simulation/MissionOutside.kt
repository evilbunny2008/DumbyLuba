package fr.luba.poc.simulation

import fr.luba.poc.map.Point

/**
 * Cutting left out of the run in progress: the parts of the prepared route outside the portions still to cover
 * ([SmartResume.spans]), greyed on the map while the robot mows. User 2026-12-06: "I told the mower to do 42% to 100% of
 * the current area and it still shows the route for the whole area" — the range was greyed only before the start.
 */
object MissionOutside {
    fun of(edges: List<SimEdge>, spans: List<MissionSpan>): List<List<Point>> {
        val out = mutableListOf<List<Point>>()
        edges.forEachIndexed { i, edge ->
            if (!edge.cutting || edge.meters <= 1e-9) return@forEachIndexed
            val covered = spans.mapNotNull { span ->
                val from = when { i < span.from.edge -> return@mapNotNull null; i == span.from.edge -> at(edge, span.from.point); else -> 0.0 }
                val to = when { i < span.to.edge -> 1.0; i == span.to.edge && span.to.point != null -> at(edge, span.to.point); else -> return@mapNotNull null }
                (from to to).takeIf { it.second > it.first }
            }.sortedBy { it.first }
            var t = 0.0
            for ((s, e) in covered) { if (s > t) out += listOf(point(edge, t), point(edge, s)); t = maxOf(t, e) }
            if (t < 1.0) out += listOf(point(edge, t), edge.b)
        }
        // Consecutive pieces joined into polylines (fewer paths to draw).
        return out.fold(mutableListOf<MutableList<Point>>()) { acc, s ->
            val last = acc.lastOrNull()
            if (last != null && last.last().distance(s.first()) < 1e-9) last += s.last() else acc += s.toMutableList()
            acc
        }.filter { piece -> piece.zipWithNext().sumOf { (a, b) -> a.distance(b) } > 1e-6 }
    }

    private fun at(edge: SimEdge, p: Point?): Double {
        if (p == null) return 0.0
        val dx = edge.b.x - edge.a.x; val dy = edge.b.y - edge.a.y
        return (((p.x - edge.a.x) * dx + (p.y - edge.a.y) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
    }

    private fun point(edge: SimEdge, t: Double) = Point(edge.a.x + (edge.b.x - edge.a.x) * t, edge.a.y + (edge.b.y - edge.a.y) * t)
}
