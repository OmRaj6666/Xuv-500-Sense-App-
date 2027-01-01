package org.opensense.core.protocol

enum class MediaAction { PLAY, PAUSE, NEXT, PREVIOUS, RADIO, CD, USB, IPOD, BLUETOOTH, AUX,
    /** Held down, the original app sends FORWARD or REWIND, and PLAY on letting go. */
    FORWARD, REWIND }
/** What the phone is showing. The original app names its open screen to the head unit, which then sends that screen's readings. */
enum class HeadUnitPage(internal val number: Int) { AUDIO(1), TYRES(8), VEHICLE(11), MENU(31),
    /** Not screens but questions the original asks from its audio screen: the song title, the station, and the six stored stations. */
    SONG(23), STATION(24), PRESETS(29),
    /** The original's hidden test screen: engine, battery, brakes and lamps. It only reads. */
    HEALTH(60) }
enum class ClimateSwitch(val selector: Int) { AC(0), ECON(1), RECIRCULATE(4), AUTO(6), REAR(8) }

/** Independently implemented from the newer app's command generators. No arbitrary packet API. */
object VehicleCommands {
    const val MAX_VOLUME = 30
    internal fun newer(id: Int, payload: List<Int>, checksumOverride: Int? = null): ByteArray {
        require(id in 0..255 && payload.size <= 255 && payload.all { it in 0..255 })
        val logical = listOf(id, checksumOverride ?: ((id + payload.size + payload.sum()) and 255), payload.size) + payload
        // Transmit raw nibbles. The +0x50 transformation belongs to receive ONLY.
        return logical.flatMap { listOf((it shr 4).toByte(), (it and 15).toByte()) }.toByteArray()
    }
    /** Opens a session: the head unit answers with message 2. The original app sends this 1.5 seconds after connecting. */
    fun hello() = newer(0, listOf(0))
    /** Ends a session. The original app sends this just before it closes the connection. */
    fun goodbye() = newer(0, listOf(1))
    fun page(page: HeadUnitPage) = newer(3, listOf(page.number))
    fun configuration() = newer(46, listOf(0, 1, 1, 1, 2, 1))
    fun pollReply() = newer(1, listOf(0))
    fun media(action: MediaAction): ByteArray = when (action) {
        MediaAction.PLAY -> newer(17, listOf(0)); MediaAction.PAUSE -> newer(17, listOf(1))
        MediaAction.NEXT -> newer(17, listOf(3)); MediaAction.PREVIOUS -> newer(17, listOf(4))
        MediaAction.IPOD -> newer(18, listOf(0)); MediaAction.USB -> newer(18, listOf(1))
        // AUX is 2 and CD is 5, both in what the original sends and in what it reads.
        MediaAction.AUX -> newer(18, listOf(2)); MediaAction.BLUETOOTH -> newer(18, listOf(3))
        MediaAction.RADIO -> newer(18, listOf(4)); MediaAction.CD -> newer(18, listOf(5))
        MediaAction.FORWARD -> newer(17, listOf(7)); MediaAction.REWIND -> newer(17, listOf(8))
    }
    fun volume(value: Int): ByteArray { require(value in 0..MAX_VOLUME); return newer(21, listOf(value)) }
    fun radioMute(muted: Boolean) = newer(17, listOf(if (muted) 6 else 5))
    fun radioPreset(position: Int): ByteArray { require(position in 1..6); return newer(25, listOf(position)) }
    /** Offered by the original on the automatic bands only. */
    fun refreshStations(am: Boolean) = newer(25, listOf(if (am) 0 else 1))
    /** The units on the car's own displays. */
    fun units(metric: Boolean) = newer(33, listOf(0, if (metric) 0 else 1))
    /** Clears the EcoSense records in the head unit. */
    fun resetEcoSense() = newer(44, listOf(1, 1))
    fun nextRadioBand() = newer(26, listOf(1))
    fun storeRadioPreset(position: Int, whole: Int, fraction: Int): ByteArray {
        require(position in 1..6 && whole in 0..65535 && fraction in 0..99)
        // Original generator adds the 16-bit frequency as ONE number, unlike receive CRC.
        return newer(32, listOf(position, whole shr 8, whole and 255, 46, fraction), (32 + 5 + position + whole + 46 + fraction) and 255)
    }
    fun climate(switch: ClimateSwitch, enabled: Boolean) = newer(36, listOf(switch.selector, if (enabled) 1 else 0))
    fun fan(level: Int): ByteArray {
        require(level in 0..7)
        return newer(36, if (level == 0) listOf(5, 0) else listOf(2, level + 1))
    }
    fun vent(mode: Int): ByteArray { require(mode in 0..5); return newer(36, listOf(7, mode)) }
    fun temperature(celsius: Double): ByteArray {
        require(celsius in 17.0..32.0 && celsius * 2 == (celsius * 2).toInt().toDouble())
        val whole = celsius.toInt()
        return newer(38, listOf(whole shr 8, whole and 255, 46, if (celsius % 1.0 == 0.0) 0 else 5))
    }
}
