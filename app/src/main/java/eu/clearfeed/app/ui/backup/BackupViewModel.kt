package eu.clearfeed.app.ui.backup

import android.app.PendingIntent
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.backup.Backups
import eu.clearfeed.app.backup.GoogleBackup
import eu.clearfeed.app.backup.RestoreResult
import eu.clearfeed.app.backup.cloud.CloudBackup
import eu.clearfeed.app.backup.cloud.CloudConnector
import eu.clearfeed.app.backup.cloud.CloudCopy
import eu.clearfeed.app.backup.cloud.CloudException
import eu.clearfeed.app.backup.cloud.CloudLink
import eu.clearfeed.app.backup.cloud.CloudProblem
import eu.clearfeed.app.backup.cloud.CloudService
import eu.clearfeed.app.ui.tryWrite
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream

/** What came of the last action. */
sealed interface BackupNote {
    data class Restored(val result: RestoreResult) : BackupNote
    data class Saved(val worked: Boolean) : BackupNote
    data class Cloud(val problem: CloudProblem) : BackupNote
    data object SavedInCloud : BackupNote
    data object NothingInCloud : BackupNote
    data object NotConnected : BackupNote
    data object StorageFull : BackupNote
    data object NoBrowser : BackupNote
}

/** Something outside of the app that has to be opened to sign in. */
sealed interface SignInStep {
    data class Page(val url: String) : SignInStep
    data class Window(val intent: PendingIntent) : SignInStep
}

class BackupViewModel(private val backups: Backups, private val google: GoogleBackup, private val cloud: CloudBackup, private val connector: CloudConnector) : ViewModel() {
    val googleOn: StateFlow<Boolean> = google.on
    val link: StateFlow<CloudLink?> = cloud.link
    val services: List<CloudService> get() = connector.services

    private val _note = MutableStateFlow<BackupNote?>(null)
    val note: StateFlow<BackupNote?> = _note.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** The backups to choose from, null while nobody asked. */
    private val _copies = MutableStateFlow<List<CloudCopy>?>(null)
    val copies: StateFlow<List<CloudCopy>?> = _copies.asStateFlow()

    private val _steps = Channel<SignInStep>(Channel.BUFFERED)
    val steps: Flow<SignInStep> = _steps.receiveAsFlow()

    /** Counts the visits of the screen: what a slow server answers later is not announced on the next one. */
    private var visit = 0

    fun onGoogle(on: Boolean) = google.set(on)

    fun export(open: () -> OutputStream?) = work { BackupNote.Saved(backups.export(open)) }
    fun import(open: () -> InputStream?) = work { restored { backups.import(open) } }
    fun onNoPicker(saving: Boolean) { _note.value = if (saving) BackupNote.Saved(false) else BackupNote.Restored(RestoreResult.Unreadable) }

    fun connect(service: CloudService) = work {
        if (service == CloudService.GOOGLE_DRIVE) {
            val window = connector.askGoogle() ?: return@work firstBackup()
            _steps.send(SignInStep.Window(window))
        } else _steps.send(SignInStep.Page(connector.page(service)))
        null
    }
    fun onNoBrowser() { _note.value = BackupNote.NoBrowser }
    fun onPageAnswer(state: String?, code: String?) = work { if (connector.onPageAnswer(state, code)) firstBackup() else BackupNote.NotConnected }
    fun onWindowAnswer(data: Intent?) = work { if (connector.onGoogleAnswer(data)) firstBackup() else BackupNote.NotConnected }

    /** A phone that has nothing yet has nothing to save either. */
    private suspend fun firstBackup(): BackupNote? = if (backups.hasSources()) { cloud.backUp(); BackupNote.SavedInCloud } else null

    fun backUp() = work { cloud.backUp(); BackupNote.SavedInCloud }
    fun showCopies() = work { cloud.copies().let { found -> if (found.isEmpty()) BackupNote.NothingInCloud else { _copies.value = found; null } } }
    fun onCopiesClosed() { _copies.value = null }
    fun restore(copy: CloudCopy) { _copies.value = null; work { restored { cloud.restore(copy) } } }
    fun disconnect() = work { connector.disconnect(); null }

    fun onNoteShown() { _note.value = null }
    fun onClosed() { visit++; _note.value = null; _copies.value = null }

    private suspend fun restored(restore: suspend () -> RestoreResult): BackupNote {
        var result: RestoreResult? = null
        return if (tryWrite { result = restore() }) BackupNote.Restored(result!!) else BackupNote.StorageFull
    }

    /** One thing at a time; a second tap meanwhile does not count. */
    private fun work(action: suspend () -> BackupNote?) {
        if (_busy.value) return
        val mine = visit
        _busy.value = true
        _note.value = null
        viewModelScope.launch {
            val note = try { action() } catch (e: CloudException) { BackupNote.Cloud(e.problem) } finally { _busy.value = false }
            if (mine == visit) _note.value = note else _copies.value = null
        }
    }
}
