package eu.clearfeed.app.ui.list

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearfeed.app.R
import eu.clearfeed.app.data.ListItem
import eu.clearfeed.app.ui.BottomArea
import eu.clearfeed.app.ui.ContentWidth
import eu.clearfeed.app.ui.IconAction
import eu.clearfeed.app.ui.ScreenTitle
import eu.clearfeed.app.ui.SectionTitle
import eu.clearfeed.app.ui.SourceSquare
import eu.clearfeed.app.ui.date
import eu.clearfeed.app.ui.moment
import eu.clearfeed.app.ui.time
import eu.clearfeed.app.ui.theme.Plain
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private val Edge = 22.dp
private val Meta = TextStyle(fontFamily = Plain, fontSize = 12.sp, lineHeight = 16.sp)
private val Title = TextStyle(fontFamily = Plain, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em)
private const val BAR_MS = 5_000L

/** Quick, because the next swipe may already be on its way to the row that moves up. */
private val CloseUp = spring(stiffness = 1_500f, visibilityThreshold = IntOffset.VisibilityThreshold)

@Composable
fun ListRoute(model: ListViewModel, openArticle: (Long) -> Unit, openSources: () -> Unit) {
    val ui by model.ui.collectAsStateWithLifecycle()
    ui?.let { ListScreen(it, model, openArticle, openSources) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListScreen(ui: ListUi, model: ListViewModel, openArticle: (Long) -> Unit, openSources: () -> Unit) {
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
                item("header") { Header(ui, model::onPull, openSources) }
                items(ui.rows, key = { if (it is Row.Item) it.item.id else (it as Row.Day).label.toString() }, contentType = { it::class }) { row ->
                    when (row) {
                        is Row.Day -> DayHeading(row.label, Modifier.animateItem(placementSpec = CloseUp))
                        is Row.Item -> ArticleRow(row.item, Modifier.animateItem(placementSpec = CloseUp), open = { openArticle(row.item.id) }, markRead = { model.onRead(row.item.id) })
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
private fun Header(ui: ListUi, refresh: () -> Unit, openSources: () -> Unit) {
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
private fun DayHeading(label: DayLabel, modifier: Modifier) {
    val context = LocalContext.current
    Text(
        when (label) {
            DayLabel.Today -> stringResource(R.string.today)
            DayLabel.Yesterday -> stringResource(R.string.yesterday)
            is DayLabel.Date -> context.date(label.date)
        },
        modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 6.dp).semantics { heading() }, style = SectionTitle,
    )
}

@Composable
private fun ArticleRow(item: ListItem, modifier: Modifier, open: () -> Unit, markRead: () -> Deferred<Boolean>) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val markReadLabel = stringResource(R.string.mark_read)
    var menu by remember { mutableStateOf(false) }
    SwipeAway(modifier, markRead) {
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .combinedClickable(
                    onLongClickLabel = stringResource(R.string.more_options),
                    onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
                    onClick = open,
                )
                .semantics { customActions = listOf(CustomAccessibilityAction(markReadLabel) { markRead(); true }) }
                .padding(horizontal = Edge, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SourceSquare(item.colorIndex)
                Text(
                    item.sourceName, Modifier.weight(1f).padding(start = 7.dp, end = 12.dp), style = Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(context.time(item.sortAt), style = Meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(item.title, Modifier.padding(top = 3.dp), style = Title, maxLines = 3, overflow = TextOverflow.Ellipsis)
            DropdownMenu(menu, { menu = false }) { DropdownMenuItem({ Text(markReadLabel) }, { menu = false; markRead() }) }
        }
    }
}

/**
 * Follows the finger to either side and reports [swiped] as soon as it is let go far enough.
 * The row then slides out by itself and cannot be caught again, so that quick swipes in a row all count.
 * It comes back if [swiped] did not work.
 */
@Composable
private fun SwipeAway(modifier: Modifier, swiped: () -> Deferred<Boolean>, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f, visibilityThreshold = 1f) }
    var width by remember { mutableIntStateOf(0) }
    var leaving by remember { mutableStateOf(false) }
    val fling = with(LocalDensity.current) { 500.dp.toPx() }
    Box(
        modifier.fillMaxWidth().onSizeChanged { width = it.width; offset.updateBounds(-width.toFloat(), width.toFloat()) }.draggable(
            rememberDraggableState { delta -> scope.launch { offset.snapTo(offset.value + delta) } },
            Orientation.Horizontal, enabled = !leaving,
            onDragStopped = { velocity ->
                val direction = sign(offset.value)
                val away = abs(offset.value) > width * 0.35f && velocity * direction > -fling || velocity * direction > fling
                // Not tied to the gesture, which ends when another finger comes down.
                val slide = scope.launch { offset.animateTo(if (away) direction * width else 0f, initialVelocity = velocity) }
                if (away) {
                    leaving = true
                    val done = swiped()
                    scope.launch {
                        if (done.await()) return@launch
                        slide.join()
                        offset.animateTo(0f)
                        leaving = false
                    }
                }
            },
        ),
    ) {
        if (offset.value != 0f) {
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 28.dp)) {
                Icon(
                    painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(if (offset.value > 0) Alignment.CenterStart else Alignment.CenterEnd),
                )
            }
        }
        Box(Modifier.graphicsLayer { translationX = offset.value }) { content() }
    }
}

@Composable
private fun StorageFullBar(expired: () -> Unit) {
    Expire(Unit, containsControls = false, expired)
    Bar { Text(stringResource(R.string.storage_full), Modifier.padding(horizontal = 20.dp, vertical = 14.dp), fontSize = 14.sp, lineHeight = 20.sp) }
}

/** Longer for people who set their phone to give them more time. */
@Composable
private fun Expire(key: Any, containsControls: Boolean, expired: () -> Unit) {
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(key) {
        delay(accessibility?.calculateRecommendedTimeoutMillis(BAR_MS, containsIcons = false, containsText = true, containsControls = containsControls) ?: BAR_MS)
        expired()
    }
}

@Composable
private fun Bar(content: @Composable () -> Unit) =
    Surface(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, RoundedCornerShape(24.dp), MaterialTheme.colorScheme.inverseSurface, content = content)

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
