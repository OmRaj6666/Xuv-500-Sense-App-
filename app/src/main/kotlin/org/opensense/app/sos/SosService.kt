package org.opensense.app.sos

import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.*
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.*
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.opensense.app.Notices
import org.opensense.app.R
import org.opensense.app.garage.TripService
import org.opensense.app.storage.GarageStore
import org.opensense.core.sos.*
import java.text.DateFormat
import java.util.Date

/** Asks chosen people for help by text message. Runs as a service so it carries on with the screen off. */
object Sos {
    internal val mutable = MutableStateFlow(SosState())
    val state = mutable.asStateFlow()
    fun canText(context: Context) = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) &&
        context.checkSelfPermission(android.Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
    /** @param only the phone number of the one person to tell, or null for everyone. */
    fun start(context: Context, practice: Boolean, only: String? = null) {
        if (state.value.active) return
        context.startForegroundService(Intent(context, SosService::class.java).setAction(SosService.START).putExtra("practice", practice).putExtra("only", only))
    }
    fun cancel(context: Context) = tell(context, SosService.CANCEL)
    fun sendNow(context: Context) = tell(context, SosService.NOW)
    fun safe(context: Context) = tell(context, SosService.SAFE)
    fun reset() { if (!state.value.active) mutable.value = SosState() }
    private fun tell(context: Context, action: String) { if (state.value.active) context.startService(Intent(context, SosService::class.java).setAction(action)) }
    fun clock(time: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(time))
    /** The same message in the phone's own messages app, for when this app may not send by itself. */
    fun compose(numbers: List<String>, text: String): Intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + numbers.joinToString(";") { Uri.encode(it) })).putExtra("sms_body", text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

class SosService : Service(), LocationListener {
    companion object {
        const val START = "START"; const val CANCEL = "CANCEL"; const val NOW = "NOW"; const val SAFE = "SAFE"
        private const val COUNTDOWN = 10; private const val NOTIFICATION = 7003
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var setup = SosSetup(); private var plate = ""
    private var skip = false
    /** The place in the last message that went out, and when. */
    private var told: SosPlace? = null; private var toldAt = 0L
    private var tones: ToneGenerator? = null
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> {
                // Android expects this within seconds, whatever happens next.
                if (!foreground()) { Sos.mutable.value = SosState(); stopSelf(); return START_NOT_STICKY }
                if (job == null) job = scope.launch { run(intent.getBooleanExtra("practice", false), intent.getStringExtra("only")) }
            }
            CANCEL -> if (Sos.state.value.phase == SosPhase.COUNTDOWN) finish(SosState())
            NOW -> skip = true
            SAFE -> safe()
            else -> if (job == null) stopSelf()
        }
        return START_NOT_STICKY
    }
    private suspend fun run(practice: Boolean, only: String?) {
        val data = GarageStore.get(this).snapshot(); setup = data.sos; plate = data.owner.registration
        val people = setup.contacts.filter { only == null || it.phone == only }
        if (people.isEmpty()) { finish(SosState()); return }
        Sos.mutable.value = SosState(SosPhase.COUNTDOWN, practice, COUNTDOWN, people.map { ContactStatus(it) })
        listen()
        for (left in COUNTDOWN downTo 1) {
            Sos.mutable.update { it.copy(secondsLeft = left) }; show(); alarm(left)
            repeat(10) { if (!skip) delay(100) }
            if (skip) break
        }
        val started = System.currentTimeMillis()
        told = Sos.state.value.place; toldAt = started
        Sos.mutable.update { it.copy(phase = SosPhase.RUNNING, secondsLeft = 0, startedAt = started) }
        people.indices.forEach { send(it, first()) }
        while (true) {
            show(); delay(1_000)
            val now = System.currentTimeMillis(); val state = Sos.state.value
            state.contacts.forEachIndexed { i, c ->
                if (c.delivery == Delivery.FAILED && c.tries < SosUpdates.MAX_TRIES && now - c.changedAt >= SosUpdates.RETRY_GAP) send(i, first())
            }
            val place = state.place
            if (place != null && (setup.autoResend || told == null) && SosUpdates.due(told, toldAt, state.startedAt, place, now)) {
                told = place; toldAt = now
                Sos.mutable.update { it.copy(updates = it.updates + 1) }
                state.contacts.forEachIndexed { i, c -> if (c.delivery == Delivery.SENT || c.delivery == Delivery.DELIVERED) text(i, SosMessages.moved(place, Sos::clock), quiet = true) }
            }
        }
    }
    private fun first() = SosMessages.first(setup, Sos.state.value.place, plate, Sos::clock)
    private fun mark(index: Int, delivery: Delivery, tried: Boolean = false) = Sos.mutable.update { s ->
        s.copy(contacts = s.contacts.mapIndexed { i, c -> if (i == index) c.copy(delivery = delivery, tries = c.tries + if (tried) 1 else 0, changedAt = System.currentTimeMillis()) else c })
    }
    private fun send(index: Int, body: String) { mark(index, Delivery.SENDING, tried = true); text(index, body, quiet = false) }
    /** @param quiet further messages do not change what the first one achieved. */
    private fun text(index: Int, body: String, quiet: Boolean) {
        val state = Sos.state.value
        if (state.practice) { if (!quiet) scope.launch { delay(900L + 500 * index); mark(index, Delivery.SENT); delay(900); mark(index, Delivery.DELIVERED) }; return }
        if (!Sos.canText(this)) { if (!quiet) mark(index, Delivery.FAILED); return }
        try {
            val messages = messages(); val parts = messages.divideMessage(body)
            fun report(what: String, part: Int) = if (quiet) null else PendingIntent.getBroadcast(this, index * 100 + part + if (what == "sent") 0 else 5_000,
                Intent(this, SosReceiver::class.java).setAction("$what:${state.startedAt}").putExtra("index", index).putExtra("last", part == parts.lastIndex).putExtra("run", state.startedAt),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            messages.sendMultipartTextMessage(state.contacts[index].contact.phone, null, parts, ArrayList(parts.indices.map { report("sent", it) }), ArrayList(parts.indices.map { report("delivered", it) }))
        } catch (_: Exception) { if (!quiet) mark(index, Delivery.FAILED) }
    }
    @Suppress("DEPRECATION") private fun messages(): SmsManager {
        val chosen = SubscriptionManager.getDefaultSmsSubscriptionId()
        if (Build.VERSION.SDK_INT >= 31) return getSystemService(SmsManager::class.java).let { if (chosen != SubscriptionManager.INVALID_SUBSCRIPTION_ID) it.createForSubscriptionId(chosen) else it }
        return if (chosen != SubscriptionManager.INVALID_SUBSCRIPTION_ID) SmsManager.getSmsManagerForSubscriptionId(chosen) else SmsManager.getDefault()
    }
    private fun safe() {
        val state = Sos.state.value
        if (state.phase != SosPhase.RUNNING) return
        state.contacts.forEachIndexed { i, c -> if (c.delivery == Delivery.SENT || c.delivery == Delivery.DELIVERED) text(i, SosMessages.safe(), quiet = true) }
        finish(state.copy(phase = SosPhase.SAFE))
    }
    private fun finish(end: SosState) {
        job?.cancel(); job = null
        Sos.mutable.value = end
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    @SuppressLint("MissingPermission") private fun listen() {
        if (!TripService.permitted(this)) { Sos.mutable.update { it.copy(searching = false) }; return }
        val manager = getSystemService(LocationManager::class.java)
        val providers = listOfNotNull(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null)
        for (provider in providers) runCatching {
            // The last known place is better than none, as long as it is recent; its time is in the message.
            manager.getLastKnownLocation(provider)?.takeIf { System.currentTimeMillis() - it.time < 5 * 60_000 }?.let(::onLocationChanged)
            if (manager.isProviderEnabled(provider)) manager.requestLocationUpdates(provider, 3_000L, 0f, this, Looper.getMainLooper())
        }
    }
    override fun onLocationChanged(location: Location) {
        if (!location.hasAccuracy()) return
        val next = SosPlace(location.latitude, location.longitude, location.accuracy, location.time)
        Sos.mutable.update { s ->
            val old = s.place
            // Keep a sharp fix for a while rather than swapping it for a vague newer one.
            if (old != null && (next.time < old.time || next.accuracy > old.accuracy * 2 && next.time - old.time < 30_000)) s else s.copy(place = next, searching = false)
        }
    }
    override fun onProviderDisabled(provider: String) {}
    override fun onProviderEnabled(provider: String) {}

    private fun alarm(left: Int) {
        runCatching { (tones ?: ToneGenerator(AudioManager.STREAM_ALARM, 80).also { tones = it }).startTone(ToneGenerator.TONE_PROP_BEEP, if (left <= 3) 350 else 140) }
        runCatching {
            @Suppress("DEPRECATION") val vibrator = if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator else getSystemService(Vibrator::class.java)
            vibrator.vibrate(VibrationEffect.createOneShot(if (left <= 3) 300 else 120, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
    private fun foreground(): Boolean {
        Notices.channels(this)
        val note = notification()
        val kinds = if (Build.VERSION.SDK_INT < 29) listOf(0) else listOfNotNull(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION.takeIf { TripService.permitted(this) }, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else 0)
        // Without location permission Android refuses a location service; a short one still gets the messages out.
        return kinds.any { kind -> runCatching { if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, note, kind) else startForeground(NOTIFICATION, note) }.isSuccess }
    }
    override fun onTimeout(startId: Int) { finish(Sos.state.value.copy(phase = SosPhase.SAFE)) }
    private fun show() { runCatching { Notices.manager(this).notify(NOTIFICATION, notification()) } }
    private fun notification(): Notification {
        val state = Sos.state.value
        fun button(label: String, action: String) = Notices.action(label, PendingIntent.getService(this, action.hashCode(), Intent(this, SosService::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        val counting = state.phase != SosPhase.RUNNING
        val title = (if (state.practice) "Practice: " else "") + if (counting) "SOS in ${state.secondsLeft}" else "SOS is running"
        val body = if (counting) "Messaging ${state.contacts.size.coerceAtLeast(1)} ${if (state.contacts.size == 1) "contact" else "contacts"} when this reaches zero" else "${state.reached} of ${state.contacts.size} reached"
        return Notification.Builder(this, Notices.SOS).setSmallIcon(R.drawable.ic_launcher_monochrome).setContentTitle(title).setContentText(body)
            .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true).setOnlyAlertOnce(true).setColor(0xFFC9372C.toInt())
            .setContentIntent(Notices.open(this, if (counting) "count" else "running"))
            .apply { if (counting) { addAction(button("Cancel", CANCEL)); addAction(button("Send now", NOW)) } else addAction(button("I’m safe", SAFE)) }.build()
    }
    override fun onDestroy() {
        runCatching { getSystemService(LocationManager::class.java).removeUpdates(this) }
        tones?.release(); scope.cancel()
        if (Sos.state.value.active) Sos.mutable.value = SosState()
        super.onDestroy()
    }
}

/** Hears from Android whether each text message left the phone and arrived. */
class SosReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val index = intent.getIntExtra("index", -1); val run = intent.getLongExtra("run", 0)
        val arrived = intent.action?.startsWith("delivered") == true
        val next = when { resultCode != Activity.RESULT_OK -> if (arrived) return else Delivery.FAILED; !intent.getBooleanExtra("last", false) -> return; arrived -> Delivery.DELIVERED; else -> Delivery.SENT }
        Sos.mutable.update { s ->
            if (s.startedAt != run || index !in s.contacts.indices) return@update s
            val now = s.contacts[index]
            // A late "sent" must not undo "delivered", nor hide that another part failed.
            if (next == Delivery.SENT && now.delivery != Delivery.SENDING) return@update s
            s.copy(contacts = s.contacts.mapIndexed { i, c -> if (i == index) c.copy(delivery = next, changedAt = System.currentTimeMillis()) else c })
        }
    }
}
