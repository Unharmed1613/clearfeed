package eu.clearfeed.app.ui.article

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.core.article.Block
import eu.clearfeed.app.core.article.articleBlocks
import eu.clearfeed.app.core.url.Urls
import eu.clearfeed.app.data.Article
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.ui.tryWrite
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [url] is free of tracking; null if the feed gave none. */
data class ArticleUi(val sourceName: String, val title: String, val sortAt: Long, val url: String?, val blocks: List<Block>)

sealed interface ArticleState {
    data object Loading : ArticleState
    data object Gone : ArticleState
    data class Ready(val article: ArticleUi) : ArticleState
}

class ArticleViewModel(private val store: FeedStore, private val id: Long) : ViewModel() {
    private val _state = MutableStateFlow<ArticleState>(ArticleState.Loading)
    val state: StateFlow<ArticleState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val article = store.article(id)
            _state.value = if (article == null) ArticleState.Gone else ArticleState.Ready(withContext(Dispatchers.Default) { show(article) })
        }
    }

    private fun show(article: Article): ArticleUi {
        val blocks = articleBlocks(article.html, article.url)
        // Some feeds repeat the headline as the first line of the text.
        val first = when (val block = blocks.firstOrNull()) {
            is Block.Heading -> block.text.text
            is Block.Paragraph -> block.text.text
            else -> null
        }
        return ArticleUi(
            article.sourceName, article.title, article.sortAt, article.url?.let(Urls::stripTracking),
            if (first?.trim().equals(article.title, ignoreCase = true)) blocks.drop(1) else blocks,
        )
    }

    /** Says whether it worked. */
    fun mark(read: Boolean): Deferred<Boolean> = viewModelScope.async { tryWrite { if (read) store.markRead(id) else store.markUnread(id) } }
}
