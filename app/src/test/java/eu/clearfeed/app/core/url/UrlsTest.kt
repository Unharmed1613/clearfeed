package eu.clearfeed.app.core.url

import org.junit.Assert.assertEquals
import org.junit.Test

class UrlsTest {
    @Test fun normalizeInput() {
        assertEquals(InputUrl.Ok("https://tagesschau.de/"), Urls.normalizeInput("tagesschau.de"))
        assertEquals(InputUrl.Ok("https://x.de/a"), Urls.normalizeInput(" https://x.de/a "))
        assertEquals(InputUrl.Ok("https://x.de/a"), Urls.normalizeInput("feed://x.de/a"))
        assertEquals(InputUrl.HttpOnly, Urls.normalizeInput("http://x.de"))
        for (bad in listOf("hallo welt", "", "hallo", "ftp://x.de", "name@x.de", "javascript:alert(1)")) assertEquals(bad, InputUrl.Invalid, Urls.normalizeInput(bad))
    }

    @Test fun stripTracking() {
        assertEquals("https://x.de/a?id=5", Urls.stripTracking("https://x.de/a?wt_mc=rss&id=5"))
        assertEquals("https://x.de/a", Urls.stripTracking("https://x.de/a?utm_source=a&UTM_medium=b&fbclid=1&gclid=2"))
        assertEquals("https://x.de/a", Urls.stripTracking("https://x.de/a#ref=rss"))
        assertEquals("https://x.de/a?q=1#absatz", Urls.stripTracking("https://x.de/a?q=1&utm_x=2#absatz"))
        assertEquals("https://x.de/a?q=%C3%A4|b", Urls.stripTracking("https://x.de/a?q=%C3%A4|b"))
    }

    @Test fun host() {
        assertEquals("golem.de", Urls.host("https://www.Golem.de/rss"))
        assertEquals("rss.golem.de", Urls.host("https://rss.golem.de"))
    }
}
