package fr.luba.poc.vision

import fr.luba.poc.map.Point
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-11, user: pause on a camera detection and ask, with the frame, whether to ignore it. */
class CameraCheckTest {
    @After fun reset() = CameraCheck.reset()

    @Test fun ignoringResumesAndRemembersTheSpot() = runBlocking {
        val q = CameraCheck.ask("person", 61, Point(-12.0, 3.5), null, now = 1_000L)
        val waiting = async { CameraCheck.await(q, 5_000L) }
        yield()
        CameraCheck.answer(CameraCheck.Answer.IGNORE)
        assertEquals(CameraCheck.Answer.IGNORE, waiting.await())
        assertNull(CameraCheck.pending.value)
        val ignored = CameraCheck.ignored.value
        assertTrue(CameraCheck.isIgnored("person", Point(-10.0, 3.5), ignored))
        assertFalse(CameraCheck.isIgnored("person", Point(-8.0, 3.5), ignored))
        assertFalse(CameraCheck.isIgnored("dog", Point(-12.0, 3.5), ignored))
        assertEquals(ignored, CameraCheck.decode(CameraCheck.encode(ignored)))
    }

    @Test fun noAnswerWithdrawsTheQuestion() = runBlocking {
        val q = CameraCheck.ask("car", 70, Point(0.0, 0.0), "o1", now = 1_000L)
        assertNull(CameraCheck.await(q, 50L))
        assertNull(CameraCheck.pending.value)
        assertTrue(CameraCheck.ignored.value.isEmpty())
    }

    @Test fun keptStoppedIgnoresNothing() = runBlocking {
        val q = CameraCheck.ask("car", 70, Point(0.0, 0.0), null, now = 1_000L)
        val waiting = async { CameraCheck.await(q, 5_000L) }
        yield()
        CameraCheck.answer(CameraCheck.Answer.AVOID, q.id)
        assertEquals(CameraCheck.Answer.AVOID, waiting.await())
        assertTrue(CameraCheck.ignored.value.isEmpty())
    }

    @Test fun theFrameIsAttachedOnlyToAFreshQuestion() {
        CameraCheck.ask("person", 61, null, null, now = 100_000L)
        assertNull(CameraCheck.attachPhoto("/old.jpg", 10_000L))
        assertEquals("/new.jpg", CameraCheck.attachPhoto("/new.jpg", 100_800L)?.photo)
    }

    private fun photo(at: Long, label: String) = VisionStopPhoto(java.io.File("/$at.jpg"), at, label, 50, null, null)
    private fun asked(at: Long, label: String = "potted plant") = CameraCheck.Question(at, label, 50, at, null)

    /** 2027-01-02: the gateway's question replaced the pilot's, and the dialog lost the frame already received. */
    @Test fun theGatewaysQuestionKeepsTheFrameAlreadyReceived() {
        val photos = listOf(photo(100_000L, "potted plant"), photo(97_000L, "potted plant"), photo(100_030L, "person"))
        CameraCheck.ask("potted plant", 50, null, null, now = 99_600L)
        // A state sent before the gateway asked clears the pilot's question; the frame comes, then the gateway's question.
        assertNull(CameraCheck.mirror(null))
        assertNull(CameraCheck.attachPhoto("/100000.jpg", 100_000L))
        assertEquals("/100000.jpg", CameraCheck.mirror(asked(100_031L)) { CameraCheck.frameOf(it, photos) }?.photo)
        // The same question a second later changes nothing.
        assertNull(CameraCheck.mirror(asked(100_031L)))
        assertEquals("/100000.jpg", CameraCheck.pending.value?.photo)
    }

    @Test fun aFrameOfAnEarlierStopGivesWayToTheRightOne() {
        CameraCheck.mirror(asked(100_000L)) { CameraCheck.frameOf(it, listOf(photo(96_000L, "potted plant"))) }
        assertEquals("/right.jpg", CameraCheck.attachPhoto("/right.jpg", 99_970L)?.photo)
        assertNull(CameraCheck.attachPhoto("/later.jpg", 104_000L))
        assertNull(CameraCheck.frameOf(asked(200_000L), listOf(photo(100_000L, "potted plant"))))
    }

    @Test fun anAnsweredQuestionComesBackOnlyIfTheAnswerGotLost() {
        val q = asked(100_000L)
        CameraCheck.mirror(q)
        CameraCheck.answer(CameraCheck.Answer.IGNORE, q.id)
        val now = System.currentTimeMillis()
        CameraCheck.mirror(q, now + 1_000L)
        assertNull(CameraCheck.pending.value)
        CameraCheck.mirror(q, now + 60_000L)
        assertEquals(q, CameraCheck.pending.value)
    }
}
