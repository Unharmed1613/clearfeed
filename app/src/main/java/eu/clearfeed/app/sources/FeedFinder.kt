package eu.clearfeed.app.sources

import eu.clearfeed.app.core.feed.FeedParser
import eu.clearfeed.app.core.feed.ParsedFeed
import eu.clearfeed.app.core.url.InputUrl
import eu.clearfeed.app.core.url.Urls
import eu.clearfeed.app.data.LoadError
import eu.clearfeed.app.net.Fetched
import eu.clearfeed.app.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.Jsoup
import java.time.Instant
import java.time.ZoneOffset

/** [newest] are up to three titles, [outdatedSince] is the date of the newest article if that is long ago. */
data class FeedPreview(val feedUrl: String, val siteUrl: String?, val title: String, val newest: List<String>, val outdatedSince: Instant?, val feed: ParsedFeed)
data class FeedLink(val url: String, val title: String)

sealed interface FindResult {
    data class Found(val preview: FeedPreview) : FindResult
    data class Choice(val feeds: List<FeedLink>) : FindResult
    data class Problem(val kind: Kind) : FindResult {
        enum class Kind { INVALID_ADDRESS, HTTP_ONLY, NO_FEED, REFUSED, OFFLINE, OTHER }
    }
}

/** Finds the feed that belongs to what the user typed. */
class FeedFinder(private val http: Http, private val catalog: (host: String) -> CatalogFeed? = Catalog::byHost, private val now: () -> Long) {

    suspend fun find(input: String): FindResult = withContext(Dispatchers.Default) {
        when (val typed = Urls.normalizeInput(input)) {
            is InputUrl.Ok -> findAt(typed.url)
            InputUrl.HttpOnly -> problem(FindResult.Problem.Kind.HTTP_ONLY)
            InputUrl.Invalid -> problem(FindResult.Problem.Kind.INVALID_ADDRESS)
        }
    }

    private suspend fun findAt(address: String): FindResult {
        val url = address.toHttpUrl()
        val known = if (url.encodedPath == "/" && url.query == null) catalog(Urls.host(address)) else null
        if (known != null) {
            val result = preview(known.feedUrl)
            return if (result is FindResult.Found) FindResult.Found(result.preview.copy(feedUrl = known.feedUrl, title = known.name, siteUrl = known.siteUrl)) else result
        }
        val fetched = http.get(address)
        if (fetched !is Fetched.Body) return problem(fetched)
        found(fetched)?.let { return it }
        val feeds = feedsIn(fetched)
        return when (feeds.size) {
            0 -> problem(FindResult.Problem.Kind.NO_FEED)
            1 -> preview(feeds.single().url)
            else -> FindResult.Choice(feeds)
        }
    }

    suspend fun preview(feedUrl: String): FindResult = withContext(Dispatchers.Default) {
        val fetched = http.get(feedUrl)
        if (fetched is Fetched.Body) found(fetched) ?: problem(FindResult.Problem.Kind.NO_FEED) else problem(fetched)
    }

    private fun found(body: Fetched.Body): FindResult.Found? {
        val feed = FeedParser.parse(body.bytes, body.charset, body.finalUrl) ?: return null
        val newest = feed.items.mapNotNull { it.publishedAt }.maxOrNull()
        val limit = Instant.ofEpochMilli(now()).atOffset(ZoneOffset.UTC).minusMonths(OUTDATED_MONTHS).toInstant()
        return FindResult.Found(
            FeedPreview(
                feedUrl = body.finalUrl,
                siteUrl = feed.siteUrl,
                title = feed.title.ifEmpty { Urls.host(body.finalUrl) },
                newest = feed.items.sortedByDescending { it.publishedAt ?: Instant.MAX }.take(3).map { it.title },
                outdatedSince = newest?.takeIf { it < limit },
                feed = feed,
            ),
        )
    }

    private fun feedsIn(page: Fetched.Body): List<FeedLink> =
        Jsoup.parse(page.bytes.inputStream(), page.charset, page.finalUrl).select("link[rel~=(?i)\\balternate\\b][href]")
            .filter { it.attr("type").lowercase().substringBefore(';').trim() in setOf("application/rss+xml", "application/atom+xml") }
            // The more common format first, so that it wins below.
            .sortedBy { if ("rss" in it.attr("type").lowercase()) 0 else 1 }
            .mapNotNull { link ->
                // Many encrypted websites still name their feed with an old address.
                val url = link.absUrl("href").replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://").takeIf { it.startsWith("https://") }
                url?.let { FeedLink(it, link.attr("title").trim().ifEmpty { Urls.host(it) }) }
            }
            .filterNot { commentPath.containsMatchIn(it.url) || commentTitle.containsMatchIn(it.title) }
            .distinctBy { it.url }
            .distinctBy { it.title.lowercase().replace(formatName, " ").trim().ifEmpty { it.url } }

    private fun problem(kind: FindResult.Problem.Kind) = FindResult.Problem(kind)
    private fun problem(fetched: Fetched) = problem(
        when ((fetched as? Fetched.Failed)?.error) {
            LoadError.REFUSED -> FindResult.Problem.Kind.REFUSED
            LoadError.OFFLINE -> FindResult.Problem.Kind.OFFLINE
            LoadError.NOT_FOUND -> FindResult.Problem.Kind.NO_FEED
            else -> FindResult.Problem.Kind.OTHER
        },
    )

    private companion object {
        const val OUTDATED_MONTHS = 6L
        val formatName = Regex("""\b(rss|atom|feed|[012]\.\d+)\b|[^\p{L}\p{N}]+""")
        val commentPath = Regex("""/comments?/""", RegexOption.IGNORE_CASE)
        val commentTitle = Regex("""kommentar|\bcomments?\b""", RegexOption.IGNORE_CASE)
    }
}
