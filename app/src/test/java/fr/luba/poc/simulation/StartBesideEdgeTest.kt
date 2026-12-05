package fr.luba.poc.simulation

import fr.luba.poc.map.*
import fr.luba.poc.obstacles.*
import fr.luba.poc.planning.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.atan2

/**
 * 2026-12-05 23:3x: right after the map sync had recorded a new zone, "Start" was refused with "Link unreachable:
 * Zone 6751996490808270160 → Zone 6751996490808270160". The Yuka mini stood 14 cm inside the zone's narrow west tip,
 * facing along the edge: its centre was closer to the edge than half a chassis, so no full spin fitted there and the
 * straight escape ahead never reached a spot where one did. The escape may now start with a partial turn whose
 * sweep stays clear (here 13.5° right), then go straight to the nearest spot where the robot can spin.
 */
class StartBesideEdgeTest {
    @After fun reset() = Geometry.useRobot(null)

    private val zone = listOf(
        Point(8.8265, 20.7335),
        Point(7.6608, 20.1506),
        Point(7.5693, 20.1299),
        Point(7.4039, 20.1328),
        Point(7.2849, 20.1757),
        Point(5.4590, 21.6308),
        Point(5.4438, 21.6443),
        Point(4.0831, 22.9803),
        Point(3.0162, 23.8572),
        Point(2.1804, 24.5187),
        Point(2.1572, 24.5403),
        Point(2.0635, 24.6428),
        Point(1.8098, 24.8328),
        Point(1.7911, 24.8487),
        Point(1.2717, 25.3497),
        Point(0.3214, 26.0931),
        Point(0.2557, 26.1867),
        Point(0.1796, 26.4187),
        Point(0.2029, 26.5891),
        Point(1.5004, 28.5360),
        Point(1.6097, 28.6159),
        Point(1.7447, 28.6063),
        Point(2.5766, 28.2327),
        Point(2.6044, 28.2174),
        Point(12.9539, 21.3909),
        Point(12.9600, 21.3867),
        Point(14.7860, 20.0822),
        Point(17.3796, 18.4561),
        Point(17.4718, 18.2929),
        Point(17.4759, 18.0559),
        Point(17.3680, 17.8769),
        Point(16.7145, 17.5467),
        Point(16.6853, 17.5347),
        Point(15.3103, 17.0985),
        Point(15.2587, 17.0895),
        Point(14.6105, 17.0633),
        Point(14.5667, 17.0665),
        Point(11.6144, 17.6147),
        Point(11.4890, 17.6955),
        Point(9.6183, 20.3766),
        Point(8.8265, 20.7335))
    private val robot = Point(1.3521, 25.4708)
    private val heading = 133.538

    @Test fun `a robot beside the edge of a narrow tip turns part way then escapes`() {
        Geometry.useRobot("Yuka-MNLKJ5Z6")
        val map = RobotMap(listOf(MapShape(6751996490808270160L, 0, zone, "")), true, "BLE")
        val physical = RoutePlanning.physical(map, emptyList())
        val routes = RoutePlanning.navigation(map, RobotEnvelope.active.halfWidthM + 0.05, emptyList(), emptyList(), recordedBoundary = true)
        assertTrue("chassis inside the zone", physical.footprintSafe(RobotPose(robot, heading)))
        assertFalse("no full spin there", physical.supportsPivot(robot))

        val escape = requireNotNull(RobotRoute.escapePoint(routes, physical, robot, heading)) { "escape expected" }
        assertTrue(routes.safe(escape, escape) && routes.supportsPivot(escape))
        val direction = Math.toDegrees(atan2(escape.y - robot.y, escape.x - robot.x))
        assertNull("the turn towards the escape is clear", physical.motionCollision(RobotPose(robot, heading), RobotPose(robot, direction)))
        assertNull(physical.motionCollision(RobotPose(robot, direction), RobotPose(escape, direction)))

        // First run of the refused route (sweep at 145°).
        val leaving = RobotRoute.departure(routes, physical, robot, heading, Point(6.7170, 21.0783), 145.0 + 180)
        assertTrue(leaving.first().escape)
        assertEquals(robot, leaving.first().a)
    }
}
