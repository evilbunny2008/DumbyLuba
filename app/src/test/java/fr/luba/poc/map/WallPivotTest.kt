package fr.luba.poc.map

import fr.luba.poc.obstacles.RobotEnvelope
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-10, user: the robot turned at a pass end next to retaining blocks along one side of an area; its corners swung
 * over the recorded outline into the blocks and the right wheel stalled (-395). Along a WALL portion no manoeuvre may
 * swing the chassis over it: pass ends keep a whole pivot radius from it, the border lap along it is unchanged.
 */
class WallPivotTest {
    @After fun reset() = Geometry.useRobot(null)

    private val yuka = RobotEnvelope.YUKA_MINI
    private val square = listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 5.0), Point(0.0, 5.0))
    /** The south side, y = 0, is a wall. */
    private val wall = listOf(Point(0.0, 0.0), Point(6.0, 0.0))

    private fun plan(walls: List<List<Point>>) = CoveragePlanner.plan(square, emptyList(), 0.12, 0.6, CoverageMode.LINES, true, 1, 0,
        robot = yuka, recordedBoundary = true, turnStyle = TurnStyle.FAST, cutWidthM = 0.19, speedMps = 0.6, sweepOptions = SweepOptions(listOf(90)),
        wallLines = walls)

    private fun toWall(p: Point) = Geometry.distance(p, wall[0], wall[1])

    @Test fun passEndsKeepAWholePivotRadiusFromTheWallTheLapStaysAlongIt() {
        Geometry.useRobot("Yuka-MN")
        val free = plan(emptyList())
        val walled = plan(listOf(wall))
        // Passes across the wall (90°): their southern ends pivot next to it.
        val freeEnds = free.passes.flatMap { listOf(it.first(), it.last()) }.minOf(::toWall)
        val walledEnds = walled.passes.flatMap { listOf(it.first(), it.last()) }.minOf(::toWall)
        assertTrue("without the wall the pivots come within the turning radius: $freeEnds", freeEnds < yuka.turnClearanceM)
        assertTrue("with the wall a whole pivot radius plus the band: $walledEnds",
            walledEnds >= yuka.turnClearanceM + CoveragePlanner.WALL_BAND_M - 1e-3)
        // The border lap still runs along the wall, as close as before.
        val freeLap = free.borders.flatten().minOf(::toWall)
        val walledLap = walled.borders.flatten().minOf(::toWall)
        assertTrue("lap along the wall: $walledLap vs $freeLap", walledLap <= freeLap + 0.02)
    }
}
