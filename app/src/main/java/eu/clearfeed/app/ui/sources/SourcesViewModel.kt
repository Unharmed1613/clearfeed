package eu.clearfeed.app.ui.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.data.Source
import eu.clearfeed.app.ui.tryWrite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SourcesViewModel(private val store: FeedStore) : ViewModel() {
    /** Null until they have been read. */
    val sources: StateFlow<List<Source>?> = store.sources.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun rename(id: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty()) write { store.renameSource(id, trimmed) }
    }

    fun remove(id: Long) = write { store.removeSource(id) }

    /** The last change could not be saved. */
    private val _storageFull = MutableStateFlow(false)
    val storageFull: StateFlow<Boolean> = _storageFull.asStateFlow()
    private fun write(action: suspend () -> Unit) { viewModelScope.launch { _storageFull.value = !tryWrite(action) } }
}
