package eu.clearfeed.app.sources

import eu.clearfeed.app.core.url.Urls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    @Test fun catalogHas13UniqueHttpsFeeds() {
        assertEquals(13, Catalog.feeds.map { it.feedUrl }.toSet().size)
        assertEquals(13, Catalog.feeds.map { it.host }.toSet().size)
        for (feed in Catalog.feeds) {
            assertTrue(feed.feedUrl, feed.feedUrl.startsWith("https://"))
            assertEquals(feed.host, Urls.host(feed.siteUrl))
            assertEquals(feed, Catalog.byHost(feed.host))
        }
        assertNull(Catalog.byHost("cnn.com"))
    }

    @Test fun germanOrder() {
        val sections = Catalog.sections(german = true)
        assertEquals(listOf(CatalogGroup.NEWS, CatalogGroup.TECH, CatalogGroup.GOOD_NEWS, CatalogGroup.INTERNATIONAL), sections.map { it.first })
        assertEquals(listOf("tagesschau", "DER SPIEGEL", "DIE ZEIT", "buten un binnen"), sections[0].second.map { it.name })
        assertEquals(13, sections.sumOf { it.second.size })
    }

    @Test fun otherLanguages() {
        val sections = Catalog.sections(german = false)
        assertEquals(listOf(CatalogGroup.INTERNATIONAL, CatalogGroup.TECH), sections.map { it.first }.take(2))
        assertEquals("9to5Google", sections[1].second.first().name)
        assertEquals(13, sections.sumOf { it.second.size })
    }
}
