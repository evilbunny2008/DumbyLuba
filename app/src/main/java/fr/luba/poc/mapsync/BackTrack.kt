package fr.luba.poc.mapsync

import fr.luba.poc.map.Point

/**
 * The robot's own recent track, for backing straight along it. 2026-12-09: on loose gravel the robot drifted left
 * off a recorded outline; the point of the outline 0.5 m back then lay beside it (80°), not behind it, the straight
 * back-off was refused and the whole outline abandoned. The track the robot actually drove is behind it by construction.
 */
class BackTrack(private val capacity: Int = 60, private val stepM: Double = 0.05) {
    private val points = ArrayDeque<Point>()

    fun add(p: Point) {
        val last = points.lastOrNull()
        if (last != null && last.distance(p) < stepM) return
        points.addLast(p)
        while (points.size > capacity) points.removeFirst()
    }

    fun clear() = points.clear()

    fun snapshot(): List<Point> = points.toList()

    companion object {
        /** Point [meters] back along [track] (oldest first) from [here], or null if the track is shorter. */
        fun behind(track: List<Point>, here: Point, meters: Double): Point? {
            var left = meters
            var from = here
            for (i in track.indices.reversed()) {
                val p = track[i]
                val d = from.distance(p)
                if (d >= left) {
                    val f = left / d
                    return Point(from.x + (p.x - from.x) * f, from.y + (p.y - from.y) * f)
                }
                left -= d; from = p
            }
            return null
        }
    }
}
