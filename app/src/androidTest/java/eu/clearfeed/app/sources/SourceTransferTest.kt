package eu.clearfeed.app.sources

import eu.clearfeed.app.core.opml.Opml
import eu.clearfeed.app.core.opml.OpmlFeed
import eu.clearfeed.app.ui.FakeRefresher
import eu.clearfeed.app.ui.TestStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

class SourceTransferTest {
    private val data = TestStore()
    private val refresher = FakeRefresher()
    private val transfer = SourceTransfer(data.store, refresher, CoroutineScope(Dispatchers.Unconfined))

    @After fun close() = data.close()

    private fun sources() = runBlocking { data.store.sources.first() }
    private fun file(vararg names: String, more: String = "") =
        Opml.write(names.map { OpmlFeed("https://$it.example/feed", null, "Neu $it") }).replace("</body>", "$more</body>").byteInputStream()

    @Test fun importAddsAndLoadsOnlyNewOnes() = runBlocking {
        data.source("a", data.item("Eins"))
        val done = transfer.import { file("a", "b", "c", more = "<outline text=\"x\" xmlUrl=\"ftp://x\"/>") } as ImportResult.Done
        val new = sources().filter { it.name.startsWith("Neu") }.map { it.id }
        assertEquals(2, new.size)
        assertEquals(ImportResult.Done(added = new, existing = 1, unusable = 1), done)
        assertEquals(new, refresher.single)
    }

    @Test fun existingKeepTheirNames() = runBlocking {
        data.source("a", data.item("Eins"))
        transfer.import { file("a") }
        assertEquals(listOf("a"), sources().map { it.name })
    }

    @Test fun tooLargeStopsReading() = runBlocking {
        var read = 0L
        val endless = object : InputStream() {
            override fun read(): Int { read++; return 'x'.code }
            override fun read(b: ByteArray, off: Int, len: Int): Int { read += len; return len }
        }
        assertEquals(ImportResult.NotAList, transfer.import { endless })
        assertTrue("$read", read <= 1024 * 1024 + 64 * 1024)
    }

    @Test fun failingStream() = runBlocking {
        assertEquals(ImportResult.Unreadable, transfer.import { null })
        assertEquals(ImportResult.Unreadable, transfer.import { throw SecurityException() })
        assertEquals(ImportResult.Unreadable, transfer.import { object : InputStream() { override fun read(): Int = throw IOException() } })
        assertFalse(transfer.export { null })
        assertFalse(transfer.export { throw SecurityException() })
        assertFalse(transfer.export { object : OutputStream() { override fun write(b: Int) = throw IOException() } })
    }

    @Test fun exportedListCanBeImported() = runBlocking {
        data.source("a", data.item("Eins")); data.source("b", data.item("Zwei"))
        runBlocking { data.store.renameSource(sources().last().id, "Bär & Söhne") }
        val before = sources().map { it.feedUrl to it.name }
        val out = ByteArrayOutputStream()
        assertTrue(transfer.export { out })
        sources().forEach { data.store.removeSource(it.id) }
        transfer.import { out.toByteArray().inputStream() }
        assertEquals(before, sources().map { it.feedUrl to it.name })
    }

    /** All or nothing, so that the message fits. */
    @Test fun fullStorageAddsNothing() {
        data.db.openHelper.writableDatabase.execSQL("CREATE TRIGGER full BEFORE INSERT ON source WHEN NEW.name = 'Neu b' BEGIN SELECT RAISE(FAIL, 'full'); END")
        val failure = runCatching { runBlocking { transfer.import { file("a", "b") } } }.exceptionOrNull()
        assertTrue("$failure", failure is android.database.sqlite.SQLiteException)
        assertEquals(0, sources().size)
        assertEquals(emptyList<Long>(), refresher.single)
    }
}
