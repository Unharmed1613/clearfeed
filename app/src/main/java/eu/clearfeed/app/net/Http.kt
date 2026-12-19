package eu.clearfeed.app.net

import eu.clearfeed.app.core.feed.FeedDates
import eu.clearfeed.app.data.LoadError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume

sealed interface Fetched {
    class Body(val bytes: ByteArray, val charset: String?, val contentType: String?, val finalUrl: String, val etag: String?, val lastModified: String?) : Fetched
    data object Unchanged : Fetched
    data class Failed(val error: LoadError, val retryAfterMs: Long?) : Fetched
}

/** The one client for feeds, pages and pictures: no cookies, and no way from https to http. */
fun httpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS)
    .followSslRedirects(false)
    .cookieJar(CookieJar.NO_COOKIES)
    .build()

class Http(private val client: OkHttpClient, private val userAgent: String, private val now: () -> Long = System::currentTimeMillis, private val visible: StateFlow<Boolean> = MutableStateFlow(true)) {

    /** Waits until the app is on screen. Never throws for network problems; they come back as [Fetched.Failed]. */
    suspend fun get(url: String, etag: String? = null, lastModified: String? = null): Fetched {
        val address = url.toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return Fetched.Failed(LoadError.REFUSED, null)
        val request = Request.Builder().url(address).header("User-Agent", userAgent).apply {
            etag?.let { header("If-None-Match", it) }
            lastModified?.let { header("If-Modified-Since", it) }
        }.build()
        visible.first { it }
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resume(failed(e))
                override fun onResponse(call: Call, response: Response) =
                    continuation.resume(try { response.use { read(it) } } catch (e: IOException) { failed(e) })
            })
        }
    }

    private fun read(response: Response): Fetched = when {
        response.code == 304 -> Fetched.Unchanged
        response.isSuccessful -> {
            val source = response.body.source()
            if (source.request(MAX_BYTES + 1)) Fetched.Failed(LoadError.TOO_LARGE, null)
            else Fetched.Body(
                bytes = source.readByteArray(),
                charset = response.body.contentType()?.charset()?.name(),
                contentType = response.body.contentType()?.let { "${it.type}/${it.subtype}" },
                finalUrl = response.request.url.toString(),
                etag = response.header("ETag"),
                lastModified = response.header("Last-Modified"),
            )
        }
        else -> Fetched.Failed(
            when (response.code) {
                401, 402, 403, 429, 451 -> LoadError.REFUSED
                404, 410 -> LoadError.NOT_FOUND
                else -> LoadError.SERVER
            },
            response.header("Retry-After")?.let { retryAfter(it.trim()) },
        )
    }

    /** At most a day, so that a wrong value cannot silence a source for good. */
    private fun retryAfter(value: String): Long? {
        val seconds = value.toLongOrNull()?.coerceAtMost(MAX_WAIT_MS / 1000)
        val wait = seconds?.let { it * 1000 } ?: FeedDates.parse(value)?.let { it.toEpochMilli() - now() }
        return wait?.takeIf { it > 0 }?.coerceAtMost(MAX_WAIT_MS)
    }

    private fun failed(e: IOException) = Fetched.Failed(
        when (e) {
            is InterruptedIOException -> LoadError.TIMEOUT
            is SSLException -> LoadError.SERVER
            else -> LoadError.OFFLINE
        },
        null,
    )

    private companion object {
        const val MAX_BYTES = 10L * 1024 * 1024
        const val MAX_WAIT_MS = 24 * 60 * 60 * 1000L
    }
}
