package eu.clearfeed.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import eu.clearfeed.app.data.SchemeChoice

/** What Material knows, and what it does not: [ink] is the text of an article, [brand] the filled buttons. */
class SchemeColors(val material: ColorScheme, val ink: Color, val brand: Color, val onBrand: Color)

fun schemeColors(choice: SchemeChoice, dark: Boolean): SchemeColors = schemes.getValue(choice).let { if (dark) it.second else it.first }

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

/**
 * The colours of a scheme in clearnotes (webapp/appearance.css). Some are a little darker here, so that all text has a contrast of 4.5.
 * [input] is too strong a ground for text.
 */
private class Tones(paper: Long, text: Long, muted: Long, line: Long, soft: Long, input: Long, brand: Long, onBrand: Long, accent: Long) {
    val paper = opaque(paper)
    val text = opaque(text)
    val muted = opaque(muted)
    val line = opaque(line)
    val soft = opaque(soft)
    val input = opaque(input)
    val brand = opaque(brand)
    val onBrand = opaque(onBrand)
    val accent = opaque(accent)
    private fun opaque(rgb: Long) = Color(0xFF000000 or rgb)
}

/** Material colours text buttons, switches and the cursor with primary, so that is the accent. The brand colour may be too light for them. */
private fun Tones.colors(blue: ColorScheme, other: Tones) = SchemeColors(
    blue.copy(
        primary = accent, onPrimary = paper, primaryContainer = soft, onPrimaryContainer = text, inversePrimary = other.accent,
        secondary = accent, onSecondary = paper, secondaryContainer = soft, onSecondaryContainer = text,
        background = paper, onBackground = text, surface = paper, onSurface = text, surfaceVariant = soft, onSurfaceVariant = muted, surfaceTint = accent,
        surfaceContainerLowest = paper, surfaceContainerLow = soft, surfaceContainer = soft, surfaceContainerHigh = soft, surfaceContainerHighest = input,
        inverseSurface = text, inverseOnSurface = paper, outline = muted, outlineVariant = line,
    ),
    ink = text, brand = brand, onBrand = onBrand,
)

private fun pair(light: Tones, dark: Tones) = light.colors(LightColors, dark) to dark.colors(DarkColors, light)

/** Light and dark. */
private val schemes: Map<SchemeChoice, Pair<SchemeColors, SchemeColors>> = mapOf(
    SchemeChoice.BLUE to (SchemeColors(LightColors, Color(0xFF24445C), Navy, Color.White) to SchemeColors(DarkColors, Color.White, DarkColors.primary, Night)),
    // paper, text, muted, line, soft, input, brand, onBrand, accent
    SchemeChoice.GRAPHITE to pair(
        Tones(0xFDFCF9, 0x1F1E1D, 0x66645E, 0xE2E0D8, 0xEFEDE7, 0xE6E4DC, 0x3D3B37, 0xFFFFFF, 0x5D5A52),
        Tones(0x1A1A1A, 0xE8E8E6, 0xA3A3A0, 0x2E2E2E, 0x262626, 0x333333, 0xC2C0B6, 0x1A1A1A, 0xC2C0B6),
    ),
    SchemeChoice.OLED to pair(
        Tones(0xFFFFFF, 0x000000, 0x555555, 0xE4E4E4, 0xF2F2F2, 0xE6E6E6, 0x000000, 0xFFFFFF, 0x111111),
        Tones(0x000000, 0xD4D4D4, 0x8C8C8C, 0x232323, 0x111111, 0x1F1F1F, 0xC8C8C8, 0x000000, 0xBDBDBD),
    ),
    SchemeChoice.SAGE to pair(
        Tones(0xFFFFFF, 0x1C2620, 0x4F6657, 0xD5DFD7, 0xE9F0EA, 0xD9E6DC, 0x2F4A3B, 0xFFFFFF, 0x48705B),
        Tones(0x19221D, 0xE4EBE6, 0xA9BDB0, 0x2A3830, 0x1E2A24, 0x2A3B32, 0x86B39A, 0x0F1512, 0x86B39A),
    ),
    SchemeChoice.SAND to pair(
        Tones(0xFFFDF9, 0x2B241C, 0x73624D, 0xE2D8C6, 0xF1EADF, 0xE8DECE, 0x6E4A24, 0xFFFFFF, 0x855B2B),
        Tones(0x221D17, 0xECE4D6, 0xBFAE96, 0x3A3127, 0x28221A, 0x3A3126, 0xD4A46A, 0x15120E, 0xD4A46A),
    ),
    SchemeChoice.PEAR to pair(
        Tones(0xFFFFFF, 0x1C1C1E, 0x66666C, 0xDCDCE1, 0xEDEDF2, 0xE3E3E8, 0xF2C12E, 0x1C1C1E, 0x7A5C00),
        Tones(0x1C1C1E, 0xE3E3E6, 0x98989E, 0x323235, 0x242426, 0x2C2C2E, 0xE9BC22, 0x1C1C1E, 0xE9BC22),
    ),
)
