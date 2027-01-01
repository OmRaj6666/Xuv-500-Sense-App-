package org.opensense.core.protocol

import org.opensense.core.model.*

/**
 * Decodes real Type 1 Mahindra XUV500 W8 (Visteon `ED…EE`) telemetry frames
 * matching `com.visteon` 0.46 (reference commit `e70d288`) and verified against
 * SM-A356E hardware captures (`v1.4.0`, `v1.5.0`, `v1.6.0`):
 *   - `L01/01/1@21`  -> service code (`p[0]`)
 *   - `L01/02/1@21`  -> doors bitmask (`p[0]`)
 *   - `L01/05/17@21` = `00 00 00 10 00 00 00 D8 D8 19 1A 17 00 00 22 21 0A` -> temps `p[7..11]`, pressures `p[12..16]` (psi)
 *   - `L02/01/7@21`  = `00 00 00 01 BD 00 8F` -> wipers/park/lamps, range=445 km (confirmed), economy=14.3 km/L (confirmed)
 *   - `L02/03/2@21`  = `00 00`                -> live speed (`word(p, 0)` km/h)
 *   - `L03/01/8@21`  = `02 01 00 00 00 01 72 3C` -> fan=2, mode=1, econ=0, auto=0, ac=0->1, recirc=1, target=17.0°C, outside=20.0°C
 *   - `L04/01/5@21`  = `0A 01 02 03 D7`       -> FM 98.3 MHz (`word(p, 3)`), band/preset, or source
 *   - `L04/02/2@21`  = `01 09` / `01 02`      -> car volume (`p[1]`, 0..45)
 *   - `L04/03/N@21`  -> song title ASCII (`p.drop(1)`)
 */
object LegacyBlueSenseParser {
    private fun word(p: List<Int>, i: Int) = ((p[i] and 0xFF) shl 8) or (p[i + 1] and 0xFF)
    private fun flag(b: Int): Boolean? = when (b) { 1 -> true; 0 -> false; else -> null }
    private fun text(p: List<Int>) = p.takeWhile { it != 0 }.filter { it in 32..126 }.take(80).map(Int::toChar).joinToString("").trim().ifBlank { null }

    fun apply(frame: LegacyBlueSenseFrame, current: LiveVehicle): LiveVehicle {
        if (frame.messageType != LegacyBlueSense.TYPE_RESPONSE) return current
        val p = frame.payload
        return when {
            // Alerts: 1=service, 2=doors (exact com.visteon 0.46 function IDs).
            frame.featureId == LegacyBlueSense.FEATURE_ALERTS && frame.functionId == 0x01 && p.isNotEmpty() ->
                current.copy(service = p[0])

            frame.featureId == LegacyBlueSense.FEATURE_ALERTS && frame.functionId == 0x02 && p.isNotEmpty() ->
                current.copy(doors = p[0])

            // TPMS (17 bytes): temps at [7..11], pressures (psi) at [12..16].
            // Ignore 0 / out-of-range sentinels (e.g. parked FL/FR = 0 psi or temp = 0xD8 = 216).
            frame.featureId == LegacyBlueSense.FEATURE_ALERTS && frame.functionId == 0x05 && p.size >= 17 -> {
                val labels = listOf("Front left", "Front right", "Rear left", "Rear right", "Spare")
                val readings = labels.mapIndexed { i, label ->
                    val temp = p[7 + i].takeIf { it in 1..120 }?.toString()
                    val psi = p[12 + i].takeIf { it in 8..69 }?.toString()
                    TyreReading(label, psi, temp)
                }
                if (readings.any { it.pressure != null || it.temperature != null }) current.copy(tyres = readings) else current
            }

            // Vehicle telemetry: wipers, parkLamp, lamps, distance to empty (DTE), economy (x10).
            // Ignore range == 0 on ignition-off frames so a valid last-known DTE isn't overwritten with 0.
            frame.featureId == LegacyBlueSense.FEATURE_VEHICLE && frame.functionId == 0x01 && p.size >= 7 -> {
                val range = word(p, 3).takeIf { it in 1..1200 }
                val econTenths = word(p, 5).takeIf { it in 1..400 }
                val economy = econTenths?.let { "${it / 10}.${it % 10}" }
                current.copy(
                    wipers = p[0].takeIf { it in 0..1 } ?: current.wipers,
                    parkLamp = p[1].takeIf { it in 0..1 } ?: current.parkLamp,
                    lamps = p[2].takeIf { it in 0..1 } ?: current.lamps,
                    range = range ?: current.range,
                    economy = economy ?: current.economy,
                )
            }

            // Live vehicle speed stream (`L02/03/2@21`, observed 333x in one session).
            frame.featureId == LegacyBlueSense.FEATURE_VEHICLE && frame.functionId == 0x03 && p.size >= 2 -> {
                val speed = word(p, 0).takeIf { it in 0..240 }
                current.copy(speed = speed ?: current.speed)
            }

            // Climate status (exact com.visteon 0.46 layout, verified by user's AC & fan diff capture):
            //   p[0]=fan, p[1]=mode, p[2]=econ, p[3]=auto, p[4]=ac, p[5]=recirc,
            //   p[6]=target (0x72=114 -> 114*0.5 - 40 = 17.0°C), p[7]=outside (0x3C=60 -> 60-40 = 20.0°C).
            frame.featureId == LegacyBlueSense.FEATURE_CLIMATE && frame.functionId == 0x01 && p.size >= 8 -> {
                val old = current.climate ?: LiveClimate()
                val fanRaw = p[0].takeIf { it in 0..7 }
                val target = p[6].takeIf { it != 0 && it != 255 }?.let { it * 0.5 - 40.0 }?.takeIf { it in 14.0..35.0 }
                val outside = p[7].takeIf { it != 0 && it != 255 }?.let { it - 40.0 }?.takeIf { it in -20.0..65.0 }
                current.copy(
                    climate = old.copy(
                        fan = fanRaw?.let { it + 1 } ?: old.fan,
                        mode = p[1].takeIf { it in 1..5 } ?: old.mode,
                        econ = flag(p[2]) ?: old.econ,
                        auto = flag(p[3]) ?: old.auto,
                        ac = flag(p[4]) ?: old.ac,
                        recirculate = flag(p[5]) ?: old.recirculate,
                        target = target ?: old.target,
                        outside = outside ?: old.outside,
                    )
                )
            }

            // Audio source / FM tuner status (`L04/01/5@21 = 0A 01 02 03 D7` -> 98.3 MHz).
            // Clear stale FM station/band/preset when switching to a non-radio source so Drive view never shows wrong media.
            frame.featureId == LegacyBlueSense.FEATURE_AUDIO && frame.functionId == 0x01 && p.size >= 5 -> {
                val old = current.media ?: LiveMedia()
                val freq = word(p, 3).takeIf { it in 870..1085 }
                val station = freq?.let { "${it / 10}.${it % 10}" }
                val mappedSource = if (station != null) 4 else mapLegacySource(p[0])
                val isRadio = (mappedSource ?: old.source) == 4
                current.copy(
                    media = old.copy(
                        source = mappedSource ?: old.source,
                        radioBand = if (isRadio) p[1].takeIf { it in 0..7 } ?: old.radioBand else null,
                        preset = if (isRadio) p[2].takeIf { it in 1..6 } ?: old.preset else null,
                        station = if (isRadio) station ?: old.station else null,
                    )
                )
            }

            // Audio volume (`L04/02/2@21 = 01 09` -> 9, `01 02` -> 2, range 0..45).
            frame.featureId == LegacyBlueSense.FEATURE_AUDIO && frame.functionId == 0x02 && p.size >= 2 -> {
                val old = current.media ?: LiveMedia()
                val vol = p[1].takeIf { it in 0..LegacyBlueSense.MAX_VOLUME }
                current.copy(media = old.copy(volume = vol ?: old.volume))
            }

            // Song title (`L04/03/N@21`).
            frame.featureId == LegacyBlueSense.FEATURE_AUDIO && frame.functionId == 0x03 && p.size >= 2 -> {
                val old = current.media ?: LiveMedia()
                val title = text(p.drop(1))
                current.copy(media = old.copy(title = title))
            }

            else -> current
        }
    }

    /** Returns true when this response frame maps to a recognized com.visteon 0.46 reading (triggers ACK). */
    fun isKnown(frame: LegacyBlueSenseFrame): Boolean {
        if (frame.messageType != LegacyBlueSense.TYPE_RESPONSE) return false
        val n = frame.payload.size
        return when (frame.featureId) {
            LegacyBlueSense.FEATURE_ALERTS -> frame.functionId in setOf(1, 2, 4) && n >= 1 || frame.functionId == 5 && n >= 17
            LegacyBlueSense.FEATURE_VEHICLE -> frame.functionId == 1 && n >= 7 || frame.functionId == 3 && n >= 2
            LegacyBlueSense.FEATURE_CLIMATE -> frame.functionId == 1 && n >= 8
            LegacyBlueSense.FEATURE_AUDIO -> frame.functionId == 1 && n >= 5 || frame.functionId == 2 && n >= 2 || frame.functionId == 3 && n >= 2
            else -> false
        }
    }

    /** Maps com.visteon 0.46 source codes (4=Radio, 5=CD, 6=USB, 7=iPod, 8=BT, 9=AUX) or direct 0..5 codes. */
    private fun mapLegacySource(raw: Int): Int? = when (raw) {
        0, 1, 2, 3, 4, 5 -> raw
        6 -> 1 // USB
        7 -> 0 // iPod
        8 -> 3 // Bluetooth
        9 -> 2 // AUX
        else -> null
    }
}
