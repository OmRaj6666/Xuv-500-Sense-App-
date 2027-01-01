package org.opensense.core.protocol

/** Static APK-derived framing only. No vehicle telemetry or runtime compatibility is implied. */
data class NewBlueSenseFrame(val messageId: Int, val payload: List<Int>)
sealed interface NewDecodeResult {
    data class Frame(val value: NewBlueSenseFrame) : NewDecodeResult
    data class Rejected(val reason: String) : NewDecodeResult
}

/** Incoming direction only: each logical nibble occupies one wire byte in 0x50..0x5f.
 * See docs/protocol-new.md. Encoders and Android transport are separate components.
 */
object NewBlueSenseDecoder {
    const val MAX_WIRE_BYTES = 516
    fun decode(wire: ByteArray): NewDecodeResult {
        if (wire.size < 6 || wire.size > MAX_WIRE_BYTES || wire.size % 2 != 0)
            return NewDecodeResult.Rejected("invalid_size")
        if (wire.any { (it.toInt() and 0xff) !in 0x50..0x5f })
            return NewDecodeResult.Rejected("invalid_nibble")
        val logical = wire.asList().chunked(2).map { ((it[0].toInt() - 0x50) shl 4) or (it[1].toInt() - 0x50) }
        if (logical.size != logical[2] + 3) return NewDecodeResult.Rejected("length_mismatch")
        val sum = logical.indices.filter { it != 1 }.sumOf { logical[it] } and 0xff
        if (sum != logical[1]) return NewDecodeResult.Rejected("checksum_mismatch")
        return NewDecodeResult.Frame(NewBlueSenseFrame(logical[0], logical.drop(3)))
    }
}

/**
 * Splits the incoming stream into frames and recovers from damaged data.
 *
 * The format has no sync marker, so after a bad byte or checksum the decoder slides forward one
 * byte at a time until a frame checks out again. An 8-bit sum alone would pass 1 in 256 random
 * positions, so while realigning a frame must also have a shape BlueSense is known to send.
 * One run of damaged data is reported as one rejection.
 */
class NewBlueSenseStreamDecoder {
    private val pending = ArrayDeque<Byte>()
    private var aligned = true
    /** True while part of a frame is waiting for its remaining bytes. */
    val waiting: Boolean get() = pending.isNotEmpty()

    /**
     * The sender went quiet part-way through a frame, so the rest is not coming: the declared
     * length was damaged. Without this a false length could swallow the frames that follow.
     */
    fun giveUpOnPartial(): List<NewDecodeResult> = buildList {
        while (pending.isNotEmpty()) { lose("incomplete"); pending.removeFirst(); drain() }
    }
    fun feed(chunk: ByteArray): List<NewDecodeResult> = buildList {
        for (byte in chunk) {
            if ((byte.toInt() and 0xff) !in 0x50..0x5f) {
                // No frame can span this byte, so frames after it start on a fresh boundary.
                while (pending.isNotEmpty()) { lose("invalid_byte"); pending.removeFirst(); drain() }
                lose("invalid_byte"); continue
            }
            pending.addLast(byte); drain()
        }
    }
    private fun MutableList<NewDecodeResult>.lose(reason: String) {
        if (aligned) add(NewDecodeResult.Rejected(reason))
        aligned = false
    }
    private fun logical(index: Int) = ((pending[index * 2].toInt() - 0x50) shl 4) or (pending[index * 2 + 1].toInt() - 0x50)
    private fun MutableList<NewDecodeResult>.drain() {
        while (pending.size >= 6) {
            val length = logical(2)
            if (!aligned && !knownShape(logical(0), length)) { pending.removeFirst(); continue }
            val size = 6 + 2 * length
            if (pending.size < size) return
            when (val result = NewBlueSenseDecoder.decode(ByteArray(size) { pending[it] })) {
                is NewDecodeResult.Frame -> { add(result); aligned = true; repeat(size) { pending.removeFirst() } }
                is NewDecodeResult.Rejected -> { lose(result.reason); pending.removeFirst() }
            }
        }
    }
    private companion object {
        /** Payload length by message ID, where the original app checks both. */
        val byId = mapOf(1 to 1, 2 to 1, 4 to 1, 5 to 45, 6 to 7, 7 to 1, 10 to 7, 13 to 61, 19 to 12, 20 to 6, 21 to 1, 23 to 61, 60 to 155)
        /** Lengths the original app dispatches on without looking at the ID. */
        val byLength = setOf(2, 11, 14, 21, 50, 60, 171)
        fun knownShape(id: Int, length: Int) = byId[id]?.let { it == length } ?: (id != 0 && length in byLength)
    }
}
