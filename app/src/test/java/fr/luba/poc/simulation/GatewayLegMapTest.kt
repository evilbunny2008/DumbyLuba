package fr.luba.poc.simulation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 2026-12-15: what the gateway mowed without the pilot is credited from this map, not mowed again. */
class GatewayLegMapTest {
    // Leg: 2 link edges, prepared edges 10..14, 1 link, prepared edges 30..31.
    private val origins = listOf(null, null, 10, 11, 12, 13, 14, null, 30, 31)
    private val map = GatewayLegMap.of(7, origins.size) { origins[it] }

    @Test fun runsOfConsecutiveEdges() {
        assertEquals(listOf(GatewayLegMap.Run(2, 10, 5), GatewayLegMap.Run(8, 30, 2)), map.runs)
    }

    @Test fun reachedEdgeOnAPassOrAfterALink() {
        assertNull("still on the first link", map.reached(1))
        assertEquals(12, map.reached(4))
        assertEquals("on a link: the last pass edge before it", 14, map.reached(7))
        assertEquals(31, map.reached(9))
    }

    @Test fun savedWithTheCheckpoint() {
        assertEquals(map, GatewayLegMap.decode(map.encode()))
    }
}
