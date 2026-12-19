package eu.clearfeed.app.core.url

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What the user typed as an address. */
sealed interface InputUrl {
    data class Ok(val url: String) : InputUrl
    data object HttpOnly : InputUrl
    data object Invalid : InputUrl
}

object Urls {
    private val scheme = Regex("^([a-z][a-z0-9+.-]*)://", RegexOption.IGNORE_CASE)

    fun normalizeInput(text: String): InputUrl {
        val input = text.trim().replace(Regex("^feed:(//)?(?=https?://)", RegexOption.IGNORE_CASE), "")
        if (input.isEmpty() || input.any { it.isWhitespace() }) return InputUrl.Invalid
        val full = when (scheme.find(input)?.groupValues?.get(1)?.lowercase()) {
            null -> "https://$input"
            "https" -> input
            "feed" -> "https" + input.substring(4)
            "http" -> return InputUrl.HttpOnly
            else -> return InputUrl.Invalid
        }
        val url = full.toHttpUrlOrNull() ?: return InputUrl.Invalid
        if ('.' !in url.host.trim('.') || url.username.isNotEmpty()) return InputUrl.Invalid
        return InputUrl.Ok(url.toString())
    }

    /** Removes what only tells the publisher where a click came from. Leaves the rest of the address untouched. */
    fun stripTracking(url: String): String {
        val fragment = url.substringAfter('#', "")
        val beforeFragment = url.substringBefore('#')
        val query = beforeFragment.substringAfter('?', "").split('&').filter { it.isNotEmpty() && !isTracking(it) }.joinToString("&")
        return buildString {
            append(beforeFragment.substringBefore('?'))
            if (query.isNotEmpty()) append('?').append(query)
            if (fragment.isNotEmpty() && !fragment.equals("ref=rss", ignoreCase = true) && !isTracking(fragment)) append('#').append(fragment)
        }
    }

    private fun isTracking(parameter: String): Boolean {
        val name = parameter.substringBefore('=').lowercase()
        return name.startsWith("utm_") || name == "wt_mc" || name == "fbclid" || name == "gclid"
    }

    /** Lower case, without a leading "www.". */
    fun host(url: String): String = url.toHttpUrlOrNull()?.host?.removePrefix("www.").orEmpty()

    /** The absolute http(s) address of a link, or null if it is none. */
    fun resolve(base: String?, link: String): HttpUrl? {
        val trimmed = link.trim()
        if (trimmed.isEmpty()) return null
        return base?.toHttpUrlOrNull()?.resolve(trimmed) ?: (if (trimmed.startsWith("//")) "https:$trimmed" else trimmed).toHttpUrlOrNull()
    }
}
