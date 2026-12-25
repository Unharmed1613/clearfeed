package eu.clearfeed.app.backup

import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.data.Settings
import eu.clearfeed.app.sources.MAX_BYTES
import eu.clearfeed.app.sources.SourceTransfer
import eu.clearfeed.app.sources.readFile
import eu.clearfeed.app.sources.toOpml
import eu.clearfeed.app.sources.writeFile
import kotlinx.coroutines.flow.first
import java.io.InputStream
import java.io.OutputStream

sealed interface RestoreResult {
    data class Done(val added: Int) : RestoreResult
    data object NotABackup : RestoreResult
    data object TooNew : RestoreResult
    data object Unreadable : RestoreResult
}

/** What a place for backups needs from the app. */
interface BackupSource {
    suspend fun hasSources(): Boolean
    suspend fun content(): ByteArray
    suspend fun restore(bytes: ByteArray): RestoreResult
}

/** Makes backups and brings them back, wherever they are kept. */
class Backups(private val store: FeedStore, private val settings: Settings, private val transfer: SourceTransfer) : BackupSource {
    override suspend fun hasSources() = store.sources.first().isNotEmpty()

    override suspend fun content(): ByteArray = BackupFile.write(BackupData(settings.values.first(), store.sources.first().map { it.toOpml() })).toByteArray()

    /** Adds the missing sources and takes over the settings. Nothing is removed. Fails like every other change if the storage is full. */
    override suspend fun restore(bytes: ByteArray): RestoreResult {
        if (bytes.size > MAX_BYTES) return RestoreResult.NotABackup
        return when (val content = BackupFile.read(bytes, settings.values.first())) {
            BackupContent.NotABackup -> RestoreResult.NotABackup
            BackupContent.TooNew -> RestoreResult.TooNew
            is BackupContent.Ok -> {
                val added = transfer.add(content.data.sources)
                settings.setAll(content.data.settings)
                RestoreResult.Done(added.size)
            }
        }
    }

    /** False if the file could not be written. */
    suspend fun export(open: () -> OutputStream?): Boolean = writeFile(open, content())
    suspend fun import(open: () -> InputStream?): RestoreResult = readFile(open)?.let { restore(it) } ?: RestoreResult.Unreadable
}
