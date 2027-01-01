package org.opensense.core

import org.opensense.core.alerts.*
import org.opensense.core.garage.WarningPreferences
import org.opensense.core.model.*
import kotlin.test.*

class AlertsTest {
    private val limits = WarningPreferences()
    private fun tyres(vararg p: String?) = Wheel.entries.map { it.label }.let { labels -> listOf("Front left", "Front right", "Rear left", "Rear right", "Spare").mapIndexed { i, l -> check(l in labels); TyreReading(l, p.getOrNull(i), "30") } }
    @Test fun nothingReceivedMeansNothingClaimed() = assertTrue(CarAlerts.of(LiveVehicle(), limits).isEmpty())
    @Test fun lowTyreIsFoundInAnyUnit() {
        for (set in listOf(tyres("33", "33", "33", "26"), tyres("2.3", "2.3", "2.3", "1.8"), tyres("228", "228", "228", "179"))) {
            val alert = CarAlerts.of(LiveVehicle(tyres = set), limits).single()
            assertEquals(Wheel.REAR_RIGHT, alert.wheel); assertTrue(alert.urgent); assertTrue(alert.detail.startsWith("26 psi, 7 below"), alert.detail)
        }
    }
    @Test fun theCarsOwnWarningIsEnough() {
        val alert = CarAlerts.of(LiveVehicle(tyreAlerts = TyreAlerts(hot = Wheel.FRONT_LEFT.bit)), limits).single()
        assertEquals("Front left tyre is hot", alert.title)
    }
    @Test fun muchLowerThanTheOthersCountsEvenAboveTheLimit() = assertEquals(1, CarAlerts.of(LiveVehicle(tyres = tyres("38", "38", "32", "38")), limits).size)
    @Test fun doorsRangeAndServiceFollowTheirSwitches() {
        val v = LiveVehicle(doors = Opening.FRONT_RIGHT.bit or Opening.TAILGATE.bit, range = 40, service = 1, speed = 30)
        val all = CarAlerts.of(v, limits)
        assertEquals(listOf("door-TAILGATE", "door-FRONT_RIGHT", "range", "service"), all.map { it.key }); assertTrue(all.first().urgent)
        assertTrue(CarAlerts.of(v, limits.copy(doors = false, range = false, service = false)).isEmpty())
    }
    @Test fun speedOnlyWarnsWhenSwitchedOnAndPastTheLimit() {
        fun keys(speed: Int, on: Boolean) = CarAlerts.of(LiveVehicle(speed = speed), limits.copy(speed = on, speedLimitKmh = 80)).map { it.key }
        assertEquals(emptyList(), keys(120, false)); assertEquals(emptyList(), keys(80, true)); assertEquals(listOf("speed"), keys(81, true))
        val tracker = AlertTracker(); val fast = CarAlerts.of(LiveVehicle(speed = 90), limits.copy(speed = true))
        assertTrue(tracker.update(fast, 0).raise.isEmpty(), "overtaking for a moment is fine"); assertEquals(1, tracker.update(fast, 4_000).raise.size)
    }
    @Test fun oneNotificationPerProblemUntilItHasReallyGone() {
        val tracker = AlertTracker(); val low = CarAlert("range", AlertKind.RANGE, "50 km left", "")
        assertEquals(1, tracker.update(listOf(low), 0).raise.size)
        assertEquals(0, tracker.update(listOf(low), 1_000).raise.size)
        assertEquals(1, tracker.update(listOf(low.copy(title = "49 km left")), 2_000).update.size)
        assertEquals(listOf("range"), tracker.update(emptyList(), 3_000).clear)
        assertEquals(0, tracker.update(listOf(low), 10_000).raise.size, "hovering around the limit stays quiet")
        tracker.update(emptyList(), 11_000); tracker.update(emptyList(), 80_000)
        assertEquals(1, tracker.update(listOf(low), 81_000).raise.size)
    }
    @Test fun aDoorOpenedToGetInIsNotAnAlert() {
        val tracker = AlertTracker(); val door = CarAlert("door-A", AlertKind.DOOR, "Door", "")
        assertTrue(tracker.update(listOf(door), 0).raise.isEmpty()); assertTrue(tracker.update(emptyList(), 5_000).clear.isEmpty())
        tracker.update(listOf(door), 20_000); assertEquals(1, tracker.update(listOf(door), 30_000).raise.size)
    }
    @Test fun units() {
        assertEquals("26", PressureUnit.PSI.show(TyreReading("", "1.8", null).psi!!)); assertEquals("2.3", PressureUnit.BAR.show(33.0)); assertEquals("228", PressureUnit.KPA.show(33.0))
        assertNull(TyreReading("", "0.0", null).psi); assertNull(TyreReading("", null, null).psi)
    }
    @Test fun fanAndPlaybackMeanings() {
        assertEquals(listOf(0, 0, 1, 7), listOf(0, 1, 2, 8).map { LiveClimate(fan = it).fanLevel }); assertNull(LiveClimate().fanLevel)
        assertEquals(listOf(true, false, true, false, null), listOf(0, 1, 5, 6, 3).map { LiveMedia(playback = it).playing })
    }
}
