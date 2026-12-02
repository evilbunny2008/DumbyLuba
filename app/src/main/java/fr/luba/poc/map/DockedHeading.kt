package fr.luba.poc.map

import fr.luba.poc.simulation.DockExitMemory
import fr.luba.poc.simulation.MapBase

/**
 * Heading shown for a robot sitting on its dock. On the dock the Yuka mini publishes a stored pose, the same 173.5° at
 * every docking whatever way the dock faces (2026-12-02: its straight exits left at 140–155°), so the map drew it turned
 * across its station. Docked within [DockExitMemory.NEAR_M] of the base, it is drawn along the base's axis, the exit
 * line learned from its real exits ([fr.luba.poc.simulation.BaseStore.learnedAxis]); the robot drives out forwards.
 */
object DockedHeading {
    fun shown(heading: Double?, at: Point, chargeState: Int?, base: MapBase?): Double? {
        val entry = base?.entryHeadingDegrees ?: return heading
        if (chargeState == null || chargeState == 0 || at.distance(base.point) > DockExitMemory.NEAR_M) return heading
        return MapHeading.normalize(entry - 180.0)
    }
}
