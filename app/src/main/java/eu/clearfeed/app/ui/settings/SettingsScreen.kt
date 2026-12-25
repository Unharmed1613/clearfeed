package eu.clearfeed.app.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearfeed.app.BuildConfig
import eu.clearfeed.app.R
import eu.clearfeed.app.data.TextSize
import eu.clearfeed.app.data.ThemeChoice
import eu.clearfeed.app.ui.Page
import eu.clearfeed.app.ui.SectionTitle
import eu.clearfeed.app.ui.list.StorageFullBar
import eu.clearfeed.app.ui.sources.ExportButton
import eu.clearfeed.app.ui.sources.ImportButton
import eu.clearfeed.app.ui.sources.TransferNoteText
import eu.clearfeed.app.ui.sources.TransferViewModel
import eu.clearfeed.app.ui.theme.LocalReading

/** Google Play asks news apps for a contact address in the app. The same address is in the declaration in the Play Console. */
private const val CONTACT = "https://clearapps.eu/imprint.html"
private const val PRIVACY = "https://clearapps.eu/clearfeed/privacy.html"

internal val Side = Modifier.padding(horizontal = 22.dp)

@Composable
fun SettingsScreen(model: SettingsViewModel, transfer: TransferViewModel, hasSources: Boolean, back: () -> Unit) {
    val values = model.values.collectAsStateWithLifecycle().value ?: return
    val storageFull by model.storageFull.collectAsStateWithLifecycle()
    Page(stringResource(R.string.settings), back, bottom = if (storageFull) ({ StorageFullBar(model::onStorageFullShown) }) else null) {
        item("appearance") {
            Group(R.string.appearance)
            Column(Modifier.selectableGroup()) { for (choice in ThemeChoice.entries) Choice(stringResource(choice.text), choice == values.theme) { model.onTheme(choice) } }
            SchemeChoices(values.scheme, model::onScheme)
            FontRow(values.font, model::onFont)
            TextSizeChoice(values.textSize) { model.onTextSize(it) }
        }
        item("articles") {
            Group(R.string.articles)
            HideAds(values.hideAds, model::onHideAds)
            Quiet(stringResource(R.string.keep_note))
        }
        item("sources") {
            Group(R.string.source_list)
            Column(Side.padding(top = 8.dp), Arrangement.spacedBy(4.dp)) {
                ImportButton(transfer)
                ExportButton(transfer, enabled = hasSources)
                TransferNoteText(transfer)
            }
        }
        item("about") { About() }
    }
}

@Composable
private fun About() {
    val context = LocalContext.current
    var noBrowser by rememberSaveable { mutableStateOf(false) }
    fun open(url: String) {
        noBrowser = try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
            false
        } catch (_: ActivityNotFoundException) { true }
    }
    Group(R.string.about)
    Link(R.string.contact) { open(CONTACT) }
    Link(R.string.privacy_policy) { open(PRIVACY) }
    if (noBrowser) Quiet(stringResource(R.string.no_browser))
    Quiet("clearfeed ${BuildConfig.VERSION_NAME}")
}

@Composable
private fun Link(@StringRes label: Int, open: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).heightIn(min = 48.dp).then(Side), verticalAlignment = Alignment.CenterVertically,
) { Text(stringResource(label), Modifier.padding(vertical = 8.dp), fontSize = 16.sp, lineHeight = 21.sp) }

@Composable
private fun Group(@StringRes title: Int) = Text(stringResource(title), Side.padding(top = 24.dp, bottom = 4.dp).semantics { heading() }, style = SectionTitle)

@Composable
private fun Quiet(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.then(Side).padding(vertical = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)

@Composable
internal fun Choice(
    label: String, chosen: Boolean, edge: Modifier = Side, family: FontFamily? = null, end: (@Composable () -> Unit)? = null, choose: () -> Unit,
) = Row(
    Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton, onClick = choose).heightIn(min = 48.dp).then(edge), verticalAlignment = Alignment.CenterVertically,
) {
    RadioButton(chosen, onClick = null)
    Text(label, Modifier.weight(1f).padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp), fontSize = 16.sp, fontFamily = family, lineHeight = 21.sp)
    end?.invoke()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextSizeChoice(size: TextSize, change: (TextSize) -> Unit) = Column(Side.padding(top = 16.dp)) {
    Text(stringResource(R.string.text_size_in_articles), fontSize = 16.sp, lineHeight = 21.sp)
    TextScale(size) { Text(stringResource(R.string.text_sample), Modifier.padding(top = 8.dp, bottom = 12.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = LocalReading.current.body) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton({ size.smaller?.let(change) }, Modifier.heightIn(min = 48.dp), enabled = size.smaller != null) { Text(stringResource(R.string.smaller)) }
        OutlinedButton({ size.larger?.let(change) }, Modifier.heightIn(min = 48.dp), enabled = size.larger != null) { Text(stringResource(R.string.larger)) }
    }
}

@Composable
private fun HideAds(hide: Boolean, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(hide, role = Role.Switch, onValueChange = change).heightIn(min = 56.dp).then(Side).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 16.dp)) {
        Text(stringResource(R.string.hide_ads), fontSize = 16.sp, lineHeight = 21.sp)
        Text(stringResource(R.string.hide_ads_note), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
    }
    Switch(hide, onCheckedChange = null)
}

@get:StringRes
private val ThemeChoice.text
    get() = when (this) {
        ThemeChoice.SYSTEM -> R.string.theme_system
        ThemeChoice.LIGHT -> R.string.theme_light
        ThemeChoice.DARK -> R.string.theme_dark
    }
