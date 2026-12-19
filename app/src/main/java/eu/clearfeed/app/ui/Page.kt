package eu.clearfeed.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import eu.clearfeed.app.R

/** A screen with a fixed row of actions on top, scrolling content and its main button always in reach. */
@Composable
fun Page(
    title: String?, back: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null, content: LazyListScope.() -> Unit,
) {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = ContentWidth).fillMaxSize().padding(top = insets.calculateTopPadding())) {
            if (back != null) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconAction(R.drawable.ic_back, stringResource(R.string.back), onClick = back)
                    Spacer(Modifier.weight(1f))
                    actions()
                }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = insets.calculateBottomPadding() + if (bottom != null) 104.dp else 24.dp)) {
                if (title != null) item("title") { Text(title, Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 12.dp).semantics { heading() }, style = ScreenTitle) }
                content()
            }
        }
        if (bottom != null) BottomArea(Modifier.align(Alignment.BottomCenter), content = bottom)
    }
}

/** Lets the content fade out behind the buttons at the lower edge. */
@Composable
fun BottomArea(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val ground = MaterialTheme.colorScheme.surface
    Column(
        modifier.fillMaxWidth().background(Brush.verticalGradient(0f to ground.copy(alpha = 0f), 0.4f to ground))
            .padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + 12.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally, content,
    )
}
