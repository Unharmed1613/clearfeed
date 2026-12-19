package eu.clearfeed.app.net

/** Decides whether coming to the foreground loads the feeds. Lives as long as the app process. */
class RefreshPolicy(private val now: () -> Long) {
    private var refreshedAt: Long? = null

    fun onForeground(): Boolean = refreshedAt.let { it == null || now() - it >= PAUSE_MS || now() < it }
    fun onRefreshed() { refreshedAt = now() }

    private companion object { const val PAUSE_MS = 10 * 60 * 1000L }
}
