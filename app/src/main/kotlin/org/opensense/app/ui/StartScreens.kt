package org.opensense.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.opensense.app.OpenSenseViewModel
import org.opensense.app.R
import org.opensense.core.session.VehicleLink

@Composable internal fun WelcomeScreen(model: OpenSenseViewModel) {
    var step by rememberSaveable { mutableIntStateOf(0) }; val nav = LocalNav.current
    fun next() { if (step < 2) step++ else { model.welcomeDone(); nav.replace("connect") } }
    val nearby = rememberAsk(*model.bluetooth.requiredPermissions()) { model.hub.lookForCar(); next() }; val notify = rememberAsk(*NOTIFY) { next() }; val place = rememberAsk(*LOCATION) { next() }
    val (title, text, ask) = listOf(Triple("Find your car", "Nearby devices lets Xuv 500 Sense see and join your car’s head unit. Nothing else is scanned.", nearby), Triple("Tell you things", "Notifications for tyres, range, reminders and SOS. You choose which.", notify),
        Triple("Know where you parked", "Location is used for trips, your parked place and SOS. It stays on this phone.", place))[step]
    Page(back = false, panel = 400.dp) {
        CarGap(260.dp)
        val low = LocalRoom.current.window == org.opensense.car3d.Window.PHONE_SIDEWAYS
        Column(Modifier.padding(horizontal = 28.dp).padding(top = if (low) 14.dp else 0.dp, bottom = if (low) 0.dp else 24.dp), Arrangement.spacedBy(if (low) 14.dp else 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(painterResource(R.drawable.xuv500_logo_3d), contentDescription = "Xuv 500 Sense logo", modifier = Modifier.size(if (low) 34.dp else 44.dp), contentScale = ContentScale.Fit)
                Column {
                    Txt("Xuv 500 Sense", size = if (low) 16 else 18, weight = Bold, color = C.ice)
                    Txt("Mahindra XUV500", size = 12, color = C.muted)
                }
            }
            Big(if (low) "Your car, on your phone" else "Your car,\non your phone", if (low) 30 else if (LocalRoom.current.beside) 38 else 46, Modifier.semantics { heading() }, line = 1.06f)
            Row(Modifier.semantics(true) { contentDescription = "Step ${step + 1} of 3" }, Arrangement.spacedBy(6.dp)) { repeat(3) { Box(Modifier.weight(1f).height(3.dp).background(if (it <= step) C.ink else C.line, CircleShape)) } }
            Column(Modifier.heightIn(min = if (low) 84.dp else 104.dp), Arrangement.spacedBy(8.dp)) { Txt(title, size = 22, weight = Bold); Txt(text, color = C.muted, line = 1.45f) }
            Column { Btn("Allow", Modifier.fillMaxWidth(), height = 62.dp, size = 17, onClick = ask); Btn("Not now", Modifier.fillMaxWidth(), Kind.BARE, color = C.muted, height = 52.dp) { next() } }
        }
    }
}

@Composable internal fun ConnectScreen(model: OpenSenseViewModel) {
    val car = LocalCar.current; val nav = LocalNav.current; val steps by model.hub.steps.collectAsStateWithLifecycle(); val room = LocalRoom.current
    val link = car.link; val done = car.phase == Phase.LIVE; val trying = link.link == VehicleLink.CONNECTING; val active = link.link == VehicleLink.ACTIVE && !car.demo
    val failed = link.link == VehicleLink.FAILED || trying && link.message.contains("Trying again")
    var choose by remember { mutableStateOf(false) }
    val connect = rememberAsk(*model.bluetooth.requiredPermissions()) { ok -> if (!ok) model.said.tryEmit("Allow Nearby devices so Xuv 500 Sense can find your car.") else if (!model.connectBest()) choose = true }
    LaunchedEffect(choose) { if (choose) nav.go("link:choose") }
    val stage = when { done -> 3; active -> 2; link.link == VehicleLink.WAITING -> 1; else -> 0 }
    Page("", panel = 400.dp) {
        CarGap(300.dp)
        val flat = room.flat
        Column(Modifier.padding(horizontal = 28.dp).padding(bottom = if (flat) 0.dp else 20.dp), Arrangement.spacedBy(if (flat) 14.dp else 16.dp)) {
            Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                Big(when { done -> "Connected"; failed -> "No answer yet"; active || trying || stage > 0 -> "Connecting…"; else -> "Start the car" }, 34, align = TextAlign.Center)
                Txt(when { done -> "From now on this happens by itself."; failed -> link.message; active -> "The head unit is there. Waiting for the first readings."; trying || stage > 0 -> "Xuv 500 Sense is talking to the head unit."; else -> "Xuv 500 Sense joins as soon as the head unit is on." }, color = C.muted, line = 1.45f, align = TextAlign.Center)
            }
            val took = listOf(steps.bluetooth, steps.headUnit, steps.readings)
            if (flat) Row { listOf("Bluetooth", "Head unit", "Readings").forEachIndexed { i, name -> val ok = i < stage; val stuck = failed && i == stage; val color = if (stuck) C.amber else if (ok) C.ink else C.muted
                Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) { Box(Modifier.size(12.dp).border(1.5.dp, color, CircleShape).background(if (ok || stuck) color else Color.Transparent, CircleShape)); Txt(name, size = 15, color = color, max = 1) } } }
            else Column {
                listOf("Bluetooth", "Head unit", "First readings").forEachIndexed { i, name ->
                    val ok = i < stage; val stuck = failed && i == stage; val color = if (stuck) C.amber else if (ok) C.ink else C.muted
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                        Box(Modifier.padding(start = 4.dp).size(12.dp).border(1.5.dp, color, CircleShape).background(if (ok || stuck) color else Color.Transparent, CircleShape)); Txt(name, Modifier.weight(1f), 17, color = color)
                        Txt(when { stuck -> "No answer"; ok -> took[i]?.let { "${(it / 1000.0).one()} s" } ?: "Done"; (trying || active || stage > 0) && i == stage -> "Waiting"; else -> "" }, size = 14, color = C.muted)
                    }
                }
            }
            if (done) Btn("Open my car", Modifier.fillMaxWidth(), height = 62.dp) { nav.go("car") }
            else if (trying || active || stage > 0) Btn("Stop", Modifier.fillMaxWidth(), Kind.SOFT, height = 62.dp) { model.hub.disconnect() }
            else Btn("Connect now", Modifier.fillMaxWidth(), icon = Ic.BT, height = 62.dp, onClick = connect)
            Btn("Choose another device", Modifier.fillMaxWidth(), Kind.BARE, color = C.muted, height = 48.dp, size = 15) { nav.go("link:choose") }
        }
    }
    if (room.phone) Rings(stage)
}
/** Grows with every step that worked. */
@Composable private fun Rings(stage: Int) { val c = C; val room = LocalRoom.current
    val a by animateFloatAsState(if (stage > 0) .5f else .16f, label = "1"); val b by animateFloatAsState(if (stage > 1) .34f else .1f, label = "2"); val d by animateFloatAsState(if (stage > 2) .2f else .06f, label = "3")
    val scroll = LocalStage.current
    Canvas(Modifier.fillMaxWidth().height(room.height)) { val at = Offset(size.width / 2, size.height * .375f - scroll.scroll); val u = size.width / 390f; listOf(112 to a, 148 to b, 184 to d).forEach { (r, alpha) -> drawCircle(c.ink.copy(alpha = alpha), r * u, at, style = Stroke(1.dp.toPx())) } }
}
