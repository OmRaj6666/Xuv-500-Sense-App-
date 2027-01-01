package org.opensense.app

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.telephony.SmsManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.opensense.app.sos.Sos
import org.opensense.app.sos.SosService
import org.opensense.core.sos.SosPhase
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController

/** Robolectric keeps sent messages but cannot split a text into parts. */
@org.robolectric.annotation.Implements(SmsManager::class) class SplittingSms : org.robolectric.shadows.ShadowSmsManager() {
    @org.robolectric.annotation.Implementation fun divideMessage(text: String): ArrayList<String> = ArrayList(text.chunked(153))
}
/** Drags, holds and whole flows: what a single press does not show. */
@org.robolectric.annotation.Config(sdk = [35], shadows = [SplittingSms::class]) class InteractionTest : OnScreen() {
    private fun vehicle() = model.hub.state.value.vehicle
    private fun tap(text: String) { compose.onAllNodes(hasClickAction() and (hasText(text) or hasContentDescription(text)))[0].apply { runCatching { performScrollTo() } }.performClick(); settle() }
    private fun shows(text: String) = compose.onAllNodes(hasText(text, substring = true) or hasContentDescription(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test fun temperatureFanAirAndSwitches() { open(phone); go("climate"); assertTrue(shows("31° outside"))
        compose.onNodeWithContentDescription("Temperature").performTouchInput { val r = width * 110 / 342f; click(Offset(width / 2f, height * 124 / 136f - r)) }; settle()
        assertEquals("the top of the dial is the middle of 17 to 32", 24.5, vehicle().climate!!.target!!, .5)
        compose.onNodeWithContentDescription("Temperature").performTouchInput { val r = width * 110 / 342f; val y = height * 124 / 136f; swipe(Offset(width / 2f, y - r), Offset(width / 2f + r * .92f, y - r * .39f), 400) }; settle()
        assertTrue("dragged to ${vehicle().climate!!.target}", vehicle().climate!!.target!! > 28)
        (1..7).forEach { tap("Fan $it"); assertEquals(it, vehicle().climate!!.fanLevel) }; tap("Fan off"); assertEquals(0, vehicle().climate!!.fanLevel)
        listOf("Face", "Both", "Feet", "Feet, glass", "Glass").forEachIndexed { i, name -> tap(name); assertEquals(name, i + 1, vehicle().climate!!.mode) }
        fun all() = vehicle().climate!!.let { listOf(it.ac, it.auto, it.econ, it.recirculate, it.rear) }
        listOf("AC", "Auto", "Eco", "Recirculate", "Rear AC").forEachIndexed { i, name -> val before = all(); tap(name); assertEquals(name, before.mapIndexed { k, on -> if (k == i) !on!! else on }, all()) }
        assertTrue("the blower at the back has its own knob", shows("Turn on the blower at the third row")) }
    @Test fun theMediaBarControlsAndOpensMedia() { listOf("car", "climate").forEach { from -> open(phone); go(from); tap("Pause"); assertEquals(false, vehicle().media!!.playing); compose.onAllNodes(hasClickAction() and hasText("98.3", substring = true))[0].performClick(); settle(); assertTrue("from $from", shows("Volume")); close() } }
    @Test fun aVariantWithoutTyreSensorsSaysSo() { open(phone, demo = false); model.profile = org.opensense.core.model.VehicleProfile("W7"); settle(); go("tyres"); assertTrue(shows("built without tyre sensors")) }
    @Test fun theWordsBesideASwitchWorkToo() { open(phone); go("notify"); val was = model.garage.data.value.warnings.service; compose.onNodeWithText("Service due").performTouchInput { click() }; Thread.sleep(200); settle(); assertEquals(!was, model.garage.data.value.warnings.service) }
    @Test fun aDriveOfNoDistanceIsNotKept() { val drive = { km: Double -> org.opensense.core.model.LiveEcoSense(40, null, km, null, null, null, null, null, null, null, null) }; open(phone, demo = false); val had = model.memory.drives.value.size
        model.memory.rememberDrive(drive(0.0), 1); assertEquals(had, model.memory.drives.value.size)
        model.memory.rememberDrive(drive(3.0), 2); assertEquals(had + 1, model.memory.drives.value.size) }

    @Test fun soundSourcesVolumeAndHolding() { open(phone); go("media")
        listOf("USB" to 1, "AUX" to 2, "Bluetooth" to 3, "Radio" to 4, "CD" to 5, "iPod" to 0).forEach { (name, code) -> tap(name); assertEquals(name, code, vehicle().media!!.source) }
        tap("Pause"); assertEquals(false, vehicle().media!!.playing); tap("Play"); assertEquals(true, vehicle().media!!.playing)
        tap("Next"); assertEquals("Next sample track", vehicle().media!!.title); tap("Previous"); assertEquals("Sample track", vehicle().media!!.title)
        // Held, it must run through the track and not also skip it.
        tap("Pause"); compose.onNodeWithContentDescription("Next").performTouchInput { down(center) }; settle(1_500)
        assertEquals("running", true, vehicle().media!!.playing); compose.onNodeWithContentDescription("Next").performTouchInput { up() }; settle()
        assertEquals("Sample track", vehicle().media!!.title)
        compose.onNodeWithContentDescription("Volume").performTouchInput { click(Offset(width * .5f, centerY)) }; settle(); assertEquals(15, vehicle().media!!.volume)
        compose.onNodeWithContentDescription("Volume").performTouchInput { swipe(Offset(width * .5f, centerY), Offset(width * .8f, centerY), 400) }; settle(); assertEquals(24, vehicle().media!!.volume) }

    @Test fun radioStations() { open(phone); go("radio")
        listOf("91.1", "93.5", "98.3", "101.4", "104.0", "107.8").forEachIndexed { i, name -> tap(name); assertEquals(name, vehicle().media!!.station); assertEquals(i + 1, vehicle().media!!.preset) }
        compose.onAllNodes(hasClickAction() and hasText("93.5"))[0].performTouchInput { longClick() }; settle(); assertTrue(shows("Asked the car to save")); assertEquals(2, vehicle().media!!.preset)
        tap("Mute"); assertEquals(6, vehicle().media!!.playback); tap("Unmute"); assertEquals(5, vehicle().media!!.playback); tap("FM 1"); assertEquals(2, vehicle().media!!.radioBand) }

    // ---- Car health ----
    private fun first() { open(phone); model.hub.changeHealth { org.opensense.core.model.HealthSetup() }; settle() }
    @Test fun healthIsAskedComparedAndSaved() { first(); assertTrue(shows("Set up")); tap("Set up"); assertTrue(shows("Can your car") && shows("Beta")); shoot("health-ask"); compose.onAllNodes(hasClickAction() and hasText("Ask the car"))[0].performClick(); settle(600); assertTrue(shows("Asking your car")); shoot("health-asking"); settle(3_000); settle()
        assertTrue(shows("It answered")); shoot("health-compare"); assertTrue(shows("5 left to compare")); compose.onNode(hasClickAction() and hasText("Save as normal")).assertIsNotEnabled()
        assertTrue(shows("Over half")); tap("Fuel Different"); assertTrue("another meaning is offered", shows("Nearly full")); tap("Fuel Same"); tap("Engine speed Same"); tap("Temperature Same"); repeat(4) { if (!shows("1 left")) tap("Odometer Different") }; assertTrue(shows("1 left")); tap("Dashboard No"); assertTrue(shows("Fix the lit lamp")); compose.onNode(hasClickAction() and hasText("Save as normal")).assertIsNotEnabled()
        tap("Dashboard Yes"); assertTrue(shows("What did not match stays hidden")); shoot("health-compared"); tap("Save as normal"); assertTrue(shows("No fault found") && shows("1 lamp is not known")); shoot("health-saved")
        val v = org.opensense.core.model.HealthView(vehicle().health!!, model.hub.health.value.normal!!); assertEquals(820, v.rpm); assertEquals(88, v.temperature); assertEquals(62 / 70.0, v.fuel!!, .001); assertNull("said to be wrong", v.odometer)
        assertNull("the demo teaches nothing about the real car", model.memory.health.value.normal) }
    @Test fun theLabelsOnTheCarOpenTheirPart() { open(phone); listOf("Engine 88°" to "Oil pressure", "14.1 V" to "Charge lamp", "Fuel 62%" to "Water in fuel", "Brakes good" to "Brake fluid").forEach { (label, fact) -> go("health"); tap(label); assertTrue(label, shows(fact)) }; tap("Battery"); assertTrue(shows("Charge lamp")); tap("Back"); assertTrue(shows("Everything looks fine")) }
    @Test fun healthAlertsAreSwitchedAndAnExampleIsShown() { open(phone); go("healthalerts"); tap("Water in fuel"); Thread.sleep(200); settle(); assertFalse(model.garage.data.value.warnings.health.water); assertTrue(model.garage.data.value.warnings.health.airbag); tap("See an example"); assertTrue(shows("Do not open the coolant cap")); assertTrue("labelled", shows("Example")); tap("Garages nearby"); assertEquals("geo:0,0?q=car+repair", shadowOf(app).nextStartedActivity.dataString) }
    @Test fun whatIsNormalSurvivesARestart() { open(phone, demo = false); val normal = org.opensense.core.control.DemoCar.NORMAL; model.memory.rememberHealth { org.opensense.core.model.HealthSetup(true, normal, true) }; assertEquals(normal, org.opensense.app.vehicle.CarMemory(app).health.value.normal); model.memory.forget(); assertNull(org.opensense.app.vehicle.CarMemory(app).health.value.normal) }
    @Test fun aW7ShowsHealthInsteadOfTyresUntilTheCarStaysSilent() { open(phone, demo = false); model.profile = org.opensense.core.model.VehicleProfile("W7"); settle(); fun cell(name: String) = compose.onAllNodes(hasClickAction() and hasText(name)).fetchSemanticsNodes().isNotEmpty()
        assertTrue(cell("Health") && !cell("Tyres")); model.memory.rememberHealth { it.copy(answered = false) }; settle(); assertTrue(!cell("Health") && cell("Tyres")); go("link"); assertTrue(shows("Did not answer")) }
    @Test fun aHotEngineIsShownEverywhere() { open(phone); hot(); assertTrue(shows("Engine is too hot") && shows("Too hot")); shoot("health-hot-car"); line(); assertTrue(shows("Do not open the coolant cap")); shoot("health-hot"); go("health"); shoot("health-hot-now"); go("drive"); assertTrue(shows("Engine is too hot")); shoot("health-hot-drive"); assertFalse("no gear advice while the car must stop", shows("Shift to"))
        go("warnings"); assertTrue(shows("What to do")); go("car"); line(); tap("Hide this drive"); assertFalse("hidden from the line", compose.onAllNodes(hasClickAction() and hasText("Engine is too hot", substring = true)).fetchSemanticsNodes().isNotEmpty()) }
    private fun line() { compose.onAllNodes(hasClickAction() and hasText("Engine is too hot", substring = true))[0].performClick(); settle() }
    @Test fun onATabletTheListsStandBesideTheCar() { open("w1200dp-h740dp-land-320dpi"); go("healthlist"); assertTrue(shows("Engine speed") && shows("Air filter")); go("healthalerts"); assertTrue(shows("Airbag lamp") && shows("See an example")); go("drive"); hot(); shoot("tabl-hot-drive") }
    @Test fun sidewaysDriveKeepsTheWordsOffTheDial() { open("w830dp-h364dp-land-440dpi"); go("drive"); hot(); shoot("land-hot-drive") }
    private fun hot() { val demo = model.hub.javaClass.getDeclaredField("demo").apply { isAccessible = true }.get(model.hub) as org.opensense.core.control.DemoCar; val field = demo.javaClass.getDeclaredField("mutable").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") val state = field.get(demo) as kotlinx.coroutines.flow.MutableStateFlow<org.opensense.core.session.VehicleLinkState>; val h = org.opensense.core.model.HealthItem.TEMPERATURE
        state.value = state.value.let { s -> s.copy(vehicle = s.vehicle.copy(speed = 64, health = s.vehicle.health!!.let { it.copy(raw = it.raw + (h to 152) + (org.opensense.core.model.HealthItem.RPM to 2300) + (org.opensense.core.model.HealthItem.GEAR to 4) + (org.opensense.core.model.HealthItem.SUGGESTED to 5), topSuggested = 5) })) }; settle() }

    /** A page once squeezed itself into the window, so nothing below could be reached. */
    @Test fun aLongPageScrollsOnAPhoneHeldSideways() { open(layouts[1].second); go("owner"); compose.onNode(hasClickAction() and hasText("Call Mahindra care", substring = true)).performScrollTo().assertIsDisplayed().performClick(); settle()
        assertEquals("tel:18002096006", shadowOf(app).nextStartedActivity.dataString) }
    @Test fun limitsAreDraggedAndKept() { open(phone); go("notify"); tap("Speed"); Thread.sleep(150); settle(); assertTrue(model.garage.data.value.warnings.speed); val before = model.garage.data.value.warnings
        listOf("Tyre pressure", "Range left", "Speed").forEach { name -> compose.onAllNodes(hasContentDescription(name, substring = true) and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.SetProgress))[0].apply { performScrollTo(); performTouchInput { click(Offset(width * .95f, centerY)) } }; settle(); Thread.sleep(150); settle() }
        val after = model.garage.data.value.warnings; assertTrue("$after", after.tyrePsi > before.tyrePsi && after.lowRangeKm > before.lowRangeKm && after.speedLimitKmh > before.speedLimitKmh) }

    @Test fun aFillUpAReminderAndAFavouriteAreSaved() { open(phone); go("fueladd")
        val fields = compose.onAllNodes(hasSetTextAction()); fields[0].performTextInput("40"); fields[1].performTextInput("4000"); fields[2].performTextInput("88000"); settle(); tap("Save"); Thread.sleep(200); settle()
        assertEquals(40.0, model.garage.data.value.fuel.maxBy { it.odometerKm }.litres, .01); assertEquals(400_000L, model.garage.data.value.fuel.maxBy { it.odometerKm }.costMinor)
        go("reminderadd"); val had = model.garage.data.value.reminders.size; tap("Save reminder"); Thread.sleep(200); settle(); assertEquals(had + 1, model.garage.data.value.reminders.size) }

    // ---- SOS. Robolectric records services and messages; nothing leaves the computer. ----
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private fun service(): ServiceController<SosService> { val intent = generateSequence { shadowOf(app).nextStartedService }.first { it.component?.className == SosService::class.java.name }; return Robolectric.buildService(SosService::class.java, intent).create().startCommand(0, 1) }
    private fun pass(running: ServiceController<SosService>) { generateSequence { shadowOf(app).nextStartedService }.filter { it.component?.className == SosService::class.java.name }.toList().forEach { running.withIntent(it).startCommand(0, 2) }; settle() }
    private fun seconds(n: Int) = repeat(n) { settle(1_000) }
    private fun ready() { shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS); shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_TELEPHONY, true); open(phone); shadowOf(app).clearStartedServices() }
    /** The one the app itself uses. */
    private fun texts() = shadowOf(app.getSystemService(SmsManager::class.java))
    private fun hold(millis: Long) { val button = compose.onNodeWithContentDescription("SOS. Hold for two seconds"); compose.mainClock.autoAdvance = false; button.performTouchInput { down(center) }
        repeat((millis / 100).toInt()) { shadowOf(android.os.Looper.getMainLooper()).idle(); compose.mainClock.advanceTimeBy(100) }; shadowOf(android.os.Looper.getMainLooper()).idle(); runCatching { button.performTouchInput { up() } }; compose.mainClock.advanceTimeBy(100); compose.mainClock.autoAdvance = true; settle(300) }

    @Test fun sosNeedsAFullHoldThenTextsEveryone() { ready(); go("sos")
        hold(500); assertNull("a short touch must not start it", shadowOf(app).peekNextStartedService()); assertTrue(shows("Too short"))
        hold(2_300); val s = service(); settle(); assertEquals(SosPhase.COUNTDOWN, Sos.state.value.phase); assertTrue(shows("will get")); assertNull(texts().lastSentMultipartTextMessageParams)
        shoot("sos-count"); seconds(13); assertEquals(SosPhase.RUNNING, Sos.state.value.phase); shoot("sos-running")
        assertEquals("both people were tried", listOf(1, 1), Sos.state.value.contacts.map { it.tries }); val last = texts().lastSentMultipartTextMessageParams
        assertEquals("+91 00000 00002", last.destinationAddress); val said = last.parts.joinToString(""); assertTrue(said, said.contains("I need help") && said.contains("MH 00 AA 0000"))
        tap("I’m safe"); pass(s); assertEquals(SosPhase.SAFE, Sos.state.value.phase); shoot("sos-safe") }
    @Test fun sosToOnePersonOnly() { ready(); go("sos"); tap("Everyone"); assertTrue(shows("Only Contact one")); hold(2_300); service(); seconds(13)
        assertEquals(listOf("Contact one"), Sos.state.value.contacts.map { it.contact.name }); assertEquals("+91 00000 00001", texts().lastSentMultipartTextMessageParams.destinationAddress) }
    @Test fun sosBackToEveryone() { ready(); go("sos"); tap("Everyone"); tap("Only Contact one"); assertTrue(shows("Everyone")); hold(2_300); service(); seconds(13); assertEquals(2, Sos.state.value.contacts.size) }
    @Test fun cancellingTheCountdownSendsNothing() { ready(); go("sos"); hold(2_300); val s = service(); seconds(4); tap("Cancel"); pass(s); seconds(12)
        assertEquals(SosPhase.IDLE, Sos.state.value.phase); assertNull(texts().lastSentMultipartTextMessageParams); assertTrue(shows("Hold for 2 seconds")) }
    @Test fun practiceSendsNothing() { ready(); go("sosset"); tap("Practise without sending"); service(); seconds(14)
        assertEquals(SosPhase.RUNNING, Sos.state.value.phase); assertTrue(shows("Practice")); assertNull(texts().lastSentMultipartTextMessageParams) }
}
