package eu.clearfeed.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    private fun contrast(a: Color, b: Color): Float {
        val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
        return (high + 0.05f) / (low + 0.05f)
    }

    @Test fun sourceColorsReadable() {
        for ((dark, ground) in listOf(false to Color.White, true to Color(0xFF00070D))) {
            val colors = (0 until 10).map { sourceColor(it, dark) }
            assertEquals(10, colors.toSet().size)
            colors.forEachIndexed { i, c -> assertTrue("$i dark=$dark ${contrast(c, ground)}", contrast(c, ground) >= 3f) }
        }
    }

    @Test fun textReadable() {
        for (s in listOf(LightColors, DarkColors)) {
            for (text in listOf(s.onSurface, s.onSurfaceVariant, s.primary, s.error)) {
                assertTrue(contrast(text, s.surface) >= 4.5f)
                assertTrue(contrast(text, s.surfaceContainerHigh) >= 4.5f)
            }
            assertTrue(contrast(s.onPrimary, s.primary) >= 4.5f)
        }
    }
}
