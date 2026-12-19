package fr.luba.poc.ble

import java.util.Base64

/**
 * A bundle cut into gateway EVENT texts ([fr.luba.poc.gateway.GatewayProtocol.MISSION_RETURN_EVENT]): a gateway frame
 * holds 16 KB at most. Each text is `id index count base64`; [Assembler] puts them back together, whatever came before.
 */
object MissionChunks {
    /** Bytes per piece, under the frame limit once in base64 with its header. */
    const val PIECE_BYTES = 10_000

    fun split(id: Long, data: ByteArray): List<String> {
        val count = maxOf(1, (data.size + PIECE_BYTES - 1) / PIECE_BYTES)
        return (0 until count).map { i ->
            val piece = data.copyOfRange(i * PIECE_BYTES, minOf(data.size, (i + 1) * PIECE_BYTES))
            "$id $i $count ${Base64.getEncoder().encodeToString(piece)}"
        }
    }

    class Assembler {
        private var id = -1L
        private val pieces = sortedMapOf<Int, ByteArray>()

        /** The whole bundle once its last piece arrived, else null; a new id starts afresh. */
        fun add(text: String): ByteArray? {
            val parts = text.split(' ', limit = 4)
            require(parts.size == 4) { "Invalid mowing piece" }
            val pieceId = parts[0].toLong(); val index = parts[1].toInt(); val count = parts[2].toInt()
            require(count in 1..MAX_PIECES && index in 0 until count) { "Invalid mowing piece $index/$count" }
            if (pieceId != id) { id = pieceId; pieces.clear() }
            pieces[index] = Base64.getDecoder().decode(parts[3])
            if (pieces.size < count) return null
            val whole = pieces.values.fold(ByteArray(0)) { all, piece -> all + piece }
            pieces.clear(); id = -1L
            return whole
        }

        companion object { const val MAX_PIECES = 800 }
    }
}
