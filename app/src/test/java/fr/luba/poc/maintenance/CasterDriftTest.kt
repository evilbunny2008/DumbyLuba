package fr.luba.poc.maintenance

import fr.luba.poc.maintenance.CasterDrift.Episode
import fr.luba.poc.maintenance.CasterDrift.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CasterDriftTest {
    /**
     * 2026-12-04 09:34:47.6–52.6 (pilot log): commands written and the heading reported at that time. The robot was
     * steered left (angular +48…+80, then a pivot at +100) while it turned right from 291° to 250°: clogged casters.
     */
    @Test
    fun theMorningAreaBDriftIsAnEpisodeToTheRight() {
        val d = CasterDrift.Detector()
        val samples = listOf(
            47582L to (118 to 20) to 291.2, 48045L to (117 to 48) to 291.2, 48199L to (118 to 33) to 291.2, 48537L to (118 to 27) to 291.2,
            48673L to (118 to 23) to 280.4, 48830L to (116 to 80) to 280.4, 49161L to (100 to 80) to 280.4, 49520L to (100 to 80) to 280.4,
            49760L to (94 to 80) to 272.3, 50097L to (101 to 80) to 272.3, 50520L to (103 to 80) to 272.3, 50713L to (80 to 80) to 265.3,
            51142L to (80 to 80) to 265.3, 51754L to (80 to 80) to 256.7, 51960L to (0 to 100) to 256.7, 52387L to (0 to 100) to 256.7,
            52619L to (0 to 100) to 256.7)
        val episodes = samples.mapNotNull { (cmd, heading) -> d.update(cmd.first, cmd.second.first, cmd.second.second, heading) }
        assertEquals(1, episodes.size)
        assertEquals(Side.RIGHT, episodes[0].side)
        assertEquals(80, episodes[0].angular)
    }

    /** 2026-12-28: a U-turn loop turning 200° left was reported as a 160° turn to the right. */
    @Test
    fun aLoopPastHalfATurnFollowsItsSteering() {
        val d = CasterDrift.Detector()
        var heading = 300.0
        for (t in 0L..10_000L step 200) {
            assertNull(d.update(t, 80, 90, heading % 360))
            heading += 4.0
        }
    }

    @Test
    fun aRobotFollowingItsSteeringIsFine() {
        val d = CasterDrift.Detector()
        var heading = 90.0
        for (t in 0L..6000L step 200) {
            assertNull(d.update(t, 100, 60, heading))
            heading += 2.0
        }
    }

    @Test
    fun aLaggingTurnIsNotADrift() {
        // Pivot left that starts late: heading still for 2 s, then turning the right way.
        val d = CasterDrift.Detector()
        for (t in 0L..2400L step 200) assertNull(d.update(t, 0, 100, 180.0 + if (t > 2000) (t - 2000) / 100.0 else 0.0))
    }

    @Test
    fun weakOrChangingCommandsDoNotCount() {
        val d = CasterDrift.Detector()
        var heading = 0.0
        for (t in 0L..6000L step 200) {
            assertNull(d.update(t, 100, if ((t / 600) % 2 == 0L) 40 else -40, heading))
            heading -= 3.0
        }
        for (t in 7000L..12000L step 200) { assertNull(d.update(t, 100, 20, heading)); heading -= 3.0 }
    }

    private fun ep(day: Int, side: Side) = Episode(day * 24L * 3600 * 1000, side, 20.0, 3000, 80)

    @Test
    fun threeDriftsTheSameWayAreDue() {
        val now = 10L * 24 * 3600 * 1000
        assertNull(CasterDrift.due(listOf(ep(5, Side.RIGHT), ep(7, Side.RIGHT)), now, null))
        assertEquals(Side.RIGHT, CasterDrift.due(listOf(ep(5, Side.RIGHT), ep(7, Side.RIGHT), ep(9, Side.RIGHT)), now, null))
    }

    @Test
    fun driftsBothWaysAreASlopeNotTheCasters() {
        val now = 10L * 24 * 3600 * 1000
        assertNull(CasterDrift.due(listOf(ep(5, Side.RIGHT), ep(6, Side.LEFT), ep(7, Side.RIGHT), ep(8, Side.LEFT), ep(9, Side.RIGHT)), now, null))
    }

    @Test
    fun oldDriftsAndARecentWarningAreIgnored() {
        val now = 30L * 24 * 3600 * 1000
        val list = listOf(ep(1, Side.LEFT), ep(2, Side.LEFT), ep(29, Side.LEFT))
        assertNull(CasterDrift.due(list, now, null))
        val fresh = listOf(ep(27, Side.LEFT), ep(28, Side.LEFT), ep(29, Side.LEFT))
        assertNull(CasterDrift.due(fresh, now, now - 24L * 3600 * 1000))
        assertNotNull(CasterDrift.due(fresh, now, now - 8L * 24 * 3600 * 1000))
    }

    @Test
    fun episodesSurviveTheStore() {
        val list = listOf(ep(1, Side.LEFT), Episode(123456789L, Side.RIGHT, 25.9, 2600, -80))
        assertEquals(list, CasterDriftStore.decode(CasterDriftStore.encode(list)))
        assertEquals(emptyList<Episode>(), CasterDriftStore.decode("garbage;1,UP,2,3,4"))
    }
}
