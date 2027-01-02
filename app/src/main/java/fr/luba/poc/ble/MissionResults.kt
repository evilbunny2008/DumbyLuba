package fr.luba.poc.ble

import java.io.File

/**
 * Final results of a mowing run by the gateway ([MissionBundle.Kind.RETURN]), kept on the gateway phone until the pilot
 * says it has written them. 2027-01-02, user: "Mowing interrupted, 99 %" once the mowing was finished: the results were
 * sent once, as the link closed, and the pilot never got them. A pilot that opens the robot link is sent them again.
 */
internal class MissionResults(private val dir: File) {
    private fun file() = File(dir, FILE)

    /** [bundle] sent as [id], kept until [received]. */
    @Synchronized fun keep(id: Long, bundle: ByteArray) {
        val tmp = File(dir, "$FILE.tmp")
        tmp.outputStream().use { out -> out.write("$id\n".toByteArray(Charsets.US_ASCII)); out.write(bundle); out.fd.sync() }
        check(tmp.renameTo(file())) { "Could not keep the mowing results" }
    }

    /** What is still to be written by a pilot, in pieces ([MissionChunks]); empty: nothing. */
    @Synchronized fun pieces(): List<String> = runCatching {
        val bytes = file().takeIf { it.exists() }?.readBytes() ?: return emptyList()
        val end = bytes.indexOf('\n'.code.toByte())
        MissionChunks.split(String(bytes, 0, end, Charsets.US_ASCII).toLong(), bytes.copyOfRange(end + 1, bytes.size))
    }.getOrDefault(emptyList())

    /** The pilot wrote the results sent as [id]; results kept since stay. */
    @Synchronized fun received(id: Long) {
        if (pieces().firstOrNull()?.let(::idOf) == id) file().delete()
    }

    /** Another mowing starts: its own results replace these. */
    @Synchronized fun clear() { file().delete() }

    companion object {
        const val FILE = "mission-results.bin"

        /** Id of a piece ([MissionChunks.split]): when the results were sent (ms), or null. */
        fun idOf(piece: String): Long? = piece.substringBefore(' ').toLongOrNull()

        /**
         * Results [id] sent again: written only if this phone has not had them ([lastId]), runs no route, and has no later
         * mowing progress of its own ([progressAt]).
         */
        fun wanted(id: Long, lastId: Long, running: Boolean, progressAt: Long?): Boolean =
            id > lastId && !running && (progressAt == null || progressAt <= id)
    }
}
