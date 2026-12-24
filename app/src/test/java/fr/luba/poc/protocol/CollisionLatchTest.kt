package fr.luba.poc.protocol

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollisionLatchTest {
    @Test fun anyNonNominalProtectionExceptTheStopLockMayAnnounceAContact() {
        assertTrue(CollisionLatch.mayAnnounceContact(20, 25L))
        assertTrue(CollisionLatch.mayAnnounceContact(11, 41L))
        assertFalse("lock after STOP", CollisionLatch.mayAnnounceContact(20, 11L))
        assertFalse("nominal", CollisionLatch.mayAnnounceContact(20, 10L))
        assertFalse("missing", CollisionLatch.mayAnnounceContact(20, null))
        assertFalse("not in ready or manual mode", CollisionLatch.mayAnnounceContact(15, 25L))
    }

    @Test fun reverseUnderTheCollisionLatchOnlyAfterAContact() {
        assertTrue(CollisionLatch.reverseAllowed(20, 10L, afterContact = false))
        assertTrue(CollisionLatch.reverseAllowed(11, 25L, afterContact = true))
        assertFalse("without a contact, the lock remains a protection", CollisionLatch.reverseAllowed(11, 25L, afterContact = false))
        assertFalse("other protection", CollisionLatch.reverseAllowed(20, 41L, afterContact = true))
        assertFalse("lock after STOP", CollisionLatch.reverseAllowed(20, 11L, afterContact = true))
        assertFalse("robot state", CollisionLatch.reverseAllowed(15, 25L, afterContact = true))
        // Back-off into the area while the robot reports 25 (outside its task area): allowed with the sensors clear.
        assertTrue(CollisionLatch.reverseAllowed(11, 25L, afterContact = false, recovering = true, sensors = 0))
        assertFalse("bumper pressed", CollisionLatch.reverseAllowed(11, 25L, afterContact = false, recovering = true, sensors = 1))
        assertFalse("sensors unknown", CollisionLatch.reverseAllowed(11, 25L, afterContact = false, recovering = true, sensors = null))
        assertFalse("other protection", CollisionLatch.reverseAllowed(11, 41L, afterContact = false, recovering = true, sensors = 0))
    }

    /** 2026-12-03 18:56: Mammotion's name for 25 is "outside the task area"; the unlock after a contact is still offered. */
    @Test fun refusalNamesTheTaskAreaAndItsUnlock() {
        val text = SelfCheck.refusal(25L)
        assertTrue(text, text.contains("zone de travail") && text.contains("Déverrouiller"))
        // The lock remains a protection: joystick and routes refused.
        assertFalse(SelfCheck.nominal(25L))
        assertTrue(StopUnlock.blocked(25L))
    }
}
