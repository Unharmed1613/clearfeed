package eu.clearfeed.app.core.article

import eu.clearfeed.app.core.url.Urls
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** The only things an article can consist of on screen. */
sealed interface Block {
    data class Heading(val text: RichText) : Block
    data class Paragraph(val text: RichText) : Block
    data class ListItem(val text: RichText, val number: Int?, val depth: Int) : Block
    data class Quote(val text: RichText) : Block
    data class Code(val text: String) : Block
    data class Image(val url: String, val alt: String, val caption: String?) : Block

    /** A video or embedded post, shown as a link. */
    data class LinkOut(val url: String, val label: String) : Block
}

data class RichText(val text: String, val spans: List<Span>)
data class Span(val start: Int, val end: Int, val kind: Kind, val href: String? = null) {
    enum class Kind { BOLD, ITALIC, CODE, LINK }
}

/** Turns HTML from a stranger into blocks. Unknown elements become text or disappear. */
fun articleBlocks(html: String, baseUrl: String?): List<Block> {
    val body = Jsoup.parseBodyFragment(html).body()
    if (body.childrenSize() == 0) {
        return body.wholeText().split(Regex("""\n[ \t\r]*\n""")).map { it.replace(whitespace, " ").trim() }
            .filter { it.isNotBlank() }.map { Block.Paragraph(RichText(it, emptyList())) }
    }
    return BlockBuilder(baseUrl).build(body)
}

private val whitespace = Regex("[ \t\n\r\u000C]+")
private val neverShown = setOf("script", "style", "form", "button", "input", "select", "textarea", "svg", "template", "nav", "head", "title", "meta", "link", "canvas", "math", "dialog")
private val embeds = setOf("iframe", "video", "audio", "embed", "object")
private val hiddenStyle = Regex("""display\s*:\s*none""", RegexOption.IGNORE_CASE)
private val tinyStyle = Regex("""(?:^|[;\s])(?:width|height)\s*:\s*[0-2](?:px)?\s*(?:;|$)""", RegexOption.IGNORE_CASE)

/** The size behind an address, and what follows if there is no space after the comma. */
private val srcsetSize = Regex("""(\d{1,9}(?:\.\d+)?)([wx])(?:,(.*))?""")
private const val MAX_IMAGE_WIDTH = 1600
private const val MAX_DEPTH = 150

internal fun Element.isNeverShown() = normalName() in neverShown || hasAttr("hidden") || hiddenStyle.containsMatchIn(attr("style"))

private class BlockBuilder(private val baseUrl: String?) {
    private sealed interface Container {
        data object Text : Container
        data object Heading : Container
        data object Quote : Container
        class Item(val number: Int?, val depth: Int) : Container { var used = false }
    }
    private class OpenSpan(var start: Int, val kind: Span.Kind, val href: String?)

    private val blocks = mutableListOf<Block>()
    private val text = StringBuilder()
    private val spans = mutableListOf<Span>()
    private val open = mutableListOf<OpenSpan>()
    private var container: Container = Container.Text

    fun build(body: Element): List<Block> {
        children(body, 0)
        flush()
        return blocks
    }

    private fun children(parent: Element, depth: Int) = parent.childNodes().forEach { walk(it, depth + 1) }

    private fun walk(node: Node, depth: Int) {
        if (node is TextNode) return append(node.wholeText)
        if (node !is Element) return
        // Nobody writes this deep; a hostile page must not exhaust the stack.
        if (depth > MAX_DEPTH) return append(node.text())
        val name = node.normalName()
        if (node.isNeverShown()) return
        when (name) {
            "br" -> lineBreak()
            "hr" -> flush()
            "img" -> image(node)
            "noscript" -> if (node.previousElementSibling()?.let { it.normalName() == "img" || it.selectFirst("img") != null } != true) children(node, depth)
            "figure" -> figure(node, depth)
            "pre" -> { flush(); node.wholeText().trim('\n', '\r').trimEnd().let { if (it.isNotBlank()) blocks += Block.Code(it) } }
            in embeds -> embed(node)
            "h1", "h2", "h3", "h4", "h5", "h6" -> inside(Container.Heading) { children(node, depth) }
            "blockquote" -> inside(Container.Quote) { children(node, depth) }
            "ul", "ol" -> list(node, depth)
            "table" -> table(node, depth)
            "b", "strong" -> span(Span.Kind.BOLD) { children(node, depth) }
            "i", "em", "cite" -> span(Span.Kind.ITALIC) { children(node, depth) }
            "code", "kbd", "samp", "tt" -> span(Span.Kind.CODE) { children(node, depth) }
            "a" -> {
                val href = Urls.resolve(baseUrl, node.attr("href"))?.let { Urls.stripTracking(it.toString()) }
                if (href == null) children(node, depth) else span(Span.Kind.LINK, href) { children(node, depth) }
            }
            else -> if (node.isBlock) { flush(); children(node, depth); flush() } else children(node, depth)
        }
    }

    private fun append(raw: String) {
        val part = raw.replace(whitespace, " ")
        text.append(if (text.isEmpty() || text.last() == ' ' || text.last() == '\n') part.trimStart(' ') else part)
    }

    private fun lineBreak() {
        if (text.isEmpty()) return
        while (text.endsWith(' ')) text.setLength(text.length - 1)
        if (text.endsWith('\n')) flush() else text.append('\n')
    }

    private inline fun span(kind: Span.Kind, href: String? = null, content: () -> Unit) {
        val span = OpenSpan(text.length, kind, href)
        open += span
        content()
        open.removeAt(open.lastIndex)
        close(span)
    }

    private fun close(span: OpenSpan) {
        if (text.length > span.start) spans += Span(span.start, text.length, span.kind, span.href)
    }

    private inline fun inside(inner: Container, content: () -> Unit) {
        flush()
        val outer = container
        container = inner
        content()
        flush()
        container = outer
    }

    /** Ends the current piece of text and makes a block of it. Emphasis that is still open continues in the next one. */
    private fun flush() {
        open.forEach { close(it); it.start = 0 }
        val content = text.trimEnd().toString()
        if (content.isNotBlank()) {
            val rich = RichText(content, spans.filter { it.start < content.length }.map { it.copy(end = minOf(it.end, content.length)) })
            val into = container
            blocks += when (into) {
                Container.Text -> Block.Paragraph(rich)
                Container.Heading -> Block.Heading(rich)
                Container.Quote -> Block.Quote(rich)
                // Only the first paragraph of an item carries the bullet.
                is Container.Item -> if (into.used) Block.Paragraph(rich) else Block.ListItem(rich, into.number, into.depth).also { into.used = true }
            }
        }
        text.clear()
        spans.clear()
    }

    private fun list(list: Element, depth: Int) {
        flush()
        val level = list.parents().count { it.normalName() == "ul" || it.normalName() == "ol" }
        var number = list.attr("start").toIntOrNull() ?: 1
        for (item in list.children()) {
            if (item.normalName() != "li") walk(item, depth + 1)
            else inside(Container.Item(if (list.normalName() == "ol") number++ else null, level)) { children(item, depth) }
        }
    }

    /** Tables of data become one line per row; tables used for layout are just taken apart. */
    private fun table(table: Element, depth: Int) {
        flush()
        if (table.selectFirst("img, table table, p, iframe, ul, ol") != null) return children(table, depth)
        for (row in table.select("tr")) {
            append(row.children().map { it.text() }.filter { it.isNotBlank() }.joinToString(" · "))
            flush()
        }
    }

    private fun figure(figure: Element, depth: Int) {
        flush()
        val before = blocks.size
        val caption = figure.selectFirst("figcaption")?.also { it.remove() }
        children(figure, depth)
        flush()
        val captionText = caption?.text()?.trim().orEmpty()
        if (captionText.isEmpty()) return
        val index = blocks.indexOfLast { it is Block.Image }
        if (index >= before) blocks[index] = (blocks[index] as Block.Image).copy(caption = captionText)
        else { append(captionText); flush() }
    }

    private fun image(image: Element) {
        val sizes = listOf("width", "height").mapNotNull { image.attr(it).trim().removeSuffix("px").toIntOrNull() }
        if (sizes.any { it <= 2 } || tinyStyle.containsMatchIn(image.attr("style"))) return
        val sources = if (image.parent()?.normalName() == "picture") image.parent()!!.select("source") else emptyList<Element>()
        val candidates = listOf(
            largest(image.attr("srcset")), largest(image.attr("data-srcset")),
            image.attr("data-src"), image.attr("data-lazy-src"), image.attr("data-original"), image.attr("src"),
        ) + sources.map { largest(it.attr("srcset")) ?: it.attr("srcset").trim().substringBefore(' ') }
        val url = candidates.firstNotNullOfOrNull { https(it.orEmpty()) } ?: return
        flush()
        blocks += Block.Image(url, image.attr("alt").trim(), null)
    }

    private fun largest(srcset: String): String? {
        val entries = mutableListOf<Pair<String, Double>>()
        var url = ""
        for (part in srcset.split(whitespace)) {
            val match = srcsetSize.matchEntire(part).takeIf { url.isNotEmpty() }
            if (match == null) { url = part.trimStart(','); continue }
            val (size, unit, next) = match.destructured
            entries += url to if (unit == "x") size.toDouble() * MAX_IMAGE_WIDTH / 2 else size.toDouble()
            url = next
        }
        return (entries.filter { it.second <= MAX_IMAGE_WIDTH }.maxByOrNull { it.second } ?: entries.minByOrNull { it.second })?.first
    }

    private fun embed(element: Element) {
        val address = listOf(element.attr("src"), element.attr("data-src"), element.attr("data"), element.selectFirst("source")?.attr("src").orEmpty())
            .firstNotNullOfOrNull { https(it) } ?: return
        val url = Urls.stripTracking(address)
        val youtube = Regex("""^https://(?:www\.)?youtube(?:-nocookie)?\.com/embed/([\w-]+)""").find(url)
        flush()
        val target = youtube?.let { "https://www.youtube.com/watch?v=${it.groupValues[1]}" } ?: url
        blocks += Block.LinkOut(target, Urls.host(target))
    }

    private fun https(address: String): String? = Urls.resolve(baseUrl, address)?.takeIf { it.isHttps }?.toString()
}
