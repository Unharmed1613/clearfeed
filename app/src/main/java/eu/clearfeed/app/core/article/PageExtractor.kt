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

    /** Parts that belong to the page and not to the article. */
    private val clutterTags = setOf("aside", "footer", "h1")
    private val clutterWords = setOf(
        "share", "social", "related", "recommendation", "newsletter", "comments", "breadcrumb", "advert", "advertisement", "ad",
        "promo", "paywall", "cookie", "consent", "player",
    )
    private val wordEnd = Regex("""[-_\s]+""")
    private val whitespace = Regex("""\s+""")
    private const val ARTICLE_BODY = "[itemprop=articleBody]"

    /** Null if there is none. */
    fun extract(page: ByteArray, charset: String?, url: String): PageText? {
        val document = Jsoup.parse(page.inputStream(), charset, url)
        document.outputSettings().prettyPrint(false)
        val limited = isPaid(document)
        removeClutter(document.body())
        val article = find(document.body()) ?: return null
        removeLinkLists(article)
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
        val kept = body.select(ARTICLE_BODY).flatMapTo(mutableSetOf<Node>()) { it.parents() + it }
        body.allElements.filter { it !== body && it !in kept && isClutter(it) }.forEach { it.remove() }
    }

    private fun isClutter(element: Element): Boolean {
        val name = element.normalName()
        if (element.isNeverShown() || name in clutterTags) return true
        if (name == "article" || name == "main") return false
        return "${element.className()} ${element.id()}".lowercase().split(wordEnd).any { it in clutterWords }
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

    /** "Read more" and the like: short, and mostly links. */
    private fun removeLinkLists(article: Element) = article.select("ul, ol, p").filter { it !== article }.forEach { element ->
        val length = element.text().length
        if (length < 200 && element.select("a").sumOf { it.text().length } * 2 > length) element.remove()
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
