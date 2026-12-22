package eu.clearfeed.app.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.net.RefreshPolicy
import eu.clearfeed.app.net.Refresher
import eu.clearfeed.app.ui.tryWrite
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

class ListViewModel(private val store: FeedStore, private val loader: Refresher, private val policy: RefreshPolicy) : ViewModel() {
    /** Where and when the user looks at the list. */
    private data class View(val atTop: Boolean = true, val today: LocalDate = LocalDate.now(), val zone: ZoneId = ZoneId.systemDefault())
    private class Shown(val rows: List<Row>, val count: Int, val waiting: Int, val horizonId: Long)

    private val view = MutableStateFlow(View())
    private data class Notes(val undo: Undo? = null, val pulled: Boolean = false, val storageFull: Boolean = false)
    private val notes = MutableStateFlow(Notes())

    /** The highest article id the list may show. Follows the database at the top and stands still further down. */
    private var horizonId = 0L

    private val shown = combine(store.unread, view) { unread, view ->
        if (view.atTop || horizonId == 0L) horizonId = maxOf(horizonId, unread.maxOfOrNull { it.id } ?: 0)
        val (rows, waiting) = listRows(unread, horizonId, view.today, view.zone)
        Shown(rows, unread.size - waiting, waiting, horizonId)
    }.flowOn(Dispatchers.Default)

    private class Loaded(val nothing: Boolean, val lastAt: Long?)
    private val loaded = store.sources.map { sources ->
        Loaded(nothing = sources.isNotEmpty() && sources.all { it.lastError != null }, lastAt = sources.mapNotNull { it.lastSuccessAt }.maxOrNull())
    }

    /** Null until the stored list has been read. */
    val ui: StateFlow<ListUi?> = combine(shown, loader.running, loaded, notes) { shown, loading, loaded, notes ->
        ListUi(shown.rows, shown.count, shown.waiting, shown.horizonId, loading, loaded.nothing, loaded.lastAt, notes.undo, notes.pulled, notes.storageFull)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var inForeground = false

    /** Also called after turning the phone, which is not a return to the app. */
    fun onForeground() {
        if (inForeground) return
        inForeground = true
        view.value = view.value.copy(today = LocalDate.now(), zone = ZoneId.systemDefault())
        if (policy.onForeground()) viewModelScope.launch { load() }
    }

    fun onBackground() { inForeground = false }
    fun onPull() {
        if (notes.value.pulled) return
        notes.update { it.copy(pulled = true) }
        viewModelScope.launch {
            // The sign must be drawn once, otherwise it does not notice that it is over and stays.
            joinAll(launch { load() }, launch { delay(SHORTEST_SIGN_MS) })
            notes.update { it.copy(pulled = false) }
        }
    }

    private suspend fun load() { if (loader.refreshAll().loaded > 0) policy.onRefreshed() }

    /** At the top, waiting articles move into the list. */
    fun onAtTop(atTop: Boolean) { view.value = view.value.copy(atTop = atTop) }

    /** Says whether it worked, so that a row swiped away can come back. */
    fun onRead(id: Long): Deferred<Boolean> = write { val batch = store.markRead(id); { it.copy(undo = Undo(batch, 1)) } }

    /** [horizonId] is the one the list was drawn with: nothing is marked that was not in it. */
    fun onAllRead(count: Int, horizonId: Long) { write { val batch = store.markAllRead(horizonId); { it.copy(undo = Undo(batch, count)) } } }

    fun onUndo() {
        val undone = notes.value.undo ?: return
        notes.update { it.copy(undo = null) }
        write { store.undo(undone.batch); { it } }
    }

    fun onUndoExpired(expired: Undo) = notes.update { if (it.undo == expired) it.copy(undo = null) else it }
    fun onStorageFullExpired() = notes.update { it.copy(storageFull = false) }

    /** [action] returns what changes on screen once it is stored. */
    private fun write(action: suspend () -> (Notes) -> Notes): Deferred<Boolean> = viewModelScope.async {
        var change: (Notes) -> Notes = { it }
        val written = tryWrite { change = action() }
        notes.update { change(it).copy(storageFull = !written) }
        written
    }

    private companion object { const val SHORTEST_SIGN_MS = 300L }
}
