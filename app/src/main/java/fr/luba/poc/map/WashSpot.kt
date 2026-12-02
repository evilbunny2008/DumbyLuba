package fr.luba.poc.map

import android.content.Context
import androidx.core.content.edit
import fr.luba.poc.i18n.tr
import fr.luba.poc.simulation.PointPlanner

/**
 * Washing spot of a robot (2026-12-02): a map point, saved where the robot stands, that it drives itself to with the
 * blades stopped, like the move to a point, to be hosed down. Kept per robot in the map frame, so map edits and syncs
 * keep it.
 */
object WashSpot {
    /** Refusal of [here] (robot position, [rtkFix]) as a washing spot on [map]; null when it is accepted. */
    fun refusal(map: RobotMap, here: Point?, rtkFix: Boolean): String? = when {
        here == null || !here.x.isFinite() || !here.y.isFinite() -> tr("Robot position unknown", "Position du robot inconnue")
        !rtkFix -> tr("RTK FIX needed to save the washing spot", "RTK FIX nécessaire pour enregistrer le lieu de lavage")
        !map.complete || map.shapes.isEmpty() -> tr("Robot map not loaded", "Carte du robot non chargée")
        PointPlanner.beyondMapped(map, here) -> tr("The robot is outside the mapped zones: the washing spot must be one it can drive to",
            "Le robot est hors des zones cartographiées : le lieu de lavage doit être un point qu'il peut rejoindre")
        PointPlanner.atExclusion(map, here) -> tr("The robot is on or against a no-go zone", "Le robot est sur ou contre une zone interdite")
        else -> null
    }
}

class WashSpotStore(context: Context) {
    private val prefs = context.getSharedPreferences("wash-spots", Context.MODE_PRIVATE)
    fun read(robotId: String): Point? = prefs.getString(robotId, null)?.split('|')?.let { v ->
        runCatching { Point(v[0].toDouble(), v[1].toDouble()) }.getOrNull()?.takeIf { it.x.isFinite() && it.y.isFinite() }
    }
    fun save(robotId: String, spot: Point?) = prefs.edit { if (spot == null) remove(robotId) else putString(robotId, "${spot.x}|${spot.y}") }
}
