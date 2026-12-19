package eu.clearfeed.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.ui.article.ArticleScreen
import eu.clearfeed.app.ui.list.ListRoute
import eu.clearfeed.app.ui.list.ListViewModel
import eu.clearfeed.app.ui.sources.AddSourceScreen
import eu.clearfeed.app.ui.sources.AddSourceViewModel
import eu.clearfeed.app.ui.sources.SourcesScreen
import eu.clearfeed.app.ui.sources.SourcesViewModel

private const val LIST = "list"
private const val SOURCES = "sources"
private const val ADD = "add"
private const val ARTICLE = "article:"

/** All screens and the way between them. Without any source, choosing one is the first screen. */
@Composable
fun AppScreens(store: FeedStore, list: ListViewModel, add: AddSourceViewModel, manage: SourcesViewModel) {
    val sources by manage.sources.collectAsStateWithLifecycle()
    var stack by rememberSaveable { mutableStateOf(listOf(LIST)) }
    var choosingFirst by rememberSaveable { mutableStateOf(false) }
    val states = rememberSaveableStateHolder()

    // Nothing is known until the database has answered.
    val known = sources ?: return
    val atStart = stack.size == 1
    LaunchedEffect(atStart, known.isEmpty()) { if (atStart && known.isEmpty()) choosingFirst = true }
    val screen = if (atStart && (choosingFirst || known.isEmpty())) ADD else stack.last()

    fun open(next: String) { stack = stack + next }
    fun close(closed: String) {
        // A second tap while the screen is already going away must not close the one below.
        if (stack.size == 1 || stack.last() != closed) return
        stack = stack.dropLast(1)
        states.removeState(closed)
        if (closed == ADD) add.onClosed()
    }
    BackHandler(enabled = !atStart) { close(stack.last()) }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            states.SaveableStateProvider(screen) {
                when {
                    screen == LIST -> ListRoute(list, openArticle = { if (atStart) open(ARTICLE + it) }, openSources = { open(SOURCES) })
                    screen == SOURCES -> SourcesScreen(manage, add = { open(ADD) }, back = { close(SOURCES) })
                    screen == ADD && atStart -> AddSourceScreen(add, back = null, done = { choosingFirst = false; states.removeState(ADD); add.onClosed() })
                    screen == ADD -> AddSourceScreen(add, back = { close(ADD) }, done = { close(ADD) })
                    else -> ArticleScreen(store, id = screen.removePrefix(ARTICLE).toLong(), back = { close(screen) })
                }
            }
        }
    }
}
