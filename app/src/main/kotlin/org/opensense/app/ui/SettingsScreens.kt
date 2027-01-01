package org.opensense.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opensense.app.Notices
import org.opensense.app.OpenSenseViewModel
import org.opensense.app.R
import org.opensense.app.garage.ReminderScheduler
import org.opensense.app.storage.DiagnosticReporter
import org.opensense.app.storage.Look
import org.opensense.core.garage.WarningPreferences
import org.opensense.core.model.PressureUnit
import org.opensense.core.session.VehicleLink
import kotlin.math.roundToInt

@Composable internal fun SettingsScreen(model: OpenSenseViewModel) { val nav = LocalNav.current; val data by model.garage.data.collectAsStateWithLifecycle(); val context = LocalContext.current; var pickingVariant by remember { mutableStateOf(false) }
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    val high = if (LocalRoom.current.flat) 48.dp else 52.dp
    Page("Settings", panel = 420.dp) {
        Flow {
            LinkRow("XUV500 variant", model.profile?.variant ?: "Choose", high) { pickingVariant = true }
            Column { Line(); LinkRow("Streaming apps", org.opensense.app.media.StreamingBridge.CATALOG.firstOrNull { it.pkg == model.streamingApp }?.name ?: "Spotify, YT Music…", high) { nav.go("streaming") } }
            Column { Line(); LinkRow("Notifications", "${data.warnings.on} on", high) { nav.go("notify") } }
            Column { Line(); LinkRow("SOS", if (data.sos.contacts.isEmpty()) "Not set up" else count(data.sos.contacts.size, "person", "people"), high) { nav.go("sosset") } }
            Column(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(10.dp)) { Txt("Look", size = 18)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { val night = Color(0xFF0F1214); val day = Color(0xFFF1F3F4)
                    listOf(Triple("Dark", SolidColor(night), day), Triple("Light", SolidColor(day), night), Triple("Follow phone", Brush.linearGradient(.5f to night, .5f to day), Color(0xFF8B969D))).forEachIndexed { i, (name, back, ink) -> val on = model.look.ordinal == i
                        Column(Modifier.weight(1f).selectable(on, role = Role.RadioButton) { model.look = Look.entries[i] }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                            Column(Modifier.fillMaxWidth().border(2.dp, if (on) C.ink else C.line, RoundedCornerShape(20.dp)).padding(5.dp).height(56.dp).background(back, RoundedCornerShape(15.dp)).padding(start = 13.dp, top = 13.dp), Arrangement.spacedBy(8.dp)) { Box(Modifier.fillMaxWidth(.45f).height(7.dp).background(ink, CircleShape)); Box(Modifier.fillMaxWidth(.65f).height(7.dp).background(ink.copy(alpha = .4f), CircleShape)) }
                            Txt(name, size = 14, max = 1) } } } }
            Column { Line(); LinkRow("Back up and restore", height = high) { nav.go("backup") } }
            Row(
                Modifier.padding(top = 12.dp).tap(RoundedCornerShape(14.dp)) {
                    context.tryStart(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.linkedin.com/in/om-raj-vit/")))
                }.padding(vertical = 4.dp, horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(painterResource(R.drawable.xuv500_logo_3d), contentDescription = "Xuv 500 Sense logo", modifier = Modifier.size(if (LocalRoom.current.flat) 34.dp else 44.dp), contentScale = ContentScale.Fit)
                Column {
                    Txt("Xuv 500 Sense $version", size = 15, weight = Bold, color = C.ink)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt("Made independently by ", size = 13, color = C.muted)
                        Txt("Om Raj", size = 13, weight = Bold, color = C.ice)
                    }
                }
            }
        }
    }
    if (pickingVariant) Pick("Your Mahindra XUV500", org.opensense.core.model.VehicleProfile.VARIANTS, org.opensense.core.model.VehicleProfile.VARIANTS.indexOf(model.profile?.variant), { pickingVariant = false }) { model.profile = org.opensense.core.model.VehicleProfile(org.opensense.core.model.VehicleProfile.VARIANTS[it]) }
}

@OptIn(ExperimentalMaterial3Api::class) @Composable private fun Limit(title: String, words: String, unit: String, value: Int, on: Boolean, range: IntRange, step: Int, change: (Int) -> Unit, flip: (Boolean) -> Unit) { var now by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.padding(top = 2.dp, bottom = 2.dp)) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(title, size = 17, line = 1.2f); Row { Txt("$words ", size = 14, color = C.muted, line = 1.2f); Txt("${now.roundToInt()} $unit", size = 14, weight = Bold, line = 1.2f) } }; Toggle(on, title, change = flip) }
        val colors = SliderDefaults.colors(thumbColor = C.ink, activeTrackColor = C.ink, inactiveTrackColor = C.line, disabledThumbColor = C.faint, disabledActiveTrackColor = C.line, disabledInactiveTrackColor = C.line)
        Slider(now, { now = (it / step).roundToInt() * step.toFloat() }, Modifier.fillMaxWidth().height(36.dp).semantics { contentDescription = "$title, limit in $unit"; stateDescription = "${now.roundToInt()} $unit" }, on, { change(now.roundToInt()) }, colors, valueRange = range.first.toFloat()..range.last.toFloat(),
            thumb = { Box(Modifier.size(22.dp).background(if (on) C.ink else C.faint, CircleShape)) }, track = { s -> Box(Modifier.fillMaxWidth().height(4.dp).background(C.line, CircleShape)) { Box(Modifier.fillMaxHeight().fillMaxWidth(((s.value - range.first) / (range.last - range.first)).coerceIn(0f, 1f)).background(if (on) C.ink else C.faint, CircleShape)) } }) }
}
@Composable internal fun NotificationsScreen(model: OpenSenseViewModel) { val nav = LocalNav.current; val data by model.garage.data.collectAsStateWithLifecycle(); val w = data.warnings; val context = LocalContext.current; var allowed by remember { mutableStateOf(Notices.allowed(context)) }
    fun save(change: WarningPreferences.() -> WarningPreferences) = model.save({ it.copy(warnings = it.warnings.change()) })
    val ask = rememberAsk(*NOTIFY) { allowed = Notices.allowed(context); if (!allowed) context.tryStart(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)) }
    Page("Notifications", panel = 420.dp) {
        if (!allowed) Btn("Notifications are off. Turn them on", Modifier.padding(horizontal = 24.dp).padding(bottom = 6.dp).fillMaxWidth(), Kind.SOFT, Ic.BELL, 48.dp, onClick = ask)
        Flow {
            Limit("Tyre pressure", "At or below", "psi", w.tyrePsi, w.tyres, 22..32, 1, { save { copy(tyrePsi = it) } }) { save { copy(tyres = it) } }
            Column { Line(); Limit("Range left", "At or below", "km", w.lowRangeKm, w.range, 20..150, 10, { save { copy(lowRangeKm = it) } }) { save { copy(range = it) } } }
            Column { Line(); Limit("Speed", "Above", "km/h", w.speedLimitKmh, w.speed, 40..120, 10, { save { copy(speedLimitKmh = it) } }) { save { copy(speed = it) } } }
            listOf<Triple<String, Boolean, WarningPreferences.(Boolean) -> WarningPreferences>>(Triple("Door or lights left on", w.doors) { copy(doors = it) }, Triple("Service due", w.service) { copy(service = it) }, Triple("Trip finished", w.trips) { copy(trips = it) }, Triple("Parked place saved", w.parked) { copy(parked = it) }, Triple("“Filled up?”", w.fillUp) { copy(fillUp = it) }, Triple("Reminders", w.reminders) { copy(reminders = it) }, Triple("Could not connect", w.connection) { copy(connection = it) })
                .forEach { (name, on, set) -> Column { Line(); ToggleRow(name, on, height = 47.dp) { v -> save { set(v) } } } }
            Column { Line(); LinkRow("Car health (beta)", height = 47.dp) { nav.go("healthalerts") } }
        }
        if (!LocalRoom.current.flat && allowed) Txt("While you drive, only tyres, open doors, your speed limit and SOS make a sound.", Modifier.padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 16.dp), 14, color = C.muted, line = 1.35f)
    }
}

@Composable internal fun ConnectionScreen(model: OpenSenseViewModel) { val nav = LocalNav.current; val car = LocalCar.current; val link by model.connection.state.collectAsStateWithLifecycle(); val steps by model.hub.steps.collectAsStateWithLifecycle(); val lines by model.history.lines.collectAsStateWithLifecycle(); val context = LocalContext.current; val on = link.link == VehicleLink.ACTIVE
    var units by remember { mutableStateOf(false) }; var choosing by remember { mutableStateOf(nav.detail == "choose") }; var type1Info by remember { mutableStateOf(false) }; val total = listOfNotNull(steps.bluetooth, steps.headUnit, steps.readings).sum()
    val choose = rememberAsk(*model.bluetooth.requiredPermissions()) { if (it) { model.connection.refreshPaired(); choosing = true } else model.said.tryEmit("Allow Nearby devices so Xuv 500 Sense can find your car.") }
    LaunchedEffect(Unit) { if (choosing) choose() }
    Page("Connection", panel = 420.dp) {
        val flat = LocalRoom.current.flat; val high = if (flat) 50.dp else 56.dp
        Flow {
        Column(Modifier.padding(bottom = 14.dp), Arrangement.spacedBy(6.dp)) { Big(when { on && steps.readings != null -> "Connected\nin ${(total / 1000.0).one()} seconds"; on -> "Connected,\nno readings yet"; link.inProgress -> "Connecting…"; link.link == VehicleLink.FAILED -> "Not connected"; else -> "Not connected" }, if (flat) 30 else 38, line = 1.1f); Txt(if (on) "Today at ${steps.startedAt.clock()}" else link.message, color = C.muted, line = 1.4f) }
        if (steps.startedAt > 0 && steps.bluetooth != null) Column(Modifier.padding(bottom = 14.dp)) { var from = 0L
            listOf("Bluetooth" to steps.bluetooth, "Head unit" to steps.headUnit, "Readings" to steps.readings).forEach { (name, took) -> val start = from; from += took ?: 0; val all = total.coerceAtLeast(1).toFloat()
                Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).semantics(true) {}, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Txt(name, Modifier.width(92.dp), max = 1); BoxWithConstraints(Modifier.weight(1f).height(10.dp).background(C.card, CircleShape)) { if (took != null) Box(Modifier.offset(x = maxWidth * (start / all)).fillMaxHeight().width(maxOf(6.dp, maxWidth * (took / all))).background(C.ink, CircleShape)) }; Txt(took?.let { "${(it / 1000.0).one()} s" } ?: "—", Modifier.width(48.dp), 15, color = C.muted, align = androidx.compose.ui.text.style.TextAlign.End) } } }
        if (lines.size > 1) Column(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(8.dp)) { val tries = lines.map { l -> Regex("acceptedFrames=(\\d+)").find(l)?.groupValues?.get(1)?.toIntOrNull()?.let { it > 0 } == true }; val worked = tries.count { it }
            Row { Txt("Last ${lines.size} attempts", Modifier.weight(1f), 14, color = C.muted); Txt("$worked worked", size = 14, color = C.muted) }
            Row(Modifier.fillMaxWidth().height(36.dp).clearAndSetSemantics { contentDescription = "${lines.size} attempts, $worked worked" }, Arrangement.spacedBy(3.dp), Alignment.Bottom) { tries.forEach { ok -> Box(Modifier.weight(1f).height(if (ok) 36.dp else 12.dp).background(if (ok) C.faint else C.amber, RoundedCornerShape(3.dp))) } } }
            Column { Line(); ToggleRow("Connect by itself", model.autoConnect, "When your phone joins the car", height = high) { model.autoConnect = it } }
            Column { Line(); when {
                car.isType1 -> LinkRow("Car health (beta)", "Not on Type 1", high) { nav.go("health") }
                car.setup.normal != null -> ToggleRow("Car health (beta)", car.setup.on, "Asks your car for its own test readings", height = high) { v -> model.hub.changeHealth { it.copy(on = v) } }
                else -> LinkRow("Car health (beta)", when (car.setup.answered) { null -> "Set up"; true -> "Compare once"; false -> "Did not answer" }, high) { nav.go("health") }
            } }
            if (link.received > 0) Column { Line(); Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt("Messages", size = 17); Txt("%,d, %s damaged".format(link.received, if (link.rejected == 0) "none" else "${link.rejected}"), color = C.muted) } }
            if (link.shapes.isNotEmpty()) Column { Line(); Txt("Live packets (${link.protocol.ifEmpty { "BlueSense" }}): " + link.shapes.entries.take(10).joinToString(", ") { "${it.key}x${it.value}" }, Modifier.padding(vertical = 8.dp), 12, color = C.muted, line = 1.35f) }
            if (link.link == VehicleLink.ACTIVE && link.protocol == "Type 1 Visteon") Column(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
                Line()
                val diffNote = if (link.sampleDiffs.isNotEmpty()) " · ${link.sampleDiffs.size} change(s) captured" else ""
                Txt("Type 1 W8 connected · ${link.samples.size} sample types$diffNote. Open a door or change volume/FM, then Send a problem report below.", size = 13, color = C.ice, line = 1.35f)
                Btn("Read Type 1 data now", Modifier.fillMaxWidth(), Kind.SOFT, height = 44.dp, size = 14) { model.connection.engine.probeLegacy(); model.said.tryEmit("Requested Type 1 status packets") }
            }
            lines.lastOrNull()?.let { last -> Column { Line(); Txt("Last attempt: " + last.substringAfter("protocol=", last).take(120), Modifier.padding(vertical = 8.dp), 12, color = C.muted, line = 1.35f) } }
            if (car.near) Column { Line(); LinkRow("Units on the car’s displays", if (car.link.celsius == false) "US" else "Metric", high) { units = true } }
            if (DiagnosticReporter.configured) Column { Line(); ToggleRow("Help improve Xuv 500 Sense", model.shareDiagnostics, "Sends event codes and timing after each connection. Never names, addresses or places.", height = high) { model.shareDiagnostics = it } }
            Column { Line(); LinkRow("XUV500 compatibility", "Info", high) { type1Info = true } }
            Column { Line(); LinkRow("Send a problem report", "", high) { context.shareText("Send the report", report(model, context.version(), link.received, link.rejected)) }; Txt("It holds no names, addresses or message contents.", size = 14, color = C.muted) }
        }
        Row(Modifier.padding(horizontal = 24.dp).padding(top = 8.dp, bottom = if (flat) 12.dp else 20.dp), Arrangement.spacedBy(10.dp)) { if (link.inProgress) Btn("Disconnect", Modifier.weight(1f), Kind.SOFT, height = 52.dp) { model.hub.disconnect() } else Btn("Connect", Modifier.weight(1f), icon = Ic.BT, height = 52.dp) { nav.go("connect") }; Btn("Other device", Modifier.weight(1f), Kind.SOFT, height = 52.dp, onClick = choose) }
    }
    if (units) Pick("Units on the car’s displays", listOf("Metric: km, °C", "US: miles, °F"), if (car.link.celsius == false) 1 else 0, { units = false }) { model.actions.units(it == 0) }
    if (type1Info) AlertDialog({ type1Info = false }, { TextButton({ type1Info = false }) { Txt("Close", weight = Bold, color = C.ice) } }, containerColor = C.card,
        title = { Txt("XUV500 compatibility", size = 19, weight = Bold) },
        text = { Txt("Xuv 500 Sense automatically connects to both older Visteon BlueSense (ED…EE + CRC-16) and newer 2015+ BlueSense head units.\n\n• Supported: Live telemetry (range, economy, speed, climate status, media/volume), fuel diary, reminders, GPS trips, SOS, and music streaming apps.\n• Head-unit limits on older Visteon units: Car Health (test mode), EcoSense, and AC write commands are not present in that firmware.\n\nSend a problem report while parked if any reading looks off.", size = 14, color = C.muted, line = 1.42f) })
    if (choosing) Devices(model) { choosing = false }
}
private fun android.content.Context.version() = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()
private fun report(model: OpenSenseViewModel, version: String, received: Int, rejected: Int) = buildString {
    val st = model.connection.state.value
    appendLine("Xuv 500 Sense $version connection report")
    appendLine("Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MODEL}")
    appendLine("protocol=${st.protocol} mode=${model.protocolMode} bytes=${st.incomingBytes} received=$received rejected=$rejected")
    if (st.shapes.isNotEmpty()) appendLine("liveShapes=" + st.shapes.entries.joinToString(",") { "${it.key}x${it.value}" })
    val samples = st.samples.ifEmpty { model.connection.engine.lastLegacySamples }
    if (samples.isNotEmpty()) {
        appendLine("type1Samples:")
        samples.entries.sortedBy { it.key }.forEach { (k, hex) -> appendLine("  $k = $hex") }
    }
    val diffs = st.sampleDiffs.ifEmpty { model.connection.engine.lastLegacyDiffs }
    if (diffs.isNotEmpty()) {
        appendLine("type1Changes:")
        diffs.forEach { appendLine("  $it") }
    }
    model.history.lines.value.takeLast(15).forEach(::appendLine)
    model.log.events.value.takeLast(40).forEach { appendLine("${it.timeMillis.clock()} ${it.code.name.lowercase()}") }
}
@Composable private fun Devices(model: OpenSenseViewModel, close: () -> Unit) { val nav = LocalNav.current; val context = LocalContext.current; val paired by model.connection.devices.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.connection.refreshPaired() }
    AlertDialog(close, { TextButton({ close(); context.tryStart(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }) { Txt("Pair a new one", weight = Bold, color = C.ice) } }, dismissButton = { TextButton(close) { Txt("Close", weight = Bold, color = C.muted) } }, containerColor = C.card, title = { Txt("Which one is your car?", size = 20, weight = Bold) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { if (paired.isEmpty()) Txt("No paired device looks like a head unit. Pair your phone with the car in Android’s Bluetooth settings first.", color = C.muted, line = 1.45f); paired.forEach { d -> Row(Modifier.fillMaxWidth().tap { close(); model.connect(d.id); nav.go("connect") }.heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Glyph(Ic.BT, 20.dp, C.muted); Txt(d.name, Modifier.weight(1f), 17) } } } })
}

@Composable internal fun BackupScreen(model: OpenSenseViewModel) { val data by model.garage.data.collectAsStateWithLifecycle(); val context = LocalContext.current; val scope = rememberCoroutineScope(); var found by remember { mutableStateOf<String?>(null) }; var wipe by remember { mutableStateOf(false) }
    fun write(uri: android.net.Uri, text: () -> String) = scope.launch { val ok = withContext(Dispatchers.IO) { runCatching { model.garage.snapshot(); context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text().toByteArray()) } }.isSuccess }; model.said.tryEmit(if (ok) "Saved" else "That could not be saved there. Choose another place.") }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { uri -> write(uri) { model.garage.backup() } } }; val records = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { uri -> write(uri) { model.garage.export() } } }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch { found = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.use { s -> s.readBytes().also { require(it.size < 12 * 1024 * 1024) }.decodeToString() } }.getOrNull() }; if (found == null) model.said.tryEmit("That file could not be read.") } }
    val day = java.time.LocalDate.now()
    Page("Back up and restore", panel = 420.dp) {
        Flow {
            Column(Modifier.padding(bottom = 18.dp), Arrangement.spacedBy(10.dp)) { Big("${count(data.fuel.size, "fill-up")},\n${count(data.trips.size, "trip")}, ${count(data.reminders.size, "reminder")}", 32, line = 1.15f); Txt("A backup holds everything: your details, SOS contacts and routes. Keep the file private. Papers stay on this phone and are not part of it.", color = C.muted, line = 1.45f) }
            Btn("Make a backup", Modifier.fillMaxWidth().padding(bottom = 10.dp)) { runCatching { backup.launch("Xuv500Sense-backup-$day.json") } }
            Btn("Restore from a backup", Modifier.fillMaxWidth().padding(bottom = 10.dp), Kind.SOFT) { runCatching { open.launch(arrayOf("application/json", "text/*", "application/octet-stream")) } }
            Column { LinkRow("Records for sharing", "No personal details", 56.dp) { runCatching { records.launch("Xuv500Sense-records-$day.json") } }; Line() }
            LinkRow("Delete everything", height = 56.dp) { wipe = true }
            Txt("Nothing is uploaded. You choose where the file goes.", Modifier.padding(top = 8.dp), 14, color = C.muted, line = 1.4f)
        }
    }
    found?.let { text -> Confirm("Replace what is here?", "Everything on this phone is replaced by the backup, except your papers.", "Replace", { found = null }) { val old = data.reminders; scope.launch { if (model.garage.restore(text)) { old.forEach { ReminderScheduler.cancel(context, it.id) }; model.garage.snapshot().reminders.forEach { ReminderScheduler.schedule(context, it) }; model.said.tryEmit("Your backup is back") } else model.said.tryEmit("That file is not an Xuv 500 Sense backup.") } } }
    if (wipe) Confirm("Delete everything?", "Fill-ups, trips, reminders, contacts, details and the last readings go from this phone. This cannot be undone.", "Delete everything", { wipe = false }) { model.save({ org.opensense.core.garage.GarageData() }) { data.reminders.forEach { ReminderScheduler.cancel(context, it.id) }; data.documents.map { it.uri }.distinct().forEach { runCatching { context.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION) } }; model.memory.forget(); model.said.tryEmit("Everything is deleted") } }
}
