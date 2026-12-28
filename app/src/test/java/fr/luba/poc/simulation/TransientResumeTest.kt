package fr.luba.poc.simulation

import org.junit.Assert.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransientResumeTest {
    @Test fun `passing faults of 2026-12-06 are resumed`() {
        listOf(
            "Gateway camera: no image for 2.5 s while driving, robot stopped",
            "Route interrupted: Autonomous tracking interrupted: No camera image for 2.7 s: stopped until the view is back",
            "Link closed",
            "FAILED — GATT timeout (ROUTE_BACKOFF without confirmation in 1.5 s), STOP possibly unavailable",
            "Route interrupted: Robot state stale",
            "Route interrupted: Position missing or stale in automatic mode",
            "Caméra de la passerelle : aucune image depuis 2.5 s en roulant, robot arrêté",
            "Liaison fermée",
            "FAILED — valid telemetry timeout",
            "FAILED — timeout télémétrie valide",
            "GATT write: 1",
            "Écriture GATT : 1",
        ).forEach { assertTrue(it, TransientResume.transient(it)) }
    }

    /** 2026-12-10, 20:30: the robot left beyond its task area by a trajectory exit is driven back in and resumed. */
    @Test fun `trajectory exit leaving the robot outside its task area is resumed, other protections are not`() {
        assertTrue(TransientResume.transient("Route interrupted: Robot envelope outside the safe corridor: ${TransientResume.OUTSIDE_AREA}"))
        assertTrue(TransientResume.transient("Trajet interrompu : Enveloppe robot hors du couloir sûr : ${TransientResume.OUTSIDE_AREA_FR}"))
        assertFalse(TransientResume.transient("Route interrupted: Robot protection active"))
        assertFalse(TransientResume.transient("Trajet interrompu : Protection robot active"))
    }

    @Test fun `obstacles, protections and the user are not resumed`() {
        listOf(
            "Gateway camera: Truck ahead (69 %), robot stopped",
            "Gateway camera: Car ahead (59 %), robot stopped",
            "Route interrupted: Protection / robot state changed during the back-off",
            "Paused by the user",
            "Manual STOP",
            "Bumper contact (3)",
        ).forEach { assertFalse(it, TransientResume.transient(it)) }
        assertFalse(TransientResume.transient(null))
    }

    @Test fun `resumes at the same place stop after the limit, progress resets them`() {
        var streak = 0
        var last: Double? = null
        repeat(TransientResume.MAX_WITHOUT_PROGRESS) {
            streak = TransientResume.streak(streak, last, 10.0); last = 10.0
            assertTrue(TransientResume.allowed(streak))
        }
        streak = TransientResume.streak(streak, last, 10.5)
        assertFalse(TransientResume.allowed(streak))
        assertEquals(1, TransientResume.streak(streak, 10.0, 10.0 + TransientResume.PROGRESS_M))
    }

    @Test fun `exit stops are recognised in both languages`() {
        assertTrue(TransientResume.exitStop("Route interrupted: Robot envelope outside the safe corridor: Back-off impossible: chassis outside the zone"))
        assertTrue(TransientResume.exitStop("Route interrupted: Robot protection active"))
        assertTrue(TransientResume.exitStop("Trajet interrompu : Écart au trajet >45 cm (52 cm, arête 59)"))
        assertFalse(TransientResume.exitStop("Bumper contact (25)"))
        assertFalse(TransientResume.exitStop("Paused by the user"))
    }
}
