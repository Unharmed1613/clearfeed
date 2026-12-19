package eu.clearfeed.app.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.net.RefreshPolicy
import eu.clearfeed.app.net.Refresher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

class ListViewModel(private val store: FeedStore, private val loader: Refresher, private val policy: RefreshPolicy) : ViewModel() {
    /** Where and when the user looks at the list. */
    private data class View(val atTop: Boolean = true, val today: LocalDate = LocalDate.now(), val zone: ZoneId = ZoneId.systemDefault())
    private class Shown(val rows: List<Row>, val count: Int, val waiting: Int, val horizonId: Long)

    private val view = MutableStateFlow(View())
    private val offline = MutableStateFlow(false)
    private val undo = MutableStateFlow<Undo?>(null)

    /** The highest article id the list may show. Follows the database at the top and stands still further down. */
    private var horizonId = 0L

    private val shown = combine(store.unread, view) { unread, view ->
        if (view.atTop || horizonId == 0L) horizonId = maxOf(horizonId, unread.maxOfOrNull { it.id } ?: 0)
        val (rows, waiting) = listRows(unread, horizonId, view.today, view.zone)
        Shown(rows, unread.size - waiting, waiting, horizonId)
    }.flowOn(Dispatchers.Default)

    private val lastLoadedAt = store.sources.map { sources -> sources.mapNotNull { it.lastSuccessAt }.maxOrNull() }

    /** Null until the stored list has been read. */
    val ui: StateFlow<ListUi?> = combine(shown, loader.running, offline, lastLoadedAt, undo) { shown, loading, offline, lastLoadedAt, undo ->
        ListUi(shown.rows, shown.count, shown.waiting, shown.horizonId, loading, offline, lastLoadedAt, undo)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var inForeground = false

    /** Also called after turning the phone, which is not a return to the app. */
    fun onForeground() {
        if (inForeground) return
        inForeground = true
        view.value = view.value.copy(today = LocalDate.now(), zone = ZoneId.systemDefault())
        if (policy.onForeground()) load()
    }

    fun onBackground() { inForeground = false }
    fun onPull() = load()

    private fun load() {
        viewModelScope.launch {
            val result = loader.refreshAll()
            if (result.loaded > 0) policy.onRefreshed()
            offline.value = result.loaded == 0 && result.failed > 0
        }
    }

    /** At the top, waiting articles move into the list. */
    fun onAtTop(atTop: Boolean) { view.value = view.value.copy(atTop = atTop) }

    fun onRead(id: Long) { viewModelScope.launch { undo.value = Undo(store.markRead(id), 1) } }

    /** [horizonId] is the one the list was drawn with: nothing is marked that was not in it. */
    fun onAllRead(count: Int, horizonId: Long) { viewModelScope.launch { undo.value = Undo(store.markAllRead(horizonId), count) } }

    fun onUndo() {
        val batch = undo.value?.batch ?: return
        undo.value = null
        viewModelScope.launch { store.undo(batch) }
    }

    fun onUndoExpired(expired: Undo) { undo.compareAndSet(expired, null) }
}
