package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Exit line of the docking station learned from the robot's real exits, instead of the heading it publishes on the dock.
 *
 * 2026-12-01, Yuka mini on a loose dock: 173.5318° published on the dock at every docking, while the straight exits
 * (no steering) went 182°, 190° then 195°; the exit check stopped the robot twice ("Station exit deviated"). The line
 * actually taken is the dock's axis: it now sets the approach point, the base safety zone and the exit check, while
 * [restHeading] (the published heading on the dock) is what the robot is checked against before it moves.
 *
 * [point]: dock position when the exits were measured; [tracks]: the last [KEEP] directions taken (map convention, 0° = +x).
 */
data class DockExitMemory(val point: Point, val restHeading: Double, val tracks: List<Double>) {
    init {
        require(point.x.isFinite() && point.y.isFinite() && restHeading.isFinite() && tracks.isNotEmpty() && tracks.all { it.isFinite() })
    }

    /** Learned exit direction: circular mean of the kept tracks, in [0, 360). */
    val axis: Double get() = mean(tracks)

    /** Same dock: within [NEAR_M] of where it was learned, robot publishing the same heading on it. */
    fun appliesTo(station: Point, published: Double?): Boolean =
        station.distance(point) <= NEAR_M && (published == null || abs(RouteRecharge.headingError(restHeading, published)) <= REST_HEADING_DEG)

    /** Exit [track] measured from a dock at [station] with [published] on it: kept with the last ones, or a fresh memory. */
    fun with(station: Point, published: Double, track: Double): DockExitMemory =
        if (appliesTo(station, published)) copy(point = station, restHeading = published, tracks = turned((tracks + norm(track)).takeLast(KEEP)))
        else DockExitMemory(station, published, listOf(norm(track)))

    /** The dock turned away from the heading the robot publishes on it: degrees between them, or null under [TURNED_PROMPT_DEG]. */
    fun turnedBy(): Double? = abs(RouteRecharge.headingError(restHeading, axis)).takeIf { it >= TURNED_PROMPT_DEG }

    fun encode(): String = listOf(point.x, point.y, restHeading).joinToString("|") + "|" + tracks.joinToString(",")

    companion object {
        const val KEEP = 3
        /** The dock moved about 20 cm between two dockings on 2026-12-01: still the same dock. */
        const val NEAR_M = 0.4
        const val REST_HEADING_DEG = 5.0
        /** Distance from the dock over which the direction is measured: the [DockExit.GRACE_M] the exit check uses. */
        const val TRACK_M = DockExit.GRACE_M
        /** Shortest exit that still gives a direction (an exit stopped early). */
        const val MIN_TRACK_M = 0.6
        /** A direction further than this from the published heading is not a dock axis (pushed, slid): ignored. */
        const val MAX_OFFSET_DEG = 45.0

        fun decode(text: String?): DockExitMemory? = runCatching {
            val parts = requireNotNull(text).split('|')
            DockExitMemory(Point(parts[0].toDouble(), parts[1].toDouble()), parts[2].toDouble(), parts[3].split(',').map { it.toDouble() })
        }.getOrNull()

        /**
         * Direction of a straight exit from [start] (robot on the dock, publishing [published]) through the positions
         * [trail] that followed: towards the first one [TRACK_M] away, otherwise the last one if at least [MIN_TRACK_M]
         * away; null when too short or too far from [published].
         */
        fun track(start: Point, published: Double, trail: List<Point>): Double? {
            val far = trail.firstOrNull { it.distance(start) >= TRACK_M } ?: trail.lastOrNull()?.takeIf { it.distance(start) >= MIN_TRACK_M } ?: return null
            val direction = norm(Math.toDegrees(atan2(far.y - start.y, far.x - start.x)))
            return direction.takeIf { abs(RouteRecharge.headingError(published, it)) <= MAX_OFFSET_DEG }
        }

        /** Two exits this close to each other agree on a direction; further than [TURNED_DEG] from it, an older exit is from before the dock turned. */
        const val AGREE_DEG = 4.0
        const val TURNED_DEG = 5.0
        /** Gap between the learned line and the published heading from which the user is asked to set the station again. */
        const val TURNED_PROMPT_DEG = 12.0

        /** [tracks] without the older ones once the last two agree on another direction: a turned dock is followed in two exits. */
        internal fun turned(tracks: List<Double>): List<Double> {
            val last = tracks.takeLast(2)
            if (tracks.size <= 2 || abs(RouteRecharge.headingError(last[0], last[1])) > AGREE_DEG) return tracks
            val now = mean(last)
            return tracks.dropLast(2).filter { abs(RouteRecharge.headingError(now, it)) <= TURNED_DEG } + last
        }

        fun norm(degrees: Double): Double = ((degrees % 360.0) + 360.0) % 360.0

        private fun mean(angles: List<Double>): Double {
            val x = angles.sumOf { cos(Math.toRadians(it)) }; val y = angles.sumOf { sin(Math.toRadians(it)) }
            return norm(Math.toDegrees(atan2(y, x)))
        }
    }
}
