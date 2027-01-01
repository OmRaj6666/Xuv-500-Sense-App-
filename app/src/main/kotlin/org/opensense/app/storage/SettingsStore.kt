package org.opensense.app.storage

import android.content.Context
import org.opensense.core.model.PressureUnit
import org.opensense.core.model.VehicleProfile

enum class Look { DARK, LIGHT, PHONE }

/** Preferences only. Never persists device identifiers, readings or location. */
class SettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("opensense_settings", Context.MODE_PRIVATE)
    var look: Look
        get() = Look.entries.find { it.name == preferences.getString("look", null) } ?: if (preferences.getBoolean("dark_theme", true)) Look.DARK else Look.LIGHT
        set(value) { preferences.edit().putString("look", value.name).apply() }
    var welcomed: Boolean
        get() = preferences.getBoolean("welcomed", false)
        set(value) { preferences.edit().putBoolean("welcomed", value).apply() }
    var pressureUnit: PressureUnit
        get() = PressureUnit.entries.find { it.name == preferences.getString("pressure_unit", null) } ?: PressureUnit.PSI
        set(value) { preferences.edit().putString("pressure_unit", value.name).apply() }
    /** Whose EcoSense scores are being collected. Stays on this phone. */
    var driver: String
        get() = preferences.getString("driver", null).orEmpty()
        set(value) { preferences.edit().putString("driver", value).apply() }
    /** Warnings the user does not want to see again today. Tomorrow they are back. */
    var hiddenToday: Set<String>
        get() = if (preferences.getLong("hidden_day", 0) == today()) preferences.getStringSet("hidden", null).orEmpty().toSet() else emptySet()
        set(value) { preferences.edit().putLong("hidden_day", today()).putStringSet("hidden", value).apply() }
    private fun today() = java.time.LocalDate.now().toEpochDay()
    /** Save the parked place when the phone leaves the car. Needs location "all the time", so it is off until asked for. */
    var autoPark: Boolean
        get() = preferences.getBoolean("auto_park", false)
        set(value) { preferences.edit().putBoolean("auto_park", value).apply() }
    var shareDiagnostics: Boolean
        get() = preferences.getBoolean("share_diagnostics", false)
        set(value) { preferences.edit().putBoolean("share_diagnostics", value).apply() }
    /** Connect whenever this phone joins the car. */
    var autoConnect: Boolean
        get() = preferences.getBoolean("auto_connect", true)
        set(value) { preferences.edit().putBoolean("auto_connect", value).apply() }
    /** Preferred music streaming app package name (e.g. Spotify, YouTube Music). */
    var streamingApp: String
        get() = preferences.getString("streaming_app", null).orEmpty()
        set(value) { preferences.edit().putString("streaming_app", value).apply() }
    /** Switch the car head unit to Bluetooth audio automatically when launching a streaming app while connected. */
    var autoBtAudio: Boolean
        get() = preferences.getBoolean("auto_bt_audio", true)
        set(value) { preferences.edit().putBoolean("auto_bt_audio", value).apply() }
    /** BlueSense protocol mode: AUTO probes both New Age and Type 1 Legacy; LEGACY connects secure-first with ED...EE. */
    var protocolMode: org.opensense.core.session.ProtocolMode
        get() = org.opensense.core.session.ProtocolMode.entries.find { it.name == preferences.getString("protocol_mode", null) } ?: org.opensense.core.session.ProtocolMode.AUTO
        set(value) { preferences.edit().putString("protocol_mode", value.name).apply() }
    /** Random, resettable, unrelated to the phone or vehicle. Created only once sharing is on. */
    val installId: String
        get() = preferences.getString("install_id", null) ?: java.util.UUID.randomUUID().toString().also { preferences.edit().putString("install_id", it).apply() }
    fun resetInstallId() { preferences.edit().remove("install_id").apply() }
    var profile: VehicleProfile?
        get() = runCatching {
            val saved = (preferences.getString("variant", "") ?: "").removePrefix("Type 1 ")
            VehicleProfile(saved)
        }.getOrNull()
        set(value) {
            preferences.edit().remove("family").putString("variant", value?.variant).apply()
        }
}
