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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.net.PageSource
import eu.clearfeed.app.ui.article.ArticleScreen
import eu.clearfeed.app.ui.backup.BackupScreen
import eu.clearfeed.app.ui.backup.BackupViewModel
import eu.clearfeed.app.ui.list.ListRoute
import eu.clearfeed.app.ui.list.ListViewModel
import eu.clearfeed.app.ui.read.ReadScreen
import eu.clearfeed.app.ui.read.ReadViewModel
import eu.clearfeed.app.ui.settings.SettingsScreen
import eu.clearfeed.app.ui.settings.SettingsViewModel
import eu.clearfeed.app.ui.sources.AddSourceScreen
import eu.clearfeed.app.ui.sources.AddSourceViewModel
import eu.clearfeed.app.ui.sources.SourcesScreen
import eu.clearfeed.app.ui.sources.SourcesViewModel
import eu.clearfeed.app.ui.sources.TransferViewModel

private const val LIST = "list"
private const val SOURCES = "sources"
private const val READ = "read"
private const val SETTINGS = "settings"
private const val BACKUP = "backup"
private const val ADD = "add"
private const val ARTICLE = "article:"

/** Keeps an opened article while the phone turns, but not longer than it is open: closing it ends its request. */
private class OpenedArticle : ViewModel(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    override fun onCleared() = viewModelStore.clear()
}

/** What the screens show and do, apart from the opened article. */
class Models(
    val list: ListViewModel, val add: AddSourceViewModel, val sources: SourcesViewModel, val read: ReadViewModel, val settings: SettingsViewModel, val transfer: TransferViewModel,
    val backup: BackupViewModel,
)

/** All screens and the way between them. Without any source, choosing one is the first screen. */
@Composable
fun AppScreens(store: FeedStore, pages: PageSource, models: Models) {
    val sources by models.sources.sources.collectAsStateWithLifecycle()
    var stack by rememberSaveable { mutableStateOf(listOf(LIST)) }
    var choosingFirst by rememberSaveable { mutableStateOf(false) }
    val states = rememberSaveableStateHolder()
    val opened = viewModel { OpenedArticle() }

    // Nothing is known until the database has answered.
    val known = sources ?: return
    val chosen = models.settings.values.collectAsStateWithLifecycle().value ?: return
    val atStart = stack.size == 1
    LaunchedEffect(atStart, known.isEmpty()) { if (atStart && known.isEmpty()) choosingFirst = true }
    val screen = if (atStart && (choosingFirst || known.isEmpty())) ADD else stack.last()

    // Only the screen on top opens another one: a second tap on its way out must not count.
    fun open(from: String, next: String) { if (stack.last() == from) stack = stack + next }
    fun addClosed() { models.add.onClosed(); models.transfer.onClosed() }
    fun close(closed: String) {
        // A second tap while the screen is already going away must not close the one below.
        if (stack.size == 1 || stack.last() != closed) return
        stack = stack.dropLast(1)
        states.removeState(closed)
        if (closed == ADD) addClosed()
        if (closed == SETTINGS) { models.settings.onStorageFullShown(); models.transfer.onClosed() }
        if (closed == BACKUP) {
            models.backup.onClosed()
            // Opened from the first screen: with the sources back, there is nothing to choose any more.
            if (stack.size == 1 && !sources.isNullOrEmpty()) choosingFirst = false
        }
        if (closed.startsWith(ARTICLE)) opened.viewModelStore.clear()
    }
    BackHandler(enabled = !atStart) { close(stack.last()) }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            states.SaveableStateProvider(screen) {
                when {
                    screen == LIST -> ListRoute(
                        models.list, openArticle = { open(LIST, ARTICLE + it) }, openSources = { open(LIST, SOURCES) }, openRead = { open(LIST, READ) },
                        openSettings = { open(LIST, SETTINGS) },
                    )
                    screen == READ -> ReadScreen(models.read, openArticle = { open(READ, ARTICLE + it) }, back = { close(READ) })
                    screen == SOURCES -> SourcesScreen(models.sources, add = { open(SOURCES, ADD) }, back = { close(SOURCES) })
                    screen == SETTINGS -> SettingsScreen(models.settings, models.transfer, hasSources = known.isNotEmpty(), openBackup = { open(SETTINGS, BACKUP) }, back = { close(SETTINGS) })
                    screen == BACKUP -> BackupScreen(models.backup, hasSources = known.isNotEmpty(), back = { close(BACKUP) })
                    screen == ADD && atStart -> AddSourceScreen(models.add, models.transfer, back = null, openBackup = { open(LIST, BACKUP) }, done = { choosingFirst = false; states.removeState(ADD); addClosed() })
                    screen == ADD -> AddSourceScreen(models.add, models.transfer, back = { close(ADD) }, done = { close(ADD) })
                    else -> CompositionLocalProvider(LocalViewModelStoreOwner provides opened) {
                        ArticleScreen(
                            store, pages, id = screen.removePrefix(ARTICLE).toLong(), chosen.textSize, models.settings::onTextSize, back = { close(screen) },
                        )
                    }
                }
            }
        }
    }
}
