package fr.luba.poc.vision

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import fr.luba.poc.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * How the gateway phone's own camera is used by the obstacle watch: through a right-angle prism on the phone lying in
 * its box on the mower, instead of the robot's video stream (2026-12-23: that stream kept dropping out and stopping
 * the mowing). The prism mirrors the picture and the mount turns and tilts it, so each frame is turned by
 * [quarterTurns], flipped ([mirror]), levelled by [rollDeg] and cropped ([cropLeft]…) before the detector sees it.
 * [geometry] is how that processed frame sees the ground ([CameraGeometry], measured with marks like the robot camera).
 *
 * Set on the pilot, sent to the gateway in the camera watch frame; the newest [changedAt] wins, so the gateway's own
 * headless pilot (same settings file) never overwrites what the user chose.
 */
data class PhoneCameraSettings(
    val usePhone: Boolean = false,
    val quarterTurns: Int = 0,
    val mirror: Boolean = true,
    val rollDeg: Double = 0.0,
    val cropLeft: Double = 0.0,
    val cropRight: Double = 0.0,
    val cropTop: Double = 0.0,
    val cropBottom: Double = 0.0,
    val geometry: CameraGeometry = PhoneCamera.DEFAULT_GEOMETRY,
    val changedAt: Long = 0L,
) {
    /** Values brought back into range (a crop never leaves less than a tenth of the picture; a negative crop widens
     *  that side past the levelled picture, by at most [MIN_CROP], the part outside the camera's view staying black). */
    fun sane(): PhoneCameraSettings {
        fun crop(v: Double) = if (v.isFinite()) v.coerceIn(MIN_CROP, MAX_CROP) else 0.0
        var l = crop(cropLeft); var r = crop(cropRight); var t = crop(cropTop); var b = crop(cropBottom)
        if (l + r > MAX_CROP_PAIR) { val k = MAX_CROP_PAIR / (l + r); l *= k; r *= k }
        if (t + b > MAX_CROP_PAIR) { val k = MAX_CROP_PAIR / (t + b); t *= k; b *= k }
        return copy(quarterTurns = Math.floorMod(quarterTurns, 4), rollDeg = if (rollDeg.isFinite()) rollDeg.coerceIn(-MAX_ROLL, MAX_ROLL) else 0.0,
            cropLeft = l, cropRight = r, cropTop = t, cropBottom = b)
    }

    /** Same picture layout (turn, flip, level, crop): a calibration made on one layout is only valid for it. */
    fun sameLayout(other: PhoneCameraSettings) = quarterTurns == other.quarterTurns && mirror == other.mirror && rollDeg == other.rollDeg &&
        cropLeft == other.cropLeft && cropRight == other.cropRight && cropTop == other.cropTop && cropBottom == other.cropBottom

    fun encode(): String = listOf(VERSION, if (usePhone) "P" else "R", quarterTurns.toString(), if (mirror) "1" else "0",
        f(rollDeg), f(cropLeft), f(cropRight), f(cropTop), f(cropBottom), changedAt.toString(), geometry.encode()).joinToString(";")

    companion object {
        private const val VERSION = "1"
        const val MAX_CROP = 0.75
        const val MIN_CROP = -0.5
        const val MAX_CROP_PAIR = 0.9
        const val MAX_ROLL = 45.0
        private fun f(v: Double) = String.format(Locale.ROOT, "%.4f", v)

        /** Settings from [encode], or null for a text it cannot read (missing field, unknown version). */
        fun decode(text: String): PhoneCameraSettings? {
            val p = text.trim().split(';')
            if (p.size < 11 || p[0] != VERSION) return null
            val turns = p[2].toIntOrNull() ?: return null
            // Level, then the crops left, right, top and bottom.
            val n = (4..8).map { p[it].toDoubleOrNull() ?: return null }
            val geometry = CameraGeometry.decode(p[10], PhoneCamera.MAX_BEHIND_M) ?: return null
            return PhoneCameraSettings(p[1] == "P", turns, p[3] == "1", n[0], n[1], n[2], n[3], n[4], geometry,
                p[9].toLongOrNull() ?: return null).sane()
        }
    }
}

/**
 * Part of the camera picture kept, in pixels of the picture once turned by [PhoneCameraSettings.quarterTurns], origin at
 * its centre: the largest upright rectangle of the same shape inside the picture levelled by `rollDeg`, then cropped.
 */
data class PhoneCameraWindow(val width: Double, val height: Double, val centerX: Double, val centerY: Double)

object PhoneCamera {
    /** Estimates until the camera is measured: phone about 0.35 m up and 0.45 m behind the bumper, horizon high in the crop. */
    val DEFAULT_GEOMETRY = CameraGeometry(0.35, 0.35, 0.45, 0.8)
    /** The phone sits further back on the mower than the robot's camera. */
    const val MAX_BEHIND_M = 1.0
    /**
     * Ground distance ahead of the bumper where an object counts as close: the robot camera's [ObstacleRules.NEAR_BOTTOM]
     * (60 % of its height) is 0.65 m ahead of the bumper with its default geometry.
     */
    const val NEAR_AHEAD_M = 0.65
    /** Half width of the band ahead ([ObstacleRules.AHEAD_LEFT]..[ObstacleRules.AHEAD_RIGHT] around the middle). */
    const val AHEAD_HALF = 0.3f
    /** Name stem of a preview still sent to the pilot on the stop photo channel ([VisionPhotoWire]). */
    const val PREVIEW_STEM = "preview"
    /** Frames processed at most this often (the watch analyses one every 200 ms at best). */
    const val FRAME_GAP_MS = 150L
    /** Exposure settling after the camera opens, before a preview still is taken. */
    const val PREVIEW_SETTLE_MS = 1_500L
    /** The camera stays open this long after a preview request, so the next ones come quickly. */
    const val PREVIEW_LINGER_MS = 60_000L
    /** Name stem of a live picture sent to the pilot ([VisionPhotoWire]); shown, never kept. */
    const val LIVE_STEM = "live"
    /** Live picture: one still sent this often (about 2 a second, light on the gateway link). */
    const val LIVE_GAP_MS = 500L
    /** Live picture held this long after the last request: a pilot gone silent stops it. */
    const val LIVE_HOLD_MS = 45_000L
    /** The pilot repeats its live request this often while it shows the picture. */
    const val LIVE_KEEPALIVE_MS = 20_000L
    /** Rows tried by [clearWindow]: a step of 1 % of the window's height. */
    private const val CLEAR_ROWS = 100
    /** A live picture older than this is no longer shown as live. */
    const val LIVE_STALE_MS = 4_000L
    /** Longest side of a processed frame, pixels (the detector works on 320 × 320). */
    const val MAX_SIDE = 640

    private const val PREFS = "phone_camera"
    private const val KEY = "settings"
    private const val SPARE_KEY = "spare_layout"
    private const val SLOT_KEY = "layout_slot"
    /** Layouts kept on the pilot: [LAYOUT_NORMAL] and [LAYOUT_COLD_PACK] (the case bends with a cold pack inside). */
    const val LAYOUT_NORMAL = 0
    const val LAYOUT_COLD_PACK = 1
    @Volatile private var prefs: SharedPreferences? = null
    private val mutable = MutableStateFlow(PhoneCameraSettings())
    val settings: StateFlow<PhoneCameraSettings> = mutable.asStateFlow()
    /** The other layout, not in use; null until the first switch (it then starts as a copy of the current one). */
    private var spare: PhoneCameraSettings? = null
    private val slotMutable = MutableStateFlow(LAYOUT_NORMAL)
    /** Layout in use ([settings] holds it), [LAYOUT_NORMAL] or [LAYOUT_COLD_PACK]. */
    val layout: StateFlow<Int> = slotMutable.asStateFlow()

    fun load(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        p.getString(KEY, null)?.let(PhoneCameraSettings::decode)?.let { mutable.value = it }
        spare = p.getString(SPARE_KEY, null)?.let(PhoneCameraSettings::decode)
        slotMutable.value = p.getInt(SLOT_KEY, LAYOUT_NORMAL)
    }

    /**
     * The layout in use after a switch from [active] to the one kept in [spare] (a copy of [active] the first time):
     * its turn, levelling, crop and calibration, with [active]'s choice of camera. Second: what is kept as the spare.
     */
    fun swapped(active: PhoneCameraSettings, spare: PhoneCameraSettings?): Pair<PhoneCameraSettings, PhoneCameraSettings> =
        (spare ?: active).copy(usePhone = active.usePhone) to active

    /** Pilot: switches to layout [slot]; the gateway gets it as a change like any other. False when already in use. */
    fun useLayout(slot: Int, now: Long = Clock.now()): Boolean {
        if (slot == slotMutable.value || slot !in LAYOUT_NORMAL..LAYOUT_COLD_PACK) return false
        val (next, kept) = swapped(mutable.value, spare)
        spare = kept
        slotMutable.value = slot
        prefs?.edit { putString(SPARE_KEY, kept.encode()); putInt(SLOT_KEY, slot) }
        update(next, now)
        return true
    }

    /** Pilot: the user changed the settings; saved with the time of the change so the gateway takes them. */
    fun update(changed: PhoneCameraSettings, now: Long = Clock.now()) {
        store(changed.sane().copy(changedAt = maxOf(now, mutable.value.changedAt + 1)))
    }

    /**
     * Gateway: settings from a camera watch frame. A remote pilot's ([fromPilot]) are taken whenever they differ from the
     * ones held, whatever their time: the pilot is where the camera is set up. 2026-12-25, user: the Cold pack crop set
     * on the pilot was not the one streamed, the gateway keeping settings it held as newer. Otherwise (the gateway's own
     * controller) kept only if newer. True if taken.
     */
    fun offer(received: PhoneCameraSettings, fromPilot: Boolean = false): Boolean {
        val held = mutable.value
        val sane = received.sane()
        if (fromPilot) {
            if (sane.copy(changedAt = 0L) == held.copy(changedAt = 0L)) return false
            store(sane.copy(changedAt = maxOf(sane.changedAt, held.changedAt + 1)))
            return true
        }
        if (received.changedAt <= held.changedAt) return false
        store(sane)
        return true
    }

    /** Tests: back to the defaults, nothing saved. */
    internal fun reset() { mutable.value = PhoneCameraSettings(); spare = null; slotMutable.value = LAYOUT_NORMAL }

    private fun store(s: PhoneCameraSettings) {
        mutable.value = s
        prefs?.edit { putString(KEY, s.encode()) }
    }

    /** Geometry of the camera the obstacle watch uses: this phone's through the prism, or the robot's front camera. */
    fun watchGeometry(): CameraGeometry = mutable.value.takeIf { it.usePhone }?.geometry ?: CameraGeometry.current

    @Volatile private var rulesFor: CameraGeometry? = null
    @Volatile private var rulesCache: ObstacleRules.FrameRules = ObstacleRules.ROBOT_FRAME

    /** Where the obstacle rules look in the frame: fixed fractions for the robot camera, from [geometry] for the phone. */
    fun frameRules(): ObstacleRules.FrameRules {
        val s = mutable.value
        if (!s.usePhone) return ObstacleRules.ROBOT_FRAME
        if (rulesFor !== s.geometry) { rulesCache = rules(s.geometry); rulesFor = s.geometry }
        return rulesCache
    }

    /** Frame rules of a camera seen through [g]: horizon, the row [NEAR_AHEAD_M] ahead of the bumper, band round straight ahead. */
    fun rules(g: CameraGeometry): ObstacleRules.FrameRules {
        val near = (g.horizon + g.heightFy / (NEAR_AHEAD_M + g.behindM)).coerceIn(g.horizon + 0.05, 0.98)
        val left = (g.centerX.toFloat() - AHEAD_HALF).coerceAtLeast(0f)
        val right = (g.centerX.toFloat() + AHEAD_HALF).coerceAtMost(1f)
        return ObstacleRules.FrameRules(g.horizon.toFloat(), near.toFloat(), left, right)
    }

    /** Part of a [srcWidth] × [srcHeight] camera picture kept with [s] ([PhoneCameraWindow]). */
    fun window(srcWidth: Int, srcHeight: Int, s: PhoneCameraSettings): PhoneCameraWindow {
        val turned = Math.floorMod(s.quarterTurns, 2) == 1
        val w = (if (turned) srcHeight else srcWidth).toDouble()
        val h = (if (turned) srcWidth else srcHeight).toDouble()
        val t = Math.toRadians(abs(s.rollDeg)); val c = cos(t); val sn = sin(t)
        val k = min(w / (w * c + h * sn), h / (w * sn + h * c))
        val iw = w * k; val ih = h * k
        val left = -iw / 2 + s.cropLeft * iw; val right = iw / 2 - s.cropRight * iw
        val top = -ih / 2 + s.cropTop * ih; val bottom = ih / 2 - s.cropBottom * ih
        return PhoneCameraWindow(right - left, bottom - top, (left + right) / 2, (top + bottom) / 2)
    }

    /**
     * The part of [window] the camera really sees: the largest upright rectangle inside the window that holds no point
     * outside the levelled picture (a negative crop or the level leave black corners there). The live picture is cut to
     * it, so it shows no black; the watch keeps the whole window. Same coordinates as [window].
     *
     * The window and the levelled picture are both convex, so each row has one clear span and a band between two rows
     * is clear over the overlap of its edge rows' spans: every pair of [CLEAR_ROWS] + 1 rows is tried, the largest wins.
     */
    fun clearWindow(srcWidth: Int, srcHeight: Int, s: PhoneCameraSettings): PhoneCameraWindow {
        val win = window(srcWidth, srcHeight, s)
        val turned = Math.floorMod(s.quarterTurns, 2) == 1
        val hw = (if (turned) srcHeight else srcWidth) / 2.0; val hh = (if (turned) srcWidth else srcHeight) / 2.0
        val t = Math.toRadians(s.rollDeg); val c = cos(t); val sn = sin(t)
        val left = win.centerX - win.width / 2; val right = win.centerX + win.width / 2
        val top = win.centerY - win.height / 2
        // Clear span of row y: x where the point turned back by the level falls inside the camera's frame, in the window.
        fun row(y: Double): DoubleArray? {
            var lo = left; var hi = right
            for ((a, b, h) in listOf(Triple(c, y * sn, hw), Triple(-sn, y * c, hh))) {
                if (abs(a) < 1e-9) { if (abs(b) > h) return null; continue }
                val p = (-h - b) / a; val q = (h - b) / a
                lo = maxOf(lo, minOf(p, q)); hi = minOf(hi, maxOf(p, q))
            }
            return if (lo < hi) doubleArrayOf(lo, hi) else null
        }
        val ys = DoubleArray(CLEAR_ROWS + 1) { top + win.height * it / CLEAR_ROWS }
        val rows = ys.map(::row)
        var best: PhoneCameraWindow? = null; var area = 0.0
        for (i in rows.indices) {
            val a = rows[i] ?: continue
            for (j in i + 1 until rows.size) {
                val b = rows[j] ?: continue
                val lo = maxOf(a[0], b[0]); val hi = minOf(a[1], b[1]); val h = ys[j] - ys[i]
                if (hi > lo && (hi - lo) * h > area) {
                    area = (hi - lo) * h
                    best = PhoneCameraWindow(hi - lo, h, (lo + hi) / 2, (ys[i] + ys[j]) / 2)
                }
            }
        }
        return best?.takeIf { it.width >= win.width * 0.1 && it.height >= win.height * 0.1 } ?: win
    }

    // ---- Gateway: frames of this phone's camera ----

    class Frame(val jpeg: ByteArray, val at: Long)

    @Volatile var latest: Frame? = null
        private set
    private val previewOpen = MutableStateFlow(false)
    /** A pilot asked for a preview: the camera is open for it even without a drive. */
    val previewing: StateFlow<Boolean> = previewOpen.asStateFlow()
    @Volatile private var previewAskedAt = 0L
    @Volatile private var previewUntil = 0L
    @Volatile private var lastPreviewId = 0
    @Volatile private var openedAt = 0L
    @Volatile private var liveUntil = 0L
    @Volatile private var lastLiveSent = 0L
    private val liveOpen = MutableStateFlow(false)
    /** A pilot asked for the live picture: the camera is open and sends a still every [LIVE_GAP_MS]. */
    val streaming: StateFlow<Boolean> = liveOpen.asStateFlow()
    private val failure = MutableStateFlow<String?>(null)
    /** Why the camera could not be used (no permission, no camera…), null while it works. */
    val problem: StateFlow<String?> = failure.asStateFlow()

    /** Gateway: preview request [id] from a pilot's camera watch frame (0: none; a repeated id is the same request). */
    fun previewAsked(id: Int, now: Long = Clock.now()) {
        if (id == 0 || id == lastPreviewId) return
        lastPreviewId = id
        previewAskedAt = now; previewUntil = now + PREVIEW_LINGER_MS
        previewOpen.value = true
    }

    /** Gateway: live picture asked ([on]) or no longer wanted, from a pilot's camera watch frame; held [LIVE_HOLD_MS]. */
    /**
     * The live field of a camera frame received by the gateway: on, off, or null to leave the live picture as it is
     * (an older pilot without the field, or a frame from this phone's own app, which never shows the live picture).
     */
    fun liveRequest(field: String?, fromThisPhone: Boolean): Boolean? = if (fromThisPhone) null else field?.let { it == "L" }

    fun liveAsked(on: Boolean, now: Long = Clock.now()) {
        // Newly asked: the next frame goes at once.
        if (on && !liveOpen.value) lastLiveSent = Long.MIN_VALUE / 2
        liveUntil = if (on) now + LIVE_HOLD_MS else 0L
        liveOpen.value = on
    }

    /** Periodic: closes the preview and the live picture once their time is over (a pilot gone silent). */
    fun tick(now: Long = Clock.now()) {
        if (previewOpen.value && now > previewUntil) previewOpen.value = false
        if (liveOpen.value && now > liveUntil) liveOpen.value = false
    }

    fun opened(now: Long = Clock.now()) { openedAt = now; failure.value = null }
    fun closed() { latest = null }
    fun failed(reason: String) { failure.value = reason }

    /**
     * A processed frame ([jpeg], taken at [at]); the still for a pending preview once the exposure has settled, and
     * the live picture, cut by [live] to what the camera really sees ([clearWindow]), while a pilot asks for it.
     */
    fun frame(jpeg: ByteArray, at: Long, send: ((Long, String, ByteArray) -> Unit)?, liveStem: () -> String = { LIVE_STEM }) {
        latest = Frame(jpeg, at)
        failure.value = null
        val asked = previewAskedAt
        if (asked != 0L && at - maxOf(asked, openedAt) >= PREVIEW_SETTLE_MS) {
            previewAskedAt = 0L
            send?.invoke(at, PREVIEW_STEM, jpeg)
        } else if (liveOpen.value && at - lastLiveSent >= LIVE_GAP_MS) {
            lastLiveSent = at
            if (send != null) send(at, liveStem(), jpeg)
        }
    }

    // ---- Pilot: preview stills received from the gateway ----

    class Preview(val jpeg: ByteArray, val at: Long, val settings: PhoneCameraSettings)

    private val previewMutable = MutableStateFlow<Preview?>(null)
    val preview: StateFlow<Preview?> = previewMutable.asStateFlow()
    /** Starts from the clock, so a restarted pilot's first request is not taken by the gateway for its last one. */
    @Volatile var previewRequest = (Clock.now() % 1_000_000).toInt()
        private set

    /** Pilot: next preview request id, sent with the camera watch frame. */
    fun requestPreview(): Int { previewRequest = (previewRequest % 1_000_000) + 1; return previewRequest }

    /** Pilot: a preview still arrived; it shows the picture as laid out by the settings held when it came. */
    fun previewReceived(jpeg: ByteArray, at: Long) { previewMutable.value = Preview(jpeg, at, mutable.value) }

    /** A live picture from the gateway, [receivedAt] on this phone's clock, [width] × [height] pixels. */
    /**
     * A live picture: the whole crop ([width] × [height]) and [clear], the part of it with no black corner
     * ([clearWindow]) as left, top, width and height fractions, which the live views show.
     */
    class Live(val jpeg: ByteArray, val receivedAt: Long, val width: Int = 0, val height: Int = 0, val clear: FloatArray = WHOLE) {
        val clearWidth: Float get() = width * clear[2]
        val clearHeight: Float get() = height * clear[3]
    }

    private val liveMutable = MutableStateFlow<Live?>(null)
    val live: StateFlow<Live?> = liveMutable.asStateFlow()
    private val liveHolders = AtomicInteger()
    /** Pilot: some screen shows the live picture; sent with the camera watch frame. */
    val liveWanted: Boolean get() = liveHolders.get() > 0

    /** Pilot: a screen starts ([on]) or stops showing the live picture. */
    fun holdLive(on: Boolean) { if (on) liveHolders.incrementAndGet() else liveHolders.updateAndGet { (it - 1).coerceAtLeast(0) } }

    fun liveReceived(jpeg: ByteArray, now: Long = Clock.now(), width: Int = 0, height: Int = 0, clear: FloatArray = WHOLE) {
        liveMutable.value = Live(jpeg, now, width, height, clear)
    }

    /** Whole picture, as a clear part. */
    val WHOLE = floatArrayOf(0f, 0f, 1f, 1f)

    /** [clearWindow] as fractions of [window]: left, top, width, height. */
    fun clearFraction(srcWidth: Int, srcHeight: Int, s: PhoneCameraSettings): FloatArray {
        val win = window(srcWidth, srcHeight, s); val clear = clearWindow(srcWidth, srcHeight, s)
        if (win.width <= 0 || win.height <= 0) return WHOLE
        val l = (clear.centerX - clear.width / 2 - (win.centerX - win.width / 2)) / win.width
        val t = (clear.centerY - clear.height / 2 - (win.centerY - win.height / 2)) / win.height
        return floatArrayOf(l.toFloat(), t.toFloat(), (clear.width / win.width).toFloat(), (clear.height / win.height).toFloat())
    }

    /** Stem of a live picture carrying its clear part: `live:<left>,<top>,<width>,<height>`. */
    fun liveStem(clear: FloatArray): String = LIVE_STEM + ":" + clear.joinToString(",") { String.format(Locale.ROOT, "%.4f", it) }

    /**
     * The clear part of a live picture's [stem]: [WHOLE] for a bare `live` (a gateway before 1.52.6, which sent the
     * clear part alone) or an unreadable one, null when the stem is not a live picture's.
     */
    fun liveClear(stem: String): FloatArray? {
        if (stem == LIVE_STEM) return WHOLE
        if (!stem.startsWith("$LIVE_STEM:")) return null
        val v = stem.substringAfter(':').split(',').mapNotNull { it.toFloatOrNull() }
        if (v.size != 4 || v.any { !it.isFinite() }) return WHOLE
        val l = v[0].coerceIn(0f, 1f); val t = v[1].coerceIn(0f, 1f)
        val w = v[2].coerceIn(0f, 1f - l); val h = v[3].coerceIn(0f, 1f - t)
        return if (w < 0.05f || h < 0.05f) WHOLE else floatArrayOf(l, t, w, h)
    }

    /** Width and height of a JPEG, read from its frame header; null if none is found. */
    fun jpegSize(jpeg: ByteArray): Pair<Int, Int>? {
        fun u8(i: Int) = jpeg[i].toInt() and 0xFF
        var i = 2
        while (i + 8 < jpeg.size) {
            if (u8(i) != 0xFF) return null
            val marker = u8(i + 1)
            if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC)
                return (u8(i + 7) shl 8 or u8(i + 8)) to (u8(i + 5) shl 8 or u8(i + 6))
            i += 2 + (u8(i + 2) shl 8 or u8(i + 3))
        }
        return null
    }

    /** The last live picture, if recent enough to show as live. */
    fun freshLive(now: Long = Clock.now()): Live? = live.value?.takeIf { now - it.receivedAt <= LIVE_STALE_MS }

    internal fun resetLive() { liveHolders.set(0); liveMutable.value = null; liveAsked(false) }
}
