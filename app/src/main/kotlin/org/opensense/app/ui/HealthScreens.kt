package org.opensense.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.opensense.app.OpenSenseViewModel
import org.opensense.car3d.*
import org.opensense.core.alerts.*
import org.opensense.core.garage.HealthSwitches
import org.opensense.core.model.*
import org.opensense.core.session.HealthAsk
import org.opensense.core.session.VehicleLink
import kotlin.math.*

val HealthPart.organ get() = when (this) { HealthPart.ENGINE -> Organ.ENGINE; HealthPart.BATTERY -> Organ.BATTERY; HealthPart.FUEL -> Organ.TANK; HealthPart.FILTER -> Organ.FILTER; HealthPart.BRAKES -> Organ.BRAKES }
val HealthPart.shot get() = when (this) { HealthPart.ENGINE, HealthPart.FILTER -> Shot.HEALTH_HOT; HealthPart.BATTERY -> Shot.HEALTH_BATTERY; HealthPart.FUEL -> Shot.HEALTH_FUEL; HealthPart.BRAKES -> Shot.HEALTH_BRAKES }
/** The four parts with a screen of their own, in the order of the picker. */
internal enum class PartPage(val route: String, val label: String, val icon: Ic, val shot: Shot) { ENGINE("engine", "Engine", Ic.ENGINE, Shot.HEALTH_ENGINE), BATTERY("battery", "Battery", Ic.BATTERY, Shot.HEALTH_BATTERY), BRAKES("brakes", "Brakes", Ic.BRAKE, Shot.HEALTH_BRAKES), FUEL("fuel", "Fuel", Ic.FUEL, Shot.HEALTH_FUEL);
    companion object { fun of(route: String) = entries.firstOrNull { it.route == route } ?: ENGINE } }
private class Lamp(val label: String, val icon: Ic, vararg val items: HealthItem)
private val LAMPS = listOf(Lamp("Engine", Ic.ENGINE, HealthItem.ENGINE_LAMP), Lamp("Oil", Ic.OIL, HealthItem.OIL), Lamp("Battery", Ic.BATTERY, HealthItem.CHARGE), Lamp("Brakes", Ic.BRAKE, HealthItem.BRAKE_FLUID, HealthItem.BRAKE_WEAR), Lamp("ABS", Ic.ABS, HealthItem.ABS, HealthItem.EBD),
    Lamp("Grip", Ic.GRIP, HealthItem.ESC), Lamp("Airbag", Ic.AIRBAG, HealthItem.AIRBAG), Lamp("Fuel water", Ic.WATER, HealthItem.WATER), Lamp("Air filter", Ic.FILTER, HealthItem.AIR_FILTER), Lamp("System", Ic.WARN, HealthItem.SYSTEM_LAMP))

/** What the Car screen says about it, in a word. */
@Composable internal fun healthText(car: CarNow): Pair<String, Color> { val found = car.alerts.filter { it.kind == AlertKind.HEALTH }
    return when { car.setup.normal == null -> "Set up" to if (car.near) C.ice else C.muted; car.health == null -> "—" to C.muted; found.any { it.key == "health-hot" } -> "Too hot" to C.red; found.any { it.stop } -> "Stop" to C.red; found.isNotEmpty() -> "Check" to C.amber; else -> "Fine" to C.ink } }
/** Stands on the pages of Car health that show readings, until it has worked in real cars. */
@Composable private fun Beta() = Box(Modifier.border(1.dp, C.faint, CircleShape).padding(horizontal = 9.dp, vertical = 3.dp)) { Txt("Beta", size = 13, weight = Medium, color = C.muted, max = 1) }
@Composable private fun Live() { val car = LocalCar.current; val on = car.health != null; Row(Modifier.padding(end = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Beta(); Spacer(Modifier.width(2.dp)); Box(Modifier.size(7.dp).background(if (on) C.ice else C.faint, CircleShape)); Txt(if (car.demo) "Demo" else if (on) "Live" else "Waiting", size = 14, color = C.muted) } }
@Composable private fun Title(text: String, color: Color = C.ink) { val room = LocalRoom.current; Big(text, if (room.flat) 30 else 38, color = color, line = 1.1f) }
@Composable private fun Words(text: String, size: Int = 16, color: Color = C.muted) = Txt(text, size = size, color = color, line = 1.45f)
/** Everything under the car, at the bottom of an upright page and in the middle of a panel. */
@Composable private fun ColumnScope.Foot(gap: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) { CarGap(270.dp); Column(Modifier.padding(horizontal = 24.dp).padding(bottom = if (LocalRoom.current.flat) 0.dp else 24.dp), Arrangement.spacedBy(gap), content = content) }
@Composable private fun Pair2(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { a(Modifier.weight(1f)); b(Modifier.weight(1f)) }

@Composable private fun LampGrid(health: HealthView?, only: Ic? = null, stop: Boolean = false) { val high = if (LocalRoom.current.flat) 54.dp else 62.dp
    Column { Line(); Spacer(Modifier.height(6.dp)); LAMPS.chunked(5).forEach { line -> Row { line.forEach { lamp -> val state = if (only != null) (if (lamp.icon == only) HealthState.FAULT else HealthState.GOOD) else health?.state(*lamp.items) ?: HealthState.UNKNOWN
        val color = when (state) { HealthState.FAULT -> if (stop) C.red else C.amber; HealthState.GOOD -> C.muted; HealthState.UNKNOWN -> C.line }
        Column(Modifier.weight(1f).height(high).semantics(true) { stateDescription = when (state) { HealthState.FAULT -> "Check"; HealthState.GOOD -> "Good"; HealthState.UNKNOWN -> "Not known" } }, Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Glyph(lamp.icon, 24.dp, color); Txt(lamp.label, size = 13, color = if (state == HealthState.UNKNOWN) C.faint else color, max = 1) } } } } } }

@Composable internal fun HealthScreen(model: OpenSenseViewModel) { val car = LocalCar.current; val nav = LocalNav.current; var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(car.link.health) { if (asked && car.link.health == HealthAsk.ANSWERED && car.setup.normal == null) { asked = false; nav.go("healthcheck") } }
    when {
        car.isType1 -> Page("Car health") { Foot {
            Title("Not available on\nType 1 XUV500")
            Words("Type 1 Visteon (2011–early 2015) head units do not include the BlueSense Car Health test mode found on 2015+ New Age units.")
            Btn("Back to Car", Modifier.fillMaxWidth()) { nav.go("car") }
        } }
        car.setup.watching -> HealthNow(car)
        else -> HealthFirst(model, car) { if (model.hub.askHealth()) asked = true }
    } }
@Composable private fun HealthFirst(model: OpenSenseViewModel, car: CarNow, ask: () -> Unit) { val nav = LocalNav.current; val flat = LocalRoom.current.flat; val state = car.link.health; val ready = car.demo || car.link.link == VehicleLink.ACTIVE
    Page("Car health", right = { Box(Modifier.padding(end = 10.dp)) { Beta() } }) { Foot { when {
        state == HealthAsk.ASKING -> { Title("Asking your car…"); Words("This takes a few seconds."); Waiting(); Btn("Stop", Modifier.fillMaxWidth(), Kind.SOFT) { model.hub.stopAskingHealth() } }
        state == HealthAsk.SILENT -> { Title("Your car did\nnot answer"); Words("Its head unit may not share these readings. Everything else in Xuv 500 Sense works as before, and Health leaves your Car screen.")
            Pair2({ m -> Btn("Ask again", m, onClick = ask) }, { m -> Btn("Done", m, Kind.SOFT) { nav.go("car") } }); Words("You can try again any time from Settings, Connection.", 14) }
        car.setup.normal != null -> { Title("Car health is off"); Words("Xuv 500 Sense is not asking your car for these readings."); Btn("Turn it on", Modifier.fillMaxWidth()) { model.hub.changeHealth { it.copy(on = true) } } }
        state == HealthAsk.ANSWERED -> { Title("Your car answered"); Words("Compare a few readings with the dashboard once. Then Xuv 500 Sense knows what is normal for your car."); Btn("Compare now", Modifier.fillMaxWidth()) { nav.go("healthcheck") } }
        else -> { Title("Can your car\ntell you more?"); Words(if (flat) "Engine, battery, fluids and warning lamps. Still being tested, so it may not work in your car." else "Gear, engine temperature, battery, fluids and warning lamps. This is still being tested, so it may not work in your car yet.")
            Column { listOf(Ic.KEY to "Park and switch the engine on", Ic.SHIELD to "Xuv 500 Sense only reads, it changes nothing").forEach { (icon, text) -> if (icon == Ic.KEY) Line(); Row(Modifier.heightIn(min = if (flat) 38.dp else 46.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Glyph(icon, 22.dp, C.muted); Txt(text) } } }
            if (ready) Btn("Ask the car", Modifier.fillMaxWidth(), height = if (flat) 50.dp else 62.dp, onClick = ask) else Btn("Connect first", Modifier.fillMaxWidth(), icon = Ic.BT, height = if (flat) 50.dp else 62.dp) { nav.go("connect") } }
    } } } }
@Composable private fun Waiting() { val at by if (calm()) remember { mutableFloatStateOf(.3f) } else rememberInfiniteTransition(label = "wait").animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "wait")
    BoxWithConstraints(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(C.line).semantics { contentDescription = "Waiting for the car"; progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }) { Box(Modifier.offset(x = maxWidth * .58f * at).fillMaxHeight().fillMaxWidth(.42f).background(C.ice, CircleShape)) } }

@Composable private fun HealthNow(car: CarNow) { val nav = LocalNav.current; val h = car.health; val found = car.alerts.filter { it.kind == AlertKind.HEALTH }; val worst = found.firstOrNull(); val room = LocalRoom.current
    Page("Car health", panel = if (room.flat) 352.dp else 420.dp, right = { Live() }) { Foot(if (room.flat) 10.dp else 16.dp) {
        val dark = LAMPS.count { l -> h != null && h.state(*l.items) == HealthState.UNKNOWN }
        Column(if (worst != null) Modifier.tap { nav.go("healthproblem:${worst.key}") } else Modifier, Arrangement.spacedBy(6.dp)) {
            Title(when { h == null -> if (car.near) "Waiting for\nyour car" else "Not connected"; worst != null -> worst.title; !h.live.running -> "The engine is off"; !h.live.settled -> "Lamp test…"; dark > 0 -> "No fault found"; else -> "Everything looks fine" }, if (worst == null) C.ink else if (worst.stop) C.red else C.amber)
            Words(when { h == null -> if (car.near) "It has not sent its test readings yet." else "Its health appears here when your car is connected."; worst != null -> worst.detail + if (found.size > 1) ". And ${found.size - 1} more." else "."; !h.live.running -> "Xuv 500 Sense checks the lamps once it runs."; !h.live.settled -> "All lamps light up for a moment after the start."
                dark > 0 -> "${count(dark, "lamp is", "lamps are")} not known for your car."; else -> "No warning lamps are lit." }, if (room.flat) 14 else 16) }
        if (room.window == Window.TABLET_SIDEWAYS) Column { PartPage.entries.forEach { p -> val (value, note) = partLine(p, car); Line(); Row(Modifier.fillMaxWidth().tap { nav.go("healthpart:${p.route}") }.heightIn(min = 66.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Glyph(p.icon, 26.dp, C.ice); Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(p.label, size = 17, weight = Bold); Txt(note, size = 14, color = C.muted, max = 1) }; Txt(value, size = 26, weight = FontLight) } } }
        LampGrid(h, stop = worst?.stop == true)
        Pair2({ m -> Btn("All readings", m, Kind.SOFT, height = 52.dp) { nav.go("healthlist") } }, { m -> Btn("Alerts", m, Kind.SOFT, Ic.BELL, 52.dp) { nav.go("healthalerts") } })
    } } }
@Composable private fun partLine(p: PartPage, car: CarNow): Pair<String, String> { val h = car.health; return when (p) {
    PartPage.ENGINE -> (h?.temperature?.let { "$it°" } ?: "—") to listOfNotNull(h?.words(HealthItem.RPM), h?.words(HealthItem.OIL)?.let { "oil pressure ${it.lowercase()}" }).joinToString().ifEmpty { "Not known" }
    PartPage.BATTERY -> (h?.words(HealthItem.VOLTAGE) ?: "—") to when (h?.state(HealthItem.CHARGE)) { HealthState.GOOD -> "Charging"; HealthState.FAULT -> "Not charging"; else -> "Not known" }
    PartPage.BRAKES -> brakes(h) to "Fluid, pads and ABS"
    PartPage.FUEL -> (h?.words(HealthItem.FUEL) ?: "—") to when (h?.state(HealthItem.WATER)) { HealthState.GOOD -> "No water in the fuel"; HealthState.FAULT -> "Water in the fuel"; else -> "Not known" } } }
private fun brakes(h: HealthView?) = when (h?.state(HealthItem.BRAKE_FLUID, HealthItem.BRAKE_WEAR, HealthItem.ABS)) { HealthState.GOOD -> "Good"; HealthState.FAULT -> "Check"; else -> "—" }

/** The four values standing on the car itself; a tap flies the camera there. */
@Composable internal fun HealthTags(room: Room) { val car = LocalCar.current; val nav = LocalNav.current; val stage = LocalStage.current; val h = car.health ?: return
    val at = when (room.window) { Window.PHONE -> listOf(-74 to 22, 96 to 0, 118 to 0, -56 to -14); Window.TABLET -> listOf(-110 to 40, 120 to 0, 150 to 0, -84 to -10); Window.PHONE_SIDEWAYS -> listOf(-62 to 30, 74 to 0, 96 to 0, -44 to -16); Window.TABLET_SIDEWAYS -> listOf(-110 to 40, 130 to 0, 170 to 0, -84 to -10) }
    val bad = car.alerts.filter { it.kind == AlertKind.HEALTH }
    fun colour(part: HealthPart, c: Tokens) = bad.firstOrNull { it.part == part }?.let { if (it.stop) c.red else c.amber } ?: c.ink
    val c = C
    listOf(Triple(Pin.ENGINE, "Engine" + (h.temperature?.let { " $it°" } ?: ""), HealthPart.ENGINE to "engine"), Triple(Pin.BATTERY, h.words(HealthItem.VOLTAGE) ?: "Battery", HealthPart.BATTERY to "battery"), Triple(Pin.TANK, "Fuel" + (h.words(HealthItem.FUEL)?.let { " $it" } ?: ""), HealthPart.FUEL to "fuel"),
        Triple(Pin.BRAKE, "Brakes" + brakes(h).let { if (it == "—") "" else " ${it.lowercase()}" }, HealthPart.BRAKES to "brakes")).forEachIndexed { i, (pin, text, to) -> key(pin) { Tag(stage, PinLabel(pin, text, colour(to.first, c), at[i].first, at[i].second) { nav.go("healthpart:${to.second}") }) } } }

@Composable private fun Gauge(at: Float?, low: Float, high: Float, from: String, to: String, middle: String = "Normal", color: Color = C.ink) { val c = C; val place by animateFloatAsState((at ?: 0f).coerceIn(0f, 1f), label = "gauge")
    Column(Modifier.semantics(true) { contentDescription = if (at == null) "Not known" else if (at in low..high) "Inside the normal range" else "Outside the normal range" }, Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(18.dp)) { val r = 9.dp.toPx(); val y = size.height / 2; val wide = 4.dp.toPx(); fun x(v: Float) = r + (size.width - 2 * r) * v
            drawLine(c.line, Offset(x(0f), y), Offset(x(1f), y), wide, StrokeCap.Round); drawLine(c.ice, Offset(x(low), y), Offset(x(high), y), wide, StrokeCap.Round); if (at != null) { drawCircle(c.ground, r + 4.dp.toPx(), Offset(x(place), y)); drawCircle(color, r, Offset(x(place), y)) } }
        Box(Modifier.fillMaxWidth().clearAndSetSemantics {}) { Txt(from, size = 13, color = C.muted); if (middle.isNotEmpty()) Txt(middle, Modifier.align(androidx.compose.ui.BiasAlignment((low + high - 1) * 1.1f, 0f)), 13, color = C.muted); Txt(to, Modifier.align(Alignment.CenterEnd), 13, color = C.muted) } } }
@Composable private fun Figure(value: String, unit: String, word: String, color: Color = C.ice) = Row(Modifier.fillMaxWidth()) { Big(value, if (LocalRoom.current.flat) 60 else 88, Modifier.alignByBaseline(), line = .95f, max = 1); Txt(" $unit", Modifier.alignByBaseline().weight(1f), 21, color = C.muted, max = 1); Txt(word, Modifier.alignByBaseline(), 17, Bold, color, max = 1) }
@Composable private fun Facts(vararg list: Pair<String, String?>) = Column { list.toList().chunked(3).forEach { line -> Line(); Row(Modifier.height(IntrinsicSize.Min)) { line.forEachIndexed { i, (label, value) -> if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(C.line))
    Column(Modifier.weight(1f).padding(start = if (i > 0) 14.dp else 0.dp, top = 11.dp, bottom = 11.dp), Arrangement.spacedBy(3.dp)) { Txt(label, size = 13, color = C.muted, max = 1); Txt(value ?: "—", size = 17, weight = Medium, color = if (value == "Check") C.amber else if (value == null) C.muted else C.ink, max = 1) } } } } }
@Composable internal fun PartScreen() { val car = LocalCar.current; val nav = LocalNav.current; val h = car.health; val flat = LocalRoom.current.flat
    // Kept while this page fades out, when the route is already another one.
    var part by remember { mutableStateOf(PartPage.of(nav.detail)) }; if (nav.name == "healthpart") part = PartPage.of(nav.detail)
    val bad = car.alerts.filter { it.kind == AlertKind.HEALTH }; @Composable fun tone(p: HealthPart) = bad.firstOrNull { it.part == p }?.let { if (it.stop) C.red else C.amber }
    Page(part.label, panel = if (flat) 380.dp else 420.dp, right = { Live() }) { Foot(if (flat) 10.dp else 18.dp) {
        when (part) {
            PartPage.ENGINE -> { val t = h?.temperature; val hot = tone(HealthPart.ENGINE); Figure(t?.let { "$it°" } ?: "—", "", if (t == null) "Not known" else if (t >= HealthAlerts.TOO_HOT) "Too hot" else if (t > 104) "Hot" else if (t < 70) "Warming up" else "Normal", hot ?: C.ice); Gauge(t?.let { (it - 46) / 80f }, .375f, .725f, "Cold", "Hot", color = hot ?: C.ink)
                Facts("Engine speed" to h?.words(HealthItem.RPM), "Oil pressure" to h?.words(HealthItem.OIL), "Gear" to h?.words(HealthItem.GEAR)) }
            PartPage.BATTERY -> { val v = h?.volts; val weak = tone(HealthPart.BATTERY); Figure(v?.one() ?: "—", if (v == null) "" else "volts", when { v == null -> "Not known"; weak != null -> "Check"; h.live.running -> "Charging"; else -> "Engine off" }, weak ?: C.ice); Gauge(v?.let { ((it - 10) / 5.4).toFloat() }, .56f, .90f, "Weak", "Too high", color = weak ?: C.ink)
                Facts("Charge lamp" to h?.words(HealthItem.CHARGE), "Key battery" to h?.words(HealthItem.KEY_BATTERY), "Engine" to h?.let { if (it.live.running) "On" else "Off" }) }
            PartPage.BRAKES -> { Figure(brakes(h), "", "", C.ice); Facts("Brake fluid" to h?.words(HealthItem.BRAKE_FLUID), "Pads" to h?.words(HealthItem.BRAKE_WEAR), "ABS" to h?.words(HealthItem.ABS), "Grip control" to h?.words(HealthItem.ESC), "Balance" to h?.words(HealthItem.EBD), "Pedal" to h?.words(HealthItem.BRAKE_PEDAL)) }
            PartPage.FUEL -> { val f = h?.fuel; Figure(f?.let { "${(it * 100).roundToInt()}" } ?: "—", if (f == null) "" else "%", car.v.range?.let { "$it km left" } ?: ""); Gauge(f?.toFloat(), .15f, 1f, "Empty", "Full", ""); Facts("Water in fuel" to h?.state(HealthItem.WATER)?.let { when (it) { HealthState.GOOD -> "None"; HealthState.FAULT -> "Check"; else -> null } }, "Air filter" to h?.words(HealthItem.AIR_FILTER), "Economy" to car.v.economy?.let { "$it km/l" }) }
        }
        Row(Modifier.fillMaxWidth().background(C.card, RoundedCornerShape(30.dp)).padding(4.dp), Arrangement.spacedBy(4.dp)) { PartPage.entries.forEach { p -> val on = p == part
            Column(Modifier.weight(1f).height(if (flat) 52.dp else 60.dp).clip(RoundedCornerShape(26.dp)).background(if (on) C.raised else Color.Transparent).selectable(on, role = Role.Tab) { nav.swap("healthpart:${p.route}") }, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Glyph(p.icon, 21.dp, if (on) C.ink else C.muted); Txt(p.label, size = 13, weight = Bold, color = if (on) C.ink else C.muted, max = 1) } } }
    } } }

@Composable internal fun HealthListScreen() { val car = LocalCar.current; val nav = LocalNav.current; val h = car.health; val room = LocalRoom.current; var group by rememberSaveable { mutableIntStateOf(0) }; val items = HealthItem.entries.filter { it.group.ordinal == group }; val wide = if (room.flat) 2 else 1
    Page("All readings", panel = 460.dp, paged = true, right = { if (room.flat) { Beta(); Btn("Compare again", kind = Kind.CARD, height = 44.dp, size = 15) { nav.go("healthcheck") } } else Live() }) {
        Choices(HealthGroup.entries.map { it.label }, group, Modifier.padding(horizontal = 24.dp)) { group = it }
        val cell: @Composable RowScope.(String, String, String, Int, Color) -> Unit = { a, b, c, size, color -> Txt(a, Modifier.weight(1f), size, color = if (size < 16) C.muted else C.ink, max = 1); Txt(b, Modifier.padding(start = 8.dp), size, if (size < 16) androidx.compose.ui.text.font.FontWeight.Normal else Bold, color, max = 1); Txt(c, Modifier.width(76.dp), if (size < 16) size else 14, color = C.muted, align = TextAlign.End, max = 1) }
        Row(Modifier.padding(horizontal = 24.dp).padding(top = if (room.flat) 6.dp else 14.dp, bottom = 6.dp), Arrangement.spacedBy(36.dp)) { repeat(wide) { Row(Modifier.weight(1f)) { cell("Reading", "Now", "Car sent", 13, C.muted) } } }
        key(group) { Rows((items.size + wide - 1) / wide, if (room.flat) 38.dp else if (room.beside) 40.dp else 46.dp) { i -> Row(Modifier.fillMaxSize(), Arrangement.spacedBy(36.dp)) { repeat(wide) { k -> val item = items.getOrNull(i + k * ((items.size + wide - 1) / wide)); Box(Modifier.weight(1f).fillMaxHeight()) { if (item != null) { Line(); val words = h?.words(item)
            Row(Modifier.fillMaxSize().semantics(true) {}, verticalAlignment = Alignment.CenterVertically) { cell(item.label, words ?: "—", (h?.live ?: car.v.health)?.get(item)?.toString() ?: "Nothing", 16, if (words == null) C.muted else if (words == "Check") C.amber else C.ink) } } } } } } }
        if (!room.flat) Column(Modifier.padding(horizontal = 24.dp).padding(top = 10.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp)) { Txt("A dash means Xuv 500 Sense does not know what the number stands for. Your vehicle number is never read or saved.", size = 14, color = C.muted, line = 1.35f); Btn("Compare with the dash again", Modifier.fillMaxWidth(), Kind.SOFT, height = 52.dp) { nav.go("healthcheck") } }
    } }

/** Turns raw numbers into readings, once, with the user's eyes on the dashboard. */
@Composable internal fun CompareScreen(model: OpenSenseViewModel) { val car = LocalCar.current; val nav = LocalNav.current; val room = LocalRoom.current; val live = car.v.health.takeIf { car.near }
    var seen by remember { mutableStateOf(HealthSeen()) }; LaunchedEffect(live) { live?.let { seen += it } }
    val at = remember { mutableStateMapOf<HealthItem, Int>() }; val said = remember { mutableStateMapOf<HealthItem, Boolean>() }; val kept = remember { mutableStateMapOf<HealthItem, Scale>() }; var lamps by remember { mutableStateOf<Boolean?>(null) }
    val options = HealthGuess.ASKED.associateWith { HealthGuess.options(it, seen) }; val ready = seen.last != null; val left = HealthGuess.ASKED.count { options.getValue(it).isNotEmpty() && it !in said } + if (lamps == null) 1 else 0
    fun shown(item: HealthItem): String? { val s = kept[item] ?: options.getValue(item).let { it.getOrNull((at[item] ?: 0).coerceAtMost(it.size - 1)) } ?: return null; val v = s.of(seen.last?.get(item) ?: return null)
        return when (item) { HealthItem.RPM -> "%,d rpm".format((v / 10).roundToInt() * 10); HealthItem.FUEL -> HealthGuess.fuel(v); HealthItem.TEMPERATURE -> "In the middle"; else -> "%,d km".format(v.toInt()) } }
    fun pick(item: HealthItem, same: Boolean) { val list = options.getValue(item); val now = (at[item] ?: 0).coerceAtMost(list.size - 1)
        if (same) { said[item] = true; kept[item] = kept[item] ?: list[now] } else if (item !in said && now + 1 < list.size) at[item] = now + 1 else { said[item] = false; kept -= item } }
    val rows: List<@Composable () -> Unit> = HealthGuess.ASKED.map<HealthItem, @Composable () -> Unit> { item -> { CompareRow(item.label, if ((at[item] ?: 0) > 0 && item !in said) ", or this?" else "", shown(item) ?: if (!ready) "—" else if (item == HealthItem.TEMPERATURE) "Still cold" else "Not clear", said[item], "Same", "Different", ready && options.getValue(item).isNotEmpty()) { pick(item, it) } } } +
        @Composable { CompareRow("Dashboard", "", "All lamps off?", lamps, "Yes", "No", ready) { lamps = it } }
    val can = ready && left == 0 && lamps == true
    val note = when { live == null -> "Waiting for your car to send its readings."; !live.running && !ready -> "Start the engine first. Then wait a few seconds."; !ready -> "A few seconds, until the lamp test is over."; lamps == false -> "Fix the lit lamp first, then compare again. Xuv 500 Sense needs to see the car when all is well."; left > 0 -> "$left left to compare"
        !seen.revved && !car.demo -> "Press the accelerator gently once before you save. It shows Xuv 500 Sense which numbers follow the engine."; said[HealthItem.TEMPERATURE] == null -> "The engine is still cold. Compare again when it is warm to add its temperature."; said.any { !it.value } -> "What did not match stays hidden and sends no alerts."; else -> "Xuv 500 Sense now knows what normal looks like." }
    val save = { model.hub.changeHealth { old -> HealthSetup(true, HealthNormal.of(seen, kept.toMap(), old.normal?.belt), true) }; nav.go("health") }
    Page("Compare once", panel = 460.dp) { Spacer(Modifier.weight(1f)); Column(Modifier.padding(horizontal = 24.dp).padding(bottom = if (room.flat) 12.dp else 22.dp), Arrangement.spacedBy(if (room.flat) 8.dp else 14.dp)) {
        if (!room.flat) Title("It answered"); Words(if (room.flat) "Look at the dashboard and tell Xuv 500 Sense which readings are right." else "The car sends numbers without units. Look at the dashboard and tell Xuv 500 Sense which ones are right.")
        if (room.flat) rows.chunked(2).forEachIndexed { i, two -> Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) { two.forEach { Box(Modifier.weight(1f)) { it() } }; if (two.size == 1) Column(Modifier.weight(1f).align(Alignment.CenterVertically)) { Words(note, 14) } } } else { Column { rows.forEach { it() } }; Box(Modifier.heightIn(min = 40.dp)) { Words(note, 14) } }
        Btn("Save as normal", Modifier.fillMaxWidth(), height = if (room.flat) 48.dp else 60.dp, enabled = can, onClick = save)
    } } }
@Composable private fun CompareRow(label: String, more: String, value: String, answer: Boolean?, yes: String, no: String, on: Boolean, pick: (Boolean) -> Unit) { val flat = LocalRoom.current.flat
    Column { Line(); Row(Modifier.fillMaxWidth().height(if (flat) 58.dp else 72.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(label + more, size = 14, color = C.muted, max = 1); Txt(value, size = if (flat) 18 else 21, weight = Medium, color = if (!on || answer == false) C.muted else C.ink, max = 1) }
        if (on) Row(Modifier.background(C.card, CircleShape).padding(3.dp)) { listOf(true to yes, false to no).forEach { (which, text) -> val chosen = answer == which
            Box(Modifier.height(if (flat) 44.dp else 46.dp).clip(CircleShape).background(if (chosen) (if (which) C.ink else C.amber) else Color.Transparent).selectable(chosen, role = Role.RadioButton) { pick(which) }.semantics { contentDescription = "$label $text" }.padding(horizontal = if (text.length < 4) 20.dp else 13.dp), Alignment.Center) { Txt(text, Modifier.clearAndSetSemantics {}, 14, Bold, if (chosen) C.ground else C.muted, max = 1) } } } } } }

@Composable internal fun HealthAlertsScreen(model: OpenSenseViewModel) { val data by model.garage.data.collectAsStateWithLifecycle(); val on = data.warnings.health; val car = LocalCar.current; val nav = LocalNav.current; val normal = car.setup.normal; var belt by remember { mutableStateOf(false) }; val high = if (LocalRoom.current.flat) 48.dp else 46.dp
    fun save(change: HealthSwitches.() -> HealthSwitches) = model.save({ it.copy(warnings = it.warnings.copy(health = it.warnings.health.change())) })
    Page("Health alerts", panel = 440.dp, paged = true) { Flow {
        Column(Modifier.padding(bottom = 8.dp).background(C.card, RoundedCornerShape(24.dp)).padding(16.dp), Arrangement.spacedBy(12.dp)) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Glyph(Ic.WARN, 20.dp, C.red); Txt("Stop now", Modifier.weight(1f), weight = Bold, color = C.red); Txt("Always on, with sound", size = 14, color = C.muted, max = 1) }
            // What this car's numbers do not tell is not promised either.
            Row { listOf(Triple(Ic.ENGINE, "Engine\ntoo hot", normal?.scales?.containsKey(HealthItem.TEMPERATURE)), Triple(Ic.OIL, "Oil\npressure", normal?.codes?.containsKey(HealthItem.OIL)), Triple(Ic.BRAKE, "Brake\nfluid", normal?.codes?.containsKey(HealthItem.BRAKE_FLUID)), Triple(Ic.BATTERY, "Not\ncharging", normal?.codes?.containsKey(HealthItem.CHARGE))).forEach { (icon, text, known) ->
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Glyph(icon, 24.dp, if (known == true) C.ink else C.faint); Txt(if (known == true) text else text.substringBefore('\n') + "\nnot known", size = 13, color = if (known == true) C.ink else C.faint, align = TextAlign.Center, line = 1.2f) } } } }
        listOf<Triple<String, Boolean, HealthSwitches.(Boolean) -> HealthSwitches>>(Triple("Engine and system lamp", on.engine) { copy(engine = it) }, Triple("Brake pads, ABS and grip", on.brakes) { copy(brakes = it) }, Triple("Airbag lamp", on.airbag) { copy(airbag = it) }, Triple("Weak battery", on.battery) { copy(battery = it) }, Triple("Water in fuel", on.water) { copy(water = it) },
            Triple("Air filter blocked", on.filter) { copy(filter = it) }, Triple("Key battery, or key left the car", on.key) { copy(key = it) }, Triple("Seat belt open while moving", on.belt) { copy(belt = it) }, Triple("Suggest a gear in Drive", on.shift) { copy(shift = it) })
            .forEachIndexed { i, (name, now, set) -> Column { if (i > 0) Line(); ToggleRow(name, now, size = 16, height = high) { v -> if (i == 7 && v && normal?.belt == null) belt = true else save { set(v) } } } }
        Btn("See an example", Modifier.fillMaxWidth().padding(top = 8.dp), Kind.SOFT, height = 50.dp) { nav.go("healthproblem:example") }
        Spacer(Modifier.height(14.dp))
    } }
    if (belt) { val now = car.v.health?.get(HealthItem.DRIVER_BELT); AlertDialog({ belt = false }, { if (now != null && normal != null) TextButton({ belt = false; model.hub.changeHealth { h -> h.copy(normal = h.normal?.copy(belt = now)) }; save { copy(belt = true) } }) { Txt("It is fastened", weight = Bold, color = C.ice) } }, dismissButton = { TextButton({ belt = false }) { Txt("Not now", weight = Bold, color = C.muted) } }, containerColor = C.card,
        title = { Txt("Is your belt fastened?", size = 20, weight = Bold) }, text = { Txt(if (now != null && normal != null) "Fasten your own seat belt now. Xuv 500 Sense remembers what the car sends, so it knows when it is open." else "Set up Car health and connect first. Then Xuv 500 Sense can learn what the car sends with your belt fastened.", color = C.muted, line = 1.45f) }) }
}

internal val EXAMPLE = CarAlert("example", AlertKind.HEALTH, "Engine is too hot", "Stop when it is safe, switch off and let it cool. Do not open the coolant cap", urgent = true, part = HealthPart.ENGINE, stop = true)
internal fun problem(route: String, car: CarNow) = route.substringAfter(':', "").let { key -> if (key == "example") EXAMPLE else car.alerts.firstOrNull { it.key == key } }
@Composable internal fun ProblemScreen(model: OpenSenseViewModel, key: String) { val car = LocalCar.current; val nav = LocalNav.current; val context = LocalContext.current; val found = problem("x:$key", car); var last by remember { mutableStateOf(found) }; if (found != null) last = found; val example = key == "example"; val a = last; val flat = LocalRoom.current.flat
    Page(if (example) "Example" else "Car health", panel = if (flat) 390.dp else 420.dp, right = { if (!example) Live() }) { Foot(if (flat) 10.dp else 16.dp) {
        if (a == null) { Title("Nothing to see here"); Words("Your car does not report this any more."); Btn("Car health", Modifier.fillMaxWidth()) { nav.go("health") }; return@Foot }
        Title(a.title, if (found == null) C.muted else if (a.stop) C.red else C.amber); Words(if (found == null) "Your car does not report this any more." else a.detail + ".", if (flat) 15 else 17, if (found == null) C.muted else C.ink)
        LampGrid(car.health, if (example) Ic.ENGINE else null, a.stop)
        val garage = a.stop || a.key in setOf("health-engine", "health-system", "health-airbag", "health-abs", "health-grip")
        Pair2({ m -> if (garage) Btn("Garages nearby", m, icon = Ic.PIN.takeIf { !flat }) { if (!context.garagesNearby()) model.said.tryEmit("No maps app is available.") } else Btn("Add a reminder", m) { nav.go("reminderadd") } }, { m -> Btn(if (example) "Close" else "Hide this drive", m, Kind.SOFT) { if (!example) model.hideDrive(a.key); nav.back() } })
    } } }

/** Engine speed around the road speed, with the gear below. */
@Composable internal fun RevDial(speed: String, health: HealthView, size: Dp, shift: Boolean) { val c = C; val rpm = health.rpm ?: 0; val at by animateFloatAsState((rpm / 5000f).coerceIn(0f, 1f), spring(stiffness = Spring.StiffnessLow), label = "rev"); val next = health.shiftTo?.takeIf { shift }; val gear = health.gear; val red = C.red.copy(alpha = .45f)
    Box(Modifier.size(size).semantics { contentDescription = "Engine speed $rpm" }, Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val w = 7.dp.toPx(); val box = Size(this.size.width - w, this.size.height - w); val from = Offset(w / 2, w / 2); fun arc(a: Float, b: Float, color: Color) = drawArc(color, 150f + 240 * a, 240 * (b - a), false, from, box, style = Stroke(w, cap = StrokeCap.Round))
            arc(0f, 1f, c.line); arc(.88f, 1f, red); if (at > .002f) arc(0f, at, if (rpm > 4400) c.red else c.ink) }
        val r = size.value * .41f; (0..5).forEach { i -> val angle = Math.toRadians(150.0 + i * 48); Txt("$i", Modifier.offset((r * cos(angle)).toFloat().dp, (r * sin(angle)).toFloat().dp), (size.value * .045f).toInt().coerceIn(13, 22), color = C.muted) }
        Column(Modifier.offset(y = -size * .05f), horizontalAlignment = Alignment.CenterHorizontally) { Big(speed, (size.value * .36f).toInt(), line = .95f, max = 1); Txt("km/h", size = if (size > 420.dp) 20 else 16, color = C.muted) }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = size * .03f).heightIn(min = 36.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { if (gear != null) Txt(if (gear == 0) "N" else "$gear", size = if (size > 420.dp) 60 else 40, weight = Medium, line = 1f)
            if (next != null) Row(Modifier.background(C.ice, CircleShape).padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Glyph(if (next > (gear ?: 0)) Ic.UP else Ic.DOWN, 18.dp, C.ground, 2.2f); Txt("Shift to $next", weight = Bold, color = C.ground, max = 1) } }
    } }
