package fr.luba.poc.vision

import fr.luba.poc.i18n.tr

/** Object found in a camera frame: COCO [label], [score] 0..1, box normalised to the frame (0..1, y down). */
data class Detection(val label: String, val score: Float, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val area: Float get() = ((right - left).coerceAtLeast(0f)) * ((bottom - top).coerceAtLeast(0f))
}

/**
 * Which detections block the way of the mower, seen from its front camera (2026-12-02: the mower drove into the car
 * during a map sync; the ultrasonic slots stayed at 0 and only the lift and tilt stopped it).
 *
 * An object blocks when it is of a kind the mower must never touch ([LABELS]), scored at least [MIN_SCORE], overlaps
 * the band ahead of the mower ([AHEAD_LEFT]..[AHEAD_RIGHT]) and is near: its bottom in the lower part of the frame
 * ([NEAR_BOTTOM]). The camera sits a few centimetres above the ground with the horizon near mid-frame, so anything close
 * reaches down into the lower part; 2026-12-02 19:52, the shed 15 m away (bottom at 42 % of the height, "truck" 50 %)
 * stopped a map sync when a large box alone was enough.
 */
object ObstacleRules {
    /** COCO labels of EfficientDet-Lite0 that stop the mower: people, animals, vehicles and outdoor furniture. */
    val LABELS = setOf("person", "bicycle", "car", "motorcycle", "bus", "truck", "cat", "dog", "horse", "sheep", "cow",
        "bird", "bench", "chair", "couch", "suitcase", "sports ball", "skateboard", "potted plant", "fire hydrant", "backpack")
    const val MIN_SCORE = 0.45f
    const val AHEAD_LEFT = 0.2f
    const val AHEAD_RIGHT = 0.8f
    const val NEAR_BOTTOM = 0.6f

    fun blocking(detection: Detection): Boolean = detection.label in LABELS && detection.score >= MIN_SCORE &&
        detection.right > AHEAD_LEFT && detection.left < AHEAD_RIGHT && detection.bottom >= NEAR_BOTTOM

    /** Nearest blocking detection of a frame (lowest bottom edge first, then the best score), or null. */
    fun nearest(detections: List<Detection>): Detection? =
        detections.filter(::blocking).maxWithOrNull(compareBy<Detection> { it.bottom }.thenBy { it.score })

    /** Label shown to the user. */
    fun label(label: String): String = when (label) {
        "person" -> tr("Person", "Personne")
        "car" -> tr("Car", "Voiture")
        "truck" -> tr("Truck", "Camion")
        "bus" -> tr("Bus", "Bus")
        "bicycle" -> tr("Bicycle", "Vélo")
        "motorcycle" -> tr("Motorbike", "Moto")
        "dog" -> tr("Dog", "Chien")
        "cat" -> tr("Cat", "Chat")
        "bird" -> tr("Bird", "Oiseau")
        "chair", "bench", "couch" -> tr("Furniture", "Meuble")
        "potted plant" -> tr("Pot plant", "Plante en pot")
        "sports ball" -> tr("Ball", "Ballon")
        else -> label.replaceFirstChar { it.uppercase() }
    }
}

/**
 * Gateway-side decision, frame by frame: [Decision.Stop] when an obstacle is seen in [CONFIRM_OF] of the last
 * [CONFIRM_WINDOW] frames (one false detection never stops the mower), or when the video stops arriving while the mower
 * is driven automatically ([STALE_MS]: driving blind). After a stop, nothing more for [HOLD_MS] while the pilot stops.
 *
 * The staleness rule applies only once the stream has shown a frame since it was armed: the first frame takes 13–25 s
 * to arrive and every drive would otherwise stop at its start.
 */
class ObstacleWatch(private val staleMs: Long = STALE_MS, private val holdMs: Long = HOLD_MS) {
    sealed class Decision {
        data object None : Decision()
        data class Stop(val reason: String, val detection: Detection?, val stale: Boolean) : Decision()
    }

    private val recent = ArrayDeque<Detection?>()
    /** Display time of the latest frame analysed (0: none since armed). */
    var lastFrameAt = 0L
        private set
    private var heldUntil = 0L
    var live = false
        private set

    /** Watch (re)armed: a new drive, history forgotten. */
    private var armedAt = 0L

    /**
     * Watch (re)armed at [now]: a new drive, history forgotten. Only a frame displayed after [now] makes the stream live:
     * 2026-12-02 19:39, a frame left from the previous stream made it live and the drive stopped 9 s later as "stale".
     */
    fun arm(now: Long) { recent.clear(); lastFrameAt = 0L; live = false; heldUntil = 0L; armedAt = now }

    /** Detections of a frame displayed at [frameAt]. */
    fun frame(detections: List<Detection>, frameAt: Long, now: Long): Decision {
        if (frameAt > lastFrameAt && frameAt >= armedAt) { lastFrameAt = frameAt; live = true }
        recent.addLast(ObstacleRules.nearest(detections))
        while (recent.size > CONFIRM_WINDOW) recent.removeFirst()
        if (now < heldUntil) return Decision.None
        val seen = recent.filterNotNull()
        if (seen.size < CONFIRM_OF) return Decision.None
        val nearest = seen.last()
        heldUntil = now + holdMs; recent.clear()
        return Decision.Stop(tr("${ObstacleRules.label(nearest.label)} ahead (${(nearest.score * 100).toInt()} %)",
            "${ObstacleRules.label(nearest.label)} devant (${(nearest.score * 100).toInt()} %)"), nearest, stale = false)
    }

    /** Periodic check while the mower is driven automatically ([moving]). */
    fun tick(moving: Boolean, now: Long): Decision {
        if (!moving || !live || now < heldUntil || now - lastFrameAt <= staleMs) return Decision.None
        heldUntil = now + holdMs
        return Decision.Stop(tr("No camera image for ${(now - lastFrameAt) / 100 / 10.0} s: stopped until the view is back",
            "Aucune image caméra depuis ${(now - lastFrameAt) / 100 / 10.0} s : arrêt jusqu'au retour de la vue"), null, stale = true)
    }

    companion object {
        const val CONFIRM_OF = 2
        const val CONFIRM_WINDOW = 3
        const val STALE_MS = 2500L
        const val HOLD_MS = 5000L
    }
}
