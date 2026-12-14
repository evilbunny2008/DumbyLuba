package fr.luba.poc.ble

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Sun elevation above the horizon (degrees) at a WGS84 position, low-precision almanac formulas (±1°). */
object SunPosition {
    fun elevation(lat: Double, lon: Double, epochMs: Long): Double {
        val d = epochMs / 86_400_000.0 - 10_957.5 // days since J2000.0
        val g = Math.toRadians(357.529 + 0.98560028 * d)
        val q = 280.459 + 0.98564736 * d
        val l = Math.toRadians(q + 1.915 * sin(g) + 0.020 * sin(2 * g))
        val e = Math.toRadians(23.439 - 0.00000036 * d)
        val ra = Math.toDegrees(atan2(cos(e) * sin(l), cos(l)))
        val dec = asin(sin(e) * sin(l))
        val gmst = (18.697374558 + 24.06570982441908 * d) * 15.0
        val ha = Math.toRadians(gmst + lon - ra)
        val phi = Math.toRadians(lat)
        return Math.toDegrees(asin(sin(phi) * sin(dec) + cos(phi) * cos(dec) * cos(ha)))
    }
}

/**
 * Headlamp for the automatic drives in the dark: the gateway's camera watch ([fr.luba.poc.vision.GatewayVision]) sees
 * nothing without it. 2026-12-02 21:30, after dark, lamp off: the map sync drove the robot into the garden cart.
 * Switched on when a drive starts with the sun below [DARK_ELEVATION], or during it when the gateway's camera finds
 * the image too dark ([darkSeen]: earlier on a cloudy evening). Never switched off here: the robot's own docking
 * switches it off once docked (user's choice, 2026-12-02).
 *
 * Always at full brightness, even when the lamp already reads on, and for the Mammotion return to dock too
 * ([returning]). 2026-12-14, user: the firmware lit it dim for a return to dock and the app did not step in: the return
 * is not one of the app's drives, and a lamp already on was left as it was.
 */
class DriveLamp(
    private val switch: (Boolean) -> Boolean,
    private val dark: () -> Boolean,
    /** Runs the action after the delay (ms), off the caller's thread. */
    private val later: (Long, () -> Unit) -> Unit = { _, _ -> },
) {
    private var armed = false
    private var returning = false

    /** Drive (not) running. */
    @Synchronized fun armed(running: Boolean) {
        if (running == armed) return
        armed = running
        if (running && dark()) full()
    }

    /**
     * Mammotion return to dock (not) running. The firmware lights the lamp itself, dim, as the return starts: full
     * brightness asked at once and again after [RETURN_REASSERT_MS], in case the firmware's own switch lands after ours.
     */
    @Synchronized fun returning(active: Boolean) {
        if (active == returning) return
        returning = active
        if (active && dark()) {
            full()
            later(RETURN_REASSERT_MS) { synchronized(this) { if (returning) full() } }
        }
    }

    /** The gateway's camera finds the image too dark during a drive (cloudy dusk, shade): lamp on, as at night. */
    @Synchronized fun darkSeen() {
        if (armed || returning) full()
    }

    private fun full() { val _ = switch(true) }

    companion object {
        /** Sun elevation under which the camera needs the lamp (degrees): from shortly before sunset. */
        const val DARK_ELEVATION = 2.0
        /** Second full-brightness request after a Mammotion return starts (ms). */
        const val RETURN_REASSERT_MS = 4_000L

        fun dark(lat: Double?, lon: Double?, now: Long): Boolean =
            lat != null && lon != null && SunPosition.elevation(lat, lon, now) < DARK_ELEVATION
    }
}
