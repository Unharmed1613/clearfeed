package eu.clearfeed.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import eu.clearfeed.app.data.SchemeChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    private fun contrast(a: Color, b: Color): Float {
        val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
        return (high + 0.05f) / (low + 0.05f)
    }

    private class Case(val name: String, val dark: Boolean, val colors: SchemeColors)
    private val cases = SchemeChoice.entries.flatMap { choice -> listOf(false, true).map { Case("$choice dark=$it", it, schemeColors(choice, it)) } }
    private fun assertContrast(atLeast: Float, name: String, a: Color, b: Color) = assertTrue("$name: ${contrast(a, b)}", contrast(a, b) >= atLeast)

    @Test fun blueIsUnchanged() {
        val light = schemeColors(SchemeChoice.BLUE, dark = false)
        val dark = schemeColors(SchemeChoice.BLUE, dark = true)
        assertSame(LightColors, light.material)
        assertSame(DarkColors, dark.material)
        assertEquals(listOf(Color(0xFF24445C), Color(0xFF0F304A), Color.White), listOf(light.ink, light.brand, light.onBrand))
        assertEquals(listOf(Color.White, Color(0xFFB6CFE3), Color(0xFF00070D)), listOf(dark.ink, dark.brand, dark.onBrand))
    }

    @Test fun sourceColorsReadable() {
        for (case in cases) {
            val colors = (0 until 10).map { sourceColor(it, case.dark) }
            assertEquals(10, colors.toSet().size)
            colors.forEachIndexed { i, color -> assertContrast(3f, "${case.name} square $i", color, case.colors.material.surface) }
        }
    }

    @Test fun textReadable() {
        for (case in cases) {
            val s = case.colors.material
            val texts = mapOf("onSurface" to s.onSurface, "onSurfaceVariant" to s.onSurfaceVariant, "primary" to s.primary, "secondary" to s.secondary, "error" to s.error, "ink" to case.colors.ink)
            val grounds = mapOf("surface" to s.surface, "container" to s.surfaceContainer, "containerHigh" to s.surfaceContainerHigh)
            for ((text, a) in texts) for ((ground, b) in grounds) assertContrast(4.5f, "${case.name} $text on $ground", a, b)
            assertContrast(4.5f, "${case.name} onPrimary", s.onPrimary, s.primary)
            assertContrast(4.5f, "${case.name} onBrand", case.colors.onBrand, case.colors.brand)
            assertContrast(4.5f, "${case.name} inverseOnSurface", s.inverseOnSurface, s.inverseSurface)
            assertContrast(4.5f, "${case.name} inversePrimary", s.inversePrimary, s.inverseSurface)
            assertContrast(4.5f, "${case.name} onSecondaryContainer", s.onSecondaryContainer, s.secondaryContainer)
        }
    }

    @Test fun outlineVisible() {
        for (case in cases) for (ground in listOf(case.colors.material.surface, case.colors.material.surfaceContainerHighest)) assertContrast(3f, "${case.name} outline", case.colors.material.outline, ground)
    }

    @Test fun oledDarkIsBlack() = assertEquals(Color.Black, schemeColors(SchemeChoice.OLED, dark = true).material.surface)

    /** A role that was forgotten would keep the colour Material brings along. */
    @Test fun noMaterialPurple() {
        fun roles(s: ColorScheme) = listOf(
            s.primary, s.onPrimary, s.primaryContainer, s.onPrimaryContainer, s.inversePrimary, s.secondary, s.onSecondary, s.secondaryContainer, s.onSecondaryContainer,
            s.background, s.onBackground, s.surface, s.onSurface, s.surfaceVariant, s.onSurfaceVariant, s.inverseSurface, s.inverseOnSurface, s.outline, s.outlineVariant,
            s.surfaceContainerLowest, s.surfaceContainerLow, s.surfaceContainer, s.surfaceContainerHigh, s.surfaceContainerHighest,
        )
        for (case in cases) {
            val material = roles(if (case.dark) darkColorScheme() else lightColorScheme())
            roles(case.colors.material).forEachIndexed { i, color -> assertTrue("${case.name} role $i", color != material[i] || color == Color.White || color == Color.Black) }
        }
    }
}
