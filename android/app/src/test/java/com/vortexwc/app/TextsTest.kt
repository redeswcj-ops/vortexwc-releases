package com.vortexwc.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.net.UnknownHostException
import javax.xml.parsers.DocumentBuilderFactory

class TextsTest {
    private val res = File("src/main/res")
    private val folders = mapOf("en" to "values") +
        listOf("es", "pt", "fr", "de", "it").associateWith { "values-$it" }

    private fun elements(file: File, tag: String): List<Element> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }

    /** "name" or "name/quantity" and its text. */
    private fun texts(language: String): Map<String, String> {
        val file = File(res, "${folders[language]}/strings.xml")
        val plurals = elements(file, "item").associate {
            "${(it.parentNode as Element).getAttribute("name")}/${it.getAttribute("quantity")}" to it.textContent
        }
        return elements(file, "string").associate { it.getAttribute("name") to it.textContent } + plurals
    }

    /** The "%1$s" of a text, in order; "%s" counts as the first. */
    private fun placeholders(text: String): List<String> {
        var next = 1
        return Regex("%(?:(\\d+)\\$)?([sd%])").findAll(text).filter { it.groupValues[2] != "%" }
            .map { "${it.groupValues[1].ifEmpty { "${next++}" }}${it.groupValues[2]}" }.sorted().toList()
    }

    @Test
    fun everyLanguageHasTheSameTexts() {
        val english = texts("en")
        assertTrue(english.size > 200)
        folders.keys.forEach { language ->
            val other = texts(language)
            assertEquals(language, english.keys, other.keys)
            assertEquals(language, other["language_code"])
            other.forEach { (name, text) ->
                assertTrue("$language $name", text.isNotBlank())
                // "One" may be written without its number.
                val expected = placeholders(english.getValue(name.replace("/one", "/other"))).toSet()
                val found = placeholders(text).toSet()
                val fits = if (name.endsWith("/one")) expected.containsAll(found) else expected == found
                assertTrue("$language $name: $found, not $expected", fits)
                assertTrue("$language $name: a loose %", !Regex("%(?!(\\d+\\$)?[sd%])").containsMatchIn(text.replace("%%", "")))
                assertTrue("$language $name: a loose quote", !Regex("(?<!\\\\)['\"]").containsMatchIn(text))
            }
        }
    }

    @Test
    fun theSelectorAndAndroidOfferTheSameLanguages() {
        val offered = elements(File(res, "xml/locales_config.xml"), "locale").map { it.getAttribute("android:name") }
        assertEquals(folders.keys, offered.toSet())
        assertEquals(folders.keys, Language.NAMES.keys)
    }

    /** A text written in the code would be shown in one language only. */
    @Test
    fun noSpanishIsLeftInTheCode() {
        val left = File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().filter { Regex("\"[^\"]*[áéíóúñ¿¡][^\"]*\"").containsMatchIn(it) && "\" to \"" !in it }
                .map { "${file.name}: ${it.trim()}" }
        }.toList()
        assertEquals(emptyList<String>(), left)
    }

    @Test
    fun errorCodesOfTheImageEngineAreExplained() {
        val script = File("src/main/python/vortex_gallery.py").readText()
        val body = script.substringAfter("def error_code(").substringBefore("\ndef ")
        val codes = Regex("return (.+)").findAll(body)
            .flatMap { line -> Regex("\"(\\w+)\"").findAll(line.groupValues[1]) }.map { it.groupValues[1] }.toSet() - "unknown"
        assertTrue("$codes", codes.size >= 7)
        (codes + listOf("unsupported", "empty")).forEach {
            assertTrue(it, scriptError(it, null).id != R.string.error_images_read)
        }
        assertEquals(Msg(R.string.error_images_read, "KeyError: 'a'"), scriptError("unknown", "KeyError: 'a'"))
    }

    @Test
    fun onlyOwnExplanationsReachTheUser() {
        val own = Msg(R.string.error_space)
        assertEquals(own, UserError(own).explanation(R.string.error_link))
        assertEquals(Msg(R.string.error_network), UnknownHostException("a").explanation(R.string.error_link))
        assertEquals(Msg(R.string.error_link), IllegalStateException("internal").explanation(R.string.error_link))
    }
}
