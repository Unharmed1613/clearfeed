package eu.clearfeed.app.ui.sources

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearfeed.app.R
import eu.clearfeed.app.core.url.Urls
import eu.clearfeed.app.sources.Catalog
import eu.clearfeed.app.sources.CatalogGroup
import eu.clearfeed.app.sources.FeedLink
import eu.clearfeed.app.sources.FeedPreview
import eu.clearfeed.app.sources.FindResult
import eu.clearfeed.app.ui.IconAction
import eu.clearfeed.app.ui.MainButton
import eu.clearfeed.app.ui.Page
import eu.clearfeed.app.ui.SectionTitle
import eu.clearfeed.app.ui.monthYear

/** [back] is null at the first start, when there is nothing to go back to; only then there is [openBackup]. */
@Composable
fun AddSourceScreen(model: AddSourceViewModel, transfer: TransferViewModel, back: (() -> Unit)?, openBackup: (() -> Unit)? = null, done: () -> Unit) {
    val sources by model.sources.collectAsStateWithLifecycle()
    val addedHere by model.addedHere.collectAsStateWithLifecycle()
    val search by model.search.collectAsStateWithLifecycle()
    val toRemove by model.toRemove.collectAsStateWithLifecycle()
    val storageFull by model.storageFull.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    val german = LocalConfiguration.current.locales[0].language == "de"
    val feedUrls = sources.map { it.feedUrl }.toSet()

    Page(stringResource(R.string.what_to_read), back, bottom = { MainButton(done, enabled = sources.isNotEmpty()) { Text(stringResource(R.string.done)) } }) {
        item("address") { AddressField(input, { input = it; model.onInputChanged() }, find = { model.find(input) }) }
        if (storageFull) item("full") { StorageFull() }
        item("result") {
            Box(Modifier.fillMaxWidth().padding(horizontal = 22.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                when (val current = search) {
                    Search.Idle -> Unit
                    Search.Running -> Text(stringResource(R.string.searching), Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                    is Search.Done -> when (val result = current.result) {
                        is FindResult.Problem -> Text(stringResource(result.kind.text), Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.error, fontSize = 14.sp, lineHeight = 20.sp)
                        is FindResult.Choice -> Choice(result.feeds, model::choose)
                        is FindResult.Found -> Preview(result.preview, exists = result.preview.feedUrl in feedUrls, add = { model.add(result.preview); input = "" })
                    }
                }
            }
        }
        // What was added by its address has no place among the suggestions.
        val typed = sources.filter { source -> source.id in addedHere && Catalog.feeds.none { it.feedUrl == source.feedUrl } }
        items(typed, key = { "source:${it.id}" }) { source -> FeedRow(source.name, Urls.host(source.siteUrl ?: source.feedUrl), true) { model.toggle(source) } }

        for ((group, feeds) in Catalog.sections(german)) {
            item(group.name) { Text(stringResource(group.text), Modifier.padding(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 4.dp).semantics { heading() }, style = SectionTitle) }
            items(feeds, key = { it.feedUrl }) { feed -> FeedRow(feed.name, feed.host, feed.feedUrl in feedUrls) { model.toggle(feed) } }
        }
        item("import") {
            Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 24.dp)) {
                ImportButton(transfer, model::onImported)
                TransferNoteText(transfer)
                if (openBackup != null) OutlinedButton(openBackup, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.restore_backup)) }
            }
        }
    }

    toRemove?.let { RemoveDialog(it.name, remove = { model.onRemoveAnswered(true) }, cancel = { model.onRemoveAnswered(false) }) }
}

@Composable
private fun AddressField(input: String, change: (String) -> Unit, find: () -> Unit) {
    val focus = LocalFocusManager.current
    fun submit() { focus.clearFocus(); find() }
    OutlinedTextField(
        input, change, Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp),
        label = { Text(stringResource(R.string.address_label)) },
        trailingIcon = { if (input.isNotBlank()) IconAction(R.drawable.ic_search, stringResource(R.string.find_feed)) { submit() } },
        singleLine = true, shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
    )
}

@Composable
private fun FeedRow(name: String, host: String, chosen: Boolean, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().toggleable(chosen, role = Role.Checkbox) { toggle() }.heightIn(min = 60.dp).padding(horizontal = 22.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(name, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
            Text(host, color = colors.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val mark = Modifier.size(30.dp).clip(CircleShape)
        Box(if (chosen) mark.background(colors.primary) else mark.border(1.5.dp, colors.outline, CircleShape), Alignment.Center) {
            Icon(
                painterResource(if (chosen) R.drawable.ic_check else R.drawable.ic_add), contentDescription = null,
                modifier = Modifier.size(18.dp), tint = if (chosen) colors.onPrimary else colors.primary,
            )
        }
    }
}

@Composable
private fun Choice(feeds: List<FeedLink>, choose: (FeedLink) -> Unit) = Column(Modifier.padding(vertical = 8.dp)) {
    Text(stringResource(R.string.choose_feed), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
    for (feed in feeds) {
        Box(Modifier.fillMaxWidth().clickable { choose(feed) }.heightIn(min = 48.dp), Alignment.CenterStart) {
            Text(feed.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Preview(preview: FeedPreview, exists: Boolean, add: () -> Unit) {
    val context = LocalContext.current
    Surface(Modifier.fillMaxWidth().padding(vertical = 8.dp), RoundedCornerShape(20.dp), MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.padding(18.dp)) {
            Text(preview.title, style = SectionTitle)
            for (title in preview.newest) {
                Text(title, Modifier.padding(top = 8.dp), fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val note = preview.outdatedSince?.let { stringResource(R.string.newest_article, context.monthYear(it)) }
                ?: if (preview.newest.isEmpty()) stringResource(R.string.empty_feed) else null
            note?.let { Text(it, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error, fontSize = 14.sp, lineHeight = 19.sp) }
            if (exists) Text(stringResource(R.string.already_added), Modifier.padding(top = 14.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            else MainButton(add, Modifier.padding(top = 14.dp)) { Text(stringResource(R.string.add)) }
        }
    }
}

@get:StringRes
private val CatalogGroup.text
    get() = when (this) {
        CatalogGroup.NEWS -> R.string.group_news
        CatalogGroup.TECH -> R.string.group_tech
        CatalogGroup.GOOD_NEWS -> R.string.group_good_news
        CatalogGroup.INTERNATIONAL -> R.string.group_international
    }

@get:StringRes
private val FindResult.Problem.Kind.text
    get() = when (this) {
        FindResult.Problem.Kind.INVALID_ADDRESS -> R.string.problem_invalid
        FindResult.Problem.Kind.HTTP_ONLY -> R.string.problem_http
        FindResult.Problem.Kind.NO_FEED -> R.string.problem_no_feed
        FindResult.Problem.Kind.REFUSED -> R.string.problem_refused
        FindResult.Problem.Kind.OFFLINE -> R.string.problem_offline
        FindResult.Problem.Kind.OTHER -> R.string.problem_other
    }
