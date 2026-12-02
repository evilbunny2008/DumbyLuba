package fr.luba.poc.autonomy

import fr.luba.poc.map.Point
import fr.luba.poc.map.TrajectoryEnvelope
import fr.luba.poc.simulation.DockExit
import fr.luba.poc.simulation.RouteRecharge
import fr.luba.poc.simulation.SimEdge
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Leaving the station run by the gateway (test of 2026-10-13: error around 20 cm, exit driven over the Wi-Fi). */
class DockExitLegTest {
    private val base = Point(2.0, 1.0)
    private val approach = Point(2.0, 2.2)   // 90° axis
    private val path = listOf(SimEdge(base, approach, false))

    private fun spec(dockExit: Boolean = true) = LegSpec(legId = 3, routeId = 1, from = 0, cutting = false, shown = false, watchBattery = false,
        departure = true, lastArrivalM = null, heightMm = 60, speedPercent = 40, returnPercent = 20, baseApproach = approach,
        guardId = -1, physicalGuardId = -1, calibration = null, obstacles = emptyList(), sampling = false, dockExit = dockExit)

    private fun docked(heading: Double = 90.0) = SimulatedRobotEnv(base, heading, noiseM = 0.005).also { it.dock = base }

    private fun run(env: SimulatedRobotEnv, guard: EnvelopeGuard? = null) = runBlocking { LegRunner(env, spec(), path, guard, null).run() }

    /** Free surface: rectangle [x0, x1] × [y0, y1], minus the optional rectangle [hole]. */
    private fun guard(x0: Double, y0: Double, x1: Double, y1: Double, hole: DoubleArray? = null): EnvelopeGuard {
        val f = org.locationtech.jts.geom.GeometryFactory()
        fun box(a: Double, b: Double, c: Double, d: Double) = f.toGeometry(org.locationtech.jts.geom.Envelope(a, c, b, d))
        val area = hole?.let { box(x0, y0, x1, y1).difference(box(it[0], it[1], it[2], it[3])) } ?: box(x0, y0, x1, y1)
        return EnvelopeGuard(TrajectoryEnvelope(area))
    }

    @Test fun chassisOverlappingTheFreeSurfaceOnTheBaseStillLeavesStraight() {
        // Rear of the chassis on the station beyond the free surface (learnt obstacle or no-go zone behind the base, RTK
        // offset): every exit stopped at once with "Sortie de station hors enveloppe sûre" (2026-10-21).
        val surface = guard(0.0, 0.85, 4.0, 5.0)
        val env = docked()
        val result = run(env, surface)
        assertEquals(result.text, LegOutcome.DONE, result.outcome)
        assertTrue("arrived in front of the base: ${env.position}", env.position.distance(approach) < 0.15)
        assertTrue(env.events.toString(), "route_dock_exit_overlap" in env.events)
    }

    @Test fun forbiddenGroundAheadOfTheStationStillStopsTheExit() {
        // Same overlap on the base, but a no-go box across the corridor: leaving straight ahead would enter it.
        val env = docked()
        val result = run(env, guard(0.0, 0.85, 4.0, 5.0, hole = doubleArrayOf(1.7, 1.75, 2.3, 1.95)))
        assertEquals(LegOutcome.FAILED, result.outcome)
        assertTrue(result.text, result.text!!.contains("hors enveloppe sûre"))
        assertTrue("stopped before the box: ${env.position}", env.position.y < 1.75)
    }

    @Test fun chassisFreeOnTheBaseKeepsTheStepCheck() {
        // Chassis inside the surface at the start, edge 30 cm ahead: refused at the step, no straight-exit allowance.
        val env = docked()
        val result = run(env, guard(0.0, 0.0, 4.0, 1.75))
        assertEquals(LegOutcome.FAILED, result.outcome)
        assertTrue(result.text, result.text!!.contains("pas suivant"))
        assertTrue(env.events.toString(), "route_dock_exit_overlap" !in env.events)
    }

    @Test fun dockExitFlagSurvivesTheWire() {
        assertTrue(LegSpec.decode(spec().encode()).dockExit)
        assertTrue(!LegSpec.decode(spec(dockExit = false).encode()).dockExit)
    }

    @Test fun leavesTheStationStraightAndConfirmsTheChargeContactIsLost() {
        val env = docked()
        val result = run(env)
        assertEquals(result.text, LegOutcome.DONE, result.outcome)
        assertTrue("arrived in front of the base: ${env.position}", env.position.distance(approach) < 0.15)
        assertEquals("ROUTE_DOCK_EXIT_STOP", env.sent.last())
        // No pivot: only slow forward moves, reports renewed from the start.
        assertTrue(env.sent.first().startsWith("ROUTE_SYNC") || env.sent.first().startsWith("ROUTE_REPORTS_KEEP"))
        assertTrue(env.maxLinearSeen <= RouteRecharge.EXIT_LINEAR)
    }

    @Test fun publishedHeadingRecalibratedWhileRollingNoLongerStopsTheExit() {
        val env = docked()
        // Published heading realigned by 80° after ~20 cm (LUBA 2, ROBOT_ROUTE_BLE.md): the real trajectory stays straight.
        env.onTick = { if (it.position.distance(base) > 0.18) it.headingBias = 80.0 }
        val result = run(env)
        assertEquals(result.text, LegOutcome.DONE, result.outcome)
        assertTrue("arrived despite the wrong published heading: ${env.position}", env.position.distance(approach) < 0.15)
    }

    @Test fun misalignedRobotOnTheBaseIsRefusedBeforeMoving() {
        val env = docked(heading = 110.0)
        val result = run(env)
        assertEquals(LegOutcome.FAILED, result.outcome)
        assertTrue(result.text, result.text.contains("non aligné"))   // French wire reason from DockExit
        assertTrue("no forward move", env.position.distance(base) < 0.03)
    }

    @Test fun lateralDriftOutOfTheCorridorStops() {
        val env = docked(heading = 75.0 + 0.0)   // 15°: refused at the start
        assertEquals(LegOutcome.FAILED, run(env).outcome)
        val exit = DockExit(base, approach)
        exit.step(base, 90.0)
        // Rolling off the dock (first metre): 15 cm tolerated, a gross deviation still stops.
        exit.step(Point(2.15, 1.3), 90.0)
        assertThrows(IllegalStateException::class.java) { exit.step(Point(2.55, 1.6), 90.0) }
        // Clear of the dock: the normal corridor, around the line actually taken.
        val clear = DockExit(base, Point(2.0, 3.0)); clear.step(base, 90.0)
        clear.step(Point(2.0, 2.05), 90.0)
        assertThrows(IllegalStateException::class.java) { clear.step(Point(2.16, 2.2), 90.0) }
    }

    /** 2026-12-01 12:34: 173.5° published on the dock, 182° travelled in a straight line, stopped 16 cm off after 1 m. */
    @Test fun straightExitOffTheDockedHeadingFollowsTheLineTaken() {
        val docked = Point(-1.041, -1.398)
        val axis = Math.toRadians(173.5)
        val exit = DockExit(docked, Point(docked.x + 1.5 * Math.cos(axis), docked.y + 1.5 * Math.sin(axis)))
        exit.step(docked, 173.5)
        val track = Math.toRadians(182.0)
        var done = false
        for (i in 1..16) {
            val d = i * 0.1
            val step = exit.step(Point(docked.x + d * Math.cos(track), docked.y + d * Math.sin(track)), 182.0)
            if (step.done) { done = true; break }
        }
        assertTrue(done)
        // A line more than 25° off the axis is still refused (28° here).
        val skewed = DockExit(base, approach); skewed.step(base, 90.0)
        assertThrows(IllegalStateException::class.java) { skewed.step(Point(2.0 + 0.55, 1.0 + 1.02), 90.0) }
    }

    /** 2026-12-01 12:23, loose dock: 20 cm sideways over the first 28 cm, robot still facing the axis. */
    @Test fun looseDockSwingWhileRollingOffIsTolerated() {
        val exit = DockExit(base, approach)
        exit.step(base, 90.0)
        exit.step(Point(1.95, 1.09), 92.0)
        assertEquals(RouteRecharge.EXIT_LINEAR, exit.step(Point(1.80, 1.17), 95.0).linear)
    }

    /** Axis learned from the real exits (110°) while the robot publishes 90° on its dock: accepted at rest, sent to the gateway. */
    @Test fun learnedAxisChecksTheRestingRobotAgainstItsPublishedHeading() {
        val axis = Math.toRadians(110.0)
        val learned = Point(base.x + 1.2 * Math.cos(axis), base.y + 1.2 * Math.sin(axis))
        assertThrows(IllegalStateException::class.java) { DockExit(base, learned).step(base, 90.0) }
        val exit = DockExit(base, learned, restHeading = 90.0)
        assertEquals(RouteRecharge.EXIT_LINEAR, exit.step(base, 90.0).linear)
        assertThrows(IllegalStateException::class.java) { DockExit(base, learned, restHeading = 90.0).step(base, 75.0) }
        val sent = spec().copy(dockRestHeading = 173.5)
        assertEquals(173.5, requireNotNull(LegSpec.decode(sent.encode()).dockRestHeading), 1e-9)
        assertNull(LegSpec.decode(spec().encode()).dockRestHeading)
    }

    /**
     * 2026-12-02 12:08 (Yuka mini): 173.5° published on the dock, then 151° as the exit started, position unchanged (stored
     * dock pose giving way to the live estimate): the exit was refused. Checked at rest only once; a crooked start refused.
     */
    @Test fun aHeadingJumpOnTheDockBeforeMovingDoesNotRefuseTheExit() {
        val exit = DockExit(base, approach)
        assertEquals(RouteRecharge.EXIT_LINEAR, exit.step(base, 90.0).linear)
        val jumped = exit.step(base, 67.0)
        assertEquals(RouteRecharge.EXIT_LINEAR, jumped.linear)
        assertEquals("envelope checked along the axis", 90.0, jumped.heading, 1e-6)
        assertNotNull(exit.headingJump)
        assertThrows("crooked at rest from the start", IllegalStateException::class.java) { DockExit(base, approach).step(base, 67.0) }
    }

    @Test fun trackDirectionIsCheckedOnceTheRobotHasRolled() {
        val exit = DockExit(base, approach)
        assertEquals(RouteRecharge.EXIT_LINEAR, exit.step(base, 92.0).linear)
        // Wrong published heading while rolling: ignored, the travelled (straight) direction prevails.
        val rolling = exit.step(Point(2.0, 1.15), 170.0)
        assertEquals(90.0, rolling.heading, 1e-6)
        assertNotNull(exit.headingJump)
        assertEquals(90.0, exit.step(Point(2.01, 1.4), 170.0).heading, 3.0)
        // Robot turning off the line once clear of the dock (30°): stop.
        val skewed = DockExit(base, Point(2.0, 3.0)); skewed.step(base, 90.0)
        skewed.step(Point(2.09, 1.26), 90.0)   // rolling off: direction not checked yet
        skewed.step(Point(2.0, 2.05), 90.0)
        assertThrows(IllegalStateException::class.java) { skewed.step(Point(2.15, 2.31), 90.0) }
        assertTrue(DockExit(base, approach).step(Point(2.0, 2.18), 90.0).done)
        assertNull(DockExit(base, approach).headingJump)
    }
}
