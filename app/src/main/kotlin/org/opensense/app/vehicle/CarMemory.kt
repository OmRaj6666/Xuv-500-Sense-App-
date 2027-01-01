package org.opensense.app.vehicle

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.opensense.core.model.*

/** What the car last said, so the app has something to show when you are away from it. */
data class LastSeen(val time: Long, val vehicle: LiveVehicle)
/** The car's own score at the end of a drive. */
data class EcoDrive(val time: Long, val eco: LiveEcoSense, val driver: String = "")

/** Kept in the app's private storage only. Holds readings, never identities, titles of songs or places. */
class CarMemory(context: Context) {
    private val saved = context.getSharedPreferences("car_memory", Context.MODE_PRIVATE)
    private val mutableSeen = MutableStateFlow(runCatching { decodeSeen(JSONObject(saved.getString("seen", null)!!)) }.getOrNull())
    val seen = mutableSeen.asStateFlow()
    private val mutableDrives = MutableStateFlow(runCatching { JSONArray(saved.getString("drives", "[]")).let { a -> (0 until a.length()).map { decodeDrive(a.getJSONObject(it)) } } }.getOrDefault(emptyList()))
    val drives = mutableDrives.asStateFlow()

    private val mutableStations = MutableStateFlow(runCatching { JSONObject(saved.getString("stations", "{}")!!).let { j -> j.keys().asSequence().associateWith { j.getString(it) } } }.getOrDefault(emptyMap()))
    /** The head unit only says which station is on now, so the six buttons fill in as they are used. Keys are band-preset. */
    val stations = mutableStations.asStateFlow()
    fun rememberStation(media: LiveMedia?) {
        val name = media?.station?.trim(); val preset = media?.preset; val band = media?.radioBand
        if (media?.onRadio != true || name.isNullOrEmpty() || name.length > 8 || band == null || preset !in 1..6 || mutableStations.value["$band-$preset"] == name) return
        mutableStations.value += "$band-$preset" to name
        saved.edit().putString("stations", JSONObject(mutableStations.value).toString()).apply()
    }

    fun remember(vehicle: LiveVehicle, time: Long) {
        if (vehicle.range == null && vehicle.economy == null && vehicle.doors == null && vehicle.tyres == null) return
        val before = mutableSeen.value?.vehicle
        // A reading that has not arrived yet in this session does not wipe the one from before.
        val keep = LiveVehicle(range = vehicle.range ?: before?.range, economy = vehicle.economy ?: before?.economy, doors = vehicle.doors ?: before?.doors,
            tyres = vehicle.tyres ?: before?.tyres, tyreAlerts = vehicle.tyreAlerts ?: before?.tyreAlerts, service = vehicle.service ?: before?.service, parkLamp = vehicle.parkLamp ?: before?.parkLamp)
        mutableSeen.value = LastSeen(time, keep)
        saved.edit().putString("seen", encode(mutableSeen.value!!).toString()).apply()
    }
    fun rememberDrive(eco: LiveEcoSense, time: Long, driver: String = "") {
        // Starting the engine and parking again is not a drive.
        if (eco.score == null || (eco.distanceKm ?: 0.0) <= 0.0 || mutableDrives.value.lastOrNull()?.eco == eco) return
        mutableDrives.value = (mutableDrives.value + EcoDrive(time, eco, driver)).takeLast(300)
        saved.edit().putString("drives", JSONArray(mutableDrives.value.map(::encode)).toString()).apply()
    }
    private val mutableHealth = MutableStateFlow(runCatching { decodeHealth(JSONObject(saved.getString("health", null)!!)) }.getOrDefault(HealthSetup()))
    /** Whether this car answers the question for its health, and what it sends when all is well. */
    val health = mutableHealth.asStateFlow()
    fun rememberHealth(change: (HealthSetup) -> HealthSetup) { val now = change(mutableHealth.value); if (now == mutableHealth.value) return
        mutableHealth.value = now; saved.edit().putString("health", encode(now).toString()).apply() }
    private fun encode(h: HealthSetup) = JSONObject().put("answered", h.answered).put("on", h.on).apply { h.normal?.let { n ->
        put("codes", JSONObject().apply { n.codes.forEach { (item, value) -> put(item.name, value) } }); put("scales", JSONObject().apply { n.scales.forEach { (item, s) -> put(item.name, JSONArray(listOf(s.times, s.plus))) } }); put("belt", n.belt) } }
    private fun decodeHealth(j: JSONObject): HealthSetup { fun <T> items(key: String, read: (JSONObject, String) -> T) = j.getJSONObject(key).let { o -> HealthItem.entries.filter { o.has(it.name) }.associateWith { read(o, it.name) } }
        return HealthSetup(if (j.has("answered")) j.getBoolean("answered") else null, if (j.has("codes")) HealthNormal(items("codes") { o, k -> o.getInt(k) }, items("scales") { o, k -> o.getJSONArray(k).let { Scale(it.getDouble(0), it.getDouble(1)) } }, j.int("belt")) else null, j.optBoolean("on", true)) }

    fun forget() { saved.edit().clear().apply(); mutableHealth.value = HealthSetup(); mutableSeen.value = null; mutableDrives.value = emptyList(); mutableStations.value = emptyMap() }

    private fun encode(s: LastSeen) = JSONObject().put("time", s.time).apply { with(s.vehicle) {
        put("range", range); put("economy", economy); put("doors", doors); put("service", service); put("lamp", parkLamp)
        tyreAlerts?.let { put("high", it.high); put("low", it.low); put("hot", it.hot) }
        tyres?.let { list -> put("tyres", JSONArray(list.map { JSONObject().put("at", it.position).put("p", it.pressure).put("t", it.temperature) })) }
    } }
    private fun JSONObject.int(key: String) = if (has(key)) getInt(key) else null
    private fun JSONObject.text(key: String) = if (has(key)) getString(key) else null
    private fun JSONObject.number(key: String) = if (has(key)) getDouble(key) else null
    private fun decodeSeen(j: JSONObject) = LastSeen(j.getLong("time"), LiveVehicle(range = j.int("range"), economy = j.text("economy"), doors = j.int("doors"), service = j.int("service"), parkLamp = j.int("lamp"),
        tyreAlerts = if (j.has("low")) TyreAlerts(j.getInt("high"), j.getInt("low"), j.getInt("hot")) else null,
        tyres = j.optJSONArray("tyres")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { TyreReading(it.getString("at"), it.text("p"), it.text("t")) } }))
    private fun encode(d: EcoDrive) = JSONObject().put("time", d.time).put("driver", d.driver).apply { with(d.eco) {
        put("score", score); put("economy", economy); put("km", distanceKm); put("max", maxSpeed); put("avg", averageSpeed); put("time_text", duration)
        put("accel", accelerationEvents); put("brake", brakingEvents); put("clutch", clutchEvents); put("gear", gearEvents); put("speeding", overspeedEvents)
    } }
    private fun decodeDrive(j: JSONObject) = EcoDrive(j.getLong("time"), LiveEcoSense(j.int("score"), j.number("economy"), j.number("km"), j.int("max"), j.int("avg"), j.text("time_text"),
        j.int("accel"), j.int("brake"), j.int("clutch"), j.int("gear"), j.int("speeding")), j.optString("driver"))
}
