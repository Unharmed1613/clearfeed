package eu.clearfeed.app.ui.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearfeed.app.R
import eu.clearfeed.app.ui.BottomArea
import eu.clearfeed.app.ui.ContentWidth
import eu.clearfeed.app.ui.IconAction
import eu.clearfeed.app.ui.ScreenTitle
import eu.clearfeed.app.ui.SectionTitle
import eu.clearfeed.app.ui.moment
import eu.clearfeed.app.ui.time
import kotlin.math.sign
import kotlinx.coroutines.launch

@Composable
fun ListRoute(model: ListViewModel, openArticle: (Long) -> Unit, openSources: () -> Unit, openRead: () -> Unit, openSettings: () -> Unit) {
    val ui by model.ui.collectAsStateWithLifecycle()
    ui?.let { ListScreen(it, model, openArticle, openSources, openRead, openSettings) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListScreen(ui: ListUi, model: ListViewModel, openArticle: (Long) -> Unit, openSources: () -> Unit, openRead: () -> Unit, openSettings: () -> Unit) {
    val context = LocalContext.current
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val ground = MaterialTheme.colorScheme.surface

    LaunchedEffect(list) { snapshotFlow { list.atTop }.collect(model::onAtTop) }

    Box(Modifier.fillMaxSize().background(ground), Alignment.TopCenter) {
        PullToRefreshBox(
            // The sign belongs to the pull; loading by itself only shows as a word under the title.
            isRefreshing = ui.pulled,
            onRefresh = model::onPull,
            modifier = Modifier.widthIn(max = ContentWidth).fillMaxSize(),
        ) {
            LazyColumn(
                Modifier.fillMaxSize(), list,
                contentPadding = PaddingValues(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding() + 128.dp),
            ) {
                // Always the first row, so that articles arriving at the top push in below it and stay visible.
                item("header") { Header(ui, model::onPull, openSources, openRead, openSettings) }
                items(ui.rows, key = { if (it is Row.Item) it.item.id else (it as Row.Day).label.toString() }, contentType = { it::class }) { row ->
                    when (row) {
                        is Row.Day -> DayHeading(row.label, Modifier.animateItem(placementSpec = CloseUp))
                        is Row.Item -> ArticleRow(
                            row.item, context.time(row.item.sortAt), RowAction.READ, Modifier.animateItem(placementSpec = CloseUp),
                            open = { openArticle(row.item.id) }, act = { model.onRead(row.item.id) },
                        )
                    }
                }
            }
        }

        // Keeps the clock and battery readable while articles scroll beneath them.
        Spacer(Modifier.fillMaxWidth().height(insets.calculateTopPadding()).background(ground.copy(alpha = 0.92f)))

        AnimatedVisibility(ui.waiting > 0, Modifier.padding(top = insets.calculateTopPadding() + 8.dp), enter = fadeIn(), exit = fadeOut()) {
            // Keeps its number while fading out.
            var shown by remember { mutableIntStateOf(ui.waiting) }
            if (ui.waiting > 0) shown = ui.waiting
            Button({ scope.launch { list.scrollToItem(0) } }, Modifier.heightIn(min = 48.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(pluralStringResource(R.plurals.waiting, shown, shown))
            }
        }

        BottomArea(Modifier.align(Alignment.BottomCenter)) {
            if (ui.storageFull) StorageFullBar(model::onStorageFullExpired)
            ui.undo?.let { UndoBar(it, model::onUndo, expired = { model.onUndoExpired(it) }) }
            if (ui.count > 0) {
                Button({ model.onAllRead(ui.count, ui.horizonId) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.mark_all_read)) }
            }
        }
    }
}

private val LazyListState.atTop get() = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0

@Composable
private fun Header(ui: ListUi, refresh: () -> Unit, openSources: () -> Unit, openRead: () -> Unit, openSettings: () -> Unit) {
    val context = LocalContext.current
    val refreshLabel = stringResource(R.string.refresh)
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = Edge, end = 8.dp, top = 14.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.today), style = ScreenTitle,
                modifier = Modifier.weight(1f).semantics { heading(); customActions = listOf(CustomAccessibilityAction(refreshLabel) { refresh(); true }) },
            )
            Box {
                IconAction(R.drawable.ic_more, stringResource(R.string.more_options)) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(stringResource(R.string.sources)) }, { menu = false; openSources() })
                    DropdownMenuItem({ Text(stringResource(R.string.read)) }, { menu = false; openRead() })
                    DropdownMenuItem({ Text(stringResource(R.string.settings)) }, { menu = false; openSettings() })
                }
            }
        }
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ui.count > 0) Text(pluralStringResource(R.plurals.new_count, ui.count, ui.count), color = quiet, fontSize = 13.sp)
            if (ui.loading) Text(stringResource(R.string.loading), color = quiet, fontSize = 13.sp)
        }
        if (ui.offline && !ui.loading) {
            Text(stringResource(R.string.nothing_loaded), Modifier.padding(top = 8.dp, end = Edge), color = MaterialTheme.colorScheme.error, fontSize = 13.sp, lineHeight = 18.sp)
        }
        // Before the first load there was nothing to read.
        if (ui.count == 0 && ui.lastLoadedAt != null) {
            Text(stringResource(R.string.all_read), Modifier.padding(top = 72.dp), style = SectionTitle)
            Text(stringResource(R.string.last_loaded, context.moment(ui.lastLoadedAt)), Modifier.padding(top = 6.dp), color = quiet, fontSize = 13.sp)
        }
    }
}

@Composable
private fun UndoBar(undo: Undo, onUndo: () -> Unit, expired: () -> Unit) {
    Expire(undo, containsControls = true, expired)
    Bar {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(pluralStringResource(R.plurals.marked_read, undo.count, undo.count), Modifier.weight(1f, fill = false).padding(vertical = 8.dp), fontSize = 14.sp, lineHeight = 20.sp)
            Spacer(Modifier.width(8.dp))
            TextButton(onUndo, Modifier.heightIn(min = 48.dp), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary)) {
                Text(stringResource(R.string.undo))
            }
        }
    }
}
