package eu.clearfeed.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import eu.clearfeed.app.ui.theme.Display
import eu.clearfeed.app.ui.theme.LocalDarkTheme
import eu.clearfeed.app.ui.theme.LocalScheme
import eu.clearfeed.app.ui.theme.sourceColor

/** The width beyond which lines get too long to read. */
val ContentWidth = 640.dp

val ScreenTitle = TextStyle(fontFamily = Display, fontSize = 29.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.03).em)
val SectionTitle = TextStyle(fontFamily = Display, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em)

@Composable
fun SourceSquare(colorIndex: Int, modifier: Modifier = Modifier) =
    Box(modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(sourceColor(colorIndex, LocalDarkTheme.current)))

/** The filled button: only this one has the brand colour of the scheme. */
@Composable
fun MainButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val scheme = LocalScheme.current
    Button(onClick, modifier.heightIn(min = 48.dp), enabled, colors = ButtonDefaults.buttonColors(scheme.brand, scheme.onBrand), content = content)
}

@Composable
fun IconAction(@DrawableRes icon: Int, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    IconButton(onClick, modifier.size(48.dp)) { Icon(painterResource(icon), contentDescription = label) }
