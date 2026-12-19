package eu.clearfeed.app.net

import eu.clearfeed.app.core.feed.ParsedFeed
import eu.clearfeed.app.data.LoadError
import eu.clearfeed.app.data.Source

/** Where loaded feeds go. Every method tolerates that the source was removed in the meantime. */
interface LoadTarget {
    /** Without those whose server asked to wait. */
    suspend fun sourcesToLoad(): List<Source>
    suspend fun applyFeed(sourceId: Long, feed: ParsedFeed, etag: String?, lastModified: String?)
    suspend fun applyUnchanged(sourceId: Long)
    suspend fun applyError(sourceId: Long, error: LoadError, notBefore: Long?)
    suspend fun cleanUp()
}
