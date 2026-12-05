package fr.luba.poc.vision

import fr.luba.poc.i18n.tr
import fr.luba.poc.map.Point
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.obstacles.ObstacleIncident
import fr.luba.poc.obstacles.ObstacleKind
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Where a camera stop's object stands on the map, from its box in the robot's front camera frame: the bottom edge of the
 * box is where the object meets the ground, at a distance given by the camera's height and how far below the horizon
 * ([ObstacleRules.HORIZON]) that edge is (flat ground, pinhole camera); the box centre gives its bearing and its width
 * its size. An estimate (±30 % in distance): the obstacle is saved with a margin, and the user can move it.
 *
 * 2026-12-03 08:37: a map sync stopped (rightly) in front of an outdoor chair standing on the zone's edge. The user
 * wants the outline to go round such fixed objects: they are saved as local obstacles ([FIXED]) and the sync outlines
 * bend round them ([fr.luba.poc.mapsync.MapSyncPlanner.trace]). People, animals and vehicles move: never saved.
 */
object VisionGround {
    /** Kinds that stay where they are: saved as obstacles when they stop the robot. */
    val FIXED = setOf("bench", "chair", "couch", "potted plant", "vase", "fire hydrant")
    /** Camera height above the ground (Yuka mini front camera, estimated: not measured yet). */
    const val CAMERA_HEIGHT_M = 0.15
    /** Camera lens behind the front bumper (estimated). */
    const val CAMERA_BEHIND_BUMPER_M = 0.10
    /** Vertical field of view of the 640×480 stream (4:3, estimated). */
    const val VERTICAL_FOV_DEG = 75.0
    /** Nearest and farthest distances accepted from the camera (a box touching the horizon is far and unreliable). */
    const val MIN_DISTANCE_M = 0.2
    const val MAX_DISTANCE_M = 2.5
    const val MIN_RADIUS_M = 0.15
    const val MAX_RADIUS_M = 1.0
    /** Safety margin of a saved camera obstacle: the distance is an estimate. */
    const val MARGIN_M = 0.2

    /** Focal lengths, in frame heights and in frame widths. */
    private val fy = 0.5 / tan(Math.toRadians(VERTICAL_FOV_DEG / 2))
    private val fx = fy * 3.0 / 4.0

    data class Spot(val center: Point, val radiusM: Double, val distanceM: Double)

    /** Ground distance from the camera to the near (bottom) edge of [detection], or null when too close to the horizon. */
    fun groundDistance(detection: Detection): Double? {
        val below = detection.bottom - ObstacleRules.HORIZON
        if (below <= 0.02) return null
        return (CAMERA_HEIGHT_M * fy / below).coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M)
    }

    /** Metres of ground across the whole frame width at [distanceM] from the camera. */
    fun metresAcross(distanceM: Double): Double = distanceM / fx

    /**
     * Ground spot of [detection] seen from a robot at [robot] heading [headingDeg] (map convention, degrees anticlockwise
     * from +x), its front bumper [bumperM] ahead of the reference point. Null when the box does not reach below the
     * horizon enough to place it.
     */
    fun locate(detection: Detection, robot: Point, headingDeg: Double, bumperM: Double): Spot? {
        val below = detection.bottom - ObstacleRules.HORIZON
        if (below <= 0.02) return null
        val ahead = (CAMERA_HEIGHT_M * fy / below).coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M)
        // Lateral offsets measured on the ground at that distance; image right is the robot's right.
        val toMetres = ahead / fx
        val right = ((detection.left + detection.right) / 2 - 0.5) * toMetres
        val radius = ((detection.right - detection.left) / 2 * toMetres).coerceIn(MIN_RADIUS_M, MAX_RADIUS_M)
        // The bottom edge is the near side of the object: its centre lies about one radius further.
        val forward = (bumperM - CAMERA_BEHIND_BUMPER_M).coerceAtLeast(0.0) + ahead + radius
        val h = Math.toRadians(headingDeg)
        val center = Point(robot.x + forward * cos(h) + right * sin(h), robot.y + forward * sin(h) - right * cos(h))
        return Spot(center, radius, ahead)
    }

    /**
     * Obstacle to save for [spot] of [detection]: a new one, or the saved obstacle it overlaps grown to the smallest
     * disc covering both (two looks at the same chair from different places). [robot]: where the robot stood.
     */
    fun obstacle(detection: Detection, spot: Spot, known: List<LocalObstacle>, robot: Point, now: Long, id: () -> String): LocalObstacle {
        val near = known.minByOrNull { Point(it.x, it.y).distance(spot.center) }
            ?.takeIf { Point(it.x, it.y).distance(spot.center) <= it.radiusM + spot.radiusM }
        val incident = ObstacleIncident(now, "camera_${detection.label}", String.format(Locale.ROOT,
            "score=%.2f; box=%.2f,%.2f,%.2f,%.2f; distance=%.2f m", detection.score, detection.left, detection.top, detection.right, detection.bottom, spot.distanceM), robot.x, robot.y)
        if (near == null) return LocalObstacle(id(), ObstacleKind.OTHER, spot.center.x, spot.center.y, spot.radiusM, MARGIN_M, createdAtMs = now, updatedAtMs = now,
            label = tr("${ObstacleRules.label(detection.label)} seen by the camera", "${ObstacleRules.label(detection.label)} vu par la caméra")).withIncident(incident)
        val d = Point(near.x, near.y).distance(spot.center)
        val grown = if (d + spot.radiusM <= near.radiusM) near else if (d + near.radiusM <= spot.radiusM) near.edited(x = spot.center.x, y = spot.center.y, radiusM = spot.radiusM, atMs = now) else {
            val r = ((d + near.radiusM + spot.radiusM) / 2).coerceAtMost(LocalObstacle.MAX_RADIUS_M)
            val t = (r - near.radiusM) / d
            near.edited(x = near.x + (spot.center.x - near.x) * t, y = near.y + (spot.center.y - near.y) * t, radiusM = r, atMs = now)
        }
        return grown.withIncident(incident)
    }
}

/**
 * Saved obstacles the pilot's plans go round, handed to the gateway's camera watch ([GatewayVision.knownDiscs]).
 *
 * 2026-12-03 18:54: the camera saved the patio chair, the outline of "Back patio plus Driveway" was planned again round
 * it, and the retry stopped again for the same chair beside the path: the camera's band ahead (±0.35 m at 0.57 m) is
 * wider than the plan's clearance. Furniture ([VisionGround.FIXED]) that the camera places on one of these discs is
 * already planned round and no longer stops the robot; anything new, moved or living still does, and the bumper stays.
 */
object KnownDiscs {
    data class Disc(val x: Double, val y: Double, val radiusM: Double)

    /** Discs of the saved obstacles, margin included (every planner keeps the robot outside it). */
    fun of(obstacles: List<LocalObstacle>): List<Disc> = obstacles.map { Disc(it.x, it.y, it.radiusM + it.marginM) }

    /** `x,y,r;x,y,r` (metres, 2 decimals), after the armed byte of the VISION frame. */
    fun encode(discs: List<Disc>): String =
        discs.joinToString(";") { String.format(Locale.ROOT, "%.2f,%.2f,%.2f", it.x, it.y, it.radiusM) }

    /** Discs of a VISION frame payload after its first byte; malformed entries are dropped. */
    fun decode(text: String): List<Disc> = text.split(';').mapNotNull { entry ->
        val v = entry.split(',').map { it.trim().toDoubleOrNull() ?: return@mapNotNull null }
        if (v.size != 3 || v.any { !it.isFinite() } || v[2] <= 0) null else Disc(v[0], v[1], v[2])
    }

    /**
     * True when [detection] is furniture the camera places on one of [discs] (spot overlapping the disc: the distance is
     * a ±30 % estimate), seen from [robot] heading [headingDeg]. Unknown position or heading: false (it stops as before).
     */
    fun planned(detection: Detection, discs: List<Disc>, robot: Point?, headingDeg: Double?, bumperM: Double): Boolean {
        if (detection.label !in VisionGround.FIXED || discs.isEmpty() || robot == null || headingDeg == null) return false
        val spot = VisionGround.locate(detection, robot, headingDeg, bumperM) ?: return false
        return discs.any { Point(it.x, it.y).distance(spot.center) <= it.radiusM + spot.radiusM }
    }
}
