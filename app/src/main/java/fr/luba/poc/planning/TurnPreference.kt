package fr.luba.poc.planning

import fr.luba.poc.map.Preview

/**
 * Automatic direction: the fewest pass turns preferred. 2026-12-10, user: the automatic direction should prefer the
 * directions with the least turns; it did for one area but not for others. Replayed: the planner picked the direction
 * with the fewest turns (for example 41 passes instead of 67 in one area), then dropped it for the 15° reference, chosen by
 * length, because it left 0.3 to 1 point more of the area uncut than that reference, over the 0.2 point allowed.
 */
object TurnPreference {
    /** Uncut share of the target accepted below the reference for a plan with fewer pass turns. */
    const val COVERAGE_TOLERANCE = 0.015
    /** Share accepted otherwise (unchanged). */
    const val DEFAULT_TOLERANCE = 0.002

    /** Pass turns of [p]: one at the end of each pass. */
    fun turns(p: Preview): Int = p.passes.size

    fun fewer(plan: Preview, reference: Preview): Boolean =
        plan.passes.isNotEmpty() && reference.passes.isNotEmpty() && turns(plan) < turns(reference)

    fun tolerance(fewerTurns: Boolean): Double = if (fewerTurns) COVERAGE_TOLERANCE else DEFAULT_TOLERANCE

    /** Neither valid: [current] kept over [next] when it has fewer pass turns and mows within [COVERAGE_TOLERANCE] of it. */
    fun keep(current: CandidateResult, next: CandidateResult): Boolean {
        val a = current.preview ?: return false
        val b = next.preview ?: return true
        val ca = current.metrics?.coverage ?: return false
        val cb = next.metrics?.coverage ?: return true
        return fewer(a, b) && ca >= cb - COVERAGE_TOLERANCE
    }
}
