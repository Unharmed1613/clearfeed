package eu.clearfeed.app.ui.sources

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearfeed.app.R
import eu.clearfeed.app.sources.ImportResult

@Composable
fun ImportButton(model: TransferViewModel, added: (List<Long>) -> Unit = {}) {
    val files = LocalContext.current.contentResolver
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.import({ files.openInputStream(uri) }, added) }
    // Any type: file managers do not agree on what such a list is.
    OutlinedButton({ try { picker.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) { model.onNoImport() } }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.import_sources)) }
}

@Composable
fun ExportButton(model: TransferViewModel, enabled: Boolean) {
    val files = LocalContext.current.contentResolver
    val name = stringResource(R.string.source_list_file)
    // "wt" empties a file that is overwritten.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { uri -> if (uri != null) model.export { files.openOutputStream(uri, "wt") } }
    OutlinedButton({ try { picker.launch(name) } catch (_: ActivityNotFoundException) { model.onNoExport() } }, Modifier.heightIn(min = 48.dp), enabled) { Text(stringResource(R.string.export_sources)) }
}

/** Always there, so that TalkBack notices when it gets a text. */
@Composable
fun TransferNoteText(model: TransferViewModel, modifier: Modifier = Modifier) {
    val note by model.note.collectAsStateWithLifecycle()
    Box(modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        val current = note ?: return@Box
        val good = current is TransferNote.Imported && current.result is ImportResult.Done || current == TransferNote.Exported(true)
        Column(Modifier.padding(vertical = 8.dp)) {
            for (line in lines(current)) Text(line, color = if (good) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error, fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun lines(note: TransferNote): List<String> = when (note) {
    TransferNote.StorageFull -> listOf(stringResource(R.string.storage_full))
    is TransferNote.Exported -> listOf(stringResource(if (note.worked) R.string.export_done else R.string.export_failed))
    is TransferNote.Imported -> when (val result = note.result) {
        ImportResult.NotAList -> listOf(stringResource(R.string.not_a_list))
        ImportResult.Unreadable -> listOf(stringResource(R.string.import_unreadable))
        is ImportResult.Done -> listOfNotNull(
            pluralStringResource(R.plurals.sources_added, result.added.size, result.added.size),
            if (result.existing > 0) pluralStringResource(R.plurals.sources_existing, result.existing, result.existing) else null,
            if (result.unusable > 0) pluralStringResource(R.plurals.sources_unusable, result.unusable, result.unusable) else null,
        )
    }
}
