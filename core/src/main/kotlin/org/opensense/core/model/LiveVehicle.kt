package org.opensense.core.model

import java.util.Locale

/** Null means not received/unsupported. Never populate these values from simulation. */
data class LiveClimate(val fan: Int? = null, val mode: Int? = null, val target: Double? = null,
    val outside: Double? = null, val ac: Boolean? = null, val auto: Boolean? = null,
    val econ: Boolean? = null, val recirculate: Boolean? = null, val rear: Boolean? = null) {
    /** 0 is off, 7 the strongest. The head unit counts from 1, as the original app's slider shows. */
    val fanLevel: Int? get() = fan?.let { (it - 1).coerceIn(0, 7) }
    val hasStatus: Boolean get() = fan in 0..8 || ac != null || auto != null || target != null
}
data class LiveMedia(val source: Int? = null, val playback: Int? = null, val volume: Int? = null,
    val title: String? = null, val availableSources: Set<Int> = emptySet(), val radioBand: Int? = null, val station: String? = null, val preset: Int? = null,
    /** The six stored stations of the present band. */
    val presets: Map<Int, String> = emptyMap()) {
    /** Only these can run through a track. */
    val seekable: Boolean get() = source == 0 || source == 1 || source == 5
    val onRadio: Boolean get() = source == 4
    /** 0 playing, 1 paused; on the radio 5 sounding, 6 muted. The same numbers the original app sends. */
    val playing: Boolean? get() = when (playback) { 0, 5 -> true; 1, 6 -> false; else -> null }
}
/** Bits of [LiveVehicle.doors], in the order the original app draws them. */
enum class Opening(val bit: Int, val label: String) {
    TAILGATE(1, "Tailgate"), BONNET(2, "Bonnet"), FRONT_LEFT(4, "Front left door"),
    FRONT_RIGHT(8, "Front right door"), REAR_LEFT(16, "Rear left door"), REAR_RIGHT(32, "Rear right door");
    companion object { fun of(code: Int) = entries.filter { code and it.bit != 0 } }
}
/** Bits of each [TyreAlerts] field. Note that the right rear comes before the left. */
enum class Wheel(val bit: Int, val label: String) {
    FRONT_LEFT(1, "Front left"), FRONT_RIGHT(2, "Front right"), REAR_RIGHT(4, "Rear right"), REAR_LEFT(8, "Rear left"), SPARE(16, "Spare")
}
/** Warnings raised by the car itself, so the app needs no pressure limits of its own. */
data class TyreAlerts(val high: Int = 0, val low: Int = 0, val hot: Int = 0) {
    val any: Boolean get() = high or low or hot != 0
    fun concerns(wheel: Wheel) = (high or low or hot) and wheel.bit != 0
}
/** Air directions, by the code the head unit uses. */
enum class Airflow(val code: Int, val label: String) {
    FACE(1, "Face"), FACE_FEET(2, "Face and feet"), FEET(3, "Feet"), FEET_SCREEN(4, "Feet and windscreen"), SCREEN(5, "Windscreen");
    companion object { fun of(code: Int?) = entries.find { it.code == code } }
}
enum class Ignition { ACCESSORY, ON }
data class TyreReading(val position: String, val pressure: String?, val temperature: String?) {
    /** The head unit does not name its unit, but the three it can use never overlap for a car tyre. */
    val psi: Double? get() = pressure?.toDoubleOrNull()?.let { when (it) { in .7..5.5 -> it * PSI_PER_BAR; in 70.0..550.0 -> it / 100 * PSI_PER_BAR; in 8.0..69.0 -> it; else -> null } }
    val celsius: Double? get() = temperature?.toDoubleOrNull()
}
enum class PressureUnit(val label: String) {
    PSI("psi"), BAR("bar"), KPA("kPa");
    fun show(psi: Double) = when (this) { PSI -> "%.0f".format(Locale.ROOT, psi); BAR -> "%.1f".format(Locale.ROOT, psi / PSI_PER_BAR); KPA -> "%.0f".format(Locale.ROOT, psi / PSI_PER_BAR * 100) }
}
private const val PSI_PER_BAR = 14.5038
data class LiveEcoSense(val score: Int?, val economy: Double?, val distanceKm: Double?, val maxSpeed: Int?, val averageSpeed: Int?,
    val duration: String?, val accelerationEvents: Int?, val brakingEvents: Int?, val clutchEvents: Int?, val gearEvents: Int?, val overspeedEvents: Int?)
data class LiveVehicle(val range: Int? = null, val economy: String? = null, val speed: Int? = null,
    val doors: Int? = null, val service: Int? = null,
    val lamps: Int? = null, val wipers: Int? = null, val parkLamp: Int? = null,
    val climate: LiveClimate? = null, val media: LiveMedia? = null,
    val tyres: List<TyreReading>? = null, val ecoSense: LiveEcoSense? = null,
    val tyreAlerts: TyreAlerts? = null, val ignition: Ignition? = null, val health: LiveHealth? = null) {
    /** Null until the head unit has reported on the doors at all. */
    val open: List<Opening>? get() = doors?.let(Opening::of)
    fun tyre(wheel: Wheel) = tyres?.firstOrNull { it.position == wheel.label }
    val moving: Boolean get() = (speed ?: 0) >= 5
}
