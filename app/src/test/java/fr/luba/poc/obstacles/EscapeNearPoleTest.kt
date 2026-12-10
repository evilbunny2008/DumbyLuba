package fr.luba.poc.obstacles

import fr.luba.poc.map.Point
import fr.luba.poc.simulation.DriftRecovery
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-01 at 00:55: escape from the clothes line pole ended inside the tracking reserve, then a back-off towards it. */
class EscapeNearPoleTest {
    private val pole = Point(-3.801, -3.265)
    private val radius = 0.1
    private val exclusion = 0.5

    private fun inside(at: Point, next: Point, escaping: Boolean) =
        FollowObstacleGuard.intrudes(pole, at, next, radius, exclusion, planned = true, escaping = escaping)

    @Test fun afterTheEscapeEdgeTheRobotMovingAwayIsNotStoppedUntilClear() {
        // 2026-12-10: the 12-01 stop point (0.72 m, moving away) is past the side reserve of a planned obstacle (0.65 m).
        assertFalse(inside(Point(-3.09, -3.36), Point(-2.90, -3.50), false))
        val at = Point(-3.206, -3.345); val ahead = Point(-2.968, -3.377) // 0.60 m from the pole, moving away
        assertTrue("the plain guard stops it", inside(at, ahead, false))
        val latch = FollowObstacleGuard.EscapeLatch()
        assertTrue(latch.update(true) { true })
        // Next edge: still inside the reserve, moving away: escape rules kept, no stop.
        val escaping = latch.update(false) { inside(at, ahead, false) }
        assertTrue(escaping)
        assertFalse(inside(at, ahead, escaping))
        // Moving back towards the pole is still stopped.
        assertTrue(inside(at, Point(-3.42, -3.30), escaping))
        // Once clear of the reserve, the latch drops and the normal guard applies again.
        assertFalse(latch.update(false) { false })
        assertFalse(latch.update(false) { true })
    }

    @Test fun aBackOffTowardsANearbyObstacleIsRejected() {
        val at = Point(-3.09, -3.36); val heading = 325.0
        val rad = Math.toRadians(heading)
        val back = Point(at.x - 0.1 * Math.cos(rad), at.y - 0.1 * Math.sin(rad))
        assertTrue(DriftRecovery.towardsObstacle(at, back, listOf(pole)))
        val forward = Point(at.x + 0.1 * Math.cos(rad), at.y + 0.1 * Math.sin(rad))
        assertFalse(DriftRecovery.towardsObstacle(at, forward, listOf(pole)))
        assertFalse("far obstacles ignored", DriftRecovery.towardsObstacle(at, back, listOf(Point(-8.0, -6.0))))
    }
}
