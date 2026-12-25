package eu.clearfeed.app.ui.settings

import androidx.annotation.StringRes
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

internal val Side = Modifier.padding(horizontal = 22.dp)

@Composable
fun SettingsScreen(model: SettingsViewModel, transfer: TransferViewModel, hasSources: Boolean, openBackup: () -> Unit, back: () -> Unit) {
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
            SwitchRow(R.string.hide_ads, R.string.hide_ads_note, values.hideAds, model::onHideAds)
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
        item("backup") {
            Group(R.string.backup)
            Quiet(stringResource(R.string.backup_row_note))
            OutlinedButton(openBackup, Side.heightIn(min = 48.dp)) { Text(stringResource(R.string.open_backup_screen)) }
        }
        item("version") { Quiet("clearfeed ${BuildConfig.VERSION_NAME}", Modifier.padding(top = 32.dp)) }
    }
}

@Composable
internal fun Group(@StringRes title: Int) = Text(stringResource(title), Side.padding(top = 24.dp, bottom = 4.dp).semantics { heading() }, style = SectionTitle)

@Composable
internal fun Quiet(text: String, modifier: Modifier = Modifier) =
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
internal fun SwitchRow(@StringRes label: Int, @StringRes note: Int, on: Boolean, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change).heightIn(min = 56.dp).then(Side).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 16.dp)) {
        Text(stringResource(label), fontSize = 16.sp, lineHeight = 21.sp)
        Text(stringResource(note), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
    }
    Switch(on, onCheckedChange = null)
}

@get:StringRes
private val ThemeChoice.text
    get() = when (this) {
        ThemeChoice.SYSTEM -> R.string.theme_system
        ThemeChoice.LIGHT -> R.string.theme_light
        ThemeChoice.DARK -> R.string.theme_dark
    }
