package eu.clearfeed.app.core.opml

import eu.clearfeed.app.core.url.InputUrl
import eu.clearfeed.app.core.url.Urls
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

data class OpmlFeed(val feedUrl: String, val siteUrl: String?, val name: String)

/** [unusable] counts the entries that name no address the app can load. */
data class OpmlList(val feeds: List<OpmlFeed>, val unusable: Int)

/** The format in which feed readers hand over their sources. */
object Opml {
    private const val MAX_NAME = 200
    private val http = Regex("^http://([^/?#]*?)(:80)?(?=[/?#]|$)", RegexOption.IGNORE_CASE)
    private val blank = Regex("\\s+")

    /** Folders are left out, their feeds are not. Null if this is no such list. */
    fun read(bytes: ByteArray): OpmlList? {
        val document = Jsoup.parse(bytes.inputStream(), null, "", Parser.xmlParser())
        if (document.children().none { it.normalName() == "opml" }) return null
        val feeds = LinkedHashMap<String, OpmlFeed>()
        var unusable = 0
        for (outline in document.stream().filter { it.normalName() == "outline" }) {
            val link = outline.value("xmlUrl")
            if (link.isEmpty() && outline.childrenSize() > 0) continue
            val url = address(link)
            if (url == null) { unusable++; continue }
            val name = outline.value("title").ifEmpty { outline.value("text") }.ifEmpty { Urls.host(url) }
            feeds.putIfAbsent(url, OpmlFeed(url, address(outline.value("htmlUrl")), name.take(MAX_NAME)))
        }
        return OpmlList(feeds.values.toList(), unusable)
    }

    /** Null if the app cannot load this address. For lists that come in another format. */
    fun feed(feedUrl: String, siteUrl: String?, name: String): OpmlFeed? {
        val url = address(feedUrl.trim()) ?: return null
        return OpmlFeed(url, siteUrl?.let { address(it.trim()) }, name.replace(blank, " ").trim().ifEmpty { Urls.host(url) }.take(MAX_NAME))
    }

    fun write(feeds: List<OpmlFeed>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"2.0\">\n<head><title>clearfeed</title></head>\n<body>\n")
        for (feed in feeds) {
            val name = escape(feed.name)
            append("<outline type=\"rss\" text=\"$name\" title=\"$name\" xmlUrl=\"${escape(feed.feedUrl)}\"")
            feed.siteUrl?.let { append(" htmlUrl=\"${escape(it)}\"") }
            append("/>\n")
        }
        append("</body>\n</opml>\n")
    }

    private fun Element.value(name: String) = attributes().getIgnoreCase(name).replace(blank, " ").trim()

    /** Most old lists still say "http", while nearly every server answers to "https" by now. */
    private fun address(link: String): String? = (Urls.normalizeInput(link.replace(http, "https://$1")) as? InputUrl.Ok)?.url

    private fun escape(text: String) = buildString {
        for (c in text) when {
            c == '&' -> append("&amp;")
            c == '<' -> append("&lt;")
            c == '>' -> append("&gt;")
            c == '"' -> append("&quot;")
            c.isWhitespace() -> append(' ')
            c < ' ' || c == '\uFFFE' || c == '\uFFFF' -> Unit // not allowed in XML
            else -> append(c)
        }
    }
}
