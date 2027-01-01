package org.opensense.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.opensense.app.storage.GarageStore
import org.opensense.app.storage.Look
import org.opensense.app.ui.*
import org.opensense.app.vehicle.VehicleHub
import org.opensense.car3d.Shot
import org.opensense.car3d.Window
import org.opensense.core.garage.*
import org.opensense.core.sos.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Draws screens and presses buttons on the computer. The 3D car is replaced by a still picture. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class OnScreen {
    @get:Rule val compose = createEmptyComposeRule()
    protected lateinit var model: OpenSenseViewModel
    protected lateinit var scenario: ActivityScenario<ComponentActivity>
    protected val out = File(System.getProperty("shots")!!).apply { mkdirs() }
    protected val stills = File(System.getProperty("stills")!!)
    private companion object { val pictures = HashMap<String, Bitmap>() }
    protected val phone = "w390dp-h844dp-port-440dpi"
    protected val layouts = listOf("phone" to phone, "land" to "w844dp-h390dp-land-440dpi", "tabp" to "w834dp-h1194dp-port-320dpi", "tabl" to "w1194dp-h834dp-land-320dpi")
    protected val routes = listOf("welcome", "connect", "car", "doors", "tyres", "warnings", "climate", "media", "radio", "drive", "trips", "record", "trip:t1", "eco", "garage", "fuel", "fueladd", "reminders", "reminderadd", "papers", "owner", "find", "sos", "sosset", "settings", "notify", "link", "backup", "health", "healthcheck", "healthpart:engine", "healthpart:battery", "healthpart:brakes", "healthpart:fuel", "healthlist", "healthalerts", "healthproblem:example")

    /** Drawn beforehand from the app's own 3D commands, so the car stands where it will on a real screen. */
    protected fun still(shot: Shot, window: Window): Bitmap? = listOf("${window.name}-${if (shot == Shot.WARNINGS) "WHEEL_REAR_RIGHT" else shot.name}", "${window.name}-${shot.name}").map { File(stills, "$it.webp") }.firstOrNull(File::exists)?.let { f -> pictures.getOrPut(f.name) { BitmapFactory.decodeFile(f.path) } }
    protected fun forget() { org.opensense.app.sos.Sos.mutable.value = SosState(); listOf("opensense_settings", "car_memory").forEach { ApplicationProvider.getApplicationContext<Application>().getSharedPreferences(it, 0).edit().clear().commit() }; listOf(VehicleHub::class.java, GarageStore::class.java).forEach { c -> c.getDeclaredField("instance").apply { isAccessible = true }.set(null, null) } }
    protected fun settle(millis: Long = 900) { repeat(3) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis / 3)); compose.mainClock.advanceTimeBy(millis / 3) }; Thread.sleep(15); shadowOf(Looper.getMainLooper()).idle(); compose.waitForIdle() }

    protected fun open(qualifiers: String, demo: Boolean = true, filled: Boolean = true, look: Look = Look.DARK) {
        RuntimeEnvironment.setQualifiers(qualifiers); forget()
        val app = ApplicationProvider.getApplicationContext<Application>()
        File(app.filesDir, "garage-v1.json").delete()
        model = OpenSenseViewModel(app); model.welcomeDone(); model.look = look
        if (filled) runBlocking { model.garage.update { sample() } }
        if (demo) model.demo(true)
        compose.mainClock.autoAdvance = true
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { a -> a.setContent { CompositionLocalProvider(LocalStandIn provides { shot, window -> still(shot, window)?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }) { XuvApp(model) } } }
        settle()
    }
    protected fun go(route: String) { if (route != "car") { model.routeRequest.value = "car"; settle(300) }; model.routeRequest.value = route; settle() }
    @After fun close() { if (::scenario.isInitialized) scenario.close() }

    protected fun sample(): GarageData { val day = 86_400_000L; val now = System.currentTimeMillis()
        return GarageData(
            fuel = (0..6).map { FuelEntry("f$it", now - (60 - it * 9) * day, 84_000.0 + it * 520, 38.0 + it % 3, 362_000L + it * 4_000, true) },
            reminders = listOf(Reminder(1, "Insurance renewal", now + 12 * day), Reminder(2, "Service", 0, dueKm = 90_000.0), Reminder(3, "Pollution check", now + 40 * day), Reminder(4, "Tyre rotation", now - 20 * day, done = true, doneAt = now - 19 * day)),
            trips = listOf(TripRecord("t1", now - day, now - day + 2_460_000, 23_400.0, 84.0, 2_100_000, 1, (0..60).map { TrackPoint(18.5 + it * .0011 + (it % 7) * .0002, 73.8 + it * .0008 - (it % 9) * .0003, it * 20_000L, 8f) }), TripRecord("t2", now - 3 * day, now - 3 * day + 1_500_000, 11_200.0, 62.0, 1_300_000, 0, emptyList())),
            parked = ParkedPlace(18.52, 73.85, 9f, now - 5_400_000, "Level 2"), documents = listOf(GarageDocument("d1", "Insurance.pdf", "content://x/1", "application/pdf"), GarageDocument("d2", "Owner's manual.pdf", "content://x/2", "application/pdf", true)),
            owner = OwnerRecord(name = "Sample Owner", registration = "MH 00 AA 0000", insurance = "Sample Insurance"), sos = SosSetup(listOf(SosContact("Contact one", "+91 00000 00001"), SosContact("Contact two", "+91 00000 00002"))),
            places = listOf(SavedPlace("Office", 18.55, 73.9))) }

    protected fun shoot(name: String) { val roots = compose.onAllNodes(isRoot()); val last = roots.fetchSemanticsNodes().size - 1
        roots[0].captureToImage().asAndroidBitmap().let { b -> File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
// A dialog has its own window, which captureToImage does not look into.
        if (last > 0) (roots.fetchSemanticsNodes()[last].root as androidx.compose.ui.node.RootForTest).let { it as android.view.View }.rootView.let { v -> val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); compose.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
            File(out, "$name-dialog.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }

    // ---- Every button ----
    protected fun SemanticsNode.words(): String { fun all(n: SemanticsNode): List<String> = n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.children.flatMap(::all)
        return all(this).distinct().joinToString(" ").replace('\n', ' ').take(60).ifEmpty { "?" } }
    protected fun screen(): Set<String> = compose.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { n -> with(n.config) {
        val parts = getOrNull(SemanticsProperties.ContentDescription).orEmpty() + getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + listOfNotNull(getOrNull(SemanticsProperties.EditableText)?.text?.let { "field=$it" }, getOrNull(SemanticsProperties.ToggleableState)?.name, getOrNull(SemanticsProperties.Selected)?.let { "selected=$it" }, getOrNull(SemanticsProperties.StateDescription), getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current?.let { "at=$it" })
        parts.joinToString("|").ifEmpty { null }?.let { "$it@${n.positionInRoot.let { p -> "${p.x.toInt() / 20},${p.y.toInt() / 40}" }}" } } }.toSet()
    protected val pressable = hasClickAction()

    private val inDialog = hasClickAction() and hasAnyAncestor(isDialog())
    private val result = StringBuilder(); private val dead = mutableListOf<String>()
    private fun app() = shadowOf(ApplicationProvider.getApplicationContext<Application>())
    /** Presses the [i]th button and says what changed. @return true if that opened a dialog. */
    private fun press(where: String, which: SemanticsMatcher, i: Int): Boolean {
        val node = compose.onAllNodes(which)[i]; val found = node.fetchSemanticsNode(); val name = "$where | ${found.words()}"
        if (SemanticsProperties.Disabled in found.config) { result.append("$name | off\n"); return false }
        val chosen = found.config.getOrNull(SemanticsProperties.Selected) == true || SemanticsActions.SetText in found.config
        while (app().nextStartedActivity != null) Unit
        try {
            runCatching { node.performScrollTo() }; settle(150); val before = screen(); val dialogs = compose.onAllNodes(isDialog()).fetchSemanticsNodes().size
            node.performTouchInput { click() }; settle()
            // Saving goes through the disk on another thread.
            var waited = 0; while (screen() == before && waited++ < 10 && shadowOf(ApplicationProvider.getApplicationContext<Application>()).peekNextStartedActivity() == null) { Thread.sleep(50); settle(90) }
            val after = screen(); val opened = generateSequence { app().nextStartedActivity }.map { it.action + " " + (it.data ?: "") }.toList() + listOfNotNull(app().nextStartedService?.component?.shortClassName)
            val change = (after - before).map { it.substringBefore('@') }.distinct().take(5).joinToString("; ").take(200)
            val what = listOfNotNull(change.ifEmpty { null } ?: "gone".takeIf { (before - after).isNotEmpty() }, opened.takeIf { it.isNotEmpty() }?.let { "OPENS $it" }).joinToString(" ")
            if (what.isEmpty() && !chosen) dead += name
            result.append("$name | ${what.ifEmpty { if (chosen) "already chosen, or a text field" else "NOTHING" }}\n")
            return compose.onAllNodes(isDialog()).fetchSemanticsNodes().size > dialogs
        } catch (e: Throwable) { dead += "$name | $e".take(300); result.append("$name | FAILED $e\n".take(600)); return false }
    }
    protected fun pressAll(size: String, routes: List<String>, demo: Boolean, filled: Boolean) {
        val fresh = { route: String -> if (::scenario.isInitialized) scenario.close(); open(size, demo, filled); go(route) }
        for (route in routes) {
            fresh(route); val count = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().size
            for (i in 0 until count) {
                if (i > 0) fresh(route)
                if (!press(route, hasClickAction(), i)) continue
                val inside = compose.onAllNodes(inDialog).fetchSemanticsNodes().size
                val days = Regex("(Mon|Tues|Wednes|Thurs|Fri|Satur|Sun)day, .*"); val names = compose.onAllNodes(inDialog).fetchSemanticsNodes().map { it.words() }; val some = names.indices.filter { days.matches(names[it]) }.let { all -> all.drop(12).take(2) }
                for (k in 0 until inside) { if (days.matches(names[k]) && k !in some) continue; fresh(route); val opener = compose.onAllNodes(hasClickAction())[i]; val name = opener.fetchSemanticsNode().words(); runCatching { opener.performScrollTo() }; opener.performTouchInput { click() }; settle(); press("$route > $name", inDialog, k) }
            }
        }
        File(out, "buttons-${javaClass.simpleName}.txt").writeText(result.toString())
        Assert.assertEquals("buttons that do nothing", emptyList<String>(), dead)
    }
}
class DrawingTest : OnScreen() {
    @Test fun drawPhone() = draw(0)
    @Test fun drawSideways() = draw(1)
    @Test fun drawTablet() = draw(2)
    @Test fun drawTabletSideways() = draw(3)
    @Test fun drawBoxes() = listOf(phone to "phone", layouts[1].second to "land").forEach { (size, name) -> close(); open(size); go("reminderadd"); listOf("a week", "no distance,", java.time.LocalDate.now().plusMonths(3).dayOfMonth.toString()).forEach { t -> compose.onAllNodes(hasClickAction() and hasText(t, substring = true))[0].performClick(); settle(); shoot("$name-box-${t.take(5).trim(',', ' ')}"); go("reminderadd") } }
    @Test fun drawLight() { open(phone, look = Look.LIGHT); listOf("car", "climate", "media", "garage", "tyres", "sos").forEach { go(it); shoot("light-${it}") } }
    @Test fun drawEmpty() { open(phone, demo = false, filled = false); routes.forEach { go(it); shoot("empty-${it.substringBefore(':')}") } }
    protected fun draw(index: Int) { val (name, size) = layouts[index]; open(size); routes.forEach { go(it); shoot("$name-${it.replace(':', '-')}") } }

}
class ButtonsPhone0Test : OnScreen() { @Test fun press() = pressAll(layouts[0].second, routes.drop(0).take(7), demo = true, filled = true) }
class ButtonsPhone1Test : OnScreen() { @Test fun press() = pressAll(layouts[0].second, routes.drop(7).take(7), demo = true, filled = true) }
class ButtonsPhone2Test : OnScreen() { @Test fun press() = pressAll(layouts[0].second, routes.drop(14).take(7), demo = true, filled = true) }
class ButtonsPhone3Test : OnScreen() { @Test fun press() = pressAll(layouts[0].second, routes.drop(21).take(7), demo = true, filled = true) }
class ButtonsSideways0Test : OnScreen() { @Test fun press() = pressAll(layouts[1].second, routes.drop(0).take(7), demo = true, filled = true) }
class ButtonsSideways1Test : OnScreen() { @Test fun press() = pressAll(layouts[1].second, routes.drop(7).take(7), demo = true, filled = true) }
class ButtonsSideways2Test : OnScreen() { @Test fun press() = pressAll(layouts[1].second, routes.drop(14).take(7), demo = true, filled = true) }
class ButtonsSideways3Test : OnScreen() { @Test fun press() = pressAll(layouts[1].second, routes.drop(21).take(7), demo = true, filled = true) }
class ButtonsTablet0Test : OnScreen() { @Test fun press() = pressAll(layouts[2].second, routes.drop(0).take(7), demo = true, filled = true) }
class ButtonsTablet1Test : OnScreen() { @Test fun press() = pressAll(layouts[2].second, routes.drop(7).take(7), demo = true, filled = true) }
class ButtonsTablet2Test : OnScreen() { @Test fun press() = pressAll(layouts[2].second, routes.drop(14).take(7), demo = true, filled = true) }
class ButtonsTablet3Test : OnScreen() { @Test fun press() = pressAll(layouts[2].second, routes.drop(21).take(7), demo = true, filled = true) }
class ButtonsTabletSideways0Test : OnScreen() { @Test fun press() = pressAll(layouts[3].second, routes.drop(0).take(7), demo = true, filled = true) }
class ButtonsTabletSideways1Test : OnScreen() { @Test fun press() = pressAll(layouts[3].second, routes.drop(7).take(7), demo = true, filled = true) }
class ButtonsTabletSideways2Test : OnScreen() { @Test fun press() = pressAll(layouts[3].second, routes.drop(14).take(7), demo = true, filled = true) }
class ButtonsTabletSideways3Test : OnScreen() { @Test fun press() = pressAll(layouts[3].second, routes.drop(21).take(7), demo = true, filled = true) }
class ButtonsAway0Test : OnScreen() { @Test fun press() = pressAll(phone, routes.drop(0).take(7), demo = false, filled = false) }
class ButtonsAway1Test : OnScreen() { @Test fun press() = pressAll(phone, routes.drop(7).take(7), demo = false, filled = false) }
class ButtonsAway2Test : OnScreen() { @Test fun press() = pressAll(phone, routes.drop(14).take(7), demo = false, filled = false) }
class ButtonsAway3Test : OnScreen() { @Test fun press() = pressAll(phone, routes.drop(21).take(7), demo = false, filled = false) }
class ButtonsPhone4Test : OnScreen() { @Test fun press() = pressAll(layouts[0].second, routes.drop(28), demo = true, filled = true) }
class ButtonsSideways4Test : OnScreen() { @Test fun press() = pressAll(layouts[1].second, routes.drop(28), demo = true, filled = true) }
class ButtonsTablet4Test : OnScreen() { @Test fun press() = pressAll(layouts[2].second, routes.drop(28), demo = true, filled = true) }
class ButtonsTabletSideways4Test : OnScreen() { @Test fun press() = pressAll(layouts[3].second, routes.drop(28), demo = true, filled = true) }
class ButtonsAway4Test : OnScreen() { @Test fun press() = pressAll(phone, routes.drop(28), demo = false, filled = false) }
