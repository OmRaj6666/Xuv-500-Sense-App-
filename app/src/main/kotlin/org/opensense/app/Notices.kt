package org.opensense.app

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import org.opensense.core.alerts.AlertKind
import org.opensense.core.alerts.CarAlert

/** Every notification about the car, in one place, so their sound, wording and buttons stay consistent. */
object Notices {
    private const val URGENT = "car-urgent"; private const val NORMAL = "car-alerts"; private const val QUIET = "car-quiet"
    const val SOS = "sos"
    fun allowed(context: Context) = (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
        manager(context).areNotificationsEnabled()
    fun manager(context: Context): NotificationManager = context.getSystemService(NotificationManager::class.java)
    fun channels(context: Context) = manager(context).createNotificationChannels(listOf(
        NotificationChannel(URGENT, "Tyres, engine and open doors while driving", NotificationManager.IMPORTANCE_HIGH),
        NotificationChannel(NORMAL, "Car alerts", NotificationManager.IMPORTANCE_DEFAULT),
        NotificationChannel(QUIET, "Quiet notes", NotificationManager.IMPORTANCE_LOW),
        NotificationChannel(SOS, "SOS", NotificationManager.IMPORTANCE_HIGH).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC; setSound(null, null) }))

    private const val GARAGES = "geo:0,0?q=car+repair"
    fun open(context: Context, route: String): PendingIntent = if (route.startsWith("geo:")) PendingIntent.getActivity(context, route.hashCode(), Intent(Intent.ACTION_VIEW, android.net.Uri.parse(route)), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) else PendingIntent.getActivity(context, route.hashCode(),
        Intent(context, MainActivity::class.java).setAction("open:$route").putExtra("route", route).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun action(label: String, intent: PendingIntent): Notification.Action = Notification.Action.Builder(null, label, intent).build()

    /** @param moving while driving, only what is urgent makes a sound. */
    fun alert(context: Context, alert: CarAlert, moving: Boolean) {
        val (route, label) = when (alert.kind) { AlertKind.TYRE -> "tyres" to "See tyres"; AlertKind.DOOR, AlertKind.LIGHTS -> "doors" to "See doors"; AlertKind.SERVICE -> "reminderadd" to "Add a reminder"; AlertKind.RANGE -> "car" to "Open"; AlertKind.SPEED -> "drive" to "Open"; AlertKind.HEALTH -> "healthproblem:${alert.key}" to if (alert.part == null) "Open" else "See it on the car" }
        val more = if (alert.kind != AlertKind.HEALTH) emptyList() else if (alert.stop || alert.key in setOf("health-engine", "health-airbag", "health-system")) listOf("Garages nearby" to GARAGES) else if (alert.key == "health-belt" || alert.key == "health-outside") emptyList() else listOf("Add a reminder" to "reminderadd")
        post(context, "alert", alert.key.hashCode(), alert.title, alert.detail, route, if (alert.urgent) URGENT else if (moving) QUIET else NORMAL, more + (label to route))
    }
    fun clearAlert(context: Context, key: String) = manager(context).cancel("alert", key.hashCode())
    fun fillUp(context: Context, km: Int) = post(context, "fill", 1, "Filled up?", "The range went up by $km km", "fueladd", NORMAL, listOf("Add fill-up" to "fueladd"))
    fun tripDone(context: Context, id: String, text: String) = post(context, "trip", 1, "Trip saved", text, "trip:$id", QUIET, emptyList())
    fun parked(context: Context) = post(context, "parked", 1, "Parked place saved", "Tap to find your way back", "find", QUIET, emptyList())
    fun notConnected(context: Context, reason: String) = post(context, "connection", 1, "Could not connect to your car", reason, "connect", NORMAL, listOf("Try again" to "connect"))
    fun clearNotConnected(context: Context) = manager(context).cancel("connection", 1)

    private fun post(context: Context, tag: String, id: Int, title: String, text: String, route: String, channel: String, buttons: List<Pair<String, String>>) {
        if (!allowed(context)) return
        channels(context)
        val note = Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_launcher_monochrome).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open(context, route)).setAutoCancel(true).setOnlyAlertOnce(true).setShowWhen(true)
        buttons.forEach { (label, target) -> note.addAction(action(label, open(context, target))) }
        try { manager(context).notify(tag, id, note.build()) } catch (_: SecurityException) { /* switched off meanwhile */ }
    }
}
