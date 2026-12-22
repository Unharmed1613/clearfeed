package eu.clearfeed.app.net

import eu.clearfeed.app.core.feed.ParsedFeed
import eu.clearfeed.app.data.LoadError
import eu.clearfeed.app.data.Source
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class FeedLoaderTest {
    private val web = TestWeb { MockResponse(body = rss("x")) }
    private var now = 1_000_000L

    /** Remembers what it is told, like the real store but without a database. */
    private inner class Target(vararg urls: String) : LoadTarget {
        val sources = CopyOnWriteArrayList(urls.mapIndexed { i, url -> Source(i + 1L, url, null, "S$i", i) })
        val applied = CopyOnWriteArrayList<String>()
        override suspend fun sourcesToLoad() = sources.filter { (it.notBefore ?: 0) <= now }
        override suspend fun applyFeed(sourceId: Long, feed: ParsedFeed, etag: String?, lastModified: String?) { applied += "$sourceId feed ${feed.items.size}" }
        override suspend fun applyUnchanged(sourceId: Long) { applied += "$sourceId unchanged" }
        override suspend fun applyError(sourceId: Long, error: LoadError, notBefore: Long?) {
            applied += "$sourceId $error"
            sources.replaceAll { if (it.id == sourceId) it.copy(notBefore = notBefore) else it }
        }
        override suspend fun cleanUp() { applied += "cleanUp" }
    }
    private val visible = MutableStateFlow(true)
    private fun loader(target: LoadTarget) = FeedLoader(web.http, target, visible, HostGate { now }) { now }
    private suspend fun until(condition: () -> Boolean) = withTimeout(10_000) { while (!condition()) delay(5) }

    @After fun close() = web.close()

    @Test fun brokenSourceDoesNotStopOthers() = runBlocking {
        web.answer = { if (it.url.host == "a.test") MockResponse(code = 500) else MockResponse(body = rss("x", "y")) }
        val target = Target(web.url("a"), web.url("b"))
        assertEquals(RefreshResult(loaded = 1, failed = 1), loader(target).refreshAll())
        assertEquals(setOf("1 SERVER", "2 feed 2", "cleanUp"), target.applied.toSet())
    }

    @Test fun failingStoreDoesNotStopOthers() = runBlocking {
        val target = Target(web.url("a"), web.url("b"))
        val broken = object : LoadTarget by target {
            override suspend fun applyFeed(sourceId: Long, feed: ParsedFeed, etag: String?, lastModified: String?) {
                if (sourceId == 1L) throw IllegalStateException("disk full") else target.applyFeed(sourceId, feed, etag, lastModified)
            }
        }
        assertEquals(RefreshResult(loaded = 1, failed = 1), loader(broken).refreshAll())
        assertTrue("2 feed 1" in target.applied)
    }

    @Test fun unexpectedErrorIsNoted() = runBlocking {
        val target = Target(web.url("a"))
        val broken = object : LoadTarget by target {
            override suspend fun applyFeed(sourceId: Long, feed: ParsedFeed, etag: String?, lastModified: String?): Unit = throw IllegalStateException("bug")
        }
        assertEquals(RefreshResult(loaded = 0, failed = 1), loader(broken).refreshAll())
        assertTrue("${target.applied}", "1 OTHER" in target.applied)
    }

    @Test fun failingDatabaseDoesNotThrow() = runBlocking {
        val broken = object : LoadTarget by Target(web.url("a")) {
            override suspend fun sourcesToLoad(): List<Source> = throw IllegalStateException("disk full")
            override suspend fun cleanUp(): Unit = throw IllegalStateException("disk full")
        }
        val loader = loader(broken)
        assertEquals(RefreshResult(0, 0), loader.refreshAll())
        loader.refresh(1)
    }

    @Test fun failingCleanUpKeepsTheResult() = runBlocking {
        val broken = object : LoadTarget by Target(web.url("a")) {
            override suspend fun cleanUp(): Unit = throw IllegalStateException("disk full")
        }
        assertEquals(RefreshResult(1, 0), loader(broken).refreshAll())
    }

    @Test fun unchangedCountsAsLoaded() = runBlocking {
        web.answer = { if (it.headers["If-None-Match"] == "e") MockResponse(code = 304) else MockResponse(code = 500) }
        val target = Target(web.url("a"))
        target.sources[0] = target.sources[0].copy(etag = "e")
        assertEquals(RefreshResult(1, 0), loader(target).refreshAll())
        assertTrue("1 unchanged" in target.applied)
    }

    @Test fun slowSourceDoesNotDelayOthers() = runBlocking {
        val release = CountDownLatch(1)
        web.answer = { if (it.url.host == "a.test") release.await(10, TimeUnit.SECONDS); MockResponse(body = rss("x")) }
        val target = Target(web.url("a"), web.url("b"), web.url("c"))
        val refresh = async { loader(target).refreshAll() }
        until { target.applied.containsAll(listOf("2 feed 1", "3 feed 1")) }
        assertFalse("1 feed 1" in target.applied)
        release.countDown()
        assertEquals(3, refresh.await().loaded)
    }

    /** The highest number of requests that were being answered at the same time. */
    private fun peak(vararg urls: String): Int {
        val active = AtomicInteger(); val peak = AtomicInteger()
        web.answer = {
            peak.accumulateAndGet(active.incrementAndGet(), ::maxOf)
            Thread.sleep(60)
            active.decrementAndGet()
            MockResponse(body = rss("x"))
        }
        assertEquals(urls.size, runBlocking { loader(Target(*urls)).refreshAll() }.loaded)
        return peak.get()
    }

    @Test fun oneRequestPerHostAtATime() = assertEquals(1, peak(*Array(4) { web.url("a", "/$it") }))
    @Test fun atMostSixRequestsAtOnce() = peak(*Array(15) { web.url("h$it") }).let { assertTrue("$it", it in 2..6) }

    /** The highest number of feeds that were being stored at the same time. */
    private fun storing(size: Int): Int {
        val feed = rss("x") + " ".repeat(size)
        web.answer = { MockResponse(body = feed) }
        val active = AtomicInteger(); val peak = AtomicInteger()
        val target = Target(*Array(4) { web.url("h$it") })
        val slow = object : LoadTarget by target {
            override suspend fun applyFeed(sourceId: Long, feed: ParsedFeed, etag: String?, lastModified: String?) {
                peak.accumulateAndGet(active.incrementAndGet(), ::maxOf)
                delay(300)
                active.decrementAndGet()
            }
        }
        assertEquals(4, runBlocking { loader(slow).refreshAll() }.loaded)
        return peak.get()
    }

    /** Several of them at once do not fit into the memory of a phone. */
    @Test fun hugeFeedsAreReadOneByOne() {
        assertEquals(1, storing(2_100_000))
        assertTrue(storing(1_000) > 1)
    }

    @Test fun retryAfterIsRespected() = runBlocking {
        web.answer = { MockResponse.Builder().code(429).addHeader("Retry-After", "60").build() }
        val target = Target(web.url("a"))
        val loader = loader(target)
        loader.refreshAll()
        assertEquals(now + 60_000, target.sources[0].notBefore)
        assertEquals(RefreshResult(0, 0), loader.refreshAll())
        now += 60_000
        loader.refreshAll()
        assertEquals(2, web.requests.size)
    }

    @Test fun pauseCountsForAllSourcesOfTheHost() = runBlocking {
        web.answer = { MockResponse.Builder().code(429).addHeader("Retry-After", "60").build() }
        val target = Target(web.url("a", "/1"), web.url("a", "/2"))
        assertEquals(RefreshResult(loaded = 0, failed = 2), loader(target).refreshAll())
        assertEquals(1, web.requests.size)
        assertEquals(setOf("1 REFUSED", "2 REFUSED", "cleanUp"), target.applied.toSet())
        assertEquals(listOf<Long?>(now + 60_000, now + 60_000), target.sources.map { it.notBefore })
    }

    @Test fun htmlWithStatus200IsNotAFeed() = runBlocking {
        web.answer = { MockResponse(body = "<html><body>Bitte anmelden</body></html>") }
        val target = Target(web.url("a"))
        loader(target).refreshAll()
        assertEquals(listOf("1 NOT_A_FEED", "cleanUp"), target.applied)
    }

    @Test fun secondRefreshJoinsTheFirst() = runBlocking {
        val release = CountDownLatch(1)
        web.answer = { release.await(10, TimeUnit.SECONDS); MockResponse(body = rss("x")) }
        val target = Target(web.url("a"), web.url("b"))
        val loader = loader(target)
        val first = async { loader.refreshAll() }
        until { web.requests.size == 2 }
        assertTrue(loader.running.value)
        val second = async { loader.refreshAll() }
        val single = async { loader.refresh(1) }
        delay(100)
        release.countDown()
        assertEquals(first.await(), second.await())
        single.await()
        assertEquals(2, web.requests.size)
        assertEquals(1, target.applied.count { it == "cleanUp" })
        until { !loader.running.value }
    }

    @Test fun noNewRequestWhileTheAppIsClosed() = runBlocking {
        val release = CountDownLatch(1)
        web.answer = { release.await(10, TimeUnit.SECONDS); MockResponse(body = rss("x")) }
        val target = Target(*Array(4) { web.url("a", "/$it") })
        val loader = loader(target)
        val refresh = async { loader.refreshAll() }
        until { web.requests.size == 1 }
        visible.value = false
        release.countDown()
        until { !loader.running.value }
        delay(100)
        assertEquals("only the one already on its way", 1, web.requests.size)
        assertFalse(refresh.isCompleted)
        visible.value = true
        assertEquals(RefreshResult(loaded = 4, failed = 0), refresh.await())
        assertTrue(target.applied.containsAll(List(4) { "${it + 1} feed 1" }))
    }

    @Test fun singleLoadWaitsForTheApp() = runBlocking {
        visible.value = false
        val target = Target(web.url("a"))
        val loader = loader(target)
        val single = async { loader.refresh(1) }
        delay(200)
        assertEquals(0, web.requests.size)
        visible.value = true
        single.await()
        assertEquals(listOf("1 feed 1"), target.applied)
    }

    @Test fun refreshLoadsOneSource() = runBlocking {
        val target = Target(web.url("a"), web.url("b"))
        loader(target).refresh(2)
        assertEquals(listOf("2 feed 1"), target.applied)
    }

    @Test fun sourceRemovedWhileLoading() = runBlocking {
        val target = Target(web.url("a"))
        val loader = loader(target)
        web.answer = { target.sources.clear(); MockResponse(body = rss("x")) }
        loader.refreshAll()
        loader.refresh(1)
        assertEquals(1, web.requests.size)
    }

    @Test fun cleanUpRunsOncePerRefresh() = runBlocking {
        val target = Target(web.url("a"), web.url("b"))
        val loader = loader(target)
        loader.refreshAll(); loader.refreshAll()
        assertEquals(2, target.applied.count { it == "cleanUp" })
    }

    @Test fun policy() {
        val policy = RefreshPolicy { now }
        assertTrue(policy.onForeground())
        assertTrue("nothing loaded yet", policy.onForeground())
        policy.onRefreshed()
        now += 599_000
        assertFalse(policy.onForeground())
        now += 1_000
        assertTrue(policy.onForeground())
    }
}
