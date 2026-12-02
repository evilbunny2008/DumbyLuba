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
 * Switched on when a drive starts with the sun below [DARK_ELEVATION] and the lamp not already on; switched off
 * [LINGER_MS] after the last drive, only if it was switched on here (the user's own lamp is left alone).
 */
class DriveLamp(
    private val lampOn: () -> Boolean?,
    private val switch: (Boolean) -> Boolean,
    private val dark: () -> Boolean,
) {
    private var armed = false
    private var ours = false
    private var offAt = 0L

    /** Drive (not) running; returns the time to call [tick] at, or 0. */
    @Synchronized fun armed(now: Long, running: Boolean): Long {
        if (running == armed) return 0L
        armed = running
        if (running) {
            offAt = 0L
            if (!ours && lampOn() != true && dark() && switch(true)) ours = true
            return 0L
        }
        if (!ours) return 0L
        offAt = now + LINGER_MS
        return offAt
    }

    @Synchronized fun tick(now: Long) {
        if (armed || !ours || offAt == 0L || now < offAt) return
        offAt = 0L; ours = false
        switch(false)
    }

    companion object {
        /** Sun elevation under which the camera needs the lamp (degrees): from shortly before sunset. */
        const val DARK_ELEVATION = 2.0
        /** Lamp kept between drives (map sync items, mowing legs). */
        const val LINGER_MS = 60_000L

        fun dark(lat: Double?, lon: Double?, now: Long): Boolean =
            lat != null && lon != null && SunPosition.elevation(lat, lon, now) < DARK_ELEVATION
    }
}
