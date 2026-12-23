package eu.clearfeed.app.ui.read

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearfeed.app.R
import eu.clearfeed.app.ui.Page
import eu.clearfeed.app.ui.SectionTitle
import eu.clearfeed.app.ui.list.ArticleRow
import eu.clearfeed.app.ui.list.CloseUp
import eu.clearfeed.app.ui.list.DayHeading
import eu.clearfeed.app.ui.list.Edge
import eu.clearfeed.app.ui.list.Row
import eu.clearfeed.app.ui.list.RowAction
import eu.clearfeed.app.ui.list.StorageFullBar
import eu.clearfeed.app.ui.shortMoment

@Composable
fun ReadScreen(model: ReadViewModel, openArticle: (Long) -> Unit, back: () -> Unit) {
    val rows = model.rows.collectAsStateWithLifecycle().value ?: return
    val storageFull by model.storageFull.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Page(stringResource(R.string.read), back, bottom = if (storageFull) ({ StorageFullBar(model::onStorageFullExpired) }) else null) {
        item("note") { Text(stringResource(R.string.read_note), Modifier.padding(horizontal = Edge), MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp) }
        if (rows.isEmpty()) item("empty") { Text(stringResource(R.string.nothing_read), Modifier.padding(start = Edge, end = Edge, top = 72.dp), style = SectionTitle) }
        items(rows, key = { if (it is Row.Item) it.item.id else (it as Row.Day).label.toString() }, contentType = { it::class }) { row ->
            when (row) {
                is Row.Day -> DayHeading(row.label, Modifier.animateItem(placementSpec = CloseUp))
                is Row.Item -> ArticleRow(
                    row.item, context.shortMoment(row.item.sortAt), RowAction.UNREAD, Modifier.animateItem(placementSpec = CloseUp),
                    open = { openArticle(row.item.id) }, act = { model.onUnread(row.item.id) }, quiet = true,
                )
            }
        }
    }
}
