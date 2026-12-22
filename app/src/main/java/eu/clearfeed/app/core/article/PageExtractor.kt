package eu.clearfeed.app.core.article

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeVisitor
import java.util.IdentityHashMap

/** The article of a page. [limited]: the publisher marks the article as paid and delivers only a part. */
data class PageText(val html: String, val baseUrl: String, val limited: Boolean)

/** Visible characters. */
fun textLength(html: String): Int = visibleText(html).length
fun visibleText(html: String): String = Jsoup.parseBodyFragment(html).text()

/** Finds the article in the page of a stranger. */
object PageExtractor {
    private const val MAX_LENGTH = 500_000
    private const val MAX_JSON_DEPTH = 20

    /** Characters around the link of a teaser, such as a date. */
    private const val CARD_EXTRA = 40

    /** Parts that belong to the page and not to the article. */
    private val clutterTags = setOf("aside", "footer", "h1")
    private val clutterWords = setOf(
        "share", "social", "related", "recommendation", "newsletter", "comments", "breadcrumb", "advert", "advertisement", "ad",
        "promo", "paywall", "cookie", "consent", "player", "comment", "banner", "bio", "dossier", "preferred", "taglist", "sendungsbezug",
    )
    private val wordEnd = Regex("""[-_\s]+""")
    private val whitespace = Regex("""\s+""")

    /** What pages write between the lines, as a whole piece of text or as its beginning. */
    private val phrases = Regex(
        """(lesen sie auch|mehr zum thema|auch interessant|das könnte sie auch interessieren|inhaltsverzeichnis|dieses thema im programm|read more|read also|""" +
            """related (articles|stories)|view all comments|loading subscription form|zu bevorzugten quellen hinzufügen|zur datenschutzerklärung|""" +
            """externen inhalt anzeigen|empfohlener (externer|redaktioneller) inhalt)\s*[:….]*|(an dieser stelle finden sie einen externen inhalt|ich bin damit einverstanden, dass mir externe inhalte).*""",
        RegexOption.IGNORE_CASE,
    )
    private val pieces = setOf("p", "div", "span", "header", "a", "li", "h2", "h3", "h4", "h5", "h6")
    private const val ARTICLE_BODY = "[itemprop=articleBody]"

    /** Null if there is none. */
    fun extract(page: ByteArray, charset: String?, url: String): PageText? {
        val document = Jsoup.parse(page.inputStream(), charset, url)
        document.outputSettings().prettyPrint(false)
        val limited = isPaid(document)
        removeClutter(document.body())
        val article = find(document.body()) ?: return null
        removeCards(article)
        removeLinkLists(article)
        removePhrases(article)
        removeSmallerCopies(article)
        shorten(article)
        return PageText(article.html().trim(), document.baseUri(), limited)
    }

    private fun isPaid(document: Document) = document.select("script[type=application/ld+json]").any { script ->
        try {
            marksPaid(JSONTokener(script.data()).nextValue(), 0)
        } catch (_: JSONException) {
            false
        } catch (_: StackOverflowError) {
            // Android's parser follows any nesting.
            false
        }
    }

    private fun marksPaid(json: Any?, depth: Int): Boolean = when {
        depth > MAX_JSON_DEPTH -> false
        json is JSONArray -> (0 until json.length()).any { marksPaid(json.opt(it), depth + 1) }
        json is JSONObject -> isArticle(json.opt("@type")) && json.optString("isAccessibleForFree").equals("false", ignoreCase = true) ||
            marksPaid(json.opt("@graph"), depth + 1) || marksPaid(json.opt("mainEntity"), depth + 1)
        else -> false
    }

    private fun isArticle(type: Any?): Boolean = when (type) {
        is JSONArray -> (0 until type.length()).any { isArticle(type.opt(it)) }
        is String -> type.endsWith("Article") || type.endsWith("Posting") || type.endsWith("Report")
        else -> false
    }

    private fun removeClutter(body: Element) {
        // Whatever words are on the containers of the article, they are not clutter.
        val certain = body.select(ARTICLE_BODY) + listOfNotNull(body.select("article").singleOrNull())
        // Not "parents() + it": an element is also the list of everything in it.
        val kept = certain.flatMapTo(mutableSetOf<Element>()) { listOf(it) + it.parents().toList() }
        body.allElements.filter { it !== body && it !in kept && isClutter(it) }.forEach { it.remove() }
    }

    private fun isClutter(element: Element): Boolean {
        val name = element.normalName()
        if (element.isNeverShown() || name in clutterTags) return true
        if (name == "article" || name == "main") return false
        return "${element.className()} ${element.id()} ${element.attr("data-area")}".lowercase().split(wordEnd).any { it in clutterWords }
    }

    /** The element with the most text in paragraphs. Links count against it, because menus and teasers are full of them. */
    private fun find(body: Element): Element? {
        val points = points(body)
        val candidates = body.select("$ARTICLE_BODY, article, main, [role=main]") +
            body.allElements.filter { element -> element.children().count { it.normalName() == "p" } >= 3 }
        val best = candidates.maxByOrNull { points.getValue(it) }?.takeIf { points.getValue(it) > 0 } ?: return null
        // With nearly the same text the inner element has less around it. Elements come in document order, so the last one is the innermost.
        var inner = best
        for (candidate in candidates.sortedBy { it.parents().size }) {
            if (points.getValue(candidate) >= points.getValue(best) * 0.9 && candidate.parents().any { it === inner }) inner = candidate
        }
        return inner
    }

    /** For every element the characters in paragraphs outside of links, minus those in links. */
    private fun points(body: Element): Map<Element, Int> {
        val points = IdentityHashMap<Element, Int>()
        var paragraphs = 0
        var links = 0
        body.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                if (node is TextNode) {
                    val length = node.wholeText.trim().replace(whitespace, " ").length
                    val parent = node.parent() ?: return
                    if (links > 0) points.merge(parent, -length, Int::plus) else if (paragraphs > 0) points.merge(parent, length, Int::plus)
                } else if (node is Element) {
                    points.putIfAbsent(node, 0)
                    if (node.normalName() == "p") paragraphs++ else if (node.normalName() == "a") links++
                }
            }

            override fun tail(node: Node, depth: Int) {
                if (node !is Element) return
                if (node.normalName() == "p") paragraphs-- else if (node.normalName() == "a") links--
                if (node !== body) node.parent()?.let { points.merge(it, points.getValue(node), Int::plus) }
            }
        })
        return points
    }

    /** Teasers for other articles: a link around a headline or paragraph, with everything that belongs to it, like a picture beside the link. */
    private fun removeCards(article: Element) = article.select("a:has(h1, h2, h3, h4, h5, h6, p)").filter { it.hasText() }.forEach { link ->
        val most = link.text().length + CARD_EXTRA
        var card = link
        while (true) {
            val around = card.parent() ?: break
            if (around === article || around.normalName() == "body" || around.text().length > most) break
            card = around
        }
        var left = card.parent()
        card.remove()
        // Boxes in which nothing or only their heading is left.
        while (left != null && left !== article && left.isOnlyHeading()) left = left.parent().also { left.remove() }
    }

    private fun Element.isOnlyHeading() = select("img, iframe, video, audio").isEmpty() && select("h2, h3, h4, h5, h6").sumOf { it.text().length } >= text().length

    /** "Read more" and the like: short, and mostly links. Together with the line that announces it. */
    private fun removeLinkLists(article: Element) = article.select("ul, ol, p").filter { it !== article }.forEach { element ->
        val length = element.text().length
        if (length >= 200 || element.select("a").sumOf { it.text().length } * 2 <= length) return@forEach
        element.previousElementSibling()?.takeIf { it.text().trim().endsWith(':') && it.text().length < 80 }?.remove()
        element.remove()
    }

    private fun removePhrases(article: Element) = article.allElements.filter { it !== article && it.normalName() in pieces }.forEach { element ->
        // Only the innermost block, so that nothing else goes with it.
        if (element.children().none { it.isBlock && it.hasText() } && element.text().let { it.length < 400 && phrases.matches(it.trim()) }) element.remove()
    }

    /** Some pages contain a picture once for every width of the screen. */
    private fun removeSmallerCopies(article: Element) = article.select("figure:not(:has(figure))").forEach { figure ->
        figure.select("img[alt]").filter { it.attr("alt").isNotBlank() }.groupBy { it.attr("alt") }.values.forEach { same -> same.drop(1).forEach { it.remove() } }
    }

    /** Leaves out everything after the last node that still fits. */
    private fun shorten(article: Element) {
        var length = 0
        val beyond = mutableListOf<Node>()
        article.traverse { node, _ ->
            if (node === article) return@traverse
            // An element counts with its tags only, its content comes by itself.
            length += if (node is Element) node.shallowClone().outerHtml().length + node.normalName().length + 3 else node.outerHtml().length
            if (length > MAX_LENGTH) beyond += node
        }
        beyond.forEach { it.remove() }
    }
}
