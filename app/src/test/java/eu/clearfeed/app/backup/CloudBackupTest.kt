package eu.clearfeed.app.backup

import eu.clearfeed.app.backup.cloud.CloudBackup
import eu.clearfeed.app.backup.cloud.CloudException
import eu.clearfeed.app.backup.cloud.CloudFile
import eu.clearfeed.app.backup.cloud.CloudFiles
import eu.clearfeed.app.backup.cloud.CloudProblem
import eu.clearfeed.app.backup.cloud.CloudService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.ZoneOffset

class CloudBackupTest {
    private val stored = linkedMapOf<String, ByteArray>()
    private var broken: CloudProblem? = null
    private var deleteFails = false
    private val files = object : CloudFiles {
        private fun check() { broken?.let { throw CloudException(it) } }
        override suspend fun list(): List<CloudFile> { check(); return stored.keys.map { CloudFile(it, it) } }
        override suspend fun upload(name: String, bytes: ByteArray) { check(); check(name !in stored); stored[name] = bytes }
        override suspend fun download(file: CloudFile): ByteArray { check(); return stored.getValue(file.id) }
        override suspend fun delete(file: CloudFile) { if (deleteFails) throw CloudException(CloudProblem.OTHER); stored -= file.id }
    }
    private var content = "one"
    private var sources = true
    private val source = object : BackupSource {
        override suspend fun hasSources() = sources
        override suspend fun content() = content.toByteArray()
        override suspend fun restore(bytes: ByteArray): RestoreResult { content = String(bytes); return RestoreResult.Done(1) }
    }
    private var now = 1_798_000_000_000L
    private val vault = MapVault()
    private fun cloud() = CloudBackup(vault, source, { _, _ -> files }, { now }, { ZoneOffset.UTC })
    private val cloud = cloud().also { runBlocking { it.connect(CloudService.KOOFR, "secret", null) } }
    private val day = 24 * 60 * 60 * 1000L

    @Test fun dailyOnlyWhenSomethingChanged() = runBlocking {
        cloud.daily(); assertEquals(1, stored.size)
        content = "two"; now += day / 2
        cloud.daily(); assertEquals("not twice a day", 1, stored.size)
        now += day
        cloud.daily(); assertEquals(2, stored.size)
        now += 2 * day
        cloud.daily(); assertEquals("nothing new", 2, stored.size)
    }

    @Test fun anEmptyPhoneSavesNothing() = runBlocking {
        sources = false
        cloud.daily()
        assertTrue(stored.isEmpty())
    }

    @Test fun onlyOwnOldFilesGo() = runBlocking {
        val foreign = listOf("notes.json", "clearfeed-backup-2026-12-24.json", "clearfeed-backup-mine.json")
        for (name in foreign) stored[name] = ByteArray(0)
        repeat(CloudBackup.KEEP + 3) { now += 1000; cloud.backUp() }
        assertEquals(CloudBackup.KEEP + foreign.size, stored.size)
        assertTrue(stored.keys.containsAll(foreign))
        val copies = cloud.copies()
        assertEquals(CloudBackup.KEEP, copies.size)
        assertEquals(now / 1000, copies.first().at.toEpochSecond(ZoneOffset.UTC))
    }

    @Test fun aFailedCleanUpIsNoFailedBackup() = runBlocking {
        deleteFails = true
        repeat(CloudBackup.KEEP + 1) { now += 1000; cloud.backUp() }
        assertNull(cloud.link.value!!.problem)
    }

    @Test fun failuresAreShownAndForgotten() = runBlocking {
        broken = CloudProblem.SIGNED_OUT
        cloud.daily()
        assertEquals(CloudProblem.SIGNED_OUT, cloud().link.value!!.problem)
        try { cloud.backUp(); fail() } catch (_: CloudException) { }
        broken = null
        cloud.daily()
        assertNull(cloud.link.value!!.problem)
        assertEquals(now, cloud().link.value!!.lastAt)
    }

    @Test fun restoresTheChosenOne() = runBlocking {
        cloud.backUp(); now += 1000; content = "two"; cloud.backUp()
        cloud.restore(cloud.copies().last())
        assertEquals("one", content)
    }

    @Test fun disconnectingKeepsTheFiles() = runBlocking {
        cloud.backUp()
        assertEquals("secret", cloud.disconnect())
        assertNull(cloud.link.value)
        assertTrue(vault.values.isEmpty())
        assertEquals(1, stored.size)
        cloud.daily()
        assertEquals(1, stored.size)
    }
}
