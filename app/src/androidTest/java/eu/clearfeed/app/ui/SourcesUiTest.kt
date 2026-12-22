package eu.clearfeed.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import eu.clearfeed.app.R
import eu.clearfeed.app.data.LoadError
import eu.clearfeed.app.net.RefreshPolicy
import eu.clearfeed.app.sources.Catalog
import eu.clearfeed.app.sources.FeedFinder
import eu.clearfeed.app.ui.list.ListViewModel
import eu.clearfeed.app.ui.sources.AddSourceViewModel
import eu.clearfeed.app.ui.sources.SourcesViewModel
import eu.clearfeed.app.ui.theme.ClearfeedTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.Instant

class SourcesUiTest {
    @get:Rule val rule = createComposeRule()
    private val data = TestStore()
    private val refresher = FakeRefresher()
    private val web = FakeWeb()
    private val list by lazy { ListViewModel(data.store, refresher, RefreshPolicy(System::currentTimeMillis)) }
    private val add by lazy { AddSourceViewModel(data.store, FeedFinder(web.http, now = System::currentTimeMillis), refresher) }
    private val manage by lazy { SourcesViewModel(data.store) }

    @After fun close() = data.close()

    private val pages = FakePages()
    private fun show() = rule.setContent { ClearfeedTheme { AppScreens(data.store, pages, list, add, manage) } }
    private fun waitFor(text: String) = rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun waitGone(text: String) = rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }
    private fun sources() = runBlocking { data.store.sources.first() }
    private fun waitForSources(vararg names: String) = rule.waitUntil(5_000) { sources().map { it.name } == names.toList() }
    private fun suggestion(name: String) = rule.onNode(isToggleable() and hasText(name))
    private fun tagesschau() = Catalog.byHost("tagesschau.de")!!
    private fun openSources() {
        waitFor(text(R.string.today))
        rule.onNode(hasContentDescription(text(R.string.more_options))).performClick()
        rule.onNodeWithText(text(R.string.sources)).performClick()
        waitFor(text(R.string.add_source))
    }
    private fun type(address: String) {
        rule.onNode(hasSetTextAction()).performTextReplacement(address)
        rule.onNode(hasContentDescription(text(R.string.find_feed))).performClick()
    }

    @Test fun firstStartShowsSuggestionsNothingSelected() {
        show()
        waitFor(text(R.string.what_to_read))
        suggestion("tagesschau").assertIsOff()
        rule.onNodeWithText(text(R.string.done)).assertIsNotEnabled()
        assertEquals(0, sources().size)
    }

    @Test fun threeTapsToFirstSource() {
        show()
        waitFor("tagesschau")
        suggestion("tagesschau").performClick()
        waitForSources("tagesschau")
        rule.onNodeWithText(text(R.string.done)).assertIsEnabled().performClick()
        waitFor(text(R.string.today))
        assertEquals(sources().map { it.id }, refresher.single)
        assertEquals(tagesschau().feedUrl, sources().single().feedUrl)
    }

    @Test fun secondTapRemoves() {
        show()
        waitFor("tagesschau")
        suggestion("tagesschau").performClick()
        waitForSources("tagesschau")
        rule.waitForIdle()
        suggestion("tagesschau").assertIsOn().performClick()
        waitForSources()
        rule.waitForIdle()
        suggestion("tagesschau").assertIsOff()
    }

    @Test fun existingSourceIsTickedAndAsksBeforeRemoving() {
        runBlocking { data.store.addSource(tagesschau().feedUrl, null, "tagesschau", null) }
        show()
        openSources()
        rule.onNodeWithText(text(R.string.add_source)).performClick()
        waitFor(text(R.string.what_to_read))
        suggestion("tagesschau").assertIsOn().performClick()
        waitFor(text(R.string.remove_question, "tagesschau"))
        assertEquals(1, sources().size)
        rule.onNodeWithText(text(R.string.remove)).performClick()
        waitForSources()
        waitFor(text(R.string.what_to_read)) // without sources this is still the right place
    }

    @Test fun typedAddressShowsPreviewThenAdds() {
        web.pages["https://blog.example/"] = """<html><head><link rel="alternate" type="application/rss+xml" href="/feed"></head></html>"""
        web.pages["https://blog.example/feed"] = rss("Mein Blog", "Eins", "Zwei", "Drei", "Vier")
        show()
        waitFor(text(R.string.what_to_read))
        type("blog.example")
        waitFor("Mein Blog")
        for (title in listOf("Eins", "Zwei", "Drei")) rule.onNodeWithText(title).assertIsDisplayed()
        assertEquals(0, sources().size)
        rule.onNodeWithText(text(R.string.add)).performClick()
        waitForSources("Mein Blog")
        waitGone("Zwei")
        suggestion("Mein Blog").assertIsOn()
        assertEquals(4, runBlocking { data.store.unread.first().size })
    }

    @Test fun addressOfExistingSourceIsNotAddedTwice() {
        web.pages["https://a.example/feed"] = rss("A", "Eins")
        data.source("a", data.item("Eins"))
        show()
        openSources()
        rule.onNodeWithText(text(R.string.add_source)).performClick()
        type("https://a.example/feed")
        waitFor(text(R.string.already_added))
        assertEquals(0, rule.onAllNodesWithText(text(R.string.add)).fetchSemanticsNodes().size)
    }

    @Test fun choiceOfSeveralFeeds() {
        fun link(path: String, title: String) = """<link rel="alternate" type="application/rss+xml" href="$path" title="$title">"""
        web.pages["https://blog.example/"] = "<html><head>${link("/a", "Alles")}${link("/s", "Sport")}</head></html>"
        web.pages["https://blog.example/s"] = rss("Blog Sport", "Tor")
        show()
        waitFor(text(R.string.what_to_read))
        type("blog.example")
        waitFor(text(R.string.choose_feed))
        rule.onNodeWithText("Sport").performClick()
        waitFor("Tor")
        rule.onNodeWithText("Blog Sport").assertIsDisplayed()
    }

    @Test fun problemsAreExplained() {
        web.pages["https://zu.example/"] = "403"
        web.pages["https://leer.example/"] = "<html></html>"
        web.pages["https://kaputt.example/"] = "500"
        show()
        waitFor(text(R.string.what_to_read))
        val expected = mapOf(
            "hallo welt" to R.string.problem_invalid, "http://a.example" to R.string.problem_http, "leer.example" to R.string.problem_no_feed,
            "zu.example" to R.string.problem_refused, "kaputt.example" to R.string.problem_other,
        )
        for ((input, problem) in expected) {
            type(input)
            waitFor(text(problem))
            rule.onNode(hasSetTextAction() and hasText(input)).assertIsDisplayed()
        }
        rule.onNode(hasSetTextAction()).performTextInput("x")
        waitGone(text(R.string.problem_other))
    }

    @Test fun outdatedFeedWarns() {
        web.pages["https://alt.example/feed"] = rss("Alt", "Letzter", date = "2024-04-02")
        show()
        waitFor(text(R.string.what_to_read))
        type("https://alt.example/feed")
        waitFor(text(R.string.newest_article, context.monthYear(Instant.parse("2024-04-02T12:00:00Z"))))
        waitFor(text(R.string.add))
    }

    @Test fun sourcesShowErrorAndLastSuccess() {
        val id = data.source("A", data.item("Eins"))
        runBlocking { data.store.applyError(id, LoadError.REFUSED, null) }
        show()
        openSources()
        waitFor(text(R.string.error_refused))
        waitFor(text(R.string.last_loaded, context.moment(sources().single().lastSuccessAt!!)))
    }

    private fun openMenu(source: String) = rule.onNodeWithText(source).performClick()

    @Test fun renameTrimsAndRejectsEmpty() {
        data.source("A", data.item("Eins"))
        show()
        openSources()
        openMenu("A")
        rule.onNodeWithText(text(R.string.rename)).performClick()
        rule.onNode(hasSetTextAction()).performTextReplacement("   ")
        rule.onNodeWithText(text(R.string.save)).assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performTextReplacement("  Neuer Name ")
        rule.onNodeWithText(text(R.string.save)).performClick()
        waitForSources("Neuer Name")
    }

    @Test fun removeAsksAndRemovesArticles() {
        data.source("A", data.item("Eins")); data.source("B", data.item("Zwei"))
        show()
        openSources()
        openMenu("A")
        rule.onNodeWithText(text(R.string.remove)).performClick()
        waitFor(text(R.string.remove_question, "A"))
        rule.onNodeWithText(text(R.string.cancel)).performClick()
        assertEquals(2, sources().size)
        openMenu("A")
        rule.onNodeWithText(text(R.string.remove)).performClick()
        waitFor(text(R.string.remove_question, "A"))
        rule.onNodeWithText(text(R.string.remove)).performClick()
        waitForSources("B")
        assertEquals(listOf("Zwei"), runBlocking { data.store.unread.first().map { it.title } })
    }

    @Test fun allSuggestionsAreReachable() {
        show()
        waitFor(text(R.string.what_to_read))
        for (feed in Catalog.feeds) rule.onNode(hasScrollToNodeAction()).performScrollToNode(isToggleable() and hasText(feed.name))
    }
}
