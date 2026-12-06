package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import fr.luba.poc.map.ShapeKind
import fr.luba.poc.map.kind
import fr.luba.poc.obstacles.RobotEnvelope
import fr.luba.poc.planning.RoutePlanning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * 2026-12-06 at 22:25: the robot stopped with its chassis sticking out of the zone (recovery back-off cut short by a
 * gateway Wi-Fi drop); every resume was refused ("Link unreachable … No safe local link") until the user drove it back
 * in. A start away from the base now backs off into the safe surface first ([DriftRecovery.startBackOff]).
 */
class StartBackOffTest {
    private val reference = ReferenceRoutes.referenceMap()
    private val map = reference.first
    private val physical = RoutePlanning.physical(map, emptyList())
    private val routes = RoutePlanning.navigation(map, RobotEnvelope.LUBA2.halfWidthM + 0.05,
        map.shapes.filter { it.kind == ShapeKind.NO_GO }.map { it.points }, emptyList(), base = reference.second, recordedBoundary = true)

    private fun ahead(from: Point, heading: Double, d: Double) =
        Point(from.x + d * cos(Math.toRadians(heading)), from.y + d * sin(Math.toRadians(heading)))

    @Test
    fun aChassisInsideNeedsNoBackOff() {
        val inside = Point(-33.0872, -6.742)
        val heading = 156.0
        assertTrue(DriftRecovery.bodyInside(physical, inside, heading))
        assertNull(DriftRecovery.startBackOff(physical, inside, heading, listOf(inside)))
    }

    @Test
    fun aChassisDrivenOutOverTheBorderBacksOffAlongItsTrail() {
        // Driven straight towards the Fosse border until the chassis sticks out.
        val start = Point(-33.0872, -6.742)
        val heading = 156.0
        var d = 0.0
        while (DriftRecovery.bodyInside(physical, ahead(start, heading, d), heading)) d += 0.05
        val out = ahead(start, heading, d + 0.1)
        val trail = (0..((d + 0.1) / 0.05).toInt()).map { ahead(start, heading, it * 0.05) }
        val target = DriftRecovery.startBackOff(physical, out, heading, trail)
        assertNotNull("a back-off brings the chassis back in", target); target ?: return
        assertTrue("chassis back inside", DriftRecovery.bodyInside(physical, target, heading))
        // Straight behind the robot, at most the longest back-off.
        assertTrue(target.distance(out) <= DriftRecovery.MAX_BACK_OFF_M + 1e-9)
        assertEquals(heading - 180.0, Math.toDegrees(atan2(target.y - out.y, target.x - out.x)), 1.0)
    }

    @Test
    fun noRoomToTurnNoseToTheEdgeBacksOffStraight() {
        // 2026-12-06 23:24:42: coasted on towards the edge, chassis still inside but no room to pivot.
        val start = Point(-33.0872, -6.742)
        val heading = 156.0
        var d = 0.0
        while (routes.supportsPivot(ahead(start, heading, d))) d += 0.05
        val stuck = ahead(start, heading, d + 0.05)
        assertTrue("chassis still inside", DriftRecovery.bodyInside(physical, stuck, heading))
        val escape = DriftRecovery.reverseEscape(routes, physical, stuck, heading)
        assertNotNull("a straight back-off gives room to turn", escape); escape ?: return
        assertTrue(routes.supportsPivot(escape))
        assertEquals(heading - 180.0, Math.toDegrees(atan2(escape.y - stuck.y, escape.x - stuck.x)), 1.0)
        assertTrue(escape.distance(stuck) <= DriftRecovery.REVERSE_ESCAPE_M.last() + 1e-9)
    }
}
