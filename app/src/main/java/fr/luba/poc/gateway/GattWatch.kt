package fr.luba.poc.gateway

/**
 * Bluetooth link of the gateway to the robot while it drives, for the gateway log: a summary every [WINDOW_MS] and an
 * entry when the link stalls. 2027-01-01: writes went from about 70 ms to 200 ms and the queue filled up again and again,
 * and nothing said whether it was the signal, the Wi-Fi beside it, the phone or the robot. Times are monotonic (ms).
 * Radio retransmissions are not visible to an app: they only show as longer writes.
 */
internal class GattWatch {
    class Entry(val event: String, val detail: String, val fields: Map<String, Any?>)

    private var since = 0L
    private val writes = mutableListOf<Int>()
    private var failed = 0
    private var refused = 0
    private var notifications = 0
    private var lastNotification = 0L
    private var silenceMs = 0L
    private var maxQueue = 0
    private var rssi = mutableListOf<Int>()
    private var lastTick = 0L
    private var tickGapMs = 0L
    private var drove = false
    private var stalled = false
    /** Connection parameters granted by the robot: kept until they change or the link is opened again. */
    private var parameters: Map<String, Any?> = emptyMap()

    fun opened() { parameters = emptyMap(); lastNotification = 0L; stalled = false; restart(0L) }
    fun parameters(fields: Map<String, Any?>) { parameters = fields }
    fun wrote(ms: Int, ok: Boolean, setpoint: Boolean) { if (ok) writes += ms else failed++; if (setpoint) drove = true }
    fun refused() { refused++ }
    fun queued(size: Int) { maxQueue = maxOf(maxQueue, size) }
    fun rssi(dbm: Int) { rssi += dbm }
    fun notified(now: Long) {
        if (lastNotification != 0L) silenceMs = maxOf(silenceMs, now - lastNotification)
        lastNotification = now; notifications++
    }

    /** Called about every 250 ms: the entries due. Nothing while the robot is not driven. */
    fun tick(now: Long, tracking: Boolean, queued: Int, inFlightMs: Long?): List<Entry> {
        queued(queued)
        if (lastTick != 0L) tickGapMs = maxOf(tickGapMs, now - lastTick)
        lastTick = now
        if (since == 0L) since = now
        val entries = mutableListOf<Entry>()
        if (queued > STALL_QUEUE || (inFlightMs ?: 0L) >= STALL_WRITE_MS) stall(now, queued, inFlightMs)?.let { entries += it }
        else if (queued <= 1) stalled = false
        if (now - since >= WINDOW_MS) {
            if (tracking || drove) entries += Entry(EVENT, "Bluetooth link over ${(now - since) / 1000} s", fields(now, queued, inFlightMs))
            restart(now)
        }
        return entries
    }

    /** The link stalls: one entry until it has recovered, with what the current window has seen. */
    fun stall(now: Long, queued: Int, inFlightMs: Long?): Entry? {
        if (stalled) return null
        stalled = true
        queued(queued)
        return Entry(STALL_EVENT, "Bluetooth link stalled: $queued waiting, write in progress for ${inFlightMs ?: 0} ms", fields(now, queued, inFlightMs))
    }

    private fun fields(now: Long, queued: Int, inFlightMs: Long?): Map<String, Any?> {
        val sorted = writes.sorted()
        return mapOf("windowMs" to if (since == 0L) 0L else now - since, "writes" to sorted.size,
            "writeAvgMs" to sorted.takeIf { it.isNotEmpty() }?.average()?.toInt(), "writeP90Ms" to sorted.getOrNull(sorted.size * 9 / 10),
            "writeMaxMs" to sorted.lastOrNull(), "writesFailed" to failed, "writesRefused" to refused, "queue" to queued, "queueMax" to maxQueue,
            "inFlightMs" to inFlightMs, "notifications" to notifications,
            "silenceMaxMs" to maxOf(silenceMs, if (lastNotification == 0L) 0L else now - lastNotification),
            "rssiAvg" to rssi.takeIf { it.isNotEmpty() }?.average()?.toInt(), "rssiMin" to rssi.minOrNull(), "tickGapMaxMs" to tickGapMs) + parameters
    }

    private fun restart(now: Long) {
        since = now; writes.clear(); failed = 0; refused = 0; notifications = 0; silenceMs = 0; maxQueue = 0; rssi.clear(); tickGapMs = 0; drove = false
    }

    companion object {
        const val EVENT = "gateway_ble_link"
        const val STALL_EVENT = "gateway_ble_stall"
        const val PARAMETERS_EVENT = "gatt_parameters"
        val EVENTS = setOf(EVENT, STALL_EVENT, PARAMETERS_EVENT)
        const val WINDOW_MS = 5_000L
        /** As the tracking's own limit ([GatewayRobot.linkProblem]): more than 4 frames waiting. */
        const val STALL_QUEUE = 4
        const val STALL_WRITE_MS = 1_000L
    }
}
