package eu.clearfeed.app.backup

import eu.clearfeed.app.core.opml.Opml
import eu.clearfeed.app.core.opml.OpmlFeed
import eu.clearfeed.app.data.FontChoice
import eu.clearfeed.app.data.SchemeChoice
import eu.clearfeed.app.data.SettingsValues
import eu.clearfeed.app.data.TextSize
import eu.clearfeed.app.data.ThemeChoice
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What a backup holds: the sources and the settings, never articles or what was read. */
data class BackupData(val settings: SettingsValues, val sources: List<OpmlFeed>)

sealed interface BackupContent {
    data class Ok(val data: BackupData) : BackupContent
    /** Written by a newer version of the app. */
    data object TooNew : BackupContent
    data object NotABackup : BackupContent
}

/** The backup as text. The same content always gives the same text. */
object BackupFile {
    private const val APP = "clearfeed"
    private const val VERSION = 1

    fun write(data: BackupData): String {
        val settings = JSONObject().put("theme", data.settings.theme.name).put("textSize", data.settings.textSize.name)
            .put("hideAds", data.settings.hideAds).put("scheme", data.settings.scheme.name).put("font", data.settings.font.name)
        val sources = JSONArray(data.sources.map { JSONObject().put("feed", it.feedUrl).putOpt("site", it.siteUrl).put("name", it.name) })
        return JSONObject().put("app", APP).put("version", VERSION).put("settings", settings).put("sources", sources).toString(2) + "\n"
    }

    /** Settings that are missing or unknown stay as they are in [current]. */
    fun read(bytes: ByteArray, current: SettingsValues): BackupContent {
        val root = try { JSONObject(String(bytes).removePrefix("\uFEFF")) } catch (_: JSONException) { return BackupContent.NotABackup }
        if (root.optString("app") != APP) return BackupContent.NotABackup
        val version = root.optInt("version")
        if (version > VERSION) return BackupContent.TooNew
        val list = root.optJSONArray("sources")
        if (version < 1 || list == null) return BackupContent.NotABackup
        val stored = root.optJSONObject("settings") ?: JSONObject()
        val settings = SettingsValues(
            theme = ThemeChoice.entries.find { it.name == stored.optString("theme") } ?: current.theme,
            textSize = TextSize.entries.find { it.name == stored.optString("textSize") } ?: current.textSize,
            hideAds = stored.optBoolean("hideAds", current.hideAds),
            scheme = SchemeChoice.entries.find { it.name == stored.optString("scheme") } ?: current.scheme,
            font = FontChoice.entries.find { it.name == stored.optString("font") } ?: current.font,
        )
        val sources = (0 until list.length()).mapNotNull { i ->
            val entry = list.optJSONObject(i) ?: return@mapNotNull null
            Opml.feed(entry.optString("feed"), entry.optString("site").ifEmpty { null }, entry.optString("name"))
        }
        return BackupContent.Ok(BackupData(settings, sources.distinctBy { it.feedUrl }))
    }
}
