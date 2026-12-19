package fr.luba.poc.simulation

import fr.luba.poc.Clock
import fr.luba.poc.map.PhoneGravity
import fr.luba.poc.map.PhoneMount
import fr.luba.poc.map.PhoneTilt
import fr.luba.poc.map.TiltCalibration
import kotlin.math.atan
import kotlin.math.hypot

/**
 * Sideways slip expected from the tilt of the gateway phone lying on the robot, before the robot has slipped.
 *
 * 2026-12-10, user: why not use the gateway's tilt rather than past data? The phone is fixed to the robot, so the
 * sideways slope under the robot is a fixed linear combination of the phone's tilt (x/z, y/z of its accelerometer):
 * slip to the left = a·x/z + b·y/z + c, the slip per unit of slope and the mounting folded in. With the mount known
 * ([mountAngle], [calibration]) the model starts from [PRIOR_GAIN] × the slope rising to the right; it is then fitted
 * (recursive least squares) to the slip each straight line actually measured ([PathFollower.slipSensor]), so a wrong
 * gain, an unknown mount or a tilted holder are learnt within a few passes. Without enough evidence: no expectation.
 */
class TiltSlip(
    /** Current reading of the phone (the leg's environment: replaced at each leg). */
    @Volatile var tilt: () -> PhoneGravity?,
    /** Top of the phone from the front of the robot, counted to the left (°); null: unknown, learnt from the slips. */
    mountAngle: Double?,
    private val calibration: TiltCalibration? = null,
) : PathFollower.SlipSensor {
    companion object {
        /** Slip (share of the distance driven) per unit of sideways slope (tangent), before any fitting. */
        const val PRIOR_GAIN = 0.5
        /** Prior variance of the slope coefficients (mount known: about the gain; unknown: wide) and of the offset. */
        const val VAR_KNOWN = 0.1
        const val VAR_UNKNOWN = 1.0
        const val VAR_OFFSET = 0.002
        /** Measurement noise of a line's slip, per metre driven (variance × metres). */
        const val NOISE = 0.0004
        /** Lines before an unknown mount gives an expectation. */
        const val MIN_LINES_UNKNOWN = 4
        /** Forgetting per line (wet / dry grass changing over the day). */
        const val FORGET = 0.98
        /** Off for the following legs this long once a leg found it wrong ([PathFollower.SlipSensor.switchOff]). */
        const val OFF_MS = 20 * 60_000L
    }

    @Volatile private var offUntil = 0L
    override fun switchOff() { offUntil = Clock.now() + OFF_MS }
    override fun switchedOff(): Boolean = Clock.now() < offUntil

    private val theta: DoubleArray
    private val p: Array<DoubleArray>
    private var lines = 0
    private val known = mountAngle != null
    init {
        val right = mountAngle?.let { PhoneTilt.axes(PhoneTilt.normalize(it)).second }
        theta = doubleArrayOf((right?.first ?: 0.0) * PRIOR_GAIN, (right?.second ?: 0.0) * PRIOR_GAIN, 0.0)
        val v = if (known) VAR_KNOWN else VAR_UNKNOWN
        p = arrayOf(doubleArrayOf(v, 0.0, 0.0), doubleArrayOf(0.0, v, 0.0), doubleArrayOf(0.0, 0.0, VAR_OFFSET))
    }

    /** Features of the current reading (x/z, y/z, 1), or null without a flat, recent reading. */
    private fun features(): DoubleArray? {
        val raw = tilt() ?: return null
        val g = calibration?.level(raw) ?: raw
        val n = g.norm
        if (!n.isFinite() || n !in 7.5..12.0 || g.z / n < PhoneMount.MIN_FLATNESS) return null
        return doubleArrayOf(g.x / g.z, g.y / g.z, 1.0)
    }

    private var sum = DoubleArray(3); private var slip = 0.0; private var metres = 0.0

    /**
     * Slope of the ground under the robot (°, any direction), from the reading levelled on the flat-ground reference;
     * null without that reference (the mount's own tilt would read as slope) or without a flat, recent reading.
     */
    override fun slopeDegrees(): Double? {
        calibration ?: return null
        val f = features() ?: return null
        return Math.toDegrees(atan(hypot(f[0], f[1])))
    }

    @Synchronized
    override fun expected(): Double? {
        if (!known && lines < MIN_LINES_UNKNOWN) return null
        val f = features() ?: return null
        return (theta[0] * f[0] + theta[1] * f[1] + theta[2]).coerceIn(-SlopeMemory.MAX_RATIO, SlopeMemory.MAX_RATIO)
    }

    @Synchronized
    override fun observe(measured: Double, metres: Double) {
        val f = features() ?: return
        if (!measured.isFinite() || !(metres > 0)) return
        for (k in 0..2) sum[k] += f[k] * metres
        slip += measured * metres; this.metres += metres
    }

    /** Fitted model as JSON, kept by the gateway across restarts ([fr.luba.poc.autonomy.SlopeStateStore]). */
    @Synchronized
    fun toJson(): org.json.JSONObject = org.json.JSONObject().put("version", 1).put("lines", lines)
        .put("theta", org.json.JSONArray(theta.toList()))
        .put("p", org.json.JSONArray(p.map { row -> org.json.JSONArray(row.toList()) }))

    /** Model of [json] ([toJson]) in place of the prior; ignored if invalid. */
    @Synchronized
    fun restore(json: org.json.JSONObject) {
        if (json.optInt("version") != 1) return
        val t = json.optJSONArray("theta") ?: return
        val rows = json.optJSONArray("p") ?: return
        if (t.length() != 3 || rows.length() != 3) return
        val nt = DoubleArray(3) { t.optDouble(it) }
        val np = Array(3) { i -> DoubleArray(3) { j -> rows.optJSONArray(i)?.optDouble(j) ?: Double.NaN } }
        if (nt.any { !it.isFinite() } || np.any { r -> r.any { !it.isFinite() } }) return
        for (i in 0..2) { theta[i] = nt[i]; for (j in 0..2) p[i][j] = np[i][j] }
        lines = json.optInt("lines", 0).coerceAtLeast(0)
    }

    /** End of a line: the model fitted to its mean tilt and mean slip. */
    @Synchronized
    override fun commit() {
        val m = metres
        if (m >= 0.5) {
            val x = DoubleArray(3) { sum[it] / m }; val y = slip / m
            for (i in 0..2) for (j in 0..2) p[i][j] /= FORGET
            val px = DoubleArray(3) { i -> (0..2).sumOf { j -> p[i][j] * x[j] } }
            val s = NOISE / m + (0..2).sumOf { x[it] * px[it] }
            val k = DoubleArray(3) { px[it] / s }
            val err = y - (0..2).sumOf { theta[it] * x[it] }
            for (i in 0..2) theta[i] += k[i] * err
            for (i in 0..2) for (j in 0..2) p[i][j] -= k[i] * px[j]
            lines++
        }
        sum = DoubleArray(3); slip = 0.0; metres = 0.0
    }
}
