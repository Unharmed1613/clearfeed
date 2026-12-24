package eu.clearfeed.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import eu.clearfeed.app.R
import eu.clearfeed.app.data.FontChoice
import eu.clearfeed.app.data.SchemeChoice

/** The small squares that mark a source, the only coloured thing in the app: first for the light theme, second for the dark one. */
private val sourceColors = listOf(
    Color(0xFFC9772F) to Color(0xFFE79A55),
    Color(0xFF2D628C) to Color(0xFF6CA9D8),
    Color(0xFF4D7D55) to Color(0xFF7DB487),
    Color(0xFF7A4D86) to Color(0xFFB98AC6),
    Color(0xFFB0413E) to Color(0xFFE5827C),
    Color(0xFF1F8286) to Color(0xFF55BEC1),
    Color(0xFF8A6A12) to Color(0xFFD1B04A),
    Color(0xFFB34A7C) to Color(0xFFE78DB5),
    Color(0xFF4F56A6) to Color(0xFF9AA0E6),
    Color(0xFF6E5A4B) to Color(0xFFB59F8E),
)

const val SOURCE_COLOR_COUNT = 10

fun sourceColor(index: Int, dark: Boolean): Color = sourceColors[index.mod(SOURCE_COLOR_COUNT)].let { if (dark) it.second else it.first }

@OptIn(ExperimentalTextApi::class)
private fun inter(opticalSize: Float) = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(R.font.inter, it, variationSettings = FontVariation.Settings(it, FontStyle.Normal, FontVariation.Setting("opsz", opticalSize)))
    },
)

/** For everything that is read at normal size. */
val Plain = inter(14f)

/** For headlines: the same typeface drawn for large sizes. */
val Display = inter(32f)

private val InterTypography = Typography().run {
    fun TextStyle.large() = copy(fontFamily = Display, letterSpacing = 0.sp)
    fun TextStyle.small() = copy(fontFamily = Plain, letterSpacing = 0.sp)
    Typography(
        displayLarge.large(), displayMedium.large(), displaySmall.large(),
        headlineLarge.large(), headlineMedium.large(), headlineSmall.large(),
        titleLarge.large(), titleMedium.small(), titleSmall.small(),
        bodyLarge.small(), bodyMedium.small(), bodySmall.small(),
        labelLarge.small(), labelMedium.small(), labelSmall.small(),
    )
}

/** What the app shows, which need not be what the phone shows. */
val LocalDarkTheme = staticCompositionLocalOf { false }

/** The colours of the chosen scheme that Material does not know. */
val LocalScheme = staticCompositionLocalOf { schemeColors(SchemeChoice.BLUE, dark = false) }

@Composable
fun ClearfeedTheme(
    dark: Boolean = isSystemInDarkTheme(), scheme: SchemeChoice = SchemeChoice.BLUE, font: FontChoice = FontChoice.INTER, content: @Composable () -> Unit,
) {
    val colors = schemeColors(scheme, dark)
    CompositionLocalProvider(LocalDarkTheme provides dark, LocalScheme provides colors, LocalReading provides readingStyles(font)) {
        MaterialTheme(colorScheme = colors.material, typography = InterTypography, content = content)
    }
}
