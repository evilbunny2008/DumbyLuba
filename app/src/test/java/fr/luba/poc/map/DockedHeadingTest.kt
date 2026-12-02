package fr.luba.poc.map

import fr.luba.poc.simulation.MapBase
import org.junit.Assert.assertEquals
import org.junit.Test

/** 2026-12-02: Yuka mini on its dock publishing 173.5° while its exits leave along the learned 140°. */
class DockedHeadingTest {
    private val base = MapBase(Point(-1.0852, -1.8876), "Position et axe observés en recharge", entryHeadingDegrees = 320.0)

    @Test fun onTheDockTheRobotIsDrawnAlongTheExitLine() =
        assertEquals(140.0, DockedHeading.shown(173.5, Point(-1.07, -1.90), chargeState = 1, base = base)!!, 1e-9)

    @Test fun offTheDockOrNotChargingTheReportedHeadingIsKept() {
        assertEquals(173.5, DockedHeading.shown(173.5, Point(-1.07, -1.90), chargeState = 0, base = base)!!, 1e-9)
        assertEquals(173.5, DockedHeading.shown(173.5, Point(-1.07, -1.90), chargeState = null, base = base)!!, 1e-9)
        assertEquals(150.0, DockedHeading.shown(150.0, Point(-1.9, -1.2), chargeState = 1, base = base)!!, 1e-9)
        assertEquals(173.5, DockedHeading.shown(173.5, Point(-1.07, -1.90), chargeState = 1, base = base.copy(entryHeadingDegrees = null))!!, 1e-9)
    }
}
