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
import org.jsoup.select.NodeFilter.FilterResult
import org.jsoup.select.NodeTraversor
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

    /** Text of others or about something else, however long it is. */
    private val othersWords = setOf("comments", "comment", "related", "recommendation")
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
    private val headings = setOf("h2", "h3", "h4", "h5", "h6")
    private val shown = setOf("img", "iframe", "video", "audio")
    private const val ARTICLE_BODY = "[itemprop=articleBody]"

    /** Null if there is none. If the publisher marks the article as paid and gives nothing for free, the text is empty. */
    fun extract(page: ByteArray, charset: String?, url: String): PageText? {
        val document = Jsoup.parse(page.inputStream(), charset, url)
        document.outputSettings().prettyPrint(false)
        val paid = Paid().apply { read(document) }
        // Many publishers deliver the paid part and only hide it.
        paid.parts.forEach { part -> try { document.body().select(part).forEach { if (it !== document.body()) it.remove() } } catch (_: RuntimeException) { /* not a selector */ } }
        removeClutter(document.body(), paid.limited)
        val article = find(document.body()) ?: return if (paid.limited) PageText("", document.baseUri(), limited = true) else null
        removeCards(article)
        removeLinkLists(article)
        removePhrases(article)
        removeSmallerCopies(article)
        shorten(article)
        return PageText(article.html().trim(), document.baseUri(), paid.limited)
    }

    /** What the publisher tells search engines about payment: whether, and with which selectors the paid parts are found. */
    private class Paid {
        var limited = false
            private set
        val parts = mutableListOf<String>()

        fun read(document: Document) = document.select("script[type=application/ld+json]").forEach { script ->
            try {
                read(JSONTokener(script.data()).nextValue(), 0)
            } catch (_: JSONException) {
            } catch (_: StackOverflowError) {
                // Android's parser follows any nesting.
            }
        }

        private fun read(json: Any?, depth: Int) {
            if (depth > MAX_JSON_DEPTH) return
            if (json is JSONArray) for (i in 0 until json.length()) read(json.opt(i), depth + 1)
            if (json !is JSONObject) return
            if (isArticle(json.opt("@type")) && json.isPaid()) {
                limited = true
                val part = json.opt("hasPart")
                val all = if (part is JSONArray) (0 until part.length()).map(part::opt) else listOf(part)
                all.filterIsInstance<JSONObject>().filter { it.isPaid() }.mapNotNullTo(parts) { it.optString("cssSelector").ifBlank { null } }
            }
            read(json.opt("@graph"), depth + 1)
            read(json.opt("mainEntity"), depth + 1)
        }

        private fun JSONObject.isPaid() = optString("isAccessibleForFree").equals("false", ignoreCase = true)
    }

    private fun isArticle(type: Any?): Boolean = when (type) {
        is JSONArray -> (0 until type.length()).any { isArticle(type.opt(it)) }
        is String -> type.endsWith("Article") || type.endsWith("Posting") || type.endsWith("Report")
        else -> false
    }

    private fun removeClutter(body: Element, limited: Boolean) {
        // Whatever words are on the containers of the article, they are not clutter. That it is not for free is.
        val certain = body.select(ARTICLE_BODY) + listOfNotNull(body.select("article").singleOrNull())
        // Not "parents() + it": an element is also the list of everything in it.
        val kept = certain.flatMapTo(mutableSetOf<Element>()) { listOf(it) + it.parents().toList() }
        body.select("h1").singleOrNull()?.let { kept += it.parents().toList() }
        val length = points(body, link = 0)
        val most = length.getValue(body) / 2
        body.allElements.filter { element ->
            if (element === body) return@filter false
            if (element.isNeverShown() || element.normalName() in clutterTags) return@filter element !in kept
            val words = words(element)
            when {
                limited && "paywall" in words -> true
                element in kept || words.none { it in clutterWords } -> false
                "player" in words && element.selectFirst("iframe") != null -> { onlyFrames(element); false }
                words.any { it in othersWords } -> true
                // Half of all text is no side matter.
                else -> length.getValue(element) <= most
            }
        }.forEach { it.remove() }
    }

    /** The id of a headline is often made from what it says. */
    private fun words(element: Element): List<String> {
        val id = if (element.normalName() in headings) "" else element.id()
        return "${element.className()} $id ${element.attr("data-area")}".lowercase().split(wordEnd)
    }

    /** An embedded video stays, the buttons and texts around it do not. */
    private fun onlyFrames(player: Element) {
        val frames = player.select("iframe").toList()
        player.empty()
        frames.forEach { player.appendChild(it) }
    }

    /** The element with the most text in paragraphs. Links count against it, because menus and teasers are full of them. */
    private fun find(body: Element): Element? {
        val points = points(body, link = -1)
        val candidates = body.select("$ARTICLE_BODY, article, main, [role=main]").toMutableSet<Element>()
        // A page that does not say where its article is may have spread it over several boxes.
        if (candidates.none { points.getValue(it) > 0 }) {
            for (paragraph in body.select("p")) for (around in paragraph.parents()) if (around === body || !candidates.add(around)) break
        }
        val ordered = body.allElements.filter { element -> element in candidates || element.children().count { it.normalName() == "p" } >= 3 }
        val best = ordered.maxByOrNull { points.getValue(it) }?.takeIf { points.getValue(it) > 0 } ?: return null
        // With nearly the same text the inner element has less around it. Elements come in document order, so the outer one is first.
        var inner = best
        for (candidate in ordered) {
            if (points.getValue(candidate) >= points.getValue(best) * 0.9 && generateSequence(candidate.parent()) { it.parent() }.any { it === inner }) inner = candidate
        }
        return inner
    }

    /** For every element the characters in paragraphs outside of links, plus those in links times [link]. */
    private fun points(body: Element, link: Int): Map<Element, Int> {
        val points = IdentityHashMap<Element, Int>()
        var paragraphs = 0
        var links = 0
        body.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                if (node is TextNode) {
                    val length = node.wholeText.trim().replace(whitespace, " ").length
                    val parent = node.parent() ?: return
                    if (links > 0) points.merge(parent, link * length, Int::plus) else if (paragraphs > 0) points.merge(parent, length, Int::plus)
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
    private fun removeCards(article: Element) {
        val links = article.select("a[href]:has(h1, h2, h3, h4, h5, h6, p)").filter { !it.attr("href").startsWith("#") && it.hasText() }
        val boxes = mutableSetOf<Element>()
        for (link in links) {
            val most = link.text().length + CARD_EXTRA
            var card = link
            while (true) {
                val around = card.parent() ?: break
                if (around === article || around.normalName() == "body" || around.isLongerThan(most)) break
                card = around
            }
            card.parent()?.let(boxes::add)
            card.remove()
        }
        // Boxes in which nothing or only their heading is left.
        for (box in boxes) {
            var left: Element? = box
            while (left != null && left !== article && left.isOnlyHeading()) left = left.parent().also { left.remove() }
        }
    }

    /** Stops counting as soon as it is, because a page can have thousands of links in one box. */
    private fun Element.isLongerThan(most: Int): Boolean {
        var length = 0
        return NodeTraversor.filter({ node, _ ->
            if (node is TextNode) length += node.text().trim().length
            if (length > most) FilterResult.STOP else FilterResult.CONTINUE
        }, this) == FilterResult.STOP
    }

    private fun Element.isOnlyHeading() = NodeTraversor.filter({ node, _ ->
        when {
            node is TextNode && !node.isBlank || node is Element && node.normalName() in shown -> FilterResult.STOP
            node is Element && node.normalName() in headings -> FilterResult.SKIP_ENTIRELY
            else -> FilterResult.CONTINUE
        }
    }, this) != FilterResult.STOP

    /** "Read more" and the like: short, and mostly links. A list goes together with the line that announces it. */
    private fun removeLinkLists(article: Element) = article.select("ul, ol, p").filter { it !== article }.forEach { element ->
        val length = element.text().length
        if (length >= 200 || element.select("a").sumOf { it.text().length } * 2 <= length) return@forEach
        if (element.normalName() != "p") element.previousElementSibling()?.takeIf { it.text().trim().endsWith(':') && it.text().length < 80 }?.remove()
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
