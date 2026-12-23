package eu.clearfeed.app.ui.list

import eu.clearfeed.app.data.ListItem
import eu.clearfeed.app.data.ReadItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * [count] is what the list shows, [waiting] what arrived since while the user was further down.
 * [offline] means that the last try failed for every source, [lastLoadedAt] is null if nothing was ever loaded.
 * [pulled] is true while the user waits for a load they asked for, [storageFull] after something could not be saved.
 */
data class ListUi(
    val rows: List<Row>, val count: Int, val waiting: Int, val horizonId: Long,
    val loading: Boolean, val offline: Boolean, val lastLoadedAt: Long?, val undo: Undo?,
    val pulled: Boolean, val storageFull: Boolean,
)

sealed interface Row {
    data class Day(val label: DayLabel) : Row
    data class Item(val item: ListItem) : Row
}

sealed interface DayLabel {
    data object Today : DayLabel
    data object Yesterday : DayLabel
    data class Date(val date: LocalDate) : DayLabel
}

data class Undo(val batch: Long, val count: Int)

/**
 * The rows of the list and how many articles wait. Articles with an id above [horizonId] wait.
 * The first day has no heading if it is today, because that is the title of the list.
 */
fun listRows(unread: List<ListItem>, horizonId: Long, today: LocalDate, zone: ZoneId): Pair<List<Row>, Int> {
    val rows = ArrayList<Row>(unread.size + 8)
    var day: LocalDate = today
    var waiting = 0
    for (item in unread) {
        if (item.id > horizonId) { waiting++; continue }
        val date = day(item.sortAt, today, zone)
        if (date != day) {
            rows += Row.Day(dayLabel(date, today))
            day = date
        }
        rows += Row.Item(item)
    }
    return rows to waiting
}

/** Read articles under the days on which they were read. */
fun readRows(read: List<ReadItem>, today: LocalDate, zone: ZoneId): List<Row> {
    val rows = ArrayList<Row>(read.size + 8)
    var day: LocalDate? = null
    for ((item, readAt) in read) {
        val date = day(readAt, today, zone)
        if (date != day) rows += Row.Day(dayLabel(date, today))
        day = date
        rows += Row.Item(item)
    }
    return rows
}

private fun day(at: Long, today: LocalDate, zone: ZoneId) = minOf(Instant.ofEpochMilli(at).atZone(zone).toLocalDate(), today)
private fun dayLabel(date: LocalDate, today: LocalDate) = if (date == today) DayLabel.Today else if (date == today.minusDays(1)) DayLabel.Yesterday else DayLabel.Date(date)
