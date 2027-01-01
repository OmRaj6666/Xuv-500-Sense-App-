package org.opensense.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** Finds the car among devices already connected for calls, including 2011–2021 XUV500 / BlueSense head-unit names. */
object HeadUnits {
    private val KEYWORDS = listOf("XUV500", "XUV 500", "MAHINDRA", "BLUESENSE")

    fun permitted(context: Context) = Build.VERSION.SDK_INT < 31 ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Pure name check so paired-device pickers and connectBest() can match synchronously. */
    fun isHeadUnitName(raw: String?): Boolean {
        val name = raw?.trim()?.uppercase().orEmpty()
        return name.isNotEmpty() && KEYWORDS.any { it in name }
    }

    /** A name is a hint about which device to try, not proof of what it is. */
    @SuppressLint("MissingPermission")
    fun isHeadUnit(context: Context, device: BluetoothDevice): Boolean = permitted(context) &&
        try { isHeadUnitName(device.name) } catch (_: SecurityException) { false }

    /** Calls [found] once, on the main thread, if a head unit is connected for calls right now. */
    @SuppressLint("MissingPermission")
    fun findConnected(context: Context, found: (BluetoothDevice) -> Unit) {
        if (!permitted(context)) return
        val app = context.applicationContext
        val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        try {
            adapter.getProfileProxy(app, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    val car = try { proxy.connectedDevices.firstOrNull { isHeadUnit(app, it) } } catch (_: SecurityException) { null }
                    adapter.closeProfileProxy(profile, proxy)
                    car?.let(found)
                }
                override fun onServiceDisconnected(profile: Int) {}
            }, BluetoothProfile.HEADSET)
        } catch (_: SecurityException) { /* permission revoked */ }
    }
}
