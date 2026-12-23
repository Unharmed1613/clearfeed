package eu.clearfeed.app.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import eu.clearfeed.app.R
import eu.clearfeed.app.data.TextSize

/** Enlarges text on top of what the phone does, which enlarges small text more than large text. */
private data class TextDensity(private val phone: Density, private val factor: Float) : Density {
    override val density get() = phone.density
    override val fontScale get() = phone.fontScale * factor
    override fun TextUnit.toDp(): Dp = with(phone) { this@toDp.toDp() } * factor
    override fun Dp.toSp(): TextUnit = with(phone) { (this@toSp / factor).toSp() }
}

@Composable
fun TextScale(size: TextSize, content: @Composable () -> Unit) {
    val phone = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides if (size == TextSize.NORMAL) phone else remember(phone, size) { TextDensity(phone, size.factor) }, content = content)
}

/** "Aa": stays open, so that one can try the sizes. */
@Composable
fun TextSizeMenu(size: TextSize, change: (TextSize) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val label = stringResource(R.string.text_size)
    Box {
        IconButton({ menu = true }, Modifier.size(48.dp)) {
            // An icon, so it does not grow with the text of the phone.
            Text("Aa", Modifier.clearAndSetSemantics { contentDescription = label }, fontSize = with(LocalDensity.current) { 18.dp.toSp() }, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.smaller)) }, { size.smaller?.let(change) }, enabled = size.smaller != null)
            DropdownMenuItem({ Text(stringResource(R.string.larger)) }, { size.larger?.let(change) }, enabled = size.larger != null)
        }
    }
}
