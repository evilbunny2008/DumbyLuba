package fr.luba.poc.vision

import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-12-11, user: camera stop frames kept on the pilot to be checked later. */
class VisionPhotosTest {
    private fun jpeg(size: Int) = ByteArray(size) { (it * 7).toByte() }.also { it[0] = 0xFF.toByte(); it[1] = 0xD8.toByte() }

    @Test fun aPhotoSentInChunksIsSavedWhole() {
        val store = VisionPhotoStore(Files.createTempDirectory("vp").toFile())
        val photo = jpeg(40_123)
        val stem = VisionPhotoWire.stem("person", 0.87f, 1.25, -3.5)
        val chunks = VisionPhotoWire.chunks(1_000L, stem, photo)
        assertEquals(3, chunks.size)
        assertTrue(chunks.all { it.size <= fr.luba.poc.gateway.GatewayProtocol.MAX_PAYLOAD })
        chunks.dropLast(1).forEach { assertNull(store.receive(it)) }
        val saved = assertNotNull(store.receive(chunks.last())).let { store.list().single() }
        assertArrayEquals(photo, saved.file.readBytes())
        assertEquals("person", saved.label); assertEquals(87, saved.score); assertEquals(1.25, saved.x!!, 1e-9); assertEquals(-3.5, saved.y!!, 1e-9)
        assertEquals(1, store.count.value)
    }

    @Test fun aStopPhotoSurvivesLivePicturesInterleaved() {
        val store = VisionPhotoStore(Files.createTempDirectory("vp").toFile())
        val first = VisionPhotoWire.chunks(1L, VisionPhotoWire.stem("dog", 0.6f, null, null), jpeg(20_000))
        store.receive(first[0])
        repeat(3) { i -> VisionPhotoWire.chunks(10L + i, PhoneCamera.LIVE_STEM, jpeg(30_000)).forEach { assertNull(store.receive(it)) } }
        assertNotNull(store.receive(first[1]))
        assertEquals(listOf("dog"), store.list().map { it.label })
        assertNotNull(PhoneCamera.live.value)
    }

    @Test fun aLivePictureWithItsClearPartIsShownNotSaved() {
        val store = VisionPhotoStore(Files.createTempDirectory("vp").toFile())
        val clear = floatArrayOf(0.2f, 0.1f, 0.5f, 0.8f)
        VisionPhotoWire.chunks(5L, PhoneCamera.liveStem(clear), jpeg(1_000)).forEach { assertNull(store.receive(it)) }
        assertArrayEquals(clear, PhoneCamera.live.value?.clear, 1e-6f)
        assertEquals(0, store.list().size)
    }

    @Test fun unfinishedPhotosBeyondTheLastFewAreDropped() {
        val store = VisionPhotoStore(Files.createTempDirectory("vp").toFile())
        val first = VisionPhotoWire.chunks(1L, VisionPhotoWire.stem("dog", 0.6f, null, null), jpeg(20_000))
        store.receive(first[0])
        repeat(VisionPhotoStore.MAX_PENDING) { i -> store.receive(VisionPhotoWire.chunks(10L + i, VisionPhotoWire.stem("cat", 0.5f, null, null), jpeg(20_000))[0]) }
        VisionPhotoWire.chunks(2L, VisionPhotoWire.stem("traffic light", 0.7f, null, null), jpeg(100)).forEach { store.receive(it) }
        assertNull(store.receive(first[1]))
        assertEquals(listOf("traffic light"), store.list().map { it.label })
        assertNull(store.list().single().x)
    }

    @Test fun onlyTheLatestPhotosAreKept() {
        val store = VisionPhotoStore(Files.createTempDirectory("vp").toFile())
        repeat(VisionPhotoStore.MAX_PHOTOS + 5) { store.save(it.toLong() + 10, "car_50_n_n", jpeg(10)) }
        assertEquals(VisionPhotoStore.MAX_PHOTOS, store.list().size)
        assertEquals(VisionPhotoStore.MAX_PHOTOS.toLong() + 14, store.list().first().at)
    }
}
