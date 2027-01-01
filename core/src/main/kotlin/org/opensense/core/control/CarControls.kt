package org.opensense.core.control

import org.opensense.core.protocol.ClimateSwitch
import org.opensense.core.protocol.MediaAction
import org.opensense.core.session.CommandStatus

/** Everything the car can be asked to do. Answered by the real head unit or by the demo car. */
interface CarControls {
    fun climate(switch: ClimateSwitch, enabled: Boolean): CommandStatus
    /** 0 switches the fan off. */
    fun fan(level: Int): CommandStatus
    fun temperature(value: Double): CommandStatus
    fun vent(mode: Int): CommandStatus
    fun media(action: MediaAction): CommandStatus
    fun refreshStations(): CommandStatus
    fun units(metric: Boolean): CommandStatus
    fun resetEcoSense(): CommandStatus
    fun volume(value: Int): CommandStatus
    fun radioMute(muted: Boolean): CommandStatus
    fun radioPreset(position: Int): CommandStatus
    fun nextRadioBand(): CommandStatus
    fun storeRadioPreset(position: Int): CommandStatus
}
