package fr.luba.poc.diagnostics

import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import fr.luba.poc.mapsync.MapSyncPlanner
import fr.luba.poc.mapsync.SyncKind
import fr.luba.poc.simulation.PointPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-02 10:41:17: outline trace of "DL zone 1" stopped at its sharp south corner. The robot was turning while
 * moving (heading 187.8°, target at 147°); projected straight along 187.8° its envelope crossed the zone edge, so the
 * recording was abandoned although the robot was steering away from that edge.
 */
class RollingTurnGuardTest {
    private val outline = listOf(-13.018 to 2.311, -13.267 to 1.353, -13.389 to 1.058, -13.663 to -0.22, -13.732 to -0.87,
        -13.609 to -1.435, -12.851 to -2.148, -12.894 to -2.171, -12.996 to -2.335, -13.026 to -2.979, -13.548 to -4.491,
        -13.559 to -4.562, -13.536 to -5.181, -13.444 to -5.34, -12.958 to -5.644, -12.915 to -5.664, -11.523 to -6.123,
        -11.867 to -7.194, -12.285 to -7.777, -13.239 to -9.437, -13.453 to -9.537, -13.591 to -9.489, -16.518 to -7.384,
        -15.635 to -5.745, -15.613 to -5.622, -15.735 to -4.828, -15.784 to -4.726, -15.998 to -4.489, -16.028 to -4.462,
        -16.916 to -3.811, -17.08 to -3.805, -14.608 to 1.812, -14.43 to 2.125, -14.341 to 2.41, -14.267 to 2.36,
        -14.179 to 2.343, -14.085 to 2.348, -13.918 to 2.398, -13.33 to 2.299, -13.132 to 2.386).map { (x, y) -> Point(x, y) }

    /** 10:54: robot left at the sharp south corner; the loop must not start on it. */
    @Test fun theRecordedLoopStartsOnAStraightStretchNotOnTheSharpCorner() {
        val trace = MapSyncPlanner.trace(SyncKind.ZONE, outline)
        val robot = Point(-13.58, -8.97)
        val started = MapSyncPlanner.startNear(trace, true, robot)
        val loop = started.dropLast(1)
        assertTrue("start ${started.first()}", MapSyncPlanner.straightStart(loop, 0))
        assertTrue("start ${started.first()} still near the robot", started.first().distance(robot) < 3.0)
        assertEquals(started.first(), started.last())
    }

    @Test fun aRollingTurnAwayFromTheEdgeIsProjectedAlongItsSteering() {
        val map = RobotMap(listOf(MapShape(1L, 0, outline, "DL zone 1")), true, "BLE")
        val plan = PointPlanner.tracePlan(map, MapSyncPlanner.trace(SyncKind.ZONE, outline), emptyList())
        val robot = Point(-13.603, -8.947)
        val target = Point(-14.009, -8.685)
        assertNull("turning towards the target", MapNavGuard.motionFailure(plan, robot, 187.8, target, 150, -55))
        assertNotNull("going straight on along 187.8°", MapNavGuard.motionFailure(plan, robot, 187.8, target, 150, 0))
    }
}
