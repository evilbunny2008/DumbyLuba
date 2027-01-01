package fr.luba.poc.vision

import android.content.Context
import androidx.core.content.edit
import fr.luba.poc.Clock
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.Point
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.quietly
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Wire text of the gateway's camera stop ([fr.luba.poc.gateway.GatewayProtocol.VISION_STOP_EVENT]): `label|score`
 * for an obstacle, `stale|seconds` for a stream that stopped arriving. The pilot rebuilds the text in its language.
 */
object VisionStopWire {
    const val STALE = "stale"
    /** `label|score|left|top|right|bottom`: the box lets the pilot place a fixed object on the map ([VisionGround]). */
    fun obstacle(detection: Detection) = listOf(detection.score, detection.left, detection.top, detection.right, detection.bottom)
        .joinToString("|", prefix = "${detection.label}|") { "%.2f".format(Locale.ROOT, it) }
    fun stale(seconds: Double) = "$STALE|${"%.1f".format(Locale.ROOT, seconds)}"

    private fun bare(wire: String) = wire.removePrefix("Gateway: ").removePrefix("Passerelle : ").trim()

    /** Detection carried by an obstacle stop, null for a stale stream or a wire without its box (older gateway). */
    fun detection(wire: String): Detection? {
        val parts = bare(wire).split('|')
        if (parts.size < 6 || parts[0] == STALE) return null
        val v = parts.drop(1).take(5).map { it.toFloatOrNull() ?: return null }
        return runCatching { Detection(parts[0], v[0], v[1], v[2], v[3], v[4]) }.getOrNull()
    }

    /** True for a stop text ([display], either language) of a stream that stopped arriving, not of an obstacle. */
    fun staleStop(text: String?): Boolean = text != null &&
        (text.contains("Gateway camera: no image") || text.contains("Caméra de la passerelle : aucune image"))

    /** Text shown on the pilot. */
    fun display(wire: String): String {
        // The pilot receives gateway event texts with the gateway's prefix.
        val (kind, value) = bare(wire).split('|').let { it[0] to it.getOrNull(1)?.toDoubleOrNull() }
        return if (kind == STALE) tr("Gateway camera: no image for ${value ?: "?"} s while driving, robot stopped",
            "Caméra de la passerelle : aucune image depuis ${value ?: "?"} s en roulant, robot arrêté")
        else tr("Gateway camera: ${ObstacleRules.label(kind)} ahead${value?.let { " (${(it * 100).toInt()} %)" } ?: ""}, robot stopped",
            "Caméra de la passerelle : ${ObstacleRules.label(kind)} devant${value?.let { " (${(it * 100).toInt()} %)" } ?: ""}, robot arrêté")
    }
}

/** What the gateway screen shows of its camera watch. */
data class VisionStatus(
    val enabled: Boolean = true,
    val armed: Boolean = false,
    /** The stream is wanted (armed, or lingering after a drive so the next one starts with the view up). */
    val wanted: Boolean = false,
    val live: Boolean = false,
    val text: String = tr("Camera watch idle", "Surveillance caméra au repos"),
    val inferenceMs: Long = 0,
    val lastStop: String? = null,
)

/**
 * Obstacle watch on the gateway phone (2026-12-02: the mower drove into the car during a map sync). While the robot is
 * driven automatically (the pilot's route, drive or map sync, or the gateway's own route tracking), the gateway takes
 * the robot's front camera stream ([fr.luba.poc.camera.CameraController], Mammotion account signed in on this phone),
 * runs [ObstacleDetector] on it a few times a second and stops the robot over Bluetooth when [ObstacleWatch] says so:
 * an obstacle ahead, or no image any more while driving. The pilot is told why ([VisionStopWire]); the frame is kept
 * in `files/vision`.
 */
object GatewayVision {
    private const val PREFS = "gateway_vision"
    private const val KEY_ENABLED = "enabled"
    /** Stream kept after a drive: the next drive (map sync item, mowing leg) starts with the view already up. */
    const val LINGER_MS = 120_000L
    /** Frames analysed per second, by thermal level (Android PowerManager THERMAL_STATUS_*). */
    fun intervalMs(thermal: Int): Long = when { thermal >= 3 -> 1000L; thermal >= 2 -> 400L; else -> 200L }
    private const val KEPT_PHOTOS = 30
    /** Cart model score logged ([cart]); the held-back test had carts at 0.69 and above, cart-free frames 0.59 at most. */
    const val CART_LOG = 0.6f
    private const val CART_KEPT = 300

    /**
     * The robot's Bluetooth stutters while it brings its camera stream up: both -2804 refusals the pilot ever logged
     * ("control delayed due to poor Bluetooth connection", 2026-12-02 19:30:56 and 21:25:21) came within 2 s of the
     * stream going live, on the first pivot of a drive. A drive waits until the stream has been live this long.
     */
    const val SETTLE_MS = 3_000L
    /** Longest wait for the stream before a drive starts anyway (refused token, no account, robot without camera…). */
    const val SETTLE_MAX_MS = 10_000L

    /** Wait still needed before driving: stream wanted but not live, or live for less than [SETTLE_MS]. */
    fun settleMs(enabled: Boolean, wanted: Boolean, live: Boolean, liveSince: Long, now: Long): Long = when {
        !enabled || !wanted -> 0L
        !live -> SETTLE_MS
        else -> (SETTLE_MS - (now - liveSince)).coerceAtLeast(0L)
    }

    @Volatile private var liveSince = 0L

    /** Wait still needed before the robot drives ([settleMs]), arming re-evaluated first. */
    fun settleMs(now: Long = Clock.now()): Long {
        refresh(now)
        val s = mutable.value
        return settleMs(s.enabled, s.wanted, s.live, liveSince, now)
    }

    /**
     * Mean luma (0..255) under which a frame counts as too dark to see obstacles: from dusk, or earlier on a cloudy
     * evening than the sun alone says ([fr.luba.poc.ble.DriveLamp]). 2026-12-02 21:30 the robot drove into the garden
     * cart with the headlamp off.
     */
    const val DARK_LUMA = 45
    /** Consecutive dark frames before the headlamp is asked for. */
    const val DARK_FRAMES = 2

    /** Mean luma of ARGB [pixels] (every [step]th one), 0..255. */
    fun meanLuma(pixels: IntArray, step: Int = 1): Int {
        var sum = 0L; var n = 0
        var i = 0
        while (i < pixels.size) {
            val c = pixels[i]
            sum += (299 * ((c shr 16) and 0xFF) + 587 * ((c shr 8) and 0xFF) + 114 * (c and 0xFF)) / 1000
            n++; i += step
        }
        return if (n == 0) 0 else (sum / n).toInt()
    }

    /** Sends the pilot the weeds seen ([WeedScan.encode]), gateway side. */
    @Volatile var weedReporter: ((String) -> Unit)? = null
    /** Weeds are sent at most this often, those of the frames in between together. */
    const val WEED_BATCH_MS = 1_000L
    private const val WEED_BATCH_MAX = 40
    private val weedBatch = ArrayList<WeedScan.Weed>()
    private var weedSentAt = 0L

    /**
     * Green [blobs] of a frame ([WeedScan.blobs]) during a "Seek weeds" mowing ([PathAhead.seekWeeds]): placed on the map
     * from the robot's pose and sent in batches. Nothing without a fresh pose.
     */
    @Synchronized fun weeds(blobs: List<WeedScan.Blob>, now: Long = Clock.now()) {
        if (!mutable.value.armed || !PathAhead.seekWeeds) { weedBatch.clear(); return }
        val here = position(); val h = heading()
        if (here != null && h != null) blobs.mapNotNullTo(weedBatch) { WeedScan.locate(it, here, h, RobotEnvelope.active.frontM) }
        if (weedBatch.isEmpty() || now - weedSentAt < WEED_BATCH_MS) return
        val text = WeedScan.encode(weedBatch.takeLast(WEED_BATCH_MAX))
        weedBatch.clear(); weedSentAt = now
        weedReporter?.let { report -> worker.execute { quietly { report(text) } } }
    }

    /** Asks the pilot for the headlamp (gateway side), once per drive. */
    @Volatile var darkReporter: (() -> Unit)? = null
    private var darkRun = 0
    private var darkAsked = false

    @Volatile private var pilotArmed = false
    @Volatile var autonomyRunning: () -> Boolean = { false }
    /** Robot position if fresh, from the gateway's robot link (null: unknown). */
    @Volatile var position: () -> Point? = { null }
    /** Robot heading (map convention, degrees) with a fresh position, null if unknown. */
    @Volatile var heading: () -> Double? = { null }
    /** Saved obstacles the pilot's plans go round ([KnownDiscs]): furniture placed on one of them does not stop the robot. */
    @Volatile var knownDiscs: List<KnownDiscs.Disc> = emptyList()
    /** Detections of furniture already planned round, since the app started (shown on the gateway). */
    @Volatile var plannedSkipped = 0L
    /** Detections ignored because they stood beside the route ahead ([PathAhead]). */
    @Volatile var besideSkipped = 0L
        private set
    /** Detections ignored during a map sync recording because they stood outside the outline ([PathAhead.outside]). */
    @Volatile var outsideSkipped = 0L
        private set
    /** Detections driven through in a zone recorded through plants ([PathAhead.throughPlants]). */
    @Volatile var plantsSkipped = 0L
    /** Detections dropped because the user said to ignore them there ([CameraCheck]). */
    @Volatile var ignoredSkipped = 0L
        private set
    private val track = MotionTrack()

    /** Gateway log ([VisionDriveStats]): what the watch saw on each drive. */
    @Volatile var tracer: ((event: String, detail: String, fields: Map<String, Any?>) -> Unit)? = null
    private val drive = VisionDriveStats()
    private var skippedAtArm = LongArray(4)
    private fun skipped() = longArrayOf(plannedSkipped, besideSkipped, outsideSkipped, plantsSkipped)
    private fun trace(event: String, detail: String, fields: Map<String, Any?>) {
        val target = tracer ?: return
        worker.execute { quietly { target(event, detail, fields) } }
    }

    /** Stop written by the gateway's robot link (wire text for the pilot). */
    @Volatile var stopper: ((wire: String, reason: String) -> Unit)? = null
    /** Marked stop frame for the pilot ([VisionPhotoWire]): time, name stem, JPEG. */
    @Volatile var photoSender: ((at: Long, stem: String, jpeg: ByteArray) -> Unit)? = null
    private var disarmedAt = 0L
    private val watch = ObstacleWatch()
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "gateway-vision-stop").apply { isDaemon = true } }
    private val mutable = MutableStateFlow(VisionStatus())
    val status: StateFlow<VisionStatus> = mutable.asStateFlow()

    fun load(context: Context) {
        val enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)
        mutable.value = mutable.value.copy(enabled = enabled)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_ENABLED, enabled) }
        mutable.value = mutable.value.copy(enabled = enabled)
        refresh()
    }

    /** The pilot says an automatic drive is (no longer) in progress. */
    fun pilotArmed(armed: Boolean) { pilotArmed = armed; refresh() }

    private val armedNow: Boolean get() = pilotArmed || autonomyRunning()

    /** Re-evaluates arming (call periodically: the gateway's own tracking has no event). */
    @Synchronized fun refresh(now: Long = Clock.now()) {
        val s = mutable.value
        val armed = s.enabled && armedNow
        if (armed && !s.armed) {
            watch.arm(now); track.clear(); darkRun = 0; darkAsked = false
            drive.arm(now); skippedAtArm = skipped()
            trace("vision_armed", "Camera watch armed for a drive", mapOf("live" to s.live))
        }
        if (!armed && s.armed) {
            disarmedAt = now
            val delta = skipped().mapIndexed { i, v -> v - skippedAtArm[i] }
            trace("vision_drive", "Camera watch over the drive", drive.summary(now) + mapOf("live" to s.live,
                "plannedSkipped" to delta[0], "besideSkipped" to delta[1], "outsideSkipped" to delta[2], "plantsSkipped" to delta[3]))
        }
        if (armed && s.armed && drive.windowDue(now)) trace("vision_window", "Camera watch, last seconds", drive.window(now) + mapOf("live" to s.live))
        val wanted = s.enabled && (armed || (disarmedAt != 0L && now - disarmedAt < LINGER_MS))
        if (armed != s.armed || wanted != s.wanted) mutable.value = s.copy(armed = armed, wanted = wanted,
            text = when {
                armed -> tr("Watching the camera during the drive", "Surveillance de la caméra pendant le trajet")
                wanted -> tr("Drive finished: camera kept for a while", "Trajet terminé : caméra gardée un moment")
                else -> tr("Camera watch idle", "Surveillance caméra au repos")
            })
    }

    /** Detections of a frame displayed at [frameAt]; [jpeg] kept if it stops the robot. */
    @Synchronized fun frame(context: Context, detections: List<Detection>, frameAt: Long, jpeg: ByteArray, inferenceMs: Long, now: Long = Clock.now(), luma: Int? = null) {
        val s = mutable.value
        if (!s.live) liveSince = now
        mutable.value = s.copy(live = true, inferenceMs = inferenceMs)
        if (!s.armed) return
        drive.frame(detections, now)
        if (luma != null && dark(luma)) darkReporter?.let { report -> worker.execute { quietly { report() } } }
        // An object ahead matters while the robot drives: standing or pivoting in front of a known chair (a map sync
        // planned again round it, 2026-12-03) is not a reason to stop. Unknown position: watched as before.
        val here = position()
        if (here != null) track.add(here, now)
        val moving = if (here == null || track.moving(now)) detections else emptyList()
        val discs = knownDiscs
        val planned = if (discs.isEmpty() || moving.isEmpty()) moving else {
            val h = heading()
            moving.filterNot { ObstacleRules.blocking(it) && KnownDiscs.planned(it, discs, here, h, RobotEnvelope.active.frontM) }
                .also { if (it.size < moving.size) plannedSkipped += moving.size - it.size }
        }
        // Beside the route rather than on it ([PathAhead], 2026-12-05 15:44: the parked car on the left, the route turning
        // right): not a reason to stop. Without a known route or position, every object in the band ahead stops as before.
        val route = PathAhead.route()
        val h = heading()
        val seen = if (here == null || h == null || route.size < 2 || planned.isEmpty()) planned else {
            val envelope = RobotEnvelope.active
            planned.filterNot { ObstacleRules.blocking(it) && PathAhead.beside(it, here, h, envelope.frontM, envelope.halfWidthM, route) }
                .also { if (it.size < planned.size) besideSkipped += planned.size - it.size }
        }
        // Map sync recording: the outline was drawn round what is in the way, so an object entirely outside it does not
        // stop the recording (2026-12-05 19:33, the utility box beside Area A's corner). People and animals move:
        // they stop it wherever they are.
        val outline = PathAhead.outline
        val outlineKept = if (here == null || h == null || outline.size < 3 || seen.isEmpty()) seen else {
            val envelope = RobotEnvelope.active
            seen.filterNot { ObstacleRules.blocking(it) && it.label !in ObstacleRules.LIVING && PathAhead.outside(it, here, h, envelope.frontM, outline) }
                .also { if (it.size < seen.size) outsideSkipped += seen.size - it.size }
        }
        // A vehicle beyond the map's areas ([PathAhead.offMap]): reached only by leaving the map, which the tracking stops.
        val areas = PathAhead.areas
        val onMap = if (here == null || h == null || areas.isEmpty() || outlineKept.isEmpty()) outlineKept else {
            val envelope = RobotEnvelope.active
            outlineKept.filterNot { ObstacleRules.blocking(it) && PathAhead.offMap(it, here, h, envelope.frontM, areas) }
                .also { if (it.size < outlineKept.size) outsideSkipped += outlineKept.size - it.size }
        }
        // Zone recorded through plants (user, 2026-12-05: weeping plants on Area A's edge): only people, animals and
        // vehicles stop it; the model reads foliage as pots, chairs and benches.
        val planted = if (!PathAhead.throughPlants && !PathAhead.seekWeeds) onMap else onMap.filter { !ObstacleRules.blocking(it) || it.label in ObstacleRules.ALWAYS_STOP }
            .also { if (it.size < onMap.size) plantsSkipped += onMap.size - it.size }
        // Detections the user said to ignore here, from the frame of an earlier stop ([CameraCheck]).
        val ignored = PathAhead.ignored
        val kept = if (ignored.isEmpty() || planted.isEmpty()) planted else planted.filterNot { CameraCheck.isIgnored(it.label, here, ignored) }
            .also { if (it.size < planted.size) ignoredSkipped += planted.size - it.size }
        when (val decision = watch.frame(kept, frameAt, now)) {
            ObstacleWatch.Decision.None -> Unit
            is ObstacleWatch.Decision.Stop -> {
                val detection = decision.detection ?: return
                // The stop first; the photo (marked, kept here and sent to the pilot) after it, on the worker.
                stop(VisionStopWire.obstacle(detection), decision.reason)
                keep(context, jpeg, detection, now)
                if (detection.label in SmallAnimal.LABELS) traceAnimal(detection, jpeg)
            }
        }
    }

    /** Size of the animal that just stopped the robot, and whether [SmallAnimal] would have let it pass (log only). */
    private fun traceAnimal(detection: Detection, jpeg: ByteArray) {
        val geometry = PhoneCamera.watchGeometry()
        val aspect = PhoneCamera.jpegSize(jpeg)?.let { (w, h) -> w.toDouble() / h } ?: (4.0 / 3.0)
        val size = SmallAnimal.size(detection, geometry, aspect)
        trace("vision_animal_size", "Animal stop: size seen, nothing ignored", mapOf("label" to detection.label, "score" to detection.score,
            "widthM" to size?.widthM, "heightM" to size?.heightM, "distanceM" to size?.distanceM, "measuredCamera" to geometry.calibrated,
            "wouldIgnore" to SmallAnimal.tooSmall(detection, size)))
    }

    /** One more frame of [luma]: true once [DARK_FRAMES] dark frames in a row, once per arming. */
    internal fun dark(luma: Int): Boolean {
        darkRun = if (luma < DARK_LUMA) darkRun + 1 else 0
        if (darkAsked || darkRun < DARK_FRAMES) return false
        darkAsked = true
        return true
    }

    /** Frames the cart model ([CartDetector], watch only) scored at least [CART_LOG] during drives. */
    @Volatile var cartSeen = 0
        private set
    @Volatile var cartBest = 0f
        private set
    private var cartSavedAt = 0L

    /**
     * Watch only (2026-12-06): the cart model's best box of a frame, while the watch is armed. Frames scoring at least
     * [CART_LOG] are saved (one a second at most, the last [CART_KEPT]) with the score, box and robot pose in
     * `files/vision_cart/cart.csv`, to measure on real mowing how often it fires on the cart and on anything else.
     * Nothing stops or steers on it.
     */
    @Synchronized fun cart(context: Context, detection: Detection?, jpeg: ByteArray, inferenceMs: Long, now: Long = Clock.now()) {
        if (detection == null || !mutable.value.armed) return
        if (detection.score > cartBest) cartBest = detection.score
        if (detection.score < CART_LOG) return
        cartSeen++
        if (now - cartSavedAt < 1000L || jpeg.isEmpty()) return
        cartSavedAt = now
        val here = position(); val h = heading()
        val line = String.format(Locale.ROOT, "%d,%.3f,%.3f,%.3f,%.3f,%.3f,%s,%s,%s,%d\n", now, detection.score, detection.left,
            detection.top, detection.right, detection.bottom, here?.x?.let { "%.2f".format(Locale.ROOT, it) } ?: "",
            here?.y?.let { "%.2f".format(Locale.ROOT, it) } ?: "", h?.let { "%.0f".format(Locale.ROOT, it) } ?: "", inferenceMs)
        worker.execute {
            quietly {
                val dir = File(context.getExternalFilesDir(null), "vision_cart").apply { mkdirs() }
                File(dir, "$now-cart-${"%.2f".format(Locale.ROOT, detection.score)}.jpg").writeBytes(jpeg)
                File(dir, "cart.csv").appendText(line)
                dir.listFiles { f -> f.name.endsWith(".jpg") }?.sortedByDescending { it.name }?.drop(CART_KEPT)?.forEach { it.delete() }
            }
        }
    }

    /** Periodic check: stream gone while the robot is driven. */
    @Synchronized fun tick(now: Long = Clock.now()) {
        refresh(now)
        val s = mutable.value
        if (!s.armed) return
        // Lost image "while driving": only while the robot moves (positions of the last 2.5 s), not while the mowing pauses
        // with the robot stopped (2026-12-06 15:40). Unknown position: watched as before.
        val here = position()
        if (here != null) track.add(here, now)
        when (val decision = watch.tick(moving = here == null || track.moving(now), now = now)) {
            ObstacleWatch.Decision.None -> Unit
            is ObstacleWatch.Decision.Stop -> stop(VisionStopWire.stale((now - watch.lastFrameAt) / 1000.0), decision.reason)
        }
    }

    fun streamLost() { mutable.value = mutable.value.copy(live = false) }

    /** The detector could not run: the watch is off until the app restarts, the reason shown on the gateway. */
    fun failed(reason: String) {
        mutable.value = mutable.value.copy(enabled = false, armed = false, wanted = false, live = false, text = reason)
    }

    private fun stop(wire: String, reason: String) {
        drive.stopped()
        mutable.value = mutable.value.copy(lastStop = reason, text = reason)
        val target = stopper ?: return
        worker.execute { quietly { target(wire, reason) } }
    }

    /**
     * Keeps the stop frame with its detection marked ([VisionPhotoMark]) and sends it to the pilot, which keeps it to be
     * checked later (2026-12-11, user: a map sync stopped for a person nobody could see).
     */
    private fun keep(context: Context, jpeg: ByteArray, detection: Detection, now: Long) {
        if (jpeg.isEmpty()) return
        val here = position()
        worker.execute {
            val marked = VisionPhotoMark.mark(jpeg, detection)
            quietly {
                val dir = File(context.filesDir, "vision").apply { mkdirs() }
                File(dir, "$now-${detection.label.replace(' ', '_')}.jpg").writeBytes(marked)
                dir.listFiles()?.sortedByDescending { it.name }?.drop(KEPT_PHOTOS)?.forEach { it.delete() }
            }
            quietly { photoSender?.invoke(now, VisionPhotoWire.stem(detection.label, detection.score, here?.x, here?.y), marked) }
        }
    }
}
