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

    /** Teasers for other articles between the paragraphs: a link around picture, headline and text. */
    @Test fun linkedCardsAreGone() {
        val inner = "<a href='/x'><p>22.12.2026</p><h3>Andere Meldung</h3><p>${"Vorspann ".repeat(15)}</p></a>"
        val html = html(
            "<article>${p("Eins")}<div><div><img src='/karte.jpg'></div><div>$inner</div><span>mit Video</span></div>${p("Zwei")}" +
                "<h2>Lesen Sie auch</h2><section><article>$inner</article><article>$inner</article></section>" +
                "<h2><a href='/shop'>Verlinkte Zwischenzeile</a></h2><a href='/gross.jpg'><figure><img src='/bild.jpg'></figure></a>${p("Drei")}</article>",
        )
        assertHas(html, "Eins", "Zwei", "Drei", "Verlinkte Zwischenzeile", "bild.jpg")
        assertLacks(html, "Andere Meldung", "Vorspann", "karte.jpg", "mit Video", "Lesen Sie auch")
    }

    @Test fun phrasesOfThePageAreGone() {
        val html = html(
            "<article><div>Inhaltsverzeichnis</div><p>Zu bevorzugten Quellen hinzufügen</p>${p("Eins")}<h3>Empfohlener redaktioneller Inhalt</h3><div><div>Empfohlener externer Inhalt</div>" +
                "<p>An dieser Stelle finden Sie einen externen Inhalt von X.com, der den Artikel ergänzt.</p></div>" +
                "<h2>More on Pixel:</h2><ul><li><a href='/1'>Something about it</a></li></ul><p>Das Inhaltsverzeichnis ist lang.</p></article>",
        )
        assertHas(html, "Eins", "Das Inhaltsverzeichnis ist lang.")
        assertLacks(html, "<div>Inhaltsverzeichnis", "bevorzugten", "externe", "redaktioneller", "More on Pixel", "Something")
    }

    /** What only announced the teasers goes with them. */
    @Test fun headingAloneGoesWithItsCards() {
        val card = "<li><article><a href='/x'><h4>Andere Meldung</h4></a></article></li>"
        val html = html("<article>${p("Eins")}<h2>Zwischentitel</h2><section><h3>Mehr aus Bremen</h3><ul>${card.repeat(5)}</ul></section>${p("Zwei")}</article>")
        assertHas(html, "Eins", "Zwischentitel", "Zwei")
        assertLacks(html, "Andere Meldung", "Mehr aus Bremen")
    }

    @Test fun relatedByDataAttributeIsGone() {
        val html = html("<article>${p("Eins")}<section data-area='related_articles'><span>Mehr</span>${links("Verweis", 9)}</section>${p("Zwei")}</article>")
        assertHas(html, "Eins", "Zwei")
        assertLacks(html, "Verweis")
    }

    @Test fun phraseBesideAnEmptyBoxIsGone() {
        val html = html("<article>${p("Eins")}<div><div class='symbol'></div>An dieser Stelle finden Sie einen externen Inhalt von X.com.</div></article>")
        assertLacks(html, "externen")
    }

    @Test fun samePictureInTwoSizesIsShownOnce() {
        val html = html("<article>${p("Eins")}<figure><picture><img src='/b_960.jpg' alt='Boot'></picture><picture><img src='/b_520.jpg' alt='Boot'></picture></figure><figure><img src='/1.jpg' alt=''><img src='/2.jpg' alt=''></figure></article>")
        assertEquals(listOf("b_960.jpg", "1.jpg", "2.jpg"), articleBlocks(html, url).filterIsInstance<Block.Image>().map { it.url.substringAfterLast('/') })
    }

    /** Publishers put all kinds of words on the containers of a whole page. */
    @Test fun containersOfTheArticleStay() {
        val html = extract("<html class='no-ad'><body class='has-share cookie'><main class='promo'><article id='social'>${p("Eins")}</article></main></body></html>")!!.html
        assertHas(html, "Eins")
        assertHas(html("<div class='with-share'><article>${p("Drei")}</article></div>"), "Drei")
        assertHas(html("<div class='with-share'><div itemprop='articleBody' class='paywall'>${p("Zwei")}</div></div>"), "Zwei")
    }

    /** Publishers build ids and classes from headlines and categories. */
    @Test fun wordsOnHeadingsAndOnTheTextItselfStay() {
        val html = html("<article>${p("Eins")}<h2 id='h-social-media'>Social Media</h2>${p("Zwei")}</article>")
        assertHas(html, "Social Media")
        assertHas(html("<div class='post category-social-media'>${p("Eins")}${p("Zwei")}${p("Drei")}</div><nav>${links("Menue", 40)}</nav>"), "Eins", "Zwei", "Drei")
        assertHas(html("<article><div class='category-player'>${p("Eins")}${p("Zwei")}</div></article>"), "Eins", "Zwei")
        val layout = html("<div class='layout has-comments'><article><h1>Titel</h1>${p("Eins", 900)}</article></div><article><h2>Teaser</h2>${p("Anreisser", 100)}</article>")
        assertHas(layout, "Eins")
        assertLacks(layout, "Anreisser")
    }

    @Test fun commentsLongerThanTheArticleAreGone() {
        val html = html("<h1>Titel</h1><div>${p("Eins")}${p("Zwei")}${p("Drei")}<div class='comments'>${p("Meinung", 500).repeat(9)}</div></div>")
        assertHas(html, "Eins", "Zwei", "Drei")
        assertLacks(html, "Meinung")
    }

    @Test fun pageWithNothingButTeasersHasNoArticle() {
        val teaser = "<article><h3><a href='/x'>Andere Meldung</a></h3>${p("Anreisser", 150)}</article>"
        assertNull(extract(page("<h1>Seite</h1><p>Ein Satz.</p><div class='related_posts'><h1>Mehr</h1>${teaser.repeat(4)}</div>"))?.takeIf { "Anreisser" in it.html })
    }

    @Test fun paidPartIsNotShown() {
        val head = """<script type='application/ld+json'>{"@type":"NewsArticle","isAccessibleForFree":false,"hasPart":[{"@type":"WebPageElement","isAccessibleForFree":"False","cssSelector":".rest"},{"isAccessibleForFree":false,"cssSelector":"[[kaputt"},{"isAccessibleForFree":true,"cssSelector":".frei"}]}</script>"""
        val declared = extract(page("<article><div class='frei'>${p("Eins")}</div><div class='rest'>${p("Bezahlt", 900)}</div></article>", head))!!
        assertTrue(declared.limited)
        assertHas(declared.html, "Eins")
        assertLacks(declared.html, "Bezahlt")
        val worded = extract(page("<article>${p("Eins")}<div itemprop='articleBody' class='paywall'>${p("Bezahlt", 900)}</div></article>", head))!!
        assertHas(worded.html, "Eins")
        assertLacks(worded.html, "Bezahlt")
        // Nothing free at all is still a paid article.
        assertEquals(PageText("", url, limited = true), extract(page("<article class='rest'>${p("Bezahlt")}</article>", head)))
    }

    /** Page builders put every piece of text into its own box. */
    @Test fun textInSeveralBoxesIsWhole() {
        val boxes = html("<div id='seite'><div>${p("Eins").repeat(3)}</div><div>${p("Zwei").repeat(3)}</div><div>${p("Drei").repeat(4)}</div></div><div>${links("Verweis", 60)}</div>")
        assertHas(boxes, "Eins", "Zwei", "Drei")
        assertLacks(boxes, "Verweis")
        assertHas(html("<div>" + listOf("Eins", "Zwei", "Drei").joinToString("") { "<section><div><div>${p(it)}</div></div></section>" } + "</div>"), "Eins", "Zwei", "Drei")
    }

    @Test(timeout = 5_000) fun thousandsOfCards() {
        val cards = (1..8_000).joinToString("") { "<a href='/$it'><h3>Meldung $it</h3><p>Kurz.</p></a>" }
        val html = html("<article>${p("Eins", 200_000)}$cards${p("Zwei")}</article>")
        assertHas(html, "Eins", "Zwei")
        assertLacks(html, "Meldung")
    }

    @Test fun linkedSectionHeadingsStay() {
        val html = html("<article>${p("Eins")}<a name='k2'><h2>Anker</h2></a>${p("Zwei")}<a href='#k3'><h2>Sprung</h2></a>${p("Drei")}</article>")
        assertHas(html, "Anker", "Sprung")
    }

    @Test fun sentenceBeforeALinkStays() {
        val html = html("<article>${p("Eins")}<p>Der Minister schrieb auf X:</p><p><a href='https://x.example/1'>x.example/1</a></p>${p("Zwei")}</article>")
        assertHas(html, "Der Minister schrieb auf X:")
    }

    @Test fun videoInAPlayerStays() {
        val html = html("<article>${p("Eins")}<div class='video-player'><p>Video-Player</p><iframe src='https://www.youtube.com/embed/abc'></iframe></div><div class='player'>Abspielen</div></article>")
        assertEquals("https://www.youtube.com/watch?v=abc", articleBlocks(html, url).filterIsInstance<Block.LinkOut>().single().url)
        assertLacks(html, "Abspielen", "Video-Player")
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
