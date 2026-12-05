package fr.luba.poc.map

import android.content.Context
import androidx.core.content.edit
import fr.luba.poc.i18n.tr
import fr.luba.poc.simulation.PointPlanner

/**
 * Front gate stops of a robot (2026-12-05, user): like the washing spot ([WashSpot]), map points saved where the robot
 * stands, that it drives itself to with the blades stopped. On arrival the pilot posts a notification to open the gate.
 * [INSIDE]: in front of the gate on the way out; [OUTSIDE]: beyond it, on the way back to the dock.
 */
enum class GateSide(private val en: String, private val fr: String, val key: String) {
    INSIDE("Front gate (inside)", "Portail (intérieur)", "inside"),
    OUTSIDE("Outside the gate", "Devant le portail (extérieur)", "outside");
    val label: String get() = tr(en, fr)
}

object GateSpot {
    /**
     * Refusal of [here] (robot position, [rtkFix]) as a gate stop on [map]; null when it is accepted. Unlike the washing
     * spot it may lie beyond the mapped zones (outside the gate): the move to it is then a supervised off-map section.
     */
    fun refusal(map: RobotMap, here: Point?, rtkFix: Boolean): String? = when {
        here == null || !here.x.isFinite() || !here.y.isFinite() -> tr("Robot position unknown", "Position du robot inconnue")
        !rtkFix -> tr("RTK FIX needed to save the gate stop", "RTK FIX nécessaire pour enregistrer l'arrêt au portail")
        !map.complete || map.shapes.isEmpty() -> tr("Robot map not loaded", "Carte du robot non chargée")
        PointPlanner.atExclusion(map, here) -> tr("The robot is on or against a no-go zone", "Le robot est sur ou contre une zone interdite")
        else -> null
    }

    /** Arrival accepted when the drive ended this close to the stop. */
    const val ARRIVED_M = 0.6
}

class GateSpotStore(context: Context) {
    private val prefs = context.getSharedPreferences("gate-spots", Context.MODE_PRIVATE)
    private fun key(robotId: String, side: GateSide) = "$robotId|${side.key}"
    fun read(robotId: String, side: GateSide): Point? = prefs.getString(key(robotId, side), null)?.split('|')?.let { v ->
        runCatching { Point(v[0].toDouble(), v[1].toDouble()) }.getOrNull()?.takeIf { it.x.isFinite() && it.y.isFinite() }
    }
    fun save(robotId: String, side: GateSide, spot: Point?) = prefs.edit {
        if (spot == null) remove(key(robotId, side)) else putString(key(robotId, side), "${spot.x}|${spot.y}")
    }
}
