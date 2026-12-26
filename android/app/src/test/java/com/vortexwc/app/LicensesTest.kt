package com.vortexwc.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicensesTest {
    private val folder = File("src/main/assets/licenses")
    private val components = parseLicenses(File(folder, "index.json").readText())

    @Test
    fun everyComponentHasItsText() {
        val used = components.flatMap { it.texts }.toSet()
        val present = folder.list()!!.filter { it.endsWith(".txt") }.map { it.removeSuffix(".txt") }.toSet()
        assertEquals(present, used)
        assertEquals(components.size, components.map { it.name }.toSet().size)
        components.forEach {
            assertTrue(it.name, it.license.isNotBlank() && it.url.startsWith("https://"))
            assertTrue(it.name, it.texts.isNotEmpty() || it.note.isNotBlank())
            assertTrue(it.name, it.group in LICENSE_GROUPS)
            assertTrue(it.name, !it.note.startsWith("@") || it.note in LICENSE_NOTES)
        }
    }

    /** Updating an engine or a Python package must update this list too. */
    @Test
    fun versionsMatchTheOnesInTheApk() {
        fun version(name: String) = components.single { it.name == name }.version
        val pinned = Regex("^([\\w-]+)==(\\S+)", RegexOption.MULTILINE)
            .findAll(File("src/main/python/requirements.txt").readText()).toList()
        assertTrue(pinned.isNotEmpty())
        pinned.forEach { assertEquals(it.groupValues[2], version(it.groupValues[1])) }
        assertEquals(BuildConfig.YTDLP_VERSION, version("yt-dlp"))
    }
}
