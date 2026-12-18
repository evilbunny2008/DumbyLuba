package fr.luba.poc.ble

/**
 * Pilot in the background with nothing for it to do: the robot link (foreground service, wake lock, high-performance
 * Wi-Fi lock) is closed to spare the phone's battery and heat, and reopened by the automatic search when the app comes
 * back to the foreground. Only through the gateway, which keeps its own Bluetooth link to the robot, and only with the
 * robot charging on its base and no task, sync, recording, recharge cycle or resume pending.
 */
object LinkPark {
    const val CHECK_MS = 30_000L
    const val AFTER_MS = 2 * 60_000L

    data class Situation(
        val viaGateway: Boolean,
        val chargeState: Int?,
        val screenActivity: Boolean,
        val autonomous: Boolean,
        val syncing: Boolean,
        val remoteLeg: Boolean,
        val rechargeCycle: Boolean,
        val checkpoint: Boolean,
        val resumePending: Boolean,
        val relay: Boolean,
    )

    fun idle(s: Situation): Boolean = s.viaGateway && s.chargeState in CHARGING && !s.screenActivity && !s.autonomous &&
        !s.syncing && !s.remoteLeg && !s.rechargeCycle && !s.checkpoint && !s.resumePending && !s.relay

    /** Start of the current idle stretch: kept while idle, set at [now] when it begins, 0 when anything is going on. */
    fun since(previous: Long, idle: Boolean, now: Long): Long = if (!idle) 0L else if (previous == 0L) now else previous

    fun due(since: Long, now: Long): Boolean = since != 0L && now - since >= AFTER_MS

    private val CHARGING = setOf(1, 2)
}
