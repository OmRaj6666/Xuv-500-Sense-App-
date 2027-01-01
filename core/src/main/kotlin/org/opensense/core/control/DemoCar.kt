package org.opensense.core.control

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.opensense.core.model.*
import org.opensense.core.protocol.ClimateSwitch
import org.opensense.core.protocol.MediaAction
import org.opensense.core.session.*

/** A pretend car that answers like the real one, so every screen can be tried at home. Its values are always labelled as a demo. */
class DemoCar : CarControls {
    private val mutable = MutableStateFlow(VehicleLinkState())
    val state = mutable.asStateFlow()
    private var station = 2
    fun start() { mutable.value = VehicleLinkState(VehicleLink.ACTIVE, SAMPLE, "Demo, sample values", received = 1284, celsius = true) }
    fun stop() { mutable.value = VehicleLinkState() }
    /** The first question for the car's health, as the real engine reports it. */
    fun health(ask: HealthAsk) { mutable.update { it.copy(health = ask) } }
    fun toggle(opening: Opening) = change { it.copy(doors = (it.doors ?: 0) xor opening.bit) }

    private fun change(edit: (LiveVehicle) -> LiveVehicle): CommandStatus {
        if (mutable.value.link != VehicleLink.ACTIVE) return CommandStatus.UNAVAILABLE
        mutable.value = mutable.value.copy(vehicle = edit(mutable.value.vehicle))
        return CommandStatus.QUEUED
    }
    private fun air(edit: (LiveClimate) -> LiveClimate) = change { it.copy(climate = edit(it.climate ?: LiveClimate())) }
    private fun sound(edit: (LiveMedia) -> LiveMedia) = change { it.copy(media = edit(it.media ?: LiveMedia())) }
    override fun climate(switch: ClimateSwitch, enabled: Boolean) = air { when (switch) {
        ClimateSwitch.AC -> it.copy(ac = enabled); ClimateSwitch.AUTO -> it.copy(auto = enabled); ClimateSwitch.ECON -> it.copy(econ = enabled)
        ClimateSwitch.RECIRCULATE -> it.copy(recirculate = enabled); ClimateSwitch.REAR -> it.copy(rear = enabled) } }
    override fun fan(level: Int) = air { it.copy(fan = level + 1) }
    override fun temperature(value: Double) = air { it.copy(target = value) }
    override fun vent(mode: Int) = air { it.copy(mode = mode) }
    override fun refreshStations() = sound { it }
    override fun units(metric: Boolean): CommandStatus { mutable.value = mutable.value.copy(celsius = metric); return CommandStatus.QUEUED }
    override fun resetEcoSense() = change { it.copy(ecoSense = null) }
    override fun volume(value: Int) = sound { it.copy(volume = value) }
    override fun radioMute(muted: Boolean) = sound { it.copy(playback = if (muted) 6 else 5) }
    override fun radioPreset(position: Int) = tune(position - 1)
    override fun nextRadioBand() = sound { it.copy(radioBand = if (it.radioBand == 1) 2 else 1) }
    override fun storeRadioPreset(position: Int) = sound { it.copy(preset = position) }
    private fun tune(index: Int): CommandStatus { station = index.mod(STATIONS.size); return sound { it.copy(station = STATIONS[station], preset = station + 1, playback = 5) } }
    override fun media(action: MediaAction): CommandStatus {
        val radio = mutable.value.vehicle.media?.onRadio == true
        fun from(code: Int) = sound { it.copy(source = code, playback = if (code == 4) 5 else 0, title = if (code == 4) null else "Sample track") }
        return when (action) {
            MediaAction.PLAY -> sound { it.copy(playback = 0) }; MediaAction.PAUSE -> sound { it.copy(playback = 1) }
            MediaAction.NEXT -> if (radio) tune(station + 1) else sound { it.copy(title = "Next sample track") }
            MediaAction.PREVIOUS -> if (radio) tune(station - 1) else sound { it.copy(title = "Sample track") }
            MediaAction.IPOD -> from(0); MediaAction.USB -> from(1); MediaAction.AUX -> from(2); MediaAction.BLUETOOTH -> from(3); MediaAction.RADIO -> from(4); MediaAction.CD -> from(5)
            MediaAction.FORWARD, MediaAction.REWIND -> sound { it.copy(playback = 0) }
        }
    }
    companion object {
        val STATIONS = listOf("91.1", "93.5", "98.3", "101.4", "104.0", "107.8")
        private val SAMPLE = LiveVehicle(range = 412, economy = "14.5", speed = 0, doors = 0, service = 0, lamps = 1, wipers = 0, parkLamp = 0,
            climate = LiveClimate(fan = 4, mode = 1, target = 22.0, outside = 31.0, ac = true, auto = false, econ = false, recirculate = true, rear = false),
            media = LiveMedia(source = 4, playback = 5, volume = 12, availableSources = setOf(0, 1, 2, 3, 4, 5), radioBand = 1, station = "98.3", preset = 3, presets = STATIONS.mapIndexed { i, name -> i + 1 to name }.toMap()),
            tyres = listOf(Triple("Front left", "33", "31"), Triple("Front right", "33", "31"), Triple("Rear left", "33", "32"), Triple("Rear right", "26", "36"), Triple("Spare", "32", "30")).map { TyreReading(it.first, it.second, it.third) },
            tyreAlerts = TyreAlerts(low = Wheel.REAR_RIGHT.bit), ignition = Ignition.ON,
            ecoSense = LiveEcoSense(82, 14.5, 23.0, 68, 34, "0:41", 3, 2, 0, 5, 0), health = health())
        private fun health() = LiveHealth(HealthItem.entries.associateWith { 0 } + mapOf(HealthItem.RPM to 820, HealthItem.TEMPERATURE to 128, HealthItem.OIL to 1, HealthItem.VACUUM to 72, HealthItem.RUN_TIME to 24,
            HealthItem.HILL_HOLD to 1, HealthItem.DRIVER_BELT to 1, HealthItem.PASSENGER_BELT to 1, HealthItem.VOLTAGE to 141, HealthItem.FUEL to 62, HealthItem.IGNITION to 4, HealthItem.ODOMETER to 84_210), settled = true)
        /** Compared beforehand, so the demo can show everything at once. */
        val NORMAL = HealthNormal(health().raw.filterKeys { it.kind != HealthKind.NUMBER && it.kind != HealthKind.BELT }, mapOf(HealthItem.RPM to Scale(1.0), HealthItem.TEMPERATURE to Scale(1.0, -40.0), HealthItem.FUEL to Scale(.01), HealthItem.ODOMETER to Scale(1.0), HealthItem.VOLTAGE to Scale(.1)), belt = 1)
    }
}
