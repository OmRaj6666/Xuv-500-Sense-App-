package org.opensense.core.session

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import org.opensense.core.control.CarControls
import org.opensense.core.diagnostics.*
import org.opensense.core.model.LiveVehicle
import org.opensense.core.protocol.*
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

private enum class EndReason(val message: String, val retry: Boolean = true) {
    PERMISSION_REVOKED("Bluetooth permission was turned off. Allow Nearby devices, then connect again.", retry = false),
    PROTOCOL_REJECTED("The head unit turned down the BlueSense connection."),
    SOCKET_OPEN_FAILED("Couldn't open the BlueSense connection. Check that Android shows the head unit connected, and close any other BlueSense app."),
    CAR_ENDED("The head unit ended the BlueSense connection."),
    CLOSED_SILENT("The head unit closed the connection without sending anything."),
    NO_REPLY("Connected over Bluetooth, but the head unit sent nothing."),
    STARTUP_INCOMPLETE("The head unit sent data, but BlueSense startup did not finish."),
    LEGACY_PROTOCOL("This head unit appears to use Legacy BlueSense (Visteon), not the newer protocol."),
    SESSION_ENDED("The BlueSense connection dropped."),
}

/** Counts only: no names, addresses or message contents. */
private class Attempt(val automatic: Boolean, val number: Int) {
    @Volatile var opened = 0L
    @Volatile var firstWrite = 0L
    @Volatile var firstRead = 0L
    @Volatile var readyAt = 0L
    @Volatile var writes = 0
    @Volatile var bytes = 0L
    @Volatile var accepted = 0
    @Volatile var rejected = 0
    @Volatile var hellos = 0
    @Volatile var welcomed = false
    @Volatile var fallback = false
    @Volatile var activeProtocol = "none"
    @Volatile var firstByte = -1
    /** Which kinds of message arrived, as "ID/length" and how often. Never what they contained. */
    @Volatile var shapes: Map<String, Int> = emptyMap()
    private fun since(time: Long) = if (time == 0L || opened == 0L) -1 else time - opened
    fun sessionMillis(now: Long) = if (readyAt == 0L) 0 else now - readyAt
    fun summary(reason: EndReason) = "attempt=$number automatic=$automatic protocol=$activeProtocol reason=${reason.name.lowercase()} fallbackSocket=$fallback writes=$writes " +
        "incomingBytes=$bytes firstByte=${if (firstByte < 0) "none" else "0x%02x".format(firstByte)} acceptedFrames=$accepted rejectedFrames=$rejected firstWriteMs=${since(firstWrite)} firstReadMs=${since(firstRead)} hellos=$hellos welcomed=$welcomed " +
        "messages=" + shapes.entries.joinToString(",") { "${it.key}x${it.value}" }.ifEmpty { "none" }
}

/**
 * Keeps one BlueSense connection going. A dropped session is retried with growing waits until it
 * comes back, the car leaves, the user disconnects or the attempts run out. No Android dependency,
 * so the whole life of a connection can be tested against a simulated head unit.
 */
class VehicleEngine(private val scope: CoroutineScope, private val log: DiagnosticLog, private val permitted: () -> Boolean,
    private val report: (String) -> Unit = {}, private val timings: SessionTimings = SessionTimings(),
    private val protocolMode: () -> ProtocolMode = { ProtocolMode.AUTO }, private val preferSecure: () -> Boolean = { false },
    private val now: () -> Long) : CarControls {
    private val mutable = MutableStateFlow(VehicleLinkState())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var car: HeadUnit? = null
    private var socket: HeadUnitSocket? = null
    private var page = HeadUnitPage.VEHICLE
    private var pageSince = 0L
    private var asked = mutableMapOf<Pair<Int?, HeadUnitPage>, Int>()
    private var outgoing: Channel<ByteArray>? = null
    private var session: VehicleSession? = null
    @Volatile private var legacySession = false
    /** Latest compact Type 1 samples (<=32 bytes each) retained in memory until the next connection so reports work even after disconnecting. */
    @Volatile var lastLegacySamples: Map<String, String> = emptyMap(); private set
    /** Compact old->new hex diffs for Type 1 frames that changed payload during the session (helps map door/volume/FM/AC bytes). */
    @Volatile var lastLegacyDiffs: List<String> = emptyList(); private set
    private var lastCommand: Long? = null
    private var generation = 0L
    /** False once Android reports that the car dropped its call connection (ignition off, out of range). */
    private var present = true
    val running: Boolean @Synchronized get() = job?.isActive == true
    /** Ask for the car's health now and then, for alerts; all the time, for a screen that shows it. */
    private var healthWatched = false; private var healthShown = false
    private var trialSince = 0L; private var healthAsked = 0L; private var pageNamed = 0L; private var pageDue = false; private var misses = 0
    @Synchronized fun watchHealth(on: Boolean) { healthWatched = on }
    @Synchronized fun showHealth(on: Boolean) { healthShown = on }
    /** The first question, asked by the user. Ends as ANSWERED or, after a while, as SILENT. */
    @Synchronized fun askHealth(): Boolean {
        if (mutable.value.link != VehicleLink.ACTIVE) return false
        trialSince = now(); healthAsked = 0; mutable.update { it.copy(health = HealthAsk.ASKING) }
        return true
    }
    @Synchronized fun stopAskingHealth() { if (trialSince != 0L) { trialSince = 0; pageDue = true; mutable.update { it.copy(health = HealthAsk.IDLE) } } }
    /**
     * Asks for the car's health between everything else. The question is a page name like any other, so the head unit
     * may send that page's readings instead of the open screen's; naming the open screen again right after gives them back.
     */
    private fun healthTurn(protocol: VehicleSession, queue: Channel<ByteArray>, time: Long) {
        fun name() { pageDue = false; pageNamed = time; queue.trySend(VehicleCommands.page(page)) }
        fun ask() { healthAsked = time; queue.trySend(VehicleCommands.page(HeadUnitPage.HEALTH)) }
        if (trialSince != 0L) {
            if (protocol.healthAt >= trialSince) { trialSince = 0; misses = 0; mutable.update { it.copy(health = HealthAsk.ANSWERED) }; name() }
            else if (time - trialSince > timings.healthTrial) { trialSince = 0; mutable.update { it.copy(health = HealthAsk.SILENT) }; name() }
            else ask()
            return
        }
        // A car that stopped answering is asked less and less, so the question never gets in the way.
        val patience = minOf(misses, 5) + 1
        val pause = if (healthShown) (if (misses > 3) timings.tick * patience else timings.tick) else if (healthWatched) timings.healthPause * patience else Long.MAX_VALUE
        if (pageDue && (!healthShown || time - pageNamed >= timings.healthTurn)) { name(); return }
        if (pause != Long.MAX_VALUE && time - healthAsked >= pause) { misses = if (healthAsked == 0L || protocol.healthAt >= healthAsked) 0 else misses + 1; ask(); pageDue = true }
    }

    @Synchronized fun connect(headUnit: HeadUnit, automatic: Boolean) {
        disconnect()
        if (!permitted()) { fail(EndReason.PERMISSION_REVOKED.message); return }
        val own = generation
        car = headUnit; present = true
        mutable.value = VehicleLinkState(VehicleLink.CONNECTING, message = "Connecting to your head unit…")
        job = scope.launch(Dispatchers.IO) { keepConnected(headUnit, own, automatic) }
    }
    @Synchronized fun disconnect() {
        generation++
        job?.cancel(); job = null; car = null
        socket?.let { open -> if (outgoing != null) sayGoodbye(open) else runCatching { open.close() } }; socket = null
        outgoing = null; session = null; legacySession = false; lastCommand = null
        mutable.value = VehicleLinkState()
    }
    /** Tells the head unit before closing, as the original does. A stuck write must not keep the socket open. Never write New nibbles on Legacy. */
    private fun sayGoodbye(open: HeadUnitSocket) {
        if (legacySession) { runCatching { open.close() }; return }
        val limit = scope.launch(Dispatchers.IO) { delay(GOODBYE_MILLIS); runCatching { open.close() } }
        scope.launch(Dispatchers.IO) {
            runCatching { open.output.write(VehicleCommands.goodbye()); open.output.flush() }
            runCatching { open.close() }; limit.cancel()
        }
    }
    @Synchronized fun carReturned() { present = true }
    /** The car's call connection ended: let a session that is still delivering finish, but stop retrying. */
    @Synchronized fun carLeft() {
        present = false
        if (mutable.value.link == VehicleLink.CONNECTING) disconnect()
    }
    @Synchronized fun fail(message: String) {
        mutable.value = VehicleLinkState(VehicleLink.FAILED, message = message); log.record(DiagnosticCode.VEHICLE_SESSION_FAILED)
    }

    private suspend fun keepConnected(headUnit: HeadUnit, own: Long, automatic: Boolean) {
        val policy = RetryPolicy(timings)
        var number = 1
        while (true) {
            val attempt = Attempt(automatic, number++)
            val reason = try { attempt(headUnit, own, attempt) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: SecurityException) { EndReason.PERMISSION_REVOKED }
                catch (_: Exception) { EndReason.SESSION_ENDED }
            report(attempt.summary(reason))
            val nearby = try { headUnit.isNearby() } catch (_: SecurityException) { false }
            val wait = owned(own) {
                val wait = if (reason.retry && present) policy.next(attempt.sessionMillis(now()), nearby) else null
                socket = null; session = null; outgoing = null
                if (wait == null) fail(reason.message + if (reason.retry && present) " Start the car, then connect again." else "")
                else {
                    log.record(DiagnosticCode.VEHICLE_RETRY_SCHEDULED)
                    mutable.value = VehicleLinkState(VehicleLink.CONNECTING, message = "${reason.message} Trying again in ${(wait + 999) / 1000} seconds.")
                }
                wait
            } ?: return
            delay(wait)
            owned(own) { mutable.value = VehicleLinkState(VehicleLink.CONNECTING, message = "Reconnecting to your head unit…") }
        }
    }
    /** Runs [block] only while this connection is still the current one. */
    private inline fun <T> owned(own: Long, block: () -> T): T = synchronized(this) {
        if (own != generation) throw CancellationException("superseded")
        block()
    }

    /** Type 1 (Visteon) tries secure RFCOMM first; New Age / Auto tries insecure first, then secure. */
    private suspend fun open(headUnit: HeadUnit, own: Long, attempt: Attempt): HeadUnitSocket? = coroutineScope {
        val order = if (protocolMode() == ProtocolMode.LEGACY || preferSecure()) listOf(true, false) else listOf(false, true)
        for (fallback in order) {
            if (fallback != order.first()) delay(timings.betweenSockets)
            val candidate = try { headUnit.socket(fallback) } catch (_: IOException) { null } ?: continue
            var connected = false
            val deadline = launch { delay(timings.connect); runCatching { candidate.close() } }
            try {
                owned(own) { socket = candidate }
                candidate.connect(); connected = true
                attempt.fallback = fallback
                if (fallback != order.first()) log.record(DiagnosticCode.VEHICLE_FALLBACK_SOCKET)
                return@coroutineScope candidate
            } catch (_: IOException) { /* try the next way in */ }
            finally { deadline.cancel(); if (!connected) runCatching { candidate.close() } }
        }
        null
    }

    private suspend fun attempt(headUnit: HeadUnit, own: Long, attempt: Attempt): EndReason {
        val connection = open(headUnit, own, attempt) ?: return EndReason.SOCKET_OPEN_FAILED
        val ended = AtomicReference<EndReason?>()
        fun end(reason: EndReason) { ended.compareAndSet(null, reason); runCatching { connection.close() } }
        fun dropped() = when {
            attempt.readyAt != 0L -> EndReason.SESSION_ENDED
            session?.looksLegacy == true -> EndReason.LEGACY_PROTOCOL
            attempt.bytes > 0 -> EndReason.STARTUP_INCOMPLETE
            else -> EndReason.CLOSED_SILENT
        }
        try {
            coroutineScope {
                attempt.opened = now()
                owned(own) { trialSince = 0; healthAsked = 0; pageNamed = 0; pageDue = false; misses = 0 }
                val mode = protocolMode()
                val protocol = VehicleSession(timings.silence, now)
                val legacyDecoder = LegacyBlueSenseStreamDecoder()
                var lockedLegacy = mode == ProtocolMode.LEGACY
                legacySession = lockedLegacy
                var legacySent = false
                var legacyReady = false
                var legacyVehicle = LiveVehicle()
                var legacyShapes = mapOf<String, Int>()
                var legacySamples = mapOf<String, String>()
                var legacyDiffs = listOf<String>()
                var legacyPolledAt = 0L
                var nudgeAt = 0L
                var nudgeCount = 0
                val nudgePages = listOf(HeadUnitPage.VEHICLE, HeadUnitPage.AUDIO, HeadUnitPage.TYRES)
                attempt.activeProtocol = if (lockedLegacy) "legacy" else mode.name.lowercase()
                val queue = Channel<ByteArray>(32)
                owned(own) {
                    session = protocol; outgoing = queue
                    mutable.value = VehicleLinkState(VehicleLink.WAITING, message = "Bluetooth connected · waiting for the head unit", protocol = if (lockedLegacy) "Type 1" else "Auto")
                }
                log.record(DiagnosticCode.VEHICLE_SOCKET_CONNECTED)
                val output = connection.output
                launch {
                    for (bytes in queue) {
                        try { output.write(bytes); output.flush() } catch (_: IOException) { end(dropped()); break }
                        attempt.writes++
                        // Once per session: every poll is answered, which would push everything else out of the log.
                        if (attempt.firstWrite == 0L) { attempt.firstWrite = now(); log.record(DiagnosticCode.VEHICLE_MESSAGE_SENT) }
                    }
                }
                val scheduled = Semaphore(64)
                fun schedule(writes: List<SessionWrite>) = writes.forEach { write ->
                    // A flood of polls needs one answer, not an unbounded backlog of them.
                    if (scheduled.tryAcquire()) launch { try { delay(write.delayMillis); queue.send(write.bytes) } finally { scheduled.release() } }
                }
                fun name(page: HeadUnitPage) = schedule(listOf(SessionWrite(VehicleCommands.page(page), timings.page)))
                var lastAccepted = attempt.opened
                val clock = Any()
                launch {
                    var hello = attempt.opened + timings.hello
                    while (isActive) {
                        delay(timings.tick)
                        val time = now()
                        if (!permitted()) { end(EndReason.PERMISSION_REVOKED); break }
                        if (time - synchronized(clock) { lastAccepted } > timings.silence) {
                            end(if (attempt.bytes == 0L) EndReason.NO_REPLY else dropped()); break
                        }
                        // Always said once, even if the head unit already spoke; repeated only until it answers.
                        if (lockedLegacy) {
                            if (time >= hello && !legacyReady && attempt.hellos < 5) {
                                hello = time + timings.helloAgain
                                attempt.hellos++; legacySent = true
                                schedule(listOf(SessionWrite(LegacyBlueSense.startupNotification(ok = true, messageNumber = attempt.hellos and 0xFF))))
                            } else if (legacyReady && time - legacyPolledAt >= 3_500L) {
                                // Type 1 Visteon head units answer periodic read-only status queries.
                                legacyPolledAt = time
                                val step = nudgeCount++ % 7
                                val req = when (step) {
                                    0 -> LegacyBlueSense.requestVehicleStatus()
                                    1 -> LegacyBlueSense.alertQuery(2) // Doors (L01/02/1)
                                    2 -> LegacyBlueSense.requestClimateStatus()
                                    3 -> LegacyBlueSense.requestAudioStatus()
                                    4 -> LegacyBlueSense.requestAudioVolume()
                                    5 -> LegacyBlueSense.requestAudioTitle()
                                    else -> LegacyBlueSense.alertQuery(5) // Tyres (L01/05/17)
                                }
                                schedule(listOf(SessionWrite(req)))
                            }
                        } else if (time >= hello && !protocol.welcomed && (attempt.hellos == 0 || !protocol.ready)) {
                            hello = time + timings.helloAgain
                            val idx = attempt.hellos++
                            schedule(protocol.prompt(first = idx == 0, timings.page))
                            // In Auto mode, also probe with the Type 1 Visteon startup handshake if New BlueSense stayed silent.
                            if (mode == ProtocolMode.AUTO && idx >= 1 && !legacySent) {
                                legacySent = true
                                schedule(listOf(SessionWrite(LegacyBlueSense.startupNotification(ok = true), 400)))
                            }
                        }
                        owned(own) {
                            if (!legacyReady) {
                                val v = protocol.current()
                                mutable.update { it.copy(vehicle = v) }
                                val hasAnyReading = v.range != null || v.economy != null || v.doors != null || v.climate != null || v.media != null || v.tyres != null
                                // If the head unit accepted hello/poll but sent no readings yet, send configuration and cycle pages to wake it up.
                                if (protocol.ready && !protocol.busy && !hasAnyReading && nudgeCount < 9 && time >= nudgeAt) {
                                    val target = nudgePages[nudgeCount % nudgePages.size]
                                    nudgeCount++
                                    nudgeAt = time + 3_000L
                                    schedule(listOf(SessionWrite(VehicleCommands.configuration()), SessionWrite(VehicleCommands.page(target), timings.page)))
                                }
                                if (protocol.ready && !protocol.busy) healthTurn(protocol, queue, time)
                                if (page == HeadUnitPage.AUDIO && protocol.ready && !protocol.busy && time - pageSince >= timings.follow) {
                                    val source = protocol.vehicle.media?.source
                                    protocol.missing().firstOrNull { (asked[source to it] ?: 0) < ASK_TIMES }?.let { asked.merge(source to it, 1, Int::plus); pageSince = time; queue.trySend(VehicleCommands.page(it)) }
                                }
                            }
                        }
                    }
                }
                val input = connection.input
                val buffer = ByteArray(1024)
                while (isActive) {
                    val count = try { input.read(buffer) } catch (_: IOException) { -1 }
                    if (count < 0) { end(dropped()); break }
                    if (count == 0) continue
                    val time = now()
                    val chunk = buffer.copyOf(count)
                    if (attempt.firstRead == 0L) attempt.firstRead = time
                    if (attempt.firstByte < 0) attempt.firstByte = chunk[0].toInt() and 0xFF
                    attempt.bytes += count
                    // When in LEGACY mode or AUTO before New BlueSense answers, parse Legacy ED...EE frames directly.
                    if (mode == ProtocolMode.LEGACY || (mode == ProtocolMode.AUTO && !protocol.ready)) {
                        val leg = legacyDecoder.feed(chunk)
                        val legFrames = leg.filterIsInstance<LegacyDecodeResult.Frame>()
                        if (legFrames.isNotEmpty()) {
                            lockedLegacy = true
                            legacySession = true
                            attempt.activeProtocol = "legacy"
                            attempt.accepted += legFrames.size
                            synchronized(clock) { lastAccepted = time }
                            val firstLegacy = !legacyReady
                            legacyReady = true
                            val writes = mutableListOf<SessionWrite>()
                            legFrames.forEach { rf ->
                                val f = rf.value
                                val key = "L%02x/%02x/%d".format(f.featureId, f.functionId, f.payload.size)
                                if (key in legacyShapes || legacyShapes.size < 40) legacyShapes = legacyShapes + (key to (legacyShapes[key] ?: 0) + 1)
                                // Keep latest compact payload sample (<=32 bytes) and telemetry changes (@21 only, no @02 NACK spam).
                                if (f.payload.size in 1..32) {
                                    val sKey = "%s@%02x".format(key, f.messageType)
                                    val hex = f.payload.joinToString(" ") { "%02X".format(it) }
                                    val prev = legacySamples[sKey]
                                    if (f.messageType == LegacyBlueSense.TYPE_RESPONSE && prev != null && prev != hex && legacyDiffs.size < 20) {
                                        val diff = "$sKey: $prev -> $hex"
                                        if (diff !in legacyDiffs) legacyDiffs = legacyDiffs + diff
                                    }
                                    if (sKey in legacySamples || legacySamples.size < 24) {
                                        legacySamples = legacySamples + (sKey to hex)
                                    }
                                }
                                if (f.messageType in listOf(LegacyBlueSense.TYPE_ACK, LegacyBlueSense.TYPE_NACK) && f.featureId == LegacyBlueSense.FEATURE_GENERAL && f.functionId == 0x01) {
                                    attempt.welcomed = true
                                }
                                if (LegacyBlueSenseParser.isKnown(f)) {
                                    legacyVehicle = LegacyBlueSenseParser.apply(f, legacyVehicle)
                                    // Skip ACKing the high-frequency live speed stream (L02/03/2, 150-330x/session)
                                    // so it never floods the outgoing Bluetooth command queue.
                                    if (!(f.featureId == LegacyBlueSense.FEATURE_VEHICLE && f.functionId == 0x03)) {
                                        writes += SessionWrite(LegacyBlueSense.ack(f.featureId, f.functionId))
                                    }
                                }
                            }
                            attempt.shapes = legacyShapes
                            lastLegacySamples = legacySamples
                            lastLegacyDiffs = legacyDiffs
                            if (firstLegacy || attempt.welcomed && attempt.readyAt == 0L) {
                                if (attempt.readyAt == 0L) { attempt.readyAt = time; log.record(DiagnosticCode.VEHICLE_SESSION_READY) }
                                legacyPolledAt = time
                                // Match com.visteon 0.46 startup request + alert query schedule (e70d288).
                                writes += SessionWrite(LegacyBlueSense.requestVehicleStatus(), 100)
                                writes += SessionWrite(LegacyBlueSense.requestClimateStatus(), 250)
                                writes += SessionWrite(LegacyBlueSense.requestAudioTitle(), 400)
                                writes += SessionWrite(LegacyBlueSense.requestAudioVolume(), 550)
                                writes += SessionWrite(LegacyBlueSense.requestAudioStatus(), 700)
                                writes += SessionWrite(LegacyBlueSense.alertQuery(2), 900)  // Doors
                                writes += SessionWrite(LegacyBlueSense.alertQuery(5), 1150) // Tyres
                                writes += SessionWrite(LegacyBlueSense.alertQuery(1), 1400) // Service
                                writes += SessionWrite(LegacyBlueSense.alertQuery(4), 1650) // Brake
                            }
                            owned(own) {
                                val hasLive = legacyVehicle.range != null || legacyVehicle.economy != null || legacyVehicle.climate != null || legacyVehicle.media != null || legacyVehicle.speed != null
                                mutable.update { it.copy(link = VehicleLink.ACTIVE, vehicle = legacyVehicle, protocol = "Type 1 Visteon",
                                    message = if (hasLive) "Connected · live from Type 1 XUV500" else "Connected to Type 1 XUV500 · ${legacyShapes.values.sum()} frames (${legacyShapes.size} types)",
                                    received = attempt.accepted, rejected = attempt.rejected, incomingBytes = attempt.bytes, shapes = legacyShapes, samples = legacySamples, sampleDiffs = legacyDiffs) }
                            }
                            schedule(writes)
                            continue
                        }
                        if (lockedLegacy) {
                            attempt.rejected += leg.count { it is LegacyDecodeResult.Rejected }
                            continue
                        }
                    }
                    val update = owned(own) {
                        val result = protocol.receive(chunk)
                        if (result.accepted > 0) attempt.activeProtocol = "new"
                        attempt.accepted += result.accepted; attempt.rejected += result.rejected; attempt.shapes = protocol.shapes
                        if (result.accepted > 0) synchronized(clock) { lastAccepted = time }
                        attempt.welcomed = protocol.welcomed
                        if (protocol.ready && attempt.readyAt == 0L) {
                            attempt.readyAt = time; log.record(DiagnosticCode.VEHICLE_SESSION_READY)
                            pageSince = time; asked.clear(); nudgeAt = time + 2_000L
                            schedule(listOf(SessionWrite(VehicleCommands.configuration(), 100), SessionWrite(VehicleCommands.page(page), timings.page)))
                        }
                        mutable.update { it.copy(link = if (protocol.ready) VehicleLink.ACTIVE else VehicleLink.WAITING, vehicle = protocol.vehicle,
                            protocol = if (protocol.ready) "New BlueSense" else it.protocol,
                            message = if (protocol.ready) "Connected · live from your head unit" else "Receiving data · finishing BlueSense startup",
                            received = attempt.accepted, rejected = attempt.rejected, celsius = protocol.celsius, busy = protocol.busy, incomingBytes = attempt.bytes, shapes = protocol.shapes) }
                        result
                    }
                    if (update.fatal) { end(EndReason.PROTOCOL_REJECTED); break }
                    if (update.ended) { end(EndReason.CAR_ENDED); break }
                    schedule(update.writes)
                }
                coroutineContext.cancelChildren()
            }
        } finally { runCatching { connection.close() } }
        return ended.get() ?: dropped()
    }
    @Synchronized private fun send(bytes: ByteArray, allowLegacy: Boolean = false): CommandStatus {
        val time = now()
        val status = when {
            legacySession && !allowLegacy -> CommandStatus.UNAVAILABLE // Never send New BlueSense nibble frames onto a Type 1 Visteon ED...EE socket.
            mutable.value.link != VehicleLink.ACTIVE || !permitted() -> CommandStatus.UNAVAILABLE
            session?.busy == true -> CommandStatus.BUSY
            lastCommand?.let { time - it < timings.commandGap } == true -> CommandStatus.RATE_LIMITED
            outgoing?.trySend(bytes)?.isSuccess == true -> { lastCommand = time; CommandStatus.QUEUED }
            else -> CommandStatus.UNAVAILABLE
        }
        mutable.update { it.copy(command = status) }
        return status
        // A successful socket write is not a head-unit acknowledgement; no optimistic readings.
    }
    /** Read-only status refresh for Type 1 Visteon sessions using exact com.visteon 0.46 requests & alert queries. */
    @Synchronized fun probeLegacy() {
        if (!legacySession || mutable.value.link != VehicleLink.ACTIVE) return
        val q = outgoing ?: return
        listOf(
            LegacyBlueSense.requestVehicleStatus(),
            LegacyBlueSense.requestClimateStatus(),
            LegacyBlueSense.requestAudioStatus(),
            LegacyBlueSense.requestAudioVolume(),
            LegacyBlueSense.requestAudioTitle(),
            LegacyBlueSense.alertQuery(2), // Doors
            LegacyBlueSense.alertQuery(5), // Tyres
            LegacyBlueSense.alertQuery(1), // Service
            LegacyBlueSense.alertQuery(4), // Brake
        ).forEach { q.trySend(it) }
    }
    /** Call when the open screen changes, so the head unit sends what that screen shows. */
    @Synchronized fun show(page: HeadUnitPage) {
        val same = page == this.page
        this.page = page; pageSince = now()
        if (!same) asked.clear()
        // Never send New BlueSense page nibbles on a Type 1 Visteon ED...EE socket.
        if (legacySession) return
        val needsNudge = when (page) {
            HeadUnitPage.AUDIO -> mutable.value.vehicle.media?.let { it.source == null || it.volume == null } ?: true
            HeadUnitPage.VEHICLE -> mutable.value.vehicle.let { it.range == null || it.climate == null }
            HeadUnitPage.TYRES -> mutable.value.vehicle.tyres == null
            else -> false
        }
        if (mutable.value.link == VehicleLink.ACTIVE && (!same || needsNudge)) outgoing?.trySend(VehicleCommands.page(page))
    }
    private fun sendIf(possible: Boolean, bytes: () -> ByteArray) = if (possible) send(bytes()) else CommandStatus.UNAVAILABLE
    private val active get() = mutable.value.link == VehicleLink.ACTIVE
    private val media get() = mutable.value.vehicle.media
    private fun radioAvailable() = active && (media?.source == 4 || media?.station != null || media?.radioBand != null)
    private fun climateAvailable() = active && mutable.value.vehicle.climate?.hasStatus == true
    // Type 1 Visteon supports verified media/source/volume writes (e70d288); climate remains status-only.
    override fun media(action: MediaAction): CommandStatus = if (legacySession) {
        LegacyBlueSense.media(action)?.let { send(it, allowLegacy = true) } ?: CommandStatus.UNAVAILABLE
    } else sendIf(active) { VehicleCommands.media(action) }
    override fun refreshStations() = sendIf(!legacySession && radioAvailable()) { VehicleCommands.refreshStations(am = media?.radioBand in 4..7) }
    override fun units(metric: Boolean) = send(VehicleCommands.units(metric))
    override fun resetEcoSense() = send(VehicleCommands.resetEcoSense())
    override fun volume(value: Int): CommandStatus = if (legacySession) {
        if (value in 0..LegacyBlueSense.MAX_VOLUME) send(LegacyBlueSense.volume(value), allowLegacy = true) else CommandStatus.UNAVAILABLE
    } else send(VehicleCommands.volume(value))
    override fun radioMute(muted: Boolean): CommandStatus = if (legacySession) {
        LegacyBlueSense.media(MediaAction.PLAY)?.let { send(it, allowLegacy = true) } ?: CommandStatus.UNAVAILABLE
    } else send(VehicleCommands.radioMute(muted))
    override fun radioPreset(position: Int) = sendIf(radioAvailable()) { VehicleCommands.radioPreset(position) }
    override fun nextRadioBand() = sendIf(radioAvailable()) { VehicleCommands.nextRadioBand() }
    override fun storeRadioPreset(position: Int): CommandStatus {
        val station = media?.station?.trim()
        if (!radioAvailable() || station == null || !station.matches(Regex("[0-9]{2,4}(\\.[0-9]{1,2})?"))) return CommandStatus.UNAVAILABLE
        val parts = station.split('.')
        return send(VehicleCommands.storeRadioPreset(position, parts[0].toInt(), parts.getOrNull(1)?.toInt() ?: 0))
    }
    override fun climate(switch: ClimateSwitch, enabled: Boolean) = sendIf(climateAvailable()) { VehicleCommands.climate(switch, enabled) }
    override fun fan(level: Int) = sendIf(climateAvailable()) { VehicleCommands.fan(level) }
    // Default to Celsius when the head unit hasn't sent a 2-byte units packet; only block if it explicitly reported US/Fahrenheit.
    override fun temperature(value: Double) = sendIf(climateAvailable() && session?.celsius != false) { VehicleCommands.temperature(value) }
    override fun vent(mode: Int) = sendIf(climateAvailable()) { VehicleCommands.vent(mode) }
    private companion object { const val GOODBYE_MILLIS = 300L; const val ASK_TIMES = 3 }
}
