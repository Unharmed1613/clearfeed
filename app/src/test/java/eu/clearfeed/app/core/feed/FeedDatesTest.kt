package eu.clearfeed.app.core.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class FeedDatesTest {
    @Test fun dates() {
        val expected = mapOf(
            "Sat, 19 Dec 2026 11:56:33 +0000" to "2026-12-19T11:56:33Z",
            "Sat, 19 Dec 2026 11:56:33 -0000" to "2026-12-19T11:56:33Z",
            "Sat, 19 Dec 2026 11:56:33 GMT" to "2026-12-19T11:56:33Z",
            "19 Dec 2026 11:56 +0100" to "2026-12-19T10:56:00Z",
            "Sat, 19 Dec 2026 11:56:33 EST" to "2026-12-19T16:56:33Z",
            "2026-12-19T21:29:40+01:00" to "2026-12-19T20:29:40Z",
            "2026-12-19T20:00:00Z" to "2026-12-19T20:00:00Z",
            " 2026-12-19T20:00:00.123Z\n" to "2026-12-19T20:00:00.123Z",
            "2026-12-19" to "2026-12-19T00:00:00Z",
        )
        for ((text, instant) in expected) assertEquals(text, Instant.parse(instant), FeedDates.parse(text))
        for (text in listOf("kaputt", "", "Sat, 39 Dec 2026 11:56:33 GMT", "2026-13-40T00:00:00Z")) assertNull(text, FeedDates.parse(text))
    }
}
