package eu.clearfeed.app.ui.article

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearfeed.app.R
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.data.TextSize
import eu.clearfeed.app.net.PageProblem
import eu.clearfeed.app.net.PageSource
import eu.clearfeed.app.ui.IconAction
import eu.clearfeed.app.ui.Page
import eu.clearfeed.app.ui.moment
import eu.clearfeed.app.ui.settings.TextScale
import eu.clearfeed.app.ui.settings.TextSizeMenu
import eu.clearfeed.app.ui.theme.Display
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch

private val Headline = TextStyle(fontFamily = Display, fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em)

@Composable
fun ArticleScreen(store: FeedStore, pages: PageSource, id: Long, textSize: TextSize, changeTextSize: (TextSize) -> Deferred<Boolean>, back: () -> Unit) {
    val model = viewModel(key = "article:$id") { ArticleViewModel(store, pages, id) }
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages = remember { SnackbarHostState() }

    // Opening does not mark as read, only the reader does. Null until then.
    var marked by rememberSaveable { mutableStateOf<Boolean?>(null) }

    val storageFull = stringResource(R.string.storage_full)
    val noBrowser = stringResource(R.string.no_browser)
    fun start(intent: Intent) {
        try { context.startActivity(intent) } catch (_: ActivityNotFoundException) { scope.launch { messages.showSnackbar(noBrowser) } }
    }
    fun browse(url: String) = start(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))

    val article = (state as? ArticleState.Ready)?.article
    val url = article?.url
    Box(Modifier.fillMaxSize()) {
        Page(
            title = null, back = back,
            actions = {
                if (article != null) TextSizeMenu(textSize) { size ->
                    val done = changeTextSize(size)
                    scope.launch { if (!done.await()) messages.showSnackbar(storageFull) }
                }
                if (article != null && url != null) IconAction(R.drawable.ic_share, stringResource(R.string.share)) { start(share(article.title, url)) }
                if (article != null) MarkReadMenu(marked ?: article.read) {
                    val wanted = !(marked ?: article.read)
                    marked = wanted
                    val done = model.mark(wanted)
                    scope.launch { if (!done.await()) { marked = !wanted; messages.showSnackbar(storageFull) } }
                }
            },
            bottom = url?.let { { Button({ browse(it) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(if (article.fullText == FullText.Limited) R.string.continue_at_publisher else R.string.open_in_browser)) } } },
        ) {
            if (state == ArticleState.Gone) item { Text(stringResource(R.string.article_gone), Modifier.padding(horizontal = ArticleEdge, vertical = 16.dp)) }
            if (article == null) return@Page
            item("head") { TextScale(textSize) { Head(context, article) } }
            itemsIndexed(article.blocks) { _, block -> TextScale(textSize) { BlockView(block, ::browse) } }
            val note = article.fullText.text ?: if (article.blocks.isEmpty()) R.string.no_text else null
            if (note != null) {
                item("note") {
                    TextScale(textSize) {
                        Text(
                            stringResource(note), Modifier.padding(horizontal = ArticleEdge, vertical = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 20.sp,
                        )
                    }
                }
            }
        }
        SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 76.dp))
    }
}

/** What to say below the text. */
@get:StringRes
private val FullText.text: Int?
    get() = when (this) {
        FullText.Complete -> null
        FullText.Loading -> R.string.full_text_loading
        FullText.Limited -> R.string.full_text_limited
        is FullText.Missing -> when (problem) {
            PageProblem.OFFLINE -> R.string.full_text_offline
            PageProblem.REFUSED -> R.string.full_text_refused
            PageProblem.CONSENT -> R.string.full_text_consent
            PageProblem.NO_TEXT, PageProblem.OTHER -> R.string.full_text_failed
        }
    }

@Composable
private fun Head(context: Context, article: ArticleUi) {
    Text(
        "${article.sourceName}, ${context.moment(article.sortAt)}", Modifier.padding(start = ArticleEdge, end = ArticleEdge, top = 12.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp,
    )
    Text(article.title, Modifier.padding(start = ArticleEdge, end = ArticleEdge, top = 10.dp, bottom = 4.dp).semantics { heading() }, style = Headline)
}

@Composable
private fun MarkReadMenu(read: Boolean, toggle: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconAction(R.drawable.ic_more, stringResource(R.string.more_options)) { menu = true }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(
                { Text(stringResource(R.string.mark_read)) }, { menu = false; toggle() }, Modifier.semantics { selected = read },
                trailingIcon = if (read) ({ Icon(painterResource(R.drawable.ic_check), contentDescription = null) }) else null,
            )
        }
    }
}

private fun share(title: String, url: String): Intent = Intent.createChooser(
    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, "$title\n$url"), null,
)
