package eu.clearfeed.app.ui.backup

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearfeed.app.R
import eu.clearfeed.app.backup.RestoreResult
import eu.clearfeed.app.backup.cloud.CloudBackup
import eu.clearfeed.app.backup.cloud.CloudCopy
import eu.clearfeed.app.backup.cloud.CloudLink
import eu.clearfeed.app.backup.cloud.CloudProblem
import eu.clearfeed.app.backup.cloud.CloudService
import eu.clearfeed.app.ui.Page
import eu.clearfeed.app.ui.list.Bar
import eu.clearfeed.app.ui.list.Expire
import eu.clearfeed.app.ui.moment
import eu.clearfeed.app.ui.settings.Group
import eu.clearfeed.app.ui.settings.Quiet
import eu.clearfeed.app.ui.settings.Side
import eu.clearfeed.app.ui.settings.SwitchRow
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun BackupScreen(model: BackupViewModel, hasSources: Boolean, back: () -> Unit) {
    val googleOn by model.googleOn.collectAsStateWithLifecycle()
    val link by model.link.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val note by model.note.collectAsStateWithLifecycle()
    val copies by model.copies.collectAsStateWithLifecycle()
    SignInSteps(model)
    // At the lower edge: the buttons are further down than one screen.
    Page(stringResource(R.string.backup), back, bottom = if (note != null || busy) ({ NoteBar(note, model::onNoteShown) }) else null) {
        item("about") { Quiet(stringResource(R.string.backup_about)) }
        item("file") {
            Group(R.string.backup_file)
            FileButtons(model, hasSources, enabled = !busy)
        }
        item("google") {
            Group(R.string.google_backup)
            SwitchRow(R.string.google_backup_switch, R.string.google_backup_note, googleOn, model::onGoogle)
        }
        val connected = link
        if (connected != null) item("cloud") { Connected(connected, model, hasSources, enabled = !busy) }
        else if (model.services.isNotEmpty()) item("cloud") { Services(model, enabled = !busy) }
    }
    copies?.let { CopiesDialog(it, model::restore, model::onCopiesClosed) }
}

@Composable
private fun SignInSteps(model: BackupViewModel) {
    val context = LocalContext.current
    val window = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result -> model.onWindowAnswer(result.data.takeIf { result.resultCode == Activity.RESULT_OK }) }
    LaunchedEffect(model) {
        model.steps.collect { step ->
            try {
                when (step) {
                    is SignInStep.Page -> context.startActivity(Intent(Intent.ACTION_VIEW, step.url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
                    is SignInStep.Window -> window.launch(IntentSenderRequest.Builder(step.intent).build())
                }
            } catch (_: ActivityNotFoundException) { model.onNoBrowser() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Buttons(content: @Composable () -> Unit) = FlowRow(Side.padding(top = 4.dp), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(4.dp)) { content() }

@Composable
private fun Action(label: String, enabled: Boolean, act: () -> Unit) = OutlinedButton(act, Modifier.heightIn(min = 48.dp), enabled) { Text(label) }

@Composable
private fun FileButtons(model: BackupViewModel, hasSources: Boolean, enabled: Boolean) {
    val files = LocalContext.current.contentResolver
    // "wt" empties a file that is overwritten.
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) model.export { files.openOutputStream(uri, "wt") } }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.import { files.openInputStream(uri) } }
    Buttons {
        Action(stringResource(R.string.save_backup), enabled && hasSources) {
            try { save.launch(CloudBackup.PREFIX + LocalDate.now() + CloudBackup.SUFFIX) } catch (_: ActivityNotFoundException) { model.onNoPicker(saving = true) }
        }
        // Any type: file managers do not agree on what a JSON file is.
        Action(stringResource(R.string.open_backup), enabled) { try { open.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) { model.onNoPicker(saving = false) } }
    }
}

@Composable
private fun Services(model: BackupViewModel, enabled: Boolean) = Column {
    Group(R.string.cloud)
    Quiet(stringResource(R.string.cloud_note))
    if (CloudService.KOOFR in model.services) Quiet(stringResource(R.string.koofr_note))
    Buttons { for (service in model.services) Action(stringResource(R.string.connect, service.label), enabled) { model.connect(service) } }
}

@Composable
private fun Connected(link: CloudLink, model: BackupViewModel, hasSources: Boolean, enabled: Boolean) = Column {
    val colors = MaterialTheme.colorScheme
    Group(R.string.cloud)
    Column(Side.padding(vertical = 8.dp)) {
        Text(stringResource(R.string.connected, link.service.label), fontSize = 16.sp, lineHeight = 21.sp)
        val last = link.lastAt?.let { stringResource(R.string.last_backup, LocalContext.current.moment(it)) } ?: stringResource(R.string.no_backup_yet)
        for (line in listOfNotNull(link.account, last)) Text(line, color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
        link.problem?.let { Text(stringResource(R.string.last_backup_failed, stringResource(it.text)), color = colors.error, fontSize = 13.sp, lineHeight = 18.sp) }
    }
    Buttons {
        // Signing in again replaces the connection that no longer works.
        if (link.problem == CloudProblem.SIGNED_OUT) Action(stringResource(R.string.connect_again), enabled) { model.connect(link.service) }
        Action(stringResource(R.string.back_up_now), enabled && hasSources, model::backUp)
        Action(stringResource(R.string.restore), enabled, model::showCopies)
        Action(stringResource(R.string.disconnect), enabled, model::disconnect)
    }
    Quiet(stringResource(R.string.daily_note, CloudBackup.KEEP))
}

@Composable
private fun CopiesDialog(copies: List<CloudCopy>, restore: (CloudCopy) -> Unit, cancel: () -> Unit) = AlertDialog(
    onDismissRequest = cancel,
    title = { Text(stringResource(R.string.which_backup)) },
    text = {
        LazyColumn {
            item { Text(stringResource(R.string.restore_note), Modifier.padding(bottom = 8.dp)) }
            items(copies, key = { it.file.id }) { copy ->
                val at = LocalContext.current.moment(copy.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                Box(Modifier.fillMaxWidth().clickable(role = Role.Button) { restore(copy) }.heightIn(min = 48.dp), Alignment.CenterStart) { Text(at, fontSize = 16.sp) }
            }
        }
    },
    confirmButton = {},
    dismissButton = { TextButton(cancel) { Text(stringResource(R.string.cancel)) } },
)

@Composable
private fun NoteBar(note: BackupNote?, shown: () -> Unit) {
    if (note != null) Expire(note, containsControls = false, shown)
    val text = when (note) {
        null -> stringResource(R.string.one_moment)
        BackupNote.SavedInCloud, BackupNote.Saved(true) -> stringResource(R.string.backup_saved)
        is BackupNote.Saved -> stringResource(R.string.export_failed)
        BackupNote.NothingInCloud -> stringResource(R.string.nothing_in_cloud)
        BackupNote.NotConnected -> stringResource(R.string.not_connected)
        BackupNote.StorageFull -> stringResource(R.string.storage_full)
        BackupNote.NoBrowser -> stringResource(R.string.no_browser)
        is BackupNote.Cloud -> stringResource(note.problem.text)
        is BackupNote.Restored -> when (val result = note.result) {
            is RestoreResult.Done -> stringResource(R.string.restored) + " " + pluralStringResource(R.plurals.sources_added, result.added, result.added) + "."
            RestoreResult.NotABackup -> stringResource(R.string.not_a_backup)
            RestoreResult.TooNew -> stringResource(R.string.backup_too_new)
            RestoreResult.Unreadable -> stringResource(R.string.import_unreadable)
        }
    }
    Bar { Text(text, Modifier.padding(horizontal = 20.dp, vertical = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 14.sp, lineHeight = 20.sp) }
}

private val CloudProblem.text
    get() = when (this) {
        CloudProblem.OFFLINE -> R.string.cloud_offline
        CloudProblem.SIGNED_OUT -> R.string.cloud_signed_out
        CloudProblem.FULL -> R.string.cloud_full
        CloudProblem.OTHER -> R.string.cloud_other
    }
