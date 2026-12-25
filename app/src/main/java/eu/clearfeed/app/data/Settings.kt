package eu.clearfeed.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class ThemeChoice { SYSTEM, LIGHT, DARK }

/** The colour schemes of clearnotes. */
enum class SchemeChoice { BLUE, GRAPHITE, OLED, SAGE, SAND, PEAR }

/** For articles and headlines; the rest of the app is always in Inter. */
enum class FontChoice { INTER, ROBOTO, OPEN_SANS, LEXEND_DECA, ATKINSON, LORA, MERRIWEATHER, SOURCE_SERIF, LITERATA, JETBRAINS_MONO }

/** How large the text of an article is, on top of the setting of the phone. */
enum class TextSize(val factor: Float) {
    SMALL(0.9f), NORMAL(1f), LARGE(1.15f), LARGER(1.3f), LARGEST(1.5f);

    /** Null at the end of the row. */
    val smaller: TextSize? get() = entries.getOrNull(ordinal - 1)
    val larger: TextSize? get() = entries.getOrNull(ordinal + 1)
}

data class SettingsValues(
    val theme: ThemeChoice = ThemeChoice.SYSTEM, val textSize: TextSize = TextSize.NORMAL, val hideAds: Boolean = true,
    val scheme: SchemeChoice = SchemeChoice.BLUE, val font: FontChoice = FontChoice.INTER,
)

/** What the user has chosen. Whatever cannot be read falls back to the default. */
class Settings(private val store: DataStore<Preferences>) {
    val values: Flow<SettingsValues> = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }.map { stored ->
        SettingsValues(
            theme = ThemeChoice.entries.find { it.name == stored[THEME] } ?: ThemeChoice.SYSTEM,
            textSize = TextSize.entries.find { it.name == stored[TEXT_SIZE] } ?: TextSize.NORMAL,
            hideAds = stored[HIDE_ADS] ?: true,
            scheme = SchemeChoice.entries.find { it.name == stored[SCHEME] } ?: SchemeChoice.BLUE,
            font = FontChoice.entries.find { it.name == stored[FONT] } ?: FontChoice.INTER,
        )
    }.distinctUntilChanged()

    suspend fun setTheme(value: ThemeChoice) { store.edit { it[THEME] = value.name } }
    suspend fun setTextSize(value: TextSize) { store.edit { it[TEXT_SIZE] = value.name } }
    suspend fun setHideAds(value: Boolean) { store.edit { it[HIDE_ADS] = value } }
    suspend fun setScheme(value: SchemeChoice) { store.edit { it[SCHEME] = value.name } }
    suspend fun setFont(value: FontChoice) { store.edit { it[FONT] = value.name } }

    /** All at once, for a backup that is restored. */
    suspend fun setAll(values: SettingsValues) {
        store.edit {
            it[THEME] = values.theme.name
            it[TEXT_SIZE] = values.textSize.name
            it[HIDE_ADS] = values.hideAds
            it[SCHEME] = values.scheme.name
            it[FONT] = values.font.name
        }
    }

    companion object {
        /** Also the name of the file, which the rules for the backup mention. */
        const val FILE = "settings"
        val REPLACE_BROKEN = ReplaceFileCorruptionHandler { emptyPreferences() }
        private val THEME = stringPreferencesKey("theme")
        private val TEXT_SIZE = stringPreferencesKey("textSize")
        private val HIDE_ADS = booleanPreferencesKey("hideAds")
        private val SCHEME = stringPreferencesKey("scheme")
        private val FONT = stringPreferencesKey("font")
    }
}
