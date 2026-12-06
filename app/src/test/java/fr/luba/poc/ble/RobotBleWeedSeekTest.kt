package fr.luba.poc.ble

import fr.luba.poc.map.CoverageMode
import fr.luba.poc.map.Geometry
import fr.luba.poc.map.Point
import fr.luba.poc.map.TurnStyle
import fr.luba.poc.planning.BoundaryMeaning
import fr.luba.poc.planning.DockClearance
import fr.luba.poc.planning.PlanningConfig
import fr.luba.poc.planning.PlanningNavigation
import fr.luba.poc.planning.PlanningRequest
import fr.luba.poc.planning.RoutePlanning
import fr.luba.poc.simulation.MowingSimulation
import fr.luba.poc.simulation.RoutePhase
import fr.luba.poc.simulation.SimConfig
import fr.luba.poc.simulation.WeedSeek
import fr.luba.poc.vision.WeedScan
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * "Seek weeds" end to end (2026-12-06): scout with wide sweep passes, weeds reported by the gateway's camera, visit round
 * straight from where the scout ended (no return in between), then home once every weed was driven over.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RobotBleWeedSeekTest {
    private val bench = RobotBench(Point(5.0, 4.0), 0.0)
    @After fun tearDown() = bench.close()

    /** The scout as the mowing page plans it for [CoverageMode.SEEK]. */
    private fun seekEngine(): MowingSimulation {
        val map = bench.state.robotMap
        val base = bench.base
        val routes = RoutePlanning.mission(map, emptyList(), emptyList(), base, recordedBoundary = true)
        val planning = PlanningConfig(spacingM = WeedSeek.SCOUT_SPACING_M, marginM = 0.6, cutWidthM = Geometry.CUT_WIDTH_M, minimumCoverage = 0.0,
            borders = true, borderPasses = WeedSeek.SCOUT_LOOPS, noGoPasses = 0, bordersFirst = true, nearbyNoGo = false,
            boundary = BoundaryMeaning.RECORDED_TRACE, turnStyle = TurnStyle.SWEEP)
        val plan = RoutePlanning.coverage(PlanningRequest(map, listOf(RobotBench.ZONE.id), base.point, config = planning,
            obstacles = DockClearance.planning(emptyList(), base), navigation = PlanningNavigation(emptyList(), base)), CoverageMode.LINES)
        val preview = plan.preview.copy(rollingLinks = true, plannerLabel = WeedSeek.SCOUT_LABEL)
        return MowingSimulation(routes, base.point, preview, map, SimConfig(instantCharging = true,
            baseEntryHeadingDegrees = base.entryHeadingDegrees, baseApproachMeters = base.approachDistanceM))
    }

    @Test fun `seek weeds scouts, visits the weeds it did not drive over, then goes home`() {
        bench.sim.placeDocked(RobotBench.BASE, RobotBench.DOCKED_HEADING)
        bench.sim.battery = 95.0
        bench.installMap()
        bench.connect()
        val engine = seekEngine()
        assertTrue(bench.dump(), bench.ble.startRobotRoute(engine, cutting = true, heightMm = 60))
        bench.until(5 * 60_000, "scouting") { bench.sim.bladesOn && bench.state.robotRoute.phase == RoutePhase.FOLLOWING }
        // Four weeds spread over the zone, each seen on two frames (as the gateway batches them).
        val seen = listOf(Point(2.2, 1.4), Point(6.3, 1.9), Point(3.6, 4.4), Point(6.6, 4.7))
            .map { WeedScan.Weed(it, 0.05, 0.08, 1.0, 45.0) }
        repeat(2) { bench.ble.routes.weedsSeen(WeedScan.encode(seen)) }
        val weeds = requireNotNull(bench.ble.routes.weeds)
        assertEquals(4, weeds.all.size)
        // The recent events scroll: the seek ones are kept as they come.
        val seek = LinkedHashSet<String>()
        bench.until(90 * 60_000, "seek finished at the base") {
            bench.state.events.filter { "Chasse aux mauvaises herbes" in it || "Tour de chasse" in it }.forEach { seek += it.substringAfter(' ') }
            !bench.state.robotRoute.running && bench.state.robotRoute.phase == RoutePhase.COMPLETE && bench.sim.charging
        }
        assertTrue("$seek", seek.any { it.startsWith("Chasse aux mauvaises herbes : visite de") })
        assertTrue("home only once nothing is left: $seek", seek.any { it.startsWith("Chasse aux mauvaises herbes terminée · retour à la base") })
        assertTrue("weeds left: ${weeds.pending()}", weeds.pending().isEmpty())
        assertTrue(weeds.all.all { it.cut })
    }
}
