package org.opensense.app.garage

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.*
import org.opensense.app.MainActivity
import org.opensense.app.R
import org.opensense.app.storage.GarageStore
import org.opensense.core.garage.Reminder

object ReminderScheduler {
    private const val CHANNEL = "garage-reminders"
    fun allowed(context: Context) = (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) && context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    private fun pending(context: Context, id: Int) = PendingIntent.getBroadcast(context, id,
        Intent(context, ReminderReceiver::class.java).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun schedule(context: Context, reminder: Reminder) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        alarm.cancel(pending(context, reminder.id))
        if (!reminder.done && !reminder.notified && reminder.hasDate) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
            maxOf(System.currentTimeMillis() + 1000, reminder.alertAt), pending(context, reminder.id))
    }
    fun cancel(context: Context, id: Int) { context.getSystemService(AlarmManager::class.java).cancel(pending(context, id)); context.getSystemService(NotificationManager::class.java).cancel("reminder", id) }
    private fun button(context: Context, id: Int, what: String, label: String) = Notification.Action.Builder(null, label, PendingIntent.getBroadcast(context, id,
        Intent(context, ReminderReceiver::class.java).setAction(what).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
    private fun due(r: Reminder) = listOfNotNull(if (r.hasDate) java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG).format(java.util.Date(r.dueAt)) else null,
        r.dueKm?.let { "at %,.0f km".format(it) }).joinToString(" or ")
    /** Distance reminders are checked whenever a new odometer reading is saved. */
    suspend fun checkDistance(context: Context) {
        val store = GarageStore.get(context); val data = store.snapshot()
        data.reminders.filter { !it.notified && it.dueByDistance(data.odometerKm) }.forEach { r ->
            if (data.warnings.reminders && post(context, r)) store.update { d -> d.copy(reminders = d.reminders.map { if (it.id == r.id) it.copy(notified = true) else it }) }
        }
    }
    fun post(context: Context, reminder: Reminder): Boolean {
        if (!allowed(context)) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Garage reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, reminder.id, Intent(context, MainActivity::class.java).setAction("open:reminders").putExtra("route", "reminders"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val public = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome).setContentTitle("Car reminder").build()
        val notification = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(reminder.title).setContentText(due(reminder)).setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(public).setAutoCancel(true)
            .addAction(button(context, reminder.id, "DONE", "Done")).addAction(button(context, reminder.id, "LATER", "Remind me tomorrow")).build()
        try { manager.notify("reminder", reminder.id, notification) } catch (_: SecurityException) { return false }
        return true
    }
}
private const val DAY = 86_400_000L
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val store = GarageStore.get(context)
                val data = store.snapshot(); val records = data.reminders
                val chosen = records.firstOrNull { it.id == intent.getIntExtra("id", -1) }
                if (intent.action == "DONE" || intent.action == "LATER") {
                    val changed = if (intent.action == "DONE") chosen?.copy(done = true, doneAt = System.currentTimeMillis())
                        else chosen?.copy(notified = false, dueAt = maxOf(chosen.dueAt, System.currentTimeMillis() + DAY), leadMillis = maxOf(0, chosen.dueAt - System.currentTimeMillis() - DAY))
                    if (changed != null && store.update { d -> d.copy(reminders = d.reminders.map { if (it.id == changed.id) changed else it }) }) { ReminderScheduler.cancel(context, changed.id); ReminderScheduler.schedule(context, changed) }
                } else if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) records.forEach { ReminderScheduler.schedule(context, it) }
                else records.firstOrNull { it.id == intent.getIntExtra("id", -1) && !it.done && !it.notified && it.alertAt <= System.currentTimeMillis() + 1000 }?.takeIf { data.warnings.reminders }?.let { reminder ->
                    if (ReminderScheduler.post(context, reminder)) store.update { data -> data.copy(reminders = data.reminders.map { if (it.id == reminder.id) it.copy(notified = true) else it }) }
                }
            } finally { result.finish() }
        }
    }
}
