package eu.clearfeed.app.ui.list

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import eu.clearfeed.app.R
import eu.clearfeed.app.data.ListItem
import eu.clearfeed.app.ui.SectionTitle
import eu.clearfeed.app.ui.SourceSquare
import eu.clearfeed.app.ui.date
import eu.clearfeed.app.ui.theme.Plain
import eu.clearfeed.app.ui.time
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val Edge = 22.dp
private val Meta = TextStyle(fontFamily = Plain, fontSize = 12.sp, lineHeight = 16.sp)
private val Title = TextStyle(fontFamily = Plain, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em)
private const val BAR_MS = 5_000L

/** Quick, because the next swipe may already be on its way to the row that moves up. */
internal val CloseUp = spring(stiffness = 1_500f, visibilityThreshold = IntOffset.VisibilityThreshold)

@Composable
internal fun DayHeading(label: DayLabel, modifier: Modifier) {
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

/** What swiping, the menu and TalkBack do with an article. */
enum class RowAction(@StringRes val label: Int, @DrawableRes val icon: Int) { READ(R.string.mark_read, R.drawable.ic_check), UNREAD(R.string.mark_unread, R.drawable.ic_unread) }

@Composable
internal fun ArticleRow(item: ListItem, time: String, action: RowAction, modifier: Modifier, open: () -> Unit, act: () -> Deferred<Boolean>, quiet: Boolean = false) {
    val haptics = LocalHapticFeedback.current
    val label = stringResource(action.label)
    var menu by remember { mutableStateOf(false) }
    SwipeAway(modifier, action.icon, act) {
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .combinedClickable(
                    onLongClickLabel = stringResource(R.string.more_options),
                    onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
                    onClick = open,
                )
                .semantics { customActions = listOf(CustomAccessibilityAction(label) { act(); true }) }
                .padding(horizontal = Edge, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SourceSquare(item.colorIndex)
                Text(
                    item.sourceName, Modifier.weight(1f).padding(start = 7.dp, end = 12.dp), style = Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(time, style = Meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                item.title, Modifier.padding(top = 3.dp), style = Title, color = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            DropdownMenu(menu, { menu = false }) { DropdownMenuItem({ Text(label) }, { menu = false; act() }) }
        }
    }
}

/**
 * Follows the finger to either side and reports [swiped] as soon as it is let go far enough.
 * The row then slides out by itself and cannot be caught again, so that quick swipes in a row all count.
 * It comes back if [swiped] did not work.
 */
@Composable
private fun SwipeAway(modifier: Modifier, @DrawableRes icon: Int, swiped: () -> Deferred<Boolean>, content: @Composable () -> Unit) {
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
                    painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(if (offset.value > 0) Alignment.CenterStart else Alignment.CenterEnd),
                )
            }
        }
        Box(Modifier.graphicsLayer { translationX = offset.value }) { content() }
    }
}

@Composable
internal fun StorageFullBar(expired: () -> Unit) {
    Expire(Unit, containsControls = false, expired)
    Bar { Text(stringResource(R.string.storage_full), Modifier.padding(horizontal = 20.dp, vertical = 14.dp), fontSize = 14.sp, lineHeight = 20.sp) }
}

/** Longer for people who set their phone to give them more time. */
@Composable
internal fun Expire(key: Any, containsControls: Boolean, expired: () -> Unit) {
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(key) {
        delay(accessibility?.calculateRecommendedTimeoutMillis(BAR_MS, containsIcons = false, containsText = true, containsControls = containsControls) ?: BAR_MS)
        expired()
    }
}

@Composable
internal fun Bar(content: @Composable () -> Unit) =
    Surface(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, RoundedCornerShape(24.dp), MaterialTheme.colorScheme.inverseSurface, content = content)
