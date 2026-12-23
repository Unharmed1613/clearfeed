package eu.clearfeed.app.ui.list

import eu.clearfeed.app.data.ListItem
import eu.clearfeed.app.data.ReadItem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ListStateTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 12, 19)
    private fun item(id: Long, time: String) = ListItem(id, 1, "S", 0, "T$id", Instant.parse(time).toEpochMilli())
    private fun show(vararg items: ListItem, horizon: Long = 99) = listRows(items.toList(), horizon, today, berlin).let { (rows, waiting) ->
        rows.map { if (it is Row.Item) it.item.id else (it as Row.Day).label } to waiting
    }

    @Test fun groupsByDayInPhoneTimeZone() {
        val (rows, _) = show(
            item(5, "2026-12-19T20:00:00Z"),
            item(4, "2026-12-18T23:30:00Z"), // half past midnight in Berlin
            item(3, "2026-12-18T22:30:00Z"),
            item(2, "2026-12-17T10:00:00Z"),
            item(1, "2026-12-17T09:00:00Z"),
        )
        assertEquals(listOf(5L, 4L, DayLabel.Yesterday, 3L, DayLabel.Date(LocalDate.of(2026, 12, 17)), 2L, 1L), rows)
    }

    @Test fun firstDayIsNamedUnlessToday() {
        assertEquals(listOf(DayLabel.Yesterday, 1L), show(item(1, "2026-12-18T10:00:00Z")).first)
    }

    @Test fun itemsAboveHorizonWait() {
        assertEquals(listOf(1L) to 2, show(item(3, "2026-12-19T12:00:00Z"), item(2, "2026-12-19T11:00:00Z"), item(1, "2026-12-19T10:00:00Z"), horizon = 1))
    }

    @Test fun readRowsGroupByReadingDay() {
        fun read(id: Long, at: String) = ReadItem(item(id, "2026-12-01T10:00:00Z"), Instant.parse(at).toEpochMilli())
        val rows = readRows(listOf(read(3, "2026-12-19T10:00:00Z"), read(2, "2026-12-18T23:30:00Z"), read(1, "2026-12-18T10:00:00Z")), today, berlin)
        assertEquals(listOf(DayLabel.Today, 3L, 2L, DayLabel.Yesterday, 1L), rows.map { if (it is Row.Item) it.item.id else (it as Row.Day).label })
    }
}
