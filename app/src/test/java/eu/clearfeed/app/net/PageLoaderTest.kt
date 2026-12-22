package eu.clearfeed.app.net

import eu.clearfeed.app.core.article.PageText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageLoaderTest {
    private val web = TestWeb()
    private var now = 1_000_000L
    private val gate = HostGate { now }
    private val loader = PageLoader(web.http, gate) { now }

    @After fun close() = web.close()

    /** Exactly [length] visible characters. */
    private fun text(length: Int) = "Wort ".repeat(length / 5 + 1).take(length - 1) + "x"
    private fun article(length: Int, head: String = "") = "<html><head>$head</head><body><article><p>${text(length)}</p></article></body></html>"
    private fun page(body: String, type: String = "text/html; charset=utf-8") = MockResponse.Builder().body(body).setHeader("Content-Type", type).build()
    private fun moved(to: String) = MockResponse.Builder().code(302).addHeader("Location", to).build()
    private fun load(url: String = web.url("a", "/1"), feed: String = "<p>Anriss</p>") = runBlocking { loader.load(url, feed) }
    private fun failed(problem: PageProblem) = PageResult.Failed(problem)

    @Test fun wholeTextInFeed() {
        assertTrue(feedHasWholeText("<p>${text(1_500)}</p>"))
        assertFalse(feedHasWholeText("<p>${text(1_499)}</p>"))
        for (end in listOf("…", "...", "[…]", "[...]", "weiterlesen", "Read more", "<a href='/x'>Weiterlesen »</a>")) assertFalse(end, feedHasWholeText("<p>${text(2_000)} $end</p>"))
        assertFalse(feedHasWholeText(""))
    }

    @Test fun loadsArticle() {
        web.answer = { page(article(400)) }
        assertEquals(PageResult.Text(PageText("<p>${text(400)}</p>", web.url("a", "/1"), limited = false)), load())
        assertEquals("clearfeed/test", web.requests.single().headers["User-Agent"])
    }

    @Test fun consentPage() {
        web.answer = { if (it.url.encodedPath == "/1") moved("/sonstiges/zustimmung/auswahl.html?from=1") else page(article(900)) }
        assertEquals(failed(PageProblem.CONSENT), load())
        web.answer = { if (it.url.host == "a.test") moved(web.url("consent", "/x")) else page(article(900)) }
        assertEquals(failed(PageProblem.CONSENT), load())
        // An article about consent is not a consent page.
        web.answer = { if (it.url.encodedPath == "/zustimmung-im-bundestag") moved("/politik/zustimmung-im-bundestag") else page(article(900)) }
        assertTrue(load(web.url("a", "/zustimmung-im-bundestag")) is PageResult.Text)
    }

    @Test fun refused() {
        web.answer = { MockResponse.Builder().code(403).addHeader("Retry-After", "60").build() }
        assertEquals(failed(PageProblem.REFUSED), load())
        assertEquals(failed(PageProblem.REFUSED), load())
        assertEquals("paused", 1, web.requests.size)
        now += 60_000
        web.answer = { page(article(900)) }
        assertTrue(load() is PageResult.Text)
    }

    /** A page nobody foresaw must not close the app, and again at every opening. */
    @Test fun pageThatCannotBeRead() {
        web.answer = { page(article(900)) }
        for (error in listOf(IllegalStateException(), StackOverflowError(), OutOfMemoryError())) {
            val result = runBlocking { PageLoader(web.http, gate, { _, _, _ -> throw error }) { now }.load(web.url("a", "/1"), "") }
            assertEquals(failed(PageProblem.OTHER), result)
        }
    }

    @Test fun otherProblems() {
        web.answer = { MockResponse(code = 500) }
        assertEquals(failed(PageProblem.OTHER), load())
        web.answer = { MockResponse(code = 404) }
        assertEquals(failed(PageProblem.OTHER), load())
        assertEquals(failed(PageProblem.OFFLINE), load("https://gibt-es-nicht.invalid/"))
    }

    @Test fun tooLittleText() {
        web.answer = { page(article(399)) }
        assertEquals(failed(PageProblem.NO_TEXT), load())
        web.answer = { page(article(600)) }
        assertEquals("shorter than the feed", failed(PageProblem.NO_TEXT), load(feed = "<p>${text(1_400)}</p>"))
        assertTrue(load(feed = "<p>${text(599)}</p>") is PageResult.Text)
        web.answer = { page("<html><body><nav>Menü</nav></body></html>") }
        assertEquals("no article", failed(PageProblem.NO_TEXT), load())
    }

    @Test fun paidArticleKeepsLongerPart() {
        web.answer = { page(article(100, "<script type='application/ld+json'>{\"@type\":\"NewsArticle\",\"isAccessibleForFree\":false}</script>")) }
        assertEquals(PageResult.Text(PageText("<p>${text(100)}</p>", web.url("a", "/1"), limited = true)), load())
        val feed = "<p>${text(200)}</p>"
        assertEquals(PageResult.Text(PageText(feed, web.url("a", "/1"), limited = true)), load(feed = feed))
    }

    @Test fun pdfIsNotAPage() {
        web.answer = { page(article(900), "application/pdf") }
        assertEquals(failed(PageProblem.NO_TEXT), load())
        web.answer = { page(article(900), "application/xhtml+xml") }
        assertTrue(load() is PageResult.Text)
    }

    /** A film must not use up the reader's data only to be thrown away. */
    @Test fun otherFilesAreNotDownloaded() {
        web.answer = { page("x".repeat(11_000_000), "video/mp4") }
        assertEquals(failed(PageProblem.NO_TEXT), load())
    }

    @Test fun hugePageIsRefused() {
        web.answer = { page(article(3_200_000)) }
        assertEquals(failed(PageProblem.OTHER), load())
    }

    /** Short items are often complete in the feed; saying that something is missing would be wrong. */
    @Test fun pageWithTheSameTextAsTheFeed() {
        web.answer = { page(article(900)) }
        val feed = "<p>${text(901)}</p>"
        assertEquals(PageResult.Text(PageText(feed, web.url("a", "/1"), limited = false)), load(feed = feed))
        assertEquals("cut off", failed(PageProblem.NO_TEXT), load(feed = "<p>${text(905)} …</p>"))
        assertEquals("much more in the feed", failed(PageProblem.NO_TEXT), load(feed = "<p>${text(1_400)}</p>"))
    }

    @Test fun oldAddressIsUpgraded() {
        web.answer = { page(article(900)) }
        assertTrue(load(web.url("a", "/1").replace("https://", "http://")) is PageResult.Text)
        assertEquals("https", web.requests.single().url.scheme)
    }

    @Test fun redirectToHttpIsRefused() {
        web.answer = { moved(web.url("b").replace("https://", "http://")) }
        assertEquals(failed(PageProblem.OTHER), load())
        assertEquals(1, web.requests.size)
    }

    @Test fun waitsForFeedOfSameHost() = runBlocking {
        web.answer = { page(article(900)) }
        val feed = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        launch { gate.one(web.url("www.a", "/feed")) { started.complete(Unit); feed.await() } }
        started.await()
        val page = async { loader.load(web.url("a", "/1"), "") }
        delay(200)
        assertEquals(0, web.requests.size)
        feed.complete(Unit)
        assertTrue(page.await() is PageResult.Text)
    }
}
