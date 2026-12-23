package eu.clearfeed.app.sources

import eu.clearfeed.app.core.opml.Opml
import eu.clearfeed.app.core.opml.OpmlFeed
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.data.Source
import eu.clearfeed.app.net.Refresher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

sealed interface ImportResult {
    /** [added] are the ids of the new sources. */
    data class Done(val added: List<Long>, val existing: Int, val unusable: Int) : ImportResult
    data object NotAList : ImportResult
    data object Unreadable : ImportResult
}

fun Source.toOpml() = OpmlFeed(feedUrl, siteUrl, name)

/** Takes the list of sources from one app or phone to another. New sources are loaded in [scope], nobody has to wait for them. */
class SourceTransfer(private val store: FeedStore, private val loader: Refresher, private val scope: CoroutineScope) {
    /** Fails like every other change if the storage is full, and then adds nothing. */
    suspend fun import(open: () -> InputStream?): ImportResult {
        val bytes = try { withContext(Dispatchers.IO) { open()?.use { it.upTo(MAX_BYTES) } } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        if (bytes == null) return ImportResult.Unreadable
        if (bytes.size > MAX_BYTES) return ImportResult.NotAList
        val list = withContext(Dispatchers.Default) { Opml.read(bytes) } ?: return ImportResult.NotAList
        val added = store.addSources(list.feeds)
        for (id in added) scope.launch { loader.refresh(id) }
        return ImportResult.Done(added, existing = list.feeds.size - added.size, list.unusable)
    }

    /** False if the file could not be written. */
    suspend fun export(open: () -> OutputStream?): Boolean {
        val text = Opml.write(store.sources.first().map { it.toOpml() })
        return try {
            withContext(Dispatchers.IO) { open()?.use { it.write(text.toByteArray()) } != null }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
    }

    /** Reads no further once there is more than [limit]. */
    private fun InputStream.upTo(limit: Int): ByteArray {
        val all = ByteArrayOutputStream()
        val part = ByteArray(16 * 1024)
        while (all.size() <= limit) {
            val count = read(part)
            if (count < 0) break
            all.write(part, 0, count)
        }
        return all.toByteArray()
    }

    private companion object { const val MAX_BYTES = 1024 * 1024 }
}
