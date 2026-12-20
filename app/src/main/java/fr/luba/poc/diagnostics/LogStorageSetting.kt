package fr.luba.poc.diagnostics

import android.content.Context
import fr.luba.poc.i18n.tr
import java.io.File

/**
 * Space the event logs may take on this phone (user, 2026-12-20: the phones have plenty of storage, and the runs
 * needed to look into a problem had already gone: only the last 5 launches were kept). Standard keeps the earlier
 * fixed limits. A budget applies to the launches kept on the phone and to their copies readable over adb, each; it is
 * read when the app starts, and Android's own free space always comes first ([MIN_FREE_BYTES]).
 */
object LogStorageSetting {
    private const val PREFS = "log_storage"
    private const val KEY = "budget_mb"
    const val STANDARD = 0
    /** Choices offered, in MB (0: standard). */
    val CHOICES = listOf(STANDARD, 1024, 2048, 5120, 10240)
    private const val MB = 1024L * 1024
    /** Below this free space a budget is not used: the standard limits apply. */
    const val MIN_FREE_BYTES = 2048L * MB

    fun budgetMb(context: Context): Int = context.getSharedPreferences(PREFS, 0).getInt(KEY, STANDARD).takeIf { it in CHOICES } ?: STANDARD
    fun set(context: Context, mb: Int) { context.getSharedPreferences(PREFS, 0).edit().putInt(KEY, mb.takeIf { it in CHOICES } ?: STANDARD).apply() }
    fun label(mb: Int): String = if (mb == STANDARD) tr("Standard", "Standard") else "${mb / 1024} GB"

    /** Limits of one launch, from the setting [mb] and the free space of [dir]. */
    data class Limits(val runBytes: Long, val mirrorRunBytes: Long, val otherRunsBytes: Long, val mirroredRunsBytes: Long?)

    fun limits(mb: Int, dir: File?): Limits {
        val free = dir?.let { runCatching { it.usableSpace }.getOrNull() } ?: 0L
        val budget = if (mb == STANDARD || free < MIN_FREE_BYTES) null else minOf(mb * MB, free / 2)
        return if (budget == null) Limits(256 * MB, 96 * MB, 256 * MB, null)
        else Limits(maxOf(256 * MB, budget / 4), maxOf(96 * MB, budget / 4), maxOf(256 * MB, budget), budget)
    }

    /**
     * Copied launches to delete: newest first, kept while they total at most [maxBytes], at least [keepAtLeast] kept;
     * [maxBytes] null keeps exactly [keepAtLeast].
     */
    fun prunable(runs: List<Pair<File, Long>>, maxBytes: Long?, keepAtLeast: Int): List<File> {
        if (maxBytes == null) return runs.drop(keepAtLeast).map { it.first }
        var total = 0L
        return runs.filterIndexed { i, (_, size) -> total += size; i >= keepAtLeast && total > maxBytes }.map { it.first }
    }
}
