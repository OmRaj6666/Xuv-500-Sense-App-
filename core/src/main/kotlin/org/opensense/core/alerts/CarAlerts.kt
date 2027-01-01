package org.opensense.core.alerts

import org.opensense.core.garage.WarningPreferences
import org.opensense.core.model.*

enum class AlertKind { TYRE, RANGE, SPEED, DOOR, LIGHTS, SERVICE, HEALTH }
/** @param urgent worth a sound even while driving. @param stop the car should not be driven on. */
data class CarAlert(val key: String, val kind: AlertKind, val title: String, val detail: String, val urgent: Boolean = false, val wheel: Wheel? = null, val opening: Opening? = null,
    val part: HealthPart? = null, val stop: Boolean = false)

/** What needs attention, most serious first. Only from readings that have arrived; a missing reading is never treated as fine or as a fault. */
object CarAlerts {
    fun of(v: LiveVehicle, limits: WarningPreferences, unit: PressureUnit = PressureUnit.PSI, normal: HealthNormal? = null): List<CarAlert> = buildList {
        val health = v.health?.let { live -> normal?.let { HealthAlerts.of(HealthView(live, it), v.moving, limits.health) } }.orEmpty()
        addAll(health.filter { it.stop })
        if (limits.tyres) for (wheel in Wheel.entries) tyre(v, wheel, limits.tyrePsi, unit)?.let(::add)
        if (limits.doors) v.open.orEmpty().forEach { add(CarAlert("door-${it.name}", AlertKind.DOOR, "${it.label} open", if (v.moving) "Stop and close it" else "Close it before driving", urgent = v.moving, opening = it)) }
        if (limits.speed && (v.speed ?: 0) > limits.speedLimitKmh) add(CarAlert("speed", AlertKind.SPEED, "Over ${limits.speedLimitKmh} km/h", "Your own limit", urgent = true))
        val range = v.range
        if (limits.range && range != null && range <= limits.lowRangeKm) add(CarAlert("range", AlertKind.RANGE, "$range km left", "Below your limit of ${limits.lowRangeKm} km"))
        if (limits.doors && v.ignition == Ignition.ACCESSORY && v.parkLamp == 1) add(CarAlert("lights", AlertKind.LIGHTS, "Park lamps are on", "The engine is off"))
        if (limits.service && (v.service ?: 0) >= 1) add(CarAlert("service", AlertKind.SERVICE, "Service is due", "The car is asking for a service"))
        addAll(health.filter { !it.stop })
    }
    private fun tyre(v: LiveVehicle, wheel: Wheel, limit: Int, unit: PressureUnit): CarAlert? {
        val psi = v.tyre(wheel)?.psi; val flags = v.tyreAlerts ?: TyreAlerts()
        val reading = psi?.let { "${unit.show(it)} ${unit.label}" }
        val below = psi?.let { own -> Wheel.entries.filter { it != wheel && it != Wheel.SPARE }.mapNotNull { v.tyre(it)?.psi }.sorted().let { if (it.size < 2) null else it[it.size / 2] - own } }
        fun alert(state: String, detail: String) = CarAlert("tyre-${wheel.name}", AlertKind.TYRE, "${wheel.label} tyre is $state", detail, urgent = true, wheel = wheel)
        return when {
            flags.hot and wheel.bit != 0 -> alert("hot", listOfNotNull(v.tyre(wheel)?.temperature?.let { "$it °C" }, reading).joinToString().ifEmpty { "Stop when it’s safe and let it cool" })
            flags.low and wheel.bit != 0 || psi != null && psi <= limit || below != null && below >= MUCH_LOWER ->
                alert("low", listOfNotNull(reading, below?.takeIf { it >= 1 }?.let { "${unit.show(it)} below the others" }).joinToString().ifEmpty { "Check it before driving on" })
            flags.high and wheel.bit != 0 -> alert("too full", reading ?: "Let some air out when it is cold")
            else -> null
        }
    }
    /** psi below the middle of the other wheels. */
    const val MUCH_LOWER = 5.0
}

/**
 * Decides when an alert deserves a notification: once per problem, and not again until it has stayed
 * away for a while, so a reading that hovers around its limit cannot keep buzzing.
 */
class AlertTracker(private val delayed: Map<AlertKind, Long> = mapOf(AlertKind.DOOR to 10_000L, AlertKind.LIGHTS to 60_000L, AlertKind.SPEED to 3_000L, AlertKind.HEALTH to 10_000L), private val stopDelay: Long = 4_000, private val clearAfter: Long = 60_000) {
    data class Change(val raise: List<CarAlert> = emptyList(), val update: List<CarAlert> = emptyList(), val clear: List<String> = emptyList())
    private class Entry(var alert: CarAlert, val since: Long) { var raised = false; var gone: Long? = null }
    private val entries = LinkedHashMap<String, Entry>()
    fun update(alerts: List<CarAlert>, now: Long): Change {
        val raise = mutableListOf<CarAlert>(); val update = mutableListOf<CarAlert>(); val clear = mutableListOf<String>()
        for (alert in alerts) {
            val entry = entries.getOrPut(alert.key) { Entry(alert, now) }
            entry.gone = null
            if (!entry.raised) { if (now - entry.since >= (if (alert.stop) stopDelay else delayed[alert.kind] ?: 0)) { entry.raised = true; raise += alert } }
            else if (entry.alert != alert) update += alert
            entry.alert = alert
        }
        val present = alerts.mapTo(HashSet()) { it.key }
        entries.entries.removeAll { (key, entry) ->
            if (key in present) return@removeAll false
            if (!entry.raised) return@removeAll true
            val gone = entry.gone ?: now.also { entry.gone = it; clear += key }
            now - gone >= clearAfter
        }
        return Change(raise, update, clear)
    }
}
