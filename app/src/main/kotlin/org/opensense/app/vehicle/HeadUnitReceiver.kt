package org.opensense.app.vehicle

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.*
import org.opensense.app.Notices
import org.opensense.app.garage.PhoneLocation
import org.opensense.app.storage.GarageStore
import org.opensense.core.garage.ParkedPlace

private const val MOST_MILLIS = 9_000L

/** Android sends this protected broadcast when the phone joins or leaves the car for calls, even if the app is closed. */
class HeadUnitReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED) return
        val device = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        if (device == null) return
        when (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)) {
            BluetoothProfile.STATE_CONNECTED -> VehicleHub.get(context).carArrived(device)
            BluetoothProfile.STATE_DISCONNECTED -> {
                val hub = VehicleHub.get(context)
                hub.carLeft(device)
                if (hub.store.autoPark && hub.isCar(device)) savePlace(context)
            }
        }
    }
    /** The phone just left the car, so this is where the car stands. Android gives a broadcast about ten seconds. */
    private fun savePlace(context: Context) {
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val fix = withTimeoutOrNull(MOST_MILLIS) { PhoneLocation.current(context) } ?: return@launch
                val store = GarageStore.get(context)
                if (store.update { it.copy(parked = ParkedPlace(fix.latitude, fix.longitude, fix.accuracy, System.currentTimeMillis())) } && store.snapshot().warnings.parked) Notices.parked(context)
            } finally { result.finish() }
        }
    }
}
