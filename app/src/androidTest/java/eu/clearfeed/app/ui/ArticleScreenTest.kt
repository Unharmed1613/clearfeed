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
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import eu.clearfeed.app.R
import eu.clearfeed.app.net.RefreshPolicy
import eu.clearfeed.app.sources.FeedFinder
import eu.clearfeed.app.ui.list.ListViewModel
import eu.clearfeed.app.ui.sources.AddSourceViewModel
import eu.clearfeed.app.ui.sources.SourcesViewModel
import eu.clearfeed.app.ui.theme.ClearfeedTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
        CompositionLocalProvider(LocalContext provides context) { ClearfeedTheme { AppScreens(data.store, list, add, manage) } }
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
        data.source("A", data.item("Eins"))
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
}
