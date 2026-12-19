package eu.clearfeed.app.core.feed

import eu.clearfeed.app.core.url.Urls
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import org.jsoup.parser.Tag
import java.nio.charset.Charset
import java.security.MessageDigest
import java.time.Instant

data class ParsedFeed(val title: String, val siteUrl: String?, val items: List<ParsedItem>)

/** [key] recognises the article again within its source, [html] is its content as the feed delivers it. */
data class ParsedItem(val key: String, val url: String?, val title: String, val publishedAt: Instant?, val html: String)

/** Reads RSS and Atom with jsoup's XML parser, which forgives broken XML and never resolves external entities. */
object FeedParser {
    private const val TITLE_FROM_TEASER = 80

    // One row of the database must stay below 2 MB, or it can never be read again.
    private const val MAX_TITLE = 500
    private const val MAX_ADDRESS = 4_000
    private const val MAX_KEY = 800
    private const val MAX_HTML = 500_000
    private val embeddedData = Regex("""data:[^"'\s<>)]+""")
    private val tag = Regex("""</?([A-Za-z][A-Za-z0-9]*)(\s[^<>]*)?/?>""")
    private val declaredCharset = Regex("""^\s*<\?xml[^>]*encoding\s*=\s*["']([^"']+)["']""")

    /** Null if this is not a feed. */
    fun parse(bytes: ByteArray, charset: String?, feedUrl: String): ParsedFeed? {
        val document = Jsoup.parse(decode(bytes, charset), feedUrl, Parser.xmlParser())
        val root = document.children().firstOrNull { it.name in setOf("rss", "rdf:rdf", "feed") } ?: return null
        val atom = root.name == "feed"
        val channel = if (atom) root else root.child("channel") ?: return null
        val items = if (atom) root.all("entry") else channel.all("item") + root.all("item")
        return ParsedFeed(
            title = cleanTitle(channel.child("title")),
            siteUrl = link(channel, feedUrl),
            items = items.mapNotNull { item(it, feedUrl) }.distinctBy { it.key },
        )
    }

    private fun decode(bytes: ByteArray, charset: String?): String {
        val utf8Mark = bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        val utf16Mark = bytes.size >= 2 && (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() || bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte())
        val name = when {
            utf8Mark -> "UTF-8"
            utf16Mark -> "UTF-16"
            else -> null
        }
        val declared = declaredCharset.find(String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1))?.groupValues?.get(1)
        val used = listOf(name, charset, declared).firstNotNullOfOrNull { candidate ->
            candidate?.let { runCatching { Charset.forName(it.trim()) }.getOrNull() }
        } ?: Charsets.UTF_8
        return String(bytes, used).removePrefix("\uFEFF")
    }

    private fun item(item: Element, feedUrl: String): ParsedItem? {
        val guid = (item.child("guid") ?: item.child("id"))?.wholeText()?.trim().orEmpty()
        val url = link(item, feedUrl) ?: guid.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { Urls.resolve(null, it)?.toString() }?.takeIf { it.length <= MAX_ADDRESS }
        val html = listOf("content:encoded", "content", "description", "summary").mapNotNull { item.child(it) }.map { content(it) }.maxByOrNull { it.length }.orEmpty().let(::shortened)
        val title = cleanTitle(item.child("title")).ifEmpty { teaser(html) }.ifEmpty { url.orEmpty() }
        if (title.isEmpty()) return null
        val key = when {
            guid.isNotEmpty() -> Urls.stripTracking(guid)
            url != null -> Urls.stripTracking(url)
            else -> hash(title)
        }.let { if (it.length > MAX_KEY) hash(it) else it }
        val date = listOf("pubdate", "published", "dc:date", "updated").firstNotNullOfOrNull { name -> item.child(name)?.let { FeedDates.parse(it.wholeText()) } }
        return ParsedItem(key, url, title, date, html)
    }

    /** RSS writes the address as text, Atom as an attribute with several kinds of link. */
    private fun link(parent: Element, feedUrl: String): String? {
        val links = parent.all("link")
        val address = links.firstOrNull { it.hasAttr("href") && it.attr("rel").lowercase() in setOf("", "alternate") }?.attr("href")
            ?: links.firstNotNullOfOrNull { link -> link.wholeText().trim().ifEmpty { null } }
            ?: return null
        return Urls.resolve(feedUrl, address)?.toString()?.takeIf { it.length <= MAX_ADDRESS }
    }

    private fun content(element: Element): String =
        (if (element.attr("type").lowercase() == "xhtml") element.html() else element.wholeText()).trim()

    /** Titles are plain text, but many feeds put HTML into them, sometimes escaped twice. */
    private fun cleanTitle(title: Element?): String {
        val withoutTags = title?.wholeText().orEmpty().replace(tag) { if (Tag.isKnownTag(it.groupValues[1].lowercase())) "" else it.value }
        return Parser.unescapeEntities(withoutTags, false).replace(Regex("""[\s\u00A0]+"""), " ").trim().take(MAX_TITLE)
    }

    /** Pictures written into the text are never shown, so they go first. */
    private fun shortened(html: String) = if (html.length <= MAX_HTML) html else html.replace(embeddedData, "").take(MAX_HTML)

    private fun teaser(html: String): String {
        val text = Jsoup.parse(html).text().trim()
        if (text.length <= TITLE_FROM_TEASER) return text
        val cut = text.take(TITLE_FROM_TEASER + 1).substringBeforeLast(' ').take(TITLE_FROM_TEASER)
        return cut.trimEnd(' ', ',', '.', ';', ':') + "…"
    }

    private fun hash(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private val Element.name get() = tagName().lowercase()
    private fun Element.all(name: String) = children().filter { it.name == name }
    private fun Element.child(name: String) = children().firstOrNull { it.name == name }
}
