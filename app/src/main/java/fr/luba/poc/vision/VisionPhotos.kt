package fr.luba.poc.vision

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Frame that made the gateway's camera watch stop the robot, kept on the pilot so it can be checked later (2026-12-11,
 * user: a map sync stopped for a person nobody could see). The gateway marks the detection on the frame and sends it in
 * [fr.luba.poc.gateway.GatewayProtocol.VISION_PHOTO] chunks, only to a pilot that asked for them (its VISION frame).
 */
data class VisionStopPhoto(val file: File, val at: Long, val label: String, val score: Int, val x: Double?, val y: Double?)

/** Chunks of a stop photo on the gateway link: `at`, index, count, name stem, then up to [CHUNK_BYTES] of JPEG. */
object VisionPhotoWire {
    const val CHUNK_BYTES = 15_000
    /** Largest photo sent or assembled. */
    const val MAX_BYTES = 2 * 1024 * 1024

    data class Chunk(val at: Long, val index: Int, val count: Int, val stem: String, val bytes: ByteArray)

    /** Name stem without the time: `<label>_<score %>_<x mm>_<y mm>` (`n` for an unknown position). */
    fun stem(label: String, score: Float, x: Double?, y: Double?): String =
        "${label.replace(Regex("[^A-Za-z0-9]+"), "-")}_${Math.round(score * 100)}_${mm(x)}_${mm(y)}"

    fun chunks(at: Long, stem: String, jpeg: ByteArray): List<ByteArray> {
        if (jpeg.isEmpty() || jpeg.size > MAX_BYTES) return emptyList()
        val count = (jpeg.size + CHUNK_BYTES - 1) / CHUNK_BYTES
        return (0 until count).map { i ->
            val out = ByteArrayOutputStream()
            DataOutputStream(out).use { d ->
                d.writeLong(at); d.writeShort(i); d.writeShort(count); d.writeUTF(stem)
                d.write(jpeg, i * CHUNK_BYTES, minOf(CHUNK_BYTES, jpeg.size - i * CHUNK_BYTES))
            }
            out.toByteArray()
        }
    }

    fun decode(payload: ByteArray): Chunk? = runCatching {
        val input = DataInputStream(ByteArrayInputStream(payload))
        val at = input.readLong(); val index = input.readUnsignedShort(); val count = input.readUnsignedShort()
        val stem = input.readUTF()
        Chunk(at, index, count, stem, input.readBytes())
    }.getOrNull()?.takeIf { it.count in 1..(MAX_BYTES / CHUNK_BYTES + 1) && it.index < it.count }

    private fun mm(v: Double?) = v?.takeIf { it.isFinite() }?.let { Math.round(it * 1000).toString() } ?: "n"
}

/** Pilot side: assembles the chunks and keeps the last [MAX_PHOTOS] photos in [directory]. */
class VisionPhotoStore(val directory: File) {
    // Photos being assembled, by time and name: live pictures from the gateway phone can interleave with a stop photo.
    private val parts = LinkedHashMap<Pair<Long, String>, Array<ByteArray?>>()
    private val mutableCount = MutableStateFlow(list().size)
    val count: StateFlow<Int> = mutableCount.asStateFlow()

    /** One chunk received; the saved photo once its last chunk arrives. */
    @Synchronized fun receive(payload: ByteArray): VisionStopPhoto? {
        val chunk = VisionPhotoWire.decode(payload) ?: return null
        val key = chunk.at to chunk.stem
        // Unfinished photos beyond the last few are dropped (a chunk lost with the link).
        while (parts.size >= MAX_PENDING && key !in parts) parts.remove(parts.keys.first())
        val slots = parts.getOrPut(key) { arrayOfNulls(chunk.count) }
        if (slots.size != chunk.count) { parts.remove(key); return null }
        slots[chunk.index] = chunk.bytes
        if (slots.any { it == null }) return null
        parts.remove(key); val stem = chunk.stem
        val jpeg = slots.fold(ByteArray(0)) { acc, b -> acc + b!! }
        // A preview of the gateway phone's camera, asked for on the pilot ([PhoneCamera]): shown, not kept.
        if (stem == PhoneCamera.PREVIEW_STEM) { PhoneCamera.previewReceived(jpeg, chunk.at); return null }
        PhoneCamera.liveClear(stem)?.let { clear ->
            // Only the size is read here, for the view's shape; the picture is decoded where it is shown.
            val (width, height) = PhoneCamera.jpegSize(jpeg) ?: (0 to 0)
            PhoneCamera.liveReceived(jpeg, width = width, height = height, clear = clear); return null
        }
        return save(chunk.at, stem, jpeg)
    }

    fun save(at: Long, stem: String, jpeg: ByteArray): VisionStopPhoto? {
        if (jpeg.size < 3 || jpeg[0] != 0xFF.toByte() || jpeg[1] != 0xD8.toByte()) return null
        directory.mkdirs()
        val file = File(directory, "${at}_$stem.jpg")
        val temp = File(directory, "${file.name}.tmp")
        FileOutputStream(temp).use { it.write(jpeg) }
        if (!temp.renameTo(file)) { temp.delete(); return null }
        directory.listFiles().orEmpty().filter { it.extension == "jpg" }.sortedByDescending { it.name }.drop(MAX_PHOTOS).forEach { it.delete() }
        mutableCount.value = list().size
        return parse(file)
    }

    /** Most recent first. */
    fun list(): List<VisionStopPhoto> = directory.listFiles().orEmpty().mapNotNull(::parse).sortedByDescending { it.at }

    fun delete(photo: VisionStopPhoto) { photo.file.delete(); mutableCount.value = list().size }
    fun deleteAll() { list().forEach { it.file.delete() }; mutableCount.value = 0 }

    companion object {
        const val MAX_PHOTOS = 200
        /** Photos assembled at once (a stop photo with live pictures interleaved). */
        const val MAX_PENDING = 4
        fun parse(file: File): VisionStopPhoto? {
            if (file.extension != "jpg") return null
            val p = file.nameWithoutExtension.split('_')
            if (p.size != 5) return null
            return VisionStopPhoto(file, p[0].toLongOrNull() ?: return null, p[1].replace('-', ' '), p[2].toIntOrNull() ?: return null,
                p[3].toLongOrNull()?.div(1000.0), p[4].toLongOrNull()?.div(1000.0))
        }
        fun describe(photo: VisionStopPhoto): String = "${photo.label} · ${photo.score} %" +
            (if (photo.x != null && photo.y != null) " · (%.1f, %.1f)".format(Locale.ROOT, photo.x, photo.y) else "")
    }
}

/** The pilot's stop photo store, in the app's external folder (`adb pull …/files/vision-stops`). */
object VisionPhotos {
    @Volatile var store: VisionPhotoStore? = null
        private set

    fun init(context: android.content.Context) {
        if (store != null) return
        val dir = runCatching { context.getExternalFilesDir("vision-stops") }.getOrNull() ?: File(context.filesDir, "vision-stops")
        store = VisionPhotoStore(dir)
    }
}
