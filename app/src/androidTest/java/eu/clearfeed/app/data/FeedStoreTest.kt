package eu.clearfeed.app.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import eu.clearfeed.app.core.article.PageText
import eu.clearfeed.app.core.feed.ParsedFeed
import eu.clearfeed.app.core.feed.ParsedItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR

@RunWith(AndroidJUnit4::class)
class FeedStoreTest {
    private var now = Instant.parse("2026-12-19T20:00:00Z").toEpochMilli()
    private val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, FeedDb::class.java).build()
    private val hideAds = MutableStateFlow(false)
    private val store = FeedStore(db, { now }, hideAds)

    @After fun close() = db.close()

    private fun item(key: String, ageHours: Long? = 1, title: String = key, html: String = "") =
        ParsedItem(key, "https://a.example/$key", title, ageHours?.let { Instant.ofEpochMilli(now - it * HOUR) }, html)
    private fun feed(vararg items: ParsedItem) = ParsedFeed("A", null, items.toList())
    private suspend fun add(url: String = "https://a.example/feed", vararg items: ParsedItem) = store.addSource(url, null, url, ParsedFeed("A", null, items.toList()))
    private suspend fun titles() = store.unread.first().map { it.title }
    private suspend fun id(title: String) = store.unread.first().first { it.title == title }.id
    private suspend fun source(id: Long) = store.sources.first().first { it.id == id }

    @Test fun firstLoadTakesLast48Hours() = runTest {
        add(items = arrayOf(item("1h", 1), item("5h", 5), item("9h", 9), item("47h", 47), item("49h", 49)))
        assertEquals(listOf("1h", "5h", "9h", "47h"), titles())
    }

    @Test fun firstLoadTakesAtLeastThree() = runTest {
        add(items = arrayOf(item("d", 4000), item("a", 1000), item("b", 2000), item("c", 3000)))
        assertEquals(listOf("a", "b", "c"), titles())
    }

    @Test fun suggestionIsFilledByItsFirstLoad() = runTest {
        val id = store.addSource("https://a.example/feed", null, "A", null)
        store.applyFeed(id, feed(item("a", 1000), item("b", 2000), item("c", 3000), item("d", 4000)), null, null)
        assertEquals(listOf("a", "b", "c"), titles())
    }

    @Test fun olderItemsStayKnown() = runTest {
        val items = arrayOf(item("a", 1000), item("b", 2000), item("c", 3000), item("d", 4000))
        val id = add(items = items)
        store.applyFeed(id, feed(*items), null, null)
        assertEquals(3, titles().size)
    }

    @Test fun laterLoadTakesEverythingNew() = runTest {
        val id = add(items = arrayOf(item("a")))
        store.applyFeed(id, feed(item("a"), item("alt", 120)), null, null)
        assertEquals(listOf("a", "alt"), titles())
    }

    @Test fun sortsByTimeAcrossSources() = runTest {
        add("https://a.example/feed", item("a1", 1), item("a3", 3))
        add("https://b.example/feed", item("b2", 2), item("b4", 4))
        assertEquals(listOf("a1", "b2", "a3", "b4"), titles())
    }

    @Test fun missingOrFutureDateUsesLoadTime() = runTest {
        add(items = arrayOf(item("ohne", null), item("zukunft", -5), item("alt", 1)))
        assertEquals(listOf("ohne", "zukunft", "alt"), titles())
        assertEquals(setOf(now), store.unread.first().take(2).map { it.sortAt }.toSet())
    }

    @Test fun changedTitleUpdatesWithoutUnread() = runTest {
        val id = add(items = arrayOf(item("a"), item("b")))
        val a = id("a")
        store.markRead(a)
        store.applyFeed(id, feed(item("a", title = "neu", html = "<p>x</p>"), item("b", title = "b neu")), null, null)
        assertEquals(listOf("b neu"), titles())
        assertEquals("neu", store.article(a)!!.title)
        assertEquals("<p>x</p>", store.article(a)!!.html)
        assertNotNull(store.article(a)!!.readAt)
    }

    @Test fun sameKeyInTwoSourcesIsTwoArticles() = runTest {
        add("https://a.example/feed", item("x"))
        add("https://b.example/feed", item("x"))
        assertEquals(2, titles().size)
    }

    @Test fun markReadHidesAndUndoRestores() = runTest {
        add(items = arrayOf(item("a"), item("b", 2)))
        val batch = store.markRead(id("a"))
        assertEquals(listOf("b"), titles())
        store.undo(batch)
        assertEquals(listOf("a", "b"), titles())
    }

    @Test fun markAllReadOnlyUpToId() = runTest {
        val id = add(items = arrayOf(item("a"), item("b", 2)))
        val horizon = store.unread.first().maxOf { it.id }
        store.applyFeed(id, feed(item("a"), item("b"), item("spaeter", 9)), null, null)
        val batch = store.markAllRead(horizon)
        assertEquals(listOf("spaeter"), titles())
        store.undo(batch)
        assertEquals(listOf("a", "b", "spaeter"), titles())
    }

    @Test fun undoDoesNotTouchEarlierReads() = runTest {
        add(items = arrayOf(item("a"), item("b", 2), item("c", 3)))
        val first = store.markRead(id("a"))
        val second = store.markRead(id("b"))
        assertNotEquals(first, second)
        val all = store.markAllRead(Long.MAX_VALUE)
        store.undo(all)
        assertEquals(listOf("c"), titles())
        store.undo(second)
        assertEquals(listOf("b", "c"), titles())
    }

    @Test fun readingAgainKeepsTheFirstTime() = runTest {
        add(items = arrayOf(item("a")))
        val a = id("a")
        store.markRead(a)
        store.undo(store.markRead(a))
        assertTrue(titles().isEmpty())
    }

    @Test fun markUnreadBringsBack() = runTest {
        add(items = arrayOf(item("a")))
        val a = id("a")
        store.markRead(a)
        store.markUnread(a)
        assertEquals(listOf("a"), titles())
    }

    @Test fun markAllReadWith1500() = runTest {
        add(items = Array(1500) { item("n$it") })
        assertEquals(1500, titles().size)
        val batch = store.markAllRead(Long.MAX_VALUE)
        assertTrue(titles().isEmpty())
        store.undo(batch)
        assertEquals(1500, titles().size)
    }

    @Test fun cleanUpAfter30Days() = runTest {
        add(items = arrayOf(item("gelesen31"), item("gelesen29"), item("ungelesen31")))
        val early = id("gelesen31"); val late = id("gelesen29"); val unread = id("ungelesen31")
        store.markRead(early)
        now += 2 * DAY
        store.markRead(late)
        val second = store.addSource("https://b.example/feed", null, "B", feed(item("ungelesen29")))
        now += 29 * DAY
        store.cleanUp()
        assertNull(store.article(early))
        assertNull(store.article(unread))
        assertNotNull(store.article(late))
        assertEquals(listOf("ungelesen29"), titles())
        assertEquals(2, store.sources.first().size.also { assertTrue(second > 0) })
    }

    @Test fun cleanedItemsDoNotReturn() = runTest {
        val id = add(items = arrayOf(item("a")))
        store.markRead(id("a"))
        now += 31 * DAY
        store.cleanUp()
        store.applyFeed(id, feed(item("a")), null, null)
        assertTrue(titles().isEmpty())
    }

    @Test fun knownKeysForgottenWhenGoneFromFeed() = runTest {
        val id = add(items = arrayOf(item("a"), item("b")))
        assertEquals(setOf("a", "b"), db.dao().knownKeys(id).toSet())
        store.applyFeed(id, feed(item("b"), item("c")), null, null)
        assertEquals(setOf("b", "c"), db.dao().knownKeys(id).toSet())
    }

    @Test fun articleMissingFromFeedForAWhileIsNotNewAgain() = runTest {
        val id = add(items = arrayOf(item("a"), item("b")))
        store.markRead(id("a"))
        store.applyFeed(id, feed(item("b")), null, null)
        store.applyFeed(id, feed(item("a"), item("b")), null, null)
        assertEquals(listOf("b"), titles())
    }

    @Test fun emptyFeedKeepsKnownKeys() = runTest {
        val id = add(items = arrayOf(item("a")))
        store.applyFeed(id, feed(), null, null)
        assertEquals(listOf("a"), db.dao().knownKeys(id))
    }

    @Test fun removeSourceRemovesArticles() = runTest {
        val id = add(items = arrayOf(item("a")))
        val a = id("a")
        store.removeSource(id)
        assertNull(store.article(a))
        assertTrue(titles().isEmpty())
        assertTrue(db.dao().knownKeys(id).isEmpty())
    }

    @Test fun applyToRemovedSourceDoesNothing() = runTest {
        val id = add(items = arrayOf(item("a")))
        store.removeSource(id)
        store.applyFeed(id, feed(item("b")), "e", null)
        store.applyUnchanged(id)
        store.applyError(id, LoadError.SERVER, null)
        assertTrue(titles().isEmpty())
        assertTrue(store.sources.first().isEmpty())
    }

    @Test fun addingSameFeedTwice() = runTest {
        val id = add(items = arrayOf(item("a")))
        assertEquals(id, store.addSource("https://a.example/feed", null, "anders", feed(item("b"))))
        assertEquals(listOf("a"), titles())
        assertEquals(1, store.sources.first().size)
    }

    @Test fun sourcesToLoadRespectsNotBefore() = runTest {
        val a = add("https://a.example/feed"); val b = add("https://b.example/feed")
        store.applyError(a, LoadError.SERVER, now + HOUR)
        assertEquals(listOf(b), store.sourcesToLoad().map { it.id })
        now += HOUR
        assertEquals(listOf(a, b), store.sourcesToLoad().map { it.id })
    }

    @Test fun resultsAreNotedAtTheSource() = runTest {
        val id = store.addSource("https://a.example/feed", null, "A", null)
        assertNull(source(id).lastSuccessAt)
        store.applyFeed(id, feed(item("a")), "etag", "gestern")
        assertEquals(listOf("etag", "gestern", now, null), source(id).run { listOf(etag, lastModified, lastSuccessAt, lastError) })
        val loaded = now
        now += HOUR
        store.applyError(id, LoadError.TIMEOUT, null)
        assertEquals(LoadError.TIMEOUT to loaded, source(id).run { lastError to lastSuccessAt })
        store.applyUnchanged(id)
        assertEquals(listOf("etag", now, null), source(id).run { listOf(etag, lastSuccessAt, lastError) })
    }

    @Test fun renameSurvivesLoading() = runTest {
        val id = add(items = arrayOf(item("a")))
        store.renameSource(id, "Mein Name")
        store.applyFeed(id, feed(item("b")), null, null)
        assertEquals("Mein Name", store.unread.first().first().sourceName)
    }

    @Test fun colorsAreSpread() = runTest {
        val ids = (1..10).map { add("https://$it.example/feed") }
        assertEquals(10, store.sources.first().map { it.colorIndex }.toSet().size)
        val freed = source(ids[4]).colorIndex
        store.removeSource(ids[4])
        assertEquals(freed, source(add("https://neu.example/feed")).colorIndex)
    }

    private val page = PageText("<p>ganz</p>", "https://a.example/a", limited = true)

    @Test fun pageIsKeptAcrossRefresh() = runTest {
        val id = add(items = arrayOf(item("a", html = "kurz")))
        assertNull(store.page(id("a")))
        store.savePage(id("a"), page.copy(html = "alt"))
        store.savePage(id("a"), page)
        store.applyFeed(id, feed(item("a", html = "kurz")), null, null)
        assertEquals(page, store.page(id("a")))
    }

    @Test fun changedArticleForgetsPage() = runTest {
        val id = add(items = arrayOf(item("a"), item("b")))
        store.savePage(id("a"), page)
        store.savePage(id("b"), page)
        store.applyFeed(id, feed(item("a", html = "neu"), item("b")), null, null)
        assertNull(store.page(id("a")))
        assertEquals(page, store.page(id("b")))
    }

    @Test fun pageGoesWithArticle() = runTest {
        add(items = arrayOf(item("a")))
        val a = id("a")
        store.savePage(a, page)
        now += 31 * DAY
        store.cleanUp()
        assertNull(store.page(a))
        val source = add("https://b.example/feed", item("b"))
        val b = id("b")
        store.savePage(b, page)
        store.removeSource(source)
        assertNull(store.page(b))
    }

    @Test fun savePageForRemovedArticle() = runTest {
        store.savePage(99, page)
        assertNull(store.page(99))
    }

    private suspend fun readTitles() = store.read.first().map { it.item.title }

    @Test fun readIsSortedByReadingTime() = runTest {
        add(items = arrayOf(item("a", 1), item("b", 2), item("c", 3), item("d", 4)))
        store.markRead(id("c"))
        now += HOUR
        store.markRead(id("a"))
        assertEquals(listOf("a", "c"), readTitles())
        now += HOUR
        store.markAllRead(Long.MAX_VALUE)
        assertEquals(listOf("b", "d", "a", "c"), readTitles())
        assertEquals(now, store.read.first().first().readAt)
    }

    @Test fun unreadAgainStaysThirtyDays() = runTest {
        add(items = arrayOf(item("a")))
        val a = id("a")
        now += 20 * DAY
        store.markRead(a)
        now += 15 * DAY
        store.markUnread(a)
        store.cleanUp()
        assertEquals(listOf("a"), titles())
        now += 31 * DAY
        store.cleanUp()
        assertEquals(emptyList<String>(), titles())
    }

    @Test fun unreadAgainIsNotDuplicatedByFeed() = runTest {
        val items = arrayOf(item("a"), item("b"))
        val source = add(items = items)
        val a = id("a")
        store.markRead(a)
        store.markUnread(a)
        store.applyFeed(source, feed(*items), null, null)
        assertEquals(listOf("a", "b"), titles())
        assertEquals(emptyList<String>(), readTitles())
    }

    private suspend fun withAds() = add(
        items = arrayOf(item("ANZEIGE: Y", 1), item("Anzeigenmarkt wächst", 2), item("Anzeige: X", 3), item("Neue Anzeige: Z", 4)),
    ).also { hideAds.value = true }

    @Test fun adsAreHidden() = runTest {
        withAds()
        assertEquals(listOf("Anzeigenmarkt wächst", "Neue Anzeige: Z"), titles())
    }

    @Test fun switchingOffShowsThem() = runTest {
        withAds()
        hideAds.value = false
        assertEquals(4, titles().size)
    }

    /** Also the ad that came last and has a higher number than everything on screen. */
    @Test fun allReadIncludesHiddenAds() = runTest {
        withAds()
        val batch = store.markAllRead(store.unread.first().maxOf { it.id })
        hideAds.value = false
        assertEquals(emptyList<String>(), titles())
        store.undo(batch)
        assertEquals(4, titles().size)
    }

    @Test fun shownAdsWaitLikeOtherArticles() = runTest {
        withAds()
        hideAds.value = false
        store.markAllRead(id("Anzeigenmarkt wächst"))
        assertEquals(listOf("ANZEIGE: Y"), titles())
    }

    @Test fun adsAreHiddenInReadToo() = runTest {
        withAds()
        store.markAllRead(Long.MAX_VALUE)
        assertEquals(listOf("Anzeigenmarkt wächst", "Neue Anzeige: Z"), readTitles())
        hideAds.value = false
        assertEquals(4, readTitles().size)
    }
}
