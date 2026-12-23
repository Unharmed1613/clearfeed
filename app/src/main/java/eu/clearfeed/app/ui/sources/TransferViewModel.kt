package eu.clearfeed.app.ui.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.sources.ImportResult
import eu.clearfeed.app.sources.SourceTransfer
import eu.clearfeed.app.ui.tryWrite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream

/** What came of the last import or export. */
sealed interface TransferNote {
    data class Imported(val result: ImportResult) : TransferNote
    data class Exported(val worked: Boolean) : TransferNote
    data object StorageFull : TransferNote
}

class TransferViewModel(private val transfer: SourceTransfer) : ViewModel() {
    private val _note = MutableStateFlow<TransferNote?>(null)
    val note: StateFlow<TransferNote?> = _note.asStateFlow()

    /** [added] gets the ids of the new sources. */
    fun import(open: () -> InputStream?, added: (List<Long>) -> Unit) {
        viewModelScope.launch {
            var result: ImportResult? = null
            val written = tryWrite { result = transfer.import(open) }
            (result as? ImportResult.Done)?.let { added(it.added) }
            _note.value = if (written) result?.let(TransferNote::Imported) else TransferNote.StorageFull
        }
    }

    fun export(open: () -> OutputStream?) { viewModelScope.launch { _note.value = TransferNote.Exported(transfer.export(open)) } }
    fun onNoImport() { _note.value = TransferNote.Imported(ImportResult.Unreadable) }
    fun onNoExport() { _note.value = TransferNote.Exported(false) }
    fun onClosed() { _note.value = null }
}
