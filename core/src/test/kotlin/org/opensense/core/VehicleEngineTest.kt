package org.opensense.core

import kotlinx.coroutines.*
import org.junit.After
import org.junit.Test
import org.opensense.core.diagnostics.DiagnosticLog
import org.opensense.core.model.LiveVehicle
import org.opensense.core.protocol.*
import org.opensense.core.session.*
import java.io.*
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.test.*

/** Runs whole connections against a head unit simulated in memory, including ones that misbehave. */
class VehicleEngineTest {
    private fun frame(id: Int, vararg p: Int): ByteArray {
        val logical = listOf(id, (id + p.size + p.sum()) % 256, p.size) + p.toList()
        return logical.flatMap { listOf((80 + it / 16).toByte(), (80 + it % 16).toByte()) }.toByteArray()
    }
    private val poll = frame(1, 0)
    private val range = frame(10, 0, 14, 46, 5, 0, 1, 156)
    private val media = frame(20, 0, 1, 0, 3, 0, 12)

    /** Blocks like a Bluetooth socket: reads wait for data, and closing ends them with an exception. */
    private class FakeSocket(private val onConnect: (FakeSocket) -> Unit) : HeadUnitSocket {
        private val incoming = LinkedBlockingQueue<Int>()
        val sent = ByteArrayOutputStream()
        val closed = CountDownLatch(1)
        fun say(bytes: ByteArray) = bytes.forEach { incoming.put(it.toInt() and 255) }
        fun hangUp() = incoming.put(-1)
        private fun open() { if (closed.count == 0L) throw IOException("closed") }
        override fun connect() { onConnect(this); open() }
        override fun close() { closed.countDown(); incoming.put(-2) }
        override val input = object : InputStream() {
            override fun read(): Int { open(); val b = incoming.take(); if (b == -2) { incoming.put(-2); throw IOException("closed") }; return b }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val first = read(); if (first < 0) return -1
                b[off] = first.toByte(); var n = 1
                while (n < len) { val next = incoming.peek() ?: break; if (next < 0) break; incoming.poll(); b[off + n++] = next.toByte() }
                return n
            }
        }
        override val output = object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()))
            override fun write(b: ByteArray, off: Int, len: Int) { open(); synchronized(sent) { sent.write(b, off, len) } }
        }
        fun sentBytes() = synchronized(sent) { sent.toByteArray() }
    }
    /** [script] decides what each connection attempt meets. Attempts are numbered from 1 across both ways in. */
    private class FakeCar(@Volatile var nearby: Boolean = true, val script: (Int, Boolean, FakeSocket) -> Unit) : HeadUnit {
        val attempts = AtomicInteger()
        val sockets = CopyOnWriteArrayList<FakeSocket>()
        override fun socket(fallback: Boolean): HeadUnitSocket {
            val number = attempts.incrementAndGet()
            return FakeSocket { script(number, fallback, it) }.also(sockets::add)
        }
        override fun isNearby() = nearby
    }
    private val timings = SessionTimings(connect = 150, betweenSockets = 5, hello = 40, helloAgain = 60, page = 5, follow = 30, silence = 400, tick = 10, commandGap = 40, healthTrial = 200, healthPause = 50, healthTurn = 60,
        retries = listOf(20, 30, 40), stable = 300)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val summaries = CopyOnWriteArrayList<String>()
    @Volatile private var allowed = true
    private val engine = VehicleEngine(scope, DiagnosticLog(), { allowed }, { summaries.add(it) }, timings) { System.nanoTime() / 1_000_000 }
    @After fun stop() { engine.disconnect(); scope.cancel() }

    private fun until(what: String, millis: Long = 4000, check: () -> Boolean) {
        val end = System.nanoTime() + millis * 1_000_000
        while (!check()) { if (System.nanoTime() > end) fail("never happened: $what. State: ${engine.state.value}. Attempts: $summaries"); Thread.sleep(2) }
    }
    private fun link() = engine.state.value.link
    private fun ByteArray.has(part: ByteArray) = (0..size - part.size).any { at -> part.indices.all { this[at + it] == part[it] } }
    private val refuse: (FakeSocket) -> Unit = { throw IOException("refused") }

    @Test fun normalCarConnectsAnswersThePollAndDeliversReadings() {
        val car = FakeCar { _, _, s -> s.say(poll + range + media) }
        engine.connect(car, automatic = true)
        until("connected") { link() == VehicleLink.ACTIVE && engine.state.value.vehicle.range == 412 }
        assertEquals(1, car.attempts.get())
        repeat(30) { Thread.sleep(40); car.sockets[0].say(poll) } // a real car keeps polling; the reply follows a second later
        assertTrue(car.sockets[0].sentBytes().let { it.has(VehicleCommands.configuration()) && it.has(VehicleCommands.pollReply()) })
        engine.volume(13)
        assertEquals(CommandStatus.QUEUED, engine.state.value.command)
        until("volume sent") { car.sockets[0].sentBytes().has(VehicleCommands.volume(13)) }
        assertEquals(12, engine.state.value.vehicle.media?.volume) // the car has not confirmed it
    }
    // ---- Car health ----
    private val healthPage = VehicleCommands.page(HeadUnitPage.HEALTH)
    private fun count(socket: FakeSocket, part: ByteArray) = socket.sentBytes().let { all -> (0..all.size - part.size).count { at -> part.indices.all { all[at + it] == part[it] } } }
    private fun answer() = frame(60, *IntArray(155).also { it[8] = 52; it[7] = 3 })
    /** Polls like a car, and answers the health question when [answers]. */
    private fun living(socket: FakeSocket, answers: Boolean) = scope.launch(Dispatchers.IO) { var said = 0
        while (isActive && socket.closed.count > 0) { socket.say(poll); val asked = count(socket, healthPage); if (answers && asked > said) { said = asked; socket.say(answer()) }; delay(10) } }
    @Test fun healthIsNeverAskedUnlessWanted() { val car = FakeCar { _, _, s -> s.say(poll + range); living(s, true) }; engine.connect(car, true); until("connected") { link() == VehicleLink.ACTIVE }; Thread.sleep(400); assertEquals(0, count(car.sockets[0], healthPage)) }
    @Test fun aCarThatAnswersIsFoundAndTheOpenScreenIsNamedAgain() { val car = FakeCar { _, _, s -> s.say(poll + range); living(s, true) }; engine.connect(car, true); until("connected") { link() == VehicleLink.ACTIVE }; until("page named") { count(car.sockets[0], VehicleCommands.page(HeadUnitPage.VEHICLE)) == 1 }
        assertTrue(engine.askHealth()); until("answered") { engine.state.value.health == HealthAsk.ANSWERED }; assertEquals(820, engine.state.value.vehicle.health?.get(org.opensense.core.model.HealthItem.RPM)); until("back to the open screen") { count(car.sockets[0], VehicleCommands.page(HeadUnitPage.VEHICLE)) >= 2 }
        val asked = count(car.sockets[0], healthPage); Thread.sleep(200); assertEquals(asked, count(car.sockets[0], healthPage), "one question, not a habit") }
    @Test fun aSilentCarKeepsItsConnection() { val car = FakeCar { _, _, s -> s.say(poll + range); living(s, false) }; engine.connect(car, true); until("connected") { link() == VehicleLink.ACTIVE }
        engine.askHealth(); assertEquals(HealthAsk.ASKING, engine.state.value.health); until("given up") { engine.state.value.health == HealthAsk.SILENT }; Thread.sleep(300); assertEquals(VehicleLink.ACTIVE, link()); assertEquals(1, car.attempts.get()); assertEquals(412, engine.state.value.vehicle.range); assertTrue(count(car.sockets[0], VehicleCommands.page(HeadUnitPage.VEHICLE)) >= 2) }
    @Test fun watchingTakesTurnsWithTheOpenScreen() { val car = FakeCar { _, _, s -> s.say(poll + range); living(s, true) }; engine.watchHealth(true); engine.connect(car, true); until("connected") { link() == VehicleLink.ACTIVE }; until("asked a few times") { count(car.sockets[0], healthPage) >= 4 }
        val asked = count(car.sockets[0], healthPage); assertTrue(count(car.sockets[0], VehicleCommands.page(HeadUnitPage.VEHICLE)) >= asked - 1); engine.watchHealth(false); Thread.sleep(150); val then = count(car.sockets[0], healthPage); Thread.sleep(300); assertEquals(then, count(car.sockets[0], healthPage)) }
    @Test fun aCarThatStopsAnsweringIsAskedLess() { val car = FakeCar { _, _, s -> s.say(poll + range); living(s, false) }; engine.watchHealth(true); engine.connect(car, true); until("connected") { link() == VehicleLink.ACTIVE }; Thread.sleep(900); val asked = count(car.sockets[0], healthPage); assertTrue(asked in 2..9, "asked $asked times"); assertEquals(VehicleLink.ACTIVE, link()) }
    @Test fun stoppingTheFirstQuestionGoesBackToTheOpenScreen() { val car = FakeCar { _, _, s -> s.say(poll + range); living(s, false) }; engine.connect(car, true); until("connected") { link() == VehicleLink.ACTIVE }; engine.askHealth(); until("asked") { count(car.sockets[0], healthPage) > 0 }; engine.stopAskingHealth(); assertEquals(HealthAsk.IDLE, engine.state.value.health); until("named again") { count(car.sockets[0], VehicleCommands.page(HeadUnitPage.VEHICLE)) >= 2 }; engine.disconnect(); assertFalse(engine.askHealth()) }

    @Test fun backupWayInIsUsedWhenTheFirstIsRefused() {
        val car = FakeCar { _, fallback, s -> if (fallback) s.say(poll) else refuse(s) }
        engine.connect(car, automatic = false)
        until("connected") { link() == VehicleLink.ACTIVE }
        assertEquals(2, car.attempts.get())
    }
    @Test fun aConnectThatHangsIsCutShort() {
        val car = FakeCar { number, _, s -> if (number == 1) { s.closed.await(); throw IOException("timed out") } else s.say(poll) }
        engine.connect(car, automatic = false)
        until("connected") { link() == VehicleLink.ACTIVE }
    }
    @Test fun aCarThatIsNotReadyYetIsRetriedWithoutTheUser() {
        val car = FakeCar { number, _, s -> if (number < 9) refuse(s) else s.say(poll) }
        engine.connect(car, automatic = true)
        until("connected") { link() == VehicleLink.ACTIVE }
        assertEquals(9, car.attempts.get())
    }
    /** The official app's car: says nothing at all until it is greeted, then accepts, polls and reports the open page. */
    private fun answersOnlyTo(greeting: ByteArray, socket: FakeSocket) = scope.launch(Dispatchers.IO) {
        while (!socket.sentBytes().has(greeting)) delay(2)
        socket.say(frame(2, 0) + poll)
        while (!socket.sentBytes().has(VehicleCommands.page(HeadUnitPage.VEHICLE))) delay(2)
        socket.say(range)
    }
    @Test fun aHeadUnitThatWaitsForTheHelloConnects() {
        val car = FakeCar { _, _, s -> answersOnlyTo(VehicleCommands.hello(), s) }
        engine.connect(car, automatic = true)
        until("connected") { link() == VehicleLink.ACTIVE && engine.state.value.vehicle.range == 412 }
        assertEquals(1, car.attempts.get())
        engine.disconnect()
        until("said goodbye") { car.sockets[0].sentBytes().has(VehicleCommands.goodbye()) }
        until("closed") { car.sockets[0].closed.count == 0L }
    }
    @Test fun aHeadUnitThatMissesTheFirstHelloIsAskedAgain() {
        val car = FakeCar { _, _, s -> answersOnlyTo(VehicleCommands.configuration(), s) }
        engine.connect(car, automatic = true)
        until("connected") { link() == VehicleLink.ACTIVE }
        assertEquals(1, car.attempts.get())
    }
    @Test fun anAnsweredHelloIsNotRepeated() {
        val car = FakeCar { _, _, s -> s.say(frame(2, 0)) }
        engine.connect(car, automatic = true)
        until("connected") { link() == VehicleLink.ACTIVE }
        Thread.sleep(200)
        assertFalse(car.sockets[0].sentBytes().has(VehicleCommands.hello()))
    }
    @Test fun aHeadUnitThatNeverAnswersIsReportedAsSilentWithTheHellosCounted() {
        val car = FakeCar(nearby = false) { _, _, _ -> }
        engine.connect(car, automatic = true)
        until("reported") { summaries.isNotEmpty() }
        assertContains(summaries[0], "reason=no_reply"); assertContains(summaries[0], "welcomed=false")
        assertTrue(Regex("hellos=(\\d+)").find(summaries[0])!!.groupValues[1].toInt() > 1)
    }
    @Test fun aHeadUnitThatEndsTheSessionIsJoinedAgain() {
        val car = FakeCar { number, _, s -> s.say(frame(2, 0) + poll); if (number == 1) s.say(frame(2, 2)) }
        engine.connect(car, automatic = true)
        until("rejoined") { car.attempts.get() == 2 && link() == VehicleLink.ACTIVE }
        assertContains(summaries[0], "car_ended")
    }
    @Test fun theOpenPageIsNamedOnConnectingAndWheneverItChanges() {
        val car = FakeCar { _, _, s -> s.say(poll) }
        engine.show(HeadUnitPage.TYRES)
        engine.connect(car, automatic = true)
        until("first page") { car.sockets.firstOrNull()?.sentBytes()?.has(VehicleCommands.page(HeadUnitPage.TYRES)) == true }
        engine.show(HeadUnitPage.AUDIO)
        until("next page") { car.sockets[0].sentBytes().has(VehicleCommands.page(HeadUnitPage.AUDIO)) }
    }
    @Test fun droppedSessionClearsReadingsAndComesBackByItself() {
        val car = FakeCar { _, _, s -> s.say(poll + range) }
        engine.connect(car, automatic = true)
        until("connected") { engine.state.value.vehicle.range == 412 }
        car.sockets[0].hangUp()
        until("cleared") { link() == VehicleLink.CONNECTING && engine.state.value.vehicle == LiveVehicle() }
        until("back") { car.attempts.get() == 2 && engine.state.value.vehicle.range == 412 }
    }
    @Test fun damagedDataInTinyPiecesDoesNotDropTheSession() {
        val car = FakeCar { _, _, s -> s.say(poll) }
        engine.connect(car, automatic = true)
        until("connected") { link() == VehicleLink.ACTIVE }
        val random = Random(7)
        repeat(40) {
            car.sockets[0].say(ByteArray(random.nextInt(1, 9)) { random.nextInt(256).toByte() })
            (poll + range).forEach { b -> car.sockets[0].say(byteArrayOf(b)) }
        }
        until("still reading") { engine.state.value.vehicle.range == 412 && engine.state.value.rejected > 0 }
        assertEquals(1, car.attempts.get()); assertEquals(VehicleLink.ACTIVE, link())
    }
    @Test fun aLinkThatGoesQuietIsReplaced() {
        val car = FakeCar { _, _, s -> s.say(poll + range) }
        engine.connect(car, automatic = true)
        until("replaced") { car.attempts.get() >= 2 && link() == VehicleLink.ACTIVE }
    }
    @Test fun readingsStayWhileOnlyPollsArrive() {
        val car = FakeCar { _, _, s -> s.say(poll + range) }
        engine.connect(car, automatic = true)
        repeat(20) { Thread.sleep(40); car.sockets.firstOrNull()?.say(poll) } // twice the silence limit
        assertEquals(412, engine.state.value.vehicle.range); assertEquals(1, car.attempts.get())
    }
    @Test fun givesUpWithAClearMessageOnlyWhenTheCarIsNotAround() {
        val away = FakeCar(nearby = false) { _, _, s -> refuse(s) }
        engine.connect(away, automatic = false)
        until("gave up") { link() == VehicleLink.FAILED }
        assertEquals(8, away.attempts.get()) // first try and three retries, two ways in each
        assertContains(engine.state.value.message, "Couldn't open")
        val near = FakeCar { number, _, s -> if (number <= 20) refuse(s) else s.say(poll) }
        engine.connect(near, automatic = true)
        until("kept trying") { link() == VehicleLink.ACTIVE }
    }
    @Test fun headUnitRefusingBlueSenseIsReportedAndRetried() {
        val car = FakeCar { number, _, s -> s.say(if (number == 1) frame(4, 4) else poll) }
        engine.connect(car, automatic = true)
        until("connected") { link() == VehicleLink.ACTIVE }
        assertContains(summaries.first(), "protocol_rejected")
    }
    @Test fun disconnectAlwaysWinsAndStaysDisconnected() {
        val stages = listOf<(Int, Boolean, FakeSocket) -> Unit>(
            { _, _, s -> s.closed.await(); throw IOException() }, { _, _, s -> refuse(s) }, { _, _, s -> s.say(poll + range) }, { _, _, _ -> })
        stages.forEach { script ->
            val car = FakeCar(script = script)
            engine.connect(car, automatic = true)
            until("started") { car.attempts.get() > 0 }
            Thread.sleep(25); engine.disconnect()
            val attempts = car.attempts.get()
            Thread.sleep(150)
            assertEquals(VehicleLinkState(), engine.state.value); assertTrue(car.attempts.get() <= attempts + 1)
            assertTrue(car.sockets.all { it.closed.count == 0L }, "a socket was left open")
        }
    }
    @Test fun turningOffTheCarStopsRetriesAndRejoiningWorks() {
        val car = FakeCar { _, _, s -> s.say(poll) }
        engine.connect(car, automatic = true)
        until("connected") { link() == VehicleLink.ACTIVE }
        engine.carLeft(); car.sockets[0].hangUp()
        until("ended") { link() == VehicleLink.FAILED && !engine.running }
        Thread.sleep(100); assertEquals(1, car.attempts.get())
        engine.connect(car, automatic = true)
        until("rejoined") { link() == VehicleLink.ACTIVE }
    }
    @Test fun losingPermissionEndsTheSessionWithoutRetrying() {
        val car = FakeCar { _, _, s -> s.say(poll) }
        engine.connect(car, automatic = true)
        until("connected") { link() == VehicleLink.ACTIVE }
        allowed = false
        until("ended") { link() == VehicleLink.FAILED }
        assertContains(engine.state.value.message, "permission")
        Thread.sleep(80); assertEquals(1, car.attempts.get())
    }
    @Test fun commandsThatCannotBeSentSayWhy() {
        val car = FakeCar { _, _, s -> s.say(poll + media) }
        engine.volume(5); assertEquals(CommandStatus.UNAVAILABLE, engine.state.value.command)
        engine.connect(car, automatic = true)
        until("connected") { link() == VehicleLink.ACTIVE && engine.state.value.vehicle.media != null }
        engine.volume(5); engine.volume(6)
        assertEquals(CommandStatus.RATE_LIMITED, engine.state.value.command)
        car.sockets[0].say(frame(1, 1))
        until("busy") { engine.state.value.busy }
        Thread.sleep(50); engine.volume(7); assertEquals(CommandStatus.BUSY, engine.state.value.command)
    }
    @Test fun rapidReconnectingNeverMixesSessionsUp() {
        val random = Random(3)
        repeat(60) {
            engine.connect(FakeCar { _, _, s -> s.say(poll + range) }, automatic = it % 2 == 0)
            Thread.sleep(random.nextLong(0, 12))
            if (it % 3 == 0) engine.disconnect()
        }
        val last = FakeCar { _, _, s -> s.say(poll + range) }
        engine.connect(last, automatic = false)
        until("last one won") { link() == VehicleLink.ACTIVE && engine.state.value.vehicle.range == 412 }
        assertEquals(1, last.attempts.get())
    }
    @Test fun reportHoldsCountsAndMessageKindsButNoContents() {
        val title = "Secret song"
        val song = frame(23, *IntArray(61) { i -> if (i in 1..title.length) title[i - 1].code else 0 })
        val car = FakeCar(nearby = false) { _, _, s -> s.say(poll + song + range + range) }
        engine.connect(car, automatic = true)
        until("title shown") { engine.state.value.vehicle.media?.title == title }
        car.sockets[0].hangUp()
        until("reported") { summaries.isNotEmpty() }
        assertContains(summaries[0], "messages=1/1x1,23/61x1,10/7x2"); assertFalse("Secret" in summaries[0])
    }

    /** Written out by hand from the original app's own message builders, not from [VehicleCommands]. */
    private fun original(id: Int, vararg payload: Int): ByteArray {
        val all = listOf(id, (id + payload.size + payload.sum()) % 256, payload.size) + payload.toList()
        return all.flatMap { listOf((it / 16).toByte(), (it % 16).toByte()) }.toByteArray()
    }
    private val climate = frame(35, 0, 1, 0, 0, 0, 4, 46, 0, 22, 46, 0, 0, 1, 0, 0, 0, 0, 0, 1, 0, 0)
    private fun station(band: Int) = frame(22, 0, band, 0, 0, *"98.3".map { it.code }.toIntArray(), 0, 0, 0, 0, 0, 3)

    @Test fun everyButtonSendsWhatTheOriginalSends() {
        val car = FakeCar { _, _, s -> s.say(poll + frame(40, 0, 0) + climate + frame(20, 0, 5, 0, 4, 0, 12) + station(1)) }
        engine.connect(car, automatic = true)
        until("ready") { engine.state.value.vehicle.let { it.climate?.target == 22.0 && it.media?.station == "98.3" } && engine.state.value.celsius == true }
        val polls = scope.launch(Dispatchers.IO) { while (isActive) { delay(50); car.sockets[0].say(poll) } }
        val problems = mutableListOf<String>()
        fun press(button: String, expected: ByteArray, action: () -> CommandStatus) {
            val before = car.sockets[0].sentBytes().size
            until("$button accepted") { action() == CommandStatus.QUEUED }
            val end = System.nanoTime() + 1_000_000_000
            while (!car.sockets[0].sentBytes().let { it.copyOfRange(before, it.size) }.has(expected)) { if (System.nanoTime() > end) { problems += button; break }; Thread.sleep(2) }
        }
        press("Play", original(17, 0)) { engine.media(MediaAction.PLAY) }
        press("Pause", original(17, 1)) { engine.media(MediaAction.PAUSE) }
        press("Next", original(17, 3)) { engine.media(MediaAction.NEXT) }
        press("Previous", original(17, 4)) { engine.media(MediaAction.PREVIOUS) }
        press("Radio sound on", original(17, 5)) { engine.radioMute(false) }
        press("Radio mute", original(17, 6)) { engine.radioMute(true) }
        press("Hold next", original(17, 7)) { engine.media(MediaAction.FORWARD) }
        press("Hold previous", original(17, 8)) { engine.media(MediaAction.REWIND) }
        press("iPod", original(18, 0)) { engine.media(MediaAction.IPOD) }
        press("USB", original(18, 1)) { engine.media(MediaAction.USB) }
        press("AUX", original(18, 2)) { engine.media(MediaAction.AUX) }
        press("Bluetooth audio", original(18, 3)) { engine.media(MediaAction.BLUETOOTH) }
        press("Band", original(18, 4)) { engine.media(MediaAction.RADIO) }
        (0..30).forEach { v -> press("Volume $v", original(21, v)) { engine.volume(v) } }
        (1..6).forEach { n -> press("Station $n", original(25, n)) { engine.radioPreset(n) } }
        press("Refresh, FM", original(25, 1)) { engine.refreshStations() }
        press("Next band", original(26, 1)) { engine.nextRadioBand() }
        press("Units, UK", original(33, 0, 0)) { engine.units(true) }
        press("Units, US", original(33, 0, 1)) { engine.units(false) }
        press("EcoSense reset", original(44, 1, 1)) { engine.resetEcoSense() }
        listOf(ClimateSwitch.AC to 0, ClimateSwitch.ECON to 1, ClimateSwitch.RECIRCULATE to 4, ClimateSwitch.AUTO to 6, ClimateSwitch.REAR to 8).forEach { (which, number) -> listOf(true to 1, false to 0).forEach { (on, bit) ->
            press("$which $on", original(36, number, bit)) { engine.climate(which, on) } } }
        (0..5).forEach { m -> press("Air $m", original(36, 7, m)) { engine.vent(m) } }
        press("Fan off", original(36, 5, 0)) { engine.fan(0) }
        (1..7).forEach { f -> press("Fan $f", original(36, 2, f + 1)) { engine.fan(f) } }
        (34..64).forEach { half -> press("${half / 2.0} degrees", original(38, 0, half / 2, 46, if (half % 2 == 0) 0 else 5)) { engine.temperature(half / 2.0) } }
        assertEquals(emptyList(), problems)
        car.sockets[0].say(station(5)); until("AM") { engine.state.value.vehicle.media?.radioBand == 5 }
        press("Refresh, AM", original(25, 0)) { engine.refreshStations() }
        assertEquals(emptyList(), problems)
        assertEquals(1, car.attempts.get(), "one connection throughout"); polls.cancel()
    }
    @Test fun theSongTheStationAndTheStoredStationsAreAskedFor() {
        val car = FakeCar { _, _, s -> s.say(poll + frame(20, 0, 5, 0, 4, 0, 12)) }
        engine.connect(car, automatic = true); until("ready") { link() == VehicleLink.ACTIVE }
        engine.show(HeadUnitPage.AUDIO)
        fun asked(page: Int) = until("asked for $page") { car.sockets[0].sentBytes().has(original(3, page)) }
        asked(1); asked(24); car.sockets[0].say(station(1)); asked(29)
        assertFalse(car.sockets[0].sentBytes().has(original(3, 23)))
        val list = (1..6).flatMap { n -> listOf(n) + "10$n.5".map { it.code } + listOf(0, 0, 0) + 0 }
        car.sockets[0].say(frame(24, 0, *list.dropLast(1).toIntArray()))
        until("stations") { engine.state.value.vehicle.media?.presets?.size == 6 }
        assertEquals("104.5", engine.state.value.vehicle.media?.presets?.get(4))
        car.sockets[0].say(frame(20, 0, 0, 0, 3, 0, 12)); asked(23)
        car.sockets[0].say(frame(23, 0, *"Sample".map { it.code }.toIntArray(), *IntArray(54)))
        until("title") { engine.state.value.vehicle.media?.title == "Sample" }
        car.sockets[0].say(frame(20, 0, 0, 0, 1, 0, 12)); until("the old title is gone") { engine.state.value.vehicle.media.let { it?.source == 1 && it.title == null } }
    }
    @Test fun sourcesAreNamedInTheOriginalsOrder() {
        // Flags in the order iPod, USB, AUX, Bluetooth, radio, CD: only AUX fitted here.
        val car = FakeCar { _, _, s -> s.say(poll + frame(19, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0)) }
        engine.connect(car, automatic = true); until("sources") { engine.state.value.vehicle.media?.availableSources == setOf(2) }
    }
}
