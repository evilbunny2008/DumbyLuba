package fr.luba.poc.vision

import kotlin.math.max

/**
 * Size of a "dog" or "cat" that stopped the robot, to tell a dead leaf from an animal (2026-12-28: a curled leaf was a
 * "dog", 48 %, and stopped a mowing). Watch only: [GatewayVision] logs the size and what the rule would have said, and
 * every such object still stops the robot. It may drop a stop only once checked against small dogs standing and lying
 * down: the blades run, and the bumper would be all that is left.
 */
object SmallAnimal {
    val LABELS = setOf("dog", "cat")
    /** Both the width and the height seen are under this: no dog, even small and curled up. */
    const val MAX_SIZE_M = 0.15
    /** A surer detection is an animal whatever its size. */
    const val MAX_SCORE = 0.6f
    /** A box this close to the frame's edge may be cut off: its size is not known. */
    const val EDGE = 0.02f

    data class Size(val widthM: Double, val heightM: Double, val distanceM: Double)

    /**
     * Size of [detection] standing where its bottom edge meets the ground (flat ground, [CameraGeometry]); null when too
     * close to the horizon. [aspect]: frame width over height, for the vertical focal length (square pixels).
     */
    fun size(detection: Detection, geometry: CameraGeometry, aspect: Double): Size? {
        val away = geometry.distance(detection.bottom.toDouble()) ?: return null
        return Size((detection.right - detection.left) * away / geometry.fx, (detection.bottom - detection.top) * away / (geometry.fx * aspect), away)
    }

    /** The rule under test: small both ways, wholly in the frame and not sure. */
    fun tooSmall(detection: Detection, size: Size?): Boolean = detection.label in LABELS && size != null &&
        detection.score < MAX_SCORE && max(size.widthM, size.heightM) < MAX_SIZE_M &&
        detection.left > EDGE && detection.top > EDGE && detection.right < 1 - EDGE && detection.bottom < 1 - EDGE
}
