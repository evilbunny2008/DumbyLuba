package fr.luba.poc.vision

import fr.luba.poc.i18n.tr
import fr.luba.poc.map.Point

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
 *
 * Something [TALL] standing close must also rise above the horizon ([HORIZON]) by at least [UPRIGHT] of how far it
 * drops below it: seen from a camera this low, a bench or a person whose base is near reaches high in the frame.
 * 2026-12-03 08:28, the roof's striped shadow on area B bricks was a "bench" (52 %) from 38 % to 97 % of the
 * height, flat on the ground, and stopped a map sync with the path clear; the real bench of 2026-12-02 21:54 (65 %)
 * went from 60 % up to 9 %.
 */
object ObstacleRules {
    /**
     * COCO labels of EfficientDet-Lite0 that stop the mower: people, animals, vehicles and outdoor furniture. Not "bird":
     * 2026-12-03 22:23, a twig on the gravel lit by the headlamp was a "bird" (54 %, 6 % of the frame wide) and stopped a
     * map sync; a real bird flies off long before a mower at walking pace reaches it.
     *
     * "vase": a large pot seen close up, its plant mostly above the frame, 2026-12-03 22:29 (the robot pushed a pot on a
     * wheeled saucer during a map sync): the model scored the pot itself "potted plant" 0.26 at most and a bucket
     * beside it "vase" 0.48. A pot is avoided whichever of the two the model calls it.
     *
     * Not "fire hydrant": 2026-12-10, a route crossing the carport stopped on a "fire hydrant" (76 %, right of the frame),
     * found no way round the obstacle it placed in the narrow passage and put the rest of that stretch off. User: most
     * hydrants in NSW are in the ground, and not under carports either. The model learnt street hydrants standing up;
     * here the label can only be something else, and the bumper still stops the mower on anything real.
     */
    val LABELS = setOf("person", "bicycle", "car", "motorcycle", "bus", "truck", "cat", "dog", "horse", "sheep", "cow",
        "bench", "chair", "couch", "suitcase", "sports ball", "skateboard", "potted plant", "vase", "backpack")
    /** People and animals: they move, so an outline drawn round the garden's fixtures says nothing about them. */
    val LIVING = setOf("person", "cat", "dog", "horse", "sheep", "cow")
    /** Still stop the robot when a zone is recorded through plants ([PathAhead.throughPlants]): living things and vehicles. */
    val ALWAYS_STOP = LIVING + setOf("bicycle", "car", "motorcycle", "bus", "truck")
    const val MIN_SCORE = 0.45f
    const val AHEAD_LEFT = 0.2f
    const val AHEAD_RIGHT = 0.8f
    const val NEAR_BOTTOM = 0.6f
    /**
     * Kinds always taller than the camera: their box must reach above the horizon ([upright]). "sheep": 2026-12-07, a
     * patch of ground in the lower right corner (81–100 % of the height, 61 %) stopped a route with no sheep about.
     */
    val TALL = setOf("person", "bicycle", "car", "motorcycle", "bus", "truck", "horse", "cow", "sheep", "bench", "chair", "couch")
    /** Horizon of the front camera on level ground, fraction of the height from the top (fences 15 m away: 45–48 %). */
    const val HORIZON = 0.47f
    /** Height above the horizon a [TALL] box needs, as a fraction of its depth below it. */
    const val UPRIGHT = 0.3f

    /**
     * Where the rules look in the frame: horizon, near row and the band ahead. The robot camera's are the fixed fractions
     * above ([ROBOT_FRAME]); the gateway phone's camera through its prism has them from its geometry ([PhoneCamera.rules]).
     */
    data class FrameRules(val horizon: Float, val nearBottom: Float, val aheadLeft: Float, val aheadRight: Float)
    val ROBOT_FRAME = FrameRules(HORIZON, NEAR_BOTTOM, AHEAD_LEFT, AHEAD_RIGHT)

    fun blocking(detection: Detection, frame: FrameRules = PhoneCamera.frameRules()): Boolean = detection.label in LABELS && detection.score >= MIN_SCORE &&
        detection.right > frame.aheadLeft && detection.left < frame.aheadRight && detection.bottom >= frame.nearBottom && upright(detection, frame)

    /** False for a [TALL] kind whose box lies flat on the ground: a pattern of the ground, not an object standing on it. */
    fun upright(detection: Detection, frame: FrameRules = PhoneCamera.frameRules()): Boolean = detection.label !in TALL ||
        frame.horizon - detection.top >= UPRIGHT * (detection.bottom - frame.horizon)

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
        "vase" -> tr("Pot", "Pot")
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
        /**
         * Driving blind this long stops the robot. 2.5 s until 1.39.11: six stops in 30 minutes on 2026-12-07, each for a
         * stream that came back within seconds. User: wait longer or retry more on a lost image before failing. 4 s ≈
         * 1.9 m at full speed; the bumper still stops it on contact.
         */
        const val STALE_MS = 4000L
        const val HOLD_MS = 5000L
    }
}

/**
 * Whether the robot is driving, from its positions: moved at least [MOVING_M] within the last [WINDOW_MS]. The Yuka mini
 * reports its position about once a second; a pivot on the spot slides it a few centimetres (≈ 4 cm/s, 2026-12-03),
 * the slowest drive (station exit, ≈ 0.12 m/s) covers 0.3 m in the window.
 */
class MotionTrack {
    private val samples = ArrayDeque<Pair<Long, Point>>()

    fun clear() = samples.clear()

    fun add(at: Point, now: Long) {
        if (samples.lastOrNull()?.second != at) samples.addLast(now to at)
        while (samples.isNotEmpty() && now - samples.first().first > WINDOW_MS) samples.removeFirst()
    }

    fun moving(now: Long): Boolean {
        val recent = samples.filter { now - it.first <= WINDOW_MS }.map { it.second }
        return recent.any { a -> recent.any { b -> a.distance(b) >= MOVING_M } }
    }

    companion object {
        const val MOVING_M = 0.15
        const val WINDOW_MS = 2500L
    }
}
