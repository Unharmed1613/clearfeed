package eu.clearfeed.app.core.opml

import eu.clearfeed.app.sources.Catalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpmlTest {
    private fun list(outlines: String) = Opml.read("<opml version=\"2.0\"><body>$outlines</body></opml>".toByteArray())!!
    private fun outline(url: String, attributes: String = "text=\"X\"") = "<outline $attributes xmlUrl=\"$url\"/>"
    private fun urls(outlines: String) = list(outlines).feeds.map { it.feedUrl }

    @Test fun readsFeedlyStyleFolders() {
        val read = Opml.read(javaClass.getResource("/opml/folders.opml")!!.readBytes())!!
        assertEquals(
            listOf(
                OpmlFeed("https://kueste.example/feed", "https://kueste.example/", "Küstenpost"),
                OpmlFeed("https://tief.example/rss?a=1&b=2", null, "Tief & tiefer"),
                OpmlFeed("https://frei.example/atom.xml", "https://frei.example/", "Ohne Ordner"),
            ),
            read.feeds,
        )
        assertEquals(0, read.unusable)
    }

    @Test fun nameFallsBackToTextThenHost() {
        val url = "https://www.a.example/feed"
        assertEquals("Titel", list(outline(url, "title=\"Titel\" text=\"Text\"")).feeds.single().name)
        assertEquals("Text", list(outline(url, "title=\" \" text=\" Text \"")).feeds.single().name)
        assertEquals("a.example", list(outline(url, "")).feeds.single().name)
    }

    @Test fun httpBecomesHttps() {
        assertEquals(listOf("https://a.example/feed", "https://b.example/feed"), urls(outline("http://a.example/feed") + outline("HTTP://b.example/feed")))
        assertEquals(listOf("https://c.example/feed", "https://d.example:8080/feed"), urls(outline("http://c.example:80/feed") + outline("http://d.example:8080/feed")))
    }

    @Test fun attributeNamesInAnyCase() {
        assertEquals("https://a.example/feed", list("<outline TEXT=\"A\" xmlurl=\"https://a.example/feed\"/>").feeds.single().feedUrl)
    }

    @Test fun unusableAreCounted() {
        val read = list(outline("https://a.example/feed") + outline("ftp://a.example/feed") + outline("") + outline("javascript:alert(1)") + "<outline text=\"Leer\"/>")
        assertEquals(1, read.feeds.size)
        assertEquals(4, read.unusable)
    }

    @Test fun duplicatesCountOnce() {
        val read = list(outline("https://a.example/feed") + outline("http://a.example/feed") + outline("https://A.example/feed"))
        assertEquals(1, read.feeds.size)
        assertEquals(0, read.unusable)
    }

    @Test fun brokenXmlKeepsWhatIsReadable() {
        val broken = "<opml><body><outline text=\"A & B\" xmlUrl=\"https://a.example/feed\"/><outline text=\"C\"><outline xmlUrl=\"https://c.example/feed\"></bod"
        assertEquals(listOf("https://a.example/feed", "https://c.example/feed"), Opml.read(broken.toByteArray())!!.feeds.map { it.feedUrl })
    }

    @Test fun otherFilesAreNoList() {
        assertNull(Opml.read(ByteArray(0)))
        assertNull(Opml.read("<rss><channel><title>A</title><item><title>opml</title></item></channel></rss>".toByteArray()))
        assertNull(Opml.read("<html><body>opml</body></html>".toByteArray()))
        assertNull(Opml.read(byteArrayOf(-1, -40, -1, -32) + ByteArray(5_000) { (it * 31).toByte() }))
    }

    @Test fun writtenListReadsBackTheSame() {
        val feeds = listOf(
            OpmlFeed("https://a.example/feed?x=1&y=2", "https://a.example/", "A & B <c> \"d\" 'e'"),
            OpmlFeed("https://b.example/", null, "Zug 🚂 nach Köln &amp; zurück"),
        ) + Catalog.feeds.map { OpmlFeed(it.feedUrl, it.siteUrl, it.name) }
        val text = Opml.write(feeds)
        assertTrue(text.startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"2.0\">"))
        assertEquals(OpmlList(feeds, 0), Opml.read(text.toByteArray()))
    }

    /** A name that is not allowed in XML must not make the whole list unreadable for other apps. */
    @Test fun controlCharactersAreLeftOut() {
        val text = Opml.write(listOf(OpmlFeed("https://a.example/feed", null, "A\u0000\u0008\nB")))
        assertTrue(text.none { it < ' ' && it != '\n' })
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(text.byteInputStream())
        assertEquals("A B", Opml.read(text.toByteArray())!!.feeds.single().name)
    }

    @Test fun externalEntityNotResolved() {
        val file = kotlin.io.path.createTempFile().toFile().apply { writeText("geheim"); deleteOnExit() }
        val read = Opml.read("""<!DOCTYPE opml [<!ENTITY e SYSTEM "${file.toURI()}">]><opml><body><outline text="&e;" xmlUrl="https://a.example/feed"/></body></opml>""".toByteArray())!!
        assertTrue(read.feeds.none { "geheim" in it.name })
    }

    @Test fun deepAndLongFile() {
        assertEquals(1, Opml.read(("<opml><body>" + "<outline text='x'>".repeat(40_000) + outline("https://a.example/feed")).toByteArray())!!.feeds.size)
    }
}
