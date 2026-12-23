package eu.clearfeed.app.data

import eu.clearfeed.app.core.opml.Opml
import eu.clearfeed.app.core.opml.OpmlFeed
import eu.clearfeed.app.ui.TestStore
import eu.clearfeed.app.ui.context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SourceBackupTest {
    private val data = TestStore()
    private val folder = File(context.cacheDir, "backup-${System.nanoTime()}")
    private val file = File(folder, "sources.opml")
    private val scope = CoroutineScope(Dispatchers.Default)

    @After fun close() { scope.cancel(); data.close(); folder.deleteRecursively() }

    /** One start of the app. */
    private suspend fun start(): Job {
        val backup = SourceBackup(data.store, file)
        return scope.launch { backup.run() }.also { withTimeout(5_000) { backup.ready.first { it } } }
    }
    private fun saved() = if (file.exists()) Opml.read(file.readBytes())?.feeds?.map { it.name } else null
    private suspend fun waitForSaved(vararg names: String) = withTimeout(5_000) { while (saved() != names.toList()) delay(20) }
    private suspend fun names() = data.store.sources.first().map { it.name }
    private fun save(vararg names: String) { folder.mkdirs(); file.writeText(Opml.write(names.map { OpmlFeed("https://$it.example/feed", null, it) })) }

    @Test fun changesAreWritten() = runBlocking {
        val run = start()
        val a = data.source("a")
        waitForSaved("a")
        data.source("b")
        waitForSaved("a", "b")
        data.store.renameSource(a, "Neu")
        waitForSaved("Neu", "b")
        data.store.removeSource(a)
        waitForSaved("b")
        run.cancelAndJoin()
    }

    @Test fun loadingDoesNotRewriteTheFile() = runBlocking {
        val a = data.source("a", data.item("Eins"))
        val run = start()
        waitForSaved("a")
        // Marks the file, so that a second writing would show.
        val marked = file.readBytes() + ' '.code.toByte()
        file.writeBytes(marked)
        data.arrive(a, data.item("Zwei"))
        data.store.applyError(a, LoadError.OFFLINE, null)
        data.store.markAllRead(Long.MAX_VALUE)
        delay(500)
        assertArrayEquals(marked, file.readBytes())
        run.cancelAndJoin()
    }

    @Test fun restoresIntoEmptyDatabase() = runBlocking {
        save("a", "b")
        val run = start()
        assertEquals(listOf("a", "b"), names())
        assertEquals(0, data.store.unread.first().size)
        run.cancelAndJoin()
    }

    @Test fun removedSourcesDoNotReturn() = runBlocking {
        save("a")
        val first = start()
        data.store.removeSource(data.store.sources.first().single().id)
        withTimeout(5_000) { while (file.exists()) delay(20) }
        first.cancelAndJoin()
        val second = start()
        assertEquals(emptyList<String>(), names())
        second.cancelAndJoin()
    }

    /** Writing the empty list could fail, and the old one would bring them back. */
    @Test fun removedSourcesDoNotReturnWithFullStorage() = runBlocking {
        val a = data.source("a")
        val first = start()
        waitForSaved("a")
        // Nothing can be written beside the file any more.
        File(folder, "sources.opml.new").mkdirs()
        data.store.removeSource(a)
        withTimeout(5_000) { while (file.exists()) delay(20) }
        first.cancelAndJoin()
        val second = start()
        assertEquals(emptyList<String>(), names())
        second.cancelAndJoin()
    }

    @Test fun existingSourcesWin() = runBlocking {
        data.source("a")
        save("b")
        val run = start()
        waitForSaved("a")
        assertEquals(listOf("a"), names())
        run.cancelAndJoin()
    }

    @Test fun brokenFileIsIgnored() = runBlocking {
        folder.mkdirs()
        file.writeBytes(ByteArray(2_000) { (it * 31).toByte() })
        val run = start()
        assertEquals(emptyList<String>(), names())
        data.source("a")
        waitForSaved("a")
        run.cancelAndJoin()
    }

    /** The list is still needed at the next start, when there may be space again. */
    @Test fun failedRestoreKeepsTheFile() = runBlocking {
        save("a", "b")
        val before = file.readBytes()
        data.db.openHelper.writableDatabase.execSQL("CREATE TRIGGER full BEFORE INSERT ON source BEGIN SELECT RAISE(FAIL, 'full'); END")
        start().join()
        assertTrue(file.exists())
        assertArrayEquals(before, file.readBytes())
        data.db.openHelper.writableDatabase.execSQL("DROP TRIGGER full")
        val run = start()
        assertEquals(listOf("a", "b"), names())
        run.cancelAndJoin()
    }
}
