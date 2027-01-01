package org.opensense.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.opensense.app.OpenSenseViewModel
import org.opensense.app.media.StreamingBridge
import org.opensense.car3d.Window
import org.opensense.core.control.*
import org.opensense.core.model.Airflow
import org.opensense.core.protocol.ClimateSwitch
import org.opensense.core.protocol.VehicleCommands
import kotlin.math.*

@Composable private fun climateReady() = LocalCar.current.let { it.near && !it.isType1 && it.v.climate?.hasStatus == true }
/** The colour the chosen temperature feels like. */
@Composable private fun airTone(): Color { val t = LocalCar.current.target ?: return C.ink; val w = airWarmth(t); return if (w < .5f) lerp(C.ice, C.ink, w * 2) else lerp(C.ink, C.amber, w * 2 - 1) }

@Composable internal fun TempDial(model: OpenSenseViewModel) {
    val car = LocalCar.current; val tone = airTone(); val c = C; val can = climateReady() && car.v.climate?.target != null
    val part by animateFloatAsState((((car.target ?: 17.0) - 17) / 15).coerceIn(0.0, 1.0).toFloat(), label = "dial")
    Box(Modifier.fillMaxWidth().aspectRatio(342f / DIAL_HIGH).then(if (can) Modifier.slides((car.target ?: 22.0).toFloat(), 17f..32f, 29, "Temperature", "${car.target?.one()} degrees", { x, y, w, h ->
        val dx = x - w / 2f; val dy = h * DIAL_BASE / DIAL_HIGH - y; val far = hypot(dx, dy) / (w * DIAL_ROUND / 342)
        if (far < .62f || far > 1.4f || dy < -h * .1f) Float.NaN else (1 - (atan2(dy.coerceAtLeast(0f), dx) / PI.toFloat())) * 15 + 17
    }) { if (!it.isNaN()) model.actions.temperature((it * 2).roundToInt() / 2.0) } else Modifier)) {
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / 342f; val middle = Offset(size.width / 2, DIAL_BASE * u); val r = DIAL_ROUND * u; val stroke = Stroke(10 * u, cap = StrokeCap.Round); val box = Size(r * 2, r * 2); val corner = middle - Offset(r, r)
            // Subtle precision ticks around the outer temperature ring.
            for (i in 0..15) {
                val a = PI * (1.0 - i / 15.0)
                val inner = r - (if (i % 5 == 0) 18 else 14) * u
                val outer = r - 11 * u
                drawLine(c.faint.copy(alpha = if (i % 5 == 0) .55f else .28f),
                    middle + Offset((inner * cos(a)).toFloat(), -(inner * sin(a)).toFloat()),
                    middle + Offset((outer * cos(a)).toFloat(), -(outer * sin(a)).toFloat()),
                    (if (i % 5 == 0) 1.8f else 1.1f) * u, StrokeCap.Round)
            }
            drawArc(c.line, 180f, 180f, false, corner, box, style = stroke)
            if (car.target != null) {
                // Soft ambient thermal glow behind the active arc.
                drawArc((if (can) tone else c.muted).copy(alpha = .24f), 180f, 180f * part, false, corner, box, style = Stroke(22 * u, cap = StrokeCap.Round))
                drawArc(if (can) tone else c.muted, 180f, 180f * part, false, corner, box, style = stroke)
                val a = PI * (1 - part); val knob = middle + Offset((r * cos(a)).toFloat(), -(r * sin(a)).toFloat())
                drawCircle((if (can) tone else c.muted).copy(alpha = .3f), 20 * u, knob)
                drawCircle(c.ink, 12.5f * u, knob)
                drawCircle(if (can) tone else c.muted, 5 * u, knob)
            }
        }
        Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) { Outside()
            Big(car.target?.one() ?: "—", 58, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, if (car.waits(Control.TEMPERATURE)) C.muted else C.ink, align = TextAlign.Center, max = 1) }
        RoundBtn(Ic.MINUS, "Cooler", Modifier.align(Alignment.BottomStart), 52.dp, enabled = can || (car.isType1 && car.near)) {
            if (car.isType1) model.said.tryEmit("Type 1 AC is status-only over Bluetooth. Adjust temperature on the dash.")
            else model.actions.warmer(-.5)
        }
        RoundBtn(Ic.PLUS, "Warmer", Modifier.align(Alignment.BottomEnd), 52.dp, enabled = can || (car.isType1 && car.near)) {
            if (car.isType1) model.said.tryEmit("Type 1 AC is status-only over Bluetooth. Adjust temperature on the dash.")
            else model.actions.warmer(.5)
        }
    }
    if (car.isType1 && car.near) Txt("Type 1 shows live AC status (Visteon 0.46 has no AC write command).", Modifier.fillMaxWidth(), 12, color = C.muted, align = TextAlign.Center, max = 1)
}
/** The dial, in parts of its own width of 342: how high, where the middle of the circle lies, and how large that is. */
internal const val DIAL_HIGH = 136f; internal const val DIAL_BASE = 124f; internal const val DIAL_ROUND = 110f
/** Shown only when the car sends it. */
@Composable private fun Outside(modifier: Modifier = Modifier) { val car = LocalCar.current; car.v.climate?.outside?.takeIf { car.near }?.let { Txt("${it.whole()}° outside", modifier, 14, color = C.muted, max = 1) } }
@Composable internal fun FanRow(model: OpenSenseViewModel) {
    val car = LocalCar.current; val can = climateReady(); val tapAllowed = can || (car.isType1 && car.near); val fan = car.fan ?: 0; val tone = if (car.waits(Control.FAN)) C.muted else airTone()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        RoundBtn(Ic.FAN, "Fan off", size = 48.dp, back = Color.Transparent, color = if (fan > 0) tone else C.muted, enabled = tapAllowed, glyph = 26.dp) {
            if (car.isType1) model.said.tryEmit("Type 1 AC is status-only over Bluetooth. Adjust fan on the dash.")
            else model.actions.fan(0)
        }
        Row(Modifier.weight(1f)) { (1..7).forEach { n -> Box(Modifier.weight(1f).height(48.dp).selectable(fan == n, enabled = tapAllowed, role = Role.RadioButton) {
            if (car.isType1) model.said.tryEmit("Type 1 AC is status-only over Bluetooth. Adjust fan on the dash.")
            else model.actions.fan(n)
        }.semantics { contentDescription = "Fan $n" }.padding(horizontal = 3.dp), Alignment.Center) {
            val active = n <= fan
            Box(Modifier.fillMaxWidth().height((6 + n * 4).dp).background(if (active) Brush.verticalGradient(listOf(tone, tone.copy(alpha = .72f))) else SolidColor(C.line), RoundedCornerShape(5.dp)).then(if (active) Modifier.border(0.5.dp, Color.White.copy(alpha = .28f), RoundedCornerShape(5.dp)) else Modifier)) } } }
    }
}
private class Vent(val air: Airflow, val name: String, val thin: String, val person: Boolean = true)
private const val PERSON = "M8.200 12.200l1.600 7.600h7l2.700 5.700"
private val AIR = listOf(Vent(Airflow.FACE, "Face", "M29 9.5H17.5M20.8 6.2l-3.3 3.3 3.3 3.3"), Vent(Airflow.FACE_FEET, "Both", "M29 7.5H17.5M20.5 4.5l-3 3 3 3M31 22.5h-7.5M26.5 19.5l-3 3 3 3"), Vent(Airflow.FEET, "Feet", "M31 22.5h-7.5M26.5 19.5l-3 3 3 3"),
    Vent(Airflow.FEET_SCREEN, "Feet, glass", "M31 22.5h-7.5M26.5 19.5l-3 3 3 3M16 13.2C18.5 5.2 26.5 3.7 30.5 8.5M20.5 11.7c1.3-1.1-.6-2.4.6-3.6M25 10.7c1.3-1.1-.6-2.4.6-3.6"), Vent(Airflow.SCREEN, "Glass", "M4.5 19.5C8 5.5 24 5.5 27.5 19.5zM11 24.5c2-1.8-1-3.7 1-5.5s-1-3.7 1-5.5M18.5 24.5c2-1.8-1-3.7 1-5.5s-1-3.7 1-5.5", false))
@Composable internal fun VentRow(model: OpenSenseViewModel) {
    val car = LocalCar.current; val can = climateReady(); val show = car.near && car.v.climate?.hasStatus == true
    val mode = car.wish(Control.VENT, car.v.climate?.mode); val body = remember { PathParser().parsePathString(PERSON).toPath() }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) { AIR.forEach { vent ->
        val on = vent.air.code == mode && show; val color = if (on) C.ink else if (show) C.muted else C.faint; val air = if (on) C.ice else color; val path = remember(vent) { PathParser().parsePathString(vent.thin).toPath() }
        Column(Modifier.weight(if (vent.name.length > 6) 1.25f else 1f).clip(RoundedCornerShape(18.dp)).background(if (on) C.raised else Color.Transparent).selectable(on, enabled = can || (car.isType1 && car.near), role = Role.RadioButton) {
            if (car.isType1) model.said.tryEmit("Type 1 reports live AC mode only (no Bluetooth AC write command).")
            else model.actions.vent(vent.air.code)
        }.semantics { contentDescription = vent.air.label }.padding(vertical = 7.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Canvas(Modifier.size(34.dp, 30.dp)) { scale(size.width / 32f, Offset.Zero) { drawPath(path, if (vent.person) air else color, style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)); if (vent.person) { drawPath(body, color, style = Stroke(3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawCircle(color, 2.9f, Offset(7.6f, 6f)) } } }
            Txt(vent.name, size = 13, weight = Bold, color = color, max = 1)
        }
    } }
}
@Composable internal fun SwitchRow(model: OpenSenseViewModel) {
    val car = LocalCar.current; val a = car.v.climate; val can = climateReady(); val show = car.near && a?.hasStatus == true; var turning by remember { mutableStateOf(false) }
    // As in the original: the button only opens the way, the blower in the back has its own knob.
    LaunchedEffect(turning, a?.rear) { if (turning && a?.rear == true) { turning = false; model.said.tryEmit("Rear AC is on. Turn on the blower at the third row too.") } }
    val items = listOf(Triple("AC", ClimateSwitch.AC, car.wish(Control.AC, a?.ac)), Triple("Auto", ClimateSwitch.AUTO, car.wish(Control.AUTO, a?.auto)), Triple("Eco", ClimateSwitch.ECON, car.wish(Control.ECON, a?.econ)),
        Triple("Recirculate", ClimateSwitch.RECIRCULATE, car.wish(Control.RECIRCULATE, a?.recirculate)), Triple("Rear AC", ClimateSwitch.REAR, car.wish(Control.REAR, a?.rear)))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        items.forEach { (name, which, on) ->
            val lit = on == true && show; val color = if (lit) C.ground else if (show && !(car.isType1 && which == ClimateSwitch.REAR && on == null)) C.ink else C.faint
            Column(Modifier.weight(when (which) { ClimateSwitch.RECIRCULATE -> 1.42f; ClimateSwitch.REAR -> 1.14f; else -> 1f }).height(60.dp).clip(RoundedCornerShape(20.dp)).background(if (lit) C.ink else C.card).border(1.dp, if (lit) C.ice.copy(alpha = .4f) else C.rim, RoundedCornerShape(20.dp)).toggleable(on == true, enabled = (can && on != null) || (car.isType1 && car.near), role = Role.Switch) {
                if (car.isType1) {
                    if (which == ClimateSwitch.REAR && on == null) model.said.tryEmit("Type 1 Visteon does not report Rear AC — use the rear blower switch in the cabin.")
                    else model.said.tryEmit("Type 1 reports live AC status only (no Bluetooth AC write command).")
                } else { if (which == ClimateSwitch.REAR) turning = it; model.actions.switch(which, it) }
            }, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Glyph(when (which) { ClimateSwitch.AC -> Ic.SNOW; ClimateSwitch.AUTO -> Ic.AUTO; ClimateSwitch.ECON -> Ic.LEAF; ClimateSwitch.RECIRCULATE -> Ic.RECIRC; ClimateSwitch.REAR -> Ic.REAR_AC }, 23.dp, color, 1.7f); Txt(name, size = 13, weight = Bold, color = color, max = 1) }
        }
    }
}
/** Climate or media: both always in plain sight, the chosen one filled in. */
@Composable private fun CabinTabs(on: String, tight: Boolean = false) { val nav = LocalNav.current
    Row(Modifier.fillMaxWidth().height(if (tight) 58.dp else 76.dp).padding(start = if (tight) 0.dp else 16.dp, end = if (tight) 24.dp else 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f).height(48.dp).cockpitCard(CircleShape).padding(4.dp)) { listOf(Triple("climate", "Climate", Ic.FAN), Triple("media", "Media", Ic.MUSIC)).forEach { (id, name, icon) -> val chosen = id == on; val color = if (chosen) C.ground else C.ink
            Row(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(if (chosen) C.ink else Color.Transparent).selectable(chosen, role = Role.Tab) { nav.go(id) }, Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Glyph(icon, 18.dp, color, 1.8f); Txt(name, size = 15, weight = Bold, color = color, max = 1) } } }
        if (!tight) Corner()
    }
}
/** Said once at the top of controls that cannot work yet. */
@Composable internal fun NeedsCar() { val car = LocalCar.current; val nav = LocalNav.current
    if (car.phase == Phase.AWAY) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Txt("Connect to your car to use this.", Modifier.weight(1f), color = C.muted); Btn("Connect", kind = Kind.CARD, icon = Ic.BT, height = 48.dp) { nav.go("connect") } }
    else if (car.phase == Phase.WAITING) Txt("Waiting for the first readings…", color = C.muted)
}
@Composable internal fun ClimateScreen(model: OpenSenseViewModel) { val room = LocalRoom.current
    when (room.window) {
        Window.PHONE -> Page(top = { CabinTabs("climate") }) { CarGap(206.dp); Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) { NeedsCar(); TempDial(model); FanRow(model); VentRow(model); SwitchRow(model); if (LocalCar.current.phase != Phase.AWAY) MediaBar(model, 58.dp) } }
        Window.PHONE_SIDEWAYS -> Page(panel = 354.dp, top = { CabinTabs("climate", true) }) { Column(Modifier.padding(end = 24.dp), Arrangement.spacedBy(if (LocalCar.current.near) 8.dp else 3.dp)) { NeedsCar(); TempRow(model, if (LocalCar.current.near) 48 else 42); FanRow(model); VentRow(model); SwitchRow(model) } }
        else -> TabletCabin(model, room)
    }
}
/** On a tablet there is room for climate and media at once. */
@Composable private fun TabletCabin(model: OpenSenseViewModel, room: Room) {
    if (room.window == Window.TABLET) Page(wide = true, top = { Row(Modifier.fillMaxWidth().height(84.dp).padding(start = 44.dp, end = 28.dp), verticalAlignment = Alignment.CenterVertically) { Txt("Cabin", Modifier.weight(1f).semantics { heading() }, 24, Bold); Corner() } }) {
        CarGap(room.height * .42f)
        Row(Modifier.padding(horizontal = 44.dp).padding(bottom = 30.dp), Arrangement.spacedBy(60.dp)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(20.dp)) { NeedsCar(); TempDial(model); FanRow(model); VentRow(model); SwitchRow(model) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(20.dp)) { SourceRow(model); Now(model, 60); PlayRow(model, 92.dp, 68.dp); VolumeSlab(model) }
        }
    } else Page(panel = 376.dp, top = { Row(Modifier.fillMaxWidth().padding(top = 22.dp, end = 28.dp), Arrangement.End) { Corner() } }) {
        Column(Modifier.padding(end = 34.dp), Arrangement.spacedBy(14.dp)) { NeedsCar(); TempDial(model); FanRow(model); VentRow(model); SwitchRow(model); Line(); SourceRow(model); Now(model, 34); PlayRow(model, 64.dp, 56.dp); VolumeSlab(model, 50.dp) }
    }
}

@Composable internal fun SourceRow(model: OpenSenseViewModel) { val car = LocalCar.current; val have = car.v.media?.availableSources.orEmpty(); val can = car.near
    val activeSources = have
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        // Always let connected users tap any source (including Bluetooth/Radio) on both New Age and Type 1 Visteon.
        SOURCES.filter { activeSources.isEmpty() && it.code != 5 || it.code in activeSources || it.code == car.source }.forEach { s -> val on = s.code == car.source && can; val color = if (on) C.ground else if (can) C.ink else C.faint
            Column(Modifier.weight(if (s.label.length > 6) 1.4f else 1f).height(58.dp).clip(RoundedCornerShape(20.dp)).background(if (on) C.ink else C.card).border(1.dp, if (on) C.ice.copy(alpha = .4f) else C.rim, RoundedCornerShape(20.dp)).selectable(on, enabled = car.near, role = Role.RadioButton) {
                model.actions.source(s.action, s.code)
            }, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Glyph(s.icon, 21.dp, color, 1.7f); Txt(s.label, size = 13, weight = Bold, color = color, max = 1) } }
    }
}
/** The title, and beside it the way to the radio stations or phone streaming apps. */
@Composable private fun Now(model: OpenSenseViewModel, size: Int) {
    val nav = LocalNav.current
    val stream by StreamingBridge.state.collectAsStateWithLifecycle()
    val car = LocalCar.current
    // Route playback to the phone streaming app when not on car Bluetooth/FM-locked or when streaming is actively playing.
    val showStream = stream.hasSession && (!car.near || car.link.protocol == "Type 1 Visteon" || car.source == 3 || (car.source != 4 && stream.playing))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (showStream) {
            Row(Modifier.weight(1f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                StreamingArt(stream.art, if (size > 40) 56.dp else 44.dp, C.ice, 14.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        EqBars(stream.playing, C.mint)
                        Txt(stream.appName ?: "Streaming", size = 12, weight = Bold, color = C.mint, max = 1)
                    }
                    Txt(stream.title ?: "Now playing", size = if (size > 40) 20 else 17, weight = Bold, max = 1)
                    stream.artist?.takeIf { it.isNotBlank() }?.let { Txt(it, size = 13, color = C.muted, max = 1) }
                }
            }
        } else {
            Box(Modifier.weight(1f)) { NowTitle(size) }
        }
        if (car.source == 4 && car.near) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn("Stations", kind = Kind.SOFT, icon = Ic.RADIO, height = 46.dp, size = 14) { nav.go("radio") }
            RoundBtn(Ic.STREAM, "Streaming apps", size = 46.dp, back = C.raised, color = C.ice) { nav.go("streaming") }
        } else Btn("Apps", kind = Kind.SOFT, icon = Ic.STREAM, height = 46.dp, size = 14) { nav.go("streaming") }
    }
}
@Composable internal fun VolumeSlab(model: OpenSenseViewModel, height: Dp = 64.dp) {
    val car = LocalCar.current; val context = LocalContext.current
    val most = car.maxVolume; val now = car.volume
    // Car volume is now controllable on both New Age (0..30) and Type 1 Visteon (0..45) whenever connected.
    val canCar = car.near
    val currentVal = (now ?: 0).coerceIn(0, most)
    var phoneVol by remember { mutableFloatStateOf(StreamingBridge.phoneVolumeFraction(context)) }
    val stream by StreamingBridge.state.collectAsStateWithLifecycle()
    // Never silently replace Car volume with Phone volume while connected to a car.
    val usePhone = !car.near && stream.hasSession
    val fill = if (canCar && now != null) (now / most.toFloat()).coerceIn(0f, 1f) else if (usePhone) phoneVol else 0f
    val label = if (usePhone) "Phone volume" else "Car volume"
    val shown = when {
        canCar && now != null -> "$now/$most"
        usePhone -> "${(phoneVol * 100).toInt()}%"
        else -> "—"
    }
    Box(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(22.dp)).cockpitCard(RoundedCornerShape(22.dp), C.raised)
            .then(
                if (canCar) Modifier.slides(currentVal.toFloat(), 0f..most.toFloat(), most - 1, "Car volume", "$currentVal of $most", { x, _, w, _ -> x / w * most }) {
                    model.actions.volume(it.roundToInt(), most)
                }
                else if (usePhone) Modifier.slides(phoneVol, 0f..1f, 15, "Phone volume", "${(phoneVol * 100).toInt()} percent", { x, _, w, _ -> x / w }) {
                    phoneVol = it.coerceIn(0f, 1f); StreamingBridge.setPhoneVolumeFraction(context, phoneVol)
                } else Modifier
            ),
        Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fill).background(Brush.horizontalGradient(listOf(if (C.dark) Color(0xFF283746) else Color(0xFFBDD0DF), if (C.dark) Color(0xFF3E5569) else Color(0xFF9FBBD0)))))
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (canCar) RoundBtn(Ic.MINUS, "Volume down", size = 40.dp, back = Color.Transparent, color = C.ink, glyph = 20.dp) {
                model.actions.volume((currentVal - 1).coerceIn(0, most), most)
            } else Spacer(Modifier.width(10.dp))
            Glyph(Ic.VOL); Txt(label, Modifier.weight(1f), weight = Bold, max = 1)
            Txt(shown, weight = Bold, color = if (canCar && car.waits(Control.VOLUME)) C.muted else if (usePhone) C.ice else C.ink)
            if (canCar) RoundBtn(Ic.PLUS, "Volume up", size = 40.dp, back = Color.Transparent, color = C.ink, glyph = 20.dp) {
                model.actions.volume((currentVal + 1).coerceIn(0, most), most)
            } else Spacer(Modifier.width(10.dp))
        }
    }
}
@Composable internal fun MediaScreen(model: OpenSenseViewModel) { val room = LocalRoom.current
    when (room.window) {
        Window.PHONE -> Page(top = { CabinTabs("media") }) { CarGap(200.dp)
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, .12f to C.ground)).padding(horizontal = 24.dp).padding(top = 30.dp, bottom = 16.dp), Arrangement.spacedBy(18.dp)) {
                NeedsCar(); Now(model, 48); PlayRow(model, 88.dp, 72.dp); VolumeSlab(model, 60.dp); SourceRow(model) } }
        Window.PHONE_SIDEWAYS -> Page(panel = 372.dp, top = { CabinTabs("media", true) }) { Column(Modifier.padding(end = 24.dp), Arrangement.spacedBy(if (LocalCar.current.near) 8.dp else 4.dp)) { NeedsCar(); Now(model, if (LocalCar.current.near) 34 else 28); PlayRow(model, 56.dp, 52.dp); VolumeSlab(model, 50.dp); SourceRow(model) } }
        else -> TabletCabin(model, room)
    }
}

@Composable internal fun RadioScreen(model: OpenSenseViewModel) = Page("Radio", panel = 390.dp, right = {
    val car = LocalCar.current; Btn(bandName(car.v.media?.radioBand).ifEmpty { "Band" }, kind = Kind.CARD, height = 48.dp, size = 15, enabled = car.near && !car.isType1 && car.v.media?.onRadio == true) { model.actions.nextBand() }
}) {
    val car = LocalCar.current; val m = car.v.media; val known by model.memory.stations.collectAsStateWithLifecycle(); val can = car.near && !car.isType1 && m?.onRadio == true; val showStation = car.near && m?.onRadio == true; val flat = LocalRoom.current.flat; val preset = car.wish(Control.PRESET, m?.preset)
    val station: @Composable () -> Unit = { Big(m?.station?.takeIf { showStation } ?: "—", if (flat) 72 else 84, Modifier.fillMaxWidth(), align = TextAlign.Center, max = 1); if (!isAm(m?.radioBand)) TuningScale(m?.station?.trim()?.toFloatOrNull()?.takeIf { it in 87f..109f && showStation }) }
    val presets: @Composable (Modifier) -> Unit = { modifier -> Column(modifier) {
        listOf(1..3, 4..6).forEach { row -> Line(); Row { row.forEach { n -> val on = can && preset == n; val name = m?.presets?.get(n) ?: known["${m?.radioBand}-$n"]
            Row(Modifier.weight(1f).height(66.dp).clip(RoundedCornerShape(12.dp)).combinedClickable(enabled = can, role = Role.Button, onLongClickLabel = "Save this station here", onLongClick = { model.actions.storePreset(n); model.said.tryEmit("Asked the car to save ${m?.station} as $n") }) { model.actions.preset(n) }.semantics { selected = on }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Txt("$n", Modifier.width(14.dp), 14, color = C.muted); Txt(name ?: "Preset", size = if (name == null) 16 else 22, weight = Medium, color = if (on) C.ink else C.muted, max = 1) } } } }
        Line() } }
    val more: @Composable () -> Unit = { if (can && m.radioBand in listOf(3, 7)) Btn("Find stations again", Modifier.fillMaxWidth(), Kind.SOFT, height = 48.dp) { model.actions.refreshStations() } else if (can) Txt("Hold a number to save the station you’re on.", size = 14, color = C.muted) else if (car.isType1 && showStation) Txt("Use Back, Mute and Next to control Type 1 radio.", size = 14, color = C.muted) }
    val away: @Composable () -> Unit = { if (!showStation) if (car.near && !car.isType1) Btn("Switch to the radio", Modifier.fillMaxWidth(), height = 48.dp) { model.actions.source(SOURCES[0].action, 4) } else if (!car.near) NeedsCar() else if (car.isType1) Txt("Type 1 radio tuner is read-only for now.", size = 14, color = C.muted) }
    val keys: @Composable () -> Unit = { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Btn("Back", Modifier.weight(1f), Kind.SOFT, Ic.PREV, 52.dp, enabled = showStation) { model.actions.skip(false) }
        Btn(if (car.playing == false) "Unmute" else "Mute", Modifier.weight(1f), Kind.SOFT, height = 52.dp, enabled = showStation) { model.actions.play(car.playing == false) }
        Btn("Next", Modifier.weight(1f), Kind.SOFT, Ic.SKIP, 52.dp, enabled = showStation) { model.actions.skip(true) }
    } }
    if (flat) { Spacer(Modifier.weight(1f)); Row(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) { station(); keys() }; Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) { away(); presets(Modifier); more() } }; Spacer(Modifier.weight(1f)); return@Page }
    CarGap(200.dp)
    Column(Modifier.fillMaxWidth().then(if (LocalRoom.current.phone) Modifier.background(Brush.verticalGradient(0f to Color.Transparent, .14f to C.ground)) else Modifier).padding(top = 28.dp, bottom = 18.dp), Arrangement.spacedBy(14.dp)) {
        Column(Modifier.padding(horizontal = 24.dp)) { away() }; station(); val side = Modifier.padding(horizontal = 24.dp); presets(side); Column(side) { more() }; Column(side) { keys() }
    }
}
@Composable private fun TuningScale(station: Float?) { val at by animateFloatAsState(station ?: 98f, androidx.compose.animation.core.tween(450), label = "tuning"); val measure = rememberTextMeasurer(); val style = textStyle(14, color = C.muted); val c = C
    Canvas(Modifier.fillMaxWidth().height(72.dp).clearAndSetSemantics {}) {
        val step = 56.dp.toPx(); val middle = size.width / 2
        for (half in 174..218) { val f = half / 2f; val x = middle + (f - at) * step; if (x < -40 || x > size.width + 40) continue
            val long = half % 4 == 0; drawLine(c.faint.copy(alpha = .7f), Offset(x, (if (long) 4 else 16).dp.toPx()), Offset(x, 42.dp.toPx()), 1.5.dp.toPx())
            if (long) { val t = measure.measure("${half / 2}", style); drawText(t, topLeft = Offset(x - t.size.width / 2f, 48.dp.toPx())) } }
        if (station != null) drawRoundRect(c.ice, Offset(middle - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), 48.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
    }
}
