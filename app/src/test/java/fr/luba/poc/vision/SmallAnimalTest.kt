package fr.luba.poc.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-28: a curled leaf detected as a dog (48 %). Sizes only logged, nothing ignored. */
class SmallAnimalTest {
    private val geometry = PhoneCamera.DEFAULT_GEOMETRY
    private val leaf = Detection("dog", 0.48f, 0.71f, 0.70f, 0.81f, 0.86f)
    private fun small(d: Detection) = SmallAnimal.tooSmall(d, SmallAnimal.size(d, geometry, 4.0 / 3.0))

    @Test fun theLeafIsSmallBothWays() {
        val size = SmallAnimal.size(leaf, geometry, 4.0 / 3.0)!!
        assertEquals(0.086, size.widthM, 0.003); assertEquals(0.103, size.heightM, 0.003)
        assertTrue(small(leaf))
    }

    @Test fun aLyingDogASureOneOrACutOffOneIsNot() {
        assertFalse("lying: low but long", small(leaf.copy(left = 0.4f, right = 0.75f)))
        assertFalse("standing: narrow but tall", small(leaf.copy(top = 0.55f)))
        assertFalse("sure", small(leaf.copy(score = 0.7f)))
        assertFalse("half out of view", small(leaf.copy(left = 0.9f, right = 1f)))
        assertFalse("under the bottom edge", small(leaf.copy(top = 0.9f, bottom = 1f)))
        assertFalse("people are never concerned", small(leaf.copy(label = "person")))
        assertNull("at the horizon", SmallAnimal.size(leaf.copy(top = 0.3f, bottom = 0.36f), geometry, 4.0 / 3.0))
    }
}
