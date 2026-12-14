package fr.luba.poc

/**
 * Runs [block] and drops any failure. The explicit form of a bare `runCatching { … }` whose result is never read:
 * Kotlin 2.5's unused-return-value checker flags those, as a dropped `Result` usually hides a forgotten error. Here the
 * failure is dropped on purpose (best-effort cleanup, logging, optional hardware). Same catch as `runCatching`: every
 * [Throwable]. Inline, so a `return` inside [block] still leaves the caller.
 */
@Suppress("TooGenericExceptionCaught")
inline fun quietly(block: () -> Unit) {
    try { block() } catch (e: Throwable) {
        // Dropped on purpose: the caller chose best effort (see above).
    }
}
