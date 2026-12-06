package fr.luba.poc.vision

import fr.luba.poc.map.Point
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Green plants standing on gravel, seen by the robot's front camera, for the "Seek weeds" mode
 * ([fr.luba.poc.simulation.WeedSeek]). User, 2026-12-06: "a new cutting mode where the mower tries to get tall weeds
 * regardless of the actual route planned … out front near the road there is a gravel area … the weeds are sparsely
 * spread out"; "the cut height for out front is 20mm so anything sticking up basically".
 *
 * The frame is reduced to a [COLS]×[ROWS] grid; a cell is green when its excess green `2G − R − B` reaches [MIN_EXG]
 * (grey or brown gravel stays near 0). Connected green cells make a blob; blobs too wide or too large are lawn, hedges
 * or trees beyond the zone, not a weed, and are dropped. The bottom of a blob is where the plant meets the ground
 * ([CameraGeometry.distance]); its rise above that edge gives its height (camera height × rise / depth below horizon).
 */
object WeedScan {
    const val COLS = 64
    const val ROWS = 48
    /** Excess green (0..510 scale of averaged 0..255 channels) of a plant cell; gravel and soil stay well under. */
    const val MIN_EXG = 24
    /** Darker cells are shadows, whatever their tint. */
    const val MIN_GREEN = 40
    const val MIN_CELLS = 2
    /** Wider than this share of the frame: lawn or a hedge, not a weed. */
    const val MAX_WIDTH = 0.4f
    /** Larger than this share of the frame: same. */
    const val MAX_AREA = 0.08f
    /** Plants are looked for this far above the horizon at most (taller ones merge with the background). */
    const val ABOVE_HORIZON = 0.1
    /** Farthest ground distance kept: further, the estimate is too rough to drive the blades over it. */
    const val MAX_DISTANCE_M = 2.5
    const val MIN_RADIUS_M = 0.03
    const val MAX_RADIUS_M = 0.4

    /** Blob in frame fractions (0..1, y down) and its size in cells. */
    data class Blob(val left: Float, val top: Float, val right: Float, val bottom: Float, val cells: Int)

    /**
     * Weed on the map: [at] its centre, [radiusM] its half width, [heightM] its estimated height, [distanceM] how far
     * the lens was, [bearingDeg] the direction it was seen in (map convention): the distance estimate is the rough part,
     * so a visit drives along that direction ([fr.luba.poc.simulation.WeedSeek.cut]).
     */
    data class Weed(val at: Point, val radiusM: Double, val heightM: Double, val distanceM: Double, val bearingDeg: Double)

    /** Green blobs of ARGB [pixels] ([width]×[height]), looked for below [horizon] − [ABOVE_HORIZON]. */
    fun blobs(pixels: IntArray, width: Int, height: Int, horizon: Double): List<Blob> {
        require(pixels.size >= width * height && width >= COLS && height >= ROWS)
        val green = BooleanArray(COLS * ROWS)
        val firstRow = ((horizon - ABOVE_HORIZON) * ROWS).toInt().coerceIn(0, ROWS - 1)
        for (row in firstRow until ROWS) for (col in 0 until COLS) {
            val x0 = col * width / COLS; val x1 = (col + 1) * width / COLS
            val y0 = row * height / ROWS; val y1 = (row + 1) * height / ROWS
            var r = 0L; var g = 0L; var b = 0L; var n = 0
            // Every other pixel: the average is the same, half the work on the gateway's CPU.
            var y = y0
            while (y < y1) {
                var x = x0
                while (x < x1) {
                    val c = pixels[y * width + x]
                    r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF; n++
                    x += 2
                }
                y += 2
            }
            if (n == 0) continue
            val ar = r / n; val ag = g / n; val ab = b / n
            green[row * COLS + col] = ag >= MIN_GREEN && 2 * ag - ar - ab >= MIN_EXG
        }
        return components(green)
    }

    /** Connected (4-neighbour) green cells of a [COLS]×[ROWS] mask, small, wide and large ones dropped. */
    internal fun components(green: BooleanArray): List<Blob> {
        val seen = BooleanArray(green.size)
        val found = mutableListOf<Blob>()
        val stack = IntArray(green.size)
        for (start in green.indices) {
            if (!green[start] || seen[start]) continue
            var top = 0; stack[top++] = start; seen[start] = true
            var minC = COLS; var maxC = -1; var minR = ROWS; var maxR = -1; var cells = 0
            while (top > 0) {
                val i = stack[--top]; val c = i % COLS; val r = i / COLS
                cells++; minC = minOf(minC, c); maxC = maxOf(maxC, c); minR = minOf(minR, r); maxR = maxOf(maxR, r)
                for (j in intArrayOf(if (c > 0) i - 1 else -1, if (c < COLS - 1) i + 1 else -1, i - COLS, i + COLS)) {
                    if (j in green.indices && green[j] && !seen[j]) { seen[j] = true; stack[top++] = j }
                }
            }
            val blob = Blob(minC.toFloat() / COLS, minR.toFloat() / ROWS, (maxC + 1).toFloat() / COLS, (maxR + 1).toFloat() / ROWS, cells)
            if (cells >= MIN_CELLS && blob.right - blob.left <= MAX_WIDTH && cells.toFloat() / (COLS * ROWS) <= MAX_AREA) found += blob
        }
        return found
    }

    /**
     * Weed of [blob] seen from a robot at [robot] heading [headingDeg] (map convention), its front bumper [bumperM]
     * ahead of the reference point; null when its foot is above the horizon or further than [MAX_DISTANCE_M].
     */
    fun locate(blob: Blob, robot: Point, headingDeg: Double, bumperM: Double, geometry: CameraGeometry = CameraGeometry.current): Weed? {
        val ahead = geometry.distance(blob.bottom.toDouble())?.takeIf { it <= MAX_DISTANCE_M } ?: return null
        val right = geometry.right((blob.left + blob.right) / 2.0, ahead)
        val radius = ((blob.right - blob.left) / 2.0 * ahead / geometry.fx).coerceIn(MIN_RADIUS_M, MAX_RADIUS_M)
        // Camera height: heightFy over the vertical focal length (square pixels of a 4:3 frame).
        val cameraM = geometry.heightFy / (geometry.fx * 4.0 / 3.0)
        val depth = blob.bottom - geometry.horizon
        val heightM = cameraM * (blob.bottom - blob.top) / depth
        val forward = (bumperM - geometry.behindM).coerceAtLeast(0.0) + ahead + radius
        val h = Math.toRadians(headingDeg)
        val at = Point(robot.x + forward * cos(h) + right * sin(h), robot.y + forward * sin(h) - right * cos(h))
        val bearing = Math.toDegrees(atan2(at.y - robot.y, at.x - robot.x))
        return Weed(at, radius, heightM, ahead, bearing)
    }

    /** `x,y,r,h,d,b;…` in metres and degrees: the gateway's [fr.luba.poc.gateway.GatewayProtocol.WEEDS_EVENT]. */
    fun encode(weeds: List<Weed>): String = weeds.joinToString(";") {
        String.format(Locale.ROOT, "%.2f,%.2f,%.2f,%.3f,%.2f,%.0f", it.at.x, it.at.y, it.radiusM, it.heightM, it.distanceM, it.bearingDeg)
    }

    fun decode(text: String): List<Weed> = text.split(';').mapNotNull { part ->
        val v = part.split(',').map { it.trim().toDoubleOrNull() ?: return@mapNotNull null }
        if (v.size != 6 || v.any { !it.isFinite() }) null else Weed(Point(v[0], v[1]), v[2], v[3], v[4], v[5])
    }
}
