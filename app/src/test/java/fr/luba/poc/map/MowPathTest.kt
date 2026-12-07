package fr.luba.poc.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exact mowing paths: recorded by driving, kept as driven, saved, carried beside the map without becoming a shape. */
class MowPathTest {
    private fun rect(x: Double, y: Double, w: Double, h: Double) = listOf(Point(x, y), Point(x + w, y), Point(x + w, y + h), Point(x, y + h))
    private val raw = RobotMap(listOf(MapShape(10L, 0, rect(0.0, 0.0, 10.0, 8.0), "Lawn")), true, "BLE")

    /** Straight in, sharp turn, along a channel, out: points every 2 cm like the published positions. */
    private val driven: List<Point> = run {
        val corners = listOf(Point(1.0, 1.0), Point(3.0, 1.0), Point(3.0, 4.0), Point(4.5, 4.0))
        corners.zipWithNext().flatMap { (a, b) ->
            val n = (a.distance(b) / 0.02).toInt()
            (0 until n).map { i -> Point(a.x + (b.x - a.x) * i / n, a.y + (b.y - a.y) * i / n) }
        } + corners.last()
    }

    private fun drive(points: List<Point>) =
        points.foldIndexed(DrivenTrace(DrivenKind.MOW_PATH, 0L)) { i, t, p -> DrivenRecording.add(t, p.x, p.y, true, i * 100L) }

    @Test fun `a driven path keeps its corners, start and end`() {
        val trace = drive(driven)
        assertTrue("finer spacing than a passage", trace.points.zipWithNext().all { (a, b) -> a.distance(b) >= DrivenRecording.PATH_STEP_M - 1e-9 })
        assertTrue(trace.finishable)
        val outcome = DrivenRecording.finish(trace, raw) as DrivenOutcome.MowPath
        assertTrue(outcome.points.first().distance(Point(1.0, 1.0)) < 1e-6)
        assertTrue(outcome.points.last().distance(Point(4.5, 4.0)) < 0.06)
        assertTrue("corner kept", outcome.points.any { it.distance(Point(3.0, 1.0)) < 0.06 })
        assertTrue("corner kept", outcome.points.any { it.distance(Point(3.0, 4.0)) < 0.06 })
        assertEquals(6.5, outcome.lengthM, 0.1)
    }

    @Test fun `saved, reloaded and carried by the corrected map without becoming a shape`() {
        val outcome = DrivenRecording.finish(drive(driven), raw)
        val c = DrivenRecording.correction(outcome, false, "", emptyList(), raw, raw, 1L) as AddedMowPath
        assertEquals(DrivenRecording.defaultPathName(emptyList()), c.name)
        val back = MapCorrectionJson.decode(MapCorrectionJson.encode(listOf(c))).single() as AddedMowPath
        assertEquals(c.points, back.points)
        assertEquals(c.name, back.name)
        val corrected = MapCorrections.apply(raw, listOf(back))
        assertEquals(CorrectionStatus.APPLIED, corrected.status[c.id])
        assertEquals(listOf(back), corrected.map.mowPaths)
        assertEquals(raw.shapes, corrected.map.shapes)
        val off = MapCorrections.apply(raw, listOf(back.withEnabled(false)))
        assertTrue(off.map.mowPaths.isEmpty())
    }
}
