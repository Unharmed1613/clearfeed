package eu.clearfeed.app.net

import eu.clearfeed.app.core.article.PageExtractor
import eu.clearfeed.app.core.article.PageText
import eu.clearfeed.app.core.article.textLength
import eu.clearfeed.app.core.article.visibleText
import eu.clearfeed.app.data.LoadError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Why there is no more than the feed gave. */
enum class PageProblem { OFFLINE, REFUSED, CONSENT, NO_TEXT, OTHER }

sealed interface PageResult {
    data class Text(val page: PageText) : PageResult
    data class Failed(val problem: PageProblem) : PageResult
}

fun interface PageSource {
    /** [feedHtml] is what is known already; less than that is no success. */
    suspend fun load(url: String, feedHtml: String): PageResult
}

private const val WHOLE_TEXT = 1_500
private const val SHORTEST_TEXT = 400
private val continued = Regex("""(…|\.\.\.|\[…]|\[\.\.\.]|weiterlesen|read more)[\s»›→>]*$""", RegexOption.IGNORE_CASE)

fun feedHasWholeText(html: String): Boolean = textLength(html) >= WHOLE_TEXT && !isCutOff(html)
private fun isCutOff(html: String) = continued.containsMatchIn(visibleText(html))

/** Loads the page of an article, but never around a refusal, a consent page or a paywall. */
class PageLoader(
    private val http: Http,
    private val gate: HostGate,
    private val extract: (page: ByteArray, charset: String?, url: String) -> PageText? = PageExtractor::extract,
    private val now: () -> Long,
) : PageSource {

    override suspend fun load(url: String, feedHtml: String): PageResult = withContext(Dispatchers.Default) {
        // Many encrypted websites still name their articles with an old address.
        val address = url.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
        val fetched = gate.one(address) {
            if (gate.pausedUntil(address) != null) Fetched.Failed(LoadError.REFUSED, null)
            else http.get(address, types = pageTypes, maxBytes = MAX_PAGE_BYTES).also { if (it is Fetched.Failed && it.retryAfterMs != null) gate.pause(address, now() + it.retryAfterMs) }
        }
        when (fetched) {
            is Fetched.Body -> read(address, fetched, feedHtml)
            is Fetched.Failed -> PageResult.Failed(
                when (fetched.error) {
                    LoadError.OFFLINE, LoadError.TIMEOUT -> PageProblem.OFFLINE
                    LoadError.REFUSED -> PageProblem.REFUSED
                    else -> PageProblem.OTHER
                },
            )
            Fetched.Unchanged -> PageResult.Failed(PageProblem.OTHER)
        }
    }

    private fun read(address: String, body: Fetched.Body, feedHtml: String): PageResult {
        if (asksForConsent(body.finalUrl) && !asksForConsent(address)) return PageResult.Failed(PageProblem.CONSENT)
        if (body.contentType?.lowercase() !in pageTypes) return PageResult.Failed(PageProblem.NO_TEXT)
        val page = try {
            extract(body.bytes, body.charset, body.finalUrl)
        } catch (_: RuntimeException) {
            // A page nobody foresaw must not close the app.
            return PageResult.Failed(PageProblem.OTHER)
        } catch (_: StackOverflowError) {
            return PageResult.Failed(PageProblem.OTHER)
        } catch (_: OutOfMemoryError) {
            return PageResult.Failed(PageProblem.OTHER)
        } ?: return PageResult.Failed(PageProblem.NO_TEXT)
        val length = textLength(page.html)
        val inFeed = textLength(feedHtml)
        return when {
            page.limited -> PageResult.Text(if (length < inFeed) PageText(feedHtml, address, limited = true) else page)
            length in SHORTEST_TEXT..inFeed && length >= inFeed * 0.8 && !isCutOff(feedHtml) -> PageResult.Text(PageText(feedHtml, address, limited = false))
            length < SHORTEST_TEXT || length <= inFeed -> PageResult.Failed(PageProblem.NO_TEXT)
            else -> PageResult.Text(page)
        }
    }

    private fun asksForConsent(url: String) = url.toHttpUrlOrNull()?.let { "${it.host}${it.encodedPath}".lowercase() }.orEmpty().let { place -> consentWords.any { it in place } }

    private companion object {
        /** Pages are much smaller than feeds, and taking them apart needs many times their size. */
        const val MAX_PAGE_BYTES = 3L * 1024 * 1024
        val pageTypes = setOf("text/html", "application/xhtml+xml")
        val consentWords = listOf("zustimmung", "consent", "cookiewall")
    }
}
