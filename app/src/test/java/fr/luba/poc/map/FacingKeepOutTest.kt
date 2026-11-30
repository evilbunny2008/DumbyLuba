package fr.luba.poc.map

import fr.luba.poc.obstacles.ObstacleDisc
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2

/** 2026-11-30: rows ended 0.50 m from the clothes line pole and the robot refused to turn there, facing it. */
class FacingKeepOutTest {
    private val zone = listOf(Point(0.0, 0.0), Point(10.0, 0.0), Point(10.0, 6.0), Point(0.0, 6.0))
    private val pole = ObstacleDisc(5.0, 3.0, 0.55)

    /** Row ends facing the pole (within the cone half-angle, margin 2°), with their distance to it. */
    private fun facingEnds(preview: Preview, within: Double): List<Double> =
        (preview.passes.ifEmpty { preview.runs }).filter { it.size >= 2 }.flatMap { row ->
            listOf(row.last() to row[row.size - 2], row.first() to row[1]).mapNotNull { (end, before) ->
                val heading = Math.toDegrees(atan2(end.y - before.y, end.x - before.x))
                val bearing = Math.toDegrees(atan2(pole.y - end.y, pole.x - end.x))
                val off = abs(((bearing - heading) % 360 + 540) % 360 - 180)
                val d = end.distance(Point(pole.x, pole.y))
                d.takeIf { off < CoveragePlanner.FACING_HALF_ANGLE_DEG - 2 && it < within }
            }
        }

    @Test fun rowEndsFacingAnObstacleStopAtTheClearance() {
        val before = Geometry.plan(zone, emptyList(), spacing = 0.4, margin = 0.6, borders = false, obstacles = listOf(pole))
        assertTrue("without the clearance, rows end facing the pole close to it", facingEnds(before, 1.2).isNotEmpty())
        val after = Geometry.plan(zone, emptyList(), spacing = 0.4, margin = 0.6, borders = false, obstacles = listOf(pole),
            facingObstacleClearanceM = 1.2)
        val close = facingEnds(after, 1.2 - 0.05)
        assertTrue("rows ending facing the pole closer than 1.2 m: $close", close.isEmpty())
        // Rows beside the pole are kept: the plan loses a little, not the whole band.
        assertTrue("meters ${after.meters} vs ${before.meters}", after.meters > before.meters * 0.85)
    }

    @Test fun offOrWithoutObstaclesTheSweepIsUnchanged() {
        val plain = Geometry.plan(zone, emptyList(), spacing = 0.4, margin = 0.6, borders = false)
        val withSetting = Geometry.plan(zone, emptyList(), spacing = 0.4, margin = 0.6, borders = false, facingObstacleClearanceM = 1.2)
        assertTrue(abs(plain.meters - withSetting.meters) < 1e-6)
    }
}
