package eu.clearfeed.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import eu.clearfeed.app.R
import eu.clearfeed.app.data.LoadError
import eu.clearfeed.app.net.RefreshPolicy
import eu.clearfeed.app.net.RefreshResult
import eu.clearfeed.app.ui.list.ListRoute
import eu.clearfeed.app.ui.list.ListViewModel
import eu.clearfeed.app.ui.theme.ClearfeedTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ListScreenTest {
    @get:Rule val rule = createComposeRule()
    private val data = TestStore()
    private val refresher = FakeRefresher()
    private val model by lazy { ListViewModel(data.store, refresher, RefreshPolicy(System::currentTimeMillis)) }
    private val opened = mutableListOf<Long>()

    @After fun close() = data.close()

    private fun show() = rule.setContent { Content() }
    @Composable private fun Content() = ClearfeedTheme { ListRoute(model, openArticle = { opened += it }, openSources = {}, openRead = {}, openSettings = {}) }

    private fun waitFor(text: String) = rule.waitUntil(5_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    private fun waitGone(text: String) = rule.waitUntil(5_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }
    private fun unread() = runBlocking { data.store.unread.first().map { it.title } }
    private fun many(count: Int, first: Int = 0) = Array(count) { data.item("Beitrag ${first + it}", 10L + first + it) }

    @Test fun showsCountAndOpens() {
        data.source("A", data.item("Eins", 1), data.item("Zwei", 2))
        show()
        waitFor(plural(R.plurals.new_count, 2))
        rule.onNodeWithText("Eins").performClick()
        assertEquals(1, opened.size)
    }

    @Test fun swipeEitherWayMarksRead_andUndoBringsBack() {
        data.source("A", data.item("Eins", 1), data.item("Zwei", 2), data.item("Drei", 3))
        show()
        waitFor("Eins")
        rule.onNodeWithText("Eins").performTouchInput { swipeRight() }
        waitGone("Eins")
        rule.onNodeWithText("Zwei").performTouchInput { swipeLeft() }
        waitGone("Zwei")
        assertEquals(listOf("Drei"), unread())
        rule.onNodeWithText(text(R.string.undo)).performClick()
        waitFor("Zwei")
        rule.onNodeWithText("Zwei").assertIsDisplayed()
        assertEquals(listOf("Zwei", "Drei"), unread())
    }

    @Test fun longPressOffersMarkRead() {
        data.source("A", data.item("Eins", 1))
        show()
        waitFor("Eins")
        rule.onNodeWithText("Eins").performTouchInput { longClick() }
        rule.onNodeWithText(text(R.string.mark_read)).performClick()
        waitGone("Eins")
    }

    @Test fun talkBackActionMarksRead() {
        data.source("A", data.item("Eins", 1))
        show()
        waitFor("Eins")
        val actions = rule.onNodeWithText("Eins").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        rule.runOnUiThread { actions.single { it.label == text(R.string.mark_read) }.action() }
        waitGone("Eins")
    }

    private fun scrollDown() {
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        rule.waitForIdle()
    }
    /** Text and position of the first article on screen. */
    private fun topmost() = rule.onAllNodes(hasText("Beitrag", substring = true)).fetchSemanticsNodes()
        .filter { it.boundsInRoot.top >= 0 && it.boundsInRoot.height > 0 }.minBy { it.boundsInRoot.top }
        .let { it.config[SemanticsProperties.Text].toString() to it.boundsInRoot.top }

    @Test fun newItemsDoNotMoveTheListWhenScrolled() {
        val id = data.source("A", *many(40))
        show()
        waitFor("Beitrag 0")
        scrollDown()
        val before = topmost()
        data.arrive(id, *many(40), *Array(12) { data.item("Neu $it") })
        waitFor(plural(R.plurals.waiting, 12))
        assertEquals(before, topmost())
        rule.onNodeWithText(plural(R.plurals.waiting, 12)).performClick()
        waitFor("Neu 0")
        rule.onNodeWithText(plural(R.plurals.new_count, 52)).assertIsDisplayed()
        waitGone(plural(R.plurals.waiting, 12))
    }

    @Test fun allReadLeavesWaitingUnread() {
        val id = data.source("A", *many(40))
        show()
        waitFor("Beitrag 0")
        scrollDown()
        data.arrive(id, *many(40), data.item("Neu"))
        waitFor(plural(R.plurals.waiting, 1))
        rule.onNodeWithText(text(R.string.mark_all_read)).performClick()
        rule.waitUntil(5_000) { unread().size == 1 }
        assertEquals(listOf("Neu"), unread())
        waitFor("Neu")
    }

    @Test fun newItemsAppearDirectlyAtTop() {
        val id = data.source("A", *many(40))
        show()
        waitFor("Beitrag 0")
        data.arrive(id, *many(40), data.item("Neu"))
        waitFor("Neu")
        rule.onNodeWithText("Neu").assertIsDisplayed()
        rule.onNodeWithText(plural(R.plurals.new_count, 41)).assertIsDisplayed()
    }

    @Test fun emptyListSaysAllRead() {
        data.source("A", data.item("Eins", 1))
        show()
        waitFor("Eins")
        rule.onNodeWithText(text(R.string.mark_all_read)).performClick()
        waitFor(text(R.string.all_read))
        rule.onNode(hasText(text(R.string.last_loaded, "").trim(), substring = true)).assertIsDisplayed()
    }

    private fun shown(id: Int) = rule.onAllNodes(hasText(text(id))).fetchSemanticsNodes().isNotEmpty()
    private fun fail(source: Long) = runBlocking { data.store.applyError(source, LoadError.OFFLINE, null) }

    @Test fun offlineHintOnlyWhenNothingLoaded() {
        val a = data.source("A", data.item("Eins", 1))
        val b = data.source("B", data.item("Zwei", 2))
        show()
        waitFor("Eins")
        fail(a)
        rule.waitForIdle()
        assertEquals(false, shown(R.string.nothing_loaded))
        fail(b)
        waitFor(text(R.string.nothing_loaded))
        data.arrive(b, data.item("Zwei", 2))
        waitGone(text(R.string.nothing_loaded))
    }

    @Test fun firstLoadWithoutNetworkDoesNotSayAllRead() {
        val id = runBlocking { data.store.addSource("https://a.example/feed", null, "A", null) }
        refresher.running.value = true
        show()
        waitFor(text(R.string.loading))
        assertEquals("while loading", false, shown(R.string.all_read))
        fail(id)
        refresher.running.value = false
        waitFor(text(R.string.nothing_loaded))
        assertEquals(false, shown(R.string.all_read))
    }

    /** Not only once the row is out of sight: it may leave the screen earlier, and the next swipe would have to wait. */
    @Test fun swipeCountsAtOnce() {
        data.source("A", data.item("Eins", 1), data.item("Zwei", 2))
        show()
        waitFor("Eins")
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Eins").performTouchInput { swipeRight() }
        val end = System.currentTimeMillis() + 3_000
        while (unread().size == 2 && System.currentTimeMillis() < end) Thread.sleep(20)
        assertEquals(listOf("Zwei"), unread())
    }

    /** Whoever swipes quickly comes down again on the row that is still leaving. */
    @Test fun aLeavingRowCannotBeCaught() {
        data.source("A", data.item("Eins", 1), data.item("Zwei", 2))
        show()
        waitFor("Eins")
        val y = rule.onNodeWithText("Eins").fetchSemanticsNode().boundsInRoot.center.y
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Eins").performTouchInput { swipeRight() }
        rule.mainClock.advanceTimeByFrame()
        rule.onRoot().performTouchInput { down(Offset(centerX, y)); moveBy(Offset(-200f, 0f)); moveBy(Offset(-200f, 0f)) }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitUntil(5_000) { unread() == listOf("Zwei") }
        rule.onRoot().performTouchInput { up() }
    }

    @Test fun rotationKeepsPositionAndDoesNotReload() {
        refresher.result = RefreshResult(0, 1) // even when nothing was loaded
        data.source("A", *many(60))
        val restoration = StateRestorationTester(rule)
        restoration.setContent { Content() }
        rule.runOnUiThread { model.onForeground() }
        waitFor("Beitrag 0")
        scrollDown()
        val before = topmost()
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnUiThread { model.onForeground() }
        rule.waitForIdle()
        assertEquals(before, topmost())
        assertEquals(1, refresher.refreshes)
        rule.runOnUiThread { model.onBackground(); model.onForeground() }
        rule.waitForIdle()
        assertEquals(2, refresher.refreshes)
    }

    @Test fun listIsUsableWhileLoading() {
        data.source("A", data.item("Eins", 1), data.item("Zwei", 2))
        refresher.running.value = true
        show()
        waitFor(text(R.string.loading))
        rule.onNodeWithText(text(R.string.mark_all_read)).assertIsEnabled()
        rule.onNodeWithText("Eins").performTouchInput { swipeRight() }
        waitGone("Eins")
        assertTrue(unread() == listOf("Zwei"))
    }

    /** Writing fails the way it does without space, reading goes on. */
    private fun fillStorage() = data.db.openHelper.writableDatabase
        .execSQL("CREATE TRIGGER full BEFORE UPDATE ON article BEGIN SELECT RAISE(FAIL, 'full'); END")

    @Test fun fullStorageShowsMessage() {
        data.source("A", data.item("Eins", 1), data.item("Zwei", 2))
        show()
        waitFor("Eins")
        val before = rule.onNodeWithText("Eins").fetchSemanticsNode().boundsInRoot
        fillStorage()
        rule.onNodeWithText("Eins").performTouchInput { swipeRight() }
        waitFor(text(R.string.storage_full))
        rule.waitUntil(5_000) { rule.onNodeWithText("Eins").fetchSemanticsNode().boundsInRoot == before }
        assertEquals(listOf("Eins", "Zwei"), unread())
        data.db.openHelper.writableDatabase.execSQL("DROP TRIGGER full")
        rule.onNodeWithText("Eins").performTouchInput { swipeRight() }
        waitGone("Eins")
        waitGone(text(R.string.storage_full))
    }

    private fun turningSign() = rule.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).fetchSemanticsNodes().size
    /** How far the sign has been pulled down. */
    private fun pulledDown() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).fetchSemanticsNodes()
        .maxOfOrNull { it.config[SemanticsProperties.ProgressBarRangeInfo].current } ?: 0f

    @Test fun pullSignGoesAwayWhenNothingRan() {
        data.source("A", data.item("Eins", 1))
        show()
        waitFor("Eins")
        rule.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        rule.waitUntil(5_000) { refresher.refreshes == 1 }
        rule.waitUntil(5_000) { turningSign() == 0 && pulledDown() == 0f }
        refresher.running.value = true
        waitFor(text(R.string.loading))
        rule.waitForIdle()
        assertEquals(0, turningSign())
    }
}
