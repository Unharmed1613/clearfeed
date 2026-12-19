package eu.clearfeed.app.core.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class FeedParserTest {
    private fun file(name: String) = javaClass.getResourceAsStream("/feeds/$name")!!.readBytes()
    private fun parse(xml: String, url: String = "https://a.example/feed/") = FeedParser.parse(xml.toByteArray(), null, url)
    private fun item(xml: String) = parse("<rss><channel><title>A</title><item>$xml</item></channel></rss>")!!.items.single()

    @Test fun readsRss() {
        val feed = FeedParser.parse(file("rss.xml"), "utf-8", "https://beispiel.de/feed.xml")!!
        assertEquals("Küstenpost", feed.title)
        assertEquals("https://beispiel.de/", feed.siteUrl)
        assertEquals(listOf("kp-1", "kp-2"), feed.items.map { it.key })
        assertEquals(listOf("Der Leuchtturm bleibt an", "Fähren fahren öfter"), feed.items.map { it.title })
        assertEquals(Instant.parse("2026-12-19T11:56:33Z"), feed.items[0].publishedAt)
        assertEquals("<p>Er leuchtet weiter.</p>", feed.items[0].html)
    }

    @Test fun readsAtom() {
        val feed = FeedParser.parse(file("atom.xml"), null, "https://werkbank.example/atom.xml")!!
        assertEquals("Werkbank", feed.title)
        assertEquals("https://werkbank.example/", feed.siteUrl)
        assertEquals(listOf("https://werkbank.example/1", "https://werkbank.example/2"), feed.items.map { it.url })
        assertEquals(Instant.parse("2026-12-19T20:29:40Z"), feed.items[0].publishedAt)
        assertEquals(Instant.parse("2026-12-18T10:00:00Z"), feed.items[1].publishedAt)
        assertEquals("<p>Mit Wasserstein.</p>", feed.items[0].html)
        assertTrue(feed.items[1].html.contains("<b>stellen</b>"))
    }

    @Test fun readsRss1() {
        val feed = parse("""<rdf:RDF><channel><title>Alt</title><link>https://a.example</link></channel><item><title>Eins</title><link>https://a.example/1</link><dc:date>2026-12-19T20:00:00Z</dc:date></item></rdf:RDF>""")!!
        assertEquals("Alt", feed.title)
        assertEquals(Instant.parse("2026-12-19T20:00:00Z"), feed.items.single().publishedAt)
    }

    @Test fun duplicateNamespaceAttribute() {
        assertEquals("Ein Garten für alle", FeedParser.parse(file("duplicate-namespace.xml"), null, "https://lichtblick.example/feed/")!!.items.single().title)
    }

    @Test fun latin1Feed() {
        assertEquals("Größe zählt", FeedParser.parse(file("latin1.xml"), null, "https://t.example/rss")!!.items.single().title)
    }

    @Test fun unknownCharsetFallsBack() {
        assertEquals("Küstenpost", FeedParser.parse(file("rss.xml"), "no-such-charset", "https://beispiel.de/feed.xml")!!.title)
    }

    @Test fun prefersLongerContent() {
        val item = item("<title>T</title><link>https://a.example/1</link><description>kurz</description><content:encoded><![CDATA[<p>der ganze lange Text</p>]]></content:encoded>")
        assertEquals("<p>der ganze lange Text</p>", item.html)
    }

    @Test fun emptyDescription() {
        assertEquals("", item("<title>T</title><link>https://a.example/1</link><description></description>").html)
    }

    @Test fun titleEntitiesAndTags() {
        assertEquals("Q&A neu", item("<title>Q&amp;amp;A <b>neu</b></title><link>https://a.example/1</link>").title)
        assertEquals("Q&A neu", item("<title><![CDATA[Q&amp;A <b>neu</b>]]></title><link>https://a.example/1</link>").title)
        assertEquals("List<T> und 3 < 5", item("<title>List&lt;T&gt; und 3 &lt; 5</title><link>https://a.example/1</link>").title)
    }

    @Test fun emptyTitleUsesTeaser() {
        val words = List(30) { "Wort" }.joinToString(" ")
        val title = item("<title> </title><link>https://a.example/1</link><description>&lt;p&gt;$words&lt;/p&gt;</description>").title
        assertTrue(title, title.startsWith("Wort Wort") && title.endsWith("Wort…") && title.length <= 81)
    }

    @Test fun keyWithoutGuidIgnoresTracking() {
        val keys = listOf("a", "b").map { item("<title>T</title><link>https://a.example/1?utm_source=$it</link>").key }
        assertEquals(keys[0], keys[1])
    }

    @Test fun sameKeyTwiceIsOneItem() {
        val one = "<item><title>T</title><guid>1</guid></item>"
        assertEquals(1, parse("<rss><channel><title>A</title>$one$one</channel></rss>")!!.items.size)
    }

    @Test fun relativeLinksResolved() {
        assertEquals("https://a.example/artikel/1", item("<title>T</title><link>/artikel/1</link>").url)
        assertNull(item("<title>T</title><link>javascript:alert(1)</link>").url)
    }

    @Test fun hugeValuesAreCut() {
        val long = item("<title>${"T".repeat(3_000_000)}</title><guid>1</guid><description>${"x ".repeat(1_500_000)}</description>")
        assertEquals(500, long.title.length)
        assertTrue("${long.html.length}", long.html.length in 100_000..500_000)
        val far = item("<title>T</title><link>https://a.example/${"a".repeat(3_000_000)}</link><guid>${"g".repeat(3_000_000)}</guid>")
        assertNull(far.url)
        assertTrue(far.key.length < 1_000)
        val other = item("<title>T</title><guid>${"g".repeat(3_000_000)}h</guid>")
        assertFalse(far.key == other.key)
        assertEquals(500, parse("<rss><channel><title>${"A".repeat(3_000_000)}</title></channel></rss>")!!.title.length)
    }

    @Test fun embeddedPicturesDoNotCostTheText() {
        val picture = "&lt;img src=&quot;data:image/png;base64,${"QUJD".repeat(700_000)}&quot;&gt;"
        val html = item("<title>T</title><description>&lt;p&gt;Davor&lt;/p&gt;$picture&lt;p&gt;Danach&lt;/p&gt;</description>").html
        assertTrue(html.length < 1_000)
        assertTrue("<p>Davor</p>" in html && "<p>Danach</p>" in html)
    }

    @Test fun externalEntityNotResolved() {
        val secret = java.io.File.createTempFile("secret", ".txt").apply { writeText("GEHEIM"); deleteOnExit() }
        val xml = """<?xml version="1.0"?><!DOCTYPE rss [<!ENTITY x SYSTEM "${secret.toURI()}">]><rss><channel><title>A</title><item><title>T &x;</title><guid>1</guid></item></channel></rss>"""
        assertFalse(parse(xml).toString().contains("GEHEIM"))
    }

    @Test fun htmlPageIsNotAFeed() {
        assertNull(parse("<!DOCTYPE html><html><head><title>Anmelden</title></head><body><p>WLAN</p></body></html>"))
        assertNull(parse(""))
        assertNull(parse("{\"a\":1}"))
    }
}
