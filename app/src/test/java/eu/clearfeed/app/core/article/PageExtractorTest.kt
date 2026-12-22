package eu.clearfeed.app.core.article

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pages are made up and only copy how real ones are built. */
class PageExtractorTest {
    private val url = "https://a.example/news/1.html"
    private fun text(name: String, length: Int = 200) = "$name " + "Wort ".repeat(length / 5)
    private fun p(name: String, length: Int = 200) = "<p>${text(name, length)}</p>"
    private fun links(name: String, count: Int) = "<ul>" + (1..count).joinToString("") { "<li><a href='/$it'>$name $it und noch mehr Worte</a></li>" } + "</ul>"
    private fun page(body: String, head: String = "") = "<!doctype html><html><head><title>Titel</title>$head</head><body>$body</body></html>"
    private fun extract(html: String) = PageExtractor.extract(html.toByteArray(), "UTF-8", url)
    private fun html(body: String) = extract(page(body))!!.html
    private fun assertHas(html: String, vararg words: String) = words.forEach { assertTrue("$it is missing in $html", it in html) }
    private fun assertLacks(html: String, vararg words: String) = words.forEach { assertFalse("$it is in $html", it in html) }

    @Test fun articleElement() {
        val html = html(
            "<header>${links("Menue", 20)}</header><nav>${p("Navigation")}</nav><article>${p("Eins")}${p("Zwei")}</article>" +
                "<div class='teaser'>${p("Anreisser", 80)}</div><footer>${p("Impressum")}</footer>",
        )
        assertHas(html, "Eins", "Zwei")
        assertLacks(html, "Menue", "Navigation", "Anreisser", "Impressum")
    }

    @Test fun articleBodyBeatsArticle() {
        val html = html("<article><p>Von der Redaktion</p><div itemprop='articleBody'>${p("Eins", 400)}${p("Zwei", 400)}</div><p>Stand gestern</p></article>")
        assertHas(html, "Eins", "Zwei")
        assertLacks(html, "Redaktion", "Stand gestern")
    }

    @Test fun textInDivsWithoutArticle() {
        val html = html("<div>${links("Verweis", 200)}</div><div><div id='x'>${p("Eins")}${p("Zwei")}${p("Drei")}</div></div>")
        assertHas(html, "Eins", "Zwei", "Drei")
        assertLacks(html, "Verweis")
    }

    @Test fun severalArticlesTakeTheLongest() {
        val teaser = "<article><h2>Teaser</h2>${p("Teaser", 100)}</article>"
        val html = html("<main>$teaser<article>${p("Eins", 1_500)}${p("Zwei", 1_500)}</article>$teaser</main>")
        assertHas(html, "Eins", "Zwei")
        assertLacks(html, "Teaser")
    }

    @Test fun shareAndRelatedAreGone() {
        val html = html(
            "<article>${p("Eins")}<div class='c-share_bar'>Teilen</div><aside>${p("Kasten")}</aside><div id='related'>${p("Auchinteressant")}</div>" +
                "<section class='box newsletter'>${p("Abonnieren")}</section><ul><li><a href='/x'>Mehr zum Thema</a></li></ul>" +
                "<p><a href='/y'>Lesen Sie auch dies</a></p>${p("Zwei")}<p>Satz mit <a href='/z'>Beleg</a> und weiterem Text dahinter.</p></article>",
        )
        assertHas(html, "Eins", "Zwei", "Beleg")
        assertLacks(html, "Teilen", "Kasten", "Auchinteressant", "Abonnieren", "Mehr zum Thema", "Lesen Sie auch")
    }

    @Test fun wordsInsideWordsStay() {
        val html = html("<article><div class='header-shadow'>${p("Schatten")}</div><div class='download'>${p("Laden")}</div><div class='col-ad'>${p("Reklame")}</div></article>")
        assertHas(html, "Schatten", "Laden")
        assertLacks(html, "Reklame")
    }

    /** Publishers put all kinds of words on the containers of a whole page. */
    @Test fun containersOfTheArticleStay() {
        val html = extract("<html class='no-ad'><body class='has-share cookie'><main class='promo'><article id='social'>${p("Eins")}</article></main></body></html>")!!.html
        assertHas(html, "Eins")
        assertHas(html("<div class='with-share'><div itemprop='articleBody' class='paywall'>${p("Zwei")}</div></div>"), "Zwei")
    }

    @Test fun picturesWithCaptionsStay() {
        val html = html("<article>${p("Eins")}<figure><img src='/b.jpg' alt='Boot'><figcaption>Ein Boot</figcaption></figure>${p("Zwei")}<p><a href='/gross.jpg'><img src='/c.jpg'></a></p></article>")
        val images = articleBlocks(html, url).filterIsInstance<Block.Image>()
        assertEquals(listOf("https://a.example/b.jpg" to "Ein Boot", "https://a.example/c.jpg" to null), images.map { it.url to it.caption })
    }

    @Test fun headlineIsNotRepeated() {
        val html = html("<article><h1>Schlagzeile</h1>${p("Eins")}<h2>Zwischentitel</h2>${p("Zwei")}</article>")
        assertHas(html, "Zwischentitel")
        assertLacks(html, "Schlagzeile")
    }

    private fun paid(json: String) = extract(page("<article>${p("Eins")}</article>", "<script type='application/ld+json'>$json</script>"))!!.limited

    @Test fun paidArticle() {
        assertTrue(paid("""{"@type":"NewsArticle","isAccessibleForFree":false}"""))
        assertTrue(paid("""{"@type":["NewsArticle","Thing"],"isAccessibleForFree":"False"}"""))
        assertTrue(paid("""{"@context":"https://schema.org","@graph":[{"@type":"WebSite"},{"@type":"Article","isAccessibleForFree":"false"}]}"""))
        assertTrue(paid("""[{"@type":"Organization"},{"@type":"BlogPosting","isAccessibleForFree":false}]"""))
        assertFalse(paid("""{"@type":"NewsArticle","isAccessibleForFree":true}"""))
        assertFalse(paid("""{"@type":"NewsArticle"}"""))
        // Something else on the page costs money.
        assertFalse(paid("""[{"@type":"NewsArticle"},{"@type":"Product","isAccessibleForFree":false}]"""))
    }

    @Test fun brokenJsonLd() {
        for (json in listOf("{\"@type\":\"NewsArticle\",", "", "nur Text", "[".repeat(200_000), "[null, 3]")) assertFalse(json.take(30), paid(json))
    }

    @Test fun charsetFromMetaTag() {
        val bytes = "<html><head><meta charset='iso-8859-1'></head><body><article>${p("Größe")}</article></body></html>".toByteArray(Charsets.ISO_8859_1)
        assertHas(PageExtractor.extract(bytes, null, url)!!.html, "Größe")
    }

    @Test fun pageWithoutArticle() {
        assertNull(extract(page("<nav>${links("Menue", 5)}</nav><div>${links("Verweis", 30)}</div>")))
        assertNull(extract(page("<article></article>")))
        assertNull(extract(""))
    }

    @Test fun relativeLinksUseFinalUrl() {
        val body = "<article>${p("Eins")}<p>Text mit <a href='zwei.html'>Verweis</a> darin.</p></article>"
        fun link(page: PageText) = articleBlocks(page.html, page.baseUrl).filterIsInstance<Block.Paragraph>().flatMap { it.text.spans }.single().href
        assertEquals("https://a.example/news/zwei.html", link(extract(page(body))!!))
        assertEquals("https://b.example/tief/zwei.html", link(extract(page(body, "<base href='https://b.example/tief/'>"))!!))
    }

    @Test(timeout = 5_000) fun deepAndHugePage() {
        val deep = "<div>".repeat(20_000) + p("Tief") + "</div>".repeat(20_000)
        val huge = "<div>" + p("Absatz", 1_000).repeat(9_000) + "</div>"
        val result = extract(page("<article>$deep$huge</article>"))
        assertNotNull(result)
        assertTrue("${result!!.html.length}", result.html.length in 400_000..500_000)
        assertTrue("cut inside an element", result.html.trimEnd().endsWith(">"))
    }

    @Test fun lengthCountsWhatIsSeen() {
        assertEquals(10, textLength("<p>Ein <b>Wort</b></p>\n\n<script>nein</script> <p>x</p>"))
        assertEquals(0, textLength(""))
    }
}
