package eu.clearfeed.app.net

import eu.clearfeed.app.data.LoadError
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okio.Buffer
import okio.GzipSink
import okio.buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class HttpTest {
    private val web = TestWeb()
    @After fun close() = web.close()

    private fun get(path: String = "/") = runBlocking { web.http.get(web.url("a", path)) }
    private fun response(code: Int = 200, body: String = "x", vararg headers: Pair<String, String>) =
        MockResponse.Builder().code(code).body(body).apply { headers.forEach { addHeader(it.first, it.second) } }.build()

    @Test fun sendsUserAgentAndNoCookies() {
        web.answer = { response(200, "x", "Set-Cookie" to "id=1") }
        get(); get()
        assertEquals(listOf("clearfeed/test", "clearfeed/test"), web.requests.map { it.headers["User-Agent"] })
        assertNull(web.requests[1].headers["Cookie"])
    }

    @Test fun sendsEtagAndHandles304() = runBlocking {
        web.answer = { if (it.headers["If-None-Match"] == "\"1\"") MockResponse(code = 304) else response(200, "x", "ETag" to "\"1\"", "Last-Modified" to "gestern") }
        val first = web.http.get(web.url("a")) as Fetched.Body
        assertEquals("\"1\"" to "gestern", first.etag to first.lastModified)
        assertEquals(Fetched.Unchanged, web.http.get(web.url("a"), first.etag, first.lastModified))
        assertEquals("gestern", web.requests[1].headers["If-Modified-Since"])
    }

    @Test fun readsBodyAndFollowsHttpsRedirects() {
        web.answer = { if (it.url.encodedPath == "/alt") response(301, "", "Location" to "/neu") else response(200, "x", "Content-Type" to "text/xml; charset=ISO-8859-1") }
        val body = get("/alt") as Fetched.Body
        assertEquals("x", String(body.bytes))
        assertEquals("ISO-8859-1", body.charset)
        assertEquals(web.url("a", "/neu"), body.finalUrl)
    }

    @Test fun rejectsRedirectToHttp() {
        web.answer = { response(302, "", "Location" to web.url("a", "/neu").replace("https", "http")) }
        assertTrue(get() is Fetched.Failed)
        assertEquals(1, web.requests.size)
    }

    @Test fun waitsWhileTheAppIsClosed() = runBlocking {
        web.answer = { response() }
        val visible = MutableStateFlow(false)
        val http = Http(web.client, "test", visible = visible)
        val answer = async { http.get(web.url("a")) }
        delay(200)
        assertEquals(0, web.requests.size)
        visible.value = true
        assertTrue(answer.await() is Fetched.Body)
    }

    @Test fun rejectsHttp() = runBlocking {
        assertTrue(web.http.get(web.url("a").replace("https", "http")) is Fetched.Failed)
        assertTrue(web.requests.isEmpty())
    }

    @Test fun stopsAt10MegabytesUnpacked() {
        fun gzip(megabytes: Int) = Buffer().also { out -> GzipSink(out).buffer().use { it.write(ByteArray(megabytes * 1024 * 1024)) } }
        var size = 11
        web.answer = { MockResponse.Builder().addHeader("Content-Encoding", "gzip").body(gzip(size)).build() }
        assertEquals(Fetched.Failed(LoadError.TOO_LARGE, null), get())
        size = 9
        assertEquals(9 * 1024 * 1024, (get() as Fetched.Body).bytes.size)
    }

    @Test fun mapsErrors() {
        val expected = mapOf(
            401 to LoadError.REFUSED, 403 to LoadError.REFUSED, 429 to LoadError.REFUSED,
            404 to LoadError.NOT_FOUND, 410 to LoadError.NOT_FOUND, 500 to LoadError.SERVER, 503 to LoadError.SERVER,
        )
        for ((code, error) in expected) {
            web.answer = { MockResponse(code = code) }
            assertEquals("$code", Fetched.Failed(error, null), get())
        }
        assertEquals(Fetched.Failed(LoadError.OFFLINE, null), runBlocking { web.http.get("https://gibt-es-nicht.invalid/") })
    }

    @Test fun retryAfterSecondsAndDate() {
        fun wait(code: Int, value: String): Long? { web.answer = { response(code, "", "Retry-After" to value) }; return (get() as Fetched.Failed).retryAfterMs }
        assertEquals(120_000L, wait(429, "120"))
        assertTrue(wait(503, DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now(ZoneOffset.UTC).plusHours(1)))!! in 3_500_000..3_600_000)
        assertNull(wait(503, "bald"))
        assertEquals("at most a day", 24 * 3_600_000L, wait(503, "999999999"))
    }
}
