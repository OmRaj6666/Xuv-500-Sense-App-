package org.opensense.core

import org.opensense.core.garage.*
import org.opensense.core.sos.*
import kotlin.test.*

class SosTest {
    private val clock: (Long) -> String = { "18:42" }
    private val here = SosPlace(12.34567, 76.54321, 11.6f, 0)
    @Test fun messageCarriesPlaceTimeAndPlate() {
        val text = SosMessages.first(SosSetup(message = "I need help. I’m here:"), here, "PLATE 1", clock)
        assertEquals("I need help. I'm here:\nhttps://maps.google.com/?q=12.34567,76.54321\nWithin 11 m, 18:42\nCar: PLATE 1", text)
        assertTrue(text.length <= 160 && text.all { it.code < 128 }, "fits one text message")
        assertFalse(SosMessages.first(SosSetup(includePlate = false), here, "PLATE 1", clock).contains("PLATE"))
    }
    @Test fun helpIsAskedForEvenWithoutAPlace() {
        val text = SosMessages.first(SosSetup(), null, "", clock)
        assertTrue(text.startsWith("I need help") && !text.contains("maps.google"))
    }
    private fun north(metres: Double) = here.copy(latitude = here.latitude + metres / 111_195)
    @Test fun furtherMessagesNeedRealMovementAndTime() {
        assertTrue(SosUpdates.due(null, 0, 0, here, 1_000), "the first place found is always sent")
        assertFalse(SosUpdates.due(here, 0, 0, north(500.0), 60_000)); assertFalse(SosUpdates.due(here, 0, 0, north(150.0), 200_000))
        assertTrue(SosUpdates.due(here, 0, 0, north(260.0), 200_000)); assertFalse(SosUpdates.due(here, 0, 0, north(5_000.0), 31 * 60_000L))
    }
    @Test fun phoneNumbers() {
        listOf("+91 98765 43210", "112", "(080) 123-4567").forEach { assertTrue(SosContact.validPhone(it), it) }
        listOf("", "abc", "12", "1234567890123456789012345678", "123;456").forEach { assertFalse(SosContact.validPhone(it), it) }
    }
    @Test fun remindersByDistance() {
        val r = Reminder(1, "Service", 0, dueKm = 90_000.0)
        assertFalse(r.dueByDistance(null)); assertFalse(r.dueByDistance(89_000.0)); assertTrue(r.dueByDistance(89_600.0)); assertFalse(r.copy(done = true).dueByDistance(95_000.0))
        assertFailsWith<IllegalArgumentException> { Reminder(1, "Nothing", 0) }
    }
}
