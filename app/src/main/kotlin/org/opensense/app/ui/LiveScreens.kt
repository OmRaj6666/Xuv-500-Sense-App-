package org.opensense.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.opensense.app.OpenSenseViewModel
import org.opensense.app.media.StreamingBridge
import org.opensense.app.sos.Sos
import org.opensense.car3d.Window
import org.opensense.core.alerts.AlertKind
import org.opensense.core.model.*
import org.opensense.core.sos.SosPhase
import java.time.temporal.ChronoUnit

@Composable internal fun StatusLine(modifier: Modifier = Modifier) {
    val car = LocalCar.current; val nav = LocalNav.current
    val dot = when (car.phase) { Phase.DEMO -> C.ice; Phase.LIVE -> C.mint; else -> C.muted }
    val pulsing = car.phase == Phase.LIVE || car.phase == Phase.WAITING
    Row(
        modifier.tap(CircleShape) { nav.go(if (car.phase == Phase.AWAY) "connect" else "link") }
            .cockpitCard(CircleShape, C.card, if (car.phase == Phase.LIVE) C.mint else null)
            .heightIn(min = 42.dp).padding(start = 10.dp, end = 14.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        StatusPulse(dot, pulsing, 7.dp)
        Txt(if (car.demo && LocalRoom.current.beside) "Demo" else car.status, size = 13, weight = Medium, color = if (car.phase == Phase.LIVE) C.ink else C.muted, max = 1)
    }
}
/** The most serious thing first; a running SOS comes before everything. */
@Composable internal fun AlertLine(model: OpenSenseViewModel) {
    val car = LocalCar.current; val nav = LocalNav.current; val sos by Sos.state.collectAsStateWithLifecycle()
    val shown = car.alerts.filter { it.key !in model.hidden }
    val row: @Composable (String, Color, () -> Unit) -> Unit = { text, color, go -> Row(Modifier.fillMaxWidth().tap(onClick = go).heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Glyph(Ic.WARN, 20.dp, color); Txt(text, Modifier.weight(1f), 17, Bold, color); Glyph(Ic.NEXT, 18.dp, color) } }
    when {
        sos.phase == SosPhase.RUNNING -> row("SOS is running", C.red) { nav.go("running") }
        shown.isNotEmpty() -> row(shown[0].title + if (shown.size > 1) ", and ${shown.size - 1} more" else "", if (shown[0].stop) C.red else C.amber) { nav.go(if (shown[0].kind == AlertKind.HEALTH) "healthproblem:${shown[0].key}" else "warnings") }
        else -> Box(Modifier.fillMaxWidth().tap { nav.go("warnings") }.heightIn(min = 48.dp), Alignment.CenterStart) { Txt(when (car.phase) {
            Phase.WAITING -> if (car.link.link == org.opensense.core.session.VehicleLink.ACTIVE) "Waiting for the first readings…" else "Connecting to your car…"
            Phase.AWAY -> car.seenAt?.let { "Seen ${it.ago()}. These are the last readings." } ?: "Connect once and your car appears here."
            else -> "Nothing needs your attention" }, color = C.muted) }
    }
}
private fun economy(v: LiveVehicle) = v.economy?.let { "$it km/l" } ?: "—"
@Composable private fun lightsText(car: CarNow): Pair<String, Color> {
    if (!car.near) return "—" to C.muted
    val park = car.v.parkLamp; val auto = car.v.lamps
    return when {
        park == 1 -> "Park on" to C.amber
        auto == 1 -> "Auto on" to C.ice
        park == 0 || auto == 0 -> "Off" to C.ink
        else -> "—" to C.muted
    }
}
@Composable private fun tyreText(car: CarNow): Pair<String, Color> { val n = car.alerts.count { it.kind == AlertKind.TYRE }; return if (n > 0) (if (n == 1) car.alerts.first { it.kind == AlertKind.TYRE }.title.substringAfterLast(' ').let { "1 $it" } else "$n need air") to C.amber
    else if (car.noTyreSensors) "No sensors" to C.muted
    // Without pressures the car only says that it has no complaint, which a car without sensors says too.
    else if (car.v.tyres == null) (if (car.v.tyreAlerts == null) "—" else "No alert") to C.muted else "Fine" to if (car.near) C.ink else C.muted }

@Composable internal fun FactLine(label: String, value: String, color: Color = C.ink, height: Dp = 50.dp, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().tap(onClick = onClick).heightIn(min = height), Arrangement.SpaceBetween, Alignment.CenterVertically) { Txt(label, color = C.muted); Txt(value, size = 18, weight = Bold, color = color) }
@Composable internal fun TempRow(model: OpenSenseViewModel, size: Int = 22, tight: Boolean = false, onOpen: (() -> Unit)? = null) {
    val car = LocalCar.current; val can = car.near && !car.isType1 && car.v.climate?.target != null
    Row(if (tight) Modifier else Modifier.fillMaxWidth(), if (tight) Arrangement.spacedBy(10.dp) else Arrangement.SpaceBetween, Alignment.CenterVertically) {
        RoundBtn(Ic.MINUS, "Cooler", size = 52.dp, enabled = can) { model.actions.warmer(-.5) }
        val text = car.target?.let { "${it.one()}°" } ?: "—"; val color = if (car.waits(org.opensense.core.control.Control.TEMPERATURE)) C.muted else C.ink
        Box(Modifier.widthIn(min = 76.dp).heightIn(min = 52.dp).then(if (onOpen != null) Modifier.tap(label = "Open climate", onClick = onOpen) else Modifier).semantics { liveRegion = LiveRegionMode.Polite; stateDescription = if (color == Color.Unspecified) "" else "Temperature $text" }, Alignment.Center) {
            if (size > 30) Big(text, size, color = color, max = 1) else Txt(text, size = size, weight = Medium, color = color, max = 1)
        }
        RoundBtn(Ic.PLUS, "Warmer", size = 52.dp, enabled = can) { model.actions.warmer(.5) }
    }
}
@Composable internal fun PlayRow(model: OpenSenseViewModel, play: Dp, side: Dp) {
    val car = LocalCar.current; val context = LocalContext.current
    val stream by StreamingBridge.state.collectAsStateWithLifecycle()
    val useStream = stream.playing || (!car.near && stream.hasSession) || (car.source == 3 && stream.hasSession)
    val can = if (useStream) true else car.near
    val playing = if (useStream) stream.playing else car.playing
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        if (useStream) RoundBtn(Ic.PREV, "Previous", size = side, back = Color.Transparent, glyph = 28.dp) { StreamingBridge.skip(context, false) }
        else SkipBtn(model, false, side, can)
        PlayBtn(playing, play, enabled = can) {
            if (useStream) StreamingBridge.playPause(context) else model.actions.play(car.playing != true)
        }
        if (useStream) RoundBtn(Ic.SKIP, "Next", size = side, back = Color.Transparent, glyph = 28.dp) { StreamingBridge.skip(context, true) }
        else SkipBtn(model, true, side, can)
    }
}
/** A tap changes the track; held, it runs through the track until let go, where the source can do that. */
@Composable private fun SkipBtn(model: OpenSenseViewModel, forward: Boolean, size: Dp, can: Boolean) { val seeks = LocalCar.current.v.media?.seekable == true; var held by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (held) model.actions.seek(null) } }
    Box(Modifier.size(size).clip(CircleShape).background(if (held) C.raised else Color.Transparent).pointerInput(can, seeks) { if (can) detectTapGestures(onLongPress = if (seeks) { _ -> held = true; model.actions.seek(forward) } else null,
        onPress = { tryAwaitRelease(); if (held) { held = false; model.actions.seek(null) } }) { model.actions.skip(forward) } }
        .semantics(true) { role = Role.Button; contentDescription = if (forward) "Next" else "Previous"; if (can) onClick { model.actions.skip(forward); true } else disabled() }, Alignment.Center) { Glyph(if (forward) Ic.SKIP else Ic.PREV, 28.dp, if (can) C.ink else C.faint) } }
@Composable internal fun NowTitle(size: Int) { val m = LocalCar.current.v.media; val car = LocalCar.current
    val (title, sub) = when {
        m == null -> "—" to if (car.near) "Nothing received yet" else "Shown when your car is connected"
        car.source == 4 -> (m.station ?: "Radio") to listOfNotNull(bandName(m.radioBand).ifEmpty { null }, m.preset?.takeIf { it in 1..6 }?.let { "preset $it" }).joinToString()
        else -> (m.title?.ifBlank { null } ?: "No title sent") to "From " + (SOURCES.firstOrNull { it.code == car.source }?.label ?: "the car")
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Big(title, if (title.length > 14) size * 6 / 10 else size, max = 2); Txt(sub, color = C.muted) }
}
/** What is on right now, and one tap to all of it. */
@Composable internal fun MediaBar(model: OpenSenseViewModel, height: Dp = 62.dp) {
    val car = LocalCar.current; val nav = LocalNav.current; val context = LocalContext.current
    val stream by StreamingBridge.state.collectAsStateWithLifecycle()
    val m = car.v.media; val from = SOURCES.firstOrNull { it.code == car.source }
    val useStream = stream.playing || (!car.near && stream.hasSession) || (car.source == 3 && stream.hasSession && m?.title.isNullOrBlank())
    val title = when {
        useStream -> stream.title?.ifBlank { null } ?: stream.appName ?: "Streaming"
        car.source == 4 -> listOfNotNull(m?.station ?: "Radio", bandName(m?.radioBand).ifEmpty { null }).joinToString("  ")
        else -> m?.title?.ifBlank { null } ?: "Media"
    }
    val sub = when {
        useStream -> listOfNotNull(stream.artist?.ifBlank { null }, stream.appName).joinToString(" · ").ifEmpty { "Streaming" }
        from == null -> "Radio, USB, Spotify & more"
        car.playing == false -> (if (car.source == 4) "Muted, " else "Paused, ") + from.label
        else -> from.label
    }
    val playing = if (useStream) stream.playing else car.playing == true
    val canPlay = if (useStream) true else car.near
    val canSkip = if (useStream) true else car.near
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().height(height).tap(shape, label = "Open media") { nav.go(if (useStream) "streaming" else "media") }
            .cockpitCard(shape, C.raised, if (playing) C.ice.copy(alpha = .5f) else null)
            .padding(start = 8.dp, end = 4.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        if (useStream) StreamingArt(stream.art, height - 16.dp, C.ice, 14.dp)
        else Box(Modifier.size(height - 16.dp).background(C.card, RoundedCornerShape(15.dp)).border(1.dp, C.rim, RoundedCornerShape(15.dp)), Alignment.Center) { Glyph(from?.icon ?: Ic.MUSIC, 22.dp, C.ice) }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (playing) EqBars(true, if (useStream) C.mint else C.ice)
                Txt(title, Modifier.weight(1f, fill = false), weight = Bold, max = 1)
            }
            Txt(sub, size = 12, color = C.muted, max = 1)
        }
        PlayBtn(playing, 44.dp, enabled = canPlay) { if (useStream) StreamingBridge.playPause(context) else model.actions.play(car.playing != true) }
        RoundBtn(Ic.SKIP, "Next", size = 48.dp, back = Color.Transparent, enabled = canSkip, glyph = 24.dp) { if (useStream) StreamingBridge.skip(context, true) else model.actions.skip(true) }
    }
}
@Composable internal fun TyreGrid(size: Int = 42, gap: Dp = 12.dp) { val car = LocalCar.current; val low = car.alerts.mapNotNull { it.wheel }
    Column(verticalArrangement = Arrangement.spacedBy(gap)) { listOf(Wheel.FRONT_LEFT to Wheel.FRONT_RIGHT, Wheel.REAR_LEFT to Wheel.REAR_RIGHT).forEach { (a, b) -> Row { listOf(a, b).forEach { w ->
        Column(Modifier.weight(1f)) { Big(car.v.tyre(w)?.psi?.let(car.unit::show) ?: "—", size, color = if (w in low) C.amber else C.ink); Txt(w.label, size = 14, color = C.muted) } } } } }
}

@Composable internal fun CarScreen(model: OpenSenseViewModel) {
    val room = LocalRoom.current; val nav = LocalNav.current; val car = LocalCar.current
    val lights = lightsText(car); val tyres = tyreText(car); val quiet = if (car.near) C.ink else C.muted
    // Clean header: hide the Connected badge once live; show a Connect button when away.
    val showStatus = car.phase == Phase.WAITING
    val facts = listOfNotNull(Triple("Economy", economy(car.v) to quiet, "fuel"), Triple("Lights", lights, "doors"), Triple("Tyres", tyres, "tyres").takeIf { !car.noTyreSensors || !car.offersHealth }, Triple("Health", healthText(car), "health").takeIf { car.offersHealth })
    val connect: @Composable () -> Unit = { Btn("Connect", Modifier.fillMaxWidth(), icon = Ic.BT, height = 62.dp) { nav.go("connect") } }
    if (room.phone) Page(top = { Row(Modifier.fillMaxWidth().height(76.dp).padding(start = 24.dp, end = 14.dp), if (showStatus) Arrangement.SpaceBetween else Arrangement.End, Alignment.CenterVertically) { if (showStatus) StatusLine(); Corner() } }) {
        CarGap(330.dp)
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 14.dp), Arrangement.spacedBy(14.dp)) {
            AlertLine(model)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                facts.forEach { (label, value, to) ->
                    val shape = RoundedCornerShape(18.dp)
                    val warn = value.second == C.amber || value.second == C.red
                    Column(
                        Modifier.weight(if (facts.size > 3 && to == "fuel") 1.15f else 1f)
                            .tap(shape) { nav.go(to) }
                            .cockpitCard(shape, C.card, if (warn) value.second else null)
                            .padding(horizontal = 11.dp, vertical = 12.dp),
                        Arrangement.spacedBy(3.dp),
                    ) {
                        Txt(label, size = 12, color = C.muted, max = 1)
                        Txt(value.first, size = if (facts.size > 3) 15 else 17, weight = Bold, color = value.second, max = 1)
                    }
                }
            }
            if (car.phase == Phase.AWAY) connect() else {
                MediaBar(model)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { TempRow(model, tight = true) { nav.go("climate") }; Btn("Drive", Modifier.weight(1f), Kind.SOFT, Ic.WHEEL, 52.dp) { nav.go("drive") } }
            }
        }
    } else if (room.window == Window.TABLET) Page(wide = true, top = { Row(Modifier.fillMaxWidth().height(84.dp).padding(start = 36.dp, end = 28.dp), if (showStatus) Arrangement.SpaceBetween else Arrangement.End, Alignment.CenterVertically) { if (showStatus) StatusLine(); Corner() } }) {
        CarGap(room.height * .46f)
        Row(Modifier.padding(horizontal = 44.dp).padding(bottom = 30.dp), Arrangement.spacedBy(44.dp)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) { AlertLine(model); TyreGrid(); Line(); Column { FactLine("Economy", economy(car.v), quiet) { nav.go("fuel") }; Line(); FactLine("Lights", lights.first, lights.second) { nav.go("doors") }; if (car.offersHealth) { Line(); healthText(car).let { (text, color) -> FactLine("Health", text, color) { nav.go("health") } } } } }
            Column(Modifier.weight(1f), Arrangement.spacedBy(18.dp)) {
                if (car.phase == Phase.AWAY) { Txt("Climate and media appear here when your car is connected.", color = C.muted, line = 1.45f); connect() }
                else { TempRow(model, 48); FanRow(model); Line(); NowTitle(44); PlayRow(model, 72.dp, 60.dp); Btn("Drive view", Modifier.fillMaxWidth(), Kind.SOFT, Ic.WHEEL) { nav.go("drive") } }
            }
        }
    } else { val big = room.window == Window.TABLET_SIDEWAYS
        Page(panel = if (big) 344.dp else 336.dp, top = { Row(Modifier.fillMaxWidth().padding(top = if (big) 22.dp else 12.dp, end = 24.dp), Arrangement.End, Alignment.CenterVertically) { if (!big && showStatus) StatusLine(Modifier.weight(1f)); Corner() } }) {
            Column(Modifier.padding(end = 24.dp), Arrangement.spacedBy(if (big) 14.dp else 8.dp)) {
                if (big && showStatus) StatusLine(); AlertLine(model)
                if (big) { TyreGrid(); Line() }
                if (big) Column { FactLine("Economy", economy(car.v), quiet) { nav.go("fuel") }; Line(); FactLine("Lights", lights.first, lights.second) { nav.go("doors") }; Line(); if (car.offersHealth) { healthText(car).let { (text, color) -> FactLine("Health", text, color) { nav.go("health") } }; Line() } }
                else Column { Line(); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { facts.forEach { (label, value, to) ->
                    Column(Modifier.weight(if (facts.size > 3 && to == "fuel") 1.3f else 1f).tap { nav.go(to) }.padding(vertical = 8.dp), Arrangement.spacedBy(2.dp)) { Txt(label, size = 13, color = C.muted); Txt(value.first, size = if (facts.size > 3) 16 else 17, weight = Medium, color = value.second, max = 1) } } }; Line() }
                if (car.phase == Phase.AWAY) connect() else {
                    if (big) { TempRow(model, 44) { nav.go("climate") }; Line(); NowTitle(40); PlayRow(model, 68.dp, 56.dp); Btn("Drive view", Modifier.fillMaxWidth(), Kind.SOFT, Ic.WHEEL, 50.dp) { nav.go("drive") } }
                    else { MediaBar(model, 56.dp); Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { TempRow(model, tight = true) { nav.go("climate") }; Btn("Drive", Modifier.weight(1f), Kind.SOFT, Ic.WHEEL, 52.dp) { nav.go("drive") } } }
                }
            }
        }
    }
}

/** Open or closed, written next to each door. Drawn with the car, so the words stay beside it when it turns. */
@Composable internal fun BoxScope.DoorLabels(room: Room) {
    val stage = LocalStage.current; val car = LocalCar.current; val known = car.near && car.v.open != null
    Box(Modifier.fillMaxSize().then(Modifier)) {
        Opening.entries.forEach { o ->
            val side = when (o) { Opening.FRONT_LEFT, Opening.REAR_LEFT -> -1; Opening.FRONT_RIGHT, Opening.REAR_RIGHT -> 1; else -> 0 }
            Column(Modifier.layout { measurable, _ ->
                val placed = measurable.measure(androidx.compose.ui.unit.Constraints())
                layout(0, 0) {
                    val at = stage.camera?.place(o.pin) ?: return@layout; val box = stage.size
                    val px = at.first * box.width; val py = at.second * box.height - stage.scroll; val edge = 16.dp.roundToPx()
                    val x = when (side) { 0 -> px - placed.width / 2f; -1 -> if (room.window == Window.PHONE) edge.toFloat() else px - 74.dp.toPx() - placed.width; else -> if (room.window == Window.PHONE) box.width - edge - placed.width.toFloat() else px + 74.dp.toPx() }
                    // Above the nose and below the tail, clear of the car itself.
                    val y = when (o) { Opening.BONNET -> py - 104.dp.toPx() * box.width / (390.dp.toPx() * if (room.window == Window.PHONE) 1f else 1.7f) - placed.height; Opening.TAILGATE -> py + 22.dp.toPx(); else -> py - placed.height / 2f - (if (o in car.open && room.window == Window.PHONE) 46.dp.toPx() else 0f) }
                    placed.place(x.toInt().coerceAtLeast(4), y.toInt())
                }
            }, horizontalAlignment = when (side) { -1 -> Alignment.Start; 1 -> Alignment.End; else -> Alignment.CenterHorizontally }) {
                val open = o in car.open
                Txt(o.short, size = 13, color = C.muted); Txt(if (!known) "—" else if (open) "Open" else "Closed", size = 17, weight = Bold, color = if (open) C.amber else if (known) C.ink else C.muted)
            }
        }
    }
}
@Composable internal fun DoorsScreen(model: OpenSenseViewModel) = Page("Lights and wipers", panel = 330.dp) {
    val car = LocalCar.current; val v = car.v
    CarGap(360.dp)
    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), Arrangement.spacedBy(18.dp)) {
        if (!car.near) Txt("Connect to see lamps and wipers live.", size = 18, weight = FontLight, color = C.muted, line = 1.35f)
        Line()
        fun onOff(value: Int?) = if (!car.near || value == null) "—" else if (value == 1) "On" else "Off"
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Fact("Park lamps", onOff(v.parkLamp), Modifier.weight(1f), size = 17); Fact("Auto lamps", onOff(v.lamps), Modifier.weight(1f), size = 17); Fact("Auto wipers", onOff(v.wipers), Modifier.weight(1f), size = 17)
        }
        if (car.demo) { var next by remember { mutableIntStateOf(3) }; Btn("Try it: open or close a door", Modifier.fillMaxWidth(), Kind.SOFT) { val o = car.open.firstOrNull() ?: Opening.entries[next].also { next = (next + 1) % Opening.entries.size }; model.hub.toggleDemo(o) } }
    }
}

@Composable internal fun TyresScreen(model: OpenSenseViewModel) = Page("Tyres", panel = 350.dp) {
    val car = LocalCar.current; val room = LocalRoom.current; val low = car.alerts.mapNotNull { it.wheel }
    val hasAnyPsi = Wheel.entries.any { it != Wheel.SPARE && car.v.tyre(it)?.psi != null }
    val one: @Composable (Wheel, Alignment.Horizontal) -> Unit = { w, side ->
        val t = car.v.tyre(w)
        val sub = when {
            t?.temperature != null -> "${t.temperature} °C"
            hasAnyPsi && t?.psi == null -> "No signal"
            else -> " "
        }
        Column(horizontalAlignment = side) {
            Txt(w.label, size = 14, color = C.muted)
            Big(t?.psi?.let(car.unit::show) ?: "—", 58, color = if (w in low) C.amber else if (t?.psi == null) C.muted else C.ink)
            Txt(sub, size = 13, color = if (sub == "No signal") C.amber else C.muted)
        }
    }
    if (!room.beside) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 6.dp), Arrangement.SpaceBetween) { one(Wheel.REAR_LEFT, Alignment.Start); one(Wheel.FRONT_LEFT, Alignment.End) }
        CarGap(230.dp)
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.SpaceBetween) { one(Wheel.REAR_RIGHT, Alignment.Start); one(Wheel.FRONT_RIGHT, Alignment.End) }
    }
    Column(Modifier.padding(horizontal = 24.dp).padding(top = if (room.beside) 0.dp else 20.dp, bottom = if (room.flat) 0.dp else 20.dp), Arrangement.spacedBy(if (room.flat) 8.dp else 18.dp)) {
        if (room.beside) if (room.flat) TyreGrid(34, 4.dp) else TyreGrid()
        Txt(tyreSentence(car), size = if (room.flat) 15 else 17, line = 1.4f)
        if (!room.flat) car.v.tyre(Wheel.SPARE)?.psi?.let { Txt("Spare ${car.unit.show(it)} ${car.unit.label}", size = 14, color = C.muted) }
        Choices(PressureUnit.entries.map { it.label }, car.unit.ordinal) { model.unit = PressureUnit.entries[it] }
    }
}
@Composable private fun tyreSentence(car: CarNow) = buildAnnotatedString {
    val amber = SpanStyle(C.amber, fontWeight = Bold); val road = Wheel.entries.filter { it != Wheel.SPARE }
    val alert = car.alerts.firstOrNull { it.kind == AlertKind.TYRE }; val wheel = alert?.wheel
    val psi = road.mapNotNull { car.v.tyre(it)?.psi }
    when {
        wheel != null -> {
            val own = car.v.tyre(wheel); val others = road.filter { it != wheel }
            val mid = others.mapNotNull { car.v.tyre(it)?.psi }.sorted().let { it.getOrNull(it.size / 2) }; val below = own?.psi?.let { o -> mid?.minus(o) }?.takeIf { it >= 1 }
            val hot = others.mapNotNull { car.v.tyre(it)?.celsius }.sorted().let { it.getOrNull(it.size / 2) }.let { m -> own?.celsius?.let { t -> m?.let { t - it } } }?.takeIf { it >= 3 }
            append("The ${wheel.label.lowercase()} tyre is ")
            if (below != null) { withStyle(amber) { append("${car.unit.show(below)} ${car.unit.label} below") }; append(" the others"); if (hot != null) append(" and ${hot.toInt()}° warmer") } else withStyle(amber) { append(alert.title.substringAfter("is ")) }
            append(if (alert.title.endsWith("hot")) ". Stop when it’s safe and let it cool." else if (alert.title.endsWith("full")) ". Let some air out when it’s cold." else ". Add air before your next drive.")
        }
        psi.size == 4 -> append(if (psi.max() - psi.min() < 1.5) "All four are the same and hold their air." else "All four are fine. The lowest is ${car.unit.show(psi.min())} ${car.unit.label}.")
        psi.isNotEmpty() -> {
            val missing = road.filter { car.v.tyre(it)?.psi == null }.map { it.label.lowercase() }
            append("No signal from ${names(missing)}. Drive briefly to wake parked TPMS sensors, or check those sensor batteries.")
        }
        car.noTyreSensors -> append("Your variant was built without tyre sensors, so the car cannot send pressures. Check them by hand once a month.")
        car.v.tyreAlerts != null -> append("The car reports no tyre problem, but has sent no pressures. Cars without tyre sensors say the same.")
        car.near -> append("No tyre readings yet. The car sends them once you have driven a little.")
        else -> append("Tyre readings appear here after your first drive with Xuv 500 Sense.")
    }
}

@Composable internal fun WarningsScreen(model: OpenSenseViewModel) = Page("Warnings", panel = 380.dp) {
    val car = LocalCar.current; val nav = LocalNav.current; val room = LocalRoom.current; val data by model.garage.data.collectAsStateWithLifecycle()
    val first = car.alerts.firstOrNull { it.key !in model.hidden } ?: car.alerts.firstOrNull(); val rest = car.alerts.filter { it != first }
    val coming = data.reminders.filter { !it.done }.map { it to it.until(data.odometerKm) }.filter { it.second.days <= 30 || it.second.soon }.sortedBy { it.second.days }
    CarGap(260.dp)
    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), Arrangement.spacedBy(8.dp)) {
        Big(first?.title ?: if (car.near) "Nothing needs\nyour attention" else if (car.phase == Phase.WAITING) "Waiting for\nyour car" else "Nothing was wrong\nwhen last seen", if (room.flat) 28 else if (room.beside) 34 else 38, line = 1.1f)
        Txt(first?.let { it.detail + "." } ?: if (car.near) "Xuv 500 Sense keeps watching while your car is connected." else "Warnings arrive when your car is connected.", Modifier.padding(bottom = 8.dp), color = C.muted, line = 1.45f)
        if (first != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val (label, to) = when (first.kind) { AlertKind.TYRE -> "See tyres" to "tyres"; AlertKind.DOOR, AlertKind.LIGHTS -> "See doors" to "doors"; AlertKind.SERVICE -> "Set a reminder" to "reminderadd"; AlertKind.RANGE -> "Petrol nearby" to "find"; AlertKind.SPEED -> "Drive view" to "drive"; AlertKind.HEALTH -> "What to do" to "healthproblem:${first.key}" }
            Btn(label, Modifier.weight(1f)) { nav.go(to) }
            if (first.key !in model.hidden) Btn("Hide for today", Modifier.weight(1f), Kind.SOFT) { model.hideToday(first.key); nav.back() }
        }
        if (rest.isNotEmpty() || coming.isNotEmpty()) {
            class Entry(val time: String, val title: String, val detail: String, val go: () -> Unit)
            val list = rest.map { a -> Entry("Now", a.title, a.detail) { nav.go(when (a.kind) { AlertKind.TYRE -> "tyres"; AlertKind.DOOR, AlertKind.LIGHTS -> "doors"; AlertKind.SERVICE -> "reminders"; AlertKind.RANGE -> "find"; AlertKind.SPEED -> "drive"; AlertKind.HEALTH -> "healthproblem:${a.key}" }) } } +
                coming.map { (r, u) -> Entry(if (u.number == "Now") "Now" else "${u.number} ${u.unit}", r.title, r.due(data.odometerKm)) { nav.go("reminders") } }
            Rows(list.size, 62.dp, 0.dp, if (room.flat) 1 else 3) { i -> val e = list[i]; Box { Line(); Row(Modifier.fillMaxSize().tap(onClick = e.go), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Txt(e.time, Modifier.width(58.dp), 14, color = C.muted); Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(e.title, size = 17, weight = Medium, max = 1); Txt(e.detail, size = 14, color = C.muted, max = 1) }; Glyph(Ic.NEXT, 18.dp, C.muted) } } }
        }
        val fine = buildList { val kinds = car.alerts.map { it.kind }.toSet(); val v = car.v
            if (v.tyres != null) if (AlertKind.TYRE !in kinds) add("tyres"); if (v.range != null && AlertKind.RANGE !in kinds) add("range")
            if (car.near && v.open != null && AlertKind.DOOR !in kinds) add("doors"); if (v.service != null && AlertKind.SERVICE !in kinds) add("service") }
        if (car.phase != Phase.WAITING && fine.isNotEmpty() && first != null) Txt(names(fine).replaceFirstChar(Char::uppercase) + if (fine.size == 1 && fine[0] !in setOf("tyres", "doors")) " is fine." else " are fine.", Modifier.padding(top = 8.dp), 14, color = C.muted)
    }
}

@Composable internal fun DriveScreen(model: OpenSenseViewModel) {
    val car = LocalCar.current; val nav = LocalNav.current; val room = LocalRoom.current; val view = LocalView.current; val context = LocalContext.current
    val stream by StreamingBridge.state.collectAsStateWithLifecycle()
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    val useStream = stream.playing || (!car.near && stream.hasSession) || (car.source == 3 && stream.hasSession)
    val speed = if (car.near) car.v.speed?.toString() ?: "—" else "—"; val left = car.v.range?.toString() ?: "—"
    val can = if (useStream) true else car.near
    val playing = if (useStream) stream.playing else car.playing == true
    val nowLine = when {
        useStream -> stream.title?.ifBlank { null } ?: stream.appName ?: car.status
        car.near && car.source == 4 -> listOfNotNull(car.v.media?.station ?: "Radio", bandName(car.v.media?.radioBand).ifEmpty { null }).joinToString(" ")
        car.near -> car.nowPlaying ?: car.status
        else -> car.status
    }
    val warning = car.alerts.firstOrNull { it.urgent && it.key !in model.hidden }
    // Only with an engine speed that was compared with the dashboard.
    val rev = car.health?.takeIf { it.rpm != null }
    val key: @Composable (Ic, String, Modifier, Boolean, () -> Unit) -> Unit = { icon, label, m, solid, go ->
        Box(m.tap(RoundedCornerShape(30.dp), enabled = can, onClick = go).background(if (solid && can) C.ink else C.card).semantics { contentDescription = label }, Alignment.Center) { Glyph(icon, 42.dp, if (!can) C.faint else if (solid) C.ground else C.ink, 1.8f) }
    }
    val keys: @Composable (Modifier) -> Unit = { m ->
        key(Ic.PREV, "Previous", m, false) { if (useStream) StreamingBridge.skip(context, false) else model.actions.skip(false) }
        key(if (playing) Ic.PAUSE else Ic.PLAY, if (playing) "Pause" else "Play", m, true) { if (useStream) StreamingBridge.playPause(context) else model.actions.play(car.playing != true) }
        key(Ic.SKIP, "Next", m, false) { if (useStream) StreamingBridge.skip(context, true) else model.actions.skip(true) }
    }
    if (room.beside) Row(Modifier.fillMaxSize().padding(20.dp), Arrangement.spacedBy(20.dp)) {
        RoundBtn(Ic.CLOSE, "Leave drive view", size = 64.dp, back = C.card) { nav.back() }
        if (rev != null) Box(Modifier.fillMaxHeight(), Alignment.Center) { RevDial(speed, rev, minOf(room.height * .84f, room.width * .42f), car.limits.health.shift && warning?.stop != true) }
        // With the dial the car has the middle, and the words stand above and below it.
        Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = if (rev != null) 6.dp else 0.dp), if (rev != null) Arrangement.Top else Arrangement.Center, if (rev != null) Alignment.CenterHorizontally else Alignment.Start) {
            if (rev == null) { Big(speed, (room.height.value * .54f).toInt().coerceAtMost(330), line = .95f, max = 1); Txt("km/h, $left km left", size = 20, color = C.muted) } else { Txt("$left km left", size = 20, color = C.muted); Spacer(Modifier.weight(1f)) }
            if (warning != null) Txt(warning.title, Modifier.padding(top = 10.dp), 20, Medium, if (warning.stop) C.red else C.amber, max = 1)
            Txt(nowLine, Modifier.padding(top = 10.dp), 20, Medium, if (warning != null) C.muted else C.ink, max = 1)
            Txt("Front: Sony · Rear: JBL · Dash Tweeters", Modifier.padding(top = 4.dp), 12, color = C.muted, max = 1)
        }
        Column(Modifier.width(132.dp).fillMaxHeight(), Arrangement.spacedBy(12.dp)) { keys(Modifier.fillMaxWidth().weight(1f)) }
    } else Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(84.dp).padding(horizontal = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            RoundBtn(Ic.CLOSE, "Leave drive view", size = 64.dp, back = C.card) { nav.back() }
            Row(Modifier.padding(end = 10.dp)) { Txt(left, Modifier.alignByBaseline(), 26, Medium); Txt(" km left", Modifier.alignByBaseline(), color = C.muted) }
        }
        Column(Modifier.fillMaxWidth().padding(top = room.fraction(20)), horizontalAlignment = Alignment.CenterHorizontally) { if (rev != null) RevDial(speed, rev, minOf(room.width * .76f, room.height * .42f), car.limits.health.shift && warning?.stop != true) else Big(speed, (room.width.value * .55f).toInt().coerceAtMost(420), line = .95f, max = 1); if (rev == null) Txt("km/h", size = 20, color = C.muted) }
        Spacer(Modifier.weight(1f))
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 20.dp), Arrangement.spacedBy(12.dp)) {
            if (warning != null) Txt(warning.title, Modifier.fillMaxWidth(), 22, Medium, if (warning.stop) C.red else C.amber, align = TextAlign.Center, max = 1)
            Txt(nowLine, Modifier.fillMaxWidth(), if (warning != null) 18 else 22, Medium, if (warning != null) C.muted else C.ink, align = TextAlign.Center, max = 1)
            Txt("Front: Sony · Rear: JBL · Dash Tweeters", Modifier.fillMaxWidth(), 12, color = C.muted, align = TextAlign.Center, max = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { keys(Modifier.weight(1f).height(if (room.window == Window.TABLET) 150.dp else 108.dp)) }
        }
    }
}
