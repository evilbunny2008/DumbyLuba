package fr.luba.poc.vision

/**
 * What a mowing does when the gateway camera stops the robot during a tracking handed to the gateway. Until 2026-12-06
 * every camera stop ended the mowing (Frontyard, 08:30–09:18: 10 vehicles and 11 lost images, each resumed by hand).
 * User: "obstacle detection shouldn't fail either, but move around the obstacle where possible".
 *
 * - An object the camera can place on the ground: a mission obstacle there, bypassed like a contact (the segment is
 *   deferred to the end of the mowing when no bypass fits). Fixed kinds ([VisionGround.FIXED]) are also saved, as before.
 * - A person or an animal, an object the camera cannot place, or a lost image: pause, then resume from where the robot
 *   stands; still there, the camera stops it again. At most [MAX_PAUSES] such pauses per mowing.
 */
object CameraStop {
    enum class Action { BYPASS, PAUSE }

    const val MAX_PAUSES = 12
    /** Wait before resuming after a lost image: the stream usually comes back within seconds. */
    const val STALE_SETTLE_MS = 5_000L
    /** Wait for a person or an animal to move away. */
    const val LIVING_SETTLE_MS = 10_000L
    /** A camera stop explains a tracking stopped by the gateway only this long after it arrived. */
    const val NOTE_MAX_AGE_MS = 15_000L

    /** [label]: kind seen, null for a lost image; [placed]: an obstacle could be put on the map for it. */
    fun action(label: String?, placed: Boolean): Action =
        if (label != null && label !in ObstacleRules.LIVING && placed) Action.BYPASS else Action.PAUSE

    fun settleMs(label: String?): Long = if (label in ObstacleRules.LIVING) LIVING_SETTLE_MS else STALE_SETTLE_MS
}
