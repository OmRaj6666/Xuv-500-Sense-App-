package org.opensense.app.ui

import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.opensense.app.OpenSenseViewModel
import org.opensense.app.garage.TripService
import org.opensense.car3d.Pin
import org.opensense.car3d.Window
import org.opensense.core.garage.*
import java.time.format.TextStyle
import java.util.Locale
import java.time.LocalDate
import kotlin.math.*

/** The recorded points as a line that fits its box. It shows the shape of the way, not streets. */
private fun fit(points: List<TrackPoint>, width: Float, height: Float, margin: Float): Pair<Path, List<Offset>> {
    val lat = points.minOf { it.latitude } to points.maxOf { it.latitude }; val lon = points.minOf { it.longitude } to points.maxOf { it.longitude }
    val middle = (lat.first + lat.second) / 2; val squeeze = cos(Math.toRadians(middle))
    val scale = min((width - margin * 2) / max((lon.second - lon.first) * squeeze, 1e-5), (height - margin * 2) / max(lat.second - lat.first, 1e-5))
    val at = points.map { Offset((width / 2 + (it.longitude - (lon.first + lon.second) / 2) * squeeze * scale).toFloat(), (height / 2 - (it.latitude - middle) * scale).toFloat()) }
    // A gap in the signal stays a gap: no line is invented across it.
    val path = Path().apply { at.forEachIndexed { i, p -> if (i == 0 || points[i].elapsedMillis - points[i - 1].elapsedMillis > 30_000) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
    return path to at
}
@Composable internal fun RouteArt(points: List<TrackPoint>, modifier: Modifier, weight: Dp = 5.dp, ends: Boolean = true) { val c = C
    Canvas(modifier.clearAndSetSemantics { if (ends) contentDescription = "The shape of your route" }) { if (points.size < 2) return@Canvas
        val (path, at) = fit(points, size.width, size.height, if (ends) 40.dp.toPx() else 4.dp.toPx())
        drawPath(path, c.ink, style = Stroke(weight.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (ends) { drawCircle(c.ink, 9.dp.toPx(), at.first()); drawCircle(c.ground, 5.dp.toPx(), at.first()); drawCircle(c.ice, 10.dp.toPx(), at.last()) } }
}
/** Speed between points, averaged a little, in km/h. */
private fun speeds(points: List<TrackPoint>): List<Float> {
    if (points.size < 3) return emptyList()
    val total = points.last().elapsedMillis - points.first().elapsedMillis; if (total <= 0) return emptyList()
    val bins = 60; val metres = DoubleArray(bins)
    points.zipWithNext { a, b -> if (b.elapsedMillis - a.elapsedMillis <= 30_000) metres[(((a.elapsedMillis - points.first().elapsedMillis) * bins / total).toInt()).coerceIn(0, bins - 1)] += TripAccumulator.metres(a.latitude, a.longitude, b.latitude, b.longitude) }
    val raw = metres.map { (it / (total / 1000.0 / bins) * 3.6).toFloat() }
    return raw.indices.map { i -> (raw.getOrElse(i - 1) { raw[i] } + raw[i] * 2 + raw.getOrElse(i + 1) { raw[i] }) / 4 }
}
@Composable internal fun SpeedChart(trip: TripRecord, modifier: Modifier) { val c = C; val v = remember(trip) { speeds(trip.points) }
    if (v.size > 2) Canvas(modifier.clearAndSetSemantics { contentDescription = "Speed during the trip, up to ${trip.maxKmh.roundToInt()} kilometres an hour" }) {
        val top = max(v.max(), 10f); val base = size.height - 2.dp.toPx(); fun at(i: Int) = Offset(size.width * i / (v.size - 1), base - v[i] / top * (size.height - 12.dp.toPx()))
        val line = Path().apply { moveTo(at(0).x, at(0).y); for (i in 1 until v.size) { val a = at(i - 1); val b = at(i); cubicTo((a.x + b.x) / 2, a.y, (a.x + b.x) / 2, b.y, b.x, b.y) } }
        drawPath(Path().apply { addPath(line); lineTo(size.width, base); lineTo(0f, base); close() }, c.card); drawPath(line, c.ink, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)); drawLine(c.line, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
    }
}
private val TripRecord.millis get() = (endedAt - startedAt).coerceAtLeast(0)
private val TripRecord.average get() = if (movingMillis > 0) distanceMetres / movingMillis * 3600 else 0.0

private class Week(val days: List<Pair<LocalDate, Double>>) { val total = days.sumOf { it.second } }
private fun week(trips: List<TripRecord>): Week { val today = LocalDate.now(zone); val by = trips.groupBy { it.startedAt.day() }; return Week((6 downTo 0L.toInt()).map { today.minusDays(it.toLong()) }.map { d -> d to by[d].orEmpty().sumOf { it.distanceMetres } / 1000 }) }
@Composable private fun WeekBars(week: Week, height: Dp, hanging: Boolean, modifier: Modifier = Modifier) { val most = week.days.maxOf { it.second }
    Row(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Kilometres each day: " + week.days.joinToString { (d, v) -> "${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${v.roundToInt()}" } }, Arrangement.spacedBy(10.dp), if (hanging) Alignment.Top else Alignment.Bottom) {
        week.days.forEach { (d, v) -> val peak = most > 0 && v == most; Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(if (most == 0.0) 3.dp else maxOf(3.dp, height * (v / most).toFloat())).background(if (peak) C.ink else C.line, if (hanging) RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp) else RoundedCornerShape(8.dp)))
            Txt(d.letter() + if (peak) " ${v.roundToInt()}" else "", size = 13, color = C.muted, max = 1) } } }
}
@Composable internal fun rememberRecorder(model: OpenSenseViewModel): () -> Unit { val context = LocalContext.current; val nav = LocalNav.current
    return rememberAsk(*LOCATION) { if (TripService.permitted(context)) runCatching { TripService.start(context) }.onSuccess { nav.go("record") }.onFailure { model.said.tryEmit("Android did not let the recording start. Try again.") } else model.said.tryEmit("Recording a trip needs Location.") } }
@Composable private fun StartTrip(model: OpenSenseViewModel, modifier: Modifier) { val now by TripService.state.collectAsStateWithLifecycle(); val start = rememberRecorder(model); val nav = LocalNav.current
    if (now.active) Btn("Recording, ${km(now.distance)} km", modifier, Kind.SOLID, Ic.ROUTE) { nav.go("record") } else Btn("Start a trip", modifier, icon = Ic.ROUTE, onClick = start) }
@Composable private fun Distance(value: String, text: String, size: Int) = Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Big(value, size, Modifier.alignByBaseline(), line = .95f, max = 1); Txt(text, Modifier.alignByBaseline(), 17, color = C.muted) }
@Composable private fun TripRow(trip: TripRecord, on: Boolean = false, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tap(onClick = onClick).semantics { selected = on }.heightIn(min = 74.dp).padding(vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    RouteArt(trip.points, Modifier.size(84.dp, 50.dp), 2.5.dp, false); Column { Txt("${km(trip.distanceMetres)} km", size = 18, weight = Bold); Txt("${trip.startedAt.dayName()}, ${minutes(trip.millis)}", size = 14, color = C.muted) } }

@Composable internal fun TripsScreen(model: OpenSenseViewModel) {
    val room = LocalRoom.current; val nav = LocalNav.current; val data by model.garage.data.collectAsStateWithLifecycle(); val drives by model.memory.drives.collectAsStateWithLifecycle(); val car = LocalCar.current
    val trips = remember(data.trips) { data.trips.sortedByDescending { it.startedAt } }; val week = remember(trips) { week(trips) }; val score = (car.v.ecoSense?.takeIf { car.near } ?: drives.lastOrNull()?.eco)?.score
    val eco: @Composable (Modifier) -> Unit = { m -> Btn(score?.let { "Score $it" } ?: "EcoSense", m, Kind.SOFT, Ic.LEAF) { nav.go("eco") } }
    val empty: @Composable () -> Unit = { Txt("No trips yet. Start one before you set off; it keeps going with the screen off.", color = C.muted, line = 1.45f) }
    when (room.window) {
        Window.PHONE -> Page("Trips", back = false, right = { Corner() }) {
            Box(Modifier.padding(horizontal = 24.dp)) { Distance(week.total.whole(), "km in seven days", 76) }
            CarGap(room.fraction(146), weight = false)
            Box(Modifier.padding(horizontal = 24.dp).fillMaxWidth().height(2.dp).background(C.faint)); WeekBars(week, 84.dp, true, Modifier.padding(horizontal = 24.dp).heightIn(min = 112.dp))
            Push()
            if (trips.isEmpty()) Box(Modifier.padding(horizontal = 24.dp)) { empty() }
            else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp), Arrangement.spacedBy(10.dp)) { trips.take(20).forEach { t ->
                Column(Modifier.width(158.dp).tap(RoundedCornerShape(24.dp)) { nav.go("trip:${t.id}") }.background(C.card).padding(14.dp), Arrangement.spacedBy(10.dp)) { RouteArt(t.points, Modifier.size(130.dp, 70.dp), 2.5.dp, false); Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { Txt("${km(t.distanceMetres)} km", size = 18, weight = Bold); Txt("${t.startedAt.dayName()}, ${minutes(t.millis)}", size = 13, color = C.muted, max = 1) } } } }
            Row(Modifier.padding(horizontal = 24.dp).padding(top = 16.dp, bottom = 18.dp), Arrangement.spacedBy(10.dp)) { StartTrip(model, Modifier.weight(1.4f)); eco(Modifier.weight(1f)) }
        }
        Window.PHONE_SIDEWAYS -> Box(Modifier.fillMaxSize()) {
            Box(Modifier.padding(start = 18.dp, top = 16.dp)) { Distance(week.total.whole(), "km in seven days", 60) }
            Column(Modifier.fillMaxWidth(.5f).padding(start = 18.dp).padding(top = room.height * .63f)) { Box(Modifier.fillMaxWidth().height(2.dp).background(C.faint)); WeekBars(week, 70.dp, true) }
            Page(panel = 320.dp, top = { Row(Modifier.fillMaxWidth().padding(top = 12.dp, end = 24.dp), Arrangement.End) { Corner() } }) { Column(Modifier.padding(end = 24.dp), Arrangement.spacedBy(8.dp)) {
                if (trips.isEmpty()) empty(); trips.take(2).forEach { TripRow(it) { nav.go("trip:${it.id}") }; Line() }; Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { StartTrip(model, Modifier.weight(1.4f)); eco(Modifier.weight(1f)) } } }
        }
        else -> { var chosen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }; val trip = trips.firstOrNull { it.id == chosen } ?: trips.firstOrNull(); val side = room.window == Window.TABLET_SIDEWAYS
            val list: @Composable ColumnScope.() -> Unit = { trips.take(if (side) 12 else 6).forEach { t -> TripRow(t, t.id == trip?.id) { chosen = t.id }; Line() } }
            val facts: @Composable ColumnScope.() -> Unit = { if (trip != null) { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) { Box(Modifier.weight(1f)) { Distance(km(trip.distanceMetres), "km in ${minutes(trip.millis)}, ${trip.startedAt.dayName().replaceFirstChar(Char::lowercase)}", 76) }; Btn("Details", kind = Kind.CARD, height = 48.dp) { nav.go("trip:${trip.id}") } }; TripFacts(trip); SpeedChart(trip, Modifier.fillMaxWidth().height(110.dp)) } else empty() }
            if (side) Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(332.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 28.dp, top = 28.dp, end = 4.dp, bottom = 28.dp), Arrangement.spacedBy(12.dp)) { Txt("Trips", Modifier.semantics { heading() }, 24, Bold); Distance(week.total.whole(), "km in seven days", 64); WeekBars(week, 96.dp, false); Spacer(Modifier.height(4.dp)); list(); StartTrip(model, Modifier.fillMaxWidth()); eco(Modifier.fillMaxWidth()) }
                Column(Modifier.weight(1f).fillMaxHeight().padding(start = 40.dp, end = 32.dp, top = 22.dp, bottom = 30.dp), Arrangement.spacedBy(18.dp)) { Row(Modifier.fillMaxWidth(), Arrangement.End) { Corner() }; Box(Modifier.weight(1f).fillMaxWidth()) { trip?.let { RouteArt(it.points, Modifier.fillMaxSize(), 4.dp) } }; facts() }
            } else Page(wide = true, top = { Row(Modifier.fillMaxWidth().height(84.dp).padding(start = 44.dp, end = 28.dp), verticalAlignment = Alignment.CenterVertically) { Txt("Trips", Modifier.weight(1f).semantics { heading() }, 24, Bold); Corner() } }) {
                trip?.let { RouteArt(it.points, Modifier.fillMaxWidth().height(room.height * .36f), 4.dp) }
                Column(Modifier.padding(horizontal = 44.dp), Arrangement.spacedBy(20.dp), content = facts); Push()
                Row(Modifier.padding(horizontal = 44.dp).padding(top = 24.dp, bottom = 30.dp), Arrangement.spacedBy(44.dp)) { Column(Modifier.weight(1f), content = list); Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) { Txt("${week.total.whole()} km in seven days", color = C.muted); WeekBars(week, 76.dp, false); StartTrip(model, Modifier.fillMaxWidth()); eco(Modifier.fillMaxWidth()) } }
            }
        }
    }
}
@Composable private fun TripFacts(t: TripRecord) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Fact("Average", t.average.whole(), Modifier.weight(1f), "km/h"); Fact("Moving", minutes(t.movingMillis), Modifier.weight(1f)); Fact("Hard braking", "${t.harshBrakes}", Modifier.weight(1f)) }

@Composable internal fun TripScreen(model: OpenSenseViewModel, id: String) {
    val data by model.garage.data.collectAsStateWithLifecycle(); val nav = LocalNav.current; val context = LocalContext.current; var asking by remember { mutableStateOf(false) }
    val trip = data.trips.firstOrNull { it.id == id }
    if (trip == null) { Page("Trip") { Note("This trip is not on this phone.") }; return }
    Page("${trip.startedAt.dayName()}, ${trip.startedAt.clock()}", panel = 420.dp, wide = false, right = {
        RoundBtn(Ic.SHARE, "Share this trip", back = C.card) { context.shareText("Share this trip", "${km(trip.distanceMetres)} km in ${minutes(trip.millis)} on ${trip.startedAt.day().words()}, ${trip.average.whole()} km/h on average.") }
        RoundBtn(Ic.TRASH, "Delete this trip", back = C.card) { asking = true } }) {
        val room = LocalRoom.current; val note = if (trip.interrupted) "The recording was cut short; this is what was saved until then. Distance and speed are GPS estimates." else "Distance and speed are GPS estimates."
        val chart: @Composable () -> Unit = { Row { Txt("Speed along the way", Modifier.weight(1f), 14, color = C.muted); Txt("Top ${trip.maxKmh.whole()} km/h", size = 14, color = C.muted) }; SpeedChart(trip, Modifier.fillMaxWidth().height(if (room.flat) 84.dp else 110.dp)); TripFacts(trip) }
        if (room.flat) Row(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 24.dp), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) { RouteArt(trip.points, Modifier.weight(1f).fillMaxHeight()); Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) { Distance(km(trip.distanceMetres), "km in ${minutes(trip.millis)}", 52); chart(); Txt(note, size = 13, color = C.muted) } }
        else { RouteArt(trip.points, Modifier.fillMaxWidth().height(if (room.beside) 170.dp else room.fraction(320)))
            Column(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(16.dp)) { Distance(km(trip.distanceMetres), "km in ${minutes(trip.millis)}", 64); chart() }
            Push(10.dp); Txt(note, Modifier.padding(horizontal = 24.dp).padding(bottom = 18.dp), 14, color = C.muted, line = 1.4f) }
    }
    if (asking) Confirm("Delete this trip?", "It cannot be brought back.", "Delete", { asking = false }) { model.save({ it.copy(trips = it.trips.filterNot { t -> t.id == id }) }) { nav.back() } }
}

/** The way driven so far, ending under the car and turned so that the car points along it. */
@Composable internal fun Road(room: Room) { val now by TripService.state.collectAsStateWithLifecycle(); val stage = LocalStage.current; val c = C
    Canvas(Modifier.fillMaxSize()) { val p = now.points.takeLast(600); val camera = stage.camera ?: return@Canvas; if (p.size < 2) return@Canvas
        val nose = camera.place(Pin.BONNET); val tail = camera.place(Pin.TAILGATE); val centre = Offset((nose.first + tail.first) / 2 * size.width, (nose.second + tail.second) / 2 * size.height - stage.scroll)
        val points = atan2((nose.second - tail.second) * size.height, (nose.first - tail.first) * size.width); val end = p.last(); val squeeze = cos(Math.toRadians(end.latitude))
        val local = p.map { Offset(((it.longitude - end.longitude) * squeeze * 111_195).toFloat(), (-(it.latitude - end.latitude) * 111_195).toFloat()) }
        val from = local.lastOrNull { it.getDistance() > 20 } ?: return@Canvas; val spin = points - atan2(-from.y, -from.x); val cs = cos(spin); val sn = sin(spin); val scale = .55.dp.toPx()
        val path = Path(); local.forEachIndexed { i, o -> val x = centre.x + (o.x * cs - o.y * sn) * scale; val y = centre.y + (o.x * sn + o.y * cs) * scale; if (i == 0 || p[i].elapsedMillis - p[i - 1].elapsedMillis > 30_000) path.moveTo(x, y) else path.lineTo(x, y) }
        drawPath(path, c.line, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)); drawPath(path, c.ink, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
}
@Composable internal fun RecordScreen(model: OpenSenseViewModel) { val now by TripService.state.collectAsStateWithLifecycle(); val context = LocalContext.current; val nav = LocalNav.current; val start = rememberRecorder(model)
    var time by remember { mutableLongStateOf(System.currentTimeMillis()) }; var was by remember { mutableStateOf(now.active) }
    LaunchedEffect(now.active) { while (now.active) { time = System.currentTimeMillis(); kotlinx.coroutines.delay(1_000) } }
    LaunchedEffect(now.active) { if (was && !now.active) now.savedId?.let { nav.replace("trip:$it") }; was = now.active }
    Page("", right = { if (now.active) Row(Modifier.background(C.card, CircleShape).height(48.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Box(Modifier.size(9.dp).background(C.red, CircleShape)); Txt("Recording", size = 15, weight = Bold) } }) {
        CarGap(320.dp)
        Sheet {
            val spent = if (now.active) (time - now.startedAt).coerceAtLeast(0) else 0
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
                Distance(km(now.distance).takeIf { now.active } ?: "0", "km", 80)
                Column(horizontalAlignment = Alignment.End) { Big("%d:%02d".format(spent / 60_000, spent / 1000 % 60), 26, line = 1.2f); Txt(if (now.active && spent > 60_000) "${(now.distance / spent * 3600).whole()} km/h average" else " ", size = 14, color = C.muted) }
            }
            if (now.active) Btn("Stop and save", Modifier.fillMaxWidth(), Kind.RED, Ic.STOP, 64.dp) { TripService.stop(context) } else Btn("Start a trip", Modifier.fillMaxWidth(), icon = Ic.ROUTE, height = 64.dp, onClick = start)
            Txt(if (now.active && now.points.isEmpty()) now.message else if (now.active) "Keeps going with the screen off." else if (now.message.startsWith("Ready")) "Start before you set off, then put the phone away." else now.message, Modifier.fillMaxWidth(), 14, color = C.muted, align = TextAlign.Center)
        }
    }
}

@Composable internal fun EcoScreen(model: OpenSenseViewModel) { val car = LocalCar.current; val drives by model.memory.drives.collectAsStateWithLifecycle(); val room = LocalRoom.current
    val live = car.v.ecoSense?.takeIf { car.near && it.score != null }; val eco = live ?: drives.lastOrNull()?.eco; val past = (if (live != null) drives.map { it.eco } else drives.dropLast(1).map { it.eco }).mapNotNull { it.score }
    Page("EcoSense", panel = 400.dp) { val flat = room.flat
        if (eco?.score == null) { CarGap(150.dp); Push(); Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), Arrangement.spacedBy(12.dp)) { Big("No score yet", 40); Txt("Your car works this score out while you drive. It appears here once the car has sent it.", color = C.muted, line = 1.45f); EcoMore(model) }; return@Page }
        val score = eco.score!!; val usual = if (past.size >= 2) past.average().roundToInt() else null
        val top: @Composable () -> Unit = { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) { Big("$score", if (room.beside) 96 else 124, line = .9f, max = 1); val ink = C.ink
            Txt(buildAnnotatedString { append("out of 100"); usual?.let { u -> append("\n"); withStyle(SpanStyle(ink, fontWeight = Bold)) { append(if (score == u) "The same" else "${abs(score - u)} ${if (score > u) "better" else "lower"}") }; append(if (score == u) " as usual" else " than usual") } }, Modifier.padding(bottom = 10.dp), color = C.muted, line = 1.45f, align = TextAlign.End) }
            val bars = (past + score).takeLast(10)
            if (bars.size > 2) { val low = (bars.min() - 12).coerceAtLeast(0)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Row(Modifier.fillMaxWidth().height(44.dp).clearAndSetSemantics { contentDescription = "Your last ${bars.size} drives scored between ${bars.min()} and ${bars.max()}" }, Arrangement.spacedBy(6.dp), Alignment.Bottom) { bars.forEachIndexed { i, v -> Box(Modifier.weight(1f).fillMaxHeight((v - low) / (bars.max() - low).toFloat()).background(if (i == bars.lastIndex) C.ink else C.line, RoundedCornerShape(5.dp))) } }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Txt("${bars.size - 1} drives ago", size = 13, color = C.muted); Txt(if (live != null) "This drive" else "Last drive", size = 13, color = C.muted) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Fact("Economy", eco.economy?.one() ?: "—", Modifier.weight(1f), "km/l"); Fact("Distance", eco.distanceKm?.whole() ?: "—", Modifier.weight(1f), "km"); Fact("Average", eco.averageSpeed?.toString() ?: "—", Modifier.weight(1f), "km/h") } }
        val noticed: @Composable () -> Unit = { Column { Txt("What the car noticed", Modifier.padding(bottom = 4.dp), 14, color = C.muted)
            listOf("Hard acceleration" to eco.accelerationEvents, "Hard braking" to eco.brakingEvents, "Late gear changes" to eco.gearEvents, "Riding the clutch" to eco.clutchEvents, "Too fast" to eco.overspeedEvents).filter { it.second != null }.forEachIndexed { i, (name, n) -> if (i > 0) Line()
                Row(Modifier.fillMaxWidth().height(36.dp).clearAndSetSemantics { contentDescription = "$name, $n times" }, verticalAlignment = Alignment.CenterVertically) { Txt(name, Modifier.weight(1f)); if (n!! > 6) Txt("$n", weight = Bold, color = C.amber) else Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { repeat(6) { Box(Modifier.size(11.dp).background(if (it < n) C.amber else C.line, CircleShape)) } } } } } }
        if (flat) { Spacer(Modifier.weight(1f)); Row(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(36.dp)) { Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) { top() }; Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) { noticed(); EcoMore(model) } }; Spacer(Modifier.weight(1f)) }
        else { CarGap(150.dp); Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 18.dp), Arrangement.spacedBy(16.dp)) { top(); noticed(); EcoMore(model) } }
    }
}
/** Who drives, how the drivers compare, every drive so far, and starting over: the original's EcoSense pages in one. */
@Composable private fun EcoMore(model: OpenSenseViewModel) { val drives by model.memory.drives.collectAsStateWithLifecycle(); val car = LocalCar.current
    var pick by remember { mutableStateOf(false) }; var name by remember { mutableStateOf(false) }; var all by remember { mutableStateOf(false) }; var clear by remember { mutableStateOf(false) }
    val known = (drives.map { it.driver } + model.driver).filter { it.isNotEmpty() }.distinct(); val ranks = drives.filter { it.driver.isNotEmpty() && it.eco.score != null }.groupBy { it.driver }.mapValues { (_, d) -> d.mapNotNull { it.eco.score }.average().roundToInt() }.toList().sortedByDescending { it.second }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn(model.driver.ifEmpty { "Driver" }, Modifier.weight(1f), Kind.SOFT, Ic.USER, 48.dp, 15) { if (known.isEmpty()) name = true else pick = true }
        if (drives.isNotEmpty()) Btn("Drives", Modifier.weight(1f), Kind.SOFT, Ic.ROUTE, 48.dp, 15) { all = true }
        if (car.near) RoundBtn(Ic.TRASH, "Clear the car’s own records", color = C.muted) { clear = true } }
    if (all) AlertDialog({ all = false }, { TextButton({ all = false }) { Txt("Close", weight = Bold, color = C.ice) } }, containerColor = C.card, title = { Txt(count(drives.size, "drive"), size = 20, weight = Bold) }, text = { val flat = LocalRoom.current.flat; val list = remember(drives) { drives.asReversed() }; Column {
        // Who drives best comes first, once there is more than one driver.
        ranks.take(if (flat) 1 else 3).takeIf { ranks.size > 1 }?.forEachIndexed { i, (who, score) -> Row(Modifier.fillMaxWidth().height(36.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Txt("${i + 1}", Modifier.width(16.dp), color = C.muted); Txt("$who, on average", Modifier.weight(1f), max = 1); Txt("$score", weight = Bold, color = C.ice) } }
        Rows(list.size, 42.dp, 0.dp, if (flat) 3 else 7) { i -> val d = list[i]; Box { Line(); Row(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Txt(d.time.day().words(), Modifier.weight(1f), color = C.muted, max = 1); Txt(listOfNotNull(d.driver.ifEmpty { null }, d.eco.distanceKm?.let { "${it.one()} km" }).joinToString(), size = 14, color = C.muted, max = 1); Txt("${d.eco.score}", Modifier.width(34.dp), weight = Bold, align = TextAlign.End) } } } } })
    if (pick) Pick("Who is driving?", known + "Someone else…", known.indexOf(model.driver), { pick = false }) { if (it < known.size) model.driver = known[it] else name = true }
    if (name) Ask("Driver’s name", "", close = { name = false }) { if (it.isNotBlank()) model.driver = it.take(30) }
    if (clear) Confirm("Clear the car’s records?", "This asks the head unit to start its EcoSense records again. The drives saved on this phone stay.", "Clear", { clear = false }) { model.actions.resetEcoSense(); model.said.tryEmit("Asked the car to clear its records") }
}
