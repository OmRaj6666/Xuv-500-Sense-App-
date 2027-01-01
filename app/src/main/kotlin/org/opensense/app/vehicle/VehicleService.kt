package org.opensense.app.vehicle

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChangedBy
import org.opensense.app.MainActivity
import org.opensense.app.R
import org.opensense.core.session.VehicleLink
import org.opensense.core.session.VehicleLinkState

/** Keeps the car connection alive while the screen is off or another app is open. Stops itself with the connection. */
class VehicleService : Service() {
    companion object {
        private const val CHANNEL = "vehicle-connection"
        private const val NOTIFICATION = 7002
        private const val DISCONNECT = "DISCONNECT"
        fun start(context: Context) {
            // Android can refuse a start from the background. The connection then lasts as long as the app does.
            runCatching { context.startForegroundService(Intent(context, VehicleService::class.java)) }
        }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching = false
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val hub = VehicleHub.get(this)
        if (intent?.action == DISCONNECT) { hub.disconnect(); if (!watching) stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Car connection", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val shown = try {
            val first = notification(hub.connection.state.value)
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            else startForeground(NOTIFICATION, first)
            true
        } catch (_: Exception) { false } // Bluetooth permission was withdrawn, or Android refused the start
        if (!shown) { stopSelf(); return START_NOT_STICKY }
        if (!watching) {
            watching = true
            scope.launch {
                hub.connection.state.distinctUntilChangedBy { Triple(it.link, it.message, it.vehicle.range) }.collect { state ->
                    if (state.inProgress) getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(state))
                    else { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
                }
            }
        }
        return START_NOT_STICKY
    }
    private fun notification(state: VehicleLinkState): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), flags)
        val stop = PendingIntent.getService(this, 3, Intent(this, VehicleService::class.java).setAction(DISCONNECT), flags)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(if (state.link == VehicleLink.ACTIVE) "Connected to your car" else "Connecting to your car")
            .setContentText(state.vehicle.range?.takeIf { state.link == VehicleLink.ACTIVE }?.let { "$it km left" } ?: state.message).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(Notification.Action.Builder(null, "Disconnect", stop).build()).build()
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
