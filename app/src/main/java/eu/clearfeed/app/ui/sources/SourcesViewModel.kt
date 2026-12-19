package eu.clearfeed.app.ui.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.data.Source
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SourcesViewModel(private val store: FeedStore) : ViewModel() {
    /** Null until they have been read. */
    val sources: StateFlow<List<Source>?> = store.sources.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun rename(id: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty()) viewModelScope.launch { store.renameSource(id, trimmed) }
    }

    fun remove(id: Long) { viewModelScope.launch { store.removeSource(id) } }
}
