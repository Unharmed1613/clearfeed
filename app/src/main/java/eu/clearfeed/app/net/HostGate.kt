package eu.clearfeed.app.net

import eu.clearfeed.app.core.url.Urls
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/** One request at a time per server, for feeds and pages together, and the pauses that servers ask for. */
class HostGate(private val now: () -> Long) {
    private val turns = ConcurrentHashMap<String, Mutex>()
    private val pauses = ConcurrentHashMap<String, Long>()

    suspend fun <T> one(url: String, request: suspend () -> T): T = turns.computeIfAbsent(Urls.host(url)) { Mutex() }.withLock { request() }

    /** Of two pauses the later end counts. */
    fun pause(url: String, untilMs: Long) { pauses.merge(Urls.host(url), untilMs, ::maxOf) }

    /** Null if the server may be asked. */
    fun pausedUntil(url: String): Long? = pauses[Urls.host(url)]?.takeIf { it > now() }
}
