package eu.clearfeed.app.core.feed

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** Reads the dates of RSS (RFC 822) and Atom (RFC 3339), tolerating the usual deviations. */
object FeedDates {
    private val rfc822 = Regex("""(\d{1,2})\s+([A-Za-z]{3})[a-z]*\.?\s+(\d{4}|\d{2})\s+(\d{1,2}):(\d{2})(?::(\d{2}))?\s*([+-]\d{2}:?\d{2}|[A-Za-z]+)?""")
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val zones = mapOf("EST" to -5, "EDT" to -4, "CST" to -6, "CDT" to -5, "MST" to -7, "MDT" to -6, "PST" to -8, "PDT" to -7, "CET" to 1, "CEST" to 2, "MEZ" to 1, "MESZ" to 2)

    /** Beyond these years there is no real article, and the time may not even fit into milliseconds. */
    private val plausible = Instant.EPOCH..Instant.parse("9999-12-31T23:59:59.999Z")

    fun parse(text: String): Instant? = text.trim().let { parseRfc822(it) ?: parseIso(it) }?.takeIf { it in plausible }

    private fun parseRfc822(text: String): Instant? {
        val (day, month, year, hour, minute, second, zone) = rfc822.find(text)?.destructured ?: return null
        val monthNumber = months.indexOf(month.lowercase()) + 1
        val fullYear = year.toInt().let { if (year.length == 2) (if (it < 70) 2000 else 1900) + it else it }
        return attempt {
            LocalDateTime.of(fullYear, monthNumber, day.toInt(), hour.toInt(), minute.toInt(), second.ifEmpty { "0" }.toInt().coerceAtMost(59))
                .toInstant(offset(zone))
        }
    }

    private fun offset(zone: String): ZoneOffset {
        if (zone.isEmpty() || zone[0].isLetter()) return ZoneOffset.ofHours(zones[zone.uppercase()] ?: 0)
        val digits = zone.filter { it.isDigit() }
        val minutes = digits.take(2).toInt() * 60 + digits.drop(2).toInt()
        return ZoneOffset.ofTotalSeconds(minutes * if (zone[0] == '-') -60 else 60)
    }

    private fun parseIso(text: String): Instant? {
        val iso = text.replaceFirst(' ', 'T').replace(Regex("([+-]\\d{2})(\\d{2})$"), "$1:$2")
        return attempt { OffsetDateTime.parse(iso).toInstant() }
            ?: attempt { LocalDateTime.parse(iso).toInstant(ZoneOffset.UTC) }
            ?: attempt { LocalDate.parse(iso).atStartOfDay().toInstant(ZoneOffset.UTC) }
    }

    private inline fun attempt(read: () -> Instant): Instant? = try { read() } catch (_: DateTimeException) { null }
}
