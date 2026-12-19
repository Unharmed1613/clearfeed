package eu.clearfeed.app.sources

import eu.clearfeed.app.net.TestWeb
import eu.clearfeed.app.net.rss
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class FeedFinderTest {
    private val web = TestWeb()
    private val now = Instant.parse("2026-12-19T20:00:00Z")
    private val golem = CatalogFeed("Golem", "golem.test", web.url("rss", "/golem"), "https://golem.test/", CatalogGroup.TECH)
    private val finder = FeedFinder(web.http, catalog = { host -> golem.takeIf { it.host == host } }) { now.toEpochMilli() }
    private fun find(input: String) = runBlocking { finder.find(input) }
    private fun page(vararg links: String) = MockResponse(body = "<!doctype html><html><head><title>S</title>${links.joinToString("")}</head><body></body></html>")
    private fun link(href: String, title: String = "Feed", type: String = "rss") = """<link rel="alternate" type="application/$type+xml" title="$title" href="$href">"""
    private fun serve(vararg pages: Pair<String, MockResponse>) { web.answer = { request -> pages.toMap()[request.url.encodedPath] ?: MockResponse(code = 404) } }
    private fun kind(result: FindResult) = (result as FindResult.Problem).kind

    @After fun close() = web.close()

    @Test fun siteAddressUsesCatalog() {
        serve("/golem" to MockResponse(body = rss("a")))
        for (input in listOf("golem.test", "https://www.golem.test/")) {
            val preview = (find(input) as FindResult.Found).preview
            assertEquals(golem.feedUrl, preview.feedUrl)
            assertEquals("Golem", preview.title)
        }
        assertEquals(setOf("rss.test"), web.requests.map { it.url.host }.toSet())
    }

    @Test fun addressWithPathIsNotReplacedByCatalog() {
        serve("/eigener" to MockResponse(body = rss("a")))
        val url = web.url("golem", "/eigener")
        assertEquals(url, (find(url) as FindResult.Found).preview.feedUrl)
    }

    @Test fun feedAddressIsTakenDirectly() {
        serve("/feed" to MockResponse(body = rss("a")))
        val preview = (find(web.url("a", "/feed")) as FindResult.Found).preview
        assertEquals(web.url("a", "/feed"), preview.feedUrl)
        assertEquals("Feed", preview.title)
        assertEquals(1, web.requests.size)
    }

    @Test fun findsFeedInPage() {
        serve("/" to page(link("/rss.xml")), "/rss.xml" to MockResponse(body = rss("a")))
        assertEquals(web.url("a", "/rss.xml"), (find(web.url("a")) as FindResult.Found).preview.feedUrl)
    }

    @Test fun unencryptedFeedLinkIsTriedWithHttps() {
        serve("/" to page(link("http://b.test/rss.xml"), link("http://b.test/zwei.xml", "Zwei")))
        assertEquals(listOf("https://b.test/rss.xml", "https://b.test/zwei.xml"), (find(web.url("a")) as FindResult.Choice).feeds.map { it.url })
    }

    @Test fun commentFeedsAreLeftOut() {
        serve(
            "/" to page(link("/feed/", "S » Feed"), link("/comments/feed/", "S » weitere"), link("/k", "S » Kommentar-Feed"), link("/c", "S » Comments Feed")),
            "/feed/" to MockResponse(body = rss("a")),
        )
        assertEquals(web.url("a", "/feed/"), (find(web.url("a")) as FindResult.Found).preview.feedUrl)
    }

    @Test fun severalFeedsAreAChoice() {
        serve("/" to page(link("/atom", "Alles Atom", "atom"), link("/rss", "Alles RSS"), link("/sport", "Sport"), link("/sport", "Sport")))
        assertEquals(
            listOf(FeedLink(web.url("a", "/rss"), "Alles RSS"), FeedLink(web.url("a", "/sport"), "Sport")),
            (find(web.url("a")) as FindResult.Choice).feeds,
        )
    }

    @Test fun noFeed() {
        serve("/" to page(), "/tot" to page(link("/weg")))
        for (path in listOf("/", "/tot", "/gibt-es-nicht")) assertEquals(path, FindResult.Problem.Kind.NO_FEED, kind(find(web.url("a", path))))
    }

    @Test fun refused() { serve("/" to MockResponse(code = 403)); assertEquals(FindResult.Problem.Kind.REFUSED, kind(find(web.url("a")))) }
    @Test fun offline() = assertEquals(FindResult.Problem.Kind.OFFLINE, kind(find("gibt-es-nicht.invalid")))
    @Test fun otherProblems() { serve("/" to MockResponse(code = 500)); assertEquals(FindResult.Problem.Kind.OTHER, kind(find(web.url("a")))) }
    @Test fun badAddresses() {
        assertEquals(FindResult.Problem.Kind.INVALID_ADDRESS, kind(find("hallo welt")))
        assertEquals(FindResult.Problem.Kind.HTTP_ONLY, kind(find("http://a.test")))
        assertTrue(web.requests.isEmpty())
    }

    private fun dated(vararg items: Pair<String, String>) = MockResponse(
        body = "<rss><channel><title>F</title>" + items.joinToString("") { "<item><title>${it.first}</title><guid>${it.first}</guid><dc:date>${it.second}</dc:date></item>" } + "</channel></rss>",
    )
    private fun preview(response: MockResponse): FeedPreview { serve("/f" to response); return (find(web.url("a", "/f")) as FindResult.Found).preview }

    @Test fun previewShowsThreeNewest() {
        val preview = preview(dated("alt" to "2026-12-01", "a" to "2026-12-19", "b" to "2026-12-18", "c" to "2026-12-17"))
        assertEquals(listOf("a", "b", "c"), preview.newest)
        assertEquals(4, preview.feed.items.size)
    }

    @Test fun outdatedAfterSixMonths() {
        assertEquals(Instant.parse("2024-04-02T00:00:00Z"), preview(dated("x" to "2024-03-01", "y" to "2024-04-02")).outdatedSince)
        assertNull(preview(dated("x" to "2026-07-19")).outdatedSince)
        assertNull(preview(MockResponse(body = rss("ohne Datum"))).outdatedSince)
    }
}
