package org.opensense.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opensense.app.Notices
import org.opensense.app.OpenSenseViewModel
import org.opensense.app.garage.*
import org.opensense.car3d.Pin
import org.opensense.car3d.Window
import org.opensense.core.garage.*
import org.opensense.core.model.VehicleProfile
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.*
import java.util.UUID
import kotlin.math.*

@Composable internal fun GarageScreen(model: OpenSenseViewModel) { val room = LocalRoom.current
    if (room.flat) Page(panel = 560.dp, share = .72f, top = { Row(Modifier.fillMaxWidth().padding(top = 8.dp, end = 24.dp), Arrangement.End) { Corner() } }) { Tiles(model, true, Modifier.padding(end = 24.dp)) }
    else if (room.beside) Page(panel = 400.dp, top = { Row(Modifier.fillMaxWidth().padding(top = 12.dp, end = 24.dp), Arrangement.End) { Corner() } }) { Tiles(model, false, Modifier.padding(end = 24.dp)) }
    else Page("Garage", back = false, right = { Corner() }) { CarGap(200.dp); Tiles(model, false, Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) }
}
/** The garage and one of its pages next to each other. */
@Composable internal fun TabletGarage(model: OpenSenseViewModel, route: String) { val room = LocalRoom.current; val side = room.window == Window.TABLET_SIDEWAYS
    val pane: @Composable (Modifier) -> Unit = { m -> Box(m) { CompositionLocalProvider(LocalRoom provides Room(Window.PHONE, 390.dp, room.height, pane = true)) { key(route) { Screen(route, model) } } } }
    if (side) Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) { Row(Modifier.fillMaxWidth().padding(start = 28.dp, top = 22.dp, end = 28.dp), verticalAlignment = Alignment.CenterVertically) { Txt("Garage", Modifier.weight(1f).semantics { heading() }, 24, Bold); Corner() }; Spacer(Modifier.weight(1f)); Tiles(model, true, Modifier.padding(start = 28.dp, end = 28.dp, bottom = 28.dp), route) }
        Box(Modifier.width(1.dp).fillMaxHeight().background(C.line)); pane(Modifier.width(390.dp).fillMaxHeight().background(C.ground))
    } else Column(Modifier.fillMaxSize()) { Row(Modifier.fillMaxWidth().height(84.dp).padding(start = 44.dp, end = 28.dp), verticalAlignment = Alignment.CenterVertically) { Txt("Garage", Modifier.weight(1f).semantics { heading() }, 24, Bold); Corner() }
        Row(Modifier.fillMaxSize().padding(start = 28.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(16.dp)) { Column(Modifier.weight(1f).padding(top = room.height * .34f)) { Tiles(model, false, Modifier, route) }
            pane(Modifier.width(390.dp).fillMaxHeight().border(1.dp, C.line, RoundedCornerShape(36.dp)).background(C.ground, RoundedCornerShape(36.dp)).padding(vertical = 6.dp)) } }
}
@Composable private fun Tiles(model: OpenSenseViewModel, three: Boolean, modifier: Modifier, open: String? = null) {
    val nav = LocalNav.current; val data by model.garage.data.collectAsStateWithLifecycle(); val intervals = remember(data.fuel) { FuelMath.intervals(data.fuel) }; val next = data.reminders.filter { !it.done }.minByOrNull { it.until(data.odometerKm).days }; val room = LocalRoom.current; val low = if (room.window == Window.PHONE_SIDEWAYS) 96.dp else minOf(128.dp, (room.height - 330.dp) / 3)
    val tile: @Composable (String, String, Modifier, @Composable ColumnScope.() -> Unit) -> Unit = { to, label, m, content -> val on = open?.substringBefore(':')?.startsWith(to.take(8)) == true
        Column(m.heightIn(min = low).tap(RoundedCornerShape(26.dp), label = label) { nav.go(to) }.semantics { if (open != null) selected = on }.background(if (on) C.raised else C.card).then(if (on) Modifier.border(2.dp, C.ink, RoundedCornerShape(26.dp)) else Modifier).padding(if (low < 100.dp) 14.dp else 18.dp), Arrangement.SpaceBetween, content = content) }
    val cap: @Composable (String, String) -> Unit = { title, note -> Column(Modifier.padding(top = 10.dp)) { Txt(title, size = 18, weight = Bold, max = 1); if (note.isNotEmpty()) Txt(note, size = 14, color = C.muted, max = 1) } }
    val fuel: @Composable (Modifier) -> Unit = { m -> tile("fuel", "Fuel log", m) { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) { Column { Big(intervals.average()?.one() ?: "Fuel", 36); Txt(if (intervals.isEmpty()) "Log your next fill-up" else "km/l on average", size = 14, color = C.muted) }; if (intervals.size > 1 && !three) Spark(intervals.takeLast(6).map { it.kmPerLitre }, Modifier.size(150.dp, 66.dp)) } } }
    val reminders: @Composable (Modifier) -> Unit = { m -> tile("reminders", "Reminders", m) { val u = next?.until(data.odometerKm); if (u == null) Glyph(Ic.BELL, 30.dp, C.muted) else Row(verticalAlignment = Alignment.Bottom) { Big(u.number, if (u.number.length > 3) 30 else 44, Modifier.alignByBaseline(), if (u.soon) C.amber else C.ink); Txt(" ${u.unit}", Modifier.alignByBaseline(), 14, color = C.muted, max = 1) }; cap(next?.title ?: "Reminders", if (next == null) "Nothing coming up" else "") } }
    val find: @Composable (Modifier) -> Unit = { m -> tile("find", "Find my car", m) { Glyph(Ic.PIN, 32.dp, if (data.parked == null) C.muted else C.ice); cap(data.parked?.note?.ifBlank { null } ?: "Find my car", data.parked?.let { "Parked ${it.time.ago()}" } ?: "No place saved") } }
    val papers: @Composable (Modifier) -> Unit = { m -> tile("papers", "Papers", m) { Row { listOf(0xFF4A555C, 0xFF5D6A72, 0xFF74828B, 0xFF8F9CA5).take(data.documents.size.coerceIn(1, 4)).forEachIndexed { i, c -> Box(Modifier.offset(x = (-20 * i).dp).size(38.dp, 48.dp).background(C.card, RoundedCornerShape(9.dp)).padding(2.dp).background(Color(c), RoundedCornerShape(7.dp))) } }; cap("Papers", if (data.documents.isEmpty()) "Add your first" else "${data.documents.size} saved") } }
    val owner: @Composable (Modifier) -> Unit = { m -> tile("owner", "Owner and car", m) { if (data.owner.registration.isBlank()) Glyph(Ic.USER, 30.dp, C.muted) else Plate(data.owner.registration, 14); cap("Owner and car", listOfNotNull(model.profile?.variant, data.owner.details["year"]?.ifBlank { null }).joinToString()) } }
    val gap = Arrangement.spacedBy(10.dp)
    Column(modifier.fillMaxWidth(), gap) {
        if (three) { Row(horizontalArrangement = gap) { fuel(Modifier.weight(1f)); reminders(Modifier.weight(1f)); find(Modifier.weight(1f)) }; Row(horizontalArrangement = gap) { papers(Modifier.weight(1f)); owner(Modifier.weight(1f)); tile("settings", "Settings", Modifier.weight(1f)) { Glyph(Ic.GEAR, 30.dp, C.muted); cap("Settings", "Connection, SOS, look") } } }
        else { fuel(Modifier.fillMaxWidth()); Row(horizontalArrangement = gap) { reminders(Modifier.weight(1f)); find(Modifier.weight(1f)) }; Row(horizontalArrangement = gap) { papers(Modifier.weight(1f)); owner(Modifier.weight(1f)) } }
    }
}
@Composable private fun Spark(values: List<Double>, modifier: Modifier) { val c = C; Canvas(modifier.clearAndSetSemantics {}) { val low = values.min(); val span = max(values.max() - low, .5); val m = 7.dp.toPx(); val at = values.mapIndexed { i, v -> Offset(m + (size.width - m * 2) * i / (values.size - 1), size.height - m - ((v - low) / span).toFloat() * (size.height - m * 2)) }
    drawPath(Path().apply { at.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }, c.ink, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)); drawCircle(c.ice, 5.dp.toPx(), at.last()) } }
@Composable private fun Plate(text: String, size: Int, modifier: Modifier = Modifier) = Txt(text.uppercase(), modifier.background(C.ink, RoundedCornerShape((size * .42f).dp)).then(if (size > 20) Modifier.padding(3.dp).border(2.dp, C.ground, RoundedCornerShape(8.dp)) else Modifier).padding(horizontal = (size * .7f).dp, vertical = (size * .3f).dp), size, Bold, C.ground, .06f, max = 1)

@Composable internal fun FuelScreen(model: OpenSenseViewModel) { val data by model.garage.data.collectAsStateWithLifecycle(); val nav = LocalNav.current; val intervals = remember(data.fuel) { FuelMath.intervals(data.fuel) }
    val flat = LocalRoom.current.flat; val last = intervals.lastOrNull()
    val economy: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.SpaceBetween, Alignment.Bottom) { Row { Big(last?.kmPerLitre?.one() ?: "—", if (flat) 60 else 76, Modifier.alignByBaseline(), line = .95f, max = 1); Txt(" km/l", Modifier.alignByBaseline(), color = C.muted) }; Txt(if (last == null) "" else "Last tank\nAverage ${intervals.average()!!.one()}", color = C.muted, align = TextAlign.End, line = 1.4f) }
        if (intervals.size > 1) FuelChart(intervals.takeLast(6).map { it.kmPerLitre }, intervals.average()!!, Modifier.fillMaxWidth().height(if (flat) 170.dp else 190.dp))
        else Txt(if (data.fuel.isEmpty()) "Add a fill-up each time you refuel. After two full tanks you see what your car really uses." else "One more full tank and your economy appears here.", Modifier.padding(horizontal = 24.dp, vertical = 20.dp), 17, color = C.muted, line = 1.45f) }
    val list: @Composable ColumnScope.() -> Unit = { val all = remember(data.fuel) { data.fuel.sortedByDescending { it.time } }
        val cells: @Composable (List<String>, Color, Int, Boolean) -> Unit = { t, color, size, strong -> Row { t.forEachIndexed { i, s -> Txt(s, Modifier.weight(listOf(1.1f, .9f, 1.1f, .8f)[i]), size, if (strong && i == 3) Bold else androidx.compose.ui.text.font.FontWeight.Normal, if (strong && i in 1..3 && !(i == 3 && s == "Part")) C.ink else color, align = if (i == 0) TextAlign.Start else TextAlign.End, max = 1) } } }
        if (all.isNotEmpty()) { Box(Modifier.padding(horizontal = 24.dp).padding(bottom = 6.dp)) { cells(listOf("Date", "Litres", "Cost", "km/l"), C.muted, 13, false) }
            Rows(all.size, 49.dp) { n -> val f = all[n]; Box { Line(); Box(Modifier.fillMaxSize().tap(label = "Change this fill-up") { nav.go("fueladd:${f.id}") }, Alignment.CenterStart) { cells(listOf(f.time.day().brief(), f.litres.one(), rupees(f.costMinor), if (!f.fullTank) "Part" else intervals.firstOrNull { it.to == f.id }?.kmPerLitre?.one() ?: "—"), C.muted, 16, true) } } } } else Spacer(Modifier.weight(1f)) }
    val foot: @Composable () -> Unit = { Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = if (flat) 12.dp else 20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { val month = YearMonth.now(); val spent = data.fuel.filter { YearMonth.from(it.time.day()) == month }.sumOf { it.costMinor }
        Column(Modifier.weight(1f)) { Txt(month.words(), color = C.muted); Txt(rupees(spent), size = 20, weight = Bold) }; Btn("Add a fill-up", icon = Ic.PLUS, height = 52.dp) { nav.go("fueladd") } } }
    Page("Fuel log", panel = 420.dp) {
        if (flat) Row(Modifier.fillMaxWidth().weight(1f)) { Column(Modifier.weight(1f)) { economy() }; Column(Modifier.weight(1f).fillMaxHeight()) { list(); foot() } }
        else { economy(); list(); foot() }
    }
}
@Composable private fun FuelChart(values: List<Double>, average: Double, modifier: Modifier) { val c = C; val measure = rememberTextMeasurer(); val quiet = textStyle(14, color = C.muted); val strong = textStyle(14, color = C.ink)
    Canvas(modifier.clearAndSetSemantics { contentDescription = "Your last ${values.size} full tanks: " + values.joinToString { it.one() } + " km per litre" }) { val low = values.min(); val span = max(values.max() - low, 1.0); val top = 38.dp.toPx(); val base = size.height - 38.dp.toPx(); val side = 38.dp.toPx()
        fun y(v: Double) = (base - (v - low) / span * (base - top)).toFloat()
        val at = values.mapIndexed { i, v -> Offset(side + (size.width - side * 2) * i / (values.size - 1), y(v)) }
        drawLine(c.line, Offset(0f, y(average)), Offset(size.width, y(average)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 6.dp.toPx())))
        drawPath(Path().apply { at.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }, c.ink, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
        at.forEachIndexed { i, p -> val end = i == at.lastIndex; drawCircle(if (end) c.ice else c.ink, if (end) 8.dp.toPx() else 6.dp.toPx(), p); if (!end) drawCircle(c.ground, 3.5.dp.toPx(), p); val t = measure.measure(values[i].one(), if (end) strong else quiet)
            val under = (at.getOrNull(i - 1)?.y ?: 0f) < p.y && (at.getOrNull(i + 1)?.y ?: 0f) < p.y; drawText(t, topLeft = Offset(p.x - t.size.width / 2f, if (under) p.y + 12.dp.toPx() else p.y - 14.dp.toPx() - t.size.height)) } } }

@OptIn(ExperimentalMaterial3Api::class) @Composable internal fun DateDialog(start: LocalDate, past: Boolean, close: () -> Unit, clear: (() -> Unit)? = null, pick: (LocalDate) -> Unit) { val today = LocalDate.now(zone)
    val low = LocalRoom.current.height < 560.dp; val state = rememberDatePickerState(start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), initialDisplayMode = if (low) DisplayMode.Input else DisplayMode.Picker, selectableDates = object : SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().let { if (past) !it.isAfter(today) else !it.isBefore(today) } })
    DatePickerDialog(close, { TextButton({ state.selectedDateMillis?.let { pick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }; close() }) { Txt("Use this date", weight = Bold, color = C.ice) } }, dismissButton = { TextButton({ clear?.invoke(); close() }) { Txt(if (clear != null) "No date" else "Cancel", weight = Bold, color = C.muted) } }, colors = DatePickerDefaults.colors(containerColor = C.card)) {
        // A phone held sideways has no room for a whole month, so there the date is typed.
        DatePicker(state, Modifier.verticalScroll(rememberScrollState()), showModeToggle = false, title = null, headline = if (low) null else ({ DatePickerDefaults.DatePickerHeadline(state.selectedDateMillis, state.displayMode, remember { DatePickerDefaults.dateFormatter() }, Modifier.padding(start = 24.dp, top = 20.dp, end = 12.dp, bottom = 12.dp)) }), colors = DatePickerDefaults.colors(containerColor = C.card)) } }

@Composable internal fun FuelForm(model: OpenSenseViewModel, id: String) { val data by model.garage.data.collectAsStateWithLifecycle(); val nav = LocalNav.current; val old = data.fuel.firstOrNull { it.id == id }
    var litres by rememberSaveable(old?.id) { mutableStateOf(old?.litres?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() } ?: "") }; var cost by rememberSaveable(old?.id) { mutableStateOf(old?.let { BigDecimal.valueOf(it.costMinor, 2).stripTrailingZeros().toPlainString() } ?: "") }
    var odo by rememberSaveable(old?.id) { mutableStateOf(old?.odometerKm?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() } ?: "") }; var full by rememberSaveable(old?.id) { mutableStateOf(old?.fullTank ?: true) }; var note by rememberSaveable(old?.id) { mutableStateOf(old?.note ?: "") }
    var time by rememberSaveable(old?.id) { mutableLongStateOf(old?.time ?: System.currentTimeMillis()) }; val own = rememberSaveable(old?.id) { old?.id ?: UUID.randomUUID().toString() }
    var dates by remember { mutableStateOf(false) }; var notes by remember { mutableStateOf(false) }; var asking by remember { mutableStateOf(false) }; val context = LocalContext.current; val scope = rememberCoroutineScope()
    fun number(t: String) = t.trim().replace(",", "").toDoubleOrNull()
    val entry = runCatching { FuelEntry(own, time, number(odo)!!, number(litres)!!, BigDecimal(cost.trim().replace(",", "").ifEmpty { "0" }).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact(), full, note.trim()) }.getOrNull()
    val others = data.fuel.filter { it.id != own }; val before = others.filter { it.time.day() < time.day() }.maxByOrNull { it.time }; val after = others.filter { it.time.day() > time.day() }.minByOrNull { it.time }
    val problem = when { entry == null -> null; others.any { it.odometerKm == entry.odometerKm } -> "There is already a fill-up at ${entry.odometerKm.whole()} km."; before != null && entry.odometerKm < before.odometerKm -> "The odometer was ${before.odometerKm.whole()} km on ${before.time.day().words()}. It can’t go down."; after != null && entry.odometerKm > after.odometerKm -> "The odometer was ${after.odometerKm.whole()} km on ${after.time.day().words()}."; else -> null }
    val interval = entry?.takeIf { problem == null }?.let { e -> FuelMath.intervals(others + e).firstOrNull { it.to == e.id } }
    Page(if (old == null) "Add a fill-up" else "Change this fill-up", panel = 420.dp, right = { if (old != null) RoundBtn(Ic.TRASH, "Delete this fill-up", back = C.card) { asking = true } }) {
        val flat = LocalRoom.current.flat
        val fields: @Composable (Modifier) -> Unit = { m -> Column(m, Arrangement.spacedBy(if (flat) 14.dp else 20.dp)) {
            OpenField("How much", litres, unit = "litres", size = if (flat) 52 else 68) { litres = it }
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) { OpenField("Paid", cost, Modifier.weight(1f), before = "₹", size = 30) { cost = it }; OpenField("Odometer", odo, Modifier.weight(1f), "km", size = 30) { odo = it } }
            if (odo.isEmpty() && data.odometerKm != null) Txt("Last time it was ${data.odometerKm!!.whole()} km.", size = 14, color = C.muted) } }
        val more: @Composable () -> Unit = { ToggleRow("Filled to the top", full, height = 48.dp) { full = it }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn(time.dayName(), Modifier.weight(1f), Kind.CARD, height = 48.dp, size = 15) { dates = true }; Btn(note.ifBlank { "Add a note" }, Modifier.weight(1f), Kind.CARD, height = 48.dp, size = 15) { notes = true } } }
        val finish: @Composable (Modifier) -> Unit = { m -> Column(m, Arrangement.spacedBy(if (flat) 12.dp else 18.dp)) {
            Txt(when { problem != null -> problem; entry == null -> "Enter the litres and the odometer to see your economy."; !full -> "Saved as a part fill. It counts once the tank is full again."; interval != null -> "That’s ${interval.kmPerLitre.one()} km/l" + (if (entry.costMinor > 0) " and ₹${"%.2f".format((others.filter { o -> val from = others.first { it.id == interval.from }.odometerKm; o.odometerKm > from && o.odometerKm < entry.odometerKm }.sumOf { it.costMinor } + entry.costMinor) / 100.0 / interval.distance)} a kilometre" else "") + " since your last full tank."; else -> "Your economy starts counting from this full tank." },
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, if (flat) 18 else 23, FontLight, if (problem != null) C.amber else C.ink, line = 1.3f)
            Btn("Save", Modifier.fillMaxWidth(), height = if (flat) 52.dp else 60.dp, enabled = entry != null && problem == null) { model.save({ it.copy(fuel = it.fuel.filterNot { f -> f.id == own } + entry!!) }) { model.said.tryEmit("Fill-up saved"); scope.launch { ReminderScheduler.checkDistance(context.applicationContext) }; if (nav.stack.contains("fuel")) nav.back() else nav.replace("fuel") } } } }
        if (flat) Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(36.dp)) { fields(Modifier.weight(1f)); Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) { more(); finish(Modifier) } }
        else { Column(Modifier.padding(horizontal = 24.dp).padding(top = 8.dp), Arrangement.spacedBy(18.dp)) { fields(Modifier); more() }; Push(); finish(Modifier.padding(horizontal = 24.dp).padding(bottom = 22.dp)) }
    }
    if (dates) DateDialog(time.day(), true, { dates = false }) { time = it.atTime(if (it == LocalDate.now(zone)) LocalTime.now() else LocalTime.NOON).atZone(zone).toInstant().toEpochMilli() }
    if (notes) Ask("A note", note, close = { notes = false }) { note = it }
    if (asking) Confirm("Delete this fill-up?", "Your economy is worked out again without it.", "Delete", { asking = false }) { model.save({ it.copy(fuel = it.fuel.filterNot { f -> f.id == own }) }) { nav.back() } }
}

@Composable internal fun RemindersScreen(model: OpenSenseViewModel) { val data by model.garage.data.collectAsStateWithLifecycle(); val nav = LocalNav.current; val context = LocalContext.current; var allowed by remember { mutableStateOf(Notices.allowed(context)) }
    val ask = rememberAsk(*NOTIFY) { allowed = Notices.allowed(context); if (!allowed) context.tryStart(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)) else data.reminders.forEach { ReminderScheduler.schedule(context, it) } }
    val coming = data.reminders.filter { !it.done }.map { it to it.until(data.odometerKm) }.sortedBy { it.second.days }; val done = data.reminders.filter { it.done }.sortedByDescending { it.doneAt ?: it.dueAt }
    fun mark(r: Reminder, finished: Boolean) { val next = r.copy(done = finished, notified = false, doneAt = if (finished) System.currentTimeMillis() else null); model.save({ d -> d.copy(reminders = d.reminders.map { if (it.id == r.id) next else it }) }) { if (finished) ReminderScheduler.cancel(context, r.id) else ReminderScheduler.schedule(context, next); if (finished) model.said.tryEmit("${r.title} is done") } }
    Page("Reminders", panel = 420.dp, right = { RoundBtn(Ic.PLUS, "Add a reminder", back = C.ink, color = C.ground) { nav.go("reminderadd") } }) {
        if (coming.isEmpty()) Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp)) { Big("Nothing to remember", 34, line = 1.1f); Txt("Add service, insurance, PUC or anything else, by date or by distance.", color = C.muted, line = 1.45f); Btn("Add a reminder", icon = Ic.PLUS) { nav.go("reminderadd") } }
        if (!allowed && coming.isNotEmpty()) Btn("Notifications are off. Turn them on", Modifier.padding(horizontal = 24.dp).padding(bottom = 10.dp).fillMaxWidth(), Kind.SOFT, Ic.BELL, 48.dp, onClick = ask)
        val line = C.line
        Flow { coming.forEachIndexed { i, (r, u) -> val color = if (u.soon) C.amber else C.ink
            // The further away, the longer the way down to it.
            val gap = if (i == coming.lastIndex) 14.dp else (coming[i + 1].second.days - u.days).coerceIn(0, 200).let { (18 + it * .2f).dp }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(Modifier.width(76.dp), horizontalAlignment = Alignment.End) { Big(u.number, if (u.number.length > 4) 22 else 34, color = color, max = 1); Txt(u.unit, size = 13, color = C.muted, align = TextAlign.End) }
                Box(Modifier.width(42.dp).fillMaxHeight(), Alignment.TopCenter) { if (i < coming.lastIndex) Box(Modifier.padding(top = 30.dp).width(1.5.dp).fillMaxHeight().background(line)); Box(Modifier.padding(top = 11.dp).size(13.dp).background(color, CircleShape)) }
                Row(Modifier.weight(1f).padding(bottom = gap)) { Column(Modifier.weight(1f).tap(label = "Change this reminder") { nav.go("reminderadd:${r.id}") }.padding(vertical = 4.dp), Arrangement.spacedBy(3.dp)) { Txt(r.title, size = 19, weight = Bold, max = 2); Txt(r.due(data.odometerKm), size = 15, color = C.muted, line = 1.35f) }
                    RoundBtn(Ic.CHECK, "Mark ${r.title} as done", back = C.card) { mark(r, true) } }
            } }
            done.forEachIndexed { i, r -> Column { if (i == 0) Txt("Done", Modifier.padding(top = 10.dp, bottom = 4.dp), 14, color = C.muted) else Line(); Row(Modifier.fillMaxWidth().tap(label = "Bring back or change") { nav.go("reminderadd:${r.id}") }.heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Glyph(Ic.CHECK, 20.dp, C.muted); Txt(r.title, Modifier.weight(1f), color = C.muted, max = 1); (r.doneAt ?: r.dueAt.takeIf { it > 0 })?.let { Txt(it.day().words(), size = 14, color = C.muted) } } } }
        }
    }
}
private val LEADS = listOf("on the day" to 0L, "a day" to 1L, "a week" to 7L, "two weeks" to 14L, "a month" to 30L)
@OptIn(ExperimentalLayoutApi::class) @Composable internal fun ReminderForm(model: OpenSenseViewModel, id: String) { val data by model.garage.data.collectAsStateWithLifecycle(); val nav = LocalNav.current; val context = LocalContext.current; val old = data.reminders.firstOrNull { it.id == id.toIntOrNull() }
    var what by rememberSaveable(old?.id) { mutableStateOf(old?.title ?: "Service") }; var day by rememberSaveable(old?.id) { mutableLongStateOf(old?.let { if (it.hasDate) it.dueAt.day().toEpochDay() else -1 } ?: LocalDate.now(zone).plusMonths(3).toEpochDay()) }
    var km by rememberSaveable(old?.id) { mutableStateOf(old?.dueKm) }; var lead by rememberSaveable(old?.id) { mutableIntStateOf(LEADS.indexOfLast { it.second * 86_400_000 <= (old?.leadMillis ?: (7 * 86_400_000L)) }.coerceAtLeast(0)) }
    var open by remember { mutableStateOf("") }; val odometer = data.odometerKm
    val flat = LocalRoom.current.flat; val size = if (flat) 30 else if (LocalRoom.current.beside) 28 else 35
    Page("", panel = 440.dp, right = { if (old != null) RoundBtn(Ic.TRASH, "Delete this reminder", back = C.card) { open = "delete" } }) {
        FlowRow(Modifier.padding(horizontal = 28.dp).padding(top = if (flat) 0.dp else 20.dp), Arrangement.spacedBy((size * .26f).dp)) {
            val word: @Composable (String) -> Unit = { t -> t.split(' ').forEach { Txt(it, Modifier.heightIn(min = (size * 1.62f).dp).wrapContentHeight(), size, FontLight, spacing = -.02f) } }
            val slot: @Composable (String, String) -> Unit = { t, key -> Box(Modifier.heightIn(min = maxOf(48f, size * 1.62f).dp).tap(label = "Change") { open = key }, Alignment.Center) { val line = C.ice; Txt(t, Modifier.drawUnder(line), size, FontLight, C.ice, -.02f, 1.15f) } }
            word("Remind me about"); slot(what.replaceFirstChar { if (what.drop(1).any(Char::isUpperCase)) it else it.lowercaseChar() }, "what"); word("on"); slot(if (day < 0) "no date" else LocalDate.ofEpochDay(day).words(), "date"); word("or at"); slot(km?.let { "${it.whole()} km," } ?: "no distance,", "km"); word("whichever comes first. Tell me"); slot(LEADS[lead].first, "lead"); word(if (lead == 0) "itself." else "before.")
        }
        Push()
        val foot: @Composable (Modifier, Modifier) -> Unit = { m, n ->
            val stale = day in 0..LocalDate.now(zone).toEpochDay()
            Txt(when { day < 0 && km == null -> "Choose a date or a distance."; stale && old?.done != true -> "That date is not in the future."; km != null && odometer == null -> "Tap a blue part to change it. Distances count once you have logged a fill-up."; else -> "Tap a blue part to change it. The odometer comes from your last fill-up." }, n, color = if (stale) C.amber else C.muted, line = 1.45f)
            Btn(if (old?.done == true) "Bring this reminder back" else "Save reminder", m, height = 58.dp, enabled = (day >= 0 || km != null) && !stale) {
                val number = old?.id ?: ((data.reminders.maxOfOrNull { it.id } ?: 0) + 1); val record = Reminder(number, what.trim().take(120), if (day < 0) 0 else LocalDate.ofEpochDay(day).atTime(9, 0).atZone(zone).toInstant().toEpochMilli(), LEADS[lead].second * 86_400_000, dueKm = km)
                model.save({ d -> d.copy(reminders = d.reminders.filterNot { it.id == number } + record) }) { ReminderScheduler.cancel(context, number); ReminderScheduler.schedule(context, record); if ("reminders" in nav.stack) nav.back() else nav.replace("reminders") }
            }
        }
        if (flat) Row(Modifier.padding(horizontal = 28.dp).padding(bottom = 14.dp), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) { foot(Modifier.width(280.dp), Modifier.weight(1f)) }
        else Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 22.dp), Arrangement.spacedBy(16.dp)) { foot(Modifier.fillMaxWidth(), Modifier) }
    }
    val ready = listOf("Service", "Insurance", "PUC certificate", "Tyre rotation", "Oil change", "Something else…")
    when (open) {
        "what" -> Pick("Remind me about", ready, ready.indexOf(what), { if (open == "what") open = "" }) { if (it == ready.lastIndex) open = "own" else what = ready[it] }
        "own" -> Ask("What is it?", if (what in ready) "" else what, close = { open = "" }) { if (it.isNotBlank()) what = it }
        "date" -> DateDialog(if (day < 0) LocalDate.now(zone).plusMonths(3) else LocalDate.ofEpochDay(day), false, { open = "" }, { day = -1 }) { day = it.toEpochDay() }
        "km" -> Ask("At which distance?", km?.let { BigDecimal(it).setScale(0, RoundingMode.HALF_UP).toPlainString() } ?: "", true, "km", (odometer?.let { "Your last fill-up was at ${it.whole()} km. " } ?: "") + "Leave it empty for no distance.", { open = "" }) { km = it.replace(",", "").toDoubleOrNull()?.takeIf { v -> v > 0 } }
        "lead" -> Pick("Tell me", LEADS.map { if (it.second == 0L) "On the day itself" else "${it.first.replaceFirstChar(Char::uppercase)} before" }, lead, { open = "" }) { lead = it }
        "delete" -> Confirm("Delete this reminder?", "It cannot be brought back.", "Delete", { open = "" }) { model.save({ d -> d.copy(reminders = d.reminders.filterNot { it.id == old?.id }) }) { old?.let { ReminderScheduler.cancel(context, it.id) }; nav.back() } }
    }
}
private fun Modifier.drawUnder(color: Color) = drawBehind { drawLine(color, Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx()) }

private val PAPERS = listOf("Registration", "Insurance", "PUC certificate", "Driving licence", "Owner’s manual")
@Composable internal fun PapersScreen(model: OpenSenseViewModel) { val data by model.garage.data.collectAsStateWithLifecycle(); val context = LocalContext.current; val scope = rememberCoroutineScope(); var open by rememberSaveable { mutableIntStateOf(0) }; var added by remember { mutableStateOf<GarageDocument?>(null) }; var naming by remember { mutableStateOf<GarageDocument?>(null) }; var removing by remember { mutableStateOf<GarageDocument?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch {
        added = withContext(Dispatchers.IO) { runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Paper"
            GarageDocument(UUID.randomUUID().toString(), name.substringBeforeLast('.').take(120).ifBlank { "Paper" }, uri.toString(), context.contentResolver.getType(uri) ?: "application/pdf") }.getOrNull() }
        if (added == null) model.said.tryEmit("That app does not allow lasting access. Choose a file saved on your phone.") } }
    fun keep(d: GarageDocument) = model.save({ it.copy(documents = it.documents.filterNot { o -> o.id == d.id || o.uri == d.uri } + d) }) { open = data.documents.size.coerceAtMost(99) }
    fun add() { if (data.documents.size >= 100) model.said.tryEmit("That is the most Xuv 500 Sense can keep.") else runCatching { picker.launch(arrayOf("application/pdf", "image/*")) }.onFailure { model.said.tryEmit("No file app is available.") } }
    val skins = listOf(Color(0xFF2A3237) to Color(0xFFF1F3F4), Color(0xFF3A444B) to Color(0xFFF1F3F4), Color(0xFF6F7E87) to Color(0xFFFFFFFF), Color(0xFFA9B4BB) to Color(0xFF101416), Color(0xFFDDE2E5) to Color(0xFF101416))
    Page("Papers", panel = 420.dp, right = { RoundBtn(Ic.PLUS, "Add a paper", back = C.card) { add() } }) {
        if (data.documents.isEmpty()) Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp)) { Big("Your papers,\nalways with you", 34, line = 1.1f); Txt("Registration, insurance, PUC, licence and the owner’s manual. Add a PDF or a photo from your phone.", color = C.muted, line = 1.45f); Btn("Add the first one", icon = Ic.PLUS) { add() } }
        val flat = LocalRoom.current.flat
        if (data.documents.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            // Each closed paper shows 69 dp of itself; the open one needs about 100 more.
            val each = ((maxHeight - 36.dp - (if (flat) 100.dp else 138.dp)) / 69.dp).toInt().coerceAtLeast(1); val pages = (data.documents.size + each - 1) / each; val state = androidx.compose.foundation.pager.rememberPagerState { pages }
            Column { androidx.compose.foundation.pager.HorizontalPager(state, Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.Top) { page -> val from = page * each; val shown = open.coerceAtMost(data.documents.lastIndex).let { if (it / each == page) it else from }
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = if (flat) 0.dp else 10.dp)) { data.documents.withIndex().drop(from).take(each).forEach { (i, d) -> val on = i == shown; val (back, ink) = skins[i % skins.size]
            val ends = data.reminders.firstOrNull { r -> !r.done && r.hasDate && (r.title.contains(d.name, true) || d.name.contains(r.title, true)) }?.let { it to it.until(data.odometerKm) }; val warn = ends?.second?.soon == true; val b = if (warn) Color(0xFFF2B25C) else back; val f = if (warn) Color(0xFF1A1408) else ink
            Column(Modifier.offset(y = (-34 * (i - from)).dp).fillMaxWidth().animateContentSize().background(C.ground, RoundedCornerShape(26.dp)).padding(top = 3.dp).tap(RoundedCornerShape(26.dp), sink = 1f) { open = i }.background(b).padding(horizontal = 22.dp).padding(top = 20.dp, bottom = 40.dp).semantics { stateDescription = if (on) "Open" else "Closed"; selected = on }) {
                Row(Modifier.heightIn(min = 40.dp), Arrangement.spacedBy(12.dp)) { Txt(d.name, Modifier.weight(1f), 19, Bold, f, max = 1); ends?.let { (r, u) -> Txt(if (u.soon) "${u.number} ${u.unit}" else "Until ${r.dueAt.day().words()}", size = 14, color = f) } }
                if (on) { Spacer(Modifier.height(if (flat) 14.dp else 44.dp)); Row(verticalAlignment = Alignment.CenterVertically) { Txt(if (d.mime.startsWith("image")) "Photo" else "PDF", Modifier.weight(1f), 15, color = f)
                    RoundBtn(Ic.EDIT, "Rename ${d.name}", back = Color.Transparent, color = f) { naming = d }; RoundBtn(Ic.TRASH, "Remove ${d.name}", back = Color.Transparent, color = f) { removing = d }
                    Btn("Open", height = 48.dp) { if (!context.tryStart(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(d.uri), d.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))) model.said.tryEmit("The file has moved, or no app can open it.") } } } } } } }
                if (pages > 1) Dots(pages, state.currentPage) { scope.launch { state.animateScrollToPage(it) } } }
        } else Spacer(Modifier.weight(1f))
        if (!flat) Note("Files stay where they are on your phone. Xuv 500 Sense only opens them.")
    }
    added?.let { d -> Pick("What is this?", PAPERS + "Keep “${d.name.take(24)}”", close = { if (added != null) { keep(d); added = null } }) { keep(if (it < PAPERS.size) d.copy(name = PAPERS[it], manual = it == 4) else d); added = null } }
    naming?.let { d -> Ask("Name of this paper", d.name, close = { naming = null }) { if (it.isNotBlank()) model.save({ g -> g.copy(documents = g.documents.map { o -> if (o.id == d.id) o.copy(name = it.take(120)) else o }) }) } }
    removing?.let { d -> Confirm("Remove ${d.name}?", "Only the entry here goes. The file stays on your phone.", "Remove", { removing = null }) { model.save({ it.copy(documents = it.documents.filterNot { o -> o.id == d.id }) }) { if (data.documents.none { it.id != d.id && it.uri == d.uri }) runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(d.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) } } } }
}

@Composable internal fun OwnerScreen(model: OpenSenseViewModel) { val data by model.garage.data.collectAsStateWithLifecycle(); val o = data.owner; var editing by remember { mutableStateOf<Field?>(null) }; var variant by remember { mutableStateOf(false) }; var pickingColour by remember { mutableStateOf(false) }; val room = LocalRoom.current
    fun save(change: OwnerRecord.() -> OwnerRecord) = model.save({ it.copy(owner = it.owner.change()) })
    fun extra(key: String, label: String) = Field(label, o.details[key].orEmpty()) { v -> save { copy(details = details + (key to v)) } }
    val plate = Field("Number plate", o.registration) { v -> save { copy(registration = v) } }; val year = extra("year", "Year"); val fuel = extra("fuel", "Fuel")
    val rows = listOf(Field("Owner", o.name) { v -> save { copy(name = v) } }, Field("Phone", o.phone) { v -> save { copy(phone = v) } }, extra("licence", "Licence"), extra("engine", "Engine and chassis"), extra("colour", "Colour"), Field("Insurer", o.insurance) { v -> save { copy(insurance = v) } }, Field("Policy", o.policy) { v -> save { copy(policy = v) } },
        extra("tank", "Tank"), extra("address", "Address"), extra("dob", "Date of birth"), extra("place", "Registered at"), Field("Email", o.email) { v -> save { copy(email = v) } }, extra("alternate", "Other phone"), Field("Assistance", o.assistanceName) { v -> save { copy(assistanceName = v) } }, Field("Assistance phone", o.assistancePhone) { v -> save { copy(assistancePhone = v) } }, Field("Notes", o.notes) { v -> save { copy(notes = v) } })
    val flat = room.flat; val help = o.assistancePhone.ifBlank { MAHINDRA }; val phone = LocalContext.current; val who = "Call " + if (o.assistancePhone.isBlank()) "Mahindra care" else o.assistanceName.ifBlank { "assistance" }
    val call = { if (!phone.dial(help)) model.said.tryEmit("This device has no dialer.") }
    val number: @Composable () -> Unit = { if (o.registration.isBlank()) Btn("Add your number plate", kind = Kind.CARD, icon = Ic.PLUS, height = 48.dp) { editing = plate } else Plate(o.registration, if (o.registration.length > 11) 22 else 27, Modifier.tap(label = "Change") { editing = plate }) }
    val basics: @Composable (Modifier) -> Unit = { m -> Row(m) { listOf(Triple("Variant", model.profile?.variant.orEmpty()) { variant = true }, Triple("Year", year.value) { editing = year }, Triple("Fuel", fuel.value) { editing = fuel }).forEach { (l, v, go) -> Column(Modifier.weight(1f).tap(label = "Change", onClick = go).heightIn(min = 52.dp), Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Txt(v.ifBlank { "Add" }, size = if (v.length > 8) 16 else 22, weight = Medium, color = if (v.isBlank()) C.ice else C.ink, max = 1); Txt(l, size = 13, color = C.muted) } } } }
    // Every detail in view at once: label over value, side by side.
    val grid: @Composable (Int, Dp) -> Unit = { columns, high -> Column(Modifier.padding(horizontal = 24.dp)) { rows.chunked(columns).forEach { line -> Line(); Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { line.forEach { f -> Column(Modifier.weight(1f).tap(label = "Change") { if (f.label == "Colour") pickingColour = true else editing = f }.height(high), Arrangement.Center) { Txt(f.label, size = 13, color = C.muted, line = 1.2f, max = 1); Txt(f.value.ifBlank { "Add" }, weight = Medium, color = if (f.value.isBlank()) C.ice else C.ink, line = 1.25f, max = 1) } } } }; Line() } }
    Page("Owner and car", panel = 400.dp, right = { if (flat) Btn(who, kind = Kind.CARD, icon = Ic.PHONE, height = 48.dp, size = 15) { call() } }) {
        if (flat) { Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 4.dp), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) { number(); basics(Modifier.weight(1f)) }; grid(4, 53.dp); Spacer(Modifier.weight(1f)); return@Page }
        CarGap(if (room.pane) 0.dp else 104.dp)
        Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Alignment.Center) { number() }
        basics(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 6.dp)); grid(2, 48.dp)
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 12.dp)) { Btn("$who, $help", Modifier.fillMaxWidth(), Kind.SOFT, Ic.PHONE, 48.dp, 15) { call() } }
        Txt("Kept on this phone, and left out when you share records.", Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 14.dp), 13, color = C.muted, align = TextAlign.Center)
    }
    editing?.let { f -> Ask(f.label, f.value, close = { editing = null }, save = f.save) }
    if (pickingColour) {
        val current = o.details["colour"].orEmpty()
        AlertDialog(
            { pickingColour = false },
            { TextButton({ pickingColour = false; editing = extra("colour", "Colour") }) { Txt("Custom…", weight = Bold, color = C.ice) } },
            dismissButton = { TextButton({ pickingColour = false }) { Txt("Close", weight = Bold, color = C.muted) } },
            containerColor = C.card,
            title = { Txt("XUV500 paint colour", size = 20, weight = Bold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    XuvPaint.SWATCHES.forEach { sw ->
                        val chosen = current.equals(sw.name, ignoreCase = true)
                        Row(
                            Modifier.fillMaxWidth().tap(RoundedCornerShape(12.dp)) {
                                save { copy(details = details + ("colour" to sw.name)) }
                                pickingColour = false
                            }.padding(vertical = 10.dp, horizontal = 6.dp),
                            Arrangement.spacedBy(14.dp),
                            Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(26.dp).background(Color(sw.hex), CircleShape).border(if (chosen) 2.dp else 1.dp, if (chosen) C.ice else C.rim, CircleShape))
                            Txt(sw.name, Modifier.weight(1f), 16, if (chosen) Bold else Medium, if (chosen) C.ice else C.ink)
                            if (chosen) Glyph(Ic.CHECK, 18.dp, C.ice)
                        }
                    }
                }
            },
        )
    }
    if (variant) Pick("Which XUV500?", VehicleProfile.VARIANTS, VehicleProfile.VARIANTS.indexOf(model.profile?.variant), { variant = false }) { model.profile = VehicleProfile(VehicleProfile.VARIANTS[it]) }
}
/** The number the original app calls. */
private const val MAHINDRA = "1800 209 6006"
private class Field(val label: String, val value: String, val save: (String) -> Unit)

@Composable internal fun FindScreen(model: OpenSenseViewModel) { val data by model.garage.data.collectAsStateWithLifecycle(); val context = LocalContext.current; val room = LocalRoom.current; val spot = data.parked; val scope = rememberCoroutineScope(); var allowed by remember { mutableStateOf(TripService.permitted(context)) }; var saving by remember { mutableStateOf(false) }; var forget by remember { mutableStateOf(false) }
    val here = rememberPlace(allowed); val heading = rememberHeading(here); val away = remember(here, spot) { if (here == null || spot == null) null else FloatArray(2).also { android.location.Location.distanceBetween(here.latitude, here.longitude, spot.latitude, spot.longitude, it) } }
    val save = rememberAsk(*LOCATION) { allowed = TripService.permitted(context); if (!allowed) model.said.tryEmit("Saving the place needs Location.") else if (!saving) scope.launch { saving = true; val fix = PhoneLocation.current(context)
        if (fix == null) model.said.tryEmit("No location yet. Turn on Location and try outside.") else model.save({ it.copy(parked = ParkedPlace(fix.latitude, fix.longitude, fix.accuracy, System.currentTimeMillis())) }) { model.said.tryEmit("Place saved, within ${fix.accuracy.toInt()} m") }; saving = false } }
    val look = rememberAsk(*LOCATION) { allowed = TripService.permitted(context) }
    val always = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (context.has(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)) model.autoPark = true else { model.said.tryEmit("Choose “Allow all the time” so the place can be saved with Xuv 500 Sense closed.") } }
    var why by remember { mutableStateOf(false) }
    Page(if (room.phone) "" else "Find my car", right = { if (spot != null) Btn(if (saving) "Saving…" else "Save this spot", kind = Kind.CARD, icon = Ic.PIN, height = 48.dp, size = 15, enabled = !saving, onClick = save) }) {
        val flat = room.flat; val spotted = spot != null
        val way: @Composable () -> Unit = {
            if (spot == null) { Big("Where did you park?", if (flat) 30 else 34, line = 1.08f); Txt("Save the place when you leave. The app then points the way back.", color = C.muted, line = 1.4f); Btn(if (saving) "Finding this place…" else "Save this spot", Modifier.fillMaxWidth(), icon = Ic.PIN, enabled = !saving, onClick = save) }
            else {
                val metres = away?.get(0); val bearing = away?.get(1); val aim = if (bearing != null && heading != null) turn(heading, bearing) else null; var shown by remember { mutableFloatStateOf(0f) }; aim?.let { shown += turn(shown, it) }; val spin by animateFloatAsState(shown, label = "way"); val near = metres != null && metres < maxOf(15f, here?.accuracy ?: 0f)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) { val c = C
                    Canvas(Modifier.size(80.dp).semantics { contentDescription = aim?.let { "The car is: ${sideOf(it)}" } ?: "Direction not known" }) { drawCircle(c.card); val u = size.width / 92f; rotate(if (aim != null) spin else 0f) { drawPath(Path().apply { moveTo(46 * u, 20 * u); lineTo(62 * u, 66 * u); lineTo(46 * u, 56 * u); lineTo(30 * u, 66 * u); close() }, if (aim != null && !near) c.ice else c.line) } }
                    Column(Modifier.weight(1f)) { val far = metres != null && metres >= 1000; Row { Big(metres?.let { if (far) (it / 1000.0).one() else (it / if (it > 100) 10f else 1f).roundToInt().times(if (it > 100) 10 else 1).toString() } ?: "—", 52, Modifier.alignByBaseline(), max = 1); Txt(if (far) " km" else " m", Modifier.alignByBaseline(), 20, color = C.muted) }
                        Txt(when { !allowed -> "Location is off"; here == null -> "Finding where you are…"; near -> "It’s right here"; aim != null -> sideOf(aim); else -> "To the ${compass(bearing!!)}" }, color = C.muted) }
                    RoundBtn(Ic.TRASH, "Forget this place", back = C.card, color = C.muted) { forget = true } }
                var note by rememberSaveable(spot.time) { mutableStateOf(spot.note) }; LaunchedEffect(note) { if (note.trim() != spot.note) { kotlinx.coroutines.delay(700); model.save({ d -> d.copy(parked = d.parked?.copy(note = note.trim())) }) } }
                Row(Modifier.fillMaxWidth().height(50.dp).background(C.card, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Glyph(Ic.EDIT, 20.dp, C.muted); BasicTextField(note, { if (it.length <= 80) note = it }, Modifier.weight(1f).semantics { contentDescription = "Note about where you parked" }, textStyle = textStyle(17), singleLine = true, cursorBrush = SolidColor(C.ice), decorationBox = { inner -> Box { if (note.isEmpty()) Txt("Level, bay or landmark", size = 17, color = C.faint); inner() } }); Txt(spot.time.ago(), size = 14, color = C.muted) }
                if (allowed) Btn("Walk there", Modifier.fillMaxWidth(), icon = Ic.NAV) { if (!context.walkTo(spot.latitude, spot.longitude)) model.said.tryEmit("No maps app is available.") } else Btn("Allow location", Modifier.fillMaxWidth(), onClick = look)
            } }
        val rest: @Composable () -> Unit = { Places(model, here, look); Line()
            ToggleRow("Save the place by itself", model.autoPark, "When your phone leaves the car", height = 52.dp) { on -> if (!on) model.autoPark = false else if (android.os.Build.VERSION.SDK_INT < 29 && allowed || android.os.Build.VERSION.SDK_INT >= 29 && context.has(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)) model.autoPark = true else why = true } }
        if (flat) { Spacer(Modifier.weight(1f)); Row(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(36.dp)) { Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) { way() }; Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) { rest() } }; Spacer(Modifier.weight(1f)) }
        else { CarGap(if (spotted) 286.dp else 300.dp); Sheet(12.dp) { way(); rest() } }
    }
    if (forget) Confirm("Forget this place?", "The saved place and its note go away.", "Forget", { forget = false }) { model.save({ it.copy(parked = null) }) }
    if (why) AlertDialog({ why = false }, { TextButton({ why = false; if (!allowed) look() else if (android.os.Build.VERSION.SDK_INT >= 29) always.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) }) { Txt("Continue", weight = Bold, color = C.ice) } }, dismissButton = { TextButton({ why = false }) { Txt("Not now", weight = Bold, color = C.muted) } }, containerColor = C.card, title = { Txt("Location, all the time", size = 20, weight = Bold) },
        text = { Txt(if (allowed) "When your phone leaves the car, Xuv 500 Sense is usually closed. To note the place at that moment it needs Location set to “Allow all the time”. It looks once, only then, and the place stays on this phone." else "First allow Location while using Xuv 500 Sense. Then switch this on again to allow it all the time.", color = C.muted, line = 1.45f) })
}
/** Petrol, sharing where you are, and favourite places, as in the original's car finder. */
@Composable private fun Places(model: OpenSenseViewModel, here: android.location.Location?, look: () -> Unit) { val data by model.garage.data.collectAsStateWithLifecycle(); val context = LocalContext.current; var all by remember { mutableStateOf(false) }; var naming by remember { mutableStateOf(false) }; var removing by remember { mutableStateOf<SavedPlace?>(null) }
    val needsPlace: (() -> Unit) -> Unit = { go -> if (here != null) go() else if (!TripService.permitted(context)) look() else model.said.tryEmit("Still finding where you are. Try again in a moment.") }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("Petrol nearby", Modifier.weight(1f), Kind.SOFT, Ic.FUEL, 50.dp, 15) { if (!context.petrolNearby()) model.said.tryEmit("No maps app is available.") }
        Btn("Share my place", Modifier.weight(1f), Kind.SOFT, Ic.SHARE, 50.dp, 15) { needsPlace { context.shareText("Share my place", "I’m here: https://maps.google.com/?q=${here!!.latitude},${here.longitude}") } } }
    LinkRow("Favourite places", if (data.places.isEmpty()) "Add one" else "${data.places.size}", 48.dp) { all = true }
    val add = { if (data.places.size >= 50) model.said.tryEmit("That is the most Xuv 500 Sense can keep.") else needsPlace { all = false; naming = true } }
    if (all) AlertDialog({ all = false }, { TextButton({ add() }) { Txt("Add this place", weight = Bold, color = C.ice) } }, dismissButton = { TextButton({ all = false }) { Txt("Close", weight = Bold, color = C.muted) } }, containerColor = C.card, title = { Txt("Favourite places", size = 20, weight = Bold) },
        text = { if (data.places.isEmpty()) Txt("Save where you are now, and one tap brings you back there.", color = C.muted, line = 1.45f) else Column { Rows(data.places.size, 54.dp, 0.dp, if (LocalRoom.current.flat) 2 else 6) { i -> val p = data.places[i]; Row(verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f).tap(label = "Drive to ${p.name}") { if (!context.driveTo(p.latitude, p.longitude)) model.said.tryEmit("No maps app is available.") }.heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Glyph(Ic.STAR, 20.dp, C.muted); Txt(p.name, Modifier.weight(1f), 17, max = 1); Glyph(Ic.NAV, 18.dp, C.ice) }; RoundBtn(Ic.CLOSE, "Remove ${p.name}", back = Color.Transparent, color = C.muted) { removing = p } } } } })
    if (naming) Ask("Name this place", "", close = { naming = false }) { name -> val at = here; if (name.isNotBlank() && at != null) model.save({ it.copy(places = it.places + SavedPlace(name.take(60), at.latitude, at.longitude)) }) { model.said.tryEmit("$name is saved") } }
    removing?.let { p -> Confirm("Remove ${p.name}?", "Only the favourite goes.", "Remove", { removing = null }) { model.save({ it.copy(places = it.places - p) }) } }
}
/** You, in relation to the parked car in the middle. */
@Composable internal fun Around(room: Room) { val stage = LocalStage.current; val c = C
    Canvas(Modifier.fillMaxSize()) { val camera = stage.camera ?: return@Canvas; val a = camera.place(Pin.BONNET); val b = camera.place(Pin.TAILGATE); val at = Offset((a.first + b.first) / 2 * size.width, (a.second + b.second) / 2 * size.height - stage.scroll); val r = min(98.dp.toPx(), size.width * .25f)
        listOf(1f to 1f, 1.5f to .6f, 2f to .3f).forEach { (k, alpha) -> drawCircle(c.line.copy(alpha = alpha), r * k, at, style = Stroke(1.5.dp.toPx())) } } }
