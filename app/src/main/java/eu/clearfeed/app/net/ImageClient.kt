package eu.clearfeed.app.net

import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.io.IOException

private const val MAX_IMAGE_BYTES = 10L * 1024 * 1024

/** The client for pictures: introduces itself like the rest of the app and stops at 10 MB. */
fun OkHttpClient.forImages(userAgent: String): OkHttpClient = newBuilder().addInterceptor { chain ->
    if (!chain.request().isHttps) throw IOException("Not encrypted")
    val response = chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
    val body = response.body
    response.newBuilder().body(LimitedSource(body.source()).buffer().asResponseBody(body.contentType(), body.contentLength())).build()
}.build()

private class LimitedSource(source: Source) : ForwardingSource(source) {
    private var total = 0L
    override fun read(sink: Buffer, byteCount: Long): Long {
        val read = super.read(sink, byteCount)
        if (read > 0) total += read
        if (total > MAX_IMAGE_BYTES) throw IOException("Too large")
        return read
    }
}
