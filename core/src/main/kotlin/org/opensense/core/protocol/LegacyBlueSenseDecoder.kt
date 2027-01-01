package org.opensense.core.protocol

/**
 * Independently authored framing codec for the Legacy Type 1 XUV500 BlueSense protocol
 * (`com.visteon` 0.46, documented in `docs/protocol-legacy.md`).
 *
 * Frame layout:
 *   [0]      0xED start marker
 *   [1]      protocol version (0x01)
 *   [2]      application ID (0x01)
 *   [3]      message number
 *   [4]      message type (0x01 ACK, 0x02 NACK, 0x11 app notification, 0x20 request, 0x21 inbound)
 *   [5]      feature ID (0x01 alerts, 0x02 vehicle, 0x03 climate, 0x04 audio, 0x05 general)
 *   [6]      function ID
 *   [7]      payload length N (0..255)
 *   [8..7+N] payload bytes
 *   [8+N]    CRC-16/XMODEM high byte (poly 0x1021, init 0x0000, covers bytes 0..7+N)
 *   [9+N]    CRC-16/XMODEM low byte
 *   [10+N]   0xEE end marker
 */
data class LegacyBlueSenseFrame(
    val version: Int,
    val appId: Int,
    val messageNumber: Int,
    val messageType: Int,
    val featureId: Int,
    val functionId: Int,
    val payload: List<Int>,
)

sealed interface LegacyDecodeResult {
    data class Frame(val value: LegacyBlueSenseFrame) : LegacyDecodeResult
    data class Rejected(val reason: String) : LegacyDecodeResult
}

object LegacyBlueSense {
    const val START = 0xED
    const val END = 0xEE
    const val VERSION = 0x01
    const val APP_ID = 0x01
    const val MAX_FRAME_BYTES = 266

    // Message types
    const val TYPE_ACK = 0x01
    const val TYPE_NACK = 0x02
    const val TYPE_APP_NOTIFY = 0x11
    const val TYPE_REQUEST = 0x20
    const val TYPE_RESPONSE = 0x21

    // Feature IDs
    const val FEATURE_ALERTS = 0x01
    const val FEATURE_VEHICLE = 0x02
    const val FEATURE_CLIMATE = 0x03
    const val FEATURE_AUDIO = 0x04
    const val FEATURE_GENERAL = 0x05

    /** Standard CRC-16/XMODEM (poly 0x1021, init 0x0000, no reflection, no final XOR). Check vector "123456789" -> 0x31C3. */
    fun crc16(bytes: ByteArray, length: Int = bytes.size): Int {
        var crc = 0x0000
        for (i in 0 until length) {
            crc = crc xor ((bytes[i].toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x1021) and 0xFFFF else (crc shl 1) and 0xFFFF
            }
        }
        return crc
    }

    fun encode(
        messageType: Int,
        featureId: Int,
        functionId: Int,
        payload: ByteArray = ByteArray(0),
        messageNumber: Int = 0x00,
        version: Int = VERSION,
        appId: Int = APP_ID,
    ): ByteArray {
        require(payload.size <= 255) { "Legacy payload exceeds 255 bytes" }
        val total = 11 + payload.size
        val out = ByteArray(total)
        out[0] = START.toByte()
        out[1] = version.toByte()
        out[2] = appId.toByte()
        out[3] = messageNumber.toByte()
        out[4] = messageType.toByte()
        out[5] = featureId.toByte()
        out[6] = functionId.toByte()
        out[7] = payload.size.toByte()
        payload.copyInto(out, 8)
        val crc = crc16(out, 8 + payload.size)
        out[8 + payload.size] = ((crc ushr 8) and 0xFF).toByte()
        out[9 + payload.size] = (crc and 0xFF).toByte()
        out[10 + payload.size] = END.toByte()
        return out
    }

    fun decode(raw: ByteArray): LegacyDecodeResult {
        if (raw.size < 11 || raw.size > MAX_FRAME_BYTES) return LegacyDecodeResult.Rejected("invalid_size")
        if ((raw[0].toInt() and 0xFF) != START) return LegacyDecodeResult.Rejected("bad_start")
        val n = raw[7].toInt() and 0xFF
        if (raw.size != 11 + n) return LegacyDecodeResult.Rejected("length_mismatch")
        if ((raw[10 + n].toInt() and 0xFF) != END) return LegacyDecodeResult.Rejected("bad_end")
        val expected = crc16(raw, 8 + n)
        val actual = ((raw[8 + n].toInt() and 0xFF) shl 8) or (raw[9 + n].toInt() and 0xFF)
        if (expected != actual) return LegacyDecodeResult.Rejected("crc_mismatch")
        return LegacyDecodeResult.Frame(
            LegacyBlueSenseFrame(
                version = raw[1].toInt() and 0xFF,
                appId = raw[2].toInt() and 0xFF,
                messageNumber = raw[3].toInt() and 0xFF,
                messageType = raw[4].toInt() and 0xFF,
                featureId = raw[5].toInt() and 0xFF,
                functionId = raw[6].toInt() and 0xFF,
                payload = List(n) { i -> raw[8 + i].toInt() and 0xFF },
            )
        )
    }

    // Independently authored handshake, ACK, alert query, status request & audio command builders
    // matching com.visteon 0.46 (from reference commit e70d288 + docs/protocol-legacy.md).
    const val MAX_VOLUME = 45

    fun startupNotification(ok: Boolean = true, messageNumber: Int = 0x00) =
        encode(TYPE_APP_NOTIFY, FEATURE_GENERAL, 0x01, byteArrayOf(if (ok) 0x01 else 0x00), messageNumber)

    fun ack(featureId: Int, functionId: Int) =
        encode(TYPE_ACK, featureId, functionId, byteArrayOf(0x01), messageNumber = 0x00)

    /** Alert queries use messageType 0x02 with payload [1]. Function: 1=service, 2=doors, 4=brake, 5=tyres. */
    fun alertQuery(functionId: Int): ByteArray {
        require(functionId in setOf(1, 2, 4, 5)) { "Unsupported legacy alert query: $functionId" }
        return encode(0x02, FEATURE_ALERTS, functionId, byteArrayOf(0x01), messageNumber = 0x00)
    }

    fun request(featureId: Int, functionId: Int, payload: ByteArray = byteArrayOf(0x01), messageNumber: Int = 0x01) =
        encode(TYPE_REQUEST, featureId, functionId, payload, messageNumber)

    fun requestVehicleStatus() = request(FEATURE_VEHICLE, 0x01)
    fun requestClimateStatus() = request(FEATURE_CLIMATE, 0x01)
    fun requestAudioStatus() = request(FEATURE_AUDIO, 0x01)
    fun requestAudioVolume() = request(FEATURE_AUDIO, 0x02)
    fun requestAudioTitle() = request(FEATURE_AUDIO, 0x03)

    /** Legacy Type 1 audio control (type=0x11, feature=0x04, function=0x01). */
    fun media(action: MediaAction): ByteArray? {
        val code = when (action) {
            MediaAction.PLAY, MediaAction.PAUSE -> 1 // Single toggle in com.visteon 0.46
            MediaAction.NEXT -> 2
            MediaAction.PREVIOUS -> 3
            MediaAction.RADIO -> 4
            MediaAction.CD -> 5
            MediaAction.USB -> 6
            MediaAction.IPOD -> 7
            MediaAction.BLUETOOTH -> 8
            MediaAction.AUX -> 9
            MediaAction.FORWARD, MediaAction.REWIND -> return null
        }
        return encode(TYPE_APP_NOTIFY, FEATURE_AUDIO, 0x01, byteArrayOf(code.toByte()), messageNumber = 0x00)
    }

    /** Legacy Type 1 car volume control (type=0x11, feature=0x04, function=0x02, range 0..45). */
    fun volume(value: Int): ByteArray {
        require(value in 0..MAX_VOLUME) { "Legacy volume out of range: $value" }
        return encode(TYPE_APP_NOTIFY, FEATURE_AUDIO, 0x02, byteArrayOf(value.toByte()), messageNumber = 0x00)
    }
}

/** Stream parser that handles fragmentation, concatenation, noise, and payload bytes equal to 0xED/0xEE. */
class LegacyBlueSenseStreamDecoder {
    private val pending = ArrayDeque<Byte>()
    private var aligned = true

    fun feed(chunk: ByteArray): List<LegacyDecodeResult> = buildList {
        for (b in chunk) {
            pending.addLast(b)
            drain()
        }
    }

    private fun MutableList<LegacyDecodeResult>.lose(reason: String) {
        if (aligned) add(LegacyDecodeResult.Rejected(reason))
        aligned = false
    }

    private fun MutableList<LegacyDecodeResult>.drain() {
        while (pending.isNotEmpty()) {
            if ((pending.first().toInt() and 0xFF) != LegacyBlueSense.START) {
                lose("bad_start")
                pending.removeFirst()
                continue
            }
            if (pending.size < 8) return
            val length = pending[7].toInt() and 0xFF
            val frameSize = 11 + length
            if (pending.size < frameSize) return
            val candidate = ByteArray(frameSize) { pending[it] }
            when (val res = LegacyBlueSense.decode(candidate)) {
                is LegacyDecodeResult.Frame -> {
                    add(res)
                    aligned = true
                    repeat(frameSize) { pending.removeFirst() }
                }
                is LegacyDecodeResult.Rejected -> {
                    lose(res.reason)
                    pending.removeFirst()
                }
            }
        }
    }
}
