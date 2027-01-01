package org.opensense.core

import org.opensense.core.alerts.*
import org.opensense.core.control.DemoCar
import org.opensense.core.garage.*
import org.opensense.core.model.*
import org.opensense.core.protocol.*
import kotlin.test.*

class HealthTest {
    /** Idling, warm, nothing wrong. Written as the car would send it, by byte number in the whole answer. */
    private val fine = mapOf(4 to 0, 6 to 128, 10 to 3, 11 to 52, 19 to 1, 21 to 0, 52 to 0, 54 to 0, 56 to 0, 58 to 0, 71 to 0, 75 to 1, 79 to 72, 81 to 0, 105 to 141, 109 to 0, 95 to 0, 111 to 0, 113 to 0, 135 to 0, 144 to 62, 153 to 0, 155 to 1, 156 to 72, 157 to 242)
    private fun payload(vararg change: Pair<Int, Int>) = IntArray(LiveHealth.SIZE).also { p -> (fine + change).forEach { (at, v) -> p[at - 3] = v } }
    private fun wire(p: IntArray): ByteArray { val logical = listOf(60, (60 + p.size + p.sum()) % 256, p.size) + p.toList(); return logical.flatMap { listOf((80 + it / 16).toByte(), (80 + it % 16).toByte()) }.toByteArray() }
    private fun live(vararg change: Pair<Int, Int>, settled: Boolean = true) = LiveHealth(LiveHealth.read(payload(*change).toList()), settled)
    private val seen = HealthSeen() + live() + live(10 to 9, 11 to 0) + live()
    private val chosen = HealthGuess.ASKED.associateWith { HealthGuess.options(it, seen).first() }
    private val normal = HealthNormal.of(seen, chosen, belt = 1)
    private fun alerts(vararg change: Pair<Int, Int>, on: WarningPreferences = WarningPreferences(), speed: Int = 40, settled: Boolean = true, known: HealthNormal? = normal) =
        CarAlerts.of(LiveVehicle(speed = speed, health = live(*change, settled = settled)), on, normal = known).map { it.key }

    @Test fun theQuestionIsTheOneTheOriginalAsks() = assertEquals("000304000001030c", VehicleCommands.page(HeadUnitPage.HEALTH).joinToString("") { "%02x".format(it.toInt() and 15) })
    @Test fun anAnswerIsReadFromTheStream() { var time = 1_000L; val session = VehicleSession { time }
        session.receive(wire(payload())); val first = session.vehicle.health!!; assertFalse(first.settled, "lamps are still being tested"); assertEquals(820, first[HealthItem.RPM]); assertEquals(84_210, first[HealthItem.ODOMETER], "three bytes")
        time += 9_000; session.receive(wire(payload())); assertTrue(session.vehicle.health!!.settled)
        time += 1_000; session.receive(wire(payload(10 to 0, 11 to 0))); assertFalse(session.vehicle.health!!.let { it.settled || it.running }, "switched off")
        time += 1_000; session.receive(wire(payload())); assertFalse(session.vehicle.health!!.settled, "started again") }
    @Test fun anOldAnswerIsForgottenWhileTheRestStays() { var time = 0L; val session = VehicleSession { time }; val range = intArrayOf(10, 0, 7, 0, 14, 46, 5, 0, 1, 156).also { it[1] = (10 + 7 + 14 + 46 + 5 + 1 + 156) % 256 }.flatMap { listOf((80 + it / 16).toByte(), (80 + it % 16).toByte()) }.toByteArray()
        session.receive(wire(payload())); time = 30_000; session.receive(range); time = 41_000; val now = session.current(); assertNull(now.health); assertEquals(412, now.range) }
    @Test fun theVehicleNumberIsNeverRead() { val p = payload().also { a -> for (i in 25..45) a[i - 3] = 65 + i % 20 }; assertEquals(LiveHealth.read(payload().toList()), LiveHealth.read(p.toList())); assertTrue(HealthItem.entries.none { it.at + it.bytes > 25 && it.at <= 45 }) }
    @Test fun itIsFoundAgainAfterDamage() { val d = NewBlueSenseStreamDecoder(); val got = d.feed(byteArrayOf(0x51, 0x52, 0x20) + wire(payload())); assertTrue(got.any { it is NewDecodeResult.Frame && it.value.messageId == 60 }) }

    @Test fun numbersGetTheirMeaningFromTheEngineAndTheDash() { val v = HealthView(live(), normal)
        assertEquals(820, v.rpm); assertEquals(88, v.temperature); assertEquals(14.1, v.volts!!, .001); assertEquals(.62, v.fuel!!, .001); assertEquals(84_210, v.odometer); assertEquals(0, v.gear); assertEquals(false, v.beltOpen) }
    @Test fun otherScalesAreFoundToo() {
        fun first(item: HealthItem, vararg c: Pair<Int, Int>) = (HealthSeen() + live(*c)).let { s -> HealthGuess.options(item, s).firstOrNull()?.of(s.last!![item]!!) }
        assertEquals(820.0, first(HealthItem.RPM, 10 to 12, 11 to 208)!!, .1); assertEquals(88.0, first(HealthItem.TEMPERATURE, 6 to 88)); assertEquals(90.0, first(HealthItem.TEMPERATURE, 6 to 184)); assertNull(first(HealthItem.TEMPERATURE, 6 to 60), "a cold engine cannot tell")
        assertEquals(.62, first(HealthItem.FUEL, 143 to 2, 144 to 108)!!, .001); assertEquals(14.0, HealthGuess.volts(14)!!.of(14)); assertNull(HealthGuess.volts(110)) }
    @Test fun aWrongFuelReadingHasAnotherMeaningToOffer() = assertEquals(listOf("Over half", "Nearly full"), HealthGuess.options(HealthItem.FUEL, seen).take(2).map { HealthGuess.fuel(it.of(62)) })
    @Test fun nothingIsComparedBeforeTheEngineRuns() = assertNull((HealthSeen() + live(settled = false)).last)

    @Test fun allWellMeansNoAlerts() = assertEquals(emptyList(), alerts())
    @Test fun aLampThatDiffersFromNormalIsFound() {
        mapOf(21 to "engine", 19 to "oil", 71 to "fluid", 52 to "charge", 81 to "pads", 56 to "abs", 54 to "grip", 113 to "airbag", 153 to "water", 135 to "filter", 111 to "outside", 109 to "key", 95 to "key", 23 to "system").forEach { (at, key) -> assertEquals(listOf("health-$key"), alerts(at to 2), key) }
        assertEquals(listOf("health-hot"), alerts(6 to 152)); assertEquals(listOf("health-weak"), alerts(105 to 119)); assertEquals(emptyList(), alerts(6 to 145)) }
    @Test fun theOnesToStopForComeBeforeEverythingElse() { val all = CarAlerts.of(LiveVehicle(speed = 40, doors = 4, health = live(6 to 152, 21 to 1)), WarningPreferences(), normal = normal); assertEquals(listOf("health-hot", "door-FRONT_LEFT", "health-engine"), all.map { it.key }); assertTrue(all[0].stop && all[0].urgent && !all[2].urgent) }
    @Test fun nothingUnconfirmedRaisesAnything() {
        assertEquals(emptyList(), alerts(6 to 152, 19 to 0, 21 to 1, known = null)); assertEquals(emptyList(), alerts(6 to 152, known = normal.copy(scales = emptyMap())))
        assertEquals(emptyList(), alerts(21 to 1, settled = false), "the lamp test at the start"); assertEquals(emptyList(), alerts(10 to 0, 11 to 0, 19 to 0, 52 to 1), "engine off")
        assertEquals(emptyList(), alerts(21 to 3, 56 to 255, 71 to 7), "no signal is not a fault") }
    @Test fun aMeasurementIsNotMistakenForALamp() {
        val still = HealthNormal.of(HealthSeen() + live(), chosen); assertEquals(HealthState.UNKNOWN, HealthView(live(19 to 3), still).state(HealthItem.OIL)); assertEquals(emptyList(), alerts(19 to 4, known = still), "never saw the engine speed change")
        val moving = HealthNormal.of(HealthSeen() + live() + live(10 to 9, 19 to 4), chosen); assertEquals(emptyList(), alerts(19 to 2, known = moving))
        val wear = HealthNormal.of(HealthSeen() + live(81 to 80), chosen); assertEquals(emptyList(), alerts(81 to 79, known = wear)) }
    @Test fun switchesAreRespectedButNotForStopping() { val off = WarningPreferences(health = HealthSwitches(false, false, false, false, false, false, false, false, false)); assertEquals(emptyList(), alerts(21 to 1, 81 to 1, 113 to 1, 153 to 1, 135 to 1, 111 to 1, 105 to 119, 75 to 0, on = off)); assertEquals(listOf("health-hot", "health-oil", "health-fluid", "health-charge"), alerts(6 to 152, 19 to 0, 71 to 1, 52 to 1, on = off)) }
    @Test fun theBeltOnlyCountsWhileMovingAndOnceKnown() { val on = WarningPreferences(health = HealthSwitches(belt = true)); assertEquals(listOf("health-belt"), alerts(75 to 0, on = on)); assertEquals(emptyList(), alerts(75 to 0, on = on, speed = 0)); assertEquals(emptyList(), alerts(75 to 0, on = on, known = normal.copy(belt = null))) }
    @Test fun gearsAreOnlyBelievedWhenTheyMakeSense() {
        fun shift(gear: Int, wanted: Int, top: Int, n: HealthNormal = normal) = HealthView(live(4 to gear, 50 to wanted).copy(topSuggested = top), n).shiftTo
        assertEquals(5, shift(4, 5, 5)); assertNull(shift(4, 1, 5)); assertNull(shift(2, 1, 1), "might mean up"); assertNull(shift(4, 4, 5)); assertNull(HealthView(live(4 to 4), normal.copy(codes = normal.codes + (HealthItem.GEAR to 15))).gear) }
    @Test fun stoppingNeedsAFewSecondsAndTheRestTen() { val t = AlertTracker(); val hot = CarAlerts.of(LiveVehicle(health = live(6 to 152, 21 to 1)), WarningPreferences(), normal = normal)
        assertEquals(emptyList(), t.update(hot, 0).raise); assertEquals(listOf("health-hot"), t.update(hot, 4_000).raise.map { it.key }); assertEquals(listOf("health-engine"), t.update(hot, 10_000).raise.map { it.key }) }
    @Test fun theDemoIsFine() { val demo = DemoCar().apply { start() }; val v = demo.state.value.vehicle; val view = HealthView(v.health!!, DemoCar.NORMAL); assertEquals(88, view.temperature); assertTrue(CarAlerts.of(v, WarningPreferences(), normal = DemoCar.NORMAL).none { it.kind == AlertKind.HEALTH })
        HealthItem.entries.filter { it.kind == HealthKind.FAULT }.forEach { assertEquals(HealthState.GOOD, view.state(it), it.name) } }
}
