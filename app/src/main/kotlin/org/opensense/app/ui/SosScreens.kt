package org.opensense.app.ui

import androidx.compose.foundation.border
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.opensense.app.OpenSenseViewModel
import org.opensense.app.sos.Sos
import org.opensense.core.sos.*

private const val AMBULANCE = "108"; private const val EMERGENCY = "112"

@Composable private fun Face(name: String, size: Dp, dim: Boolean = false, modifier: Modifier = Modifier) = Box(modifier.size(size).alpha(if (dim) .4f else 1f).background(C.raised, CircleShape), Alignment.Center) { Txt(name.take(1).uppercase(), size = (size.value * .36f).toInt(), weight = Bold) }

@Composable internal fun SosScreen(model: OpenSenseViewModel) {
    val data by model.garage.data.collectAsStateWithLifecycle(); val people = data.sos.contacts; val nav = LocalNav.current; val context = LocalContext.current; val room = LocalRoom.current; val state by Sos.state.collectAsStateWithLifecycle()
    var only by rememberSaveable { mutableIntStateOf(-1) }; val one = people.getOrNull(only)
    // Asked before it matters, on the setup page; here only as a last chance.
    // Never hand this on as ::go. Compose takes that for unchanged and would keep an old choice of people.
    fun go() { if (people.isEmpty()) nav.go("sosset") else if (state.active) nav.go("running") else if (Sos.canText(context)) runCatching { Sos.start(context, false, one?.phone) }.onFailure { model.said.tryEmit("Android stopped the SOS. Call 112.") } else {
        val chosen = if (one != null) listOf(one) else people
        if (!context.tryStart(Sos.compose(chosen.map { it.phone }, SosMessages.first(data.sos, null, data.owner.registration, Sos::clock).replace(Regex("My phone can't find.*"), "I'll send my location next.")))) model.said.tryEmit("No messages app is available. Call 112.") } }
    val people2: @Composable (Modifier) -> Unit = { m -> if (people.isEmpty()) Btn("Choose who gets your message", m.fillMaxWidth(), Kind.SOFT, Ic.PLUS) { nav.go("sosset") } else Row(m.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) { people.forEachIndexed { i, p -> Column(Modifier.widthIn(max = 72.dp).tap(label = "Only ${p.name}") { only = if (only == i) -1 else i }.semantics { selected = one == null || only == i }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Face(p.name, 52.dp, one != null && only != i); Txt(p.name, size = 14, color = if (one != null && only != i) C.faint else C.ink, max = 1) } } }
        if (people.size > 1) Txt(if (one != null) "Only ${one.name}" else "Everyone", Modifier.tap { only = if (one != null) -1 else 0 }.heightIn(min = 56.dp).wrapContentHeight().padding(horizontal = 4.dp), 15, Bold, C.ice) } }
    val calls: @Composable () -> Unit = { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("Ambulance $AMBULANCE", Modifier.weight(1f), Kind.SOFT, Ic.PHONE, size = 15) { if (!context.dial(AMBULANCE)) model.said.tryEmit("This device has no dialer.") }; Btn("Emergency $EMERGENCY", Modifier.weight(1f), Kind.SOFT, Ic.PHONE, size = 15) { if (!context.dial(EMERGENCY)) model.said.tryEmit("This device has no dialer.") } } }
    if (room.window == org.opensense.car3d.Window.PHONE_SIDEWAYS) Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f).fillMaxHeight()) { RoundBtn(Ic.BACK, "Back", size = 56.dp, back = C.card) { nav.back() } }
        HoldButton(minOf(232.dp, room.height - 40.dp)) { go() }
        Column(Modifier.width(260.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { Txt("Sends your location to", color = C.muted); people2(Modifier); Btn("Ambulance $AMBULANCE", Modifier.fillMaxWidth(), Kind.SOFT, Ic.PHONE) { context.dial(AMBULANCE) }; Btn("Emergency $EMERGENCY", Modifier.fillMaxWidth(), Kind.SOFT, Ic.PHONE) { context.dial(EMERGENCY) }; Btn("Set up", Modifier.fillMaxWidth(), Kind.BARE, height = 48.dp) { nav.go("sosset") } }
    } else Page("", panel = 400.dp, right = { Btn("Set up", kind = Kind.CARD, height = 48.dp) { nav.go("sosset") } }) {
        CarGap(room.height * .22f)
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 26.dp), Arrangement.spacedBy(24.dp), Alignment.CenterHorizontally) { HoldButton(minOf(272.dp, room.height * .34f)) { go() }; people2(Modifier); calls() }
    }
}
/** Held rather than tapped, so it cannot go off in a pocket. A screen reader's double tap counts as held. */
@Composable private fun HoldButton(size: Dp, go: () -> Unit) { val c = C; var held by remember { mutableStateOf(false) }; var early by remember { mutableStateOf(false) }; val latest by rememberUpdatedState(go); val touch = LocalHapticFeedback.current
    val ring by animateFloatAsState(if (held) 1f else 0f, if (held) tween(2_000, easing = LinearEasing) else tween(200), label = "hold"); val press by animateFloatAsState(if (held) .96f else 1f, label = "press")
    // Counted on the clock and not on the animation, which the phone may have switched off.
    LaunchedEffect(held) { if (held) { touch.performHapticFeedback(HapticFeedbackType.LongPress); kotlinx.coroutines.delay(2_000); held = false; touch.performHapticFeedback(HapticFeedbackType.LongPress); latest() } }
    Box(Modifier.size(size).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); held = true; waitForUpOrCancellation(); early = held; held = false } }.semantics(true) { role = Role.Button; contentDescription = "SOS. Hold for two seconds"; onClick("Start SOS") { latest(); true } }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val w = 6.dp.toPx(); val box = Size(this.size.width - w, this.size.height - w); val at = androidx.compose.ui.geometry.Offset(w / 2, w / 2); drawArc(c.line, 0f, 360f, false, at, box, style = Stroke(w)); if (ring > 0) drawArc(c.red, -90f, 360f * ring, false, at, box, style = Stroke(w, cap = StrokeCap.Round)) }
        Column(Modifier.size(size * .85f).graphicsLayer { scaleX = press; scaleY = press }.background(c.alarm, CircleShape), Arrangement.Center, Alignment.CenterHorizontally) { Txt("SOS", size = (size.value * .2f).toInt(), weight = Bold, color = Color.White, line = 1.05f); Txt(if (early && !held) "Too short. Hold for 2 seconds" else "Hold for 2 seconds", size = 15, color = Color.White) }
    }
}

@Composable internal fun CountdownScreen() { val state by Sos.state.collectAsStateWithLifecycle(); val context = LocalContext.current; val room = LocalRoom.current
    // Only the large button ends it: an accidental swipe must not cancel a call for help.
    BackHandler {}
    val level by animateFloatAsState(state.secondsLeft / 10f, tween(1_000, easing = LinearEasing), label = "level"); val who = names(state.contacts.map { it.contact.name })
    Box(Modifier.fillMaxSize().background(Color(0xFF5E1712))) { Box(Modifier.fillMaxWidth().fillMaxHeight(level.coerceIn(0f, 1f)).align(Alignment.BottomCenter).background(Color(0xFFA92B22)))
        val number: @Composable (Modifier) -> Unit = { m -> Column(m, Arrangement.Center, Alignment.CenterHorizontally) { if (state.practice) Txt("Practice: nothing is sent", size = 17, weight = Bold, color = Color.White)
            Big("${state.secondsLeft}", (minOf(room.height.value * .4f, room.width.value * .8f)).toInt(), color = Color.White, line = 1f, max = 1); Txt("$who will get\nyour location in ${state.secondsLeft} seconds", Modifier.padding(horizontal = 24.dp).semantics { liveRegion = LiveRegionMode.Assertive }, 20, color = Color.White, line = 1.4f, align = TextAlign.Center) } }
        val keys: @Composable (Modifier) -> Unit = { m -> Column(m, Arrangement.spacedBy(10.dp, Alignment.Bottom)) { Box(Modifier.fillMaxWidth().height(112.dp).tap(RoundedCornerShape(40.dp)) { Sos.cancel(context) }.background(Color.White), Alignment.Center) { Txt("Cancel", size = 30, weight = Bold, color = Color(0xFF14181A)) }; Btn("Send now", Modifier.fillMaxWidth(), Kind.BARE, height = 60.dp, size = 19, color = Color.White) { Sos.sendNow(context) } } }
        if (room.beside) Row(Modifier.fillMaxSize().padding(20.dp), verticalAlignment = Alignment.CenterVertically) { number(Modifier.weight(1f)); keys(Modifier.width(340.dp)) } else Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(bottom = 26.dp)) { number(Modifier.weight(1f).fillMaxWidth()); keys(Modifier.fillMaxWidth()) }
    }
}

@Composable internal fun RunningScreen(model: OpenSenseViewModel) { val s by Sos.state.collectAsStateWithLifecycle(); val context = LocalContext.current; val nav = LocalNav.current; val data by model.garage.data.collectAsStateWithLifecycle()
    val over = s.phase == SosPhase.SAFE; val first = s.contacts.firstOrNull()?.contact
    LaunchedEffect(s.phase) { if (s.phase == SosPhase.IDLE) nav.go("car") }
    DisposableEffect(Unit) { onDispose { Sos.reset() } }
    Page(top = {}, panel = 420.dp) {
        Column(Modifier.padding(horizontal = 24.dp).padding(top = 34.dp), Arrangement.spacedBy(10.dp)) {
            if (s.practice) Txt("Practice: nothing was really sent", weight = Bold, color = C.ice)
            Big(when { over -> "Glad you’re safe"; s.reached == 0 -> "Sending your\nmessage"; else -> "${numeral(s.reached)} ${if (s.reached == 1) "person" else "people"}\n${if (s.place != null) if (s.reached == 1) "knows where you are" else "know where you are" else if (s.reached == 1) "knows you need help" else "know you need help"}" }, 38, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, line = 1.1f)
            if (over && s.reached > 0) Txt("Everyone who got your message is told you’re safe.", color = C.muted)
        }
        Column(Modifier.padding(horizontal = 24.dp).padding(top = 28.dp)) {
            val row: @Composable (String, String, String, Color, Boolean) -> Unit = { time, title, note, color, last -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) { Txt(time, Modifier.width(52.dp).padding(top = 2.dp), 14, color = C.muted)
                Column(Modifier.width(20.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.padding(top = 5.dp).size(12.dp).background(color, CircleShape)); if (!last) Box(Modifier.padding(top = 4.dp).width(1.5.dp).weight(1f).background(C.line)) }
                Column(Modifier.weight(1f).padding(bottom = 16.dp)) { Txt(title, size = 17, line = 1.35f); if (note.isNotEmpty()) Txt(note, size = 14, color = C.muted) } } }
            row(s.place?.time?.clock() ?: "Now", s.place?.let { "Location found, within ${it.accuracy.toInt()} metres" } ?: if (s.searching) "Finding your location" else "Location is off for Xuv 500 Sense", if (s.place == null) "The message went out without it" else "", if (s.place == null) C.amber else C.ink, false)
            s.contacts.forEach { c -> val n = c.contact.name; val (t, d, color) = when (c.delivery) { Delivery.DELIVERED -> Triple("$n has your message", "Delivered", C.ice); Delivery.SENT -> Triple("Message to $n is sent", "Not confirmed yet", C.ice); Delivery.FAILED -> Triple("$n can’t be reached", if (c.tries < SosUpdates.MAX_TRIES) "Not sent. Trying again in a few seconds." else "Not sent. Call instead.", C.amber); else -> Triple("Sending to $n", "", C.muted) }
                row(if (c.changedAt > 0) c.changedAt.clock() else "", t, d, color, over && c == s.contacts.last()) }
            if (!over) row("Next", if (data.sos.autoResend) "A new location goes out if you move 200 m" else "No further messages", if (s.updates > 0) "${count(s.updates, "update")} sent so far" else "", C.line, true)
        }
        Push()
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 26.dp), Arrangement.spacedBy(10.dp)) {
            if (over) Btn("Back to my car", Modifier.fillMaxWidth(), height = 62.dp) { nav.go("car") } else {
                Btn("Call ambulance $AMBULANCE", Modifier.fillMaxWidth(), Kind.RED, Ic.PHONE, 84.dp, 22) { if (!context.dial(AMBULANCE)) model.said.tryEmit("This device has no dialer.") }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { first?.let { p -> Btn("Call ${p.name}", Modifier.weight(1f), Kind.SOFT, Ic.PHONE, 64.dp) { context.dial(p.phone) } }; Btn("I’m safe", Modifier.weight(1f), icon = Ic.CHECK, height = 64.dp) { Sos.safe(context) } }
                Txt("$AMBULANCE opens in the dialer. You press call.", Modifier.fillMaxWidth().padding(top = 4.dp), 14, color = C.muted, align = TextAlign.Center)
            }
        }
    }
}

@Composable internal fun SosSetupScreen(model: OpenSenseViewModel) { val data by model.garage.data.collectAsStateWithLifecycle(); val sos = data.sos; val context = LocalContext.current; val nav = LocalNav.current
    fun save(change: SosSetup.() -> SosSetup) = model.save({ it.copy(sos = it.sos.change()) })
    var adding by remember { mutableStateOf<Pair<String, String>?>(null) }; var removing by remember { mutableStateOf<SosContact?>(null) }; var able by remember { mutableStateOf(Sos.canText(context)) }
    val allow = rememberAsk(android.Manifest.permission.SEND_SMS, *LOCATION, *NOTIFY) { able = Sos.canText(context); if (!able) model.said.tryEmit("Without SMS, Xuv 500 Sense opens your messages app instead.") }
    // Android's own contact chooser hands over one number; the app never sees the address book.
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> r.data?.data?.let { uri -> runCatching { context.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { if (it.moveToFirst()) adding = (it.getString(0).orEmpty().take(40)) to it.getString(1).orEmpty() } } } }
    fun add() { if (runCatching { pick.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }.isFailure) adding = "" to "" }
    Page("SOS setup", panel = 420.dp) {
        val flat = LocalRoom.current.flat
        Flow {
            Column(Modifier.padding(bottom = 14.dp), Arrangement.spacedBy(8.dp)) { Txt("This is what they will receive.", color = C.muted)
                Column(Modifier.widthIn(max = 320.dp).fillMaxWidth().background(C.raised, RoundedCornerShape(24.dp, 24.dp, 24.dp, 6.dp)).padding(horizontal = 18.dp, vertical = 10.dp)) { var text by remember { mutableStateOf(sos.message) }; LaunchedEffect(text) { if (text != sos.message) { kotlinx.coroutines.delay(600); save { copy(message = text) } } }
                    BasicTextField(text, { text = it.take(100) }, Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics { contentDescription = "Your message" }, textStyle = textStyle(16, Bold, line = 1.4f), cursorBrush = SolidColor(C.ice)); Txt("maps.google.com/…", color = C.ice, line = 1.4f); Txt("Within 12 m, 18:42" + if (sos.includePlate && data.owner.registration.isNotBlank()) "\nCar: ${data.owner.registration}" else "", line = 1.4f) } }
            if (!able) Btn("Let Xuv 500 Sense send the message by itself", Modifier.fillMaxWidth().padding(bottom = 14.dp), Kind.SOFT, Ic.MSG, 48.dp, 15, onClick = allow)
            Column(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(8.dp)) { Txt(if (sos.contacts.isEmpty()) "Choose up to five people" else "Goes to", color = C.muted)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
                    sos.contacts.forEach { p -> Column(Modifier.weight(1f).tap(label = "Show ${p.name}") { removing = p }.padding(vertical = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Face(p.name, 48.dp); Txt(p.name, size = 14, max = 1) } }
                    if (sos.contacts.size < SosSetup.MAX_CONTACTS) Column(Modifier.weight(1f).tap(label = "Add someone") { add() }.padding(vertical = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Box(Modifier.size(48.dp).border(1.5.dp, C.ice, CircleShape), Alignment.Center) { Glyph(Ic.PLUS, 20.dp, C.ice) }; Txt("Add", size = 14, weight = Bold, color = C.ice, max = 1) }
                    repeat((3 - sos.contacts.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) } } }
            Column { Line(); ToggleRow("Include my number plate", sos.includePlate && data.owner.registration.isNotBlank(), if (data.owner.registration.isBlank()) "Add it under Owner and car first" else "", 16, enabled = data.owner.registration.isNotBlank()) { save { copy(includePlate = it) } } }
            Column { Line(); ToggleRow("Send again if I move", sos.autoResend, "Every 200 m for 30 minutes. SMS rates apply.", 16) { save { copy(autoResend = it) } } }
            Txt("SOS does not start by itself after a crash. You start it, and $EMERGENCY always works.", Modifier.padding(top = 8.dp), 14, color = C.muted, line = 1.4f)
        }
        Btn("Practise without sending", Modifier.padding(horizontal = 24.dp).padding(top = 8.dp, bottom = if (flat) 12.dp else 20.dp).fillMaxWidth(), height = 52.dp, enabled = sos.contacts.isNotEmpty()) { runCatching { Sos.start(context, true) }.onFailure { model.said.tryEmit("Android stopped the practice. Try again.") } }
    }
    adding?.let { (n, p) -> var name by remember(n, p) { mutableStateOf(n) }; var phone by remember(n, p) { mutableStateOf(p) }; val good = name.isNotBlank() && SosContact.validPhone(phone.trim()) && sos.contacts.none { it.phone == phone.trim() }
        androidx.compose.material3.AlertDialog({ adding = null }, { androidx.compose.material3.TextButton({ adding = null; save { copy(contacts = (contacts + SosContact(name.trim(), phone.trim())).take(SosSetup.MAX_CONTACTS)) }; if (!able) allow() }, enabled = good) { Txt("Add", weight = Bold, color = if (good) C.ice else C.faint) } }, dismissButton = { androidx.compose.material3.TextButton({ adding = null }) { Txt("Cancel", weight = Bold, color = C.muted) } }, containerColor = C.card, title = { Txt("Who should get it?", size = 20, weight = Bold) },
            modifier = EVEN, properties = EvenDialog, text = { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { OpenField("Name", name, size = 22, number = false) { name = it.take(40) }; OpenField("Phone number", phone, size = 22, number = false) { phone = it.take(25) }; if (phone.isNotBlank() && !good) Txt(if (sos.contacts.any { it.phone == phone.trim() }) "This number is already in the list." else "Enter a name and a full phone number.", size = 14, color = C.amber) } }) }
    removing?.let { p -> Confirm(p.name, "${p.phone}\nGets your SOS. Once removed, they no longer do.", "Remove", { removing = null }) { save { copy(contacts = contacts - p) } } }
}
