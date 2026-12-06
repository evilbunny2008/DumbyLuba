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

    /** Lost-image pauses in a row without this much driving between them before the mowing gives up. */
    const val MAX_STALE_STREAK = 8
    const val STALE_PROGRESS_M = 2.0

    /** Wait of the [streak]-th lost-image pause in a row: 5, 10, 20, then 30 s. */
    fun staleWaitMs(streak: Int): Long = (STALE_SETTLE_MS shl (streak - 1).coerceIn(0, 3)).coerceAtMost(30_000L)

    /** [label]: kind seen, null for a lost image; [placed]: an obstacle could be put on the map for it. */
    fun action(label: String?, placed: Boolean): Action =
        if (label != null && label !in ObstacleRules.LIVING && placed) Action.BYPASS else Action.PAUSE

    fun settleMs(label: String?): Long = if (label in ObstacleRules.LIVING) LIVING_SETTLE_MS else STALE_SETTLE_MS

    /**
     * Abort text of the gateway's own tracking stopped by its camera ([ObstacleWatch] reasons, either language), for
     * when its camera stop event never reached the pilot: 2026-12-06 10:14, gateway Wi-Fi cut 10:14:08–11, the stream
     * stalled with it, the event was lost and only "No camera image for 2.6 s: stopped until the view is back" came back
     * with the outcome. Paused like a lost image (the object, if any, could not be placed without its box).
     */
    fun aborted(text: String?): Boolean = text != null &&
        (ABORT_MARKERS.any { text.contains(it, ignoreCase = true) } || OBSTACLE_ABORT.containsMatchIn(text))

    /** Abort text of an obstacle seen ("Truck ahead (69 %)"), as opposed to a lost image. */
    fun obstacleAbort(text: String?): Boolean = text != null && OBSTACLE_ABORT.containsMatchIn(text)

    /** "Truck ahead (69 %)" / "Camion devant (69 %)": an obstacle stop whose event, and so its box, was lost. */
    private val OBSTACLE_ABORT = Regex("""\b(ahead|devant) \(\d{1,3} %\)""")

    private val ABORT_MARKERS = listOf("No camera image for", "Aucune image caméra depuis", "stopped until the view is back",
        "arrêt jusqu'au retour de la vue")
}
