package eu.clearfeed.app.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Why a source could not be loaded. Stored by name. */
enum class LoadError { OFFLINE, TIMEOUT, REFUSED, NOT_FOUND, SERVER, NOT_A_FEED, TOO_LARGE, OTHER }

/** [notBefore] is when the server allows the next request, [filled] is false until the feed delivered its first articles. */
@Entity(tableName = "source", indices = [Index("feedUrl", unique = true)])
data class Source(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val feedUrl: String,
    val siteUrl: String?,
    val name: String,
    val colorIndex: Int,
    val etag: String? = null,
    val lastModified: String? = null,
    val notBefore: Long? = null,
    val lastSuccessAt: Long? = null,
    val lastError: LoadError? = null,
    val filled: Boolean = false,
)

/** [readAt] is null while unread; otherwise it also names the action that marked it, see [FeedStore.undo]. */
@Entity(
    tableName = "article",
    foreignKeys = [ForeignKey(Source::class, ["id"], ["sourceId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sourceId", "key", unique = true), Index("readAt")],
)
data class ArticleRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long,
    val key: String,
    val url: String?,
    val title: String,
    val sortAt: Long,
    val loadedAt: Long,
    val html: String,
    val readAt: Long? = null,
)

/** The whole text of an article, loaded from its page. Apart from the article, so that loading the feed does not overwrite it. */
@Entity(tableName = "page", foreignKeys = [ForeignKey(ArticleRow::class, ["id"], ["articleId"], onDelete = ForeignKey.CASCADE)])
data class PageRow(@PrimaryKey val articleId: Long, val html: String, val baseUrl: String, val limited: Boolean)

/** Articles of a source that are not new any more, kept as long as they are in its feed. */
@Entity(
    tableName = "known",
    primaryKeys = ["sourceId", "key"],
    foreignKeys = [ForeignKey(Source::class, ["id"], ["sourceId"], onDelete = ForeignKey.CASCADE)],
)
data class KnownRow(val sourceId: Long, val key: String)

/** An article as the list shows it. */
data class ListItem(val id: Long, val sourceId: Long, val sourceName: String, val colorIndex: Int, val title: String, val sortAt: Long)

/** An article the user has read. */
data class ReadItem(@Embedded val item: ListItem, val readAt: Long)

/** An article to read. */
data class Article(val id: Long, val sourceName: String, val title: String, val url: String?, val sortAt: Long, val html: String, val readAt: Long?)
