package eu.clearfeed.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import eu.clearfeed.app.core.feed.ParsedFeed
import eu.clearfeed.app.core.feed.ParsedItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant

/** Fills the list with made-up articles: adb shell am broadcast -n eu.clearfeed.app.debug/eu.clearfeed.app.SampleDataReceiver --ei count 1000 --ei read 4000 */
class SampleDataReceiver : BroadcastReceiver() {
    private val sources = listOf("Küstenpost", "Fernweh-Blog", "Gartenjahr", "Backstube", "Klangarchiv", "Werkbank")
    private val titles = listOf(
        "Der letzte Leuchtturmwärter erzählt", "Mit dem Nachtzug bis an den Fuß der Alpen", "Was im Dezember noch in die Erde darf",
        "Sauerteig, der auch im Winter aufgeht", "Zehn Platten für lange Abende", "Ein Hobel aus Birnbaum und was er nach vierzig Jahren in der Werkstatt noch kann",
        "Fähren fahren über die Feiertage öfter",
    )
    private val text = """<p>Dreißig Jahre lang hat er das Licht gehütet. <b>Jetzt</b> übernimmt die Technik, sagt er, und
        <a href="https://example.com/?utm_source=x">geht trotzdem jeden Abend hinauf</a>.</p><h2>Eine Treppe mit 142 Stufen</h2>
        <p>Oben riecht es nach Öl und Salz. Drei Dinge nimmt er immer mit:</p><ul><li>eine Kanne Tee</li><li>das Logbuch</li><li>ein Tuch für die Linse</li></ul>
        <blockquote>Das Meer ist nie zweimal gleich.</blockquote><p>Im Frühjahr soll der Turm für Besucher öffnen.</p>
        <iframe src="https://www.youtube.com/embed/abc"></iframe>"""

    override fun onReceive(context: Context, intent: Intent) {
        val read = intent.getIntExtra("read", 0)
        val count = intent.getIntExtra("count", 60) + read
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            val now = Instant.now()
            sources.forEachIndexed { s, name ->
                val items = (s until count step sources.size).map {
                    // Large numbers must fit into the 48 hours that the first load takes.
                    val seconds = if (count > 200) it * 45L * 3_600 / count else it * 47L * 60
                    ParsedItem("probe-$it", "https://example.com/$it", titles[it % titles.size], now.minusSeconds(seconds), text)
                }
                context.graph.store.addSource("https://probe-$s-$count.invalid/feed", null, name, ParsedFeed(name, null, items))
            }
            // The oldest are read.
            context.graph.store.run { unread.first().takeLast(read).forEach { markRead(it.id) } }
            pending.finish()
        }
    }
}
