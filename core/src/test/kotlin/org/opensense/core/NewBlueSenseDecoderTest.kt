package org.opensense.core

import kotlin.test.*
import org.junit.Test
import org.opensense.core.protocol.*

class NewBlueSenseDecoderTest {
    // Synthetic framing fixtures, never captured vehicle responses.
    private fun fixture(id: Int = 10, payload: List<Int> = listOf(0x12, 0x34)): ByteArray {
        val logical = listOf(id, (id + payload.size + payload.sum()) and 0xff, payload.size) + payload
        return logical.flatMap { listOf(((it shr 4) + 0x50).toByte(), ((it and 15) + 0x50).toByte()) }.toByteArray()
    }
    @Test fun `incoming nibble envelope and sum decode without telemetry interpretation`() {
        assertEquals(NewDecodeResult.Frame(NewBlueSenseFrame(10, listOf(0x12, 0x34))), NewBlueSenseDecoder.decode(fixture()))
    }
    @Test fun `fragmented and concatenated aligned input`() {
        val decoder = NewBlueSenseStreamDecoder()
        val bytes = fixture()
        assertTrue(decoder.feed(bytes.copyOfRange(0, 5)).isEmpty())
        assertEquals(2, decoder.feed(bytes.copyOfRange(5, bytes.size) + bytes).size)
    }
    @Test fun `checksum length alphabet and odd sizes rejected`() {
        val checksum = fixture().also { it[2] = 0x50 }
        val length = fixture().also { it[5] = 0x53 }
        val alphabet = fixture().also { it[8] = 0x4f }
        listOf(checksum, length, alphabet, fixture().dropLast(1).toByteArray(), byteArrayOf()).forEach {
            assertIs<NewDecodeResult.Rejected>(NewBlueSenseDecoder.decode(it))
        }
    }
    @Test fun `maximum length and checksum wraparound`() {
        val payload = List(255) { 255 }
        val result = NewBlueSenseDecoder.decode(fixture(250, payload))
        assertEquals(NewDecodeResult.Frame(NewBlueSenseFrame(250, payload)), result)
        assertIs<NewDecodeResult.Frame>(NewBlueSenseDecoder.decode(fixture(0, emptyList())))
    }
    @Test fun `decoder finds the next frame after damaged data and reports it once`() {
        val decoder = NewBlueSenseStreamDecoder()
        val good = fixture(9, listOf(0, 1))
        val output = decoder.feed(byteArrayOf(0, 1, 2) + good + good)
        assertEquals(1, output.count { it is NewDecodeResult.Rejected })
        assertEquals(2, output.count { it is NewDecodeResult.Frame })
    }
    @Test fun `every possible lost byte or flipped nibble is recovered from`() {
        val poll = fixture(1, listOf(0)); val range = fixture(10, listOf(0, 14, 46, 5, 0, 1, 156))
        val expected = NewDecodeResult.Frame(NewBlueSenseFrame(10, listOf(0, 14, 46, 5, 0, 1, 156)))
        val variants = poll.indices.map { drop -> poll.filterIndexed { i, _ -> i != drop }.toByteArray() } +
            poll.indices.flatMap { at -> (0..15).filter { it != poll[at] - 0x50 }.map { n -> poll.copyOf().also { it[at] = (0x50 + n).toByte() } } }
        variants.forEach { damaged ->
            val decoder = NewBlueSenseStreamDecoder()
            // Later traffic, or the pause after it, must always bring the stream back.
            val output = decoder.feed(poll + damaged) + decoder.giveUpOnPartial() + decoder.feed(range + range)
            assertTrue(output.count { it == expected } >= 1, damaged.joinToString())
        }
    }
    @Test fun `while realigning only shapes the head unit sends are trusted`() {
        val decoder = NewBlueSenseStreamDecoder()
        val output = decoder.feed(byteArrayOf(0) + fixture(77, listOf(1, 2, 3)))
        assertTrue(output.none { it is NewDecodeResult.Frame })
        // The same frame is accepted when the boundary is certain.
        assertIs<NewDecodeResult.Frame>(NewBlueSenseStreamDecoder().feed(fixture(77, listOf(1, 2, 3))).single())
    }
    @Test fun `giving up on a partial frame lets the next frame through`() {
        val decoder = NewBlueSenseStreamDecoder()
        decoder.feed(fixture().copyOfRange(0, 7)); assertTrue(decoder.waiting)
        decoder.giveUpOnPartial(); assertFalse(decoder.waiting)
        assertIs<NewDecodeResult.Frame>(decoder.feed(fixture(1, listOf(0))).single())
    }
    @Test fun `noise cannot stall or grow the decoder`() {
        val decoder = NewBlueSenseStreamDecoder()
        repeat(20) { decoder.feed(ByteArray(10000) { 0x5f }) }
        decoder.giveUpOnPartial()
        assertIs<NewDecodeResult.Frame>(decoder.feed(fixture(1, listOf(0))).single())
    }
}
