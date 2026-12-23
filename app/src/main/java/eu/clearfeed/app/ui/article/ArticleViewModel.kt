package eu.clearfeed.app.ui.article

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.core.article.Block
import eu.clearfeed.app.core.article.PageText
import eu.clearfeed.app.core.article.articleBlocks
import eu.clearfeed.app.core.url.Urls
import eu.clearfeed.app.data.Article
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.net.PageProblem
import eu.clearfeed.app.net.PageResult
import eu.clearfeed.app.net.PageSource
import eu.clearfeed.app.net.feedHasWholeText
import eu.clearfeed.app.ui.tryWrite
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How far the text on screen is the whole text. */
sealed interface FullText {
    /** From the feed or the page, there is nothing more to say. */
    data object Complete : FullText
    data object Loading : FullText

    /** The publisher only delivers a part without payment. */
    data object Limited : FullText
    data class Missing(val problem: PageProblem) : FullText
}

/** [url] is free of tracking; null if the feed gave none. [read] is what it was when it was opened. */
data class ArticleUi(val sourceName: String, val title: String, val sortAt: Long, val url: String?, val blocks: List<Block>, val fullText: FullText, val read: Boolean)

sealed interface ArticleState {
    data object Loading : ArticleState
    data object Gone : ArticleState
    data class Ready(val article: ArticleUi) : ArticleState
}

class ArticleViewModel(private val store: FeedStore, private val pages: PageSource, private val id: Long) : ViewModel() {
    private val _state = MutableStateFlow<ArticleState>(ArticleState.Loading)
    val state: StateFlow<ArticleState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val article = store.article(id)
            if (article == null) _state.value = ArticleState.Gone else read(article)
        }
    }

    /** What is there is shown at once; the page is only asked for if the feed holds back. */
    private suspend fun read(article: Article) {
        store.page(id)?.let { return show(article, it) }
        val url = article.url?.let(Urls::stripTracking)
        if (url == null || withContext(Dispatchers.Default) { feedHasWholeText(article.html) }) return showFeed(article, FullText.Complete)
        showFeed(article, FullText.Loading)
        when (val result = pages.load(url, article.html)) {
            is PageResult.Text -> {
                show(article, result.page)
                // If it cannot be stored, it is loaded again next time.
                tryWrite { store.savePage(id, result.page) }
            }
            is PageResult.Failed -> showFeed(article, FullText.Missing(result.problem))
        }
    }

    private suspend fun showFeed(article: Article, fullText: FullText) = show(article, article.html, article.url, fullText)
    private suspend fun show(article: Article, page: PageText) = show(article, page.html, page.baseUrl, if (page.limited) FullText.Limited else FullText.Complete)
    private suspend fun show(article: Article, html: String, baseUrl: String?, fullText: FullText) {
        _state.value = ArticleState.Ready(withContext(Dispatchers.Default) { lay(article, html, baseUrl, fullText) })
    }

    private fun lay(article: Article, html: String, baseUrl: String?, fullText: FullText): ArticleUi {
        val blocks = articleBlocks(html, baseUrl)
        // Some feeds repeat the headline as the first line of the text.
        val first = when (val block = blocks.firstOrNull()) {
            is Block.Heading -> block.text.text
            is Block.Paragraph -> block.text.text
            else -> null
        }
        return ArticleUi(
            article.sourceName, article.title, article.sortAt, article.url?.let(Urls::stripTracking),
            if (first?.trim().equals(article.title, ignoreCase = true)) blocks.drop(1) else blocks,
            fullText, read = article.readAt != null,
        )
    }

    /** Says whether it worked. The reader may leave at once, the mark is still made. */
    fun mark(read: Boolean): Deferred<Boolean> = viewModelScope.async { withContext(NonCancellable) { tryWrite { if (read) store.markRead(id) else store.markUnread(id) } } }
}
