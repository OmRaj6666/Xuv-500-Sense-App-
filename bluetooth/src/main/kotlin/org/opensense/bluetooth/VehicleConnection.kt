package org.opensense.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.opensense.core.diagnostics.DiagnosticLog
import org.opensense.core.session.*
import java.util.UUID

data class PairedHeadUnit(val id: String, val name: String)

/** Android's side of the connection: paired devices and Classic RFCOMM sockets. Device IDs are never persisted or logged. */
class VehicleConnection(context: Context, scope: CoroutineScope, log: DiagnosticLog, report: (String) -> Unit = {}, preferSecure: () -> Boolean = { false }, protocolMode: () -> ProtocolMode = { ProtocolMode.AUTO }) {
    private val context = context.applicationContext
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    /** Controls and state. Connect through this class so the device is checked first. */
    val engine = VehicleEngine(scope, log, ::canConnect, { Log.i("OpenSenseBluetooth", it); report(it) }, protocolMode = protocolMode, preferSecure = preferSecure, now = SystemClock::elapsedRealtime)
    val state get() = engine.state
    private val mutableDevices = MutableStateFlow<List<PairedHeadUnit>>(emptyList())
    val devices = mutableDevices.asStateFlow()
    private val paired = mutableMapOf<String, BluetoothDevice>()
    private var target: BluetoothDevice? = null
    fun canConnect() = HeadUnits.permitted(context)

    @SuppressLint("MissingPermission")
    @Synchronized fun refreshPaired() {
        if (engine.running) return
        paired.clear(); mutableDevices.value = emptyList()
        if (!canConnect()) { engine.fail("Allow Nearby devices permission to list paired head units."); return }
        try {
            // The car first, so it is not lost among headphones and watches.
            adapter?.bondedDevices.orEmpty().sortedWith(compareBy({ !HeadUnits.isHeadUnit(context, it) }, { it.name.orEmpty() })).take(50)
                .forEachIndexed { i, device -> paired["paired-$i"] = device }
            mutableDevices.value = paired.map { (id, device) -> PairedHeadUnit(id, device.name?.take(80)?.filter { !it.isISOControl() } ?: "Paired device") }
        } catch (_: SecurityException) { engine.fail("Bluetooth permission was revoked.") }
    }
    @Synchronized fun connect(id: String) {
        disconnect()
        if (!canConnect()) { engine.fail("Allow Nearby devices permission, then try again."); return }
        val device = paired[id] ?: run { engine.fail("Refresh paired devices and select your head unit."); return }
        target = device
        engine.connect(BluetoothHeadUnit(context, device), automatic = false)
    }
    /** @return true if this started a connection; false if one is already running or not allowed. */
    @Synchronized fun connectAutomatically(device: BluetoothDevice): Boolean {
        if (device == target) engine.carReturned()
        if (engine.running || !canConnect()) return false
        target = device
        engine.connect(BluetoothHeadUnit(context, device), automatic = true)
        return true
    }
    @Synchronized fun headUnitLeft(device: BluetoothDevice) { if (device == target) engine.carLeft() }
    @Synchronized fun disconnect() { target = null; engine.disconnect() }
}

private class BluetoothHeadUnit(private val context: Context, private val device: BluetoothDevice) : HeadUnit {
    private val adapter: BluetoothAdapter? get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    @SuppressLint("MissingPermission")
    override fun socket(fallback: Boolean): HeadUnitSocket? {
        // Scanning makes connections slow and unreliable. Needs a separate permission, so failing is fine.
        runCatching { adapter?.cancelDiscovery() }
        // Never a fixed channel number: that can open some other service of the car, which connects but stays silent.
        // The original app has code for channel 1 too, but abandons that connection without using it.
        return Rfcomm(if (fallback) device.createRfcommSocketToServiceRecord(SPP) else device.createInsecureRfcommSocketToServiceRecord(SPP))
    }
    @SuppressLint("MissingPermission")
    override fun isNearby() = adapter?.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothAdapter.STATE_CONNECTED

    private class Rfcomm(private val socket: BluetoothSocket) : HeadUnitSocket {
        override val input get() = socket.inputStream
        override val output get() = socket.outputStream
        @SuppressLint("MissingPermission") override fun connect() = socket.connect()
        override fun close() = socket.close()
    }
    private companion object { val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb") }
}
