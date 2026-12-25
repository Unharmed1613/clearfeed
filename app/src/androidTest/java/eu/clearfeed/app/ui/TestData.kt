package eu.clearfeed.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import eu.clearfeed.app.backup.Backups
import eu.clearfeed.app.backup.GoogleBackup
import eu.clearfeed.app.backup.cloud.BrowserSignIn
import eu.clearfeed.app.backup.cloud.CloudBackup
import eu.clearfeed.app.backup.cloud.CloudConnector
import eu.clearfeed.app.backup.cloud.CloudException
import eu.clearfeed.app.backup.cloud.CloudFile
import eu.clearfeed.app.backup.cloud.CloudFiles
import eu.clearfeed.app.backup.cloud.CloudProblem
import eu.clearfeed.app.backup.cloud.PlaySignIn
import eu.clearfeed.app.backup.cloud.ServiceKeys
import eu.clearfeed.app.backup.cloud.Vault
import eu.clearfeed.app.core.feed.ParsedFeed
import eu.clearfeed.app.core.feed.ParsedItem
import eu.clearfeed.app.data.FeedDb
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.data.Settings
import eu.clearfeed.app.net.PageProblem
import eu.clearfeed.app.net.PageResult
import eu.clearfeed.app.net.PageSource
import eu.clearfeed.app.net.RefreshPolicy
import eu.clearfeed.app.net.RefreshResult
import eu.clearfeed.app.net.Refresher
import eu.clearfeed.app.sources.FeedFinder
import eu.clearfeed.app.sources.SourceTransfer
import eu.clearfeed.app.ui.backup.BackupViewModel
import eu.clearfeed.app.ui.list.ListViewModel
import eu.clearfeed.app.ui.read.ReadViewModel
import eu.clearfeed.app.ui.settings.SettingsViewModel
import eu.clearfeed.app.ui.sources.AddSourceViewModel
import eu.clearfeed.app.ui.sources.SourcesViewModel
import eu.clearfeed.app.ui.sources.TransferViewModel
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

val context get() = InstrumentationRegistry.getInstrumentation().targetContext
fun text(id: Int, vararg args: Any) = context.getString(id, *args)
fun plural(id: Int, count: Int) = context.resources.getQuantityString(id, count, count)

/** A store in memory, with one source to begin with. */
class TestStore : AutoCloseable {
    val db = Room.inMemoryDatabaseBuilder(context, FeedDb::class.java).build()
    val store = FeedStore(db, System::currentTimeMillis)

    fun item(title: String, minutesAgo: Long = 0, html: String = "", url: String? = "https://a.example/$title") =
        ParsedItem(title, url, title, Instant.now().minusSeconds(minutesAgo * 60), html)
    fun source(name: String, vararg items: ParsedItem): Long = runBlocking { store.addSource("https://$name.example/feed", null, name, ParsedFeed(name, null, items.toList())) }
    fun arrive(sourceId: Long, vararg items: ParsedItem) = runBlocking { store.applyFeed(sourceId, ParsedFeed("", null, items.toList()), null, null) }
    override fun close() = db.close()
}

/** Does nothing by itself; counts what it is asked for. */
class FakeRefresher(var result: RefreshResult = RefreshResult(1, 0)) : Refresher {
    override val running = MutableStateFlow(false)
    var refreshes = 0
    val single = mutableListOf<Long>()
    override suspend fun refreshAll(): RefreshResult { refreshes++; return result }
    override suspend fun refresh(sourceId: Long) { single += sourceId }
}

/** Finds nothing unless told otherwise; remembers what it was asked for. */
class FakePages(@Volatile var answer: suspend (String) -> PageResult = { PageResult.Failed(PageProblem.NO_TEXT) }) : PageSource {
    val asked = CopyOnWriteArrayList<String>()
    override suspend fun load(url: String, feedHtml: String): PageResult { asked += url; return answer(url) }
}

/** All screens on top of [data], with nothing real behind them. */
class TestScreens(private val data: TestStore, val refresher: FakeRefresher = FakeRefresher(), val pages: FakePages = FakePages(), web: FakeWeb = FakeWeb()) {
    val preferences = MemoryPreferences()
    val settings = Settings(preferences)
    private val transfer = SourceTransfer(data.store, refresher, CoroutineScope(Dispatchers.Main))
    val backups = Backups(data.store, settings, transfer)
    val google = GoogleBackup(object : ContextWrapper(context) {
        override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("test_$name", mode)
    }).also { it.set(false) }
    val clouds = FakeCloud()
    val cloud = CloudBackup(clouds.vault, backups, { _, _ -> clouds })
    /** Which services there are to choose from. */
    var keys = ServiceKeys("", "", "", false)
    val models by lazy {
        Models(
            backup = BackupViewModel(backups, google, cloud, CloudConnector(OkHttpClient(), BrowserSignIn(OkHttpClient(), clouds.vault, keys, "eu.clearfeed.test"), PlaySignIn(context), keys, cloud)),
            list = ListViewModel(data.store, refresher, RefreshPolicy(System::currentTimeMillis)),
            add = AddSourceViewModel(data.store, FeedFinder(web.http, now = System::currentTimeMillis), refresher),
            sources = SourcesViewModel(data.store),
            read = ReadViewModel(data.store),
            settings = SettingsViewModel(settings),
            transfer = TransferViewModel(transfer),
        )
    }
    @Composable fun Content() = AppScreens(data.store, pages, models)
}

/** A cloud in memory. */
class FakeCloud : CloudFiles {
    val stored = linkedMapOf<String, ByteArray>()
    @Volatile var problem: CloudProblem? = null
    val vault = object : Vault {
        private val values = mutableMapOf<String, String>()
        override fun get(key: String) = values[key]
        override fun put(vararg values: Pair<String, String?>) { for ((k, v) in values) if (v == null) this.values -= k else this.values[k] = v }
    }
    private fun check() { problem?.let { throw CloudException(it) } }
    override suspend fun list(): List<CloudFile> { check(); return stored.keys.map { CloudFile(it, it) } }
    override suspend fun upload(name: String, bytes: ByteArray) { check(); stored[name] = bytes }
    override suspend fun download(file: CloudFile): ByteArray { check(); return stored.getValue(file.id) }
    override suspend fun delete(file: CloudFile) { stored -= file.id }
}

/** Settings that are gone after the test. */
class MemoryPreferences : DataStore<Preferences> {
    @Volatile var full = false
    override val data = MutableStateFlow(emptyPreferences())
    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
        if (full) throw IOException("No space left on device")
        return transform(data.value).also { data.value = it }
    }
}

/** Stands in for the file picker of the phone: answers with [file], or with "cancelled" if there is none. */
class FakePicker(var file: File? = null, private val installed: Boolean = true) : ActivityResultRegistryOwner {
    override val activityResultRegistry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            if (!installed) throw ActivityNotFoundException()
            dispatchResult(requestCode, if (file == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, Intent().setData(file?.let(Uri::fromFile)))
        }
    }
}
