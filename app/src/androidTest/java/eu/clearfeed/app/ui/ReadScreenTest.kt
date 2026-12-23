package eu.clearfeed.app.ui

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import eu.clearfeed.app.R
import eu.clearfeed.app.ui.theme.ClearfeedTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReadScreenTest {
    @get:Rule val rule = createComposeRule()
    private val data = TestStore()
    private val screens = TestScreens(data)
    private lateinit var dispatcher: OnBackPressedDispatcher

    @After fun close() = data.close()

    private fun nodes(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes()
    private fun waitFor(text: String) = rule.waitUntil(5_000) { nodes(text).isNotEmpty() }
    private fun waitGone(text: String) = rule.waitUntil(5_000) { nodes(text).isEmpty() }
    private fun unread() = runBlocking { data.store.unread.first().map { it.title } }
    private fun read() = runBlocking { data.store.read.first().map { it.item.title } }
    private fun back() = rule.runOnUiThread { dispatcher.onBackPressed() }
    private fun markAll() = runBlocking { data.store.markAllRead(Long.MAX_VALUE) }
    private fun more() = rule.onNode(hasContentDescription(text(R.string.more_options))).performClick()
    private fun openRead() {
        rule.setContent { dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher; ClearfeedTheme { screens.Content() } }
        waitFor(text(R.string.today))
        more()
        rule.onNodeWithText(text(R.string.read)).performClick()
        waitFor(text(R.string.read_note))
    }

    @Test fun swipeAndLongPressAndTalkBackMakeUnread() {
        data.source("A", *Array(4) { data.item("Beitrag $it", it.toLong()) })
        markAll()
        openRead()
        waitFor("Beitrag 0")
        rule.onNodeWithText("Beitrag 0").performTouchInput { swipeRight() }
        waitGone("Beitrag 0")
        rule.onNodeWithText("Beitrag 3").performTouchInput { swipeLeft() }
        waitGone("Beitrag 3")
        rule.onNodeWithText("Beitrag 1").performTouchInput { longClick() }
        rule.onNodeWithText(text(R.string.mark_unread)).performClick()
        waitGone("Beitrag 1")
        val actions = rule.onNodeWithText("Beitrag 2").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        rule.runOnUiThread { actions.single { it.label == text(R.string.mark_unread) }.action() }
        waitFor(text(R.string.nothing_read))
        assertEquals(List(4) { "Beitrag $it" }, unread())
        back()
        waitFor("Beitrag 0")
        rule.onNodeWithText("Beitrag 3").assertIsDisplayed()
    }

    @Test fun openedReadArticleShowsSwitchOn() {
        data.source("A", data.item("Eins", 1, "<p>Der Text.</p>"))
        markAll()
        openRead()
        waitFor("Eins")
        rule.onNodeWithText("Eins").performClick()
        waitFor("Der Text.")
        more()
        rule.onNodeWithText(text(R.string.mark_read)).assertIsSelected().performClick()
        rule.waitUntil(5_000) { unread() == listOf("Eins") }
        back()
        waitFor(text(R.string.nothing_read))
        back()
        waitFor("Eins")
    }

    @Test fun backFromArticleReturnsToRead() {
        data.source("A", *Array(60) { data.item("Beitrag $it", it.toLong()) })
        markAll()
        openRead()
        waitFor("Beitrag 0")
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        rule.waitForIdle()
        fun top(title: String) = rule.onNodeWithText(title).fetchSemanticsNode().boundsInRoot.top
        val before = top("Beitrag 31")
        rule.onNodeWithText("Beitrag 31").performClick()
        waitGone("Beitrag 32")
        back()
        waitFor("Beitrag 32")
        rule.waitForIdle()
        assertEquals(before, top("Beitrag 31"))
    }

    @Test fun fullStorageBringsTheRowBack() {
        data.source("A", data.item("Eins", 1))
        markAll()
        openRead()
        waitFor("Eins")
        val before = rule.onNodeWithText("Eins").fetchSemanticsNode().boundsInRoot
        data.db.openHelper.writableDatabase.execSQL("CREATE TRIGGER full BEFORE UPDATE ON article BEGIN SELECT RAISE(FAIL, 'full'); END")
        rule.onNodeWithText("Eins").performTouchInput { swipeRight() }
        waitFor(text(R.string.storage_full))
        rule.waitUntil(5_000) { rule.onNodeWithText("Eins").fetchSemanticsNode().boundsInRoot == before }
        assertEquals(listOf("Eins"), read())
    }

    @Test fun emptyRead() {
        data.source("A", data.item("Eins", 1))
        openRead()
        waitFor(text(R.string.nothing_read))
        assertTrue(nodes("Eins").isEmpty())
    }
}
