package org.opensense.core.alerts

import org.opensense.core.garage.HealthSwitches
import org.opensense.core.model.*
import java.util.Locale

/**
 * Problems found in the car's own test readings. Only what was compared with the dashboard once can raise anything,
 * and only while the engine runs: with the engine off, the oil and charge lamps are always lit.
 */
object HealthAlerts {
    /** The coolant of a healthy engine stays near 90 degrees. */
    const val TOO_HOT = 110
    /** With the engine running, less than this means the battery is not coping. */
    const val WEAK_VOLTS = 12.3
    private fun alert(key: String, part: HealthPart?, title: String, detail: String, stop: Boolean = false) = CarAlert("health-$key", AlertKind.HEALTH, title, detail, urgent = stop, part = part, stop = stop)

    fun of(health: HealthView, moving: Boolean, on: HealthSwitches): List<CarAlert> = buildList {
        if (!health.live.running || !health.live.settled) return@buildList
        fun bad(item: HealthItem) = health.state(item) == HealthState.FAULT
        // Worth stopping for: these have no switch.
        health.temperature?.let { if (it >= TOO_HOT) add(alert("hot", HealthPart.ENGINE, "Engine is too hot", "Stop when it is safe, switch off and let it cool. Do not open the coolant cap", stop = true)) }
        if (bad(HealthItem.OIL)) add(alert("oil", HealthPart.ENGINE, "Oil pressure is low", "Stop when it is safe and switch the engine off. Driving on can ruin it", stop = true))
        if (bad(HealthItem.BRAKE_FLUID)) add(alert("fluid", HealthPart.BRAKES, "Brake fluid is low", "Stop when it is safe. The brakes may not work well", stop = true))
        if (bad(HealthItem.CHARGE)) add(alert("charge", HealthPart.BATTERY, "Battery is not charging", "Switch off what you do not need and go to a garage. The car may stop", stop = true))
        // The rest can wait for the end of the drive.
        if (on.engine && bad(HealthItem.ENGINE_LAMP)) add(alert("engine", HealthPart.ENGINE, "Engine lamp is on", "Have it checked soon"))
        if (on.engine && bad(HealthItem.SYSTEM_LAMP)) add(alert("system", HealthPart.ENGINE, "System lamp is on", "Have it checked soon"))
        if (on.brakes && bad(HealthItem.BRAKE_WEAR)) add(alert("pads", HealthPart.BRAKES, "Brake pads are worn", "Book new pads before a long drive"))
        if (on.brakes && (bad(HealthItem.ABS) || bad(HealthItem.EBD))) add(alert("abs", HealthPart.BRAKES, "ABS needs a check", "The brakes work, but the wheels can lock. Leave more room"))
        if (on.brakes && bad(HealthItem.ESC)) add(alert("grip", HealthPart.BRAKES, "Grip control is not ready", "It is switched off, or it needs a check"))
        if (on.airbag && bad(HealthItem.AIRBAG)) add(alert("airbag", null, "Airbag lamp is on", "Have it checked before long"))
        health.volts?.let { if (on.battery && it < WEAK_VOLTS && !bad(HealthItem.CHARGE)) add(alert("weak", HealthPart.BATTERY, "Battery is weak", "%.1f volts with the engine on. Have it tested".format(Locale.ROOT, it))) }
        if (on.water && bad(HealthItem.WATER)) add(alert("water", HealthPart.FUEL, "Water in the fuel", "Have the fuel filter drained soon"))
        if (on.filter && bad(HealthItem.AIR_FILTER)) add(alert("filter", HealthPart.FILTER, "Air filter is blocked", "Clean or change it soon"))
        if (on.key && bad(HealthItem.KEY_OUTSIDE)) add(alert("outside", null, "The key left the car", "You cannot start the engine again without it"))
        if (on.key && (bad(HealthItem.KEY_BATTERY) || bad(HealthItem.REMOTE_BATTERY))) add(alert("key", null, "Key battery is low", "Change it soon"))
        if (on.belt && moving && health.beltOpen == true) add(alert("belt", null, "Your seat belt is open", "Fasten it when it is safe"))
    }
}
