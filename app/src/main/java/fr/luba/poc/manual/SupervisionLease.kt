package fr.luba.poc.manual

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue

/**
 * "I am supervising the robot", ticked once for every manual control screen (manual page, map correction editor, sync
 * page) and kept [DURATION_MS] after the last joystick input, each input renewing it (2026-12-05, user: tiresome to tick
 * it again every time). Unticking ends it at once; once it lapses the joysticks are locked until it is ticked again.
 */
class SupervisionLease(private val now: () -> Long = SystemClock::elapsedRealtime) {
    /** End of the lease ([now] clock), 0 when not ticked. Observable: the screens recompose when it changes. */
    var until by mutableLongStateOf(0L)
        private set

    val active: Boolean get() = until != 0L && now() < until

    /** Ticked or unticked by the user. */
    fun set(on: Boolean) { until = if (on) now() + DURATION_MS else 0L }

    /** A joystick input: renews a lease still running, never revives a lapsed one. */
    fun renew() { if (active) until = now() + DURATION_MS }

    /** Clears a lapsed lease, so that the tick box shows it unticked. */
    fun expireIfLapsed() { if (until != 0L && now() >= until) until = 0L }

    /** Time since the tick or the last joystick input, null when not running. */
    fun idleMs(): Long? = if (active) now() - (until - DURATION_MS) else null

    /** Time left, 0 when not running. */
    fun remainingMs(): Long = if (active) until - now() else 0L

    companion object {
        const val DURATION_MS = 5 * 60_000L
        /** With the blades turning ("Mow while driving"), the lease lasts this long after the last input (2026-12-06, user). */
        const val BLADES_DURATION_MS = 30_000L
        /** Shared by every manual control screen. */
        val shared = SupervisionLease()
    }
}
