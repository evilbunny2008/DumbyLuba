package fr.luba.poc.ble

import fr.luba.poc.gateway.MissionControl
import fr.luba.poc.map.Point
import fr.luba.poc.simulation.RobotRouteUi
import fr.luba.poc.simulation.RoutePhase
import fr.luba.poc.vision.CameraCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MissionMirrorTest {
    private fun trail(n: Int) = (0 until n).map { Point(it * 0.1, 1.0) }

    @Test fun theWatchingPilotShowsTheGatewaysMowing() {
        val publisher = MissionMirror.Publisher()
        val running = RobotRouteUi(phase = RoutePhase.FOLLOWING, running = true, started = true, status = "BLE tracking · 3/40",
            index = 3, count = 40, cutProgress = 0.25, trail = trail(10))
        var shown = RobotRouteUi()
        val first = requireNotNull(publisher.next(running, null, now = 0))
        shown = MissionMirror.apply(shown, first).first
        assertEquals(RoutePhase.FOLLOWING, shown.phase); assertTrue(shown.running)
        assertEquals(0.25, requireNotNull(shown.cutProgress), 1e-9); assertEquals(10, shown.trail.size)

        assertNull("nothing new", publisher.next(running, null, now = 1000))
        val more = running.copy(trail = trail(14), index = 4)
        shown = MissionMirror.apply(shown, requireNotNull(publisher.next(more, null, now = 2000))).first
        assertEquals("new points appended", 14, shown.trail.size); assertEquals(4, shown.index)
        assertNotNull("kept alive", publisher.next(more, null, now = 8000))

        val q = CameraCheck.Question(77, "hose", 80, 5, null)
        val (_, asked) = MissionMirror.apply(shown, requireNotNull(publisher.next(more, q, now = 9000)))
        assertEquals(77L, requireNotNull(asked).id)
    }

    @Test fun aLongTrailComesInPiecesAndWholeAgainForALatePilot() {
        val publisher = MissionMirror.Publisher()
        val route = RobotRouteUi(running = true, trail = trail(1200))
        val late = MissionMirror.apply(RobotRouteUi(), requireNotNull(publisher.next(route, null, now = 0))).first
        assertEquals("whole trail, thinned", MissionMirror.MAX_POINTS, late.trail.size)
        assertNull(publisher.next(route, null, now = 1000))
        val grown = route.copy(trail = trail(1300))
        val increment = requireNotNull(publisher.next(grown, null, now = 2000))
        assertTrue(increment.length < 16_000)
        assertEquals(MissionMirror.MAX_POINTS + 100, MissionMirror.apply(late, increment).first.trail.size)
        val resync = MissionMirror.apply(late, requireNotNull(publisher.next(grown, null, now = 31_000))).first
        assertEquals(MissionMirror.MAX_POINTS, resync.trail.size)
    }

    /** 2027-01-01: a pilot restarted during a mowing never got the planned route. */
    @Test fun aPilotWithAnotherPlannedRouteGetsTheGatewaysOne() {
        val gateway = RobotRouteUi(running = true, planned = (0 until 3000).map { Point(it * 0.1234, -it * 0.0567) }, outside = listOf(trail(5), trail(7)))
        val publisher = MissionMirror.Publisher()
        val state = requireNotNull(publisher.next(gateway, null, now = 0))
        val restarted = MissionMirror.apply(RobotRouteUi(), state).first
        assertTrue("no route yet", MissionMirror.planDiffers(state, MissionMirror.planId(restarted)))

        val pieces = MissionChunks.split(1, MissionMirror.encodePlan(gateway))
        assertTrue(pieces.all { it.length < 16_000 })
        val assembler = MissionChunks.Assembler()
        val shown = MissionMirror.applyPlan(restarted, requireNotNull(pieces.map(assembler::add).last()))
        assertEquals(3000, shown.planned.size); assertEquals(listOf(5, 7), shown.outside.map { it.size })
        assertFalse("asked once only", MissionMirror.planDiffers(state, MissionMirror.planId(shown)))

        val bypass = gateway.copy(planned = gateway.planned.drop(10))
        assertTrue("route changed by the gateway", MissionMirror.planDiffers(requireNotNull(publisher.next(bypass, null, now = 1000)), MissionMirror.planId(shown)))
        assertFalse("older gateway", MissionMirror.planDiffers("{}", 0))
        assertTrue(MissionControl.known(MissionControl.PLAN))
    }
}
