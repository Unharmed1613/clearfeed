package eu.clearfeed.app.data

import androidx.room.withTransaction
import eu.clearfeed.app.core.article.PageText
import eu.clearfeed.app.core.feed.ParsedFeed
import eu.clearfeed.app.core.feed.ParsedItem
import eu.clearfeed.app.core.opml.OpmlFeed
import eu.clearfeed.app.net.LoadTarget
import eu.clearfeed.app.ui.theme.SOURCE_COLOR_COUNT
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/** Sources and articles, with every rule about what is new, known and read. While [hideAds], ads are stored but not shown. */
@OptIn(ExperimentalCoroutinesApi::class)
class FeedStore(private val db: FeedDb, private val now: () -> Long, hideAds: Flow<Boolean> = flowOf(false)) : LoadTarget {
    private val dao = db.dao()
    private val hideAds = hideAds.distinctUntilChanged()

    /** The last batch number given out, see [nextBatch]. Only touched inside transactions, which run one at a time. */
    private var lastBatch = 0L

    val sources: Flow<List<Source>> = dao.sources().distinctUntilChanged()

    /** Newest first. */
    val unread: Flow<List<ListItem>> = this.hideAds.flatMapLatest { dao.unread(it) }.distinctUntilChanged()

    /** Last read first. */
    val read: Flow<List<ReadItem>> = this.hideAds.flatMapLatest { dao.read(it) }.distinctUntilChanged()

    /** [first] is the feed if it has been loaded already. An address that exists is left as it is. */
    suspend fun addSource(feedUrl: String, siteUrl: String?, name: String, first: ParsedFeed?): Long = db.withTransaction {
        dao.sourceId(feedUrl) ?: run {
            val used = dao.allSources().groupingBy { it.colorIndex }.eachCount()
            val color = (0 until SOURCE_COLOR_COUNT).minBy { used[it] ?: 0 }
            val id = dao.insert(Source(feedUrl = feedUrl, siteUrl = siteUrl, name = name, colorIndex = color))
            if (first != null) applyFeed(id, first, null, null)
            id
        }
    }

    /** Returns the ids of those that did not exist yet, in the given order. Adds all of them or, if that fails, none. */
    suspend fun addSources(feeds: List<OpmlFeed>): List<Long> = db.withTransaction {
        feeds.mapNotNull { if (dao.sourceId(it.feedUrl) != null) null else addSource(it.feedUrl, it.siteUrl, it.name, null) }
    }

    suspend fun renameSource(id: Long, name: String) = dao.rename(id, name)
    suspend fun removeSource(id: Long) = dao.removeSource(id)

    override suspend fun sourcesToLoad(): List<Source> = dao.allSources().filter { source -> source.notBefore.let { it == null || it <= now() } }

    override suspend fun applyFeed(sourceId: Long, feed: ParsedFeed, etag: String?, lastModified: String?) = db.withTransaction {
        val source = dao.source(sourceId) ?: return@withTransaction
        val loadedAt = now()
        fun ParsedItem.time() = publishedAt?.toEpochMilli()?.takeIf { it <= loadedAt } ?: loadedAt

        val known = dao.knownKeys(sourceId)
        // An article that left the feed for a while is still not new as long as it is stored.
        val old = (known + dao.articleKeys(sourceId)).toSet()
        val (seen, unseen) = feed.items.partition { it.key in old }
        // A changed article gets its new text from its page when it is opened again.
        seen.forEach { if (dao.updateArticle(sourceId, it.key, it.title, it.url, it.html) > 0) dao.forgetPage(sourceId, it.key) }

        val listed = if (source.filled) unseen else {
            val recent = unseen.filter { it.time() >= loadedAt - FIRST_FILL_MS }
            if (recent.size >= FIRST_FILL_MIN) recent else unseen.sortedByDescending { it.time() }.take(FIRST_FILL_MIN)
        }
        // Feeds put the newest first; inserted in reverse it gets the highest id and wins among equal times.
        dao.insert(listed.asReversed().map { ArticleRow(sourceId = sourceId, key = it.key, url = it.url, title = it.title, sortAt = it.time(), loadedAt = loadedAt, html = it.html) })

        if (feed.items.isNotEmpty()) {
            val current = feed.items.map { it.key }.toSet()
            dao.insertKnown(current.map { KnownRow(sourceId, it) })
            dao.forgetKnown(known.filter { it !in current }.map { KnownRow(sourceId, it) })
        }
        dao.noteFeed(sourceId, feed.siteUrl, etag, lastModified, filled = source.filled || feed.items.isNotEmpty())
        dao.noteSuccess(sourceId, loadedAt)
    }

    override suspend fun applyUnchanged(sourceId: Long) = dao.noteSuccess(sourceId, now())
    override suspend fun applyError(sourceId: Long, error: LoadError, notBefore: Long?) = dao.noteError(sourceId, error, notBefore)

    suspend fun article(id: Long): Article? = dao.article(id)

    /** The whole text, if it has been loaded from the page of the article. */
    suspend fun page(articleId: Long): PageText? = dao.page(articleId)?.let { PageText(it.html, it.baseUrl, it.limited) }

    /** Does nothing if the article is gone. */
    suspend fun savePage(articleId: Long, page: PageText) = db.withTransaction {
        if (dao.article(articleId) != null) dao.insert(PageRow(articleId, page.html, page.baseUrl, page.limited))
    }

    /** Returns the batch for [undo]. */
    suspend fun markRead(id: Long): Long = db.withTransaction { nextBatch().also { dao.markRead(id, it) } }

    /** Leaves articles alone that were stored after [upToId], except for hidden ads, which nobody waits for. */
    suspend fun markAllRead(upToId: Long): Long {
        val withHiddenAds = hideAds.first()
        return db.withTransaction { nextBatch().also { dao.markAllRead(upToId, withHiddenAds, it) } }
    }

    /** Makes exactly the articles of one action unread again. */
    suspend fun undo(batch: Long) = dao.undo(batch)

    /** Counts as just loaded, so that the next [cleanUp] does not take it away. */
    suspend fun markUnread(id: Long) = dao.markUnread(id, now())

    /** Read articles go 30 days after reading, unread ones 30 days after loading. */
    override suspend fun cleanUp() = dao.cleanUp(before = now() - KEEP_MS)

    /** The current time, but never the same value twice, so that it identifies one action. */
    private suspend fun nextBatch(): Long {
        lastBatch = maxOf(now(), lastBatch + 1, (dao.lastBatch() ?: 0) + 1)
        return lastBatch
    }

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val FIRST_FILL_MS = 2 * DAY_MS
        const val FIRST_FILL_MIN = 3
        const val KEEP_MS = 30 * DAY_MS
    }
}
