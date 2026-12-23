package eu.clearfeed.app.data

import android.util.AtomicFile
import eu.clearfeed.app.core.opml.Opml
import eu.clearfeed.app.sources.toOpml
import eu.clearfeed.app.ui.tryWrite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Keeps the list of sources in a small [file] for the backup of Android,
 * because the database also holds the articles, which do not belong there.
 */
class SourceBackup(private val store: FeedStore, private val file: File) {
    private val _ready = MutableStateFlow(false)

    /** True once a restore is finished or not needed. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** Once per start of the app: restores first, then follows every change. */
    suspend fun run() = withContext(Dispatchers.IO) {
        // Without space the file must stay as it is, the next start tries again.
        val restored = try { tryWrite { restore() } } finally { _ready.value = true }
        if (restored) store.sources.map { sources -> if (sources.isEmpty()) null else Opml.write(sources.map { it.toOpml() }) }.distinctUntilChanged().collect(::write)
    }

    private suspend fun restore() {
        if (store.sources.first().isNotEmpty()) return
        val bytes = try { AtomicFile(file).readFully() } catch (_: IOException) { return }
        Opml.read(bytes)?.let { store.addSources(it.feeds) }
    }

    private fun write(list: String?) {
        val target = AtomicFile(file)
        // Needs no space, so that sources removed on purpose cannot come back.
        if (list == null) return target.delete()
        try {
            file.parentFile?.mkdirs()
            val out = target.startWrite()
            try { out.write(list.toByteArray()); target.finishWrite(out) } catch (e: IOException) { target.failWrite(out); throw e }
        } catch (_: IOException) {
            // No space: the previous list stays until the next change.
        }
    }
}
