package eu.clearfeed.app.ui.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.data.Source
import eu.clearfeed.app.net.Refresher
import eu.clearfeed.app.sources.CatalogFeed
import eu.clearfeed.app.sources.FeedFinder
import eu.clearfeed.app.sources.FeedLink
import eu.clearfeed.app.sources.FeedPreview
import eu.clearfeed.app.sources.FindResult
import eu.clearfeed.app.ui.tryWrite
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface Search {
    data object Idle : Search
    data object Running : Search
    data class Done(val result: FindResult) : Search
}

class AddSourceViewModel(private val store: FeedStore, private val finder: FeedFinder, private val loader: Refresher) : ViewModel() {
    val sources: StateFlow<List<Source>> = store.sources.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _search = MutableStateFlow<Search>(Search.Idle)
    val search: StateFlow<Search> = _search.asStateFlow()
    private var searching: Job? = null

    /** Sources added since the screen was opened. Removing them again needs no question. */
    private val _addedHere = MutableStateFlow(emptySet<Long>())
    val addedHere: StateFlow<Set<Long>> = _addedHere.asStateFlow()

    /** The source the user is asked about before it is removed. */
    private val _toRemove = MutableStateFlow<Source?>(null)
    val toRemove: StateFlow<Source?> = _toRemove.asStateFlow()

    /** One change after the other, so that quick taps add and remove in turn. */
    private val changes = Mutex()

    fun find(input: String) = search { finder.find(input) }
    fun choose(feed: FeedLink) = search { finder.preview(feed.url) }
    private fun search(look: suspend () -> FindResult) {
        searching?.cancel()
        _search.value = Search.Running
        searching = viewModelScope.launch { _search.value = Search.Done(look()) }
    }

    /** The result on screen no longer belongs to what is typed. */
    fun onInputChanged() {
        searching?.cancel()
        _search.value = Search.Idle
    }

    fun add(preview: FeedPreview) {
        onInputChanged()
        change { _addedHere.value += store.addSource(preview.feedUrl, preview.siteUrl, preview.title, preview.feed) }
    }

    fun onImported(ids: List<Long>) { _addedHere.value += ids }

    fun toggle(feed: CatalogFeed) = change {
        val source = store.sources.first().find { it.feedUrl == feed.feedUrl }
        if (source != null) removeOrAsk(source) else {
            val id = store.addSource(feed.feedUrl, feed.siteUrl, feed.name, null)
            _addedHere.value += id
            viewModelScope.launch { loader.refresh(id) }
        }
    }

    fun toggle(source: Source) = change { removeOrAsk(source) }

    private suspend fun removeOrAsk(source: Source) {
        if (source.id in _addedHere.value) store.removeSource(source.id) else _toRemove.value = source
    }

    fun onRemoveAnswered(remove: Boolean) {
        val source = _toRemove.value ?: return
        _toRemove.value = null
        if (remove) change { store.removeSource(source.id) }
    }

    fun onClosed() {
        onInputChanged()
        _addedHere.value = emptySet()
        _storageFull.value = false
    }

    /** The last change could not be saved. */
    private val _storageFull = MutableStateFlow(false)
    val storageFull: StateFlow<Boolean> = _storageFull.asStateFlow()
    private fun change(action: suspend () -> Unit) { viewModelScope.launch { changes.withLock { _storageFull.value = !tryWrite(action) } } }
}
