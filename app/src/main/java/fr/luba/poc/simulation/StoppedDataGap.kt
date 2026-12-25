package fr.luba.poc.simulation

/**
 * Robot reports missing for a few seconds while the robot is already stopped between two parts of a route (the
 * stop confirmation before docking, the docking checks): waited out instead of ending the run. 2026-12-24 19:05:
 * the reports to the gateway stopped for 5.3 s in front of the base while the gateway phone's Wi-Fi was weak and
 * roaming; the 2 s freshness check ended the mowing there and it did not dock by itself.
 * Only a gap in the reports is waited for: any other refusal (protection, battery, sensors) stops at once.
 */
object StoppedDataGap {
    /** Longest gap waited for, robot stopped. */
    const val MAX_WAIT_MS = 10_000L
    private const val FRESH_MS = 2_000L

    fun stale(stateAgeMs: Long, positionAgeMs: Long?): Boolean =
        stateAgeMs !in 0..FRESH_MS || (positionAgeMs != null && positionAgeMs !in 0..FRESH_MS)

    /** True: wait and look again; false: give up with the refusal. */
    fun keepWaiting(stateAgeMs: Long, positionAgeMs: Long?, waitedMs: Long): Boolean =
        stale(stateAgeMs, positionAgeMs) && waitedMs < MAX_WAIT_MS
}
