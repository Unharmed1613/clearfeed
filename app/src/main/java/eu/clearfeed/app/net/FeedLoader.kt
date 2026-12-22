package eu.clearfeed.app.net

import eu.clearfeed.app.core.feed.FeedParser
import eu.clearfeed.app.data.LoadError
import eu.clearfeed.app.data.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** Sources that answered (also with "nothing new") and sources that did not. */
data class RefreshResult(val loaded: Int, val failed: Int)

interface Refresher {
    val running: StateFlow<Boolean>
    /** Joins a refresh that is already running. */
    suspend fun refreshAll(): RefreshResult
    suspend fun refresh(sourceId: Long)
}

/**
 * Loads feeds side by side. A load once begun belongs to the app, not to the screen that asked for it.
 * While the app is not [visible] no request begins; whoever asked for one waits for the app to come back.
 */
class FeedLoader(
    private val http: Http, private val target: LoadTarget, private val visible: StateFlow<Boolean>, private val gate: HostGate, private val now: () -> Long,
) : Refresher {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val slots = Semaphore(MAX_REQUESTS)

    /** Reading a feed takes many times its size in memory; only one huge one at a time fits. */
    private val huge = Mutex()

    private val lock = Any()
    private var refresh: Deferred<RefreshResult?>? = null
    private val loads = mutableMapOf<Long, Deferred<Boolean?>>()

    private val _running = MutableStateFlow(false)
    override val running: StateFlow<Boolean> = _running.asStateFlow()

    override suspend fun refreshAll(): RefreshResult = whenVisible { loadAll().await() }

    override suspend fun refresh(sourceId: Long) {
        whenVisible { sourcesToLoad().find { it.id == sourceId }.let { if (it == null) false else load(it).await() } }
    }

    /** Tries again after the app was closed in between. [load] returns null if that kept it from loading. */
    private suspend fun <T : Any> whenVisible(load: suspend () -> T?): T {
        while (true) {
            visible.first { it }
            load()?.let { return it }
        }
    }

    /** Null if a source was skipped because the app was closed. */
    private fun loadAll(): Deferred<RefreshResult?> = synchronized(lock) {
        refresh ?: scope.async {
            try {
                val results = sourcesToLoad().map { load(it) }.awaitAll()
                attempt { target.cleanUp() }
                if (null in results) null else RefreshResult(loaded = results.count { it == true }, failed = results.count { it == false })
            } finally {
                synchronized(lock) { refresh = null; noteRunning() }
            }
        }.also { refresh = it; noteRunning() }
    }

    /** True if the source answered, null if the app was closed before its turn. Joins a load of the same source that is already running. */
    private fun load(source: Source): Deferred<Boolean?> = synchronized(lock) {
        loads[source.id] ?: scope.async {
            try {
                fetch(source)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // For example no space left: this source fails, the others go on.
                attempt { target.applyError(source.id, LoadError.OTHER, null) }
                false
            } finally {
                synchronized(lock) { loads.remove(source.id); noteRunning() }
            }
        }.also { loads[source.id] = it; noteRunning() }
    }

    private suspend fun sourcesToLoad(): List<Source> = attempt { target.sourcesToLoad() }.orEmpty()

    /** Null if the database fails, for example because the storage is full. */
    private suspend fun <T> attempt(action: suspend () -> T): T? = try { action() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    private fun noteRunning() { _running.value = refresh != null || loads.isNotEmpty() }

    private suspend fun fetch(source: Source): Boolean? {
        // The host first: whoever waits for a host must not occupy a slot.
        val fetched = gate.one(source.feedUrl) {
            // Another source of the same server may have been told to wait a moment ago.
            val pause = gate.pausedUntil(source.feedUrl)
            if (pause != null) Fetched.Failed(LoadError.REFUSED, pause - now())
            else slots.withPermit { if (visible.value) http.get(source.feedUrl, source.etag, source.lastModified) else null }
                .also { if (it is Fetched.Failed && it.retryAfterMs != null) gate.pause(source.feedUrl, now() + it.retryAfterMs) }
        } ?: return null
        when (fetched) {
            Fetched.Unchanged -> target.applyUnchanged(source.id)
            is Fetched.Failed -> {
                target.applyError(source.id, fetched.error, fetched.retryAfterMs?.let { now() + it })
                return false
            }
            is Fetched.Body -> return if (fetched.bytes.size > HUGE_BYTES) huge.withLock { store(source, fetched) } else store(source, fetched)
        }
        return true
    }

    private suspend fun store(source: Source, body: Fetched.Body): Boolean {
        val feed = FeedParser.parse(body.bytes, body.charset, body.finalUrl)
        if (feed == null) target.applyError(source.id, LoadError.NOT_A_FEED, null) else target.applyFeed(source.id, feed, body.etag, body.lastModified)
        return feed != null
    }

    private companion object {
        const val MAX_REQUESTS = 6
        const val HUGE_BYTES = 2 * 1024 * 1024
    }
}
