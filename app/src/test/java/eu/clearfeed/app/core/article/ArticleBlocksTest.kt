package eu.clearfeed.app.core.article

import eu.clearfeed.app.core.article.Span.Kind.BOLD
import eu.clearfeed.app.core.article.Span.Kind.CODE
import eu.clearfeed.app.core.article.Span.Kind.ITALIC
import eu.clearfeed.app.core.article.Span.Kind.LINK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleBlocksTest {
    private val base = "https://a.example/artikel/1"
    private fun blocks(html: String) = articleBlocks(html, base)
    private fun plain(text: String) = RichText(text, emptyList())
    private fun p(text: String) = Block.Paragraph(plain(text))

    @Test fun paragraphsAndHeadings() {
        assertEquals(
            listOf(p("Eins zwei"), Block.Heading(plain("Titel")), p("Drei"), p("Vier")),
            blocks("<p>Eins\n  zwei</p><h2>Titel</h2><div>Drei<div>Vier</div></div><p>&nbsp;</p>"),
        )
    }

    @Test fun lineBreaks() {
        assertEquals(listOf(p("a\nb"), p("c")), blocks("<p>a<br> b<br><br>c<br></p>"))
    }

    @Test fun nestedListKeepsDepthAndNumbers() {
        assertEquals(
            listOf(
                Block.ListItem(plain("eins"), 1, 0), Block.ListItem(plain("innen"), null, 1),
                Block.ListItem(plain("zwei"), 2, 0),
            ),
            blocks("<ol><li>eins<ul><li>innen</li></ul></li><li><p>zwei</p></li></ol>"),
        )
    }

    @Test fun inlineSpansHaveCorrectOffsets() {
        val text = (blocks("<p>a <b>b <i>c</i></b></p>").single() as Block.Paragraph).text
        assertEquals("a b c", text.text)
        assertEquals(setOf(Span(2, 5, BOLD), Span(4, 5, ITALIC)), text.spans.toSet())
    }

    @Test fun spanAcrossParagraphsIsSplit() {
        assertEquals(
            listOf(Block.Paragraph(RichText("a", listOf(Span(0, 1, BOLD)))), Block.Paragraph(RichText("bc", listOf(Span(0, 2, BOLD))))),
            blocks("<strong><p>a</p><p>bc</p></strong>"),
        )
    }

    @Test fun quoteAndCode() {
        assertEquals(
            listOf(Block.Quote(plain("Zitat")), Block.Code("a  b\n  c"), Block.Paragraph(RichText("x y", listOf(Span(2, 3, CODE))))),
            blocks("<blockquote><p>Zitat</p></blockquote><pre><code>a  b\n  c\n</code></pre><p>x <code>y</code></p>"),
        )
    }

    @Test fun scriptStyleFormRemoved() {
        assertEquals(listOf(p("Text")), blocks("<style>p{}</style><script>alert(1)</script><form>Newsletter <input></form><p>Text</p><p style='display:none'>weg</p>"))
    }

    @Test fun trackingPixelRemoved() {
        assertTrue(blocks("<img src='https://z.example/a.gif' width='1' height='1'><img src='https://z.example/b.gif' width=2><img src='https://z.example/c.gif' style='width: 1px; height:1px'>").isEmpty())
    }

    @Test fun lazyImageUsesDataSrcOrSrcset() {
        assertEquals(listOf("https://a.example/l.jpg"), images("<img src='data:image/gif;base64,R0' data-src='/l.jpg'>"))
        assertEquals(
            listOf("https://a.example/m.jpg"),
            images("<img src='/s.jpg' srcset='/s.jpg 400w, /m.jpg 1600w, /xl.jpg 3200w'>"),
        )
        assertEquals(listOf("https://a.example/a,b.jpg"), images("<img src='/s.jpg' srcset='/a,b.jpg 800w'>"))
        assertEquals(listOf("https://a.example/l.jpg"), images("<img data-src='/l.jpg'><noscript><img src='/l-full.jpg'></noscript>"))
        assertEquals(listOf("https://a.example/p.webp"), images("<picture><source srcset='/p.webp 800w'><img alt=''></picture>"))
    }
    @Test fun srcsetWithoutSpacesAfterCommas() = assertEquals(
        listOf("https://a.example/m,1.jpg"),
        images("<img srcset='/s.jpg 300w,/m,1.jpg 1200w , /l.jpg 2400w' src='/x.jpg'>"),
    )

    @Test(timeout = 2_000) fun embeddedPictureInSrcsetIsQuick() =
        assertEquals(listOf("https://a.example/b.jpg"), images("<img srcset='data:image/png;base64,${"QUJD".repeat(50_000)}' src='/b.jpg'>"))

    private fun images(html: String) = blocks(html).map { (it as Block.Image).url }

    @Test fun figureCaption() {
        assertEquals(
            listOf(Block.Image("https://a.example/b.jpg", "Boot", "Im Hafen"), p("Danach")),
            blocks("<figure><a href='/gross'><img src='/b.jpg' alt='Boot'></a><figcaption>Im <b>Hafen</b></figcaption></figure><p>Danach</p>"),
        )
    }

    @Test fun iframeBecomesLinkOut() {
        assertEquals(
            listOf(Block.LinkOut("https://www.youtube.com/watch?v=abc", "youtube.com"), Block.LinkOut("https://v.example/f.mp4", "v.example")),
            blocks("<iframe src='https://www.youtube.com/embed/abc?rel=0'></iframe><video><source src='https://v.example/f.mp4'></video>"),
        )
    }

    @Test fun onlyHttpsLinksAndImages() {
        assertTrue(images("<img src='http://a.example/a.jpg'><img src='javascript:x'><img src='data:image/png;base64,AA'>").isEmpty())
        val spans = (blocks("<p><a href='javascript:x()'>a</a> <a href='data:text/html,x'>b</a> <a href='http://c.example/'>c</a> <a href='/d'>d</a></p>").single() as Block.Paragraph).text.spans
        assertEquals(listOf(Span(4, 5, LINK, "http://c.example/"), Span(6, 7, LINK, "https://a.example/d")), spans)
    }

    @Test fun linksLoseTracking() {
        val spans = (blocks("<p><a href='https://b.example/x?utm_source=rss&amp;id=1'>b</a></p>").single() as Block.Paragraph).text.spans
        assertEquals("https://b.example/x?id=1", spans.single().href)
    }

    @Test fun tableRowsBecomeText() {
        assertEquals(listOf(p("Ort · Zeit"), p("Kiel · 8 Uhr")), blocks("<table><tr><th>Ort</th><th>Zeit</th></tr><tr><td>Kiel</td><td>8 Uhr</td></tr></table>"))
    }

    @Test fun plainTextWithoutTags() {
        assertEquals(listOf(p("Eins zwei")), blocks("Eins\nzwei"))
        assertEquals(listOf(p("Eins & so"), p("Zwei")), blocks("Eins &amp; so\n \nZwei"))
    }

    @Test fun emptyInput() {
        assertTrue(blocks("").isEmpty())
        assertTrue(blocks(" <p> </p>").isEmpty())
    }

    @Test fun extremeNestingDoesNotCrash() {
        assertTrue(blocks("<div>".repeat(20_000) + "tief").isNotEmpty())
        assertTrue(blocks("<b>".repeat(20_000) + "tief").isNotEmpty())
    }
}
