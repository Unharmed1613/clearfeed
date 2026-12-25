package eu.clearfeed.app.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.clearfeed.app.R
import eu.clearfeed.app.data.FontChoice
import eu.clearfeed.app.data.SchemeChoice
import eu.clearfeed.app.ui.theme.SchemeColors
import eu.clearfeed.app.ui.theme.label
import eu.clearfeed.app.ui.theme.nameFamily
import eu.clearfeed.app.ui.theme.schemeColors

@Composable
fun SchemeChoices(chosen: SchemeChoice, choose: (SchemeChoice) -> Unit) = Column(Modifier.padding(top = 16.dp)) {
    Text(stringResource(R.string.color_scheme), Side.padding(bottom = 4.dp).semantics { heading() }, fontSize = 16.sp, lineHeight = 21.sp)
    Column(Modifier.selectableGroup()) {
        for (scheme in SchemeChoice.entries) Choice(stringResource(scheme.text), scheme == chosen, end = { Preview(scheme) }) { choose(scheme) }
    }
}

/** Light on the left, dark on the right. Says nothing that the name does not say. */
@Composable
private fun Preview(scheme: SchemeChoice) {
    val shape = RoundedCornerShape(6.dp)
    Row(Modifier.size(56.dp, 28.dp).clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)) {
        for (dark in listOf(false, true)) Half(schemeColors(scheme, dark), Modifier.weight(1f))
    }
}

@Composable
private fun Half(colors: SchemeColors, modifier: Modifier) = Column(modifier.fillMaxHeight().background(colors.material.surface).padding(horizontal = 6.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
    Line(colors.brand)
    Line(colors.material.outlineVariant)
}

@Composable
private fun Line(color: Color) = Box(Modifier.fillMaxWidth().height(3.dp).background(color))

@Composable
fun FontRow(chosen: FontChoice, choose: (FontChoice) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).clickable(role = Role.Button) { open = true }.heightIn(min = 56.dp).then(Side).padding(vertical = 8.dp), Arrangement.Center) {
        Text(stringResource(R.string.font), fontSize = 16.sp, lineHeight = 21.sp)
        Text(chosen.label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
    }
    if (open) FontDialog(chosen, { open = false; choose(it) }, cancel = { open = false })
}

@Composable
private fun FontDialog(chosen: FontChoice, choose: (FontChoice) -> Unit, cancel: () -> Unit) = AlertDialog(
    onDismissRequest = cancel,
    title = { Text(stringResource(R.string.font)) },
    text = { FontList(chosen, choose) },
    confirmButton = {},
    dismissButton = { TextButton(cancel) { Text(stringResource(R.string.cancel)) } },
)

/** Begins at the chosen one. */
@Composable
internal fun FontList(chosen: FontChoice, choose: (FontChoice) -> Unit) = LazyColumn(Modifier.selectableGroup(), rememberLazyListState(chosen.ordinal)) {
    items(FontChoice.entries) { font -> Choice(font.label, font == chosen, edge = Modifier, family = font.nameFamily) { choose(font) } }
}

@get:StringRes
private val SchemeChoice.text
    get() = when (this) {
        SchemeChoice.BLUE -> R.string.scheme_blue
        SchemeChoice.GRAPHITE -> R.string.scheme_graphite
        SchemeChoice.OLED -> R.string.scheme_oled
        SchemeChoice.SAGE -> R.string.scheme_sage
        SchemeChoice.SAND -> R.string.scheme_sand
        SchemeChoice.PEAR -> R.string.scheme_pear
    }
