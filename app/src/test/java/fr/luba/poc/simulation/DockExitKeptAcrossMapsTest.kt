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

    @Test fun theLineKeptWithTheBasesIsStillReadAndTheNewOneWins() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val map = map(listOf(Point(0.0, 0.0), Point(5.0, 0.0), Point(5.0, 5.0)))
        val old = DockExitMemory(Point(-1.0, -1.9), 156.0, listOf(166.0))
        context.getSharedPreferences("dock_exit", 0).edit().clear().commit()
        context.getSharedPreferences("map-bases", 0).edit().putString("dock-exit", old.encode()).commit()
        assertEquals(166.0, BaseStore(context, map).readExit()!!.axis, 1e-9)
        BaseStore(context, map).saveExit(old.with(old.point, 156.0, 176.0))
        assertEquals(171.0, BaseStore(context, map).readExit()!!.axis, 1e-6)
    }

    @Test fun theTurnedDockIsAskedOncePerDirection() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = BaseStore(context, map(listOf(Point(0.0, 0.0), Point(5.0, 0.0), Point(5.0, 5.0))))
        val at = Point(-1.0, -1.9); val base = MapBase(at, "Observée en recharge")
        store.saveExit(DockExitMemory(at, 156.0, listOf(176.0)))
        val asked = store.turnedExit(base)!!
        assertEquals("another dock", null, store.turnedExit(MapBase(Point(3.0, 3.0), "Observée en recharge")))
        store.turnedSeen(asked)
        assertEquals(null, store.turnedExit(base))
        store.saveExit(DockExitMemory(at, 156.0, listOf(178.0)))
        assertEquals("hardly further", null, store.turnedExit(base))
        store.saveExit(DockExitMemory(at, 156.0, listOf(184.0)))
        assertEquals(184.0, store.turnedExit(base)!!.axis, 1e-6)
    }
}
