package eu.clearfeed.app.ui

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.room.withTransaction
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import eu.clearfeed.app.R
import eu.clearfeed.app.core.article.PageText
import eu.clearfeed.app.net.PageProblem
import eu.clearfeed.app.net.PageResult
import eu.clearfeed.app.net.RefreshPolicy
import eu.clearfeed.app.sources.FeedFinder
import eu.clearfeed.app.ui.list.ListViewModel
import eu.clearfeed.app.ui.sources.AddSourceViewModel
import eu.clearfeed.app.ui.sources.SourcesViewModel
import eu.clearfeed.app.ui.theme.ClearfeedTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(DelicateCoilApi::class)
class ArticleScreenTest {
    @get:Rule val rule = createComposeRule()
    private val data = TestStore()
    private val refresher = FakeRefresher()
    private val web = FakeWeb()
    private val pages = FakePages()
    private val list by lazy { ListViewModel(data.store, refresher, RefreshPolicy(System::currentTimeMillis)) }
    private val add by lazy { AddSourceViewModel(data.store, FeedFinder(web.http, now = System::currentTimeMillis), refresher) }
    private val manage by lazy { SourcesViewModel(data.store) }
    private val started = mutableListOf<Intent>()
    private var browser = true

    @After fun close() {
        data.close()
        SingletonImageLoader.reset()
    }

    private lateinit var dispatcher: OnBackPressedDispatcher

    @Composable private fun Content() {
        dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
        val activity = LocalContext.current
        val context = object : ContextWrapper(activity) {
            override fun startActivity(intent: Intent) { if (browser) started += intent else throw ActivityNotFoundException() }
        }
        CompositionLocalProvider(LocalContext provides context) { ClearfeedTheme { AppScreens(data.store, pages, list, add, manage) } }
    }
    private fun nodes(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes()
    private fun waitFor(text: String) = rule.waitUntil(5_000) { nodes(text).isNotEmpty() }
    private fun unread() = runBlocking { data.store.unread.first().map { it.title } }
    private fun open(title: String) {
        rule.setContent { Content() }
        waitFor(title)
        rule.onNodeWithText(title).performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasContentDescription(text(R.string.back))).fetchSemanticsNodes().isNotEmpty() }
        waitFor(title)
    }
    private fun back() = rule.runOnUiThread { dispatcher.onBackPressed() }
    private fun menu(entry: Int) {
        rule.onNode(hasContentDescription(text(R.string.more_options))).performClick()
        rule.onNodeWithText(text(entry)).performClick()
        rule.waitForIdle()
    }

    @Test fun openingLeavesItUnreadInTheList() {
        data.source("A", data.item("Eins", 1, "<p>Der Text.</p>"))
        open("Eins")
        waitFor("Der Text.")
        rule.waitForIdle()
        assertEquals(listOf("Eins"), unread())
        back()
        waitFor(text(R.string.mark_all_read))
        rule.onNodeWithText("Eins").assertIsDisplayed()
    }

    @Test fun markReadHidesItemOnReturn() {
        data.source("A", data.item("Eins", 1, "<p>Der Text.</p>"), data.item("Zwei", 2))
        open("Eins")
        waitFor("Der Text.")
        menu(R.string.mark_read)
        rule.waitUntil(5_000) { unread() == listOf("Zwei") }
        back()
        waitFor("Zwei")
        assertTrue(nodes("Eins").isEmpty())
    }

    /** Feeds being stored can hold up the database longer than the reader stays. */
    @Test fun markReadSurvivesLeavingAtOnce() {
        data.source("A", data.item("Eins", 1, "<p>Der Text.</p>"))
        open("Eins")
        waitFor("Der Text.")
        val busy = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val other = CoroutineScope(Dispatchers.IO).launch { data.db.withTransaction { busy.complete(Unit); release.await() } }
        runBlocking { busy.await() }
        rule.onNode(hasContentDescription(text(R.string.more_options))).performClick()
        rule.onNodeWithText(text(R.string.mark_read)).performClick()
        back()
        rule.waitForIdle()
        release.complete(Unit)
        runBlocking { other.join() }
        rule.waitUntil(5_000) { unread().isEmpty() }
    }

    @Test fun markReadCanBeTakenBackAfterRotation() {
        data.source("A", data.item("Eins", 1, "<p>Der Text.</p>"))
        val restoration = StateRestorationTester(rule)
        restoration.setContent { Content() }
        waitFor("Eins")
        rule.onNodeWithText("Eins").performClick()
        waitFor("Der Text.")
        menu(R.string.mark_read)
        rule.waitUntil(5_000) { unread().isEmpty() }
        restoration.emulateSavedInstanceStateRestore()
        waitFor("Der Text.")
        rule.waitForIdle()
        assertTrue(unread().isEmpty())
        menu(R.string.mark_read)
        rule.waitUntil(5_000) { unread() == listOf("Eins") }
    }

    @Test fun openInBrowserUsesCleanUrl() {
        data.source("A", data.item("Eins", url = "https://a.example/1?wt_mc=rss&id=2"))
        open("Eins")
        rule.onNodeWithText(text(R.string.open_in_browser)).performClick()
        assertEquals(Intent.ACTION_VIEW to "https://a.example/1?id=2", started.single().let { it.action to it.dataString })
    }

    @Test fun shareSendsTitleAndCleanUrl() {
        data.source("A", data.item("Eins", url = "https://a.example/1?utm_source=rss"))
        open("Eins")
        rule.onNode(hasContentDescription(text(R.string.share))).performClick()
        @Suppress("DEPRECATION") val sent = started.single().getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("Eins\nhttps://a.example/1", sent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test fun noUrlHidesBrowserAndShare() {
        data.source("A", data.item("Eins", html = "<p>Der Text.</p>", url = null))
        open("Eins")
        waitFor("Der Text.")
        assertTrue(nodes(text(R.string.open_in_browser)).isEmpty())
        assertTrue(rule.onAllNodes(hasContentDescription(text(R.string.share))).fetchSemanticsNodes().isEmpty())
    }

    @Test fun teaserRepeatingTheTitleIsShownOnce() {
        data.source("A", data.item("Eins", html = "<h1>Eins </h1><p>Der Text.</p>"))
        open("Eins")
        waitFor("Der Text.")
        assertEquals(1, nodes("Eins").size)
    }

    @Test fun articleWithoutTextSaysSo() {
        data.source("A", data.item("Eins", url = null))
        open("Eins")
        waitFor(text(R.string.no_text))
    }

    @Test fun brokenImageLeavesNoGap() {
        data.source(
            "A", data.item("Mit", 1, "<p>Davor</p><img src='https://gibt-es-nicht.invalid/b.jpg' alt='Boot'><p>Danach</p>"),
            data.item("Ohne", 2, "<p>Davor</p><p>Danach</p>"),
        )
        fun gap() = rule.onNodeWithText("Danach").fetchSemanticsNode().boundsInRoot.top - rule.onNodeWithText("Davor").fetchSemanticsNode().boundsInRoot.bottom
        open("Ohne")
        waitFor("Danach")
        val expected = gap()
        back()
        waitFor("Mit")
        rule.onNodeWithText("Mit").performClick()
        waitFor("Danach")
        rule.waitUntil(10_000) { gap() == expected }
    }

    /** Every picture is 800 x 600, but only as long as [pictures] is open. */
    private val pictures = MutableStateFlow(true)
    private fun servePictures() = SingletonImageLoader.setUnsafe(
        ImageLoader.Builder(context).components {
            add(Interceptor { chain ->
                pictures.first { it }
                SuccessResult(Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).asImage(), chain.request, DataSource.NETWORK)
            })
        }.build(),
    )
    private fun top(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
    private fun withPicture() {
        servePictures()
        data.source("A", data.item("Eins", html = "<p>Davor</p><img src='https://a.example/b.jpg'><p>Danach</p>" + "<p>${"Text ".repeat(60)}</p>".repeat(20)))
    }
    private fun openWithPicture(): Float {
        waitFor("Eins")
        rule.onNodeWithText("Eins").performClick()
        waitFor("Danach")
        rule.waitUntil(5_000) { top("Danach") - top("Davor") > 400 }
        rule.waitForIdle()
        return top("Danach") - top("Davor")
    }

    @Test fun pictureKeepsItsRoomWhenScrolledAway() {
        withPicture()
        rule.setContent { Content() }
        val distance = openWithPicture()
        val article = rule.onNode(hasScrollToIndexAction())
        article.performScrollToIndex(18)
        rule.waitUntil(5_000) { nodes("Davor").isEmpty() }
        pictures.value = false
        article.performScrollToIndex(0)
        waitFor("Davor")
        assertEquals(distance, top("Danach") - top("Davor"), 1f)
    }

    @Test fun pictureKeepsItsRoomAfterRotation() {
        withPicture()
        val restoration = StateRestorationTester(rule)
        restoration.setContent { Content() }
        val distance = openWithPicture()
        pictures.value = false
        restoration.emulateSavedInstanceStateRestore()
        waitFor("Davor")
        assertEquals(distance, top("Danach") - top("Davor"), 1f)
    }

    @Test fun backReturnsToSamePlaceInList() {
        data.source("A", *Array(60) { data.item("Beitrag $it", it.toLong()) })
        rule.setContent { Content() }
        waitFor("Beitrag 0")
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(31) // the title is row 0
        rule.waitForIdle()
        fun top(title: String) = rule.onNodeWithText(title).fetchSemanticsNode().boundsInRoot.top
        val before = top("Beitrag 31")
        rule.onNodeWithText("Beitrag 34").performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasContentDescription(text(R.string.back))).fetchSemanticsNodes().isNotEmpty() }
        back()
        waitFor("Beitrag 31")
        rule.waitForIdle()
        assertEquals(before, top("Beitrag 31"))
        rule.onNodeWithText("Beitrag 34").assertExists()
    }

    @Test fun noBrowserInstalledShowsMessage() {
        browser = false
        data.source("A", data.item("Eins"))
        open("Eins")
        rule.onNodeWithText(text(R.string.open_in_browser)).performClick()
        waitFor(text(R.string.no_browser))
    }

    @Test fun linksInTextOpenClean() {
        data.source("A", data.item("Eins", html = "<p><a href='https://b.example/x?utm_source=a'>Verweis</a></p>"))
        open("Eins")
        waitFor("Verweis")
        val text = rule.onNode(hasText("Verweis")).fetchSemanticsNode().config[SemanticsProperties.Text].single()
        val link = text.getLinkAnnotations(0, text.length).single().item as androidx.compose.ui.text.LinkAnnotation.Url
        assertEquals("https://b.example/x", link.url)
        rule.runOnUiThread { link.linkInteractionListener!!.onClick(link) }
        assertEquals("https://b.example/x", started.single().dataString)
    }

    private fun full(html: String, limited: Boolean = false) = PageResult.Text(PageText(html, "https://a.example/Eins", limited))
    private val whole = "<p>${"Wort ".repeat(400)}Ende.</p>"
    private fun again(title: String) {
        back()
        waitFor(text(R.string.mark_all_read))
        rule.onNodeWithText(title).performClick()
    }

    @Test fun feedTextIsThereWhileLoading() {
        pages.answer = { awaitCancellation() }
        data.source("A", data.item("Eins", html = "<p>Der Anriss.</p>"))
        open("Eins")
        waitFor(text(R.string.full_text_loading))
        rule.onNodeWithText("Der Anriss.").assertIsDisplayed()
        rule.onNodeWithText(text(R.string.open_in_browser)).assertIsDisplayed()
    }

    @Test fun fullTextReplacesTeaserWithoutJump() {
        val release = CompletableDeferred<Unit>()
        pages.answer = { release.await(); full("<h2>Eins</h2><p>Der ganze Text.</p><p>Noch ein Absatz.</p>") }
        data.source("A", data.item("Eins", html = "<p>Der Anriss.</p>", url = "https://a.example/Eins?utm_source=rss"))
        open("Eins")
        waitFor(text(R.string.full_text_loading))
        val before = top("Eins")
        release.complete(Unit)
        waitFor("Der ganze Text.")
        assertEquals(before, top("Eins"))
        assertTrue(nodes("Der Anriss.").isEmpty())
        assertTrue(nodes(text(R.string.full_text_loading)).isEmpty())
        assertEquals("https://a.example/Eins", pages.asked.single())
    }

    @Test fun wholeFeedTextLoadsNothing() {
        data.source("A", data.item("Eins", html = "<p>Anfang.</p>$whole"))
        open("Eins")
        waitFor("Anfang.")
        rule.waitForIdle()
        assertTrue(pages.asked.isEmpty())
    }

    @Test fun storedPageLoadsNothing() {
        pages.answer = { full("<p>Der ganze Text.</p>") }
        data.source("A", data.item("Eins", html = "<p>Der Anriss.</p>"))
        open("Eins")
        waitFor("Der ganze Text.")
        again("Eins")
        waitFor("Der ganze Text.")
        assertEquals(1, pages.asked.size)
    }

    @Test fun textThatCannotBeStoredIsShown() {
        pages.answer = { full("<p>Der ganze Text.</p>") }
        data.source("A", data.item("Eins", html = "<p>Der Anriss.</p>"))
        data.db.openHelper.writableDatabase.execSQL("CREATE TRIGGER full BEFORE INSERT ON page BEGIN SELECT RAISE(FAIL, 'full'); END")
        open("Eins")
        waitFor("Der ganze Text.")
    }

    @Test fun eachProblemIsExplained() {
        val texts = mapOf(
            PageProblem.OFFLINE to R.string.full_text_offline, PageProblem.REFUSED to R.string.full_text_refused, PageProblem.CONSENT to R.string.full_text_consent,
            PageProblem.NO_TEXT to R.string.full_text_failed, PageProblem.OTHER to R.string.full_text_failed,
        )
        assertEquals(PageProblem.entries.toSet(), texts.keys)
        data.source("A", *PageProblem.entries.map { data.item("Beitrag ${it.name}", it.ordinal.toLong(), "<p>Der Anriss.</p>") }.toTypedArray())
        pages.answer = { url -> PageResult.Failed(PageProblem.valueOf(url.substringAfter("Beitrag ").substringAfter("Beitrag%20"))) }
        rule.setContent { Content() }
        for ((problem, explanation) in texts) {
            waitFor("Beitrag ${problem.name}")
            rule.onNodeWithText("Beitrag ${problem.name}").performClick()
            waitFor(text(explanation))
            rule.onNodeWithText("Der Anriss.").assertIsDisplayed()
            rule.onNodeWithText(text(R.string.open_in_browser)).assertIsDisplayed()
            back()
            waitFor(text(R.string.mark_all_read))
        }
    }

    @Test fun problemReplacesNoText() {
        data.source("A", data.item("Eins"))
        open("Eins")
        waitFor(text(R.string.full_text_failed))
        assertTrue(nodes(text(R.string.no_text)).isEmpty())
    }

    @Test fun failedLoadIsTriedAgainOnNextOpening() {
        pages.answer = { PageResult.Failed(PageProblem.OFFLINE) }
        data.source("A", data.item("Eins", html = "<p>Der Anriss.</p>"))
        open("Eins")
        waitFor(text(R.string.full_text_offline))
        pages.answer = { full("<p>Der ganze Text.</p>") }
        again("Eins")
        waitFor("Der ganze Text.")
        assertEquals(2, pages.asked.size)
    }

    @Test fun paidArticleContinuesAtPublisher() {
        pages.answer = { full("<p>Der freie Teil.</p>", limited = true) }
        data.source("A", data.item("Eins", html = "<p>Der Anriss.</p>"))
        open("Eins")
        repeat(2) {
            waitFor("Der freie Teil.")
            rule.onNodeWithText(text(R.string.full_text_limited)).assertIsDisplayed()
            assertTrue(nodes(text(R.string.open_in_browser)).isEmpty())
            if (it == 0) again("Eins") // also from the store
        }
        rule.onNodeWithText(text(R.string.continue_at_publisher)).performClick()
        assertEquals("https://a.example/Eins", started.single().dataString)
    }

    @Test fun rotationDoesNotLoadTwice() {
        val release = CompletableDeferred<Unit>()
        pages.answer = { release.await(); full("<p>Der ganze Text.</p>") }
        data.source("A", data.item("Eins", html = "<p>Der Anriss.</p>"))
        val restoration = StateRestorationTester(rule)
        restoration.setContent { Content() }
        waitFor("Eins")
        rule.onNodeWithText("Eins").performClick()
        waitFor(text(R.string.full_text_loading))
        restoration.emulateSavedInstanceStateRestore()
        waitFor(text(R.string.full_text_loading))
        release.complete(Unit)
        waitFor("Der ganze Text.")
        assertEquals(1, pages.asked.size)
    }

    @Test fun leavingCancelsTheRequest() {
        val cancelled = CompletableDeferred<Unit>()
        pages.answer = { try { awaitCancellation() } finally { cancelled.complete(Unit) } }
        data.source("A", data.item("Eins", html = "<p>Der Anriss.</p>"))
        open("Eins")
        waitFor(text(R.string.full_text_loading))
        back()
        waitFor(text(R.string.mark_all_read))
        rule.waitUntil(5_000) { cancelled.isCompleted }
    }

    @Test fun openingAgainShowsChangedText() {
        val id = data.source("A", data.item("Eins", html = "<p>Alte Fassung.</p>"))
        open("Eins")
        waitFor("Alte Fassung.")
        back()
        waitFor(text(R.string.mark_all_read))
        data.arrive(id, data.item("Eins", html = "<p>Neue Fassung.</p>"))
        rule.onNodeWithText("Eins").performClick()
        waitFor("Neue Fassung.")
    }

    @Test fun openingStillDoesNotMarkRead() {
        pages.answer = { full("<p>Der ganze Text.</p>") }
        data.source("A", data.item("Eins", html = "<p>Der Anriss.</p>"))
        open("Eins")
        waitFor("Der ganze Text.")
        rule.waitForIdle()
        assertEquals(listOf("Eins"), unread())
    }

    @Test fun noUrlLoadsNothing() {
        data.source("A", data.item("Eins", html = "<p>Der Anriss.</p>", url = null))
        open("Eins")
        waitFor("Der Anriss.")
        rule.waitForIdle()
        assertTrue(pages.asked.isEmpty())
        assertTrue(nodes(text(R.string.full_text_failed)).isEmpty())
    }
}
