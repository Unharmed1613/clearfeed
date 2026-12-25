package eu.clearfeed.app.backup

import eu.clearfeed.app.core.opml.OpmlFeed
import eu.clearfeed.app.data.FontChoice
import eu.clearfeed.app.data.SchemeChoice
import eu.clearfeed.app.data.SettingsValues
import eu.clearfeed.app.data.TextSize
import eu.clearfeed.app.data.ThemeChoice
import eu.clearfeed.app.sources.Catalog
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupFileTest {
    private val standard = SettingsValues()
    private fun read(text: String, current: SettingsValues = standard) = BackupFile.read(text.toByteArray(), current)
    private fun data(text: String, current: SettingsValues = standard) = (read(text, current) as BackupContent.Ok).data

    @Test fun everythingComesBack() {
        val all = BackupData(
            SettingsValues(ThemeChoice.DARK, TextSize.LARGER, false, SchemeChoice.SAND, FontChoice.LORA),
            listOf(OpmlFeed("https://a.example/feed?x=1&y=2", "https://a.example/", "Müller „A“ <b> \"c\""), OpmlFeed("https://b.example/feed", null, "B")),
        )
        assertEquals(all, data(BackupFile.write(all)))
        assertEquals(BackupFile.write(all), BackupFile.write(all))
    }

    /** Otherwise a source that is still there would be added a second time. */
    @Test fun addressesTheAppStoresComeBackUnchanged() {
        val found = listOf("https://Example.com:443/Feed?q=a b&x=%C3%BC", "https://müller.example/ü/feed", "https://example.com").map { it.toHttpUrl().toString() }
        for (url in Catalog.feeds.map { it.feedUrl } + found)
            assertEquals(url, data(BackupFile.write(BackupData(standard, listOf(OpmlFeed(url, null, "x"))))).sources.single().feedUrl)
    }

    @Test fun otherFilesAreRefused() {
        for (text in listOf("", "hello", "[]", "{}", "<opml/>", """{"app":"clearnotes","version":1,"sources":[]}""", """{"app":"clearfeed","sources":[]}""", """{"app":"clearfeed","version":1}"""))
            assertEquals(text, BackupContent.NotABackup, read(text))
        assertEquals(BackupContent.TooNew, read("""{"app":"clearfeed","version":2,"sources":[]}"""))
    }

    @Test fun unknownSettingsStayAsTheyAre() {
        val current = SettingsValues(ThemeChoice.DARK, TextSize.LARGE, false, SchemeChoice.PEAR, FontChoice.LITERATA)
        assertEquals(current, data("""{"app":"clearfeed","version":1,"settings":{"theme":"NEON","font":7},"sources":[]}""", current).settings)
        assertEquals(current, data("""{"app":"clearfeed","version":1,"sources":[]}""", current).settings)
    }

    /** Files can be changed by hand: only addresses the app would also take from the user get in. */
    @Test fun unusableSourcesAreLeftOut() {
        val sources = """[{"feed":"file:///etc/hosts","name":"x"},{"feed":"javascript:1"},{"name":"y"},3,{"feed":"http://a.example/feed","name":" "},{"feed":"https://a.example/feed","name":"twice"}]"""
        assertEquals(listOf(OpmlFeed("https://a.example/feed", null, "a.example")), data("""{"app":"clearfeed","version":1,"sources":$sources}""").sources)
    }

    @Test fun googleGetsNothingWhileSwitchedOff() {
        assertFalse(mayBackUp(on = false, transportFlags = 0))
        assertTrue(mayBackUp(on = true, transportFlags = 0))
        assertTrue(mayBackUp(on = false, transportFlags = android.app.backup.BackupAgent.FLAG_DEVICE_TO_DEVICE_TRANSFER))
    }
}
