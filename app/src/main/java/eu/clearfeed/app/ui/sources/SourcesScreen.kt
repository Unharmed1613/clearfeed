package eu.clearfeed.app.ui.sources

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearfeed.app.R
import eu.clearfeed.app.data.LoadError
import eu.clearfeed.app.data.Source
import eu.clearfeed.app.ui.Page
import eu.clearfeed.app.ui.SourceSquare
import eu.clearfeed.app.ui.moment

@Composable
fun SourcesScreen(model: SourcesViewModel, add: () -> Unit, back: () -> Unit) {
    val sources by model.sources.collectAsStateWithLifecycle()
    val storageFull by model.storageFull.collectAsStateWithLifecycle()
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }

    Page(stringResource(R.string.sources), back, bottom = { Button(add, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.add_source)) } }) {
        if (storageFull) item("full") { StorageFull() }
        val known = sources.orEmpty()
        if (known.isEmpty()) item { Text(stringResource(R.string.no_sources), Modifier.padding(horizontal = 22.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(known.sortedBy { it.name.lowercase() }, key = { it.id }) { source ->
            SourceRow(source, Modifier.animateItem(), rename = { renaming = source.id }, remove = { removing = source.id })
        }
    }

    sources?.find { it.id == renaming }?.let { source ->
        RenameDialog(source.name, save = { model.rename(source.id, it); renaming = null }, cancel = { renaming = null })
    }
    sources?.find { it.id == removing }?.let { source ->
        RemoveDialog(source.name, remove = { model.remove(source.id); removing = null }, cancel = { removing = null })
    }
}

@Composable
private fun SourceRow(source: Source, modifier: Modifier, rename: () -> Unit, remove: () -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.more_options)) { menu = true }.heightIn(min = 56.dp).padding(horizontal = 22.dp, vertical = 10.dp),
        ) {
            // As high as the first line of the name, whatever the font size.
            Box(Modifier.height(with(LocalDensity.current) { 21.sp.toDp() }), Alignment.Center) { SourceSquare(source.colorIndex) }
            Column(Modifier.padding(start = 14.dp)) {
                Text(source.name, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
                source.lastError?.let { Text(stringResource(it.text), color = MaterialTheme.colorScheme.error, fontSize = 13.sp, lineHeight = 18.sp) }
                val loaded = source.lastSuccessAt
                if (loaded != null || source.lastError == null) {
                    Text(
                        if (loaded != null) stringResource(R.string.last_loaded, context.moment(loaded)) else stringResource(R.string.not_loaded_yet),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp,
                    )
                }
            }
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.rename)) }, { menu = false; rename() })
            DropdownMenuItem({ Text(stringResource(R.string.remove)) }, { menu = false; remove() })
        }
    }
}

@Composable
fun StorageFull() = Text(
    stringResource(R.string.storage_full), Modifier.padding(horizontal = 22.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
    color = MaterialTheme.colorScheme.error, fontSize = 14.sp, lineHeight = 20.sp,
)

@get:StringRes
private val LoadError.text
    get() = when (this) {
        LoadError.OFFLINE -> R.string.error_offline
        LoadError.TIMEOUT -> R.string.error_timeout
        LoadError.REFUSED -> R.string.error_refused
        LoadError.NOT_FOUND -> R.string.error_not_found
        LoadError.SERVER -> R.string.error_server
        LoadError.NOT_A_FEED -> R.string.error_not_a_feed
        LoadError.TOO_LARGE -> R.string.error_too_large
        LoadError.OTHER -> R.string.error_other
    }

@Composable
private fun RenameDialog(current: String, save: (String) -> Unit, cancel: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(R.string.rename)) },
        text = { OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true) },
        confirmButton = { TextButton({ save(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(cancel) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun RemoveDialog(name: String, remove: () -> Unit, cancel: () -> Unit) = AlertDialog(
    onDismissRequest = cancel,
    title = { Text(stringResource(R.string.remove_question, name)) },
    text = { Text(stringResource(R.string.remove_text)) },
    confirmButton = { TextButton(remove) { Text(stringResource(R.string.remove)) } },
    dismissButton = { TextButton(cancel) { Text(stringResource(R.string.cancel)) } },
)
