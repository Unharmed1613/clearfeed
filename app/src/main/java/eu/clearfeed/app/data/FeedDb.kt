package eu.clearfeed.app.data

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Database(
    entities = [Source::class, ArticleRow::class, PageRow::class, KnownRow::class], version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class FeedDb : RoomDatabase() {
    abstract fun dao(): FeedDao
}

@Dao
interface FeedDao {
    @Query("SELECT * FROM source ORDER BY id") fun sources(): Flow<List<Source>>
    @Query("SELECT * FROM source ORDER BY id") suspend fun allSources(): List<Source>
    @Query("SELECT * FROM source WHERE id = :id") suspend fun source(id: Long): Source?
    @Query("SELECT id FROM source WHERE feedUrl = :feedUrl") suspend fun sourceId(feedUrl: String): Long?
    @Insert suspend fun insert(source: Source): Long
    @Query("UPDATE source SET name = :name WHERE id = :id") suspend fun rename(id: Long, name: String)
    @Query("DELETE FROM source WHERE id = :id") suspend fun removeSource(id: Long)
    @Query("UPDATE source SET siteUrl = COALESCE(siteUrl, :siteUrl), etag = :etag, lastModified = :lastModified, filled = :filled WHERE id = :id")
    suspend fun noteFeed(id: Long, siteUrl: String?, etag: String?, lastModified: String?, filled: Boolean)
    @Query("UPDATE source SET lastSuccessAt = :at, lastError = NULL, notBefore = NULL WHERE id = :id") suspend fun noteSuccess(id: Long, at: Long)
    @Query("UPDATE source SET lastError = :error, notBefore = :notBefore WHERE id = :id") suspend fun noteError(id: Long, error: LoadError, notBefore: Long?)

    @Query(
        """SELECT a.id, a.sourceId, s.name AS sourceName, s.colorIndex, a.title, a.sortAt
        FROM article a JOIN source s ON s.id = a.sourceId WHERE a.readAt IS NULL AND NOT (:hideAds AND a.title LIKE 'Anzeige:%') ORDER BY a.sortAt DESC, a.id DESC""",
    )
    fun unread(hideAds: Boolean): Flow<List<ListItem>>

    @Query(
        """SELECT a.id, a.sourceId, s.name AS sourceName, s.colorIndex, a.title, a.sortAt, a.readAt
        FROM article a JOIN source s ON s.id = a.sourceId WHERE a.readAt IS NOT NULL AND NOT (:hideAds AND a.title LIKE 'Anzeige:%') ORDER BY a.readAt DESC, a.sortAt DESC, a.id DESC""",
    )
    fun read(hideAds: Boolean): Flow<List<ReadItem>>

    @Query(
        """SELECT a.id, s.name AS sourceName, a.title, a.url, a.sortAt, a.html, a.readAt
        FROM article a JOIN source s ON s.id = a.sourceId WHERE a.id = :id""",
    )
    suspend fun article(id: Long): Article?

    @Query("SELECT `key` FROM article WHERE sourceId = :sourceId") suspend fun articleKeys(sourceId: Long): List<String>
    @Insert suspend fun insert(articles: List<ArticleRow>)
    @Query(
        """UPDATE article SET title = :title, url = :url, html = :html
        WHERE sourceId = :sourceId AND `key` = :key AND (title != :title OR url IS NOT :url OR html != :html)""",
    )
    suspend fun updateArticle(sourceId: Long, key: String, title: String, url: String?, html: String): Int

    @Query("SELECT * FROM page WHERE articleId = :articleId") suspend fun page(articleId: Long): PageRow?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(page: PageRow)
    @Query("DELETE FROM page WHERE articleId IN (SELECT id FROM article WHERE sourceId = :sourceId AND `key` = :key)") suspend fun forgetPage(sourceId: Long, key: String)

    @Query("SELECT MAX(readAt) FROM article") suspend fun lastBatch(): Long?
    @Query("UPDATE article SET readAt = :batch WHERE id = :id AND readAt IS NULL") suspend fun markRead(id: Long, batch: Long)
    @Query("UPDATE article SET readAt = :batch WHERE readAt IS NULL AND (id <= :upToId OR (:ads AND title LIKE 'Anzeige:%'))")
    suspend fun markAllRead(upToId: Long, ads: Boolean, batch: Long)
    @Query("UPDATE article SET readAt = NULL WHERE readAt = :batch") suspend fun undo(batch: Long)
    @Query("UPDATE article SET readAt = NULL, loadedAt = :at WHERE id = :id AND readAt IS NOT NULL") suspend fun markUnread(id: Long, at: Long)
    @Query("DELETE FROM article WHERE COALESCE(readAt, loadedAt) < :before") suspend fun cleanUp(before: Long)

    @Query("SELECT `key` FROM known WHERE sourceId = :sourceId") suspend fun knownKeys(sourceId: Long): List<String>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertKnown(rows: List<KnownRow>)
    @Delete suspend fun forgetKnown(rows: List<KnownRow>)
}
