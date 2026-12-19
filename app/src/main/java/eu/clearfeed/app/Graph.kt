package eu.clearfeed.app

import android.content.Context
import androidx.room.Room
import eu.clearfeed.app.data.FeedDb
import eu.clearfeed.app.data.FeedStore
import eu.clearfeed.app.net.FeedLoader
import eu.clearfeed.app.net.Http
import eu.clearfeed.app.net.RefreshPolicy
import eu.clearfeed.app.net.httpClient
import eu.clearfeed.app.sources.FeedFinder

/** The app's objects, wired by hand. */
class Graph(context: Context) {
    private val now = System::currentTimeMillis
    private val db = Room.databaseBuilder(context, FeedDb::class.java, "feeds.db").build()
    val userAgent = "clearfeed/${BuildConfig.VERSION_NAME}"
    val client = httpClient()
    private val http = Http(client, userAgent)

    val store = FeedStore(db, now)
    val loader = FeedLoader(http, store, now)
    val policy = RefreshPolicy(now)
    val finder = FeedFinder(http, now = now)
}
