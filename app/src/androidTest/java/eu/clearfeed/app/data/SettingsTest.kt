package eu.clearfeed.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class SettingsTest {
    private val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "settings-${System.nanoTime()}")
    private val file = File(folder, "settings.preferences_pb")
    private var scope = CoroutineScope(Dispatchers.IO + Job())
    private fun data(): DataStore<Preferences> = PreferenceDataStoreFactory.create(Settings.REPLACE_BROKEN, scope = scope) { file }
    private suspend fun restart() { scope.coroutineContext.job.cancelAndJoin(); scope = CoroutineScope(Dispatchers.IO + Job()) }

    @After fun close() = runBlocking { restart(); folder.deleteRecursively(); Unit }

    @Test fun defaults() = runBlocking {
        assertEquals(SettingsValues(ThemeChoice.SYSTEM, TextSize.NORMAL, hideAds = true, SchemeChoice.BLUE, FontChoice.INTER), Settings(data()).values.first())
    }

    @Test fun valuesSurviveRestart() = runBlocking {
        val before = Settings(data())
        before.setTheme(ThemeChoice.DARK)
        before.setTextSize(TextSize.LARGER)
        before.setHideAds(false)
        before.setScheme(SchemeChoice.SAND)
        before.setFont(FontChoice.LORA)
        restart()
        assertEquals(SettingsValues(ThemeChoice.DARK, TextSize.LARGER, hideAds = false, SchemeChoice.SAND, FontChoice.LORA), Settings(data()).values.first())
    }

    @Test fun unknownValueFallsBack() = runBlocking {
        val data = data()
        data.edit { it[stringPreferencesKey("theme")] = "PURPLE"; it[stringPreferencesKey("textSize")] = "HUGE"; it[stringPreferencesKey("scheme")] = "PURPLE"; it[stringPreferencesKey("font")] = "COMIC" }
        assertEquals(SettingsValues(), Settings(data).values.first())
    }

    @Test fun brokenFileFallsBackAndCanBeWritten() = runBlocking {
        folder.mkdirs()
        file.writeBytes(ByteArray(64) { -1 })
        val settings = Settings(data())
        assertEquals(SettingsValues(), settings.values.first())
        settings.setTheme(ThemeChoice.LIGHT)
        assertEquals(ThemeChoice.LIGHT, settings.values.first().theme)
    }
}
