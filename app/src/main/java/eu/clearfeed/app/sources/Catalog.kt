package eu.clearfeed.app.sources

enum class CatalogGroup { NEWS, TECH, GOOD_NEWS, INTERNATIONAL }

/** [host] is the website a user would type, without "www.". */
data class CatalogFeed(val name: String, val host: String, val feedUrl: String, val siteUrl: String, val group: CatalogGroup)

/** The feeds the app suggests. Also used when someone types the address of one of these websites, as not all of them reveal their feed. */
object Catalog {
    private fun feed(name: String, host: String, feedUrl: String, group: CatalogGroup) = CatalogFeed(name, host, feedUrl, "https://$host/", group)

    val feeds: List<CatalogFeed> = listOf(
        feed("tagesschau", "tagesschau.de", "https://www.tagesschau.de/index~rss2.xml", CatalogGroup.NEWS),
        feed("DER SPIEGEL", "spiegel.de", "https://www.spiegel.de/schlagzeilen/index.rss", CatalogGroup.NEWS),
        feed("DIE ZEIT", "zeit.de", "https://newsfeed.zeit.de/index", CatalogGroup.NEWS),
        feed("buten un binnen", "butenunbinnen.de", "https://www.butenunbinnen.de/feed/rss/neuste-inhalte100.xml", CatalogGroup.NEWS),
        feed("heise", "heise.de", "https://www.heise.de/rss/heise-atom.xml", CatalogGroup.TECH),
        feed("Golem", "golem.de", "https://rss.golem.de/rss.php?feed=RSS2.0", CatalogGroup.TECH),
        feed("9to5Google", "9to5google.com", "https://9to5google.com/feed/", CatalogGroup.TECH),
        feed("Good News", "goodnews.eu", "https://goodnews.eu/feed/", CatalogGroup.GOOD_NEWS),
        feed("Good News Magazin", "goodnews-magazin.de", "https://goodnews-magazin.de/feed/", CatalogGroup.GOOD_NEWS),
        feed("Gute Nachrichten", "gute-nachrichten.com.de", "https://gute-nachrichten.com.de/feed/", CatalogGroup.GOOD_NEWS),
        feed("good news for you", "goodnews-for-you.de", "https://goodnews-for-you.de/feed/", CatalogGroup.GOOD_NEWS),
        feed("New York Times", "nytimes.com", "https://rss.nytimes.com/services/xml/rss/nyt/HomePage.xml", CatalogGroup.INTERNATIONAL),
        feed("Washington Post", "washingtonpost.com", "https://feeds.washingtonpost.com/rss/world", CatalogGroup.INTERNATIONAL),
    )

    fun sections(german: Boolean): List<Pair<CatalogGroup, List<CatalogFeed>>> {
        val order = if (german) listOf(CatalogGroup.NEWS, CatalogGroup.TECH, CatalogGroup.GOOD_NEWS, CatalogGroup.INTERNATIONAL)
        else listOf(CatalogGroup.INTERNATIONAL, CatalogGroup.TECH, CatalogGroup.NEWS, CatalogGroup.GOOD_NEWS)
        return order.map { group ->
            val inGroup = feeds.filter { it.group == group }
            group to if (german) inGroup else inGroup.sortedByDescending { it.host == "9to5google.com" }
        }
    }

    fun byHost(host: String): CatalogFeed? = feeds.find { it.host == host }
}
