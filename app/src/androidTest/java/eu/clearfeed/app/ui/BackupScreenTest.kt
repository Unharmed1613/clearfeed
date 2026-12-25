package eu.clearfeed.app.ui

import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import eu.clearfeed.app.R
import eu.clearfeed.app.backup.cloud.CloudProblem
import eu.clearfeed.app.backup.cloud.CloudService
import eu.clearfeed.app.backup.cloud.PhoneVault
import eu.clearfeed.app.backup.cloud.ServiceKeys
import eu.clearfeed.app.data.SchemeChoice
import eu.clearfeed.app.ui.settings.ChosenTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class BackupScreenTest {
    @get:Rule val rule = createComposeRule()
    private val data = TestStore()
    private val screens = TestScreens(data)
    private val file = File(context.cacheDir, "backup-${System.nanoTime()}.json")
    private val picker = FakePicker(file)
    @After fun close() { data.close(); file.delete() }

    private fun nodes(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes()
    private fun waitFor(text: String) = rule.waitUntil(5_000) { nodes(text).isNotEmpty() }
    private fun scrollTo(text: String) = rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
    private fun tap(id: Int) { scrollTo(text(id)); rule.onNodeWithText(text(id)).performClick() }
    private fun show() = rule.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker) { ChosenTheme(screens.models.settings) { screens.Content() } } }
    private fun open() {
        show()
        waitFor(text(R.string.today))
        rule.onNode(hasContentDescription(text(R.string.more_options))).performClick()
        rule.onNodeWithText(text(R.string.settings)).performClick()
        waitFor(text(R.string.appearance))
        tap(R.string.open_backup_screen)
        waitFor(text(R.string.backup_file))
    }
    private fun names() = runBlocking { data.store.sources.first().map { it.name } }
    private fun scheme() = runBlocking { screens.settings.values.first().scheme }

    @Test fun fileBringsSourcesAndSettingsBack() {
        // Small letters: names of servers are stored that way, and so are the addresses in a backup.
        val id = data.source("a"); data.source("b")
        runBlocking { screens.settings.setScheme(SchemeChoice.SAGE) }
        open()
        tap(R.string.save_backup)
        waitFor(text(R.string.backup_saved))
        runBlocking { data.store.removeSource(id); screens.settings.setScheme(SchemeChoice.PEAR) }
        data.source("c")
        tap(R.string.open_backup)
        waitFor(text(R.string.restored) + " " + plural(R.plurals.sources_added, 1) + ".")
        assertEquals(setOf("a", "b", "c"), names().toSet())
        assertEquals(SchemeChoice.SAGE, scheme())
        file.writeText("nothing")
        tap(R.string.open_backup)
        waitFor(text(R.string.not_a_backup))
        assertEquals(3, names().size)
    }

    @Test fun firstStartWithABackup() {
        val other = TestStore()
        other.source("A")
        runBlocking { file.writeBytes(TestScreens(other).backups.content()) }
        other.close()
        show()
        waitFor(text(R.string.what_to_read))
        tap(R.string.restore_backup)
        waitFor(text(R.string.backup_file))
        rule.onNodeWithText(text(R.string.save_backup)).assertIsNotEnabled()
        tap(R.string.open_backup)
        rule.waitUntil(5_000) { names() == listOf("A") }
        rule.waitUntil(5_000) { nodes(text(R.string.one_moment)).isEmpty() }
        rule.onNode(hasContentDescription(text(R.string.back))).performClick()
        rule.waitUntil(5_000) { nodes(text(R.string.what_to_read)).isEmpty() }
        assertTrue(nodes(text(R.string.backup_file)).isEmpty())
    }

    @Test fun googleIsOffUntilWanted() {
        data.source("A")
        open()
        scrollTo(text(R.string.google_backup_switch))
        rule.onNode(isToggleable()).assertIsOff().performClick()
        rule.onNode(isToggleable()).assertIsOn()
        assertTrue(screens.google.on.value)
    }

    @Test fun servicesWithoutKeysAreNotOffered() {
        data.source("A")
        open()
        assertTrue(nodes(text(R.string.cloud)).isEmpty())
        for (service in CloudService.entries) assertTrue(nodes(text(R.string.connect, service.label)).isEmpty())
    }

    @Test fun servicesWithKeysAreOffered() {
        data.source("A")
        screens.keys = ServiceKeys("a", "b", "c", false)
        open()
        val koofr = text(R.string.connect, "Koofr")
        scrollTo(koofr)
        rule.onNodeWithText(koofr).assertIsDisplayed()
        assertTrue(nodes(text(R.string.connect, "Dropbox")).isNotEmpty())
        assertTrue(nodes(text(R.string.connect, "Google Drive")).isEmpty())
    }

    @Test fun cloudBacksUpAndRestores() {
        val id = data.source("A")
        runBlocking { screens.cloud.connect(CloudService.KOOFR, "s", null) }
        open()
        scrollTo(text(R.string.connected, "Koofr"))
        tap(R.string.back_up_now)
        rule.waitUntil(5_000) { screens.clouds.stored.size == 1 && !screens.models.backup.busy.value }
        runBlocking { data.store.removeSource(id) }
        rule.waitForIdle()
        rule.waitUntil(5_000) { names().isEmpty() }
        tap(R.string.restore)
        waitFor(text(R.string.which_backup))
        val at = context.moment(screens.cloud.link.value!!.lastAt!!)
        rule.onNodeWithText(at).performClick()
        rule.waitUntil(5_000) { names() == listOf("A") }
        screens.clouds.problem = CloudProblem.SIGNED_OUT
        rule.waitUntil(5_000) { !screens.models.backup.busy.value }
        tap(R.string.back_up_now)
        rule.waitUntil(5_000) { screens.cloud.link.value?.problem == CloudProblem.SIGNED_OUT }
        scrollTo(text(R.string.connect_again))
        // The message lies over the lower edge until it goes away by itself.
        rule.waitUntil(20_000) { screens.models.backup.note.value == null }
        tap(R.string.disconnect)
        rule.waitUntil(5_000) { screens.cloud.link.value == null }
        assertEquals(1, screens.clouds.stored.size)
    }

    @Test fun secretsAreStoredEncrypted() {
        val vault = PhoneVault(context, setOf("test-secret"))
        vault.put("test-secret" to "geheim ä", "test-plain" to "1")
        val raw = context.getSharedPreferences("cloud", 0)
        assertFalse("geheim" in raw.getString("test-secret", "")!!)
        assertNotEquals("geheim ä", raw.getString("test-secret", ""))
        assertEquals("geheim ä", PhoneVault(context, setOf("test-secret"))["test-secret"])
        raw.edit().putString("test-secret", "broken").commit()
        assertNull(vault["test-secret"])
        vault.put("test-secret" to null, "test-plain" to null)
        assertNull(vault["test-plain"])
    }

    @Test fun onlyTheAppItselfTakesTheAnswer() {
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("${context.packageName}://oauth/koofr?state=x&code=y")).addCategory(Intent.CATEGORY_BROWSABLE)
        assertEquals(listOf(context.packageName), context.packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName })
    }
}
