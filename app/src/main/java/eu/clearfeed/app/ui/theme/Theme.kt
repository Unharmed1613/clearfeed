package eu.clearfeed.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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

private val Navy = Color(0xFF0F304A)
private val Night = Color(0xFF00070D)

val LightColors = lightColorScheme(
    primary = Navy, onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E7F2), onPrimaryContainer = Navy,
    secondary = Color(0xFF2D628C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEAF2F8), onSecondaryContainer = Navy,
    background = Color.White, onBackground = Navy,
    surface = Color.White, onSurface = Navy,
    surfaceVariant = Color(0xFFEAF2F8), onSurfaceVariant = Color(0xFF4B677D),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F9FC),
    surfaceContainer = Color(0xFFF0F5F9), surfaceContainerHigh = Color(0xFFEAF2F8), surfaceContainerHighest = Color(0xFFE3EDF5),
    inverseSurface = Navy, inverseOnSurface = Color.White, inversePrimary = Color(0xFFB6CFE3),
    outline = Color(0xFF5A7386), outlineVariant = Color(0xFFC3D3E0),
    error = Color(0xFFA3322A), onError = Color.White,
)

val DarkColors = darkColorScheme(
    primary = Color(0xFFB6CFE3), onPrimary = Night,
    primaryContainer = Color(0xFF142C3E), onPrimaryContainer = Color.White,
    secondary = Color(0xFF8FB9DC), onSecondary = Night,
    secondaryContainer = Color(0xFF142C3E), onSecondaryContainer = Color.White,
    background = Night, onBackground = Color.White,
    surface = Night, onSurface = Color.White,
    surfaceVariant = Color(0xFF142C3E), onSurfaceVariant = Color(0xFF8FB9DC),
    surfaceContainerLowest = Night, surfaceContainerLow = Color(0xFF07141F),
    surfaceContainer = Color(0xFF0B1B29), surfaceContainerHigh = Color(0xFF102436), surfaceContainerHighest = Color(0xFF142C3E),
    inverseSurface = Color(0xFFD5E6F5), inverseOnSurface = Night, inversePrimary = Navy,
    outline = Color(0xFF6F93B0), outlineVariant = Color(0xFF22405A),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
)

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

@Composable
fun ClearfeedTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = CompositionLocalProvider(LocalDarkTheme provides dark) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = InterTypography, content = content)
}
