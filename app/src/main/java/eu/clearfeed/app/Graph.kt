package eu.clearfeed.app

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import eu.clearfeed.app.data.FeedDb
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.data.Settings
import eu.clearfeed.app.data.SourceBackup
import eu.clearfeed.app.net.FeedLoader
import eu.clearfeed.app.net.HostGate
import eu.clearfeed.app.net.Http
import eu.clearfeed.app.net.PageLoader
import eu.clearfeed.app.net.RefreshPolicy
import eu.clearfeed.app.net.httpClient
import eu.clearfeed.app.sources.FeedFinder
import eu.clearfeed.app.sources.SourceTransfer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** The app's objects, wired by hand. */
class Graph(context: Context) {
    private val now = System::currentTimeMillis
    private val db = Room.databaseBuilder(context, FeedDb::class.java, "feeds.db").build()
    val userAgent = "clearfeed/${BuildConfig.VERSION_NAME}"
    val client = httpClient()

    /** Whether the app is on screen. Without it no request begins. */
    val visible = MutableStateFlow(false)

    val settings = Settings(PreferenceDataStoreFactory.create(Settings.REPLACE_BROKEN) { context.preferencesDataStoreFile(Settings.FILE) })
    val store = FeedStore(db, now, settings.values.map { it.hideAds })
    private val gate = HostGate(now)
    val loader = FeedLoader(Http(client, userAgent), store, visible, gate, now)
    val pages = PageLoader(Http(client, userAgent, visible = visible), gate, now = now)
    /** For work that goes on when the screen that asked for it is gone. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val transfer = SourceTransfer(store, loader, scope)
    val backup = SourceBackup(store, File(context.filesDir, "backup/sources.opml"))
    val policy = RefreshPolicy(now)
    val finder = FeedFinder(Http(client, userAgent, visible = visible), now = now)
}
