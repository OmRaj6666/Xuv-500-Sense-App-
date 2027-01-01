package org.opensense.core.model

import kotlin.math.abs
import kotlin.math.roundToInt

enum class HealthGroup(val label: String) { ENGINE("Engine"), BRAKES("Brakes"), SAFETY("Safety"), OTHER("Other") }
/** How a raw number can be understood. FAULT: a small code that stands still while all is well. */
enum class HealthKind { NUMBER, FAULT, PEDAL, STATE, BELT, GEAR }
/** What the 3D car can light up. */
enum class HealthPart { ENGINE, BATTERY, FUEL, FILTER, BRAKES }

/**
 * The readings of the original app's hidden test screen. [at] is the first byte in the unpacked answer, [bytes] how many.
 * Bytes 25 to 45 hold the vehicle number. They are left out here on purpose, so nothing in Xuv 500 Sense can read them.
 */
enum class HealthItem(val label: String, val group: HealthGroup, val kind: HealthKind, internal val at: Int, internal val bytes: Int = 1) {
    RPM("Engine speed", HealthGroup.ENGINE, HealthKind.NUMBER, 10, 2), TEMPERATURE("Temperature", HealthGroup.ENGINE, HealthKind.NUMBER, 6),
    OIL("Oil pressure", HealthGroup.ENGINE, HealthKind.FAULT, 19), GEAR("Gear", HealthGroup.ENGINE, HealthKind.GEAR, 4), SUGGESTED("Suggested gear", HealthGroup.ENGINE, HealthKind.GEAR, 50),
    ACCELERATOR("Accelerator", HealthGroup.ENGINE, HealthKind.PEDAL, 15), CLUTCH("Clutch", HealthGroup.ENGINE, HealthKind.PEDAL, 17), RUN_TIME("Engine on time", HealthGroup.ENGINE, HealthKind.STATE, 47, 2),
    ENGINE_LAMP("Engine lamp", HealthGroup.ENGINE, HealthKind.FAULT, 21), AIR_FILTER("Air filter", HealthGroup.ENGINE, HealthKind.FAULT, 135),
    BRAKE_PEDAL("Brake pedal", HealthGroup.BRAKES, HealthKind.PEDAL, 8), BRAKE_FLUID("Brake fluid", HealthGroup.BRAKES, HealthKind.FAULT, 71), BRAKE_WEAR("Pads", HealthGroup.BRAKES, HealthKind.FAULT, 81),
    VACUUM("Vacuum", HealthGroup.BRAKES, HealthKind.STATE, 79), ABS("ABS", HealthGroup.BRAKES, HealthKind.FAULT, 56), EBD("Brake balance", HealthGroup.BRAKES, HealthKind.FAULT, 58),
    ESC("Grip control", HealthGroup.BRAKES, HealthKind.FAULT, 54), HILL_HOLD("Hill hold", HealthGroup.BRAKES, HealthKind.STATE, 62), HILL_DESCENT("Hill descent", HealthGroup.BRAKES, HealthKind.STATE, 60),
    DRIVER_BELT("Driver’s belt", HealthGroup.SAFETY, HealthKind.BELT, 75), PASSENGER_BELT("Passenger’s belt", HealthGroup.SAFETY, HealthKind.STATE, 73), AIRBAG("Airbag lamp", HealthGroup.SAFETY, HealthKind.FAULT, 113),
    SYSTEM_LAMP("System lamp", HealthGroup.SAFETY, HealthKind.FAULT, 23), KEY_BATTERY("Key battery", HealthGroup.SAFETY, HealthKind.FAULT, 109), REMOTE_BATTERY("Remote battery", HealthGroup.SAFETY, HealthKind.FAULT, 95),
    KEY_OUTSIDE("Key", HealthGroup.SAFETY, HealthKind.FAULT, 111), STEERING_LOCK("Steering lock", HealthGroup.SAFETY, HealthKind.FAULT, 107), TORQUE("Torque control", HealthGroup.SAFETY, HealthKind.FAULT, 67),
    FUEL("Fuel", HealthGroup.OTHER, HealthKind.NUMBER, 143, 2), LOW_FUEL("Low fuel lamp", HealthGroup.OTHER, HealthKind.STATE, 146), WATER("Water in fuel", HealthGroup.OTHER, HealthKind.FAULT, 153),
    VOLTAGE("Battery", HealthGroup.OTHER, HealthKind.NUMBER, 105), CHARGE("Charge lamp", HealthGroup.OTHER, HealthKind.FAULT, 52), SERVICE("Service", HealthGroup.OTHER, HealthKind.STATE, 151),
    IGNITION("Ignition", HealthGroup.OTHER, HealthKind.STATE, 69), SPEED("Speed", HealthGroup.OTHER, HealthKind.STATE, 64, 2), DOORS("Doors", HealthGroup.OTHER, HealthKind.STATE, 77),
    ODOMETER("Odometer", HealthGroup.OTHER, HealthKind.NUMBER, 155, 3);
}

/**
 * One answer, as the plain numbers the car sent. Nothing here says what they mean; see [HealthView].
 * @param settled the engine has been running long enough for the lamp test at start-up to be over.
 * @param topSuggested the highest suggested gear seen in this session, to tell gears from "up" and "down" codes.
 */
data class LiveHealth(val raw: Map<HealthItem, Int>, val settled: Boolean = false, val topSuggested: Int = 0) {
    operator fun get(item: HealthItem) = raw[item]
    val running: Boolean get() = (raw[HealthItem.RPM] ?: 0) > 0
    companion object {
        const val ID = 60
        /** Payload length: the answer is 158 bytes with its three leading ones. */
        const val SIZE = 155
        /** All bits set means the car has no such reading. */
        fun read(payload: List<Int>): Map<HealthItem, Int> = buildMap { for (item in HealthItem.entries) {
            var value = 0; for (i in 0 until item.bytes) value = (value shl 8) or payload[item.at - 3 + i]
            if (value != (1 shl 8 * item.bytes) - 1) put(item, value) } }
    }
}

/** Turns a raw number into a real one. */
data class Scale(val times: Double, val plus: Double = 0.0) { fun of(raw: Int) = raw * times + plus }

/** What the compare screen has seen so far. */
data class HealthSeen(val low: Map<HealthItem, Int> = emptyMap(), val high: Map<HealthItem, Int> = emptyMap(), val last: LiveHealth? = null) {
    operator fun plus(now: LiveHealth): HealthSeen = if (!now.settled) this else HealthSeen(
        now.raw.mapValues { (k, v) -> minOf(low[k] ?: v, v) } + low.filterKeys { it !in now.raw }, now.raw.mapValues { (k, v) -> maxOf(high[k] ?: v, v) } + high.filterKeys { it !in now.raw }, now)
    fun moved(item: HealthItem) = low[item] != high[item]
    /** The accelerator was pressed, so whatever follows the engine speed has shown itself. */
    val revved: Boolean get() = (high[HealthItem.RPM] ?: 0) > (low[HealthItem.RPM] ?: 0) * 1.35
}

/** The meanings a number could have. They only become one when the user says it matches the dashboard. */
object HealthGuess {
    val ASKED = listOf(HealthItem.RPM, HealthItem.FUEL, HealthItem.TEMPERATURE, HealthItem.ODOMETER)
    fun options(item: HealthItem, seen: HealthSeen): List<Scale> { val raw = (if (item == HealthItem.RPM) seen.low[item] else seen.last?.get(item)) ?: return emptyList()
        return when (item) {
            // Idling, as the screen asks for.
            HealthItem.RPM -> listOf(1.0, .25, .5, .125, 10.0).map { Scale(it) }.filter { it.of(raw) in 550.0..1300.0 }
            // Only a warm engine tells the scales apart: these three never overlap between 78 and 100 degrees.
            HealthItem.TEMPERATURE -> listOf(Scale(1.0), Scale(1.0, -40.0), Scale(.75, -48.0)).filter { it.of(raw) in 78.0..100.0 }.take(1)
            // Per cent, litres of a 70 litre tank, and finer steps of both.
            HealthItem.FUEL -> listOf(100.0, 70.0, 1000.0, 700.0, 255.0).filter { raw <= it * 1.02 }.map { Scale(1 / it) }.distinctBy { fuel(it.of(raw)) }
            HealthItem.ODOMETER -> if (raw == 0) emptyList() else listOf(Scale(1.0), Scale(.1)).filter { it.of(raw) in 1.0..999_999.0 }
            else -> emptyList()
        } }
    /** The dashboard shows no volts, but with the engine running a 12 volt system can only be here. The ranges do not overlap. */
    fun volts(raw: Int?): Scale? = raw?.let { r -> listOf(Scale(.1), Scale(1.0), Scale(.0625), Scale(.08)).firstOrNull { it.of(r) in 13.0..14.95 } }
    fun fuel(share: Double) = when { share < .08 -> "Nearly empty"; share < .20 -> "Under a quarter"; share < .32 -> "About a quarter"; share < .44 -> "Under half"; share < .56 -> "About half"; share < .69 -> "Over half"; share < .82 -> "About three quarters"; else -> "Nearly full" }
}

/** What the car sends when all is well, kept after the user compared it with the dashboard. A missing scale means: not confirmed, so not shown and no alerts. */
data class HealthNormal(val codes: Map<HealthItem, Int> = emptyMap(), val scales: Map<HealthItem, Scale> = emptyMap(), val belt: Int? = null) {
    companion object {
        /** @param chosen the scale the user agreed to, for each question they answered with yes. */
        fun of(seen: HealthSeen, chosen: Map<HealthItem, Scale>, belt: Int? = null): HealthNormal {
            val now = seen.last ?: return HealthNormal()
            val volts = HealthGuess.volts(now[HealthItem.VOLTAGE])
            return HealthNormal(now.raw.filterKeys { item -> when (item.kind) {
                HealthKind.NUMBER, HealthKind.BELT -> false
                // A "code" that moved by itself, or could follow the engine speed, is a measurement and says nothing about faults.
                HealthKind.FAULT -> !seen.moved(item) && (item != HealthItem.OIL || seen.revved)
                else -> true
            } }.mapValues { (item, value) -> if (item.kind == HealthKind.PEDAL) seen.low[item] ?: value else value }, chosen + listOfNotNull(volts?.let { HealthItem.VOLTAGE to it }), belt)
        }
    }
}

enum class HealthState { GOOD, FAULT, UNKNOWN }

/** An answer read with what is known about this car. Null and UNKNOWN mean what they say; they are never shown as fine. */
class HealthView(val live: LiveHealth, val normal: HealthNormal) {
    private fun number(item: HealthItem) = normal.scales[item]?.let { s -> live[item]?.let(s::of) }
    val rpm: Int? get() = number(HealthItem.RPM)?.let { (it / 10).roundToInt() * 10 }?.takeIf { it in 0..7000 }
    val temperature: Int? get() = number(HealthItem.TEMPERATURE)?.roundToInt()?.takeIf { it in -40..150 }
    val volts: Double? get() = number(HealthItem.VOLTAGE)?.takeIf { it in 6.0..18.0 }
    val fuel: Double? get() = number(HealthItem.FUEL)?.coerceIn(0.0, 1.0)
    val odometer: Int? get() = number(HealthItem.ODOMETER)?.toInt()?.takeIf { it > 0 }
    /** Parked in neutral the car sent 0, so 1 to 6 can only be gears. */
    private val gears = normal.codes[HealthItem.GEAR] == 0
    val gear: Int? get() = live[HealthItem.GEAR]?.takeIf { gears && it in 0..6 }
    /** The gear the car would rather be in; only the next one up or down is believable. */
    val shiftTo: Int? get() = live[HealthItem.SUGGESTED]?.takeIf { s -> val g = gear ?: 0; g in 1..6 && s in 1..6 && abs(s - g) == 1 && live.topSuggested >= 3 }
    val beltOpen: Boolean? get() = normal.belt?.let { on -> live[HealthItem.DRIVER_BELT]?.let { it != on } }
    fun state(item: HealthItem): HealthState { val now = live[item]; val good = normal.codes[item]
        return if (item.kind != HealthKind.FAULT || now == null || good == null || !code(now) || !code(good)) HealthState.UNKNOWN else if (now == good) HealthState.GOOD else HealthState.FAULT }
    /** The worst of several, where unknown ones only count if nothing is known. */
    fun state(vararg items: HealthItem): HealthState = items.map { state(it) }.let { all -> when { HealthState.FAULT in all -> HealthState.FAULT; HealthState.GOOD in all -> HealthState.GOOD; else -> HealthState.UNKNOWN } }
    /** What the list says next to the raw number; null when it is not known. */
    fun words(item: HealthItem): String? = when (item.kind) {
        HealthKind.NUMBER -> when (item) { HealthItem.RPM -> rpm?.let { "%,d rpm".format(it) }; HealthItem.TEMPERATURE -> temperature?.let { "$it°" }; HealthItem.VOLTAGE -> volts?.let { "%.1f V".format(it) }
            HealthItem.FUEL -> fuel?.let { "${(it * 100).roundToInt()}%" }; HealthItem.ODOMETER -> odometer?.let { "%,d km".format(it) }; else -> null }
        HealthKind.FAULT -> when (state(item)) { HealthState.GOOD -> "Good"; HealthState.FAULT -> "Check"; HealthState.UNKNOWN -> null }
        HealthKind.PEDAL -> normal.codes[item]?.let { rest -> live[item]?.let { if (it <= rest) "Released" else "Pressed" } }
        HealthKind.GEAR -> if (item == HealthItem.GEAR) gear?.let { if (it == 0) "Neutral" else "$it" } else shiftTo?.toString() ?: if (gear != null && live[item] == 0) "None" else null
        HealthKind.BELT -> beltOpen?.let { if (it) "Open" else "Fastened" }
        HealthKind.STATE -> null
    }
    private companion object {
        /** Fault codes are small; 3 and 7 usually stand for "no signal". */
        fun code(value: Int) = value in 0..6 && value != 3
    }
}

/** Where the feature stands for this car. [answered] is null until it has been asked. */
data class HealthSetup(val answered: Boolean? = null, val normal: HealthNormal? = null, val on: Boolean = true) {
    /** Xuv 500 Sense asks the car by itself only after everything was compared. */
    val watching: Boolean get() = on && normal != null
}
