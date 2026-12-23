package fr.luba.poc.vision

import android.content.Context
import androidx.core.content.edit
import fr.luba.poc.i18n.tr
import java.util.Locale
import kotlin.math.abs
import kotlin.math.tan

/**
 * How the front camera sees the ground (flat ground, pinhole camera), used to place what it detects ([VisionGround],
 * [PathAhead]). The defaults are estimates; [fit] replaces them from marks on the ground at measured spots, tapped in
 * the live view on the Camera page.
 *
 * 2026-12-05 15:44: the gateway camera stopped a map sync for the parked car, placed 7 cm from the mower's side by these
 * estimates; user: the mower had already gone past where it would have collided. The user agreed to measure the camera.
 *
 * A ground point [aheadM] in front of the bumper and [rightM] to the right appears in the frame (0..1, y down) at
 * `y = horizon + heightFy / (aheadM + behindM)` and `x = centerX + rightM * fx / (aheadM + behindM)`.
 */
data class CameraGeometry(
    /** Height in the frame of the horizon on level ground (fraction from the top). */
    val horizon: Double,
    /** Camera height above the ground times the vertical focal length (frame heights): metres × frame heights. */
    val heightFy: Double,
    /** Camera lens behind the front bumper, metres. */
    val behindM: Double,
    /** Horizontal focal length, in frame widths. */
    val fx: Double,
    /** Column of the straight-ahead direction (fraction from the left). */
    val centerX: Double = 0.5,
    val calibrated: Boolean = false,
) {
    /** Ground distance from the lens of a frame row [y], or null when at or above the horizon. */
    fun distance(y: Double): Double? = (y - horizon).takeIf { it > 0.02 }?.let { heightFy / it }

    /** Metres to the right of the straight-ahead line of a frame column [x] seen at [distanceM] from the lens. */
    fun right(x: Double, distanceM: Double): Double = (x - centerX) * distanceM / fx

    fun encode(): String = String.format(Locale.ROOT, "%.4f,%.4f,%.4f,%.4f,%.4f,%d", horizon, heightFy, behindM, fx, centerX, if (calibrated) 1 else 0)

    companion object {
        private const val VERTICAL_FOV_DEG = 75.0
        private val FY = 0.5 / tan(Math.toRadians(VERTICAL_FOV_DEG / 2))
        /** Estimates used until the camera is measured (camera 0.15 m high, 0.10 m behind the bumper, 4:3, 75° vertical). */
        val DEFAULT = CameraGeometry(ObstacleRules.HORIZON.toDouble(), 0.15 * FY, 0.10, FY * 3.0 / 4.0)

        /** Geometry in use: the pilot loads it ([load]), the gateway receives it with the camera watch frame. */
        @Volatile var current: CameraGeometry = DEFAULT

        /** Robot camera lens at most this far behind the bumper; the gateway phone sits further back ([PhoneCamera.MAX_BEHIND_M]). */
        const val MAX_BEHIND_M = 0.6

        fun decode(text: String, maxBehindM: Double = MAX_BEHIND_M): CameraGeometry? {
            val v = text.trim().split(',').map { it.trim().toDoubleOrNull() ?: return null }
            if (v.size < 5 || v.take(5).any { !it.isFinite() }) return null
            return CameraGeometry(v[0], v[1], v[2], v[3], v[4], v.getOrNull(5) == 1.0).takeIf { it.sane(maxBehindM) }
        }

        private fun CameraGeometry.sane(maxBehindM: Double = MAX_BEHIND_M) = horizon in 0.1..0.8 && heightFy in 0.02..1.0 &&
            behindM in 0.0..maxBehindM && fx in 0.15..2.0 && centerX in 0.2..0.8

        private const val PREFS = "camera_geometry"
        private const val KEY = "geometry"

        fun load(context: Context) {
            current = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.let(::decode) ?: DEFAULT
        }

        fun save(context: Context, geometry: CameraGeometry?) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { if (geometry == null) remove(KEY) else putString(KEY, geometry.encode()) }
            current = geometry ?: DEFAULT
        }

        /** A mark tapped in the frame ([x], [y]) that lies [aheadM] in front of the bumper and [rightM] to its right. */
        data class Mark(val aheadM: Double, val rightM: Double, val x: Double, val y: Double)

        /**
         * Geometry from [marks]: at least three straight ahead (`rightM` 0) at different distances, which give the horizon,
         * `heightFy` and how far the lens is behind the bumper, and one or more to the side, which give `fx`. Returns the
         * geometry or the reason it cannot be fitted.
         */
        fun fit(marks: List<Mark>, maxBehindM: Double = MAX_BEHIND_M): Pair<CameraGeometry?, String?> {
            val ahead = marks.filter { it.rightM == 0.0 }
            val side = marks.filter { it.rightM != 0.0 }
            if (ahead.map { it.aheadM }.distinct().size < 3) return null to tr("Three marks straight ahead at different distances are needed", "Il faut trois repères droit devant à des distances différentes")
            if (side.isEmpty()) return null to tr("A mark to the side is needed", "Il faut un repère sur le côté")
            // y = h + K·u with u = 1/(ahead + behind): least squares on (h, K) for each behind, the best kept.
            var best: Triple<Double, Double, Double>? = null; var bestErr = Double.MAX_VALUE
            var behind = 0.0
            while (behind <= maxBehindM + 1e-9) {
                val u = ahead.map { 1.0 / (it.aheadM + behind) }; val y = ahead.map { it.y }
                val n = u.size; val mu = u.average(); val my = y.average()
                val sxx = u.sumOf { (it - mu) * (it - mu) }
                if (sxx > 1e-12) {
                    val k = u.indices.sumOf { (u[it] - mu) * (y[it] - my) } / sxx
                    val h = my - k * mu
                    val err = u.indices.sumOf { val e = y[it] - (h + k * u[it]); e * e } / n
                    if (k > 0 && err < bestErr) { bestErr = err; best = Triple(h, k, behind) }
                }
                behind += 0.005
            }
            val (h, k, b) = best ?: return null to tr("The marks straight ahead do not get lower in the frame as they get nearer: tap where each touches the ground", "Les repères droit devant ne descendent pas dans l'image en se rapprochant : touchez là où chacun touche le sol")
            val centerX = ahead.map { it.x }.average()
            val fxs = side.map { (it.x - centerX) * (it.aheadM + b) / it.rightM }
            val fx = fxs.average()
            if (fxs.any { it <= 0 }) return null to tr("The side mark is on the wrong side of the frame: check left and right", "Le repère latéral est du mauvais côté de l'image : vérifiez gauche et droite")
            val g = CameraGeometry(h, k, b, fx, centerX, calibrated = true)
            if (!g.sane(maxBehindM)) return null to tr("Measured values out of range (horizon %.2f, lens %.2f m behind, fx %.2f): check the distances and tap again".format(Locale.ROOT, h, b, fx),
                "Valeurs mesurées hors plage (horizon %.2f, objectif à %.2f m derrière, fx %.2f) : vérifiez les distances et recommencez".format(Locale.ROOT, h, b, fx))
            if (abs(centerX - 0.5) > 0.25) return null to tr("The marks straight ahead are far from the middle of the frame", "Les repères droit devant sont loin du milieu de l'image")
            return g to null
        }
    }
}
