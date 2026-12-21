package eu.clearfeed.app.ui

import eu.clearfeed.app.net.Http
import java.time.LocalDate
import java.time.ZoneOffset
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/** Answers without a network. Addresses that are not in [pages] fail with 404; a number as content is the status code. */
class FakeWeb(val pages: MutableMap<String, String> = mutableMapOf()) {
    val client: OkHttpClient = OkHttpClient.Builder().addInterceptor(
        Interceptor { chain ->
            val content = pages[chain.request().url.toString()] ?: "404"
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("")
                .code(content.toIntOrNull() ?: 200).body(content.toResponseBody("text/xml; charset=utf-8".toMediaType())).build()
        },
    ).build()
    val http = Http(client, "test")
}

fun rss(title: String, vararg items: String, date: String = LocalDate.now(ZoneOffset.UTC).toString()) = "<rss><channel><title>$title</title>" +
    items.joinToString("") { "<item><title>$it</title><guid>$it</guid><dc:date>$date</dc:date></item>" } + "</channel></rss>"
