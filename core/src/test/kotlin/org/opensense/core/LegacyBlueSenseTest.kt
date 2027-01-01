package org.opensense.core

import org.junit.Test
import org.opensense.core.protocol.*
import kotlin.test.*

/** Unit tests for the Legacy Type 1 XUV500 BlueSense (`com.visteon` 0.46) codec documented in docs/protocol-legacy.md. */
class LegacyBlueSenseTest {
    @Test fun crc16XmodemMatchesStandardVector() {
        val vector = "123456789".encodeToByteArray()
        assertEquals(0x31C3, LegacyBlueSense.crc16(vector))
    }

    @Test fun startupNotificationRoundTripsCleanly() {
        val raw = LegacyBlueSense.startupNotification(ok = true, messageNumber = 1)
        assertEquals(LegacyBlueSense.START, raw.first().toInt() and 0xFF)
        assertEquals(LegacyBlueSense.END, raw.last().toInt() and 0xFF)
        val decoded = LegacyBlueSense.decode(raw)
        assertTrue(decoded is LegacyDecodeResult.Frame)
        assertEquals(LegacyBlueSense.TYPE_APP_NOTIFY, decoded.value.messageType)
        assertEquals(LegacyBlueSense.FEATURE_GENERAL, decoded.value.featureId)
        assertEquals(0x01, decoded.value.functionId)
        assertEquals(listOf(0x01), decoded.value.payload)
    }

    @Test fun streamHandlesFragmentationNoiseAndEmbeddedMarkers() {
        val stream = LegacyBlueSenseStreamDecoder()
        val f1 = LegacyBlueSense.encode(
            LegacyBlueSense.TYPE_RESPONSE,
            LegacyBlueSense.FEATURE_AUDIO,
            0x02,
            byteArrayOf(0xED.toByte(), 0xEE.toByte(), 0x42),
        )
        val f2 = LegacyBlueSense.requestClimateStatus()
        val combined = byteArrayOf(0x00, 0xFF.toByte()) + f1 + f2
        val part1 = stream.feed(combined.copyOfRange(0, 7))
        val part2 = stream.feed(combined.copyOfRange(7, combined.size))
        val frames = (part1 + part2).filterIsInstance<LegacyDecodeResult.Frame>()
        assertEquals(2, frames.size)
        assertEquals(listOf(0xED, 0xEE, 0x42), frames[0].value.payload)
        assertEquals(LegacyBlueSense.FEATURE_CLIMATE, frames[1].value.featureId)
    }

    @Test fun corruptedCrcIsRejectedAndStreamResyncs() {
        val bad = LegacyBlueSense.requestVehicleStatus().copyOf()
        bad[bad.size - 2] = (bad[bad.size - 2].toInt() xor 0xFF).toByte()
        assertTrue(LegacyBlueSense.decode(bad) is LegacyDecodeResult.Rejected)
        val good = LegacyBlueSense.alertQuery(2)
        val res = LegacyBlueSenseStreamDecoder().feed(bad + good)
        assertTrue(res.any { it is LegacyDecodeResult.Rejected })
        val frames = res.filterIsInstance<LegacyDecodeResult.Frame>()
        assertEquals(1, frames.size)
        assertEquals(LegacyBlueSense.FEATURE_ALERTS, frames[0].value.featureId)
    }

    @Test fun realType1W8HardwareCapturesDecodeRangeEconomyClimateDoorsAndTyres() {
        // Exact real bytes captured from user's SM-A356E + Type 1 XUV500 W8 (v1.4.0, v1.5.0, v1.6.0).
        val veh = LegacyBlueSenseFrame(1, 1, 0, 0x21, 0x02, 0x01, listOf(0x00, 0x00, 0x00, 0x01, 0xBD, 0x00, 0x8F))
        val spd = LegacyBlueSenseFrame(1, 1, 0, 0x21, 0x02, 0x03, listOf(0x00, 0x2A)) // 42 km/h
        val cliOff = LegacyBlueSenseFrame(1, 1, 0, 0x21, 0x03, 0x01, listOf(0x02, 0x01, 0x00, 0x00, 0x00, 0x01, 0x72, 0x3C))
        val cliOn  = LegacyBlueSenseFrame(1, 1, 0, 0x21, 0x03, 0x01, listOf(0x03, 0x01, 0x00, 0x00, 0x01, 0x01, 0x72, 0x3C))
        val fm     = LegacyBlueSenseFrame(1, 1, 0, 0x21, 0x04, 0x01, listOf(0x0A, 0x01, 0x02, 0x03, 0xD7)) // 98.3 MHz
        val vol9   = LegacyBlueSenseFrame(1, 1, 0, 0x21, 0x04, 0x02, listOf(0x01, 0x09))
        val vol2   = LegacyBlueSenseFrame(1, 1, 0, 0x21, 0x04, 0x02, listOf(0x01, 0x02))
        val doors  = LegacyBlueSenseFrame(1, 1, 0, 0x21, 0x01, 0x02, listOf(0x04)) // Front left open
        val alt    = LegacyBlueSenseFrame(1, 1, 0, 0x21, 0x01, 0x05, listOf(0x00, 0x00, 0x00, 0x10, 0x00, 0x00, 0x00, 0xD8, 0xD8, 0x19, 0x1A, 0x17, 0x00, 0x00, 0x22, 0x21, 0x0A))

        var v = org.opensense.core.model.LiveVehicle()
        v = LegacyBlueSenseParser.apply(veh, v)
        v = LegacyBlueSenseParser.apply(spd, v)
        v = LegacyBlueSenseParser.apply(cliOff, v)
        assertEquals(2, v.climate?.fanLevel)
        assertEquals(false, v.climate?.ac)
        assertEquals(true, v.climate?.recirculate)
        assertEquals(17.0, v.climate?.target)
        assertEquals(20.0, v.climate?.outside)

        v = LegacyBlueSenseParser.apply(cliOn, v)
        assertEquals(3, v.climate?.fanLevel)
        assertEquals(true, v.climate?.ac)

        v = LegacyBlueSenseParser.apply(fm, v)
        v = LegacyBlueSenseParser.apply(vol9, v)
        assertEquals(9, v.media?.volume)
        v = LegacyBlueSenseParser.apply(vol2, v)
        assertEquals(2, v.media?.volume)
        assertEquals(4, v.media?.source)
        assertEquals("98.3", v.media?.station)

        assertNull(v.doors) // Not set by L01/05/17
        v = LegacyBlueSenseParser.apply(alt, v)
        assertNull(v.doors)
        assertNull(v.tyre(org.opensense.core.model.Wheel.FRONT_LEFT)?.pressure) // 0 sentinel
        assertEquals("34", v.tyre(org.opensense.core.model.Wheel.REAR_LEFT)?.pressure)
        assertEquals("33", v.tyre(org.opensense.core.model.Wheel.REAR_RIGHT)?.pressure)
        assertEquals("25", v.tyre(org.opensense.core.model.Wheel.REAR_LEFT)?.temperature)

        v = LegacyBlueSenseParser.apply(doors, v)
        assertEquals(0x04, v.doors)
        assertEquals(42, v.speed)
        assertEquals(445, v.range)
        assertEquals("14.3", v.economy)
    }

    @Test fun legacyCommandsMatchVisteon046Specification() {
        val bt = LegacyBlueSense.decode(LegacyBlueSense.media(MediaAction.BLUETOOTH)!!) as LegacyDecodeResult.Frame
        assertEquals(LegacyBlueSense.TYPE_APP_NOTIFY, bt.value.messageType)
        assertEquals(LegacyBlueSense.FEATURE_AUDIO, bt.value.featureId)
        assertEquals(0x01, bt.value.functionId)
        assertEquals(listOf(8), bt.value.payload)

        val radio = LegacyBlueSense.decode(LegacyBlueSense.media(MediaAction.RADIO)!!) as LegacyDecodeResult.Frame
        assertEquals(listOf(4), radio.value.payload)

        val vol = LegacyBlueSense.decode(LegacyBlueSense.volume(25)) as LegacyDecodeResult.Frame
        assertEquals(LegacyBlueSense.FEATURE_AUDIO, vol.value.featureId)
        assertEquals(0x02, vol.value.functionId)
        assertEquals(listOf(25), vol.value.payload)

        val doorQuery = LegacyBlueSense.decode(LegacyBlueSense.alertQuery(2)) as LegacyDecodeResult.Frame
        assertEquals(0x02, doorQuery.value.messageType)
        assertEquals(LegacyBlueSense.FEATURE_ALERTS, doorQuery.value.featureId)
        assertEquals(0x02, doorQuery.value.functionId)
        assertEquals(listOf(1), doorQuery.value.payload)

        val ack = LegacyBlueSense.decode(LegacyBlueSense.ack(1, 2)) as LegacyDecodeResult.Frame
        assertEquals(LegacyBlueSense.TYPE_ACK, ack.value.messageType)
        assertEquals(listOf(1), ack.value.payload)
    }
}
