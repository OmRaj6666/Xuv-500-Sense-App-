package org.opensense.core

import org.junit.Test
import kotlin.test.*
import org.opensense.core.model.*
import org.opensense.core.protocol.*
import org.opensense.core.session.*

/** Synthetic streams and fixed APK-derived command vectors; no vehicle captures. */
class VehicleSessionTest {
    private fun hex(s: String) = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun newerIncoming(id: Int, vararg p: Int): ByteArray {
        // Independent receive fixture in logical-byte notation, nibble-offset wire direction.
        val logical = listOf(id, (id + p.size + p.sum()) % 256, p.size) + p.toList()
        return logical.flatMap { listOf((80 + it / 16).toByte(), (80 + it % 16).toByte()) }.toByteArray()
    }
    @Test fun newerGoldenVectorsKeepTransmitAndReceiveDirectionsDistinct() {
        assertContentEquals(hex("02 0e 03 0a 00 06 00 00 00 01 00 01 00 01 00 02 00 01"), VehicleCommands.configuration())
        assertContentEquals(hex("00 01 00 02 00 01 00 00"), VehicleCommands.pollReply())
        assertContentEquals(hex("00 00 00 01 00 01 00 00"), VehicleCommands.hello())
        assertContentEquals(hex("00 00 00 02 00 01 00 01"), VehicleCommands.goodbye())
        assertContentEquals(hex("00 03 00 0f 00 01 00 0b"), VehicleCommands.page(HeadUnitPage.VEHICLE))
        assertContentEquals(hex("01 01 01 05 00 01 00 03"), VehicleCommands.media(MediaAction.NEXT))
        assertContentEquals(hex("01 02 01 06 00 01 00 03"), VehicleCommands.media(MediaAction.BLUETOOTH))
        assertContentEquals(hex("01 05 03 04 00 01 01 0e"), VehicleCommands.volume(30))
        assertTrue(VehicleCommands.climate(ClimateSwitch.AC, true).all { it in 0..15 })
    }
    @Test fun newerTemperatureMatchesSmaliSelector38AndDecimalPointEncoding() {
        assertContentEquals(hex("02 06 07 03 00 04 00 00 01 06 02 0e 00 05"), VehicleCommands.temperature(22.5))
        assertFailsWith<IllegalArgumentException> { VehicleCommands.temperature(22.3) }
        assertFailsWith<IllegalArgumentException> { VehicleCommands.temperature(16.5) }
        assertFailsWith<IllegalArgumentException> { VehicleCommands.volume(31) }
    }
    @Test fun radioMuteIsDistinctFromMusicPlaybackOnNewBlueSense() {
        assertContentEquals(hex("01 01 01 08 00 01 00 06"), VehicleCommands.radioMute(true))
        assertContentEquals(hex("01 01 01 07 00 01 00 05"), VehicleCommands.radioMute(false))
    }
    @Test fun radioPresetSelectionAndStorageHaveDifferentCommandsAndFrequencyChecksum() {
        assertContentEquals(hex("01 09 01 0c 00 01 00 02"), VehicleCommands.radioPreset(2))
        assertContentEquals(hex("01 0a 01 0c 00 01 00 01"), VehicleCommands.nextRadioBand())
        // AM frequency is summed as a 16-bit number in the original outgoing generator.
        assertContentEquals(hex("02 00 03 0d 00 05 00 02 00 03 0e 08 02 0e 00 00"), VehicleCommands.storeRadioPreset(2, 1000, 0))
    }
    @Test fun newerFuelAndMediaHaveExactLengthsAndIndependentFields() {
        val session = VehicleSession()
        session.receive(newerIncoming(10, 0, 14, 46, 5, 0, 1, 156))
        assertEquals(412, session.vehicle.range); assertEquals("14.5", session.vehicle.economy)
        session.receive(newerIncoming(20, 0, 1, 0, 3, 0, 12))
        assertEquals(12, session.vehicle.media?.volume); assertEquals(3, session.vehicle.media?.source)
        session.receive(newerIncoming(10, 1))
        assertEquals(412, session.vehicle.range)
    }
    @Test fun newestClimateShapeDecodesStatusButDoesNotPretendUnitsAreKnown() {
        val session = VehicleSession()
        val p = IntArray(21); p[1] = 1; p[5] = 4; p[8] = 22; p[9] = 46; p[10] = 5
        session.receive(newerIncoming(37, *p))
        assertEquals(22.5, session.vehicle.climate?.target); assertEquals(true, session.vehicle.climate?.ac)
        assertNull(session.celsius)
        session.receive(newerIncoming(9, 0, 0)); assertEquals(true, session.celsius)
    }
    @Test fun newerWarningAndLampFieldsMatchRecoveredByteOffsets() {
        val session = VehicleSession()
        val warning = IntArray(61); warning[2] = 4; warning[52] = 1
        session.receive(newerIncoming(13, *warning))
        assertEquals(4, session.vehicle.doors); assertEquals(1, session.vehicle.service)
        val lamp = intArrayOf(0, 1, 1, 0, 2, 1, 3, 0, 30, 46, 5)
        session.receive(newerIncoming(34, *lamp))
        assertEquals(1, session.vehicle.wipers); assertEquals(0, session.vehicle.lamps)
        assertEquals(30.5, session.vehicle.climate?.outside)
        assertFalse(session.vehicle.climate!!.hasStatus) // outside alone cannot enable HVAC writes
    }
    @Test fun doorsAndTyreWarningsAreNamedAsTheOriginalDrawsThem() {
        val session = VehicleSession()
        val p = IntArray(61); p[2] = 1 + 32; p[5] = 4; p[8] = 8 + 128; p[11] = 16
        session.receive(newerIncoming(13, *p))
        assertEquals(listOf(Opening.TAILGATE, Opening.REAR_RIGHT), Opening.of(session.vehicle.doors!!))
        assertEquals(TyreAlerts(high = 4, low = 8, hot = 16), session.vehicle.tyreAlerts) // other bits are not tyres
        assertEquals(listOf(Wheel.REAR_RIGHT, Wheel.REAR_LEFT, Wheel.SPARE), Wheel.entries.filter(session.vehicle.tyreAlerts!!::concerns))
        session.receive(newerIncoming(7, 2)); assertEquals(Ignition.ACCESSORY, session.vehicle.ignition)
        session.receive(newerIncoming(7, 1)); assertEquals(Ignition.ON, session.vehicle.ignition)
    }
    @Test fun onlyTheRightAnswerToTheHelloStartsASession() {
        val session = VehicleSession()
        session.receive(newerIncoming(2, 1)); assertFalse(session.ready)
        session.receive(newerIncoming(2, 0)); assertTrue(session.ready && session.welcomed)
        assertTrue(session.receive(newerIncoming(2, 2)).ended)
    }
    @Test fun tyresDecodeWithoutUnitOrFitmentAssumptions() {
        var now = 0L
        val session = VehicleSession() { now }
        val tyres = IntArray(50)
        listOf(1, 6, 11, 16, 21, 26, 31, 36).forEach { offset -> tyres[offset + 1] = 32; tyres[offset + 2] = 46; tyres[offset + 3] = 5 }
        session.receive(newerIncoming(15, *tyres))
        assertEquals("32.5", session.vehicle.tyres?.first()?.pressure)
        assertEquals(listOf("Front left", "Front right", "Rear left", "Rear right", "Spare"), session.vehicle.tyres?.map { it.position })
        assertNull(session.vehicle.tyres?.last()?.pressure)
        assertEquals("32.5", session.vehicle.tyres?.first()?.temperature)
        tyres[7] = 53; tyres[8] = 57; tyres[10] = 49; session.receive(newerIncoming(15, *tyres))
        assertNull(session.vehicle.tyres?.first()?.temperature, "13625.49 degrees, as a car without sensors sends it")
        assertNull(session.celsius)
        now = 21000; assertNull(session.current().tyres)
    }
    @Test fun currentEcoSenseRecordUsesOriginalOffsetsAndDiscardsPrivateSegments() {
        val session = VehicleSession()
        val p = IntArray(171); p[12] = 81; p[17] = 145; p[9] = 1; p[10] = 244
        p[14] = 1; p[15] = 20; p[25] = 2; p[27] = 3; p[22] = 0; p[23] = 45
        session.receive(newerIncoming(50, *p))
        assertEquals(81, session.vehicle.ecoSense?.score)
        assertEquals(14.5, session.vehicle.ecoSense?.economy)
        assertEquals(50.0, session.vehicle.ecoSense?.distanceKm)
        assertEquals("1:20", session.vehicle.ecoSense?.duration)
        assertEquals(45, session.vehicle.ecoSense?.averageSpeed)
    }
    private val range412 = newerIncoming(10, 0, 14, 46, 5, 0, 1, 156)
    @Test fun everyPollIsAnsweredWithConfigurationThenADelayedReply() {
        val session = VehicleSession()
        val poll = newerIncoming(1, 0)
        assertEquals(0, session.receive(poll.copyOfRange(0, 3)).accepted)
        assertFalse(session.ready)
        repeat(2) { round ->
            val writes = session.receive(if (round == 0) poll.copyOfRange(3, poll.size) else poll).writes
            assertTrue(session.ready)
            assertEquals(listOf(0L, 1000L), writes.map { it.delayMillis })
            assertContentEquals(VehicleCommands.configuration(), writes[0].bytes)
            assertContentEquals(VehicleCommands.pollReply(), writes[1].bytes)
        }
        session.receive(newerIncoming(1, 1)); assertTrue(session.busy)
        session.receive(poll); assertFalse(session.busy)
    }
    @Test fun oneBadByteDoesNotEndTheSession() {
        val session = VehicleSession()
        session.receive(newerIncoming(1, 0))
        val damaged = session.receive(byteArrayOf(0) + range412)
        assertFalse(damaged.fatal); assertEquals(1, damaged.rejected); assertEquals(1, damaged.accepted)
        assertEquals(412, session.vehicle.range); assertTrue(session.ready)
    }
    @Test fun damagedReadingIsDroppedAndTheNextOneIsStillRead() {
        val session = VehicleSession()
        val corrupt = range412.copyOf().also { it[18] = 0x5f }
        session.receive(corrupt); assertNull(session.vehicle.range)
        session.receive(range412); assertEquals(412, session.vehicle.range)
    }
    @Test fun aFrameThatNeverFinishesIsAbandonedAfterAPause() {
        var now = 0L
        val session = VehicleSession(now = { now })
        // Claims a 255-byte payload that never comes, which would otherwise swallow later frames.
        session.receive(byteArrayOf(0x50, 0x5a, 0x50, 0x50, 0x5f, 0x5f))
        now = 2000
        assertEquals(1, session.receive(range412).accepted)
        assertEquals(412, session.vehicle.range)
    }
    @Test fun headUnitRefusalEndsTheSession() {
        assertTrue(VehicleSession().receive(newerIncoming(4, 4)).fatal)
    }
    @Test fun readingsStayWhileTheLinkIsAliveAndClearTogetherAfterSilence() {
        var now = 0L
        val session = VehicleSession(now = { now })
        session.receive(range412)
        repeat(6) { now += 15000; session.receive(newerIncoming(1, 0)); assertEquals(412, session.current().range) }
        now += 20000; assertEquals(412, session.current().range)
        now += 1; assertEquals(LiveVehicle(), session.current())
    }
    @Test fun noiseDoesNotKeepOldReadingsAlive() {
        var now = 0L
        val session = VehicleSession(now = { now })
        session.receive(range412)
        now = 21000; session.receive(ByteArray(40) { 7 })
        assertNull(session.current().range)
    }
    @Test fun retriesSlowDownAndOnlyContinueWhileTheCarIsNearby() {
        val timings = SessionTimings(); val policy = RetryPolicy(timings)
        assertEquals(timings.retries, List(timings.retries.size) { policy.next(0, nearby = false)!! })
        assertNull(policy.next(0, nearby = false))
        assertEquals(60_000, policy.next(5000, nearby = true)); assertEquals(60_000, policy.next(0, nearby = true))
        assertEquals(2000, policy.next(timings.stable, nearby = false))
        assertEquals(4000, policy.next(0, nearby = false))
    }
    @Test fun fmOnlyFrameWithoutId20BecomesReadyAndInfersRadioSource() {
        val session = VehicleSession()
        val fm = IntArray(14); fm[1] = 1; "98.3".forEachIndexed { i, c -> fm[4 + i] = c.code }; fm[13] = 3
        session.receive(newerIncoming(24, *fm))
        assertTrue(session.ready)
        assertEquals(4, session.vehicle.media?.source)
        assertEquals("98.3", session.vehicle.media?.station)
        assertEquals(3, session.vehicle.media?.preset)
    }
    @Test fun stickyBusyPollAutoExpiresAfterTimeout() {
        var now = 1_000L
        val session = VehicleSession(now = { now })
        session.receive(newerIncoming(1, 1))
        assertTrue(session.busy)
        now += VehicleSession.BUSY_TIMEOUT_MILLIS + 1
        assertFalse(session.busy)
    }
    @Test fun legacyVisteonMarkersAreDetected() {
        val session = VehicleSession()
        session.receive(byteArrayOf(0xED.toByte(), 0x01, 0x01, 0x00, 0xEE.toByte()))
        assertTrue(session.looksLegacy)
        assertFalse(session.ready)
    }
}
