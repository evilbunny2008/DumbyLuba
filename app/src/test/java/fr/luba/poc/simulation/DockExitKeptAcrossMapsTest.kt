package fr.luba.poc.simulation

import androidx.test.core.app.ApplicationProvider
import fr.luba.poc.map.MapShape
import fr.luba.poc.map.Point
import fr.luba.poc.map.RobotMap
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 2026-12-02: each sync changed the map key and dropped the learned dock exit line. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DockExitKeptAcrossMapsTest {
    private fun map(zone: List<Point>) = RobotMap(listOf(MapShape(1L, 0, zone, "Lawn")), true, "BLE")

    @Test fun theExitLineSurvivesAMapChange() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val before = map(listOf(Point(0.0, 0.0), Point(5.0, 0.0), Point(5.0, 5.0)))
        val after = map(listOf(Point(0.0, 0.0), Point(6.0, 0.0), Point(6.0, 5.0)))
        BaseStore(context, before).saveExit(DockExitMemory(Point(-1.0, -1.9), 173.5, listOf(150.0)))
        assertEquals(150.0, BaseStore(context, after).readExit()!!.axis, 1e-9)
    }
}
