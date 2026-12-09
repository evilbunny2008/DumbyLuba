package fr.luba.poc.mapsync

import fr.luba.poc.map.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackTrackTest {
    @Test fun pointBackAlongTheDrivenTrack() {
        val track = BackTrack()
        // Drove north, drifting left (west) on gravel.
        for (i in 0..20) track.add(Point(-i * 0.01, i * 0.05))
        val here = Point(-0.2, 1.0)
        val p = BackTrack.behind(track.snapshot(), here, 0.4)!!
        assertEquals(0.4, here.distance(p), 0.02)
        // Behind the robot: south of it, not beside.
        assert(p.y < here.y - 0.35)
    }

    @Test fun tooShortATrackGivesNothing() {
        val track = BackTrack()
        track.add(Point(0.0, 0.0)); track.add(Point(0.0, 0.1))
        assertNull(BackTrack.behind(track.snapshot(), Point(0.0, 0.2), 0.5))
    }

    @Test fun keepsOnlyMovesOfAtLeastAStep() {
        val track = BackTrack(capacity = 5)
        repeat(10) { track.add(Point(0.0, it * 0.01)) }
        assertEquals(2, track.snapshot().size)
        repeat(10) { track.add(Point(0.0, 1.0 + it * 0.1)) }
        assertEquals(5, track.snapshot().size)
    }
}
