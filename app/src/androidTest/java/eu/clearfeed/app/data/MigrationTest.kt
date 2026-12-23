package eu.clearfeed.app.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import eu.clearfeed.app.core.article.PageText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

private const val NAME = "migration-test.db"

class MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    @get:Rule val helper = MigrationTestHelper(instrumentation, FeedDb::class.java)

    @After fun delete() { instrumentation.targetContext.deleteDatabase(NAME) }

    @Test fun from1To2KeepsArticles() = runTest {
        helper.createDatabase(NAME, 1).use {
            it.execSQL("INSERT INTO source (id, feedUrl, name, colorIndex, filled, lastError) VALUES (1, 'https://a.example/feed', 'A', 3, 1, 'OFFLINE')")
            it.execSQL("INSERT INTO article (id, sourceId, `key`, url, title, sortAt, loadedAt, html) VALUES (1, 1, 'u', 'https://a.example/u', 'Ungelesen', 5, 6, '<p>x</p>')")
            it.execSQL("INSERT INTO article (id, sourceId, `key`, title, sortAt, loadedAt, html, readAt) VALUES (2, 1, 'g', 'Gelesen', 5, 6, '', 77)")
            it.execSQL("INSERT INTO known (sourceId, `key`) VALUES (1, 'k')")
        }
        helper.runMigrationsAndValidate(NAME, 2, true).close()

        val db = Room.databaseBuilder(instrumentation.targetContext, FeedDb::class.java, NAME).build()
        try {
            val store = FeedStore(db, { 100L })
            assertEquals("A" to LoadError.OFFLINE, store.sources.first().single().let { it.name to it.lastError })
            assertEquals(listOf("Ungelesen"), store.unread.first().map { it.title })
            assertEquals(77L, store.article(2)!!.readAt)
            assertEquals(listOf("k"), db.dao().knownKeys(1))
            store.savePage(1, PageText("<p>ganz</p>", "https://a.example/u", false))
            assertEquals("<p>ganz</p>", store.page(1)!!.html)
        } finally {
            db.close()
        }
    }
}
