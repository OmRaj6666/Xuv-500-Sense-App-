package org.opensense.core.protocol

import org.opensense.core.model.*

class SessionWrite(val bytes: ByteArray, val delayMillis: Long = 0)
data class SessionUpdate(val writes: List<SessionWrite> = emptyList(), val accepted: Int = 0,
    val rejected: Int = 0, val fatal: Boolean = false, val ended: Boolean = false)

/** One newer-BlueSense connection. No Android dependency. */
class VehicleSession(private val silence: Long = SILENCE_MILLIS, private val now: () -> Long = System::currentTimeMillis) {
    private val decoder = NewBlueSenseStreamDecoder()
    private var lastBytes = 0L
    private var lastAccepted = now()
    @Volatile var vehicle = LiveVehicle(); private set
    @Volatile var ready = false; private set
    /** The head unit answered the hello. */
    @Volatile var welcomed = false; private set
    @Volatile private var busyFlag = false
    @Volatile private var busySince = 0L
    /** Auto-clears after [BUSY_TIMEOUT_MILLIS] so one stale poll never permanently locks out user controls. */
    val busy: Boolean get() = busyFlag && (now() - busySince) < BUSY_TIMEOUT_MILLIS
    /** True when the head unit sent Visteon legacy 0xED/0xEE framing bytes instead of newer 0x50..0x5F nibbles. */
    @Volatile var looksLegacy = false; private set
    private var legacyMarkers = 0
    @Volatile var celsius: Boolean? = null; private set
    /** When the car last answered the question for its health, 0 if never. */
    @Volatile var healthAt = 0L; private set
    private var runningSince = 0L
    private var topSuggested = 0
    /** How often each kind of message arrived, keyed by "ID/length". Contents are not kept. */
    @Volatile var shapes: Map<String, Int> = emptyMap(); private set

    /**
     * Asks the head unit to start, as the original app does. The first time is only the hello;
     * repeats add the configuration, which the original also sends without being asked.
     */
    fun prompt(first: Boolean, gapMillis: Long) = listOfNotNull(SessionWrite(VehicleCommands.hello()),
        if (first) null else SessionWrite(VehicleCommands.configuration(), gapMillis))

    @Synchronized fun receive(bytes: ByteArray): SessionUpdate {
        val time = now()
        if (!ready && bytes.any { (it.toInt() and 0xff) == 0xED || (it.toInt() and 0xff) == 0xEE }) {
            legacyMarkers += bytes.count { (it.toInt() and 0xff) == 0xED || (it.toInt() and 0xff) == 0xEE }
            if (legacyMarkers >= 2) looksLegacy = true
        }
        val stale = if (decoder.waiting && time - lastBytes > PARTIAL_FRAME_MILLIS) decoder.giveUpOnPartial() else emptyList()
        lastBytes = time
        val writes = mutableListOf<SessionWrite>()
        var accepted = 0; var rejected = 0; var fatal = false; var ended = false
        (stale + decoder.feed(bytes)).forEach { result -> when (result) {
            is NewDecodeResult.Rejected -> rejected++
            is NewDecodeResult.Frame -> {
                accepted++; lastAccepted = time
                val f = result.value
                val shape = "${f.messageId}/${f.payload.size}"
                if (shape in shapes || shapes.size < 40) shapes = shapes + (shape to (shapes[shape] ?: 0) + 1)
                if (f.messageId == 1 && f.payload.size == 1) {
                    busyFlag = f.payload[0] == 1
                    busySince = if (busyFlag) time else 0L
                    ready = true
                    writes += SessionWrite(VehicleCommands.configuration())
                    writes += SessionWrite(VehicleCommands.pollReply(), 1000)
                }
                if (f.messageId == 2 && f.payload == listOf(0)) { welcomed = true; ready = true }
                if (f.messageId == 2 && f.payload == listOf(2)) ended = true
                if (f.messageId == 4 && f.payload == listOf(4)) fatal = true
                apply(f)
            }
        } }
        return SessionUpdate(writes, accepted, rejected, fatal, ended)
    }
    /** What the audio screen still lacks. The head unit has to be asked for these by name. */
    fun missing(): List<HeadUnitPage> = vehicle.media.let { m -> when {
        m?.onRadio == true -> listOfNotNull(HeadUnitPage.STATION.takeIf { m.station == null }, HeadUnitPage.PRESETS.takeIf { m.presets.isEmpty() })
        m?.source == 3 || m?.seekable == true -> listOfNotNull(HeadUnitPage.SONG.takeIf { m.title == null })
        else -> emptyList()
    } }
    private fun flag(i: Int) = when(i) { 0 -> false; 1 -> true; else -> null }
    private fun List<Int>.word(offset: Int) = (this[offset] shl 8) or this[offset + 1]
    private fun text(p: List<Int>) = p.takeWhile { it != 0 }.filter { it in 32..126 }.take(80).map(Int::toChar).joinToString("").trim().ifBlank { null }
    private fun apply(f: NewBlueSenseFrame) {
        val p = f.payload
        when {
            f.messageId == 6 && p.size == 7 -> { ready = true; vehicle = vehicle.copy(speed = p.word(1)) }
            f.messageId == 10 && p.size == 7 -> { ready = true; vehicle = vehicle.copy(range = p.word(5), economy = "${p[1]}.${p[3]}") }
            f.messageId == 19 && p.size == 12 -> { ready = true; vehicle = vehicle.copy(media = (vehicle.media ?: LiveMedia()).copy(
                availableSources = listOf(0, 1, 2, 3, 4, 5).filterIndexed { index, _ -> p[index * 2 + 1] == 1 }.toSet())) }
            f.messageId == 20 && p.size == 6 -> {
                ready = true
                val old = vehicle.media ?: LiveMedia()
                // The title belongs to the source it came from.
                vehicle = vehicle.copy(media = old.copy(playback = p[1], source = p[3], volume = p[5], title = old.title.takeIf { old.source == null || old.source == p[3] }))
            }
            f.messageId == 23 && p.size == 61 -> { ready = true; vehicle = vehicle.copy(media = (vehicle.media ?: LiveMedia()).copy(title = text(p.drop(1)))) }
            f.messageId == 13 && p.size == 61 -> { ready = true; vehicle = vehicle.copy(doors = p[2], service = p[52],
                tyreAlerts = TyreAlerts(high = p[5] and 31, low = p[8] and 31, hot = p[11] and 31)) }
            f.messageId == 7 && p.size == 1 -> vehicle = vehicle.copy(ignition = when (p[0]) { 1 -> Ignition.ON; 2 -> Ignition.ACCESSORY; else -> vehicle.ignition })
            f.messageId == 21 && p.size == 1 -> vehicle = vehicle.copy(media = (vehicle.media ?: LiveMedia()).copy(preset = p[0]))
            f.messageId == LiveHealth.ID && p.size == LiveHealth.SIZE -> {
                val raw = LiveHealth.read(p); healthAt = now()
                if ((raw[HealthItem.RPM] ?: 0) == 0) runningSince = 0 else if (runningSince == 0L) runningSince = healthAt
                topSuggested = maxOf(topSuggested, raw[HealthItem.SUGGESTED]?.takeIf { it in 0..6 } ?: 0)
                vehicle = vehicle.copy(health = LiveHealth(raw, runningSince != 0L && healthAt - runningSince >= SETTLE_MILLIS, topSuggested))
            }
            // Mirrors the original's length-based climate dispatch. The UI identifies all live
            // mappings as APK-derived/unconfirmed; never infer hardware fitment from this.
            p.size == 21 -> {
                ready = true
                val whole = ((p[7] and 127) shl 8) or p[8]
                val target = "$whole.${p[10]}".toDoubleOrNull()?.takeIf { it in 17.0..32.0 }
                vehicle = vehicle.copy(climate = LiveClimate(outside = vehicle.climate?.outside, ac = flag(p[1]), econ = flag(p[3]),
                    fan = p[5], target = target, recirculate = flag(p[12]), auto = flag(p[16]), mode = p[18], rear = flag(p[20])))
            }
            p.size == 2 -> { if (p[1] in 0..1) celsius = p[1] == 0 }
            p.size == 11 -> {
                ready = true
                val old = vehicle.climate ?: LiveClimate()
                vehicle = vehicle.copy(wipers = p[1], lamps = p[3], parkLamp = p[5],
                    climate = old.copy(outside = decimal(p, 7)))
            }
            p.size == 14 -> {
                ready = true
                val old = vehicle.media ?: LiveMedia()
                // Some 2015 XUV500 W8 head units send the 14-byte radio frame without a prior ID 20 status frame.
                val inferredSource = old.source ?: if (p[1] in 0..9 || text(p.subList(4, 12)) != null) 4 else null
                vehicle = vehicle.copy(media = old.copy(source = inferredSource, radioBand = p[1], station = text(p.subList(4, 12)), preset = p[13], presets = if (old.radioBand == null || old.radioBand == p[1]) old.presets else emptyMap()))
            }
            p.size == 60 -> {
                ready = true
                val old = vehicle.media ?: LiveMedia()
                vehicle = vehicle.copy(media = old.copy(source = old.source ?: 4, presets = (0..5).mapNotNull { i ->
                    val number = p[1 + 10 * i]; text(p.subList(2 + 10 * i, 10 + 10 * i))?.takeIf { number in 1..6 }?.let { number to it } }.toMap()))
            }
            p.size == 50 -> {
                vehicle = vehicle.copy(tyres = listOf("Front left", "Front right", "Rear left", "Rear right", "Spare").mapIndexed { index, label ->
                    val offset = 1 + index * 10
                    // A car without tyre sensors leaves other bytes in these places: a 2018 W7 "sent" 13625.49 degrees.
                    TyreReading(label, decimal(p, offset)?.toString(), decimal(p, offset + 5)?.takeIf { it in -40.0..200.0 }?.toString())
                })
            }
            p.size == 171 -> {
                // New utils.n length 1392 bits -> utils.f.a(byte[], Context), current EcoSense.
                // Identity/location segments are intentionally ignored.
                fun metric(index: Int) = p[index].takeUnless { it == 255 }
                fun wordMetric(index: Int) = p.word(index).takeUnless { it == 65535 }
                val hour = p[14]; val minute = p[15] and 127
                vehicle = vehicle.copy(ecoSense = LiveEcoSense(metric(12)?.takeIf { it <= 100 }, metric(17)?.div(10.0), wordMetric(9)?.div(10.0),
                    wordMetric(19), wordMetric(22), if (hour != 255 && minute < 60) "$hour:${minute.toString().padStart(2, '0')}" else null,
                    metric(25), metric(27), metric(29), metric(31), metric(33)))
            }
        }
    }
    private fun decimal(p: List<Int>, offset: Int): Double? {
        val sign = if (p[offset] and 128 != 0) "-" else ""
        val whole = ((p[offset] and 127) shl 8) or p[offset + 1]
        if (p[offset + 2] != 46) return null
        return "$sign$whole.${p[offset + 3]}".toDoubleOrNull()
    }
    /**
     * The head unit sends most readings only when they change, so an old value still stands while
     * the link is alive. Everything clears together once nothing valid has arrived for 20 seconds.
     */
    @Synchronized fun current(): LiveVehicle {
        if (now() - lastAccepted > silence) vehicle = LiveVehicle()
        // These come only when asked for, so an old answer says nothing about now.
        else if (vehicle.health != null && now() - healthAt > HEALTH_STALE_MILLIS) { vehicle = vehicle.copy(health = null); runningSince = 0 }
        return vehicle
    }
    companion object {
        const val SILENCE_MILLIS = 20_000L
        const val BUSY_TIMEOUT_MILLIS = 3_500L
        const val PARTIAL_FRAME_MILLIS = 1_500L
        /** Lamps light up for a test when the engine starts. */
        const val SETTLE_MILLIS = 8_000L
        const val HEALTH_STALE_MILLIS = 40_000L
    }
}
