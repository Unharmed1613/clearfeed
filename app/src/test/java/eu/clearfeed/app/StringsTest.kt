package eu.clearfeed.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StringsTest {
    private val placeholder = Regex("%(\\d+\\$)?[sd]")

    /** Key (with the plural form) to the placeholders in its text. */
    private fun read(folder: String): Map<String, List<String>> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$folder/strings.xml")).documentElement
        val result = mutableMapOf<String, List<String>>()
        fun add(key: String, text: String) { result[key] = placeholder.findAll(text).map { it.value }.sorted().toList() }
        for (i in 0 until root.childNodes.length) {
            val e = root.childNodes.item(i) as? Element ?: continue
            if (e.getAttribute("translatable") == "false") continue
            if (e.tagName == "plurals") {
                val items = e.getElementsByTagName("item")
                for (j in 0 until items.length) (items.item(j) as Element).let { add(e.getAttribute("name") + "/" + it.getAttribute("quantity"), it.textContent) }
            } else add(e.getAttribute("name"), e.textContent)
        }
        return result
    }

    @Test fun stringsMatch() {
        val english = read("values")
        assertTrue(english.size > 10)
        assertEquals(english, read("values-de"))
    }

    @Test fun noOpenSourceWording() {
        for (file in listOf("src/main/res/values/strings.xml", "src/main/res/values-de/strings.xml", "../README.md")) {
            assertFalse(file, File(file).readText().contains(Regex("open[ -]?source", RegexOption.IGNORE_CASE)))
        }
    }
}
