package eu.clearfeed.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import eu.clearfeed.app.R
import eu.clearfeed.app.data.FontChoice
import eu.clearfeed.app.data.TextSize
import eu.clearfeed.app.ui.settings.ChosenTheme
import eu.clearfeed.app.ui.theme.Display
import eu.clearfeed.app.ui.theme.Plain
import eu.clearfeed.app.ui.theme.readingStyles
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReadingFontsTest {
    @get:Rule val rule = createComposeRule()
    private val data = TestStore()
    private val screens = TestScreens(data)

    @After fun close() = data.close()

    private val resolver by lazy { createFontFamilyResolver(context) }
    private fun typeface(style: TextStyle, weight: FontWeight, slant: FontStyle = FontStyle.Normal) = resolver.resolve(style.fontFamily, weight, slant).value as Typeface
    private fun paint(face: Typeface) = Paint().apply { typeface = face; textSize = 100f }
    private fun picture(face: Typeface, text: String): Bitmap = Bitmap.createBitmap(1400, 160, Bitmap.Config.ARGB_8888).also { Canvas(it).drawText(text, 10f, 115f, paint(face)) }

    private fun waitFor(text: String) = rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun layout(text: String): TextLayoutResult = mutableListOf<TextLayoutResult>().also { found ->
        val get = rule.onAllNodesWithText(text, useUnmergedTree = true).onFirst().fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        rule.runOnUiThread { get.action!!(found) }
    }.single()
    private fun family(text: String) = layout(text).layoutInput.style.fontFamily

    @Test fun interIsUnchanged() {
        val inter = readingStyles(FontChoice.INTER)
        fun values(s: TextStyle) = listOf(s.fontSize, s.lineHeight, s.fontWeight, s.letterSpacing)
        assertEquals(listOf(26.sp, 31.sp, FontWeight.Bold, (-0.025).em), values(inter.headline))
        assertEquals(values(SectionTitle), values(inter.heading))
        assertEquals(16.sp to 1.65.em, inter.body.fontSize to inter.body.lineHeight)
        assertEquals(listOf(16.sp, 21.sp, FontWeight.SemiBold, (-0.01).em), values(inter.rowTitle))
        for ((style, before) in listOf(inter.headline to Display, inter.heading to Display, inter.body to Plain, inter.rowTitle to Plain)) for (weight in listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold)) {
            val old = resolver.resolve(before, weight).value as Typeface
            assertTrue(picture(old, "Hamburgefonstiv 0123").sameAs(picture(typeface(style, weight), "Hamburgefonstiv 0123")))
        }
    }

    @Test fun everyFontLoads() {
        for (font in FontChoice.entries) readingStyles(font).run {
            for (style in listOf(headline, heading, body, rowTitle)) for (weight in listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold)) for (slant in listOf(FontStyle.Normal, FontStyle.Italic)) typeface(style, weight, slant)
        }
    }

    @Test fun fontsDiffer() {
        val text = "Hamburgefonstiv 0123"
        val widths = FontChoice.entries.associateWith { paint(typeface(readingStyles(it).body, FontWeight.Normal)).measureText(text) }
        assertEquals(widths.toString(), FontChoice.entries.size, widths.values.toSet().size)
        for (font in FontChoice.entries) {
            val body = readingStyles(font).body
            assertFalse("$font bold", picture(typeface(body, FontWeight.Normal), text).sameAs(picture(typeface(body, FontWeight.Bold), text)))
            assertFalse("$font semibold", picture(typeface(body, FontWeight.Normal), text).sameAs(picture(typeface(body, FontWeight.SemiBold), text)))
        }
    }

    /** Emphasis has to be seen: at least a fifth more ink. */
    @Test fun semiBoldStandsOut() {
        fun ink(face: Typeface) = picture(face, "Hamburgefonstiv 0123").run { IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.sumOf { (it ushr 24).toLong() } }
        for (font in FontChoice.entries) for (style in readingStyles(font).run { listOf(body, rowTitle) }) for (slant in listOf(FontStyle.Normal, FontStyle.Italic)) {
            val more = ink(typeface(style, FontWeight.SemiBold, slant)) * 100 / ink(typeface(style, FontWeight.Normal, slant)) - 100
            assertTrue("$font $slant only $more % more", more >= 20)
        }
    }

    @Test fun uprightAndItalicDiffer() {
        for (font in FontChoice.entries) {
            val body = readingStyles(font).body
            assertFalse("$font", picture(typeface(body, FontWeight.Normal), "afgk").sameAs(picture(typeface(body, FontWeight.Normal, FontStyle.Italic), "afgk")))
        }
    }

    @Test fun missingLettersComeFromThePhone() {
        for (font in listOf(FontChoice.LEXEND_DECA, FontChoice.ATKINSON)) {
            val paint = paint(typeface(readingStyles(font).body, FontWeight.Normal))
            for (letter in "Приветمرحبا") assertTrue("$font $letter", paint.hasGlyph(letter.toString()))
        }
    }

    @Test fun fontInArticleAndListButNotInButtons() {
        data.source("A", data.item("Eins", 1, "<h2>Zwischen</h2><p>Der Text.</p>"))
        runBlocking { screens.settings.setFont(FontChoice.LORA) }
        rule.setContent { ChosenTheme(screens.models.settings) { screens.Content() } }
        waitFor("Eins")
        val lora = readingStyles(FontChoice.LORA)
        assertEquals(lora.rowTitle.fontFamily, family("Eins"))
        assertEquals(Display, family(text(R.string.today)))
        rule.onNodeWithText("Eins").performClick()
        waitFor("Der Text.")
        assertEquals(lora.headline.fontFamily, family("Eins"))
        assertEquals(lora.heading.fontFamily, family("Zwischen"))
        assertEquals(lora.body.fontFamily, family("Der Text."))
        assertEquals(Plain, family(text(R.string.open_in_browser)))
    }

    /** The highest and the deepest letters of neighbouring lines, also where Android enlarges the line less than the letters. */
    @Test fun linesDoNotTouchAtAnySize() {
        val words = "Überschwängliche Ärzte jagen große Äpfel quer über Öltanks, sagt Jörg Übel. "
        val title = words.trim()
        val text = words.repeat(2).trim()
        data.source("A", data.item(title, 1, "<h2>Zwischen $title</h2><p>$text</p>"))
        var scale by mutableFloatStateOf(1f)
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) { ChosenTheme(screens.models.settings) { screens.Content() } } }
        waitFor(title)
        val touching = mutableListOf<String>()
        fun check(font: FontChoice, part: String, style: TextStyle) {
            rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(part))
            rule.waitUntil(5_000) { family(part) == style.fontFamily }
            val shown = layout(part)
            assertTrue("$part has one line", shown.lineCount > 1)
            val size = with(shown.layoutInput.density) { shown.layoutInput.style.fontSize.toPx() }
            val letters = Rect().also { paint(typeface(style, style.fontWeight ?: FontWeight.Normal)).apply { textSize = size }.getTextBounds("ÄÖÜßgjpqy", 0, 9, it) }
            val step = shown.getLineBaseline(1) - shown.getLineBaseline(0)
            if (letters.height() > step) touching += "$font ${style.fontSize} at $scale: letters ${letters.height()}, line $step"
        }
        for (large in listOf(1f, 2f)) {
            scale = large
            runBlocking { screens.settings.setTextSize(if (large == 2f) TextSize.LARGEST else TextSize.NORMAL) }
            for (font in FontChoice.entries) { runBlocking { screens.settings.setFont(font) }; check(font, title, readingStyles(font).rowTitle) }
            rule.onNodeWithText(title).performClick()
            waitFor(text(R.string.open_in_browser))
            for (font in FontChoice.entries) {
                runBlocking { screens.settings.setFont(font) }
                val styles = readingStyles(font)
                check(font, title, styles.headline)
                check(font, "Zwischen $title", styles.heading)
                check(font, text, styles.body)
            }
            rule.onNode(hasContentDescription(text(R.string.back))).performClick()
            waitFor(text(R.string.today))
        }
        assertEquals(touching.joinToString("\n"), 0, touching.size)
    }
}
