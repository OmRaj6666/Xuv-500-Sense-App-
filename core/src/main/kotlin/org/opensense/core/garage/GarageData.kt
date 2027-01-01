package org.opensense.core.garage

import org.opensense.core.sos.SosSetup
import kotlin.math.*

data class FuelEntry(val id: String, val time: Long, val odometerKm: Double, val litres: Double,
    val costMinor: Long, val fullTank: Boolean, val note: String = "") {
    init { require(odometerKm.isFinite() && odometerKm >= 0 && litres.isFinite() && litres > 0 && litres <= 200 && costMinor in 0..100000000) }
}
data class FuelInterval(val from: String, val to: String, val distance: Double, val litres: Double) {
    val kmPerLitre: Double get() = distance / litres
}
object FuelMath {
    /** Full-to-full: include partial fills AFTER the starting full tank, including the ending fill. */
    fun intervals(entries: List<FuelEntry>): List<FuelInterval> {
        val sorted = entries.sortedBy { it.odometerKm }
        val result = mutableListOf<FuelInterval>()
        var anchor: FuelEntry? = null; var litres = 0.0
        sorted.forEach { entry ->
            if (anchor != null) litres += entry.litres
            if (entry.fullTank) {
                anchor?.let { start -> if (entry.odometerKm > start.odometerKm && litres > 0)
                    result += FuelInterval(start.id, entry.id, entry.odometerKm - start.odometerKm, litres) }
                anchor = entry; litres = 0.0
            }
        }
        return result
    }
}
/** Due on a date, at an odometer reading, or whichever of the two comes first. */
data class Reminder(val id: Int, val title: String, val dueAt: Long, val leadMillis: Long = 0, val done: Boolean = false, val notified: Boolean = false,
    val dueKm: Double? = null, val doneAt: Long? = null) {
    init { require(id > 0 && title.isNotBlank() && title.length <= 120 && dueAt >= 0 && leadMillis >= 0 && (dueAt > 0 || dueKm != null) && (dueKm == null || dueKm.isFinite() && dueKm > 0)) }
    val hasDate get() = dueAt > 0
    val alertAt get() = dueAt - leadMillis
    /** Distance has no calendar, so its notice is a fixed number of kilometres. */
    fun dueByDistance(odometer: Double?) = !done && dueKm != null && odometer != null && odometer >= dueKm - KM_NOTICE
    companion object { const val KM_NOTICE = 500.0 }
}
data class ParkedPlace(val latitude: Double, val longitude: Double, val accuracy: Float, val time: Long, val note: String = "")
/** A place worth finding again. */
data class SavedPlace(val name: String, val latitude: Double, val longitude: Double)
data class GarageDocument(val id: String, val name: String, val uri: String, val mime: String, val manual: Boolean = false)
data class OwnerRecord(val name: String = "", val phone: String = "", val email: String = "", val registration: String = "",
    val insurance: String = "", val policy: String = "", val assistanceName: String = "", val assistancePhone: String = "", val notes: String = "",
    val details: Map<String, String> = emptyMap())
/** Which findings of Car health may speak up. What is worth stopping for always does. */
data class HealthSwitches(val engine: Boolean = true, val brakes: Boolean = true, val airbag: Boolean = true, val battery: Boolean = true, val water: Boolean = true,
    val filter: Boolean = true, val key: Boolean = true, val belt: Boolean = false, val shift: Boolean = true)
data class WarningPreferences(val doors: Boolean = true, val service: Boolean = true, val brake: Boolean = true, val tyres: Boolean = true,
    val lowRangeKm: Int = 50, val speedLimitKmh: Int = 80, val tyrePsi: Int = 28, val range: Boolean = true, val trips: Boolean = true,
    val parked: Boolean = true, val fillUp: Boolean = true, val reminders: Boolean = true, val connection: Boolean = false, val speed: Boolean = false,
    val health: HealthSwitches = HealthSwitches()) {
    val on: Int get() = listOf(tyres, range, doors, service, trips, parked, fillUp, reminders, connection, speed).count { it }
}
data class TrackPoint(val latitude: Double, val longitude: Double, val elapsedMillis: Long, val accuracy: Float)
data class TripRecord(val id: String, val startedAt: Long, val endedAt: Long, val distanceMetres: Double, val maxKmh: Double,
    val movingMillis: Long, val harshBrakes: Int, val points: List<TrackPoint>, val interrupted: Boolean = false)
data class GarageData(val fuel: List<FuelEntry> = emptyList(), val reminders: List<Reminder> = emptyList(), val trips: List<TripRecord> = emptyList(),
    val parked: ParkedPlace? = null, val documents: List<GarageDocument> = emptyList(), val owner: OwnerRecord = OwnerRecord(),
    val warnings: WarningPreferences = WarningPreferences(), val sos: SosSetup = SosSetup(), val places: List<SavedPlace> = emptyList()) {
    /** From the last fill-up: the head unit does not send the odometer. */
    val odometerKm: Double? get() = fuel.maxOfOrNull { it.odometerKm }
}

/** GPS estimates, separate from original head-unit EcoSense scores. No invented efficiency score. */
class TripAccumulator {
    private val trace = mutableListOf<TrackPoint>()
    private var last: TrackPoint? = null
    var distanceMetres = 0.0; private set
    var maxKmh = 0.0; private set
    var movingMillis = 0L; private set
    var harshBrakes = 0; private set
    private var lastSpeed = 0.0
    val points: List<TrackPoint> get() = trace.toList()
    fun add(point: TrackPoint): Boolean {
        if (!point.latitude.isFinite() || !point.longitude.isFinite() || point.latitude !in -90.0..90.0 || point.longitude !in -180.0..180.0 || !point.accuracy.isFinite() || point.accuracy !in 0f..50f) return false
        val previous = last
        if (previous != null) {
            val dt = point.elapsedMillis - previous.elapsedMillis
            if (dt <= 0) return false
            val distance = metres(previous.latitude, previous.longitude, point.latitude, point.longitude)
            val speed = distance / (dt / 1000.0)
            if (speed > 60) return false // reject implausible jumps, do not join across them
            if (dt > 30000) { last = point; lastSpeed = 0.0; trace += point; return true }
            val threshold = max(4.0, min(previous.accuracy, point.accuracy).toDouble() * .35)
            if (distance >= threshold) {
                distanceMetres += distance; maxKmh = max(maxKmh, speed * 3.6)
                if (speed > 1.5) movingMillis += dt
                if (dt in 1000..5000 && lastSpeed > 5 && (speed - lastSpeed) / (dt / 1000.0) < -3.0) harshBrakes++
                lastSpeed = speed
            } else lastSpeed = 0.0
        }
        last = point
        if (trace.size >= 10000) { val reduced = trace.filterIndexed { index, _ -> index % 2 == 0 }; trace.clear(); trace.addAll(reduced) }
        trace += point
        return true
    }
    companion object {
        fun metres(a: Double, b: Double, c: Double, d: Double): Double {
            val lat = Math.toRadians(c - a); val lon = Math.toRadians(d - b)
            val h = sin(lat / 2).pow(2) + cos(Math.toRadians(a)) * cos(Math.toRadians(c)) * sin(lon / 2).pow(2)
            return 6371000 * 2 * atan2(sqrt(h.coerceIn(0.0, 1.0)), sqrt((1 - h).coerceIn(0.0, 1.0)))
        }
    }
}
