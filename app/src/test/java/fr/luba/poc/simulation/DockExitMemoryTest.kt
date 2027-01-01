package fr.luba.poc.simulation

import fr.luba.poc.map.Point
import org.junit.Assert.*
import org.junit.Test

/** Exit line of the dock learned from the real exits ([DockExitMemory]): 2026-12-01, Yuka mini on a loose dock. */
class DockExitMemoryTest {
    private val dock = Point(-0.9998, -1.431)
    private fun along(from: Point, degrees: Double, m: Double) =
        Point(from.x + m * Math.cos(Math.toRadians(degrees)), from.y + m * Math.sin(Math.toRadians(degrees)))

    @Test fun exitsOfTheDayTeachTheLineAndTheLastOneNoLongerStops() {
        // 173.5° published on the dock each time; travelled 182°, 190°, then 195.5° (stopped at 17:11, axis 172°).
        var memory: DockExitMemory? = null
        for (track in listOf(182.0, 190.0, 195.5)) {
            val measured = requireNotNull(DockExitMemory.track(dock, 173.5, listOf(along(dock, track, 1.15))))
            assertEquals(track, measured, 1e-6)
            memory = memory?.with(dock, 173.5, measured) ?: DockExitMemory(dock, 173.5, listOf(measured))
        }
        val learned = requireNotNull(memory)
        assertEquals(189.2, learned.axis, 0.2)
        assertEquals(learned, DockExitMemory.decode(learned.encode()))
        // Next exit at 195.5° along the learned axis: no deviation, and the robot resting at 173.5° is accepted.
        val exit = DockExit(dock, along(dock, learned.axis, 1.5), restHeading = 173.5)
        exit.step(dock, 173.5)
        var done = false
        for (i in 1..20) if (exit.step(along(dock, 195.5, i * 0.1), 173.5).done) { done = true; break }
        assertTrue(done)
    }

    @Test fun onlyTheLastExitsOfTheSameDockCount() {
        var memory = DockExitMemory(dock, 173.5, listOf(182.0))
        listOf(190.0, 195.0, 186.0).forEach { memory = memory.with(dock, 173.5, it) }
        assertEquals(listOf(190.0, 195.0, 186.0), memory.tracks)
        // Dock moved half a metre or turned: a fresh memory.
        assertEquals(listOf(170.0), memory.with(Point(dock.x + 0.5, dock.y), 173.5, 170.0).tracks)
        assertEquals(listOf(100.0), memory.with(dock, 90.0, 100.0).tracks)
        // Around 0°/360°: circular mean.
        assertEquals(0.0, DockExitMemory(dock, 0.0, listOf(350.0, 10.0)).axis.let { if (it > 180) it - 360 else it }, 1e-6)
    }

    @Test fun shortOrImplausibleExitsTeachNothing() {
        assertNull("stopped after 40 cm", DockExitMemory.track(dock, 173.5, listOf(along(dock, 185.0, 0.4))))
        assertNotNull("stopped after 70 cm", DockExitMemory.track(dock, 173.5, listOf(along(dock, 185.0, 0.7))))
        assertNull("pushed sideways", DockExitMemory.track(dock, 173.5, listOf(along(dock, 240.0, 1.2))))
        assertNull(DockExitMemory.decode("garbage")); assertNull(DockExitMemory.decode(null))
    }

    @Test fun baseAxisFollowsTheLearnedLineOnTheSameDockOnly() {
        // Station observed while charging: entry heading = published + 180°.
        val base = MapBase(dock, "Position et axe observés en recharge", entryHeadingDegrees = 353.5)
        val memory = DockExitMemory(dock, 173.5, listOf(182.0, 190.0, 195.5))
        val learned = BaseStore.learnedAxis(base, memory)
        assertEquals(9.0, requireNotNull(learned.entryHeadingDegrees), 1e-9)   // exit 189°, rounded
        val approach = requireNotNull(BaseDeparture.approach(learned))
        assertEquals(189.0, Math.toDegrees(Math.atan2(approach.y - dock.y, approach.x - dock.x)).let { (it + 360) % 360 }, 1e-6)
        assertSame(base, BaseStore.learnedAxis(base, null))
        val moved = base.copy(point = Point(dock.x + 1.0, dock.y))
        assertSame("another dock", moved, BaseStore.learnedAxis(moved, memory))
        val turned = base.copy(entryHeadingDegrees = 260.0)
        assertSame("dock turned", turned, BaseStore.learnedAxis(turned, memory))
    }

    @Test fun aTurnedDockIsFollowedOnceTwoExitsAgree() {
        // 2026-12-26 to 2027-01-01: exits at 174° then 176° averaged with two at 166.5° from before the dock turned.
        var memory = DockExitMemory(dock, 155.9, listOf(166.5, 166.5))
        memory = memory.with(dock, 155.9, 174.0)
        assertEquals("one exit alone is averaged", 169.0, memory.axis, 0.1)
        memory = memory.with(dock, 155.9, 176.0)
        assertEquals(listOf(174.0, 176.0), memory.tracks)
        assertEquals("across 0°", listOf(359.0, 1.0), DockExitMemory.turned(listOf(350.0, 359.0, 1.0)))
        assertEquals("close to them: kept", 3, DockExitMemory.turned(listOf(172.0, 174.0, 176.0)).size)
    }

    @Test fun theDockIsSaidTurnedOnlyWellAwayFromThePublishedHeading() {
        assertNull(DockExitMemory(dock, 156.0, listOf(166.0)).turnedBy())
        assertEquals(20.0, DockExitMemory(dock, 156.0, listOf(176.0)).turnedBy()!!, 1e-6)
        assertEquals("across 0°", 14.0, DockExitMemory(dock, 353.0, listOf(7.0)).turnedBy()!!, 1e-6)
    }
}
