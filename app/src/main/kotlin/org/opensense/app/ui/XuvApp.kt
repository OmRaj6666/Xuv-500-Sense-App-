package org.opensense.app.ui

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.opensense.app.OpenSenseViewModel
import org.opensense.app.garage.TripService
import org.opensense.app.sos.Sos
import org.opensense.app.storage.Look
import org.opensense.car3d.*
import org.opensense.core.alerts.AlertKind
import org.opensense.core.model.HealthPart
import org.opensense.core.protocol.HeadUnitPage
import org.opensense.core.session.VehicleLink
import org.opensense.core.sos.SosPhase

@Composable fun XuvApp(model: OpenSenseViewModel) {
    val dark = when (model.look) { Look.DARK -> true; Look.LIGHT -> false; Look.PHONE -> isSystemInDarkTheme() }
    val activity = LocalActivity.current as? ComponentActivity
    LaunchedEffect(dark) {
        val clear = android.graphics.Color.TRANSPARENT; val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
        activity?.enableEdgeToEdge(style, style)
    }
    val nav = rememberSaveable(saver = Nav.Saver) { Nav(listOf(if (model.welcomed) "car" else "welcome")) }
    val link by model.hub.state.collectAsStateWithLifecycle(); val demo by model.hub.demoRunning.collectAsStateWithLifecycle()
    val seen by model.memory.seen.collectAsStateWithLifecycle(); val asked by model.actions.requests.collectAsStateWithLifecycle()
    val data by model.garage.data.collectAsStateWithLifecycle()
    val setup by model.hub.health.collectAsStateWithLifecycle()
    val car = remember(link, demo, seen, asked, data.warnings, model.unit, model.profile, setup) { CarNow(link, demo, seen, asked, data.warnings, model.unit, model.profile?.tyreSensors, setup) }
    Follow(model, nav, car)
    XuvTheme(dark) {
        val inTest = LocalStandIn.current != null
        var splashDone by remember { mutableStateOf(inTest) }
        LaunchedEffect(Unit) { if (!inTest) { delay(1_550); splashDone = true } }
        CompositionLocalProvider(LocalNav provides nav, LocalCar provides car, LocalStage provides remember { Stage() }) {
            Box(Modifier.fillMaxSize().background(C.ground)) {
                BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
                    val room = Room.of(maxWidth, maxHeight)
                    CompositionLocalProvider(LocalRoom provides room) { Everything(model, room) }
                }
                AnimatedVisibility(!splashDone, exit = fadeOut(tween(420))) {
                    XuvLaunchSplash()
                }
            }
        }
    }
}

/** Sleek Mahindra XUV500 startup loading animation shown briefly on app launch. */
@Composable private fun XuvLaunchSplash() {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val scale by animateFloatAsState(if (shown) 1f else .84f, tween(700, easing = CubicBezierEasing(.2f, .85f, .25f, 1f)), label = "logoScale")
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(550), label = "logoAlpha")
    val sweep by rememberInfiniteTransition(label = "sweep").animateFloat(0f, 1f, infiniteRepeatable(tween(1_100, easing = LinearEasing), RepeatMode.Restart), label = "bar")
    Box(
        Modifier.fillMaxSize().background(
            androidx.compose.ui.graphics.Brush.radialGradient(
                listOf(androidx.compose.ui.graphics.Color(0xFF16222D), androidx.compose.ui.graphics.Color(0xFF0A0D10))
            )
        ),
        Alignment.Center,
    ) {
        Column(
            Modifier.graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(org.opensense.app.R.drawable.xuv500_logo_3d),
                contentDescription = "Xuv 500 Sense",
                modifier = Modifier.size(124.dp),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Txt("XUV 500 SENSE", size = 24, weight = Bold, color = androidx.compose.ui.graphics.Color(0xFFF3F6F9), spacing = .14f)
                Txt("MAHINDRA XUV500", size = 12, weight = Medium, color = androidx.compose.ui.graphics.Color(0xFF8DD0FF), spacing = .22f)
            }
            BoxWithConstraints(
                Modifier.padding(top = 8.dp).width(148.dp).height(3.dp)
                    .background(androidx.compose.ui.graphics.Color(0xFF1F2832), androidx.compose.foundation.shape.CircleShape)
            ) {
                Box(
                    Modifier.offset(x = maxWidth * sweep * .62f).fillMaxHeight().fillMaxWidth(.38f)
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color(0xFF8DD0FF), androidx.compose.ui.graphics.Color.Transparent)
                            ),
                            androidx.compose.foundation.shape.CircleShape,
                        )
                )
            }
        }
    }
}

/** Keeps the page in step with requests from outside, a running SOS, and what the head unit should send. */
@Composable private fun Follow(model: OpenSenseViewModel, nav: Nav, car: CarNow) {
    val request by model.routeRequest.collectAsStateWithLifecycle()
    LaunchedEffect(request) { request?.let { nav.open(it); model.routeRequest.value = null } }
    val sos by Sos.state.collectAsStateWithLifecycle()
    LaunchedEffect(sos.phase) {
        when (sos.phase) {
            SosPhase.COUNTDOWN -> nav.go("count")
            SosPhase.RUNNING -> if (nav.at == "count") nav.replace("running")
            SosPhase.IDLE -> if (nav.at == "count" || nav.at == "running") nav.back()
            SosPhase.SAFE -> if (nav.at == "count") nav.replace("running")
        }
    }
    val active = car.link.link == VehicleLink.ACTIVE && !car.demo
    // The questions for the car's health run fast only while someone is looking at the answers.
    val visible = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    val looking = visible && active && (nav.name == "healthcheck" || car.setup.watching && (nav.name.startsWith("health") || nav.name == "drive"))
    LaunchedEffect(looking) { model.healthShown(looking) }
    LaunchedEffect(nav.name, active) {
        if (!active) return@LaunchedEffect
        val own = when (nav.name) { "tyres" -> HeadUnitPage.TYRES; "media", "radio", "drive" -> HeadUnitPage.AUDIO; else -> HeadUnitPage.VEHICLE }
        model.showing(own)
        // Tyre readings come only while their page is named, and the first screen wants to show them too.
        if (nav.name == "car") { delay(4_000); model.showing(HeadUnitPage.TYRES); delay(4_000); model.showing(own) }
    }
}

/** The picture each page asks for; null leaves the car out. */
internal fun shotFor(route: String, car: CarNow, room: Room): Shot? = if (room.window == Window.PHONE_SIDEWAYS && route.substringBefore(':') in WHOLE) null else when (route.substringBefore(':')) {
    "welcome" -> Shot.WELCOME; "connect" -> if (car.near) Shot.JOINED else Shot.CONNECT
    "car" -> if (car.phase == Phase.AWAY) Shot.AWAY else Shot.CAR
    "doors" -> Shot.DOORS; "tyres" -> Shot.TYRES; "warnings" -> Shot.WARNINGS; "climate" -> Shot.CLIMATE; "media" -> if (room.window == Window.TABLET || room.window == Window.TABLET_SIDEWAYS) Shot.CLIMATE else Shot.MEDIA
    "radio" -> Shot.RADIO; "streaming" -> if (room.window == Window.PHONE) Shot.MEDIA else null; "drive" -> Shot.DRIVE; "trips" -> if (room.window == Window.TABLET || room.window == Window.TABLET_SIDEWAYS) null else Shot.TRIPS
    "record" -> Shot.RECORD; "eco" -> Shot.ECO; "garage" -> Shot.GARAGE; "sos" -> Shot.SOS
    "owner" -> if (room.phone) Shot.OWNER else if (room.window == Window.PHONE_SIDEWAYS) Shot.OWNER else Shot.GARAGE
    "health" -> if (car.setup.watching) Shot.HEALTH else Shot.HEALTH_ASK; "healthpart" -> PartPage.of(route.substringAfter(':', "")).shot; "healthproblem" -> problem(route, car).let { if (it == null) Shot.HEALTH else (it.part ?: return Shot.HEALTH).shot }
    "healthcheck", "healthlist", "healthalerts" -> if (room.window == Window.TABLET_SIDEWAYS) Shot.HEALTH else null
    "find" -> if (room.window == Window.PHONE || room.window == Window.PHONE_SIDEWAYS) Shot.FIND else Shot.GARAGE
    in Nav.PANE -> if (room.window == Window.TABLET || room.window == Window.TABLET_SIDEWAYS || room.window == Window.PHONE_SIDEWAYS) Shot.GARAGE else null
    else -> null
}
private fun picture(route: String, car: CarNow, room: Room, dark: Boolean, ownerColour: String): Pose? {
    val shot = shotFor(route, car, room) ?: return null
    val wheel = if (shot == Shot.WARNINGS) car.alerts.firstOrNull()?.wheel?.tyre else null
    return (if (wheel != null) Shot.wheel(wheel, room.window) else if (shot == Shot.WARNINGS && car.alerts.firstOrNull()?.kind != AlertKind.TYRE) Shot.CAR.pose(room.window).with { if (room.phone) this[Pose.SHIFT_Y] += .10f } else shot.pose(room.window))
        .let { p -> if (route.startsWith("healthproblem")) problem(route, car)?.part?.organ?.let { o -> p.with { light(o); if (route.endsWith(":example")) fault(o, stop = true) } } ?: p else p }
        // The dial stands on the left then, so the car moves over.
        .let { p -> if (shot == Shot.DRIVE && room.beside && car.health?.rpm != null) p.with { this[Pose.SHIFT_X] = if (room.flat) -.31f else -.37f } else p }
        .live(car, shot, dark, (TripService.state.value.takeIf { it.active }?.let { 30f }) ?: 0f, ownerColour)
}

@Composable private fun Everything(model: OpenSenseViewModel, room: Room) {
    val nav = LocalNav.current; val car = LocalCar.current; val stage = LocalStage.current; val dark = C.dark; val quiet = calm()
    val route = nav.at; val shot = shotFor(route, car, room)
    val tablet = room.window == Window.TABLET || room.window == Window.TABLET_SIDEWAYS
    LaunchedEffect(route) { stage.straight() }
    var leaving by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(nav.canGoBack && nav.name != "count") { steps ->
        try { steps.collect { leaving = it.progress }; leaving = 0f; nav.back() } catch (e: CancellationException) { leaving = 0f; throw e }
    }
    val garageState by remember(model) { model.garage.data }.collectAsStateWithLifecycle()
    val ownerColour = garageState.owner.details["colour"].orEmpty()
    // While the car is out of sight it keeps its last pose, so it comes back from there.
    var last by remember { mutableStateOf(Shot.CAR.pose(room.window)) }
    val aim = remember(route, car, room, dark, ownerColour) { picture(route, car, room, dark, ownerColour) }
    SideEffect { if (aim != null) last = aim }
    val before = nav.stack.getOrNull(nav.stack.size - 2)
    val pose = (aim ?: last).let { here -> if (leaving > 0 && before != null) picture(before, car, room, dark, ownerColour)?.let { here.towards(it, leaving * .35f) } ?: here else here }

    val tabs = nav.tab != null || tablet && nav.name in Nav.PANE
    val rail = when (room.window) { Window.PHONE_SIDEWAYS -> 78.dp; Window.TABLET_SIDEWAYS -> 92.dp; else -> 0.dp }
    val bar = when (room.window) { Window.PHONE -> 78.dp; Window.TABLET -> 84.dp; else -> 0.dp }
    Box(Modifier.fillMaxSize().onSizeChanged { stage.size = it }) {
        if (nav.name == "car") RangeNumeral(room)
        if (nav.name == "record") Road(room)
        if (nav.name == "find" && room.window == Window.PHONE) Around(room)
        CarStage(stage, shot ?: Shot.CAR, room.window, pose, shot != null, when { route == "car" && car.near -> carLabels(room); shot == Shot.CLIMATE && car.rearAir -> listOf(PinLabel(Pin.REAR_AIR, "Rear AC", C.ice, 6)); else -> emptyList() }, Modifier.fillMaxSize(), plate = garageState.owner.registration)
        if (shot != null && room.beside) Box(Modifier.fillMaxHeight().fillMaxWidth(.6f).turnsCar(stage, tilt = true))
        // Show 3D door/dash speakers on angled cabin views (Media & Radio) where all 6 drivers separate cleanly.
        if (shot != null && (nav.name == "media" || nav.name == "radio")) {
            val stream by org.opensense.app.media.StreamingBridge.state.collectAsStateWithLifecycle()
            SpeakerOverlay(stage, stream.playing || car.playing == true)
        }
        val saved = rememberSaveableStateHolder()
        val pageOf = { r: String -> if (r.startsWith("healthpart")) "healthpart" else if (tablet && r.substringBefore(':') in Nav.PANE) "garage" else r }
        Box(Modifier.fillMaxSize().padding(start = if (tabs || room.beside && nav.name !in WHOLE + setOf("welcome", "count", "running", "sos", "drive", "connect")) rail else 0.dp, bottom = if (tabs) bar else 0.dp)
            .graphicsLayer { alpha = 1f - leaving * .45f; translationX = leaving * 36.dp.toPx() }) {
            AnimatedContent(pageOf(route), transitionSpec = {
                if (quiet) EnterTransition.None togetherWith ExitTransition.None
                else (fadeIn(tween(320, 70)) + slideInVertically(tween(460, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))) { it / 34 }) togetherWith fadeOut(tween(120)) using null
            }, label = "page") { page ->
                saved.SaveableStateProvider(page) { if (tablet && page == "garage") TabletGarage(model, if (nav.name == "garage") "fuel" else route) else Screen(page, model) }
            }
        }
        if (nav.name == "health" && car.setup.watching && !room.pane) HealthTags(room)
        if (tabs) Tabs(room, Modifier.align(if (room.beside) Alignment.CenterStart else Alignment.BottomCenter))
        Bubble(model, Modifier.align(Alignment.BottomCenter).padding(bottom = (if (tabs) bar else 0.dp) + 14.dp))
    }
}

@Composable internal fun Screen(route: String, model: OpenSenseViewModel) {
    val detail = route.substringAfter(':', "")
    when (route.substringBefore(':')) {
        "welcome" -> WelcomeScreen(model); "connect" -> ConnectScreen(model); "car" -> CarScreen(model); "doors" -> DoorsScreen(model); "tyres" -> TyresScreen(model); "warnings" -> WarningsScreen(model)
        "climate" -> ClimateScreen(model); "media" -> MediaScreen(model); "radio" -> RadioScreen(model); "streaming" -> StreamingScreen(model); "drive" -> DriveScreen(model)
        "trips" -> TripsScreen(model); "record" -> RecordScreen(model); "trip" -> TripScreen(model, detail); "eco" -> EcoScreen(model)
        "garage" -> GarageScreen(model); "fuel" -> FuelScreen(model); "fueladd" -> FuelForm(model, detail); "reminders" -> RemindersScreen(model); "reminderadd" -> ReminderForm(model, detail)
        "papers" -> PapersScreen(model); "owner" -> OwnerScreen(model); "find" -> FindScreen(model)
        "sos" -> SosScreen(model); "count" -> CountdownScreen(); "running" -> RunningScreen(model); "sosset" -> SosSetupScreen(model)
        "settings" -> SettingsScreen(model); "notify" -> NotificationsScreen(model); "link" -> ConnectionScreen(model); "backup" -> BackupScreen(model)
        "health" -> HealthScreen(model); "healthcheck" -> CompareScreen(model); "healthpart" -> PartScreen(); "healthlist" -> HealthListScreen(); "healthalerts" -> HealthAlertsScreen(model); "healthproblem" -> ProblemScreen(model, detail)
    }
}

/** The number the app is opened for, drawn behind the car. */
@Composable private fun BoxScope.RangeNumeral(room: Room) {
    val car = LocalCar.current
    val text = if (car.phase == Phase.WAITING) "—" else car.v.range?.toString() ?: "—"
    val color = if (car.near) C.ink else C.faint.copy(alpha = .75f); val long = if (text.length > 3) .74f else 1f
    if (room.window == Window.PHONE) Column(Modifier.fillMaxWidth().padding(top = room.fraction(80)), horizontalAlignment = Alignment.CenterHorizontally) {
        Txt(if (car.phase == Phase.AWAY) "Last known km left" else "Kilometres left", size = 15, color = C.muted)
        Big(text, (room.width.value * .5f * long).toInt(), Modifier.fillMaxWidth(), color, .9f, androidx.compose.ui.text.style.TextAlign.Center, 1)
    } else {
        val (size, x, y) = when (room.window) { Window.PHONE_SIDEWAYS -> Triple(room.height.value * .43f, 96.dp, room.height * .04f); Window.TABLET -> Triple(room.width.value * .36f, 34.dp, 80.dp); else -> Triple(room.width.value * .27f, 112.dp, 56.dp) }
        Row(Modifier.padding(start = x, top = y)) {
            Big(text, (size * long).toInt(), color = color, line = 1f, max = 1)
            Txt("km left", Modifier.padding(start = 12.dp, top = (size * .22f).dp), if (room.window == Window.PHONE_SIDEWAYS) 16 else 22, color = C.muted)
        }
    }
}
@Composable private fun carLabels(room: Room): List<PinLabel> {
    val car = LocalCar.current; val amber = C.amber; val lift = if (room.window == Window.TABLET) 66 else 30
    val tyres = car.alerts.mapNotNull { a -> a.wheel?.let { w -> w.pin?.let { pin -> PinLabel(pin, car.v.tyre(w)?.psi?.let { "${car.unit.show(it)} ${car.unit.label}" } ?: "Check this tyre", amber, lift) } } }
    val parts = car.alerts.filter { it.part != null }.take(1).map { a -> PinLabel(when (a.part!!) { HealthPart.ENGINE -> Pin.ENGINE; HealthPart.BATTERY -> Pin.BATTERY; HealthPart.FUEL -> Pin.TANK; HealthPart.FILTER -> Pin.FILTER; HealthPart.BRAKES -> Pin.BRAKE }, if (a.key == "health-hot") "${car.health?.temperature}°" else "Check", if (a.stop) C.red else amber, 18) }
    return parts + tyres
}

@Composable private fun Tabs(room: Room, modifier: Modifier) {
    val nav = LocalNav.current; val on = nav.tab ?: "garage"
    val items = listOf(Triple("car", "Car", Ic.CAR), Triple("cabin", "Cabin", Ic.FAN), Triple("trips", "Trips", Ic.ROUTE), Triple("garage", "Garage", Ic.GARAGE))
    val item: @Composable (String, String, Ic, Modifier) -> Unit = { id, name, icon, m ->
        val active = id == on
        val color by androidx.compose.animation.animateColorAsState(if (active) C.ice else C.faint, label = "tab")
        val pill by androidx.compose.animation.animateColorAsState(if (active) C.iceSoft else androidx.compose.ui.graphics.Color.Transparent, label = "pill")
        Column(m.selectable(active, role = Role.Tab) { nav.go(if (id == "cabin") "climate" else id) }, Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Box(Modifier.background(pill, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 4.dp), Alignment.Center) { Glyph(icon, 22.dp, color) }
            Txt(name, size = 12, weight = Bold, color = if (active) C.ink else C.faint, max = 1)
        }
    }
    if (room.beside) Column(modifier.fillMaxHeight().width(if (room.window == Window.PHONE_SIDEWAYS) 78.dp else 92.dp), Arrangement.Center) {
        items.forEach { (id, name, icon) -> item(id, name, icon, Modifier.fillMaxWidth().heightIn(min = if (room.window == Window.PHONE_SIDEWAYS) 72.dp else 92.dp)) }
    } else Column(modifier.fillMaxWidth().background(C.ground)) {
        Line(); Row(Modifier.fillMaxWidth().padding(horizontal = if (room.window == Window.TABLET) 90.dp else 8.dp)) { items.forEach { (id, name, icon) -> item(id, name, icon, Modifier.weight(1f).height(if (room.window == Window.TABLET) 83.dp else 77.dp)) } }
    }
}
/** Short messages: why the car did not do something, or that something was saved. */
@Composable private fun Bubble(model: OpenSenseViewModel, modifier: Modifier) {
    val car = LocalCar.current; var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(car.asked) { car.asked.problem?.let { text = it } }
    LaunchedEffect(Unit) { model.said.collect { text = it } }
    LaunchedEffect(text) { if (text != null) { delay(3_800); text = null } }
    AnimatedVisibility(text != null, modifier, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut()) {
        var kept by remember { mutableStateOf("") }; text?.let { kept = it }
        Txt(text ?: kept, Modifier.padding(horizontal = 20.dp).background(C.ink, RoundedCornerShape(24.dp)).padding(horizontal = 20.dp, vertical = 13.dp).semantics { liveRegion = LiveRegionMode.Polite }, 15, Medium, C.ground)
    }
}
