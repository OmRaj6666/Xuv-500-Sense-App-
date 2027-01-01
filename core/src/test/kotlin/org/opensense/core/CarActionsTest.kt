package org.opensense.core

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.*
import org.opensense.core.control.*
import org.opensense.core.protocol.*
import org.opensense.core.session.CommandStatus
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class CarActionsTest {
    private val demo = DemoCar().apply { start() }
    private fun TestScope.actions(controls: CarControls = demo) = CarActions(backgroundScope, { demo.state.value.vehicle }, demo.state.map { it.vehicle }, { controls })
    private class Fussy(private val inner: CarControls, private val answers: ArrayDeque<CommandStatus>) : CarControls by inner {
        var sent = mutableListOf<Double>()
        override fun temperature(value: Double): CommandStatus { val next = answers.removeFirstOrNull() ?: CommandStatus.QUEUED; if (next == CommandStatus.QUEUED) { sent += value; inner.temperature(value) }; return next }
    }
    @Test fun quickTapsBecomeOneCommandWithTheLastValue() = runTest {
        val car = Fussy(demo, ArrayDeque()); val actions = actions(car)
        repeat(3) { actions.warmer(.5) }
        assertEquals(23.5, actions.requests.value.waiting[Control.TEMPERATURE])
        assertEquals(22.0, demo.state.value.vehicle.climate?.target, "nothing changes before the car says so")
        advanceTimeBy(1_000)
        assertEquals(listOf(23.5), car.sent)
        assertEquals(Requests(), actions.requests.value)
    }
    @Test fun busyCarGetsASecondChance() = runTest {
        val car = Fussy(demo, ArrayDeque(listOf(CommandStatus.BUSY, CommandStatus.RATE_LIMITED))); val actions = actions(car)
        actions.temperature(25.0); advanceTimeBy(2_000)
        assertEquals(listOf(25.0), car.sent); assertNull(actions.requests.value.problem)
    }
    @Test fun silenceIsReportedAsNotConfirmed() = runTest {
        val deaf = object : CarControls by demo { override fun fan(level: Int) = CommandStatus.QUEUED }
        val actions = actions(deaf); actions.fan(6); advanceTimeBy(5_000)
        assertTrue(actions.requests.value.problem!!.contains("confirmed")); assertTrue(actions.requests.value.waiting.isEmpty())
        assertEquals(3, demo.state.value.vehicle.climate?.fanLevel)
    }
    @Test fun impossibleRequestsSaySo() = runTest {
        demo.stop(); val actions = actions(); actions.switch(ClimateSwitch.AC, true); advanceTimeBy(100)
        assertNotNull(actions.requests.value.problem); assertTrue(actions.requests.value.waiting.isEmpty())
    }
    @Test fun temperatureStaysInsideWhatTheCarAccepts() = runTest {
        val actions = actions(); actions.temperature(40.0); advanceTimeBy(1_000); assertEquals(32.0, demo.state.value.vehicle.climate?.target)
        actions.warmer(.5); advanceTimeBy(1_000); assertEquals(32.0, demo.state.value.vehicle.climate?.target)
    }
    @Test fun demoCarAnswersEveryControl() = runTest {
        val actions = actions()
        actions.play(false); actions.volume(7); actions.vent(5); actions.switch(ClimateSwitch.REAR, true); advanceTimeBy(1_000)
        with(demo.state.value.vehicle) { assertEquals(false, media?.playing); assertEquals(7, media?.volume); assertEquals(5, climate?.mode); assertEquals(true, climate?.rear) }
        actions.source(MediaAction.USB, 1); advanceTimeBy(500); assertEquals(1, demo.state.value.vehicle.media?.source); assertEquals(true, demo.state.value.vehicle.media?.playing)
        assertNull(actions.requests.value.problem)
    }
}
