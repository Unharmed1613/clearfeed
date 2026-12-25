package eu.clearfeed.app

import eu.clearfeed.app.data.FontChoice
import eu.clearfeed.app.ui.theme.label
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FontFilesTest {
    @Test fun everyFontHasItsLicense() {
        assertEquals(23, File("src/main/res/font").listFiles()!!.count { it.extension == "ttf" })
        val licenses = File("src/main/assets/licenses").listFiles()!!.associate { it.name to it.readText() }
        assertEquals(FontChoice.entries.size, licenses.size)
        for ((name, text) in licenses) assertTrue(name, text.contains(if (name.startsWith("Roboto")) "END OF TERMS AND CONDITIONS" else "SIL OPEN FONT LICENSE"))
    }

    @Test fun readmeNamesEveryFont() {
        val readme = File("../README.md").readText()
        for (font in FontChoice.entries) assertTrue(font.label, readme.contains(font.label))
    }
}
