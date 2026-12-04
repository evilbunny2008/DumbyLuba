package fr.luba.poc.mapsync

import android.content.Context

/**
 * Zones (corrected-map shape ids) whose edge was placed with the mower: the sync drives their points exactly
 * ([MapSyncPlanner.exactTrace]). Chosen per zone on the sync page, kept on the phone (2026-12-05, user request).
 */
object MapSyncExact {
    private const val PREFS = "map_sync_exact"
    private const val KEY = "shape_ids"

    fun load(context: Context): Set<Long> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty()
            .mapNotNull { it.toLongOrNull() }.toSet()

    fun set(context: Context, shapeId: Long, on: Boolean): Set<Long> {
        val next = load(context).let { if (on) it + shapeId else it - shapeId }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, next.map { it.toString() }.toSet()).apply()
        return next
    }
}
