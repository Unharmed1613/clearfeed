package eu.clearfeed.app.backup.cloud

import android.content.Intent
import eu.clearfeed.app.backup.BackupSource
import eu.clearfeed.app.backup.RestoreResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** [account] only where the service names it. [problem] is why the last backup did not work. */
data class CloudLink(val service: CloudService, val account: String?, val lastAt: Long?, val problem: CloudProblem?)

/** A backup in the cloud, by the clock of the phone that made it. */
data class CloudCopy(val file: CloudFile, val at: LocalDateTime)

/** Makes the files of a connected service: [secret] is the lasting token, or the account for Google. */
fun interface CloudAccess { fun files(service: CloudService, secret: String): CloudFiles }

/**
 * Backups at the one service the user has connected. Each is a file of its own, so a phone that starts empty
 * never replaces a good backup; only the newest [KEEP] stay.
 */
class CloudBackup(private val vault: Vault, private val backups: BackupSource, private val access: CloudAccess, private val now: () -> Long = System::currentTimeMillis, private val zone: () -> ZoneId = ZoneId::systemDefault) {
    private val one = Mutex()
    private val _link = MutableStateFlow(read())

    /** Null while no service is connected. */
    val link: StateFlow<CloudLink?> = _link.asStateFlow()

    private fun read(): CloudLink? {
        val service = CloudService.entries.find { it.name == vault[SERVICE] } ?: return null
        return CloudLink(service, vault[ACCOUNT], vault[LAST_AT]?.toLongOrNull(), CloudProblem.entries.find { it.name == vault[PROBLEM] })
    }
    private fun put(vararg values: Pair<String, String?>) { vault.put(*values); _link.value = read() }

    suspend fun connect(service: CloudService, secret: String, account: String?) = one.withLock {
        put(SERVICE to service.name, SECRET to secret, ACCOUNT to account, LAST_AT to null, LAST_HASH to null, PROBLEM to null)
    }

    /** Returns the secret. The files in the cloud stay. */
    suspend fun disconnect(): String? = one.withLock { vault[SECRET].also { put(SERVICE to null, SECRET to null, ACCOUNT to null, LAST_AT to null, LAST_HASH to null, PROBLEM to null) } }

    private fun files(): CloudFiles = access.files(_link.value?.service ?: throw CloudException(CloudProblem.SIGNED_OUT), vault[SECRET] ?: throw CloudException(CloudProblem.SIGNED_OUT))

    suspend fun backUp() = one.withLock { save(backups.content()) }

    /** When the app is opened: at most once a day, and only if something has changed. A failure shows in [link]. */
    suspend fun daily() = one.withLock {
        val link = _link.value ?: return@withLock
        if (link.lastAt != null && now() - link.lastAt in 0 until DAY_MS || !backups.hasSources()) return@withLock
        val content = backups.content()
        if (hash(content) == vault[LAST_HASH]) return@withLock
        try { save(content) } catch (_: CloudException) { }
    }

    private suspend fun save(content: ByteArray) {
        val at = now()
        try {
            val files = files()
            files.upload(PREFIX + NAME_TIME.format(Instant.ofEpochMilli(at).atZone(zone())) + SUFFIX, content)
            put(LAST_AT to at.toString(), LAST_HASH to hash(content), PROBLEM to null)
            // The backup is safe; what is left over can also go next time.
            try { for (old in copies(files).drop(KEEP)) files.delete(old.file) } catch (_: CloudException) { }
        } catch (e: CloudException) { put(PROBLEM to e.problem.name); throw e }
    }

    /** Newest first. */
    suspend fun copies(): List<CloudCopy> = copies(files())
    private suspend fun copies(files: CloudFiles) = files.list().mapNotNull { file -> time(file.name)?.let { CloudCopy(file, it) } }.sortedByDescending { it.at }

    suspend fun restore(copy: CloudCopy): RestoreResult = backups.restore(files().download(copy.file))

    /** Null for files that do not come from here. They are neither shown nor deleted. */
    private fun time(name: String): LocalDateTime? {
        if (!name.startsWith(PREFIX) || !name.endsWith(SUFFIX)) return null
        return try { LocalDateTime.parse(name.removePrefix(PREFIX).removeSuffix(SUFFIX), NAME_TIME) } catch (_: DateTimeParseException) { null }
    }

    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object {
        const val KEEP = 10
        const val PREFIX = "clearfeed-backup-"
        const val SUFFIX = ".json"
        private val NAME_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd-HHmmss", java.util.Locale.ROOT)
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val SERVICE = "service"
        const val SECRET = "secret"
        private const val ACCOUNT = "account"
        private const val LAST_AT = "lastAt"
        private const val LAST_HASH = "lastHash"
        private const val PROBLEM = "problem"
    }
}

/** Connects and disconnects the services. */
class CloudConnector(private val client: OkHttpClient, private val browser: BrowserSignIn, private val google: GoogleSignIn, private val keys: ServiceKeys, private val cloud: CloudBackup) {
    /** What the user can choose from. */
    val services: List<CloudService> by lazy { CloudService.entries.filter { keys.has(it) && (it != CloudService.GOOGLE_DRIVE || google.available()) } }

    /** The page of Koofr or Dropbox to open. */
    fun page(service: CloudService): String = browser.begin(service)

    /** False if the user declined or this is an old answer. */
    suspend fun onPageAnswer(state: String?, code: String?): Boolean {
        val (service, lasting) = browser.finish(state, code) ?: return false
        cloud.connect(service, lasting, null)
        return true
    }

    /** The window to show, or null if Google asks nothing and the service is connected. */
    suspend fun askGoogle(): android.app.PendingIntent? = when (val answer = google.ask()) {
        is GoogleSignIn.Answer.Window -> answer.intent
        is GoogleSignIn.Answer.Token -> { connectGoogle(answer.token); null }
    }

    suspend fun onGoogleAnswer(data: Intent?): Boolean { connectGoogle(google.token(data) ?: return false); return true }

    private suspend fun connectGoogle(token: String) {
        val given = object : Tokens {
            override suspend fun access() = token
            override suspend fun renewed(refused: String) = throw CloudException(CloudProblem.SIGNED_OUT)
        }
        val account = DriveFiles(client, given).account().ifEmpty { throw CloudException(CloudProblem.OTHER) }
        cloud.connect(CloudService.GOOGLE_DRIVE, account, account)
    }

    /** Works on this phone even if the service cannot be told. */
    suspend fun disconnect() {
        val service = cloud.link.value?.service ?: return
        val secret = cloud.disconnect() ?: return
        try { browser.forget(service, secret) } catch (_: CloudException) { }
    }
}
