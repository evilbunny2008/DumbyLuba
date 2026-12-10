package fr.luba.poc.mapsync

import android.content.Context
import androidx.core.content.edit
import fr.luba.poc.obstacles.LocalObstacle
import fr.luba.poc.vision.ObstacleRules

/**
 * Zones whose recording drives through plants (2026-12-05, user: Area A's eastern end has plants weeping to the
 * ground, and that strip must be mowed all the same). While such a zone is recorded, the gateway camera stops only for
 * people, animals and vehicles ([fr.luba.poc.vision.ObstacleRules.ALWAYS_STOP]): plants, pots and the furniture the
 * model sees in foliage do not stop it. Kept per corrected-map shape id; off by default.
 */
object MapSyncPlants {
    private const val PREFS = "map_sync_plants"
    private const val KEY = "shape_ids"

    fun load(context: Context): Set<Long> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    /**
     * Saved obstacle learnt only from camera stops on things a zone recorded through plants drives through (a "potted
     * plant", "chair", "bench"... seen in foliage). 2026-12-05 20:16: the camera stopped the Area A recording at the
     * weeping plants and saved them as an obstacle; every later plan bent the outline round it and was refused, so the
     * switch alone could not get the zone recorded.
     */
    fun cameraFixture(obstacle: LocalObstacle): Boolean = obstacle.incidents.isNotEmpty() &&
        obstacle.incidents.all { it.kind.startsWith("camera_") && it.kind.removePrefix("camera_") !in ObstacleRules.ALWAYS_STOP }

    fun set(context: Context, shapeId: Long, on: Boolean): Set<Long> {
        val next = load(context).let { if (on) it + shapeId else it - shapeId }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putStringSet(KEY, next.map { it.toString() }.toSet()) }
        return next
    }
}
