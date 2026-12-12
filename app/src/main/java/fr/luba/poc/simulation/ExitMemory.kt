package fr.luba.poc.simulation

import fr.luba.poc.map.Point

/**
 * Places where a mowing's trajectory exits left the robot beyond its task area, kept across its automatic resumes
 * ([TransientResume]): each resume starts a new route run, whose own count of exits at the same place starts again at
 * zero. 2026-12-12: the outermost pass of a strip drifted over the edge three times in two minutes, each resume driving
 * the robot back inside and then down the same pass again, until a back-off ended the mowing. A second exit within
 * [SAME_SPOT_M] of an earlier one of the same mowing ([MissionCheckpoint.startedAt]) defers that stretch to the end of
 * the mowing ([SmartResume.deferBlocked]), given up if it fails there again.
 */
class ExitMemory {
    private var mission = Long.MIN_VALUE
    private val spots = mutableListOf<Point>()

    /** An earlier exit of mowing [mission] beyond its area lies within [SAME_SPOT_M] of [spot]. */
    @Synchronized fun repeated(mission: Long, spot: Point): Boolean {
        if (mission != this.mission) return false
        return spots.any { it.distance(spot) < SAME_SPOT_M }
    }

    /** Exit of mowing [mission] beyond its area at [spot]; returns true when it repeats an earlier one ([repeated]). */
    @Synchronized fun record(mission: Long, spot: Point): Boolean {
        if (mission != this.mission) { this.mission = mission; spots.clear() }
        val repeat = repeated(mission, spot)
        // A deferred stretch starts afresh: a later exit there is the retry's own, handled by the deferral.
        if (repeat) spots.removeAll { it.distance(spot) < SAME_SPOT_M } else spots += spot
        return repeat
    }

    companion object {
        const val SAME_SPOT_M = SmartResume.SAME_SPOT_M
    }
}
