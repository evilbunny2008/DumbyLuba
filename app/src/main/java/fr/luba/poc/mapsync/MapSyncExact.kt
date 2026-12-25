package fr.luba.poc.mapsync

import android.content.Context
import androidx.core.content.edit
import fr.luba.poc.map.MapCorrections
import fr.luba.poc.map.RobotMap

/**
 * Zones whose points the sync drives exactly ([MapSyncPlanner.exactTrace]). The default for every zone (2026-12-05, user:
 * the edge is the path the mower took while its boundary was driven); the phone keeps only the zones (corrected-map shape
 * ids) switched back to the inset trace on the sync page.
 */
object MapSyncExact {
    private const val PREFS = "map_sync_exact"
    private const val INSET_KEY = "inset_shape_ids"

    /** Zones switched off: traced half a chassis plus a margin inside their edge. */
    fun loadInset(context: Context): Set<Long> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(INSET_KEY, emptySet()).orEmpty()
            .mapNotNull { it.toLongOrNull() }.toSet()

    fun set(context: Context, shapeId: Long, exact: Boolean): Set<Long> {
        val next = loadInset(context).let { if (exact) it - shapeId else it + shapeId }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putStringSet(INSET_KEY, next.map { it.toString() }.toSet()) }
        return next
    }

    /**
     * Drops the inset choices of zones drawn on the phone that no longer exist ([stillThere] false). Their ids are reused
     * by the next zone added on the phone, which then inherited the old choice: 2026-12-25 a zone kept on the phone after
     * its robot copy was deleted got a reused id and was traced inside its line instead of along the mower's path.
     */
    fun prune(context: Context, stillThere: (Long) -> Boolean): Set<Long> {
        val current = loadInset(context)
        val next = prunedSet(current, stillThere)
        if (next != current) context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putStringSet(INSET_KEY, next.map { it.toString() }.toSet()) }
        return next
    }

    /** [inset] without the zones drawn on the phone ([MapCorrections.isAdded]) that are gone; robot zones are kept. */
    fun prunedSet(inset: Set<Long>, stillThere: (Long) -> Boolean): Set<Long> =
        inset.filterTo(mutableSetOf()) { !MapCorrections.isAdded(it) || stillThere(it) }

    /** Zones of [map] driven exactly: all of them but the [inset] ones. */
    fun exactIds(map: RobotMap, inset: Set<Long>): Set<Long> =
        map.shapes.filter { SyncKind.of(it) == SyncKind.ZONE }.map { it.id }.toSet() - inset
}
