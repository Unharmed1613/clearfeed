package eu.clearfeed.app.ui

import android.content.Context
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date

private val Context.locale get() = resources.configuration.locales[0]
private fun day(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

/** In the phone's 12 or 24 hour format. */
fun Context.time(at: Long): String = DateFormat.getTimeFormat(this).format(Date(at))

fun Context.date(date: LocalDate): String {
    val parts = if (date.year == LocalDate.now().year) "EEEEdMMMM" else "EEEEdMMMMyyyy"
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, parts), locale).format(date)
}

fun Context.monthYear(at: Instant): String =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "LLLLyyyy"), locale).format(at.atZone(ZoneId.systemDefault()))

/** The time, with the date unless it is today. */
fun Context.moment(at: Long): String = if (day(at) == LocalDate.now()) time(at) else date(day(at)) + ", " + time(at)

/** The time, with day and month in figures unless it is today. */
fun Context.shortMoment(at: Long): String =
    if (day(at) == LocalDate.now()) time(at) else DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dM"), locale).format(day(at)) + ", " + time(at)
