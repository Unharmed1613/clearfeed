package eu.clearfeed.app.ui

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.view.KeyEvent
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.test.platform.app.InstrumentationRegistry
import eu.clearfeed.app.R
import eu.clearfeed.app.data.FontChoice
import eu.clearfeed.app.data.SchemeChoice
import eu.clearfeed.app.data.TextSize
import eu.clearfeed.app.data.ThemeChoice
import eu.clearfeed.app.ui.settings.ChosenTheme
import eu.clearfeed.app.ui.settings.FontList
import eu.clearfeed.app.ui.theme.ClearfeedTheme
import eu.clearfeed.app.ui.theme.label
import eu.clearfeed.app.ui.theme.readingStyles
import eu.clearfeed.app.ui.theme.schemeColors
import eu.clearfeed.app.ui.theme.sourceColor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private val Night = Color(0xFF00070D)

class SettingsScreenTest {
    @get:Rule val rule = createComposeRule()
    private val data = TestStore()
    private val screens = TestScreens(data)
    private val body = "Der Text."

    @After fun close() = data.close()

    private fun nodes(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes()
    private fun waitFor(text: String) = rule.waitUntil(5_000) { nodes(text).isNotEmpty() }
    private fun values() = runBlocking { screens.settings.values.first() }
    private fun more() = rule.onNode(hasContentDescription(text(R.string.more_options))).performClick()
    private fun openSettings() {
        waitFor(text(R.string.today))
        more()
        rule.onNodeWithText(text(R.string.settings)).performClick()
        waitFor(text(R.string.appearance))
    }
    private fun openArticle() {
        waitFor("Eins")
        rule.onNodeWithText("Eins").performClick()
        waitFor(body)
    }
    private fun layout(text: String): TextLayoutResult = mutableListOf<TextLayoutResult>().also { found ->
        val get = rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        rule.runOnUiThread { get.action!!(found) }
    }.single()
    private fun size(text: String) = layout(text).layoutInput.let { with(it.density) { it.style.fontSize.toPx() } }

    @Test fun themeIsIndependentOfThePhone() {
        data.source("A", data.item("Eins", 1))
        var surface = Color.Unspecified
        lateinit var window: Window
        rule.setContent {
            ChosenTheme(screens.models.settings) {
                surface = MaterialTheme.colorScheme.surface
                SourceSquare(0, Modifier.testTag("square"))
                window = LocalActivity.current!!.window
            }
        }
        for (dark in listOf(true, false)) {
            runBlocking { screens.settings.setTheme(if (dark) ThemeChoice.DARK else ThemeChoice.LIGHT) }
            rule.waitUntil(5_000) { surface == if (dark) Night else Color.White }
            rule.waitForIdle()
            val square = rule.onNodeWithTag("square").captureToImage().toPixelMap()
            assertEquals(sourceColor(0, dark), square[square.width / 2, square.height / 2])
            rule.waitUntil(5_000) { WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars == !dark }
        }
    }

    @Test fun themeChangesAtOnceAndStaysOnScreen() {
        data.source("A", data.item("Eins", 1))
        var surface = Color.Unspecified
        rule.setContent { ChosenTheme(screens.models.settings) { surface = MaterialTheme.colorScheme.surface; screens.Content() } }
        openSettings()
        rule.onNodeWithText(text(R.string.theme_dark)).performClick()
        rule.waitUntil(5_000) { surface == Night }
        rule.onNodeWithText(text(R.string.theme_dark)).assertIsSelected()
        rule.onNodeWithText(text(R.string.theme_light)).performClick()
        rule.waitUntil(5_000) { surface == Color.White }
        waitFor(text(R.string.appearance))
        assertEquals(ThemeChoice.LIGHT, values().theme)
    }

    @Test fun schemeReachesWindowAndArticle() {
        data.source("A", data.item("Eins", 1, "<p>$body</p>"))
        runBlocking { screens.settings.setTheme(ThemeChoice.DARK); screens.settings.setScheme(SchemeChoice.SAND) }
        var surface = Color.Unspecified
        lateinit var window: Window
        rule.setContent { ChosenTheme(screens.models.settings) { surface = MaterialTheme.colorScheme.surface; window = LocalActivity.current!!.window; screens.Content() } }
        openArticle()
        val sand = schemeColors(SchemeChoice.SAND, dark = true)
        assertEquals(sand.material.surface, surface)
        assertEquals(sand.ink, layout(body).layoutInput.style.color)
        rule.runOnUiThread {
            assertEquals(surface.toArgb(), (window.decorView.background as ColorDrawable).color)
            assertFalse(WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars)
        }
        // Also when only the scheme changes.
        runBlocking { screens.settings.setScheme(SchemeChoice.SAGE) }
        rule.waitUntil(5_000) { surface == schemeColors(SchemeChoice.SAGE, dark = true).material.surface }
        rule.runOnIdle { assertEquals(surface.toArgb(), (window.decorView.background as ColorDrawable).color) }
    }

    @Test fun firstPictureHasTheChosenScheme() {
        data.source("A", data.item("Eins", 1))
        runBlocking { screens.settings.setTheme(ThemeChoice.DARK); screens.settings.setScheme(SchemeChoice.SAND) }
        val seen = mutableSetOf<Color>()
        rule.setContent { ChosenTheme(screens.models.settings) { seen += MaterialTheme.colorScheme.surface; screens.Content() } }
        waitFor("Eins")
        assertEquals(setOf(Color(0xFF221D17)), seen)
    }

    /** Yellow would not be readable as text. */
    @Test fun mainButtonIsYellowAndLinksAreNot() {
        data.source("A", data.item("Eins", 1, "<p>Der <a href=\"https://b.example/\">Link</a></p>"))
        runBlocking { screens.settings.setTheme(ThemeChoice.LIGHT); screens.settings.setScheme(SchemeChoice.PEAR) }
        rule.setContent { ChosenTheme(screens.models.settings) { screens.Content() } }
        waitFor("Eins")
        rule.onNodeWithText("Eins").performClick()
        waitFor("Der Link")
        val button = rule.onNodeWithText(text(R.string.open_in_browser)).captureToImage().toPixelMap()
        assertEquals(Color(0xFFF2C12E), button[button.height / 2, button.height / 4])
        val link = layout("Der Link").layoutInput.text.let { it.getLinkAnnotations(0, it.length) }.single().item
        assertEquals(Color(0xFF7A5C00), link.styles!!.style!!.color)
    }

    private fun scrollTo(text: String) = rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
    private fun family(text: String) = layout(text).layoutInput.style.fontFamily
    /** A small phone with everything at double size. */
    private fun showLargeOnSmallPhone() = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
            Box(Modifier.requiredSize(360.dp, 640.dp)) { ChosenTheme(screens.models.settings) { screens.Content() } }
        }
    }

    @Test fun schemeChangesAtOnce() {
        data.source("A", data.item("Eins", 1))
        runBlocking { screens.settings.setTheme(ThemeChoice.LIGHT) }
        var primary = Color.Unspecified
        var surface = Color.Unspecified
        rule.setContent { ChosenTheme(screens.models.settings) { primary = MaterialTheme.colorScheme.primary; surface = MaterialTheme.colorScheme.surface; screens.Content() } }
        openSettings()
        scrollTo(text(R.string.scheme_sage))
        rule.onNodeWithText(text(R.string.scheme_sage)).performClick()
        rule.waitUntil(5_000) { primary == Color(0xFF48705B) }
        assertEquals(Color.White, surface)
        rule.onNodeWithText(text(R.string.scheme_sage)).assertIsSelected()
        assertEquals(SchemeChoice.SAGE, values().scheme)
    }

    @Test fun fontChangesSampleAndArticle() {
        data.source("A", data.item("Eins", 1, "<p>$body</p>"))
        rule.setContent { ChosenTheme(screens.models.settings) { screens.Content() } }
        openSettings()
        scrollTo(text(R.string.font))
        rule.onNodeWithText(text(R.string.font)).performClick()
        waitFor("Lora")
        rule.onNodeWithText("Lora").performClick()
        val lora = readingStyles(FontChoice.LORA).body.fontFamily
        rule.waitUntil(5_000) { nodes(text(R.string.cancel)).isEmpty() && values().font == FontChoice.LORA }
        scrollTo(text(R.string.text_sample))
        rule.waitUntil(5_000) { family(text(R.string.text_sample)) == lora }
        rule.onNode(hasContentDescription(text(R.string.back))).performClick()
        openArticle()
        assertEquals(lora, family(body))
    }

    @Test fun fontDialogCancels() {
        data.source("A", data.item("Eins", 1))
        rule.setContent { ChosenTheme(screens.models.settings) { screens.Content() } }
        openSettings()
        scrollTo(text(R.string.font))
        rule.onNodeWithText(text(R.string.font)).performClick()
        waitFor("Lora")
        rule.onNodeWithText(text(R.string.cancel)).performClick()
        rule.waitUntil(5_000) { nodes("Lora").isEmpty() }
        rule.onNodeWithText(text(R.string.font)).performClick()
        waitFor("Lora")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        rule.waitUntil(5_000) { nodes("Lora").isEmpty() }
        assertEquals(FontChoice.INTER, values().font)
    }

    /** A line may only end between words. */
    private fun assertWordsWhole(name: String, shown: TextLayoutResult) {
        for (line in 0 until shown.lineCount - 1) assertTrue("$name breaks at ${shown.getLineEnd(line)}", name[shown.getLineEnd(line) - 1] in " -")
    }

    /** The list by itself, because a dialog takes its size from the phone. As wide as the dialog leaves it on a small phone. */
    @Test fun everyFontCanBeReachedAt200Percent() {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                Box(Modifier.requiredSize(264.dp, 300.dp)) { ClearfeedTheme { FontList(FontChoice.INTER) {} } }
            }
        }
        for (font in FontChoice.entries) {
            rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(font.label))
            rule.onNode(hasText(font.label) and isSelectable()).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            assertWordsWhole(font.label, layout(font.label))
        }
    }

    @Test fun schemeRowsFitAt200Percent() {
        data.source("A", data.item("Eins", 1))
        showLargeOnSmallPhone()
        openSettings()
        for (name in listOf(R.string.scheme_blue, R.string.scheme_graphite, R.string.scheme_oled, R.string.scheme_sage, R.string.scheme_sand, R.string.scheme_pear)) {
            scrollTo(text(name))
            rule.onNodeWithText(text(name)).assertHeightIsAtLeast(48.dp)
            assertWordsWhole(text(name), layout(text(name)))
        }
    }

    @Test fun fullStorageKeepsTheOldScheme() {
        data.source("A", data.item("Eins", 1))
        rule.setContent { ChosenTheme(screens.models.settings) { screens.Content() } }
        openSettings()
        screens.preferences.full = true
        scrollTo(text(R.string.scheme_pear))
        rule.onNodeWithText(text(R.string.scheme_pear)).performClick()
        waitFor(text(R.string.storage_full))
        rule.onNodeWithText(text(R.string.scheme_blue)).assertIsSelected()
        assertEquals(SchemeChoice.BLUE, values().scheme)
    }

    @Test fun textSizeChangesArticleOnly() {
        data.source("A", data.item("Eins", 1, "<p>$body</p>"))
        rule.setContent { ChosenTheme(screens.models.settings) { screens.Content() } }
        openArticle()
        val text = size(body)
        val headline = size("Eins")
        val button = size(text(R.string.open_in_browser))
        rule.onNode(hasContentDescription(text(R.string.text_size))).performClick()
        rule.onNodeWithText(text(R.string.larger)).performClick()
        rule.waitUntil(5_000) { size(body) > text }
        // Android itself enlarges large text less than small text.
        assertEquals(1.15f, size(body) / text, 0.03f)
        assertTrue(size("Eins") > headline)
        assertEquals(button, size(text(R.string.open_in_browser)))
        assertEquals(TextSize.LARGE, values().textSize)
    }

    @Test fun aaMenuStaysOpenAndStopsAtBothEnds() {
        data.source("A", data.item("Eins", 1, "<p>$body</p>"))
        rule.setContent { ChosenTheme(screens.models.settings) { screens.Content() } }
        openArticle()
        rule.onNode(hasContentDescription(text(R.string.text_size))).performClick()
        val smaller = rule.onNodeWithText(text(R.string.smaller))
        val larger = rule.onNodeWithText(text(R.string.larger))
        for (size in listOf(TextSize.LARGE, TextSize.LARGER, TextSize.LARGEST)) {
            larger.assertIsEnabled().performClick()
            rule.waitUntil(5_000) { values().textSize == size }
            rule.waitForIdle()
        }
        larger.assertIsNotEnabled()
        for (size in listOf(TextSize.LARGER, TextSize.LARGE, TextSize.NORMAL, TextSize.SMALL)) {
            smaller.assertIsEnabled().performClick()
            rule.waitUntil(5_000) { values().textSize == size }
            rule.waitForIdle()
        }
        smaller.assertIsNotEnabled()
    }

    @Test fun largestTextWithPhoneAt200Percent() {
        val long = "Donaudampfschifffahrtsgesellschaft und noch viel mehr Text für mehrere Zeilen."
        data.source("A", data.item("Eins", 1, "<p>$long</p><ul><li>Punkt</li></ul><p>Schluss.</p>"))
        runBlocking { screens.settings.setTextSize(TextSize.LARGEST) }
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) { ChosenTheme(screens.models.settings) { screens.Content() } }
        }
        waitFor("Eins")
        rule.onNodeWithText("Eins").performClick()
        waitFor(long)
        for (part in listOf(long, "Punkt", "Schluss.")) {
            rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(part))
            assertFalse(part, layout(part).hasVisualOverflow)
        }
        assertEquals(16f * 2 * 1.5f, layout("Schluss.").layoutInput.let { with(it.density) { it.style.fontSize.toPx() / density } }, 0.1f)
    }

    @Test fun adsCanBeShown() {
        data.source("A", data.item("Eins", 1), data.item("Anzeige: Schuhe", 2))
        rule.setContent { ChosenTheme(screens.models.settings) { screens.Content() } }
        openSettings()
        scrollTo(text(R.string.hide_ads))
        rule.onNode(isToggleable() and hasText(text(R.string.hide_ads))).assertIsOn().performClick()
        rule.waitUntil(5_000) { !values().hideAds }
        rule.waitForIdle()
        rule.onNode(isToggleable() and hasText(text(R.string.hide_ads))).assertIsOff()
    }

    /** Google Play requires both links in the app. */
    @Test fun contactAndPrivacyOpenInTheBrowser() {
        data.source("A", data.item("Eins", 1))
        val opened = mutableListOf<String?>()
        var browser = true
        rule.setContent {
            val activity = LocalContext.current
            val context = object : ContextWrapper(activity) {
                override fun startActivity(intent: Intent) { if (browser) opened += intent.dataString else throw ActivityNotFoundException() }
            }
            CompositionLocalProvider(LocalContext provides context) { ChosenTheme(screens.models.settings) { screens.Content() } }
        }
        openSettings()
        for (link in listOf(R.string.contact, R.string.privacy_policy)) {
            scrollTo(text(link))
            rule.onNodeWithText(text(link)).assertHeightIsAtLeast(48.dp).performClick()
        }
        assertEquals(listOf("https://clearapps.eu/imprint.html", "https://clearapps.eu/clearfeed/privacy.html"), opened)
        assertTrue(nodes(text(R.string.no_browser)).isEmpty())
        browser = false
        rule.onNodeWithText(text(R.string.privacy_policy)).performClick()
        scrollTo(text(R.string.no_browser))
        rule.onNodeWithText(text(R.string.no_browser)).assertIsDisplayed()
    }

    @Test fun fullStorageIsExplainedInTheArticle() {
        data.source("A", data.item("Eins", 1, "<p>$body</p>"))
        rule.setContent { ChosenTheme(screens.models.settings) { screens.Content() } }
        openArticle()
        screens.preferences.full = true
        rule.onNode(hasContentDescription(text(R.string.text_size))).performClick()
        rule.onNodeWithText(text(R.string.larger)).performClick()
        waitFor(text(R.string.storage_full))
        rule.onNodeWithText(text(R.string.storage_full)).assertIsDisplayed()
    }

    /** Also for someone who has scrolled down. */
    @Test fun fullStorageIsExplained() {
        data.source("A", data.item("Eins", 1))
        rule.setContent { ChosenTheme(screens.models.settings) { screens.Content() } }
        openSettings()
        screens.preferences.full = true
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text(R.string.export_sources)))
        scrollTo(text(R.string.hide_ads))
        rule.onNode(isToggleable() and hasText(text(R.string.hide_ads))).performClick()
        waitFor(text(R.string.storage_full))
        rule.onNodeWithText(text(R.string.storage_full)).assertIsDisplayed()
        assertTrue(values().hideAds)
    }
}
