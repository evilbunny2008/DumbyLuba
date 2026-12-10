package fr.luba.poc.alerts

/**
 * Alert thresholds for the gateway phone battery (same scale as the displayed warnings: low below 25 %, very low
 * below 15 %). 3-point hysteresis so the alert does not repeat around a threshold; gateway plugged in or unknown
 * reading: no alert.
 */
object GatewayAlertPolicy {
    const val WARNING_PERCENT = 24
    const val CRITICAL_PERCENT = 14
    const val HYSTERESIS = 3

    fun battery(percent: Int, charging: Boolean, prior: Severity?): Severity? = when {
        charging || percent !in 0..100 -> null
        percent <= CRITICAL_PERCENT -> Severity.CRITICAL
        prior == Severity.CRITICAL && percent <= CRITICAL_PERCENT + HYSTERESIS -> Severity.CRITICAL
        percent <= WARNING_PERCENT -> Severity.WARNING
        prior != null && percent <= WARNING_PERCENT + HYSTERESIS -> Severity.WARNING
        else -> null
    }

    /**
     * Gateway phone battery temperature, in 1/10 °C ([GatewayHealth.batteryTempDeciC], [TEMPERATURE_UNKNOWN] when not
     * reported). 2026-12-10, user: the gateway left in a freezer reached 1 °C with no warning on the pilot. Hot: safe up to
     * 45 °C on this phone; cold: Li-ion batteries should not charge below 0 °C and the phone shuts down well before
     * -10 °C. Android's own thermal status (3 severe, 4+ critical) also counts as hot. [TEMPERATURE_HYSTERESIS_DECI_C]
     * keeps the alert from repeating around a threshold.
     */
    fun temperature(deciC: Int, thermalStatus: Int, prior: Severity?): Severity? {
        val known = deciC != TEMPERATURE_UNKNOWN
        val h = TEMPERATURE_HYSTERESIS_DECI_C
        fun hot(limit: Int) = known && deciC >= limit
        fun cold(limit: Int) = known && deciC <= limit
        return when {
            thermalStatus >= 4 || hot(HOT_CRITICAL_DECI_C) || cold(COLD_CRITICAL_DECI_C) -> Severity.CRITICAL
            prior == Severity.CRITICAL && (hot(HOT_CRITICAL_DECI_C - h) || cold(COLD_CRITICAL_DECI_C + h)) -> Severity.CRITICAL
            thermalStatus >= 3 || hot(HOT_WARNING_DECI_C) || cold(COLD_WARNING_DECI_C) -> Severity.WARNING
            prior != null && (hot(HOT_WARNING_DECI_C - h) || cold(COLD_WARNING_DECI_C + h)) -> Severity.WARNING
            else -> null
        }
    }
    const val TEMPERATURE_UNKNOWN = -1
    const val HOT_WARNING_DECI_C = 450
    const val HOT_CRITICAL_DECI_C = 500
    const val COLD_WARNING_DECI_C = 50
    const val COLD_CRITICAL_DECI_C = 0
    const val TEMPERATURE_HYSTERESIS_DECI_C = 20

    /** Loss of the Wi-Fi tunnel to the gateway: critical if the robot was moving, otherwise a warning. */
    fun lost(moving: Boolean): Severity = if (moving) Severity.CRITICAL else Severity.WARNING
}
