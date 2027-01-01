package org.opensense.app.ui

import org.opensense.core.garage.*
import java.text.DecimalFormat
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Wording of dates, distances and money, in one place. */
internal val zone: ZoneId get() = ZoneId.systemDefault()
internal fun Long.day(): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()
internal fun Long.clock(): String = Instant.ofEpochMilli(this).atZone(zone).format(DateTimeFormatter.ofPattern("H:mm"))
internal fun LocalDate.words(): String = format(DateTimeFormatter.ofPattern(if (year == LocalDate.now(zone).year) "d MMMM" else "d MMMM yyyy", Locale.getDefault()))
internal fun java.time.YearMonth.words(): String = month.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault())
internal fun LocalDate.letter(): String = dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault())
internal fun LocalDate.brief(): String = format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
/** Today, Yesterday, the weekday, or the date. */
internal fun Long.dayName(): String { val d = day(); val ago = ChronoUnit.DAYS.between(d, LocalDate.now(zone)); return when (ago) { 0L -> "Today"; 1L -> "Yesterday"; in 2..6 -> d.format(DateTimeFormatter.ofPattern("EEEE")); else -> d.words() } }
internal fun Long.ago(now: Long = System.currentTimeMillis()): String { val min = (now - this) / 60_000; return when { min < 1 -> "just now"; min < 60 -> "$min min ago"; min < 48 * 60 -> "${min / 60} h ago"; else -> "${min / 1440} days ago" } }
internal fun minutes(millis: Long): String { val min = millis / 60_000; return if (min < 60) "$min min" else "%d h %02d".format(min / 60, min % 60) }
internal fun Double.one(): String = "%.1f".format(this)
internal fun Double.whole(): String = "%,.0f".format(this)
internal fun km(metres: Double): String = (metres / 1000).let { if (it < 10) it.one() else it.whole() }
internal fun rupees(minor: Long): String = "₹" + DecimalFormat(if (minor % 100 == 0L) "#,##0" else "#,##0.00").format(minor / 100.0)
internal fun count(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"
internal fun numeral(n: Int) = listOf("No", "One", "Two", "Three", "Four", "Five").getOrElse(n) { "$n" }
internal fun names(list: List<String>) = when (list.size) { 0 -> ""; 1 -> list[0]; else -> list.dropLast(1).joinToString() + " and " + list.last() }

/** How long until a reminder: a number, its unit, and whether it deserves attention. */
internal class Until(val number: String, val unit: String, val soon: Boolean, val days: Long)
internal fun Reminder.until(odometer: Double?): Until {
    val days = if (hasDate) ChronoUnit.DAYS.between(LocalDate.now(zone), dueAt.day()) else Long.MAX_VALUE
    val left = dueKm?.let { km -> odometer?.let { km - it } }
    val near = days <= maxOf(14, leadMillis / 86_400_000) || left != null && left <= Reminder.KM_NOTICE
    return when {
        hasDate && days < 0 -> Until("${-days}", if (days == -1L) "day late" else "days late", true, days)
        hasDate && days == 0L -> Until("Now", "today", true, 0)
        left != null && left <= 0 -> Until("Now", "by distance", true, 0)
        !hasDate -> Until(left?.whole() ?: dueKm!!.whole(), if (left != null) "km to go" else "km", near, if (near) 7 else Long.MAX_VALUE)
        days < 21 -> Until("$days", if (days == 1L) "day" else "days", near, days)
        days < 120 -> Until("${days / 7}", "weeks", near, days)
        days < 730 -> Until("${days / 30}", "months", near, days)
        else -> Until("${days / 365}", "years", false, days)
    }
}
internal fun Reminder.due(odometer: Double?) = listOfNotNull(if (hasDate) dueAt.day().words() else null, dueKm?.let { "at ${it.whole()} km" }).joinToString(", or ") + "." +
    (if (hasDate && dueKm != null && odometer != null && dueKm!! > odometer) " ${(dueKm!! - odometer).whole()} km to go." else "")
/** Kilometres per litre over every full tank, weighted by distance. */
internal fun List<FuelInterval>.average(): Double? = if (isEmpty()) null else sumOf { it.distance } / sumOf { it.litres }
