package org.opensense.core.sos

import org.opensense.core.garage.TripAccumulator
import java.util.Locale

data class SosContact(val name: String, val phone: String) {
    init { require(name.isNotBlank() && validPhone(phone)) }
    companion object {
        fun validPhone(text: String) = text.matches(Regex("[+0-9 ()\\-]{3,25}")) && text.count(Char::isDigit) >= 3
    }
}
/** @param autoResend further messages while moving. */
data class SosSetup(val contacts: List<SosContact> = emptyList(), val message: String = DEFAULT_MESSAGE, val includePlate: Boolean = true, val autoResend: Boolean = true) {
    init { require(contacts.size <= MAX_CONTACTS && message.length <= 160) }
    companion object { const val MAX_CONTACTS = 5; const val DEFAULT_MESSAGE = "I need help. I'm here:" }
}
data class SosPlace(val latitude: Double, val longitude: Double, val accuracy: Float, val time: Long)

enum class Delivery { WAITING, SENDING, SENT, DELIVERED, FAILED }
data class ContactStatus(val contact: SosContact, val delivery: Delivery = Delivery.WAITING, val tries: Int = 0, val changedAt: Long = 0)
enum class SosPhase { IDLE, COUNTDOWN, RUNNING, SAFE }
data class SosState(val phase: SosPhase = SosPhase.IDLE, val practice: Boolean = false, val secondsLeft: Int = 0, val contacts: List<ContactStatus> = emptyList(),
    val place: SosPlace? = null, val searching: Boolean = true, val startedAt: Long = 0, val updates: Int = 0) {
    val reached: Int get() = contacts.count { it.delivery == Delivery.SENT || it.delivery == Delivery.DELIVERED }
    val active: Boolean get() = phase == SosPhase.COUNTDOWN || phase == SosPhase.RUNNING
}

object SosMessages {
    /** Plain letters only: one curly quote would more than halve what fits in a text message. */
    private fun plain(text: String) = text.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u201C', '"').replace('\u201D', '"').replace('\u2014', '-').trim()
    private fun link(p: SosPlace) = "https://maps.google.com/?q=%.5f,%.5f".format(Locale.ROOT, p.latitude, p.longitude)
    private fun near(p: SosPlace, clock: (Long) -> String) = "Within ${p.accuracy.toInt().coerceAtLeast(1)} m, ${clock(p.time)}"
    fun first(setup: SosSetup, place: SosPlace?, plate: String, clock: (Long) -> String) = listOfNotNull(plain(setup.message).ifEmpty { SosSetup.DEFAULT_MESSAGE },
        place?.let(::link) ?: "My phone can't find its location yet. I'll send it when it can.",
        place?.let { near(it, clock) }, plate.takeIf { setup.includePlate && it.isNotBlank() }?.let { "Car: ${plain(it)}" }).joinToString("\n")
    fun moved(place: SosPlace, clock: (Long) -> String) = "I'm now here:\n${link(place)}\n${near(place, clock)}"
    fun safe() = "I'm safe now. No more help needed. Thank you."
}

/** When to send another location. SMS costs money, so only after real movement, not too often, and not for ever. */
object SosUpdates {
    const val METRES = 200.0; const val MIN_GAP = 120_000L; const val LASTS = 30 * 60_000L
    fun due(last: SosPlace?, lastSentAt: Long, startedAt: Long, place: SosPlace, now: Long): Boolean {
        if (now - startedAt > LASTS) return false
        // The first message went out without a place: send it as soon as there is one.
        if (last == null) return true
        if (now - lastSentAt < MIN_GAP) return false
        return TripAccumulator.metres(last.latitude, last.longitude, place.latitude, place.longitude) - place.accuracy >= METRES
    }
    const val MAX_TRIES = 8; const val RETRY_GAP = 20_000L
}
