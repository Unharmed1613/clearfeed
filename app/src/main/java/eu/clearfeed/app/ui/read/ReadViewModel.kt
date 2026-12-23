package eu.clearfeed.app.ui.read

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.ui.list.Row
import eu.clearfeed.app.ui.list.readRows
import eu.clearfeed.app.ui.tryWrite
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId

class ReadViewModel(private val store: FeedStore) : ViewModel() {
    /** Null until they have been read from the database, which only happens while someone looks. */
    val rows: StateFlow<List<Row>?> = store.read.map { readRows(it, LocalDate.now(), ZoneId.systemDefault()) }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The last change could not be saved. */
    private val _storageFull = MutableStateFlow(false)
    val storageFull: StateFlow<Boolean> = _storageFull.asStateFlow()
    fun onStorageFullExpired() { _storageFull.value = false }

    /** Says whether it worked, so that a row swiped away can come back. */
    fun onUnread(id: Long): Deferred<Boolean> = viewModelScope.async { tryWrite { store.markUnread(id) }.also { _storageFull.value = !it } }
}
